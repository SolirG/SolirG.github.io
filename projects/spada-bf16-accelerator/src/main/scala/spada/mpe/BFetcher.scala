package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// BFetcher：MPE 单通道 B 矩阵稀疏行保序读取器（对应论文 §4.1 Figure 4 中的 B fetcher）
// 功能说明：
//   1. 接收一条 LaneTask，得知要读取的 B 行起始地址 bAddress 与非零元个数 bLength。
//   2. 采用单 64-bit Word 打包格式（[63:32]=col, [15:0]=bf16Value）与 3 状态一问一答
//      （单请求在途）机制：每次读 1 个字就拿齐列号和数值，且天然杜绝跨缓存 Bank 返回乱序。
//   3. 校验通过的非零元推入 DualPeekFifo，在出口同时向后级展示队首最老的 2 项。
// ============================================================================
class BFetcher(
  depth: Int     = 4,  // 内部双窥视队列总深度（必须是 >= 4 的偶数）
  indexBits: Int = 32, // 行号/列号位宽
  taskBits: Int  = 16, // 任务编号位宽
  tagBits: Int   = 16  // 访存请求/响应核对号牌（tag）位宽
) extends Component {
  require(depth >= 4 && depth % 2 == 0, "BFetcher 的缓冲深度 depth 必须是 >= 4 的偶数")
  require(indexBits > 0 && indexBits <= 32, "列索引位宽 indexBits 必须在 1..32 之间")
  require(tagBits >= 1, "访存标签位宽 tagBits 至少为 1")

  val io = new Bundle {
    // --- 第一组：与上游派工器通信 ---
    val start        = slave(Stream(LaneTask(indexBits, taskBits)))    // 接收派工单（Stream 三线握手）
    // --- 第二组：与右侧缓存/内存通信（一问一答） ---
    val cmd          = master(Stream(MemoryRequest(tagBits, indexBits))) // 发出 64-bit 字读请求
    val rsp          = slave(Stream(MemoryResponse(tagBits)))            // 收回 64-bit 字响应包
    // --- 第三组：与下游排序器/乘法器通信 ---
    val candidates   = out(DualPeekBatch(SparseElement(indexBits, taskBits))) // 摆出队首最老 2 个元素（只看不拿）
    val consumeCount = in(UInt(2 bits))                                  // 下游告知本拍实际拿走 0、1 还是 2 个
    val scalarA      = out(Bits(16 bits))                                // 透传当前绑定的 16 位 BF16 A 标量值
    // --- 状态汇报信号 ---
    val completed    = out(Bool())                                       // 当前行已全部从内存读回（电平标志）
    val done         = master(Flow(UInt(taskBits bits)))                 // 取完最后一项或遇到空行时的单拍脉冲（无 ready 线）
    val busy         = out(Bool())                                       // 仍在取数，或队列里还有没被下游拿空的元素
    val failed       = out(Bool())                                       // 访存出错、tag 不匹配或列号越界报警标志
    val occupancy    = out(UInt(log2Up(depth + 1) bits))                 // 内部队列当前存有几个元素
  }

  // 定义三状态机枚举：IDLE（空闲等工单）-> READ_CMD（发读申请）-> READ_RSP（原地等回包）
  object FetchState extends SpinalEnum {
    val IDLE, READ_CMD, READ_RSP = newElement()
  }

  val lookaheadFifo  = new DualPeekFifo(SparseElement(indexBits, taskBits), depth) // 例化奇偶双窥视队列
  val stateReg       = RegInit(FetchState.IDLE)                                   // 当前状态机状态
  val taskReg        = Reg(LaneTask(indexBits, taskBits))                         // 锁存当前正在执行的派工单
  val elemIndexReg   = RegInit(U(0, 32 bits))                                     // 当前正读取本行的第几个元素（0 .. bLength-1）
  val localTagBits   = scala.math.min(tagBits, 8)                                 // 内部编号计数器最多用 8 位（0..255 循环，省面积）
  val tagCounterReg  = RegInit(U(0, localTagBits bits))                           // 每次发请求自增 1 的取件号牌发生器
  val expectedTagReg = RegInit(U(0, tagBits bits))                                // 记下刚发出去那单的号牌，等回包时核对身份
  val fetchDoneReg   = RegInit(False)                                             // 整行是否已全部读回
  val failedReg      = RegInit(False)                                             // 是否发生过错误（一旦拉高就停机保护）

  // ---------- 1. 状态汇总与 DualPeekFifo 端口绑定 ----------
  io.occupancy   := lookaheadFifo.io.occupancy                                    // 透传队列当前存量
  io.candidates  := lookaheadFifo.io.candidates                                   // 透传队首 2 项候选元素
  io.scalarA     := taskReg.a                                                     // 持续输出当前任务的 16 位 A 标量
  io.completed   := fetchDoneReg                                                  // 持续输出本行读取完成状态
  io.failed      := failedReg                                                     // 持续输出故障报警状态
  io.busy        := (stateReg =/= FetchState.IDLE) || (lookaheadFifo.io.occupancy =/= 0) // 没回 IDLE 或队列没排空就算忙
  io.start.ready := (stateReg === FetchState.IDLE) && (lookaheadFifo.io.occupancy === 0) && !failedReg // 彻底空闲且队列空时才接新任务

  lookaheadFifo.io.consumeCount := io.consumeCount                                // 下游弹出个数连给内部队列
  lookaheadFifo.io.flush        := io.start.fire || failedReg                     // 接新任务或出错时同步清空队列与奇偶开关

  // ---------- 2. 发读请求（仅在队列有空位时发请求，确保回包必能入队） ----------
  io.cmd.valid     := (stateReg === FetchState.READ_CMD) && lookaheadFifo.io.push.ready && !failedReg // 发单前先确认队列至少有 1 格空位
  io.cmd.address   := taskReg.bAddress + elemIndexReg.resize(64)                  // 1 个元素占 1 个 word，第 i 项地址 = 起始地址 + i
  io.cmd.write     := False                                                       // BFetcher 只读不写
  io.cmd.data      := 0                                                           // 读请求无需写数据，置 0
  io.cmd.tag       := tagCounterReg.resize(tagBits)                               // 附上当前递增号牌
  io.cmd.cacheable := True                                                        // 矩阵 B 允许进入全局缓存
  io.cmd.isPsum    := False                                                       // 标识为矩阵 B 输入行（非部分和）
  io.cmd.fiber     := taskReg.bRow.resize(64)                                     // 传递当前读取的 B 行号供缓存跟踪
  io.cmd.ownerRow  := taskReg.row                                                 // 传递所属的 A 行号供缓存替换策略使用

  // ---------- 3. 接收 64-bit 响应字、解包校验并推入 DualPeekFifo ----------
  io.rsp.ready := (stateReg === FetchState.READ_RSP) && lookaheadFifo.io.push.ready && !failedReg // 只靠队列空位判断能否收包，不串下游组合路径

  val unpackedCol   = PackedEntryWord.unpackCol(io.rsp.payload.data, indexBits)   // 从高 32 位纯连线拆出列号 col
  val unpackedValue = PackedEntryWord.unpackValue(io.rsp.payload.data)            // 从低 16 位纯连线拆出 BF16 数值
  val colOverflow   = PackedEntryWord.hasColOverflow(io.rsp.payload.data, indexBits) // 若 indexBits < 32，检查被截高位是否越界
  val rspIsValid    = !io.rsp.payload.error && (io.rsp.payload.tag === expectedTagReg) && !colOverflow // 三道校验：无错误、号牌一致、未越界
  val isLastElem    = elemIndexReg === (taskReg.bLength - 1)                      // 是否已经是本行最后一个元素
  val enqueueNow    = io.rsp.fire && rspIsValid                                   // 握手成交且校验全部通过才入队

  lookaheadFifo.io.push.valid         := enqueueNow                               // 推进奇偶双队列
  lookaheadFifo.io.push.payload.row   := taskReg.row                              // 贴上要贡献的输出 C 行号
  lookaheadFifo.io.push.payload.col   := unpackedCol                              // 贴上拆出的列号
  lookaheadFifo.io.push.payload.value := unpackedValue                            // 贴上拆出的 16 位 BF16 编码
  lookaheadFifo.io.push.payload.task  := taskReg.task                             // 贴上任务编号
  lookaheadFifo.io.push.payload.last  := isLastElem                               // 标记是否为本行最后 1 项

  val isEmptyStart = io.start.fire && (io.start.payload.bLength === 0)            // 判断是否接到空行任务（0 个元素）
  io.done.valid   := (enqueueNow && isLastElem) || isEmptyStart                   // 最后一项入队或空行接单当拍发出完工脉冲
  io.done.payload := Mux(io.start.fire, io.start.payload.task, taskReg.task)      // 空行当拍还未写入 taskReg，故直接取 start 载荷

  // ---------- 4. 三状态转移逻辑：IDLE -> READ_CMD -> READ_RSP ----------
  when(io.start.fire) {
    taskReg      := io.start.payload                                              // 锁存派工单
    elemIndexReg := 0                                                             // 元素序号从 0 起算
    fetchDoneReg := io.start.payload.bLength === 0                                // 空行当拍即算读完，非空行清零
    stateReg     := Mux(io.start.payload.bLength === 0, FetchState.IDLE, FetchState.READ_CMD) // 空行留 IDLE，否则开始发第 0 个读请求
  }

  when(io.cmd.fire) {
    expectedTagReg := tagCounterReg.resize(tagBits)                               // 记住本次发出去的号牌
    tagCounterReg  := tagCounterReg + 1                                           // 号牌计数器递增备下次使用
    stateReg       := FetchState.READ_RSP                                         // 跳去等待该单回包（一问一答保序）
  }

  when(io.rsp.fire) {
    when(!rspIsValid) {                                                           // 回包校验失败：拉高故障标志并回到 IDLE 停机
      failedReg := True
      stateReg  := FetchState.IDLE
    } elsewhen (isLastElem) {                                                     // 最后一个元素已安全入队：置完成标志并回到 IDLE
      fetchDoneReg := True
      stateReg     := FetchState.IDLE
    } otherwise {                                                                 // 还有后续元素：序号加 1 并切回 READ_CMD 读下一个
      elemIndexReg := elemIndexReg + 1
      stateReg     := FetchState.READ_CMD
    }
  }
}
