package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// PairSortArray：MPE 相邻双通道共享比较选择器（支持全局 4 选 2 或独立 2 × 2 选 1）
// 功能说明：
//   1. 接收左通道（槽 0,1）与右通道（槽 2,3）两颗 BFetcher 队首摆出的共 4 个候选非零元。
//   2. 当 allowSharing 为真且所有有效候选属于同一输出组（row 与 task 均相同）时，
//      进入共享模式执行全局 4 选 2（按列号升序；同列优先保留槽号更小者），让空闲通道借用乘法算力。
//   3. 若跨行/跨任务或关闭共享，则退回独立模式：左通道从槽 0,1 选 1 项，右通道从槽 2,3 选 1 项。
// ============================================================================

/** 相邻两通道送入比较选择器的 4 候选批次包 */
case class PairCandidates(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val items        = Vec(SparseElement(indexBits, taskBits), 4) // 槽 0,1 属左通道；槽 2,3 属右通道
  val mask         = Bits(4 bits)                               // 4 个候选槽各自是否有效的掩码
  val allowSharing = Bool()                                     // 顶层控制：窗口宽度 beta >= 2 时允许跨通道共享
}

/** 比较选择器输出给两条物理 MultiplyLane 的 2 路待乘元素及来源编号 */
case class PairSelection(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val items  = Vec(SparseElement(indexBits, taskBits), 2) // 分别派发给左/右两条乘法通道的元素
  val mask   = Bits(2 bits)                               // 输出槽 0,1 各自是否有效的标志
  val source = Vec(UInt(2 bits), 2)                       // 原候选槽编号 0..3（<2 来自左通道，>=2 来自右通道）
  val shared = Bool()                                     // 本拍实际是否启用了全局 4 选 2 共享模式
}

class PairSortArray(indexBits: Int = 32, taskBits: Int = 16) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(PairCandidates(indexBits, taskBits))) // 上游 4 候选输入流
    val output = master(Stream(PairSelection(indexBits, taskBits))) // 下游 2 路分发输出流
  }

  // ---------- 1. 组兼容性判断：仅当有效候选全部属于同一 (row, task) 时才允许共享 ----------
  def sameGroup(a: SparseElement, b: SparseElement): Bool = {
    (a.row === b.row) && (a.task === b.task)
  }

  // 枚举全部 6 对槽位组合；任意一方为空槽时默认兼容，避免空槽阻断单通道独享算力
  val inPay = io.input.payload
  val allOneGroup = (0 until 4).flatMap { i =>
    (i + 1 until 4).map { j =>
      !inPay.mask(i) || !inPay.mask(j) || sameGroup(inPay.items(i), inPay.items(j))
    }
  }.reduce(_ && _)

  val useShared = inPay.allowSharing && allOneGroup // 同时满足顶层开关与全部有效候选同组才开启共享

  // ---------- 2. 纯组合比较树：从给定槽位列表 indices 中选出列号最小的合法项 ----------
  def winner(indices: Seq[Int], excludeIdx: UInt, useExclude: Bool): (UInt, Bool) = {
    var bestIdx   = U(indices.head, 2 bits) //先将最小列号设置为head
    var bestValid = inPay.mask(indices.head) && (!useExclude || (excludeIdx =/= indices.head)) //有效标志
    for (i <- indices.tail) {
      val eligible = inPay.mask(i) && (!useExclude || (excludeIdx =/= i))
      val bestCol  = inPay.items(bestIdx).col
      // 使用严格小于（<）：列号相同时保留先到的小索引槽，维持各队列内部严格的 FIFO 次序
      val takeNew  = eligible && (!bestValid || (inPay.items(i).col < bestCol))
      bestIdx   = Mux(takeNew, U(i, 2 bits), bestIdx)
      bestValid = bestValid || eligible
    }
    (bestIdx, bestValid)
  }

  // 共享模式：第 1 轮在 0..3 中找全局最小；第 2 轮屏蔽第 1 名槽位后再找次小
  val (sharedFirstIdx, sharedFirstValid)   = winner(0 until 4, U(0, 2 bits), False)
  val (sharedSecondIdx, sharedSecondValid) = winner(0 until 4, sharedFirstIdx, sharedFirstValid)

  // 独立模式：左通道只看 0,1；右通道只看 2,3，保证跨组数据严格隔离
  val (leftOnlyIdx, leftOnlyValid)   = winner(Seq(0, 1), U(0, 2 bits), False)
  val (rightOnlyIdx, rightOnlyValid) = winner(Seq(2, 3), U(0, 2 bits), False)

  // ---------- 3. 模式选通与单拍 m2sPipe() 寄存锁存 ----------
  val chosenIdx0   = Mux(useShared, sharedFirstIdx, leftOnlyIdx)
  val chosenIdx1   = Mux(useShared, sharedSecondIdx, rightOnlyIdx)
  val chosenValid0 = Mux(useShared, sharedFirstValid, leftOnlyValid)
  val chosenValid1 = Mux(useShared, sharedSecondValid, rightOnlyValid) // 当仅 1 项有效时 mask(1) 必须保持 False

  val selected = Stream(PairSelection(indexBits, taskBits))
  selected.valid             := io.input.valid
  io.input.ready             := selected.ready
  selected.payload.items(0)  := inPay.items(chosenIdx0)
  selected.payload.items(1)  := inPay.items(chosenIdx1)
  selected.payload.source(0) := chosenIdx0
  selected.payload.source(1) := chosenIdx1
  selected.payload.mask(0)   := chosenValid0
  selected.payload.mask(1)   := chosenValid1
  selected.payload.shared    := useShared

  io.output << selected.m2sPipe() // 出口打 1 拍触发器，切断下游乘法反压直通 BFetcher 队列的组合路径
}


