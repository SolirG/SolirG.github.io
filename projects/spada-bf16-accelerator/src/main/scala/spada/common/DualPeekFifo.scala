package spada.common
import spinal.core._
import spinal.lib._

// ============================================================================
// DualPeekBatch & DualPeekFifo：基于 2 颗官方 StreamFifo 的奇偶双 Bank 双窥视队列
// 功能说明：
//   1. 入队侧（io.push）：每拍最多接收 1 个元素，按奇偶次序轮流推入 bank0 与 bank1。
//   2. 出队侧（io.candidates + io.consumeCount）：同时摆出全队最老的 2 个元素，
//      并支持下游根据比较结果在同一拍内按需弹出 0、1 或 2 个元素。
// ============================================================================

/** 同时向外展示队首最多 2 个元素的通用批次包（dataType 为硬件类型模具） */
case class DualPeekBatch[T <: Data](dataType: HardType[T]) extends Bundle {
  val items = Vec(dataType(),2) // items(0) 为全队最老第 1 名，items(1) 为次老第 2 名
  val mask = Bits(2 bits)       // mask(0)、mask(1) 分别指示对应槽位是否有效
}

/** 奇偶双 Bank 双窥视同步队列（depth 为总容量，必须为 >= 4 的偶数） */
class DualPeekFifo[T <: Data](dataType: HardType[T],val depth: Int = 4) extends Component {
  require(depth >= 4 && depth % 2 == 0, "DualPeekFifo 的总深度 depth 必须是 >= 4 的偶数")

  val bankDepth = depth / 2           // 每颗子 FIFO 的深度（默认 4 / 2 = 2 格）
  val countBits = log2Up(depth + 1)   // 表示 0..depth 总存量所需的位宽（默认 log2Up(5) = 3 位）

  val io = new Bundle{
    val push         = slave(Stream(dataType()))     // 上游入队握手流（每拍最多入 1 项）
    val candidates   = out(DualPeekBatch(dataType))  // 下游双项窥视口（只看不拿）
    val consumeCount = in(UInt(2 bits))              // 下游通知本拍要弹走几项（0、1 或 2）
    val flush        = in(Bool()) default(False)     // 同步清空信号（默认不连时为 False）
    val occupancy    = out(UInt(countBits bits))     // 当前队列中有效元素总数（0..depth）
  }

  // 例化 2 颗官方同步队列（档位 A：触发器存储 + 异步组合读 0 拍 + 关闭旁路，总延迟 1 拍且无跨级组合路径）
  val bank0 = new StreamFifo(dataType(), bankDepth,withAsyncRead = true, withBypass = false, useVec = true)
  val bank1 = new StreamFifo(dataType(), bankDepth, withAsyncRead = true, withBypass = false, useVec = true)

  // 1-bit 奇偶切换开关寄存器（与具体代码逻辑一一对应）
  val pushToBank1Reg  = RegInit(False) // 入队开关：False 下一个进偶槽 bank0，True 进奇槽 bank1
  val popFromBank1Reg = RegInit(False) // 出队开关：False 当前第 1 名在 bank0，True 在 bank1

  // 同步清空信号透传给两颗子 FIFO
  bank0.io.flush := io.flush
  bank1.io.flush := io.flush

  // ---------- 1. 入队路由：按 pushToBank1Reg 轮流推入 bank0 与 bank1 ----------
  bank0.io.push.valid   := io.push.valid && !pushToBank1Reg
  bank0.io.push.payload := io.push.payload
  bank1.io.push.valid   := io.push.valid && pushToBank1Reg
  bank1.io.push.payload := io.push.payload
  // 只把当前轮到写入的那颗子 FIFO 的 ready（!full）反馈给上游，完全由内部指针寄存器决定
  io.push.ready := Mux(pushToBank1Reg, bank1.io.push.ready, bank0.io.push.ready)

  // 每成功入队 1 个元素，入队奇偶开关翻转一次
  when(io.push.fire) {
    pushToBank1Reg := !pushToBank1Reg
  }

  // ---------- 2. 队首双项窥视：最老第 1 名在 popFromBank1Reg 侧，次老第 2 名在另一侧 ----------
  val firstValid    = Mux(popFromBank1Reg, bank1.io.pop.valid, bank0.io.pop.valid)
  val secondValid   = Mux(popFromBank1Reg, bank0.io.pop.valid, bank1.io.pop.valid)
  val firstPayload  = Mux(popFromBank1Reg, bank1.io.pop.payload, bank0.io.pop.payload)
  val secondPayload = Mux(popFromBank1Reg, bank0.io.pop.payload, bank1.io.pop.payload)

  io.candidates.items(0) := firstPayload
  io.candidates.items(1) := secondPayload
  io.candidates.mask(0)  := firstValid
  io.candidates.mask(1)  := secondValid

  // ---------- 3. 按需弹出 0 / 1 / 2 项 ----------
  val popOne = (io.consumeCount === 1) && firstValid                 // 仅弹第 1 名（至少第 1 名有效）
  val popTwo = (io.consumeCount === 2) && firstValid && secondValid  // 同时弹前 2 名（前 2 名都有效）

  // 弹 2 项时两颗都弹；弹 1 项时只弹当前第 1 名所在的那颗
  bank0.io.pop.ready := popTwo || (popOne && !popFromBank1Reg)
  bank1.io.pop.ready := popTwo || (popOne && popFromBank1Reg)

  // ---------- 4. 当前总有效存量 = 两颗子队列存量之和（先扩宽防 2+2=4 在 2 位下溢出成 0） ----------
  io.occupancy := bank0.io.occupancy.resize(countBits) + bank1.io.occupancy.resize(countBits)

  // 只有弹 1 项时，原第 2 名晋升为第 1 名（奇偶换边），才翻转出队开关；弹 2 项时奇偶不变
  when(popOne) {
    popFromBank1Reg := !popFromBank1Reg
  }

  // 放在 when(popOne) 之后：SpinalHDL 后写优先，保证 flush 时奇偶开关必被清零复位
  when(io.flush) {
    pushToBank1Reg  := False
    popFromBank1Reg := False
  }
}
