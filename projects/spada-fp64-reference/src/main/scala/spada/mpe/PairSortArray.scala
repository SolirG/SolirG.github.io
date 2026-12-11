package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// PairCandidates & PairSelection：相邻两条通道共享排序阵列（Sort Array）的数据包
// ============================================================================
case class PairCandidates(indexBits: Int, taskBits: Int) extends Bundle {
  val items        = Vec(SparseElement(indexBits, taskBits), 4)  // 槽 0,1 来自左通道，槽 2,3 来自右通道
  val mask         = Bits(4 bits)                                // 4 个候选槽位各自的有效标志
  val allowSharing = Bool()                                      // 窗口宽度 beta >= 2 时允许跨通道借用计算
}

case class PairSelection(indexBits: Int, taskBits: Int) extends Bundle {
  val items  = Vec(SparseElement(indexBits, taskBits), 2)  // 选出的 2 个将送往左、右乘法器的元素
  val mask   = Bits(2 bits)                                // 选出的 2 个结果是否有效
  val source = Vec(UInt(2 bits), 2)                        // 记录各自来自 0..3 哪个原槽位（用于匹配 scalarA 和出队）
  val shared = Bool()                                      // 本拍是否真正启用了 4 选 2 共享模式
}

// ============================================================================
// PairSortArray：相邻双通道动态负载均衡器（对应论文 Figure 4 左下角 Sort Array）
// 功能说明：
//   1. 当相邻两条通道属于同一个合并组（allowSharing=True 且行号、任务号相同）时，
//      从两条通道提供的共 4 个候选元素中挑出列号（col）最小的 2 个，送给两个乘法器并行计算。
//   2. 当两条通道属于不同行（beta = 1）时，退化为各自从自己的 2 个候选中挑最小的那 1 个。
// ============================================================================
class PairSortArray(indexBits: Int = 32, taskBits: Int = 16) extends Component {
  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val input  = slave(Stream(PairCandidates(indexBits, taskBits)))
    val output = master(Stream(PairSelection(indexBits, taskBits)))
  }

  // ---------- 2. 组合逻辑辅助函数 ----------
  /** 判断两个候选元素是否属于同一任务、同一输出行 */
  def isSameGroup(a: SparseElement, b: SparseElement): Bool =
    (a.row === b.row) && (a.task === b.task)

  /** 从指定的槽位集合 candidateIndices 中选出列号 col 最小的有效槽位编号 */
  def selectMinColSlot(
    candidateIndices: Seq[Int],
    excludedSlot: UInt,
    enableExclude: Bool
  ): (UInt, Bool) = {
    var bestSlot  = U(candidateIndices.head, 2 bits)
    var bestValid = io.input.mask(candidateIndices.head) &&
      (!enableExclude || (excludedSlot =/= candidateIndices.head))

    for (idx <- candidateIndices.tail) {
      val isEligible = io.input.mask(idx) && (!enableExclude || (excludedSlot =/= idx))
      val currentBestCol = io.input.items(bestSlot).col
      val isSmallerCol   = isEligible && (!bestValid || (io.input.items(idx).col < currentBestCol))

      bestSlot  = Mux(isSmallerCol, U(idx, 2 bits), bestSlot)
      bestValid = bestValid || isEligible
    }
    (bestSlot, bestValid)
  }

  // ---------- 3. 共享条件判断与最小项挑选 ----------
  // 检查所有有效候选是否真的具有相同的 row 和 task
  val allValidInSameGroup = (0 until 4).flatMap { i =>
    (i + 1 until 4).map { j =>
      !io.input.mask(i) || !io.input.mask(j) || isSameGroup(io.input.items(i), io.input.items(j))
    }
  }.reduce(_ && _)

  val useSharedMode = io.input.allowSharing && allValidInSameGroup

  // 共享模式（4 选 2）：先从 0..3 选出全场最小项，再排除它选出全场次小项
  val (sharedFirstSlot, sharedFirstValid)   = selectMinColSlot(0 until 4, U(0, 2 bits), False)
  val (sharedSecondSlot, sharedSecondValid) = selectMinColSlot(0 until 4, sharedFirstSlot, sharedFirstValid)

  // 独立模式（各选 1）：左通道从 0,1 中选最小，右通道从 2,3 中选最小
  val (leftBestSlot, leftBestValid)   = selectMinColSlot(Seq(0, 1), U(0, 2 bits), False)
  val (rightBestSlot, rightBestValid) = selectMinColSlot(Seq(2, 3), U(0, 2 bits), False)

  val chosenSlot0 = Mux(useSharedMode, sharedFirstSlot, leftBestSlot)
  val chosenSlot1 = Mux(useSharedMode, sharedSecondSlot, rightBestSlot)

  // ---------- 4. 组装输出并加一拍寄存器缓冲 ----------
  val selectedStream = Stream(PairSelection(indexBits, taskBits))
  selectedStream.valid     := io.input.valid
  io.input.ready           := selectedStream.ready
  selectedStream.items(0)  := io.input.items(chosenSlot0)
  selectedStream.items(1)  := io.input.items(chosenSlot1)
  selectedStream.source(0) := chosenSlot0
  selectedStream.source(1) := chosenSlot1
  selectedStream.mask(0)   := Mux(useSharedMode, sharedFirstValid, leftBestValid)
  selectedStream.mask(1)   := Mux(useSharedMode, sharedSecondValid, rightBestValid)
  selectedStream.shared    := useSharedMode

  io.output << selectedStream.m2sPipe()
}
