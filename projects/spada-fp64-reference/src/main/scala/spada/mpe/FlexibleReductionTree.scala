package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Fp64Add

// ============================================================================
// ReductionStep：可配置归约树单层流水线的中间数据包
// ============================================================================
case class ReductionStep(indexBits: Int, taskBits: Int, nodeCount: Int) extends Bundle {
  val batch      = BitonicOutput(indexBits, taskBits)  // 当前层的 16 个元素及有效掩码
  val combine    = Bits(nodeCount bits)                // 本层每个加法节点是否触发合并
  val targetSlot = Vec(UInt(4 bits), nodeCount)        // 合并后的和写回哪个槽位（右半区首个有效槽位）
  val mergedLast = Bits(nodeCount bits)                // 合并后的结束标记 last
}

// ============================================================================
// FlexibleReductionTree：4 层可配置归约树（对应论文 Figure 4 中间与 Figure 5）
// 功能说明：
//   1. 接收 BitonicNetwork 排好序的 16 个元素（相同 task、row、col 的元素一定相邻）。
//   2. 共有 4 层加法树（节点数依次为 8、4、2、1，共 15 个真实 Fp64Add 加法器）。
//   3. 每一层的每个二叉树节点覆盖宽度为 width（2、4、8、16）的区间：
//      - 找到左半区的【最后一个有效元素】leftIdx 和右半区的【第一个有效元素】rightIdx；
//      - 若它们都有效、未跨越当前 beta 分组边界、且 (task, row, col) 完全相同，
//        就用浮点加法器把它们相加，结果放入 rightIdx，并把 leftIdx 的有效掩码清 0！
// ============================================================================
class FlexibleReductionTree(
  indexBits: Int    = 32,
  taskBits: Int     = 16,
  adderLatency: Int = 4
) extends Component {
  require(adderLatency >= 1, "归约树浮点加法器流水线级数必须至少为 1")

  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val input  = slave(Stream(BitonicOutput(indexBits, taskBits)))
    val output = master(Stream(BitonicOutput(indexBits, taskBits)))
    val idle   = out(Bool())  // 输入无数据且 4 层流水线全部排空时为 True
  }

  // ---------- 2. 辅助判断函数 ----------
  /** 判断两个稀疏元素是否属于同一个位置（同一任务、同一行、同一列） */
  def hasSamePosition(a: SparseElement, b: SparseElement): Bool =
    (a.row === b.row) && (a.task === b.task) && (a.col === b.col)

  // 入口合法性过滤
  val isLegalBeta = (io.input.beta === 1) || (io.input.beta === 2) ||
    (io.input.beta === 4) || (io.input.beta === 8)
  val entryStream = Stream(BitonicOutput(indexBits, taskBits))
  entryStream.valid   := io.input.valid && isLegalBeta
  entryStream.payload := io.input.payload
  io.input.ready      := entryStream.ready && isLegalBeta

  // ---------- 3. 逐层搭建 4 级归约流水线（width = 2, 4, 8, 16） ----------
  val stageValidFlags = Vec(Bool(), 4)
  var currentStage    = entryStream

  for ((spanWidth, levelIdx) <- Seq(2, 4, 8, 16).zipWithIndex) {
    val nodeCount    = 16 / spanWidth
    val preparedStep = Stream(ReductionStep(indexBits, taskBits, nodeCount))

    preparedStep.batch.beta := currentStage.beta
    for (i <- 0 until 16) {
      preparedStep.batch.items(i)  := currentStage.items(i)
      preparedStep.batch.source(i) := currentStage.source(i)
    }

    val removeMask = Vec(Bool(), 16)

    // 例化本层的 nodeCount 个四级浮点加法器并决定每个节点是否合并左右边界
    val levelAdders = (0 until nodeCount).map { nodeIdx =>
      val startSlot = nodeIdx * spanWidth
      val midSlot   = startSlot + spanWidth / 2
      val endSlot   = startSlot + spanWidth

      // 寻找左半区 [startSlot, midSlot) 中最靠右的有效槽位 leftRep
      var leftRep = U(startSlot, 4 bits)
      for (i <- startSlot until midSlot) {
        leftRep = Mux(currentStage.mask(i), U(i, 4 bits), leftRep)
      }

      // 寻找右半区 [midSlot, endSlot) 中最靠左的有效槽位 rightRep
      var rightRep = U(midSlot, 4 bits)
      for (i <- (midSlot until endSlot).reverse) {
        rightRep = Mux(currentStage.mask(i), U(i, 4 bits), rightRep)
      }

      val leftHasValid  = currentStage.mask(midSlot - 1 downto startSlot).orR
      val rightHasValid = currentStage.mask(endSlot - 1 downto midSlot).orR

      // 只有当 2 * beta >= spanWidth（即 beta >= spanWidth / 2）时，左右半区才属于同一个合并组
      val withinSameGroup = currentStage.beta >= (spanWidth / 2)
      val shouldCombine   = leftHasValid && rightHasValid && withinSameGroup &&
        hasSamePosition(currentStage.items(leftRep), currentStage.items(rightRep))

      preparedStep.combine(nodeIdx)    := shouldCombine
      preparedStep.targetSlot(nodeIdx) := rightRep
      preparedStep.mergedLast(nodeIdx) := currentStage.items(leftRep).last || currentStage.items(rightRep).last

      for (i <- startSlot until endSlot) {
        if (i < midSlot) {
          removeMask(i) := shouldCombine && (leftRep === i)
        } else {
          removeMask(i) := False
        }
      }

      val fpAdder = new Fp64Add(latency = adderLatency)
      fpAdder.io.input.a := currentStage.items(leftRep).value
      fpAdder.io.input.b := currentStage.items(rightRep).value
      fpAdder
    }

    val allInputsReady = preparedStep.ready && levelAdders.map(_.io.input.ready).reduce(_ && _)
    currentStage.ready := allInputsReady
    preparedStep.valid := currentStage.valid && allInputsReady
    for (fpAdder <- levelAdders) {
      fpAdder.io.input.valid := currentStage.valid && allInputsReady
    }

    for (i <- 0 until 16) {
      preparedStep.batch.mask(i) := currentStage.mask(i) && !removeMask(i)
    }

    // 元数据走过与浮点加法器完全一致的 adderLatency 级 m2sPipe 寄存器，保持严格锁步对齐
    var pipedMetadata = preparedStep
    for (_ <- 0 until adderLatency) {
      pipedMetadata = pipedMetadata.m2sPipe()
    }
    val nextStage       = Stream(BitonicOutput(indexBits, taskBits))
    val allOutputsValid = pipedMetadata.valid && levelAdders.map(_.io.output.valid).reduce(_ && _)
    val inFlightReg     = Reg(UInt(log2Up(adderLatency + 1) bits)) init (0)

    nextStage.valid     := allOutputsValid
    nextStage.payload   := pipedMetadata.batch
    pipedMetadata.ready := nextStage.ready && allOutputsValid
    inFlightReg         := inFlightReg +
      currentStage.fire.asUInt.resize(inFlightReg.getWidth) -
      nextStage.fire.asUInt.resize(inFlightReg.getWidth)
    stageValidFlags(levelIdx) := inFlightReg =/= 0

    for ((fpAdder, nodeIdx) <- levelAdders.zipWithIndex) {
      fpAdder.io.output.ready := nextStage.ready && allOutputsValid
      for (i <- 0 until 16) {
        when(pipedMetadata.combine(nodeIdx) && (pipedMetadata.targetSlot(nodeIdx) === i)) {
          nextStage.items(i).value := fpAdder.io.output.payload
          nextStage.items(i).last  := pipedMetadata.mergedLast(nodeIdx)
        }
      }
    }

    currentStage = nextStage
  }

  // ---------- 4. 出口整理：确保每组每行的结束标志 last 落在该组最后一个有效元素上 ----------
  io.output.valid    := currentStage.valid
  currentStage.ready := io.output.ready
  io.output.beta     := currentStage.beta
  io.output.mask     := currentStage.mask

  def inSameBetaGroup(slotA: Int, slotB: Int): Bool =
    Seq(1, 2, 4, 8).map { betaVal =>
      (currentStage.beta === betaVal) && Bool(slotA / (2 * betaVal) == slotB / (2 * betaVal))
    }.reduce(_ || _)

  for (i <- 0 until 16) {
    io.output.source(i)       := currentStage.source(i)
    io.output.items(i).row    := currentStage.items(i).row
    io.output.items(i).task   := currentStage.items(i).task
    io.output.items(i).col    := currentStage.items(i).col
    io.output.items(i).value  := currentStage.items(i).value

    val groupHasLast = (0 until 16).map { j =>
      currentStage.mask(j) && currentStage.items(j).last && inSameBetaGroup(i, j) &&
      (currentStage.items(i).row === currentStage.items(j).row) &&
      (currentStage.items(i).task === currentStage.items(j).task)
    }.reduce(_ || _)

    val laterValidInGroup = (i + 1 until 16).map { j =>
      currentStage.mask(j) && inSameBetaGroup(i, j) &&
      (currentStage.items(i).row === currentStage.items(j).row) &&
      (currentStage.items(i).task === currentStage.items(j).task)
    }
    val isLastValidInGroup = if (laterValidInGroup.isEmpty) True else !laterValidInGroup.reduce(_ || _)

    io.output.items(i).last := currentStage.mask(i) && groupHasLast && isLastValidInGroup
  }

  io.idle := !io.input.valid && !stageValidFlags.asBits.orR
}
