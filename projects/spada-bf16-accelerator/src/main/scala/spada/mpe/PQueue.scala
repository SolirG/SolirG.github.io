package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// PQueueBatch：PQueue 单拍向双调排序网络弹出的最多 2 个元素批次
// ============================================================================
case class PQueueBatch(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val items = Vec(SparseElement(indexBits, taskBits), 2) // 队首第 0 项与第 1 项
  val mask = Bits(2 bits)                                // bit 0 / bit 1 指示对应槽位是否有效
}

// ============================================================================
// PQueue：环形读写指针实现的安全阈值门控乘积缓冲队列（对应论文 §4.1 Algorithm 2）
// 设计亮点：
//   1. 采用 2 的幂深度（默认 8 槽）+ 3 位环形指针（rdPtrReg / wrPtrReg）+ 4 位存量计数（countReg），
//      入队只写单槽、出队只递增读指针，避免全队触发器整体移位与关键路径前端减法器开销。
//   2. 按 Algorithm 2 计算 33 位安全边界 bound（含反压单弹锁存时收紧至 slot1.col）。
//   3. 严格以 slot0/1.col < threshold 门控弹出，保证跨拍严格升序与同列同拍汇聚。
// ============================================================================
class PQueue (val depth: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Component {
  require(depth >= 4 && isPow2(depth), "环形 PQueue 至少需访问第 3 项且依赖无符号回绕，depth 须为 >= 4 的 2 的幂")

  private val ptrBits = log2Up(depth)                                   // 物理槽下标位宽（3 bits：0..7，自动模 8 回绕）
  private val countBits = log2Up(depth + 1)                             // 存量计数器位宽（4 bits：须装下全满值 8）
  private val plusInfinity = U(BigInt(1) << indexBits, (indexBits + 1) bits) // 33 位逻辑无穷大 +∞（2^32）

  val io = new Bundle {
    val start = in(Bool()) // 启动新任务（清空完成与锁存标志）
    val producerComplete = in(Bool()) // 上游乘法通道已彻底生产完毕脉冲
    val push = slave(Stream(SparseElement(indexBits, taskBits))) // 上游乘积入队流
    val thresholdKnown = in(Bool()) // 本组公共阈值是否有效
    val threshold = in(UInt((indexBits + 1) bits)) // 组公共安全阈值（含 +∞ 高位）
    val pop = master(Stream(PQueueBatch(indexBits, taskBits))) // 门控出队流（每拍最多 2 项）
    val occupancy = out(UInt(countBits bits)) // 当前有效存量（0..depth）
    val boundKnown = out(Bool()) // 本队列是否已能提供安全边界
    val bound = out(UInt((indexBits + 1) bits)) // 本队列上报的安全边界值
    val started = out(Bool()) // 队列是否处于激活状态
    val complete = out(Bool()) // 上游是否已宣告生产结束
  }

  // ---------- 1. 环形寄存器存储器与指针状态 ----------
  val ram = Vec.fill(depth)(Reg(SparseElement(indexBits, taskBits))) // 8 槽无复位触发器阵列，支持 0 拍多口随机直读
  val rdPtrReg = RegInit(U(0, ptrBits bits))      // 读指针：指向队首最老的第 0 项
  val wrPtrReg = RegInit(U(0, ptrBits bits))      // 写指针：指向下一个新元素待写入槽位
  val countReg = RegInit(U(0, countBits bits))    // 当前有效元素总数（0..depth）
  val activeReg = RegInit(False)                  // 当前任务是否已启动激活
  val doneReg = RegInit(False)                    // 上游乘法通道是否已全部生产结束
  val heldReg = RegInit(False) // 下游反压时锁住已展出的弹出批次，确保握手稳定性
  val heldSecondReg = RegInit(False) // 反压锁定期间是否连同第 2 项一起弹出

  // 利用 ptrBits 位无符号加减自动模 depth 回绕，组合直取前 3 项与最新队尾项
  val slot0 = ram(rdPtrReg)
  val slot1 = ram(rdPtrReg + U(1, ptrBits bits))
  val slot2 = ram(rdPtrReg + U(2, ptrBits bits))
  val tailSlot = ram(wrPtrReg - U(1, ptrBits bits))

  // ---------- 2. 论文 Algorithm 2 安全边界计算 ----------
  io.occupancy := countReg
  io.started := activeReg
  io.complete := doneReg

  io.boundKnown := activeReg && ((countReg =/= 0) || doneReg) // 仅队空且未完时未知（处境 1），其余均已知
  io.bound := plusInfinity                                    // 默认赋 +∞（涵盖处境 4：count < 3 && done）

  when(countReg >= 3) {
    io.bound := slot2.col.resize((indexBits + 1))             // 处境 3：单拍最多走前 2 项，留守最小必是第 3 项 slot2
  } elsewhen (!doneReg && (countReg =/= 0)){  
    io.bound := tailSlot.col.resize((indexBits + 1))          // 处境 2：未完工时取队尾 col（未来新项严格 > tailSlot.col）
  }

  // 处境 5（后写优先最高级）：反压锁死“只弹 1 项”期间，成交前禁止组阈值升破仍在队里的 slot1.col
  when(heldReg && !heldSecondReg && (countReg >= 2)) {
    io.bound := slot1.col.resize((indexBits + 1))
  }

  // ---------- 3. 严格小于门控弹出与零组合反压入队 ----------
  val firstCanPop = activeReg && io.thresholdKnown && (countReg =/= 0) && (slot0.col.resize(indexBits + 1) < io.threshold)
  val secondCanPop = firstCanPop && (countReg >= 2) && (slot1.col.resize(indexBits + 1) < io.threshold)
  val popTwoItems = Mux(heldReg, heldSecondReg, secondCanPop) // 反压锁定期间冻结当时决策的 1/2 项数量

  io.pop.valid := (heldReg || firstCanPop) && !io.start
  io.pop.items(0) := slot0
  io.pop.items(1) := slot1
  // 仅弹 1 项时清零 items(1) 全字段：切断未写槽 X 态扩散，并确保反压锁定期间对外 payload 逐比特不变
  when(!popTwoItems) {
    io.pop.items(1).row := 0
    io.pop.items(1).col := 0
    io.pop.items(1).value := 0
    io.pop.items(1).task := 0
    io.pop.items(1).last := False
  }
  io.pop.mask := Mux(popTwoItems, B"11",B"01")

  val popCount = UInt(countBits bits)
  popCount := 0
  when(io.pop.fire) {
    popCount := Mux(popTwoItems, U(2, countBits bits), U(1, countBits bits))
  }

  // push.ready 仅读本地状态寄存器，彻底隔离下游 pop.ready -> 上游乘法的组合反压链
  io.push.ready := activeReg && !doneReg && !io.start && (countReg < depth)

  // ---------- 4. 反压锁存、读写指针步进与新任务复位 ----------
  when(io.pop.valid && !io.pop.ready && !heldReg) {
    heldReg := True
    heldSecondReg := secondCanPop
  }
  when(io.pop.fire || io.start) {
    heldReg := False
  }
  when(io.pop.fire) {
    rdPtrReg := rdPtrReg + popCount.resize(ptrBits) // 出队成交：读指针前进 1 或 2（自动模 8 回绕）
  }
  when(io.push.fire) {
    ram(wrPtrReg) := io.push.payload                // 入队成交：写入写指针槽位，写指针加 1
    wrPtrReg := wrPtrReg + 1
  }
  countReg := countReg - popCount + io.push.fire.asUInt.resize(countBits)
  when(io.producerComplete && activeReg){
    doneReg := True
  }
  // 后写优先：处理空行任务在 io.start 同拍拉高 producerComplete 的场景
  when(io.start) {
    assert(countReg === 0, "PQueue 启动新任务时队列必须处于空状态")
    rdPtrReg := 0
    wrPtrReg := 0
    countReg := 0
    activeReg := True
    doneReg := io.producerComplete
    heldReg := False
    heldSecondReg := False
  }
}

