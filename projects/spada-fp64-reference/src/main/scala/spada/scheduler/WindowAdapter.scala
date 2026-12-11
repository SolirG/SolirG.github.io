package spada.scheduler

import spinal.core._
import spinal.lib._

// ============================================================================
// RowLength / Band / MultiplyFeedback / WindowShape：窗口自适应调度相关的数据包
// ============================================================================

/** OffsetScanner 计算出的单行 A 矩阵非零元素个数 */
case class RowLength(indexBits: Int = 32) extends Bundle {
  val row    = UInt(indexBits bits)  // 原始 A 矩阵的行号 m
  val length = UInt(32 bits)         // 该行的非零元素个数（offsets[m+1] - offsets[m]）
  val last   = Bool()                // 是否为整个 A 矩阵的最后一行
}

/** BandPartitioner 划分出的一段特征相似的连续行区域（Band） */
case class Band(indexBits: Int = 32) extends Bundle {
  val start = UInt(indexBits bits)  // 该 Band 的起始行号
  val rows  = UInt(32 bits)         // 该 Band 包含的连续行数
  val last  = Bool()                // 是否为整个 A 矩阵的最后一个 Band
}

/** MPE 完成一个窗口乘法任务后汇报给 WindowAdapter 的耗时反馈包 */
case class MultiplyFeedback() extends Bundle {
  val shapeLog = UInt(2 bits)   // 窗口高度的编码：0 -> alpha=1, 1 -> alpha=2, 2 -> alpha=4, 3 -> alpha=8
  val cycles   = UInt(64 bits)  // 该窗口乘法任务消耗的时钟周期数
}

/** WindowAdapter 输出给 TaskManager 的当前 Pass 窗口形状配置 */
case class WindowShape() extends Bundle {
  val alpha     = UInt(4 bits)  // 窗口高度 alpha（取 1, 2, 4, 8）
  val beta      = UInt(4 bits)  // 窗口宽度 beta（取 8, 4, 2, 1，满足 alpha * beta = 8）
  val profiling = Bool()        // 当前是否仍处于探索采样（Profiling）阶段
}

// ============================================================================
// BandPartitioner：矩阵行区域划分器（对应论文 §5 第一步）
// 功能说明：
//   1. 逐行接收 A 矩阵的行长（length），比较相邻两个非空行的行长。
//   2. 若行长绝对差 > absoluteThreshold（默认 5）或比例 > relativeThreshold（默认 2），
//      则判定稀疏模式发生突变，结束旧 Band 并从当前行开启新 Band。
// ============================================================================
class BandPartitioner(
  indexBits: Int         = 32,
  absoluteThreshold: Int = 5,
  relativeThreshold: Int = 2
) extends Component {
  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val input  = slave(Stream(RowLength(indexBits)))
    val output = master(Stream(Band(indexBits)))
  }

  // ---------- 2. 内部寄存器与输出缓冲队列 ----------
  val bandStartReg    = Reg(UInt(indexBits bits)) init (0)
  val bandRowCountReg = Reg(UInt(32 bits)) init (0)
  val prevLengthReg   = Reg(UInt(32 bits)) init (0)
  val hasPrevNonEmpty = Reg(Bool()) init (False)
  val tailPendingReg  = Reg(Bool()) init (False)
  val tailBandReg     = Reg(Band(indexBits))

  val outQueue = StreamFifo(Band(indexBits), depth = 2)
  io.output << outQueue.io.pop

  // ---------- 3. 组合逻辑：判断当前行是否触发 Band 分界 ----------
  val currLength   = io.input.payload.length
  val largerLen    = Mux(currLength > prevLengthReg, currLength, prevLengthReg)
  val smallerLen   = Mux(currLength > prevLengthReg, prevLengthReg, currLength)
  val absDiff      = largerLen - smallerLen
  val ratioTooBig  = largerLen.resize(34) > (smallerLen.resize(34) * relativeThreshold).resize(34)

  val isBandBoundary = hasPrevNonEmpty && (currLength =/= 0) &&
    ((absDiff > absoluteThreshold) || ratioTooBig)

  io.input.ready        := !tailPendingReg && outQueue.io.push.ready
  outQueue.io.push.valid := tailPendingReg || (io.input.valid && (isBandBoundary || io.input.payload.last))
  outQueue.io.push.payload := tailBandReg

  when(!tailPendingReg) {
    outQueue.io.push.payload.start := Mux(bandRowCountReg === 0, io.input.payload.row, bandStartReg)
    outQueue.io.push.payload.rows  := bandRowCountReg + 1
    outQueue.io.push.payload.last  := io.input.payload.last

    when(isBandBoundary) {
      outQueue.io.push.payload.start := bandStartReg
      outQueue.io.push.payload.rows  := bandRowCountReg
      outQueue.io.push.payload.last  := False
    }
  }

  // ---------- 4. 时序逻辑：更新当前 Band 统计 ----------
  when(tailPendingReg && outQueue.io.push.fire) {
    tailPendingReg := False
  }

  when(io.input.fire) {
    when(bandRowCountReg === 0) {
      bandStartReg := io.input.payload.row
    }
    bandRowCountReg := bandRowCountReg + 1

    when(isBandBoundary) {
      bandStartReg    := io.input.payload.row
      bandRowCountReg := 1
    }

    when(currLength =/= 0) {
      prevLengthReg   := currLength
      hasPrevNonEmpty := True
    }

    when(io.input.payload.last) {
      when(isBandBoundary) {
        tailPendingReg    := True
        tailBandReg.start := io.input.payload.row
        tailBandReg.rows  := 1
        tailBandReg.last  := True
      }
      bandRowCountReg := 0
      hasPrevNonEmpty := False
      prevLengthReg   := 0
    }
  }
}

// ============================================================================
// WindowAdapter：窗口形状运行时自适应器（对应论文 §5 全文）
// 功能说明：
//   1. 将每个 Band 按行数是否 >= 128 分为大 Band（Large Band）和小 Band（Small Band）。
//   2. 用两位编码 shapeIdx（0, 1, 2, 3）对应四种窗口形状：(1x8), (2x4), (4x2), (8x1)。
//   3. 大 Band 先完整试跑全部 4 种形状（Profiling），随后锁定平均耗时最短的形状（Stable）；
//      小 Band 从 1x8 开始依次尝试，一旦发现新形状平均耗时变慢，立即停止探索并切回当前最优。
//   4. 比较平均耗时（sum_i / tasks_i < sum_best / tasks_best）时采用交叉相乘：
//      sum_i * tasks_best < sum_best * tasks_i，巧妙避开昂贵的硬件除法器！
// ============================================================================
class WindowAdapter(largeBandThreshold: Int = 128) extends Component {
  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val startBand = slave(Stream(Band()))
    val feedback  = slave(Flow(MultiplyFeedback()))
    val passEnd   = in(Bool())
    val bandEnd   = in(Bool())
    val shape     = out(WindowShape())
    val busy      = out(Bool())
  }

  // ---------- 2. 内部状态与统计寄存器 ----------
  val busyReg          = Reg(Bool()) init (False)
  val isLargeBandReg   = Reg(Bool()) init (False)
  val shapeIdxReg      = Reg(UInt(2 bits)) init (0)  // 0->(1,8), 1->(2,4), 2->(4,2), 3->(8,1)
  val isExploringReg   = Reg(Bool()) init (True)

  // 四种形状最近一次非空 Pass 的总周期数与总任务数
  val recentCyclesReg  = Vec.fill(4)(Reg(UInt(64 bits)) init (0))
  val recentTasksReg   = Vec.fill(4)(Reg(UInt(32 bits)) init (0))

  // 当前正在运行的 Pass 内的临时累加周期数与任务数
  val currPassCyclesReg = Vec.fill(4)(Reg(UInt(64 bits)) init (0))
  val currPassTasksReg  = Vec.fill(4)(Reg(UInt(32 bits)) init (0))

  // ---------- 3. 组合输出与同拍反馈融合 ----------
  io.startBand.ready := !busyReg
  io.busy            := busyReg
  io.shape.alpha     := (U(1, 4 bits) |<< shapeIdxReg).resized
  io.shape.beta      := (U(8, 4 bits) >> shapeIdxReg).resized
  io.shape.profiling := isExploringReg

  val updatedPassCycles = Vec(UInt(64 bits), 4)
  val updatedPassTasks  = Vec(UInt(32 bits), 4)
  val effectiveCycles   = Vec(UInt(64 bits), 4)
  val effectiveTasks    = Vec(UInt(32 bits), 4)

  for (i <- 0 until 4) {
    updatedPassCycles(i) := currPassCyclesReg(i)
    updatedPassTasks(i)  := currPassTasksReg(i)

    when(io.feedback.valid && (io.feedback.payload.shapeLog === i) && busyReg) {
      updatedPassCycles(i) := currPassCyclesReg(i) + io.feedback.payload.cycles
      updatedPassTasks(i)  := currPassTasksReg(i) + 1
      currPassCyclesReg(i) := updatedPassCycles(i)
      currPassTasksReg(i)  := updatedPassTasks(i)
    }

    effectiveCycles(i) := recentCyclesReg(i)
    effectiveTasks(i)  := recentTasksReg(i)

    when(io.passEnd && busyReg) {
      when(updatedPassTasks(i) =/= 0) {
        effectiveCycles(i) := updatedPassCycles(i)
        effectiveTasks(i)  := updatedPassTasks(i)
        recentCyclesReg(i) := updatedPassCycles(i)
        recentTasksReg(i)  := updatedPassTasks(i)
      }
      currPassCyclesReg(i) := 0
      currPassTasksReg(i)  := 0
    }
  }

  // ---------- 4. 交叉乘法选出平均周期最短的最优形状编号 bestShapeIdx ----------
  var bestShapeIdx: UInt  = U(0, 2 bits)
  var hasValidSample: Bool = effectiveTasks(0) =/= 0

  for (candidateIdx <- 1 until 4) {
    val nextBestIdx   = UInt(2 bits)
    val nextHasSample = Bool()

    // 比较 effectiveCycles(candidateIdx) / effectiveTasks(candidateIdx) < effectiveCycles(bestShapeIdx) / effectiveTasks(bestShapeIdx)
    val isFasterThanBest =
      (effectiveCycles(candidateIdx) * effectiveTasks(bestShapeIdx)) <
        (effectiveCycles(bestShapeIdx) * effectiveTasks(candidateIdx))

    val shouldReplace = (effectiveTasks(candidateIdx) =/= 0) && (!hasValidSample || isFasterThanBest)
    nextBestIdx   := Mux(shouldReplace, U(candidateIdx, 2 bits), bestShapeIdx)
    nextHasSample := hasValidSample || (effectiveTasks(candidateIdx) =/= 0)

    bestShapeIdx   = nextBestIdx
    hasValidSample = nextHasSample
  }

  // ---------- 5. 时序状态更新：启动新 Band 与 Pass 结束切换形状 ----------
  when(io.startBand.fire) {
    busyReg        := True
    shapeIdxReg    := 0
    isExploringReg := True
    isLargeBandReg := io.startBand.payload.rows >= largeBandThreshold
    for (i <- 0 until 4) {
      recentCyclesReg(i)   := 0
      recentTasksReg(i)    := 0
      currPassCyclesReg(i) := 0
      currPassTasksReg(i)  := 0
    }
  }

  when(io.passEnd && busyReg) {
    when(isExploringReg) {
      val prevIdx = (shapeIdxReg - 1).resize(2)
      val degradedFromPrev = (shapeIdxReg =/= 0) &&
        (effectiveTasks(shapeIdxReg) =/= 0) &&
        (effectiveTasks(prevIdx) =/= 0) &&
        ((effectiveCycles(shapeIdxReg) * effectiveTasks(prevIdx)) >
          (effectiveCycles(prevIdx) * effectiveTasks(shapeIdxReg)))

      // 大 Band 试完 4 种（shapeIdxReg === 3）后转入稳定期；小 Band 一旦变慢立即停止探索
      when((shapeIdxReg === 3) || (!isLargeBandReg && degradedFromPrev)) {
        shapeIdxReg    := bestShapeIdx
        isExploringReg := False
      } otherwise {
        shapeIdxReg := shapeIdxReg + 1
      }
    } otherwise {
      when(hasValidSample) {
        shapeIdxReg := bestShapeIdx
      }
    }
  }

  when(io.bandEnd && busyReg) {
    busyReg := False
  }
}
