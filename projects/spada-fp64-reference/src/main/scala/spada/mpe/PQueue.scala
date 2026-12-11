package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// PQueueBatch：乘积队列（P-Queue）单拍弹出的最多 2 个元素批次
// ============================================================================
case class PQueueBatch(indexBits: Int, taskBits: Int) extends Bundle {
  val items = Vec(SparseElement(indexBits, taskBits), 2)  // 弹出的队首第 0 项与第 1 项
  val mask  = Bits(2 bits)                                // bit 0 / bit 1 分别指示两项是否有效
}

// ============================================================================
// PQueue：带安全阈值门控的乘积缓冲队列（对应论文 §4.1 Algorithm 2 与 Figure 4 中下）
// 功能说明：
//   1. 每拍可从乘法器接收 1 个乘积入队（push），同时最多向双调排序网络弹出 2 个元素（pop）。
//   2. 根据论文 Algorithm 2 计算本队列的安全上界 bound：
//      - 若队列中元素数 >= 3，则 bound = 第 3 个元素（slots(2)）的列号；
//      - 若队列中元素数 < 3 且上游尚未结束，则 bound = 队尾元素的列号；
//      - 若上游已结束且元素数 < 3，则 bound = +∞（即 2^indexBits），不再限制同组其他队列。
//   3. 只有队首元素的列号严格小于组阈值（col < io.threshold）时，才允许弹出。
// ============================================================================
class PQueue(
  depth: Int     = 8,
  indexBits: Int = 32,
  taskBits: Int  = 16
) extends Component {
  // ---------- 1. 参数检查与常量计算 ----------
  require(depth >= 3, "论文 Algorithm 2 需要访问队列第 3 项 slots(2)，因此 depth 至少为 3")
  private val countBits    = log2Up(depth + 1)
  private val plusInfinity = U(BigInt(1) << indexBits, (indexBits + 1) bits)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val start            = in(Bool())                                    // 启动新任务流（清空完成状态）
    val producerComplete = in(Bool())                                    // 上游乘法通道已无后续元素的脉冲
    val push             = slave(Stream(SparseElement(indexBits, taskBits)))
    val thresholdKnown   = in(Bool())                                    // 本组安全阈值是否已经就绪
    val threshold        = in(UInt((indexBits + 1) bits))                // 本组的安全阈值（多 1 位以容纳 +∞）

    val pop              = master(Stream(PQueueBatch(indexBits, taskBits)))
    val occupancy        = out(UInt(countBits bits))                     // 当前队列中的有效元素个数
    val boundKnown       = out(Bool())                                   // 本队列是否已能提供安全边界
    val bound            = out(UInt((indexBits + 1) bits))               // 本队列提供的安全边界值
    val started          = out(Bool())                                   // 队列是否已激活
    val complete         = out(Bool())                                   // 上游是否已宣告生产结束
  }

  // ---------- 3. 内部寄存器声明 ----------
  val slots          = Vec.fill(depth)(Reg(SparseElement(indexBits, taskBits)))
  val countReg       = Reg(UInt(countBits bits)) init (0)
  val activeReg      = Reg(Bool()) init (False)
  val doneReg        = Reg(Bool()) init (False)
  val heldReg        = Reg(Bool()) init (False)  // 下游反压时锁住已展示的弹出批次
  val heldSecondReg  = Reg(Bool()) init (False)  // 反压锁住时是否包含第 2 项

  // ---------- 4. 组合逻辑：计算安全边界与弹出资格（Algorithm 2） ----------
  io.occupancy := countReg
  io.started   := activeReg
  io.complete  := doneReg

  // 计算本队列向 GroupThreshold 汇报的边界 bound
  io.boundKnown := activeReg && ((countReg =/= 0) || doneReg)
  io.bound      := plusInfinity

  when(countReg >= 3) {
    io.bound := slots(2).col.resize(indexBits + 1)
  } elsewhen (!doneReg && (countReg =/= 0)) {
    val tailIndex = (countReg - 1).resize(log2Up(depth))
    io.bound := slots(tailIndex).col.resize(indexBits + 1)
  }

  // 检查队首前两项是否严格小于组阈值 threshold
  val firstCanPop = activeReg && io.thresholdKnown && (countReg =/= 0) &&
    (slots(0).col.resize(indexBits + 1) < io.threshold)
  val secondCanPop = firstCanPop && (countReg >= 2) &&
    (slots(1).col.resize(indexBits + 1) < io.threshold)

  // 若上一拍因下游反压而锁住了“只弹 1 项”的决定，则第 2 项 slots(1) 尚未弹出，不能让组阈值越过它
  when(heldReg && !heldSecondReg && (countReg >= 2)) {
    io.bound := slots(1).col.resize(indexBits + 1)
  }

  val popTwoItems = Mux(heldReg, heldSecondReg, secondCanPop)

  io.pop.valid    := (heldReg || firstCanPop) && !io.start
  io.pop.items(0) := slots(0)
  io.pop.items(1) := slots(1)
  when(!popTwoItems) {
    io.pop.items(1).row   := 0
    io.pop.items(1).col   := 0
    io.pop.items(1).value := 0
    io.pop.items(1).task  := 0
    io.pop.items(1).last  := False
  }
  io.pop.mask := Mux(popTwoItems, B"11", B"01")

  // 计算本拍实际弹出的元素数量（0、1 或 2）
  val popCount = UInt(countBits bits)
  popCount := 0
  when(io.pop.fire) {
    popCount := Mux(popTwoItems, U(2, countBits bits), U(1, countBits bits))
  }

  io.push.ready := activeReg && !doneReg && !io.start && ((countReg < depth) || (popCount =/= 0))

  // ---------- 5. 时序逻辑：队列移位、入队与状态更新 ----------
  when(io.pop.valid && !io.pop.ready && !heldReg) {
    heldReg       := True
    heldSecondReg := secondCanPop
  }
  when(io.pop.fire || io.start) {
    heldReg := False
  }

  val insertIndex = countReg - popCount
  for (i <- 0 until depth) {
    when(popCount === 1) {
      if (i + 1 < depth) slots(i) := slots(i + 1)
    }
    when(popCount === 2) {
      if (i + 2 < depth) slots(i) := slots(i + 2)
    }
    when(io.push.fire && (insertIndex === i)) {
      slots(i) := io.push.payload
    }
  }

  countReg := countReg - popCount + io.push.fire.asUInt.resize(countBits)

  when(io.producerComplete && activeReg) {
    doneReg := True
  }
  when(io.start) {
    assert(countReg === 0, "PQueue 启动新任务时队列必须为空")
    countReg  := 0
    activeReg := True
    doneReg   := io.producerComplete
  }
}
