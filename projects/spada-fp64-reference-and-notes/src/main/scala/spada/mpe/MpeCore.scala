package spada.mpe

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common._
import spada.memory.RowWriter
import spada.scheduler.PsumDescriptor

// ============================================================================
// MpeTaskEnvelope / MpeDoneRecord / MpeTaskFeedback / MpeWritebackContext
// ============================================================================

/** MPE 前端任务入队信封：将窗口乘法任务与其所属 Pass 槽位及代次绑定传输 */
case class MpeTaskEnvelope(indexBits: Int, taskBits: Int) extends Bundle {
  val task     = MultiplyTask(8, indexBits, taskBits)
  val passSlot = UInt(3 bits)
  val passGen  = UInt(2 bits)
}

/** MPE 核心完成单个窗口任务所有批次归约后的完工握手包 */
case class MpeDoneRecord(taskBits: Int) extends Bundle {
  val task   = UInt(taskBits bits) // 已排空归约树的窗口任务编号
  val cycles = UInt(64 bits)       // 该窗口任务在 MPE 内实际消耗并锁存的稳定时钟周期数
}

/** MpeEngine 带 Pass 身份归属与流控反压的窗口耗时反馈包 */
case class MpeTaskFeedback(taskBits: Int) extends Bundle {
  val task     = UInt(taskBits bits)
  val shapeLog = UInt(2 bits)
  val cycles   = UInt(64 bits)
  val passSlot = UInt(3 bits)
  val passGen  = UInt(2 bits)
}

/** MpeEngine 前端预准备完毕、送往后端写回阶段的上下文包 */
case class MpeWritebackContext(indexBits: Int, taskBits: Int) extends Bundle {
  val task      = MultiplyTask(8, indexBits, taskBits)
  val passSlot  = UInt(3 bits)
  val passGen   = UInt(2 bits)
  val capacity  = UInt(32 bits)
  val columns   = UInt(indexBits bits)
  val groupMask = Bits(8 bits)
  val groupRows = Vec(UInt(indexBits bits), 8)
  val pages     = Vec(UInt(64 bits), 8)
}

// ============================================================================
// Mpe：支持跨任务前后端流水重叠的 8 通道乘法处理单元核心（对应论文 Figure 4）
// 数据流向：
//   前端取数乘积段：8 x BFetcher -> 4 x PairSortArray -> 8 x MultiplyLane -> 8 x PQueue (+ GroupThreshold)
//   后端排序归约段：16 宽 BitonicNetwork -> 16 宽 FlexibleReductionTree -> 输出合并后的批次
// 跨任务重叠机制：
//   当前窗口任务前端 PQueue 一旦排空送入双调网络，前端立即弹出下一窗口任务预取 B 行并计算乘积，
//   与仍在双调网络及 4 层归约树中流水的上一窗口任务完全并行重叠！
// ============================================================================
class Mpe(
  indexBits: Int   = 32,
  taskBits: Int    = 16,
  pQueueDepth: Int = 8,
  fetchDepth: Int  = 4
) extends Component {
  val maxInFlightTasks = 8
  val slotBits         = log2Up(maxInFlightTasks)

  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val task            = slave(Stream(MultiplyTask(8, indexBits, taskBits)))
    val passSlot        = in(UInt(3 bits))
    val passGen         = in(UInt(2 bits))
    val memoryRequests  = Vec(master(Stream(MemoryRequest(16, indexBits))), 8)
    val memoryResponses = Vec(slave(Stream(MemoryResponse(16))), 8)
    val output          = master(Stream(BitonicOutput(indexBits, taskBits)))
    val done            = master(Stream(MpeDoneRecord(taskBits)))
    val busy            = out(Bool())
    val failed          = out(Bool())
  }

  // ---------- 2. 子模块与在途任务跟踪槽寄存器 ----------
  val taskQueue          = StreamFifo(MpeTaskEnvelope(indexBits, taskBits), depth = 2, latency = 1)
  val currentTaskReg     = Reg(MultiplyTask(8, indexBits, taskBits))
  val currentPassSlotReg = Reg(UInt(3 bits)) init (0)
  val currentPassGenReg  = Reg(UInt(2 bits)) init (0)
  val activeReg          = Reg(Bool()) init (False)
  val laneLaunchedReg    = Reg(Bits(8 bits)) init (0)
  val pairPendingReg     = Vec.fill(4)(Reg(Bool()) init (False))
  val pairFinishedReg    = Vec.fill(4)(Reg(Bool()) init (False))

  // 记录最多 8 个同时处于前端或后端归约流水线中的窗口任务，实现精确批次定界与耗时锁存
  val clockCyclesReg      = Reg(UInt(64 bits)) init (0)
  val frontSlotReg        = Reg(UInt(slotBits bits)) init (0)
  val outSlotReg          = Reg(UInt(slotBits bits)) init (0)
  val slotValidReg        = Vec.fill(maxInFlightTasks)(Reg(Bool()) init (False))
  val slotFrontDoneReg    = Vec.fill(maxInFlightTasks)(Reg(Bool()) init (False))
  val slotTaskReg         = Vec.fill(maxInFlightTasks)(Reg(UInt(taskBits bits)) init (0))
  val slotPassSlotReg     = Vec.fill(maxInFlightTasks)(Reg(UInt(3 bits)) init (0))
  val slotPassGenReg      = Vec.fill(maxInFlightTasks)(Reg(UInt(2 bits)) init (0))
  val slotStartCycleReg   = Vec.fill(maxInFlightTasks)(Reg(UInt(64 bits)) init (0))
  val slotTotalBatchesReg = Vec.fill(maxInFlightTasks)(Reg(UInt(32 bits)) init (0))
  val slotOutBatchesReg   = Vec.fill(maxInFlightTasks)(Reg(UInt(32 bits)) init (0))
  val doneLatchedReg      = Reg(Bool()) init (False)
  val doneCyclesReg       = Reg(UInt(64 bits)) init (0)

  val bFetchers     = (0 until 8).map(_ => new BFetcher(fetchDepth, indexBits, taskBits))
  val multiplyLanes = (0 until 8).map(_ => new MultiplyLane(4, indexBits, taskBits))
  val pQueues       = (0 until 8).map(_ => new PQueue(pQueueDepth, indexBits, taskBits))
  val pairSelectors = (0 until 4).map(_ => new PairSortArray(indexBits, taskBits))
  val groupThresh   = new GroupThreshold(8, indexBits)
  val bitonicNet    = new BitonicNetwork(indexBits, taskBits)
  val reductionTree = new FlexibleReductionTree(indexBits, taskBits)

  // ---------- 3. 任务接收与通道级连接 ----------
  clockCyclesReg := clockCyclesReg + 1

  val fatal = bFetchers.map(_.io.failed).reduce(_ || _)
  io.failed := fatal

  taskQueue.io.push.valid            := io.task.valid && !fatal
  taskQueue.io.push.payload.task     := io.task.payload
  taskQueue.io.push.payload.passSlot := io.passSlot
  taskQueue.io.push.payload.passGen  := io.passGen
  io.task.ready                      := taskQueue.io.push.ready && !fatal
  taskQueue.io.pop.ready             := !activeReg && !slotValidReg(frontSlotReg) && !fatal

  val startNewTask = taskQueue.io.pop.fire
  io.busy          := activeReg || (taskQueue.io.occupancy =/= 0) || slotValidReg.asBits.orR
  groupThresh.io.beta := currentTaskReg.beta

  for (laneIdx <- 0 until 8) {
    io.memoryRequests(laneIdx) << bFetchers(laneIdx).io.cmd
    bFetchers(laneIdx).io.rsp  << io.memoryResponses(laneIdx)

    bFetchers(laneIdx).io.start.valid   := activeReg && !laneLaunchedReg(laneIdx) && currentTaskReg.mask(laneIdx) && !fatal
    bFetchers(laneIdx).io.start.payload := currentTaskReg.lanesData(laneIdx)

    pQueues(laneIdx).io.start            := startNewTask
    pQueues(laneIdx).io.producerComplete := False
    pQueues(laneIdx).io.push             << multiplyLanes(laneIdx).io.output

    groupThresh.io.laneKnown(laneIdx)   := pQueues(laneIdx).io.boundKnown
    groupThresh.io.laneBound(laneIdx)   := pQueues(laneIdx).io.bound
    pQueues(laneIdx).io.thresholdKnown  := groupThresh.io.thresholdKnown(laneIdx)
    pQueues(laneIdx).io.threshold       := groupThresh.io.threshold(laneIdx)

    when(bFetchers(laneIdx).io.start.fire) {
      laneLaunchedReg(laneIdx) := True
    }
  }

  // ---------- 4. 相邻双通道负载均衡（BFetcher <-> PairSortArray <-> MultiplyLane） ----------
  for (pairIdx <- 0 until 4) {
    val leftLane  = pairIdx * 2
    val rightLane = leftLane + 1
    val selector  = pairSelectors(pairIdx)
    val canShare  = currentTaskReg.beta =/= 1

    val candMask  = bFetchers(rightLane).io.candidates.mask ## bFetchers(leftLane).io.candidates.mask
    val candCount = candMask.asBools.map(_.asUInt.resize(3)).reduce(_ + _)

    val fetchBothDone =
      (!currentTaskReg.mask(leftLane)  || bFetchers(leftLane).io.completed) &&
      (!currentTaskReg.mask(rightLane) || bFetchers(rightLane).io.completed)
    val bothLaunched = laneLaunchedReg(leftLane) && laneLaunchedReg(rightLane)

    val leftLookaheadReady  = !currentTaskReg.mask(leftLane)  || bFetchers(leftLane).io.candidates.mask(1)  || bFetchers(leftLane).io.completed
    val rightLookaheadReady = !currentTaskReg.mask(rightLane) || bFetchers(rightLane).io.candidates.mask(1) || bFetchers(rightLane).io.completed

    val enoughCandidates = (candCount =/= 0) &&
      (!canShare || (((candCount >= 2) || fetchBothDone) && leftLookaheadReady && rightLookaheadReady))

    selector.io.input.valid        := activeReg && bothLaunched && !pairPendingReg(pairIdx) && !pairFinishedReg(pairIdx) && enoughCandidates && !fatal
    selector.io.input.mask         := candMask
    selector.io.input.allowSharing := canShare
    for (j <- 0 until 2) {
      selector.io.input.items(j)     := bFetchers(leftLane).io.candidates.items(j)
      selector.io.input.items(j + 2) := bFetchers(rightLane).io.candidates.items(j)
    }

    val leftMulReady  = !selector.io.output.mask(0) || multiplyLanes(leftLane).io.input.ready
    val rightMulReady = !selector.io.output.mask(1) || multiplyLanes(rightLane).io.input.ready
    selector.io.output.ready := activeReg && pairPendingReg(pairIdx) && leftMulReady && rightMulReady && !fatal

    for (j <- 0 until 2) {
      val targetLane = leftLane + j
      val otherReady = if (j == 0) rightMulReady else leftMulReady
      multiplyLanes(targetLane).io.input.valid :=
        activeReg && pairPendingReg(pairIdx) && selector.io.output.valid &&
        selector.io.output.mask(j) && otherReady && !fatal
      multiplyLanes(targetLane).io.input.element := selector.io.output.items(j)
      multiplyLanes(targetLane).io.input.scalarA := Mux(
        selector.io.output.source(j) < 2,
        bFetchers(leftLane).io.scalarA,
        bFetchers(rightLane).io.scalarA
      )
    }

    bFetchers(leftLane).io.consumeCount  := 0
    bFetchers(rightLane).io.consumeCount := 0
    when(selector.io.output.fire) {
      bFetchers(leftLane).io.consumeCount :=
        (selector.io.output.mask(0) && (selector.io.output.source(0) < 2)).asUInt.resize(2) +
        (selector.io.output.mask(1) && (selector.io.output.source(1) < 2)).asUInt.resize(2)
      bFetchers(rightLane).io.consumeCount :=
        (selector.io.output.mask(0) && (selector.io.output.source(0) >= 2)).asUInt.resize(2) +
        (selector.io.output.mask(1) && (selector.io.output.source(1) >= 2)).asUInt.resize(2)
      pairPendingReg(pairIdx) := False
    }
    when(selector.io.input.fire) {
      pairPendingReg(pairIdx) := True
    }

    val pairAllProduced = activeReg && bothLaunched && !pairFinishedReg(pairIdx) && !pairPendingReg(pairIdx) &&
      !selector.io.output.valid && !bFetchers(leftLane).io.busy && !bFetchers(rightLane).io.busy &&
      !multiplyLanes(leftLane).io.busy && !multiplyLanes(rightLane).io.busy
    when(pairAllProduced) {
      pairFinishedReg(pairIdx)               := True
      pQueues(leftLane).io.producerComplete  := True
      pQueues(rightLane).io.producerComplete := True
    }
  }

  // ---------- 5. 收集 8 个 PQueue 输出送入双调排序与归约树，前端提前解锁下一任务 ----------
  val batchMask       = Bits(16 bits)
  val collectedBatch  = BitonicInput(indexBits, taskBits)
  val batchValidReg   = Reg(Bool()) init (False)
  val batchPayloadReg = Reg(BitonicInput(indexBits, taskBits))
  val canCollectNext  = !batchValidReg || bitonicNet.io.input.ready

  for (laneIdx <- 0 until 8; slotIdx <- 0 until 2) {
    batchMask(2 * laneIdx + slotIdx) := pQueues(laneIdx).io.pop.valid && pQueues(laneIdx).io.pop.mask(slotIdx)
  }
  collectedBatch.beta := currentTaskReg.beta
  collectedBatch.mask := batchMask

  bitonicNet.io.input.valid   := batchValidReg
  bitonicNet.io.input.payload := batchPayloadReg

  val batchCollectedNow = canCollectNext && activeReg && batchMask.orR && !fatal
  when(canCollectNext) {
    batchValidReg := activeReg && batchMask.orR && !fatal
    when(batchCollectedNow) {
      batchPayloadReg                   := collectedBatch
      slotTotalBatchesReg(frontSlotReg) := slotTotalBatchesReg(frontSlotReg) + 1
    }
  }

  for (laneIdx <- 0 until 8) {
    pQueues(laneIdx).io.pop.ready := canCollectNext && activeReg && !fatal
    for (slotIdx <- 0 until 2) {
      val flatIdx = 2 * laneIdx + slotIdx
      collectedBatch.items(flatIdx).row   := pQueues(laneIdx).io.pop.items(slotIdx).row
      collectedBatch.items(flatIdx).col   := pQueues(laneIdx).io.pop.items(slotIdx).col
      collectedBatch.items(flatIdx).value := pQueues(laneIdx).io.pop.items(slotIdx).value
      collectedBatch.items(flatIdx).task  := pQueues(laneIdx).io.pop.items(slotIdx).task
      collectedBatch.items(flatIdx).last  := False
    }
  }

  // 当某个合并组的所有通道都已生产结束且本批刚好取空所有队列时，给该组最后一个有效项打上 last 标记
  for (betaVal <- Seq(1, 2, 4, 8); groupBase <- 0 until 8 by betaVal) {
    val groupDrainedNow = (groupBase until (groupBase + betaVal)).map { laneIdx =>
      val popSize = Mux(
        pQueues(laneIdx).io.pop.valid,
        Mux(
          pQueues(laneIdx).io.pop.mask(1),
          U(2, log2Up(pQueueDepth + 1) bits),
          U(1, log2Up(pQueueDepth + 1) bits)
        ),
        U(0, log2Up(pQueueDepth + 1) bits)
      )
      pQueues(laneIdx).io.complete && (pQueues(laneIdx).io.occupancy === popSize)
    }.reduce(_ && _)

    when((currentTaskReg.beta === betaVal) && groupDrainedNow) {
      for (n <- (2 * groupBase) until (2 * (groupBase + betaVal))) {
        val noLaterValid = ((n + 1) until (2 * (groupBase + betaVal)))
          .map(k => !batchMask(k))
          .foldLeft(True: Bool)(_ && _)
        collectedBatch.items(n).last := batchMask(n) && noLaterValid
      }
    }
  }

  reductionTree.io.input << bitonicNet.io.output

  // 前端一旦将本任务所有批次推入双调排序网络，立即释放 activeReg 接纳下一窗口任务预取与乘加
  val frontEndDrained = activeReg && pairFinishedReg.reduce(_ && _) &&
    pQueues.map(q => q.io.occupancy === 0).reduce(_ && _) && !batchValidReg && !fatal

  when(frontEndDrained) {
    slotFrontDoneReg(frontSlotReg) := True
    frontSlotReg                   := frontSlotReg + 1
    activeReg                      := False
  }

  // 后端按在途任务队列顺序吐出属于 outSlotReg 的批次，并在该任务批次全部吐完后握手发出 done
  val headExpectsBatch = slotValidReg(outSlotReg) &&
    (!slotFrontDoneReg(outSlotReg) || (slotOutBatchesReg(outSlotReg) < slotTotalBatchesReg(outSlotReg)))

  io.output.valid               := reductionTree.io.output.valid && headExpectsBatch && !fatal
  io.output.payload             := reductionTree.io.output.payload
  reductionTree.io.output.ready := io.output.ready && headExpectsBatch && !fatal

  when(io.output.fire) {
    slotOutBatchesReg(outSlotReg) := slotOutBatchesReg(outSlotReg) + 1
  }

  val rawElapsed      = clockCyclesReg - slotStartCycleReg(outSlotReg)
  val computedCycles  = Mux(rawElapsed === 0, U(1, 64 bits), rawElapsed)
  val headCompleteNow = slotValidReg(outSlotReg) && slotFrontDoneReg(outSlotReg) &&
    (slotOutBatchesReg(outSlotReg) === slotTotalBatchesReg(outSlotReg)) && !fatal

  when(fatal) {
    doneLatchedReg := False
  } elsewhen (headCompleteNow && !doneLatchedReg && !io.done.ready) {
    doneLatchedReg := True
    doneCyclesReg  := computedCycles
  }

  io.done.valid          := headCompleteNow
  io.done.payload.task   := slotTaskReg(outSlotReg)
  io.done.payload.cycles := Mux(doneLatchedReg, doneCyclesReg, computedCycles)

  when(io.done.fire) {
    doneLatchedReg           := False
    slotValidReg(outSlotReg) := False
    outSlotReg               := outSlotReg + 1
  }

  when(startNewTask) {
    currentTaskReg                    := taskQueue.io.pop.payload.task
    currentPassSlotReg                := taskQueue.io.pop.payload.passSlot
    currentPassGenReg                 := taskQueue.io.pop.payload.passGen
    activeReg                         := True
    laneLaunchedReg                   := ~taskQueue.io.pop.payload.task.mask
    slotValidReg(frontSlotReg)        := True
    slotFrontDoneReg(frontSlotReg)    := False
    slotTaskReg(frontSlotReg)         := taskQueue.io.pop.payload.task.task
    slotPassSlotReg(frontSlotReg)     := taskQueue.io.pop.payload.passSlot
    slotPassGenReg(frontSlotReg)      := taskQueue.io.pop.payload.passGen
    slotStartCycleReg(frontSlotReg)   := clockCyclesReg
    slotTotalBatchesReg(frontSlotReg) := U(0, 32 bits)
    slotOutBatchesReg(frontSlotReg)   := U(0, 32 bits)
    for (pairIdx <- 0 until 4) {
      pairPendingReg(pairIdx)  := False
      pairFinishedReg(pairIdx) := False
    }
  }

  // 仿真可观测信号：区分 B 读握手、乘法输入握手、排序/归约待交付批次与本拍实际无反压推进
  io.done.simPublic()
  val obsFrontActive            = activeReg.simPublic()
  val obsFrontPassSlot          = currentPassSlotReg.simPublic()
  val obsBReadFire              = bFetchers.map(_.io.cmd.fire).reduce(_ || _).simPublic()
  val obsMulInputFire           = multiplyLanes.map(_.io.input.fire).reduce(_ || _).simPublic()
  val obsSortReducePendingMask  = Bits(8 bits).simPublic()
  val obsSortReduceSteppingMask = Bits(8 bits).simPublic()
  val pipeUnstalled             = !reductionTree.io.output.valid || reductionTree.io.output.ready
  for (p <- 0 until 8) {
    val pendingForSlot = (0 until maxInFlightTasks).map { t =>
      slotValidReg(t) && (slotPassSlotReg(t) === p) && (slotOutBatchesReg(t) < slotTotalBatchesReg(t))
    }.reduce(_ || _)
    obsSortReducePendingMask(p)  := pendingForSlot
    obsSortReduceSteppingMask(p) := pendingForSlot && pipeUnstalled
  }
}

// ============================================================================
// MpeEngine：前端预分配投递与后端 8 路 RowWriter 写回双段流水重叠的完整 MPE 引擎
// 跨任务/跨 Pass 重叠机制：
//   1. 前端 Prep 状态机负责接收下一窗口任务（携带 Pass 槽位与代次）、预申请输出页面并原子压入 Mpe 与 wbQueue；
//   2. 后端 Writeback 状态机负责驱动 8 个 RowWriter 将上一窗口输出写入全局缓存并汇报 PsumDescriptor；
//   3. 耗时反馈采用带反压的 16 深 feedbackQueue（Stream），一旦 MPE 核心归约完成立即入队，绝不丢包且不阻塞前端重叠！
// ============================================================================
class MpeEngine(
  indexBits: Int   = 32,
  taskBits: Int    = 16,
  tagBits: Int     = 16,
  pQueueDepth: Int = 8,
  fetchDepth: Int  = 4
) extends Component {
  require(tagBits == 16)

  val io = new Bundle {
    val task             = slave(Stream(MultiplyTask(8, indexBits, taskBits)))
    val taskSlot         = in(UInt(3 bits))
    val taskGen          = in(UInt(2 bits))
    val page             = slave(Stream(UInt(64 bits)))
    val capacityElements = in(UInt(32 bits))
    val columnLimit      = in(UInt(indexBits bits))
    val memoryRequests   = Vec(master(Stream(MemoryRequest(tagBits, indexBits))), 16)
    val memoryResponses  = Vec(slave(Stream(MemoryResponse(tagBits))), 16)
    val output           = master(Stream(PsumDescriptor(indexBits)))
    val done             = master(Flow(UInt(taskBits bits)))
    val doneSlot         = out(UInt(3 bits))
    val doneGen          = out(UInt(2 bits))
    val feedback         = master(Stream(MpeTaskFeedback(taskBits)))
    val busy             = out(Bool())
    val failed           = out(Bool())
  }

  object PrepState extends SpinalEnum {
    val IDLE, ALLOCATE_PAGES, SUBMIT, FAILED = newElement()
  }
  object WbState extends SpinalEnum {
    val IDLE, START_WRITERS, RUN, FAILED = newElement()
  }

  // 前端预准备寄存器
  val prepStateReg      = Reg(PrepState()) init (PrepState.IDLE)
  val prepCtxReg        = Reg(MpeWritebackContext(indexBits, taskBits))
  val prepAllocatedReg  = Reg(Bits(8 bits)) init (0)
  val prepAllocGroupReg = Reg(UInt(4 bits)) init (0)

  // 前后端解耦队列、无损反馈队列与后端写回寄存器
  val wbQueue          = StreamFifo(MpeWritebackContext(indexBits, taskBits), depth = 4)
  val feedbackQueue    = StreamFifo(MpeTaskFeedback(taskBits), depth = 16)
  val wbStateReg       = Reg(WbState()) init (WbState.IDLE)
  val wbCtxReg         = Reg(MpeWritebackContext(indexBits, taskBits))
  val writerStartedReg = Reg(Bits(8 bits)) init (0)
  val descEmittedReg   = Reg(Bits(8 bits)) init (0)
  val mpeFinishedReg   = Reg(Bool()) init (False)
  val batchReg         = Reg(BitonicOutput(indexBits, taskBits))
  val batchValidReg    = Reg(Bool()) init (False)
  val remainingMaskReg = Reg(Bits(16 bits)) init (0)
  val failureReg       = Reg(Bool()) init (False)

  val mpe     = new Mpe(indexBits, taskBits, pQueueDepth, fetchDepth)
  val writers = Array.fill(8)(new RowWriter(indexBits, taskBits, tagBits))

  // ---------- 1. 前端：接收下一窗口任务、合法性校验与预分配输出页面 ----------
  val proposedGroupMask = Bits(8 bits)
  val proposedGroupRows = Vec(UInt(indexBits bits), 8)
  for (g <- 0 until 8) {
    proposedGroupMask(g) := False
    proposedGroupRows(g) := 0
    for (betaVal <- Seq(1, 2, 4, 8) if g < 8 / betaVal) {
      var firstValidRow = U(0, indexBits bits)
      for (i <- (g * betaVal until (g + 1) * betaVal).reverse) {
        firstValidRow = Mux(io.task.mask(i), io.task.lanesData(i).row, firstValidRow)
      }
      when(io.task.beta === betaVal) {
        proposedGroupMask(g) := io.task.mask((g + 1) * betaVal - 1 downto g * betaVal).orR
        proposedGroupRows(g) := firstValidRow
      }
    }
  }

  val taskOk = Bool()
  taskOk := (
    ((io.task.alpha === 1) && (io.task.beta === 8)) ||
    ((io.task.alpha === 2) && (io.task.beta === 4)) ||
    ((io.task.alpha === 4) && (io.task.beta === 2)) ||
    ((io.task.alpha === 8) && (io.task.beta === 1))
  ) && (io.columnLimit =/= 0) && (io.capacityElements =/= 0)

  for (i <- 0 until 8) {
    val sourceLast = io.task.lanesData(i).bAddress.resize(65) + (io.task.lanesData(i).bLength.resize(65) |<< 1) - 1
    when(io.task.mask(i) && ((io.task.lanesData(i).task =/= io.task.task) ||
      ((io.task.lanesData(i).bLength =/= 0) && ((io.task.lanesData(i).bAddress === 0) || sourceLast(64))))) {
      taskOk := False
    }
    for (j <- 0 until i) {
      when(proposedGroupMask(i) && proposedGroupMask(j) && (proposedGroupRows(i) === proposedGroupRows(j))) {
        taskOk := False
      }
    }
  }
  for (betaVal <- Seq(1, 2, 4, 8); start <- 0 until 8 by betaVal; i <- start until start + betaVal; j <- i + 1 until start + betaVal) {
    when((io.task.beta === betaVal) && io.task.mask(i) && io.task.mask(j) && (io.task.lanesData(i).row =/= io.task.lanesData(j).row)) {
      taskOk := False
    }
  }

  // 从 remainingMaskReg 中找出编号最小的待写回槽位 selectedSlot
  var selectedSlot = U(0, 4 bits)
  for (i <- (0 until 16).reverse) {
    selectedSlot = Mux(remainingMaskReg(i), U(i, 4 bits), selectedSlot)
  }
  val currentElement = batchReg.items(selectedSlot)
  val routeToWriter  = Vec(Bool(), 8)
  for (g <- 0 until 8) {
    routeToWriter(g) := wbCtxReg.groupMask(g) && (wbCtxReg.groupRows(g) === currentElement.row)
  }

  val badElement = (wbStateReg === WbState.RUN) && batchValidReg && remainingMaskReg.orR &&
    (!routeToWriter.asBits.orR || (currentElement.task =/= wbCtxReg.task.task) || (currentElement.col >= wbCtxReg.columns))
  val subFailure = mpe.io.failed || writers.map(_.io.failed).reduce(_ || _) || badElement
  val fatal      = failureReg || subFailure

  val prepBusy      = (prepStateReg =/= PrepState.IDLE) && (prepStateReg =/= PrepState.FAILED)
  val wbBusy        = (wbStateReg =/= WbState.IDLE) && (wbStateReg =/= WbState.FAILED)
  val obsWbBusy     = wbBusy.simPublic()
  val obsWbPassSlot = wbCtxReg.passSlot.simPublic()

  io.failed       := fatal
  io.busy         := (prepBusy || wbBusy || (wbQueue.io.occupancy =/= 0) || (feedbackQueue.io.occupancy =/= 0) || mpe.io.busy) && !fatal
  io.task.ready   := (prepStateReg === PrepState.IDLE) && !fatal
  io.page.ready   := (prepStateReg === PrepState.ALLOCATE_PAGES) && (prepAllocGroupReg < 8) &&
    prepCtxReg.groupMask(prepAllocGroupReg.resize(3)) && !fatal
  io.done.valid   := False
  io.done.payload := wbCtxReg.task.task
  io.doneSlot     := wbCtxReg.passSlot
  io.doneGen      := wbCtxReg.passGen

  when(io.task.fire) {
    when(!taskOk) {
      failureReg   := True
      prepStateReg := PrepState.FAILED
    } otherwise {
      prepCtxReg.task      := io.task.payload
      prepCtxReg.passSlot  := io.taskSlot
      prepCtxReg.passGen   := io.taskGen
      prepCtxReg.capacity  := io.capacityElements
      prepCtxReg.columns   := io.columnLimit
      prepCtxReg.groupMask := proposedGroupMask
      prepCtxReg.groupRows := proposedGroupRows
      for (g <- 0 until 8) prepCtxReg.pages(g) := 0
      prepAllocatedReg     := 0
      prepAllocGroupReg    := 0
      prepStateReg         := PrepState.ALLOCATE_PAGES
    }
  }

  val pageLast = io.page.payload.resize(65) + (prepCtxReg.capacity.resize(65) |<< 1) - 1
  val pageOk   = Bool()
  pageOk := (io.page.payload =/= 0) && !pageLast(64)
  for (g <- 0 until 8) {
    val priorPrepLast = prepCtxReg.pages(g).resize(65) + (prepCtxReg.capacity.resize(65) |<< 1) - 1
    when(prepAllocatedReg(g) && (io.page.payload.resize(65) <= priorPrepLast) && (prepCtxReg.pages(g) <= pageLast.resize(64))) {
      pageOk := False
    }
    val activeWbLast = wbCtxReg.pages(g).resize(65) + (wbCtxReg.capacity.resize(65) |<< 1) - 1
    when(wbBusy && wbCtxReg.groupMask(g) && !descEmittedReg(g) &&
      (io.page.payload.resize(65) <= activeWbLast) && (wbCtxReg.pages(g) <= pageLast.resize(64))) {
      pageOk := False
    }
    val sourceLast = prepCtxReg.task.lanesData(g).bAddress.resize(65) + (prepCtxReg.task.lanesData(g).bLength.resize(65) |<< 1) - 1
    when(prepCtxReg.task.mask(g) && (prepCtxReg.task.lanesData(g).bLength =/= 0) &&
      (io.page.payload.resize(65) <= sourceLast) && (prepCtxReg.task.lanesData(g).bAddress <= pageLast.resize(64))) {
      pageOk := False
    }
  }

  when((prepStateReg === PrepState.ALLOCATE_PAGES) && !fatal) {
    when(prepAllocGroupReg >= 8) {
      prepStateReg := PrepState.SUBMIT
    } elsewhen (!prepCtxReg.groupMask(prepAllocGroupReg.resize(3))) {
      prepAllocGroupReg := prepAllocGroupReg + 1
    } elsewhen (io.page.fire) {
      when(!pageOk) {
        failureReg   := True
        prepStateReg := PrepState.FAILED
      } otherwise {
        val gIdx = prepAllocGroupReg.resize(3)
        prepCtxReg.pages(gIdx) := io.page.payload
        prepAllocatedReg(gIdx) := True
        prepAllocGroupReg      := prepAllocGroupReg + 1
      }
    }
  }

  // 前端原子向 Mpe 任务队列与后端写回队列提交准备好的上下文（同时保证 feedbackQueue 预留充足余量）
  val canSubmitPrep = (prepStateReg === PrepState.SUBMIT) && mpe.io.task.ready &&
    wbQueue.io.push.ready && (feedbackQueue.io.occupancy < 8) && !fatal
  mpe.io.task.valid       := canSubmitPrep
  mpe.io.task.payload     := prepCtxReg.task
  mpe.io.passSlot         := prepCtxReg.passSlot
  mpe.io.passGen          := prepCtxReg.passGen
  wbQueue.io.push.valid   := canSubmitPrep
  wbQueue.io.push.payload := prepCtxReg
  when(canSubmitPrep) {
    prepStateReg := PrepState.IDLE
  }

  // ---------- 2. 后端：启动 8 路 RowWriter、写回当前窗口部分和并产生完工与耗时反馈 ----------
  wbQueue.io.pop.ready := (wbStateReg === WbState.IDLE) && !fatal
  when(wbQueue.io.pop.fire) {
    wbCtxReg         := wbQueue.io.pop.payload
    writerStartedReg := 0
    descEmittedReg   := 0
    mpeFinishedReg   := False
    batchValidReg    := False
    remainingMaskReg := 0
    wbStateReg       := WbState.START_WRITERS
  }

  for (g <- 0 until 8) {
    val writer = writers(g)
    writer.io.start.valid            := (wbStateReg === WbState.START_WRITERS) && wbCtxReg.groupMask(g) && !writerStartedReg(g) && !fatal
    writer.io.start.row              := wbCtxReg.groupRows(g)
    writer.io.start.address          := wbCtxReg.pages(g)
    writer.io.start.capacityElements := wbCtxReg.capacity
    writer.io.start.task             := wbCtxReg.task.task
    writer.io.start.fromMerge        := False
    when(writer.io.start.fire) {
      writerStartedReg(g) := True
    }

    writer.io.input.valid   := (wbStateReg === WbState.RUN) && batchValidReg && remainingMaskReg.orR && routeToWriter(g) && !fatal
    writer.io.input.payload := currentElement
    writer.io.finish        := (wbStateReg === WbState.RUN) && mpeFinishedReg && !batchValidReg &&
      wbCtxReg.groupMask(g) && !descEmittedReg(g) && !fatal

    when(writer.io.output.fire) {
      descEmittedReg(g) := True
    }

    io.memoryRequests(g).valid        := mpe.io.memoryRequests(g).valid && !fatal
    io.memoryRequests(g).payload      := mpe.io.memoryRequests(g).payload
    mpe.io.memoryRequests(g).ready    := io.memoryRequests(g).ready && !fatal
    mpe.io.memoryResponses(g).valid   := io.memoryResponses(g).valid && !fatal
    mpe.io.memoryResponses(g).payload := io.memoryResponses(g).payload
    io.memoryResponses(g).ready       := mpe.io.memoryResponses(g).ready && !fatal

    io.memoryRequests(g + 8).valid    := writer.io.memoryRequest.valid && !fatal
    io.memoryRequests(g + 8).payload  := writer.io.memoryRequest.payload
    writer.io.memoryRequest.ready     := io.memoryRequests(g + 8).ready && !fatal
    writer.io.memoryResponse.valid    := io.memoryResponses(g + 8).valid && !fatal
    writer.io.memoryResponse.payload  := io.memoryResponses(g + 8).payload
    io.memoryResponses(g + 8).ready   := writer.io.memoryResponse.ready && !fatal
  }

  when((wbStateReg === WbState.START_WRITERS) && (writerStartedReg | ~wbCtxReg.groupMask).andR && !fatal) {
    wbStateReg := WbState.RUN
  }

  mpe.io.output.ready := (wbStateReg === WbState.RUN) && !mpeFinishedReg && !batchValidReg && !fatal
  when(mpe.io.output.fire) {
    batchReg         := mpe.io.output.payload
    remainingMaskReg := mpe.io.output.mask
    batchValidReg    := True
  }

  val anyWriterAccepted = writers.map(_.io.input.fire).reduce(_ || _)
  when(batchValidReg && !remainingMaskReg.orR) {
    batchValidReg := False
  }
  when(anyWriterAccepted) {
    val clearedMask = Bits(16 bits)
    clearedMask := remainingMaskReg
    clearedMask(selectedSlot) := False
    remainingMaskReg := clearedMask
    when(!clearedMask.orR) {
      batchValidReg := False
    }
  }

  // 一旦 Mpe 核心吐完当前任务的最后一批归约数据即刻消费 mpe.io.done 并将稳定耗时推入无损 feedbackQueue
  val shapeLogWire = UInt(2 bits)
  shapeLogWire := 0
  when(wbCtxReg.task.alpha === 2) { shapeLogWire := 1 }
  when(wbCtxReg.task.alpha === 4) { shapeLogWire := 2 }
  when(wbCtxReg.task.alpha === 8) { shapeLogWire := 3 }

  val doneIdMatch = mpe.io.done.payload.task === wbCtxReg.task.task
  mpe.io.done.ready                      := (wbStateReg === WbState.RUN) && !mpeFinishedReg && feedbackQueue.io.push.ready && !fatal
  feedbackQueue.io.push.valid            := mpe.io.done.fire && doneIdMatch && !fatal
  feedbackQueue.io.push.payload.task     := mpe.io.done.payload.task
  feedbackQueue.io.push.payload.shapeLog := shapeLogWire
  feedbackQueue.io.push.payload.cycles   := mpe.io.done.payload.cycles
  feedbackQueue.io.push.payload.passSlot := wbCtxReg.passSlot
  feedbackQueue.io.push.payload.passGen  := wbCtxReg.passGen

  io.feedback.valid          := feedbackQueue.io.pop.valid && !fatal
  io.feedback.payload        := feedbackQueue.io.pop.payload
  feedbackQueue.io.pop.ready := io.feedback.ready && !fatal

  when(mpe.io.done.fire) {
    when(!doneIdMatch) {
      failureReg := True
      wbStateReg := WbState.FAILED
    } otherwise {
      mpeFinishedReg := True
    }
  }

  val writerStreams = writers.map { writer =>
    val s = Stream(PsumDescriptor(indexBits))
    s.valid                := writer.io.output.valid && (wbStateReg === WbState.RUN) && !fatal
    s.payload              := writer.io.output.payload
    writer.io.output.ready := s.ready && (wbStateReg === WbState.RUN) && !fatal
    s
  }
  val arbitratedOut = StreamArbiterFactory().roundRobin.transactionLock.on(writerStreams.toSeq)
  io.output.valid     := arbitratedOut.valid && !fatal
  io.output.payload   := arbitratedOut.payload
  arbitratedOut.ready := io.output.ready && !fatal

  when((wbStateReg === WbState.RUN) && mpeFinishedReg && !batchValidReg &&
    (descEmittedReg | ~wbCtxReg.groupMask).andR && !fatal) {
    io.done.valid := True
    wbStateReg    := WbState.IDLE
  }

  when(subFailure) {
    failureReg   := True
    prepStateReg := PrepState.FAILED
    wbStateReg   := WbState.FAILED
  }
}
