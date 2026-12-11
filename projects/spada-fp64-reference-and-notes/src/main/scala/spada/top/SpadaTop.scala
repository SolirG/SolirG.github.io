package spada.top

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common._
import spada.scheduler._
import spada.memory._
import spada.mpe.MpeEngine
import spada.ape.ApeEngine
import spada.cache.GlobalCache
import spada.interconnect.TaggedPortMux

// ============================================================================
// SpadaTop：SPADA 硬件加速器整机顶层（对应论文 Figure 3 整体架构图）
// 架构组成：
//   1. 扫描与自适应调度层：OffsetScanner -> BandPartitioner -> TaskManager <-> WindowAdapter
//   2. 乘加与归并计算层：mpeCount 个 MpeEngine + apeCount 个 ApeEngine + PsumTracker
//   3. 页面管理与 CSR 终结层：PageAllocator + ResultTableWriter + CsrFinalizer
//   4. 访存互连与缓存层：16 个 TaggedPortMux -> SwizzleCrossbar -> 16-Bank GlobalCache
// 细粒度跨 Pass 流水重叠机制（对应论文 §4.1 & §5）：
//   1. 顶层维护 8 槽独立 Pass 上下文表（携带 2-bit 代次防串包），将任务发射关闭（issueClosed）、
//      归约耗时封口（adaptSealed）、部分和描述符全部入表（wbDone === issued -> passDone）与
//      最终行结果落盘退休（remResults === 0 -> committedRowsReg）四道边界彻底解耦；
//   2. 固定窗口模式下，本 Pass 任务一旦发完且具备行/页准入额度，无需等待旧 Pass MPE 排空即可提前启动
//      下一 Pass 的 CSR 读取、B 行预取与乘法计算，实现与旧 Pass 双调排序/归约树/写回/APE 归并的深度重叠；
//   3. 自适应模式下，PASS_WAIT 期间自动执行形状无关的原始 CSR 行偏移预读，并在 MPE 归约树完成、
//      耗时样本按序封口提交新形状后立即放行下一 Pass（无需等待旧 Pass RowWriter 写回与 APE 归并完成）。
// ============================================================================
class SpadaTop(cfg: SpadaConfig = SpadaConfig(), pagePoolPages: Int = 512) extends Component {
  // ---------- 1. 参数检查与架构常量 ----------
  require(
    cfg.lanesPerMpe == 8 && cfg.apeRadix == 8 && cfg.pQueueDepth == 8 && cfg.trackerEntries >= 8,
    "SpadaTop 要求 8 通道 MPE、8 路归并 APE、PQueue 深度 8 且 trackerEntries >= 8"
  )
  require(cfg.indexBits <= 32 && cfg.memoryChannels == cfg.cacheBanks)
  require(pagePoolPages >= 16 && isPow2(pagePoolPages), "pagePoolPages 必须为 >= 16 的 2 的整数次幂")

  val physicalPorts     = 16
  val lineWords         = 16
  val totalSources      = cfg.mpeCount + cfg.apeCount
  val maxInFlightPasses = 8
  val frontierBits      = log2Up(maxInFlightPasses)
  val pageCountBits     = log2Up(pagePoolPages + 1)
  val apePageReserve    = scala.math.max(2, scala.math.min(cfg.apeCount, pagePoolPages / 8))
  val passPageThreshold = scala.math.min(pagePoolPages - 1, apePageReserve + 8)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val job             = slave(Stream(SpadaJob(cfg.indexBits)))
    val memoryRequests  = Vec(master(Stream(MemoryRequest(16, cfg.indexBits))), cfg.memoryChannels)
    val memoryResponses = Vec(slave(Stream(MemoryResponse(16))), cfg.memoryChannels)

    val busy            = out(Bool())
    val done            = out(Bool())
    val failed          = out(Bool())
    val cycles          = out(UInt(64 bits))
    val multiplyTasks   = out(UInt(64 bits))
    val scalarProducts  = out(UInt(64 bits))
    val nnz             = out(UInt(64 bits))
    val cacheHits       = out(UInt(64 bits))
    val cacheMisses     = out(UInt(64 bits))
    val cacheWritebacks = out(UInt(64 bits))
  }

  // ---------- 3. 顶层状态机与 8 槽独立 Pass 上下文表寄存器 ----------
  object TopState extends SpinalEnum {
    val IDLE, INVALIDATE_CACHE, POOL_CONFIG, POOL_WAIT, LAUNCH, RUN, FINAL_WAIT, FAILED = newElement()
  }

  val stateReg         = Reg(TopState()) init (TopState.IDLE)
  val jobContextReg    = Reg(SpadaJob(cfg.indexBits))
  val doneReg          = Reg(Bool()) init (False)
  val topFatalReg      = Reg(Bool()) init (False)
  val cycleCountReg    = Reg(UInt(64 bits)) init (0)
  val totalTasksReg    = Reg(UInt(64 bits)) init (0)
  val bWordsReadReg    = Reg(UInt(64 bits)) init (0)
  val launchedMaskReg  = Reg(Bits(3 bits)) init (0)
  val committedRowsReg = Reg(UInt(cfg.indexBits bits)) init (0)

  // 独立 Pass 上下文表指针与全局递增 Pass 序号
  val allocPtrReg     = Reg(UInt(frontierBits bits)) init (0)
  val issueSlotReg    = Reg(UInt(frontierBits bits)) init (0)
  val adaptPtrReg     = Reg(UInt(frontierBits bits)) init (0)
  val frontierHeadReg = Reg(UInt(frontierBits bits)) init (0)
  val passSeqReg      = Reg(UInt(32 bits)) init (0)

  // 每个在途 Pass 独立维护身份代次、行区间快照、任务发射/反馈/写回计数及剩余未落盘行数
  val slotValidReg        = Vec.fill(maxInFlightPasses)(Reg(Bool()) init (False))
  val slotGenReg          = Vec.fill(maxInFlightPasses)(Reg(UInt(2 bits)) init (0))
  val slotPassSeqReg      = Vec.fill(maxInFlightPasses)(Reg(UInt(32 bits)) init (0))
  val slotContextReadyReg = Vec.fill(maxInFlightPasses)(Reg(Bool()) init (False))
  val slotIssueClosedReg  = Vec.fill(maxInFlightPasses)(Reg(Bool()) init (False))
  val slotAdaptSealedReg  = Vec.fill(maxInFlightPasses)(Reg(Bool()) init (False))
  val slotPassDoneSentReg = Vec.fill(maxInFlightPasses)(Reg(Bool()) init (False))
  val slotStartRowReg     = Vec.fill(maxInFlightPasses)(Reg(UInt(cfg.indexBits bits)) init (0))
  val slotEndRowReg       = Vec.fill(maxInFlightPasses)(Reg(UInt(cfg.indexBits bits)) init (0))
  val slotActiveRowsReg   = Vec.fill(maxInFlightPasses)(Vec.fill(8)(Reg(UInt(cfg.indexBits bits)) init (0)))
  val slotActiveMaskReg   = Vec.fill(maxInFlightPasses)(Reg(Bits(8 bits)) init (0))
  val slotAlphaReg        = Vec.fill(maxInFlightPasses)(Reg(UInt(4 bits)) init (1))
  val slotBetaReg         = Vec.fill(maxInFlightPasses)(Reg(UInt(4 bits)) init (8))
  val slotRemResultsReg   = Vec.fill(maxInFlightPasses)(Reg(UInt(4 bits)) init (0))
  val slotIssuedReg       = Vec.fill(maxInFlightPasses)(Reg(UInt(32 bits)) init (0))
  val slotFbDoneReg       = Vec.fill(maxInFlightPasses)(Reg(UInt(32 bits)) init (0))
  val slotWbDoneReg       = Vec.fill(maxInFlightPasses)(Reg(UInt(32 bits)) init (0))

  // 按快照独立向 PsumTracker 逐行发送 passDone 的扫描状态寄存器
  val markActiveReg  = Reg(Bool()) init (False)
  val markSlotPtrReg = Reg(UInt(frontierBits bits)) init (0)
  val markRowIdxReg  = Reg(UInt(3 bits)) init (0)

  // ---------- 4. 子模块实例化 ----------
  val pagePool   = new PageAllocator(pages = pagePoolPages, lineWords = lineWords)
  val scanner    = new OffsetScanner(cfg.indexBits)
  val bandPart   = new BandPartitioner(cfg.indexBits)
  val manager    = new TaskManager(cfg.indexBits, cfg.taskBits)
  val adapter    = new WindowAdapter()
  val tracker    = new PsumTracker(cfg.trackerEntries, cfg.trackerListDepth, cfg.apeRadix, cfg.indexBits, totalSources)
  val resTable   = new ResultTableWriter(cfg.indexBits)
  val finalizer  = new CsrFinalizer(cfg.indexBits)
  val mpeEngines = (0 until cfg.mpeCount).map(_ => new MpeEngine(indexBits = cfg.indexBits, taskBits = cfg.taskBits))
  val apeEngines = (0 until cfg.apeCount).map(_ => new ApeEngine(indexBits = cfg.indexBits, taskBits = cfg.taskBits))
  val cache      = new GlobalCache(physicalPorts, cfg.cacheBanks, cfg.cacheWays, cfg.cacheBytes, lineWords, 16, cfg.indexBits)

  // ---------- 5. 顶层状态输出与作业启动检查 ----------
  val allMpeIdle     = mpeEngines.map(!_.io.busy).reduce(_ && _)
  val anyApeBusy     = apeEngines.map(_.io.busy).reduce(_ || _)
  val allEnginesIdle = allMpeIdle && !anyApeBusy

  io.job.ready       := (stateReg === TopState.IDLE) && allEnginesIdle && cache.io.idle && (pagePool.io.allocated === 0)
  io.busy            := (stateReg =/= TopState.IDLE) && (stateReg =/= TopState.FAILED)
  io.failed          := stateReg === TopState.FAILED
  io.done            := doneReg
  io.cycles          := cycleCountReg
  io.multiplyTasks   := totalTasksReg
  io.scalarProducts  := bWordsReadReg |>> 1
  io.nnz             := finalizer.io.nnz
  io.cacheHits       := cache.io.hits
  io.cacheMisses     := cache.io.misses
  io.cacheWritebacks := cache.io.writebacks

  when((stateReg =/= TopState.IDLE) && (stateReg =/= TopState.FAILED)) {
    cycleCountReg := cycleCountReg + 1
  }

  val dimensionOk = (io.job.rows =/= 0) && (io.job.inner =/= 0) && (io.job.columns =/= 0)
  val alphaOk     = (io.job.fixedAlpha === 0) || (io.job.fixedAlpha === 1) ||
    (io.job.fixedAlpha === 2) || (io.job.fixedAlpha === 4) || (io.job.fixedAlpha === 8)

  when(io.job.fire) {
    jobContextReg    := io.job.payload
    doneReg          := False
    topFatalReg      := False
    cycleCountReg    := 0
    totalTasksReg    := 0
    bWordsReadReg    := 0
    launchedMaskReg  := 0
    committedRowsReg := 0
    allocPtrReg      := 0
    issueSlotReg     := 0
    adaptPtrReg      := 0
    frontierHeadReg  := 0
    passSeqReg       := 0
    markActiveReg    := False
    markSlotPtrReg   := 0
    markRowIdxReg    := 0
    for (s <- 0 until maxInFlightPasses) {
      slotValidReg(s)        := False
      slotContextReadyReg(s) := False
      slotIssueClosedReg(s)  := False
      slotAdaptSealedReg(s)  := False
      slotPassDoneSentReg(s) := False
      slotRemResultsReg(s)   := 0
      slotIssuedReg(s)       := 0
      slotFbDoneReg(s)       := 0
      slotWbDoneReg(s)       := 0
    }
    when(dimensionOk && alphaOk && (io.job.scratch =/= 0) && (io.job.scratchLimit > io.job.scratch)) {
      stateReg := TopState.INVALIDATE_CACHE
    } otherwise {
      stateReg := TopState.FAILED
    }
  }

  cache.io.invalidate := stateReg === TopState.INVALIDATE_CACHE
  when(stateReg === TopState.INVALIDATE_CACHE) {
    stateReg := TopState.POOL_CONFIG
  }

  // ---------- 6. 外存页面池配置与三模块并行启动 ----------
  val computedPageShift = UInt(6 bits)
  computedPageShift := log2Up(lineWords)
  val minPageWords = jobContextReg.columns.resize(34) |<< 1
  for (s <- log2Up(lineWords) until 33) {
    when(minPageWords > U(BigInt(1) << s, 34 bits)) {
      computedPageShift := s + 1
    }
  }

  pagePool.io.configure.valid             := stateReg === TopState.POOL_CONFIG
  pagePool.io.configure.payload.base      := jobContextReg.scratch
  pagePool.io.configure.payload.limit     := jobContextReg.scratchLimit
  pagePool.io.configure.payload.pageShift := computedPageShift

  when(pagePool.io.configure.fire) {
    stateReg := TopState.POOL_WAIT
  }
  when((stateReg === TopState.POOL_WAIT) && pagePool.io.initialized) {
    stateReg        := TopState.LAUNCH
    launchedMaskReg := 0
  }

  manager.io.job.valid                      := (stateReg === TopState.LAUNCH) && !launchedMaskReg(0)
  manager.io.job.payload                    := jobContextReg
  scanner.io.configure.valid                := (stateReg === TopState.LAUNCH) && !launchedMaskReg(1)
  scanner.io.configure.payload.rows         := jobContextReg.rows
  scanner.io.configure.payload.aOffsets     := jobContextReg.aOffsets
  scanner.io.configure.payload.rowResults   := jobContextReg.rowResults

  finalizer.io.configure.valid              := (stateReg === TopState.LAUNCH) && !launchedMaskReg(2)
  finalizer.io.configure.payload.rows       := jobContextReg.rows
  finalizer.io.configure.payload.columns    := jobContextReg.columns
  finalizer.io.configure.payload.cOffsets   := jobContextReg.cOffsets
  finalizer.io.configure.payload.cEntries   := jobContextReg.cEntries
  finalizer.io.configure.payload.rowResults := jobContextReg.rowResults
  finalizer.io.availableRows                := committedRowsReg

  when(manager.io.job.fire)         { launchedMaskReg(0) := True }
  when(scanner.io.configure.fire)   { launchedMaskReg(1) := True }
  when(finalizer.io.configure.fire) { launchedMaskReg(2) := True }
  when((stateReg === TopState.LAUNCH) && launchedMaskReg.andR) {
    stateReg := TopState.RUN
  }

  // ---------- 7. 资源准入额度计算、调度通路与 APE 优先页面池分配 ----------
  val nextMaxAlpha = Mux(jobContextReg.fixedAlpha === 0, adapter.io.shape.alpha, jobContextReg.fixedAlpha)
  val totalReservedRows = (0 until maxInFlightPasses).map { s =>
    Mux(slotValidReg(s), slotRemResultsReg(s).resize(10), U(0, 10 bits))
  }.reduce(_ + _)

  val hasRowAndPageCredit = (totalReservedRows === 0) || (
    ((totalReservedRows + nextMaxAlpha.resize(10)) <= U(cfg.trackerEntries, 10 bits)) &&
    (pagePool.io.available > U(passPageThreshold, pageCountBits bits))
  )
  val hasNewPassCredit = !slotValidReg(allocPtrReg) && hasRowAndPageCredit

  bandPart.io.input         << scanner.io.lengths
  val allowNextBand         = (stateReg === TopState.RUN) && hasNewPassCredit && adapter.io.startBand.ready
  manager.io.band.valid     := bandPart.io.output.valid && allowNextBand
  manager.io.band.payload   := bandPart.io.output.payload
  bandPart.io.output.ready  := manager.io.band.ready && allowNextBand

  manager.io.shape                   := adapter.io.shape
  adapter.io.startBand.valid         := manager.io.bandStart.valid
  adapter.io.startBand.payload.start := manager.io.bandStart.payload.start.resize(32)
  adapter.io.startBand.payload.rows  := manager.io.bandStart.payload.rows
  adapter.io.startBand.payload.last  := manager.io.bandStart.payload.last
  adapter.io.bandEnd                 := manager.io.bandEnd

  for (m <- mpeEngines) {
    m.io.capacityElements := jobContextReg.columns.resize(32)
    m.io.columnLimit      := jobContextReg.columns
    m.io.taskSlot         := issueSlotReg
    m.io.taskGen          := slotGenReg(issueSlotReg)
  }
  for (a <- apeEngines) {
    a.io.capacityElements := jobContextReg.columns.resize(32)
    a.io.columnLimit      := jobContextReg.columns
  }

  /** 将单个任务流轮询派发给当前就绪的多个处理引擎之一 */
  def dispatchStream[T <: Data](input: Stream[T], outputs: Seq[Stream[T]]): Unit = {
    val selBits = scala.math.max(1, log2Up(outputs.size))
    val readyCandidates = outputs.zipWithIndex.map { case (outPort, idx) =>
      val cand = Stream(UInt(selBits bits))
      cand.valid   := outPort.ready && (stateReg === TopState.RUN)
      cand.payload := idx
      cand
    }
    val chosen = StreamArbiterFactory().roundRobin.transactionLock.on(readyCandidates)
    chosen.ready := input.valid && (stateReg === TopState.RUN)
    input.ready  := chosen.valid && (stateReg === TopState.RUN)
    for ((outPort, idx) <- outputs.zipWithIndex) {
      outPort.valid   := input.valid && chosen.valid && (chosen.payload === idx) && (stateReg === TopState.RUN)
      outPort.payload := input.payload
    }
  }

  dispatchStream(manager.io.task, mpeEngines.map(_.io.task))
  dispatchStream(tracker.io.merge, apeEngines.map(_.io.merge))

  // 页面分配采用两级优先级：APE 归并输出页严格优先，且为后台归并预留 apePageReserve 页防死锁
  val allowMpePage    = (pagePool.io.available > U(apePageReserve, pageCountBits bits)) || (!tracker.io.busy && !anyApeBusy)
  val anyApeWantsPage = apeEngines.map(_.io.page.ready).reduce(_ || _) && (stateReg === TopState.RUN)
  val apeSelBits      = scala.math.max(1, log2Up(cfg.apeCount))
  val apePageReqs = apeEngines.zipWithIndex.map { case (a, idx) =>
    val cand = Stream(UInt(apeSelBits bits))
    cand.valid   := a.io.page.ready && (stateReg === TopState.RUN)
    cand.payload := idx
    cand
  }
  val chosenApePage = StreamArbiterFactory().roundRobin.transactionLock.on(apePageReqs)

  val mpeSelBits = scala.math.max(1, log2Up(cfg.mpeCount))
  val mpePageReqs = mpeEngines.zipWithIndex.map { case (m, idx) =>
    val cand = Stream(UInt(mpeSelBits bits))
    cand.valid   := m.io.page.ready && allowMpePage && !anyApeWantsPage && (stateReg === TopState.RUN)
    cand.payload := idx
    cand
  }
  val chosenMpePage = StreamArbiterFactory().roundRobin.transactionLock.on(mpePageReqs)

  chosenApePage.ready        := pagePool.io.allocate.valid
  chosenMpePage.ready        := pagePool.io.allocate.valid && !chosenApePage.valid
  pagePool.io.allocate.ready := chosenApePage.valid || chosenMpePage.valid

  for ((a, idx) <- apeEngines.zipWithIndex) {
    a.io.page.valid   := pagePool.io.allocate.valid && chosenApePage.valid && (chosenApePage.payload === idx)
    a.io.page.payload := pagePool.io.allocate.payload
  }
  for ((m, idx) <- mpeEngines.zipWithIndex) {
    m.io.page.valid   := pagePool.io.allocate.valid && !chosenApePage.valid && chosenMpePage.valid && (chosenMpePage.payload === idx)
    m.io.page.payload := pagePool.io.allocate.payload
  }

  // 页面归还仲裁（APE 归并释放输入页 + Finalizer 写回释放最终页）
  val releaseStreams = apeEngines.map(_.io.release) :+ finalizer.io.release
  pagePool.io.release << StreamArbiterFactory().roundRobin.transactionLock.on(releaseStreams)

  // ---------- 8. 部分和入表准入、独立 Pass 记账、自适应反馈封口与跨 Pass 解锁 ----------
  val psumProducers = mpeEngines.map(_.io.output) ++ apeEngines.map(_.io.output)
  val admittedPsums = psumProducers.zipWithIndex.map { case (src, idx) =>
    tracker.io.pushProbes(idx) := src.payload
    val gated = Stream(PsumDescriptor(cfg.indexBits))
    gated.valid   := src.valid && tracker.io.pushAdmit(idx)
    gated.payload := src.payload
    src.ready     := gated.ready && tracker.io.pushAdmit(idx)
    gated
  }
  tracker.io.push << StreamArbiterFactory().roundRobin.transactionLock.on(admittedPsums)
  resTable.io.input << tracker.io.result
  resTable.io.base  := jobContextReg.rowResults
  resTable.io.rows  := jobContextReg.rows

  // 8.1 按 Pass 顺序（adaptPtrReg）无损归集各 MPE 的耗时反馈并在收齐瞬间封口提交新形状
  for (m <- mpeEngines) {
    when(m.io.feedback.valid && (stateReg === TopState.RUN)) {
      val fSlot = m.io.feedback.payload.passSlot
      val fGen  = m.io.feedback.payload.passGen
      when(!slotValidReg(fSlot) || (fGen =/= slotGenReg(fSlot)) || slotAdaptSealedReg(fSlot)) {
        topFatalReg := True
      }
    }
    when(m.io.done.valid && (stateReg === TopState.RUN)) {
      val dSlot = m.io.doneSlot
      val dGen  = m.io.doneGen
      when(!slotValidReg(dSlot) || (dGen =/= slotGenReg(dSlot))) {
        topFatalReg := True
      }
    }
  }

  val gatedFeedbacks = mpeEngines.map { m =>
    val fb = Stream(MultiplyFeedback())
    val matchAdapt = (stateReg === TopState.RUN) && slotValidReg(adaptPtrReg) &&
      !slotAdaptSealedReg(adaptPtrReg) &&
      (m.io.feedback.payload.passSlot === adaptPtrReg) &&
      (m.io.feedback.payload.passGen === slotGenReg(adaptPtrReg))
    fb.valid            := m.io.feedback.valid && matchAdapt
    fb.payload.shapeLog := m.io.feedback.payload.shapeLog
    fb.payload.cycles   := m.io.feedback.payload.cycles
    m.io.feedback.ready := fb.ready && matchAdapt
    fb
  }
  val chosenFeedback = StreamArbiterFactory().roundRobin.transactionLock.on(gatedFeedbacks)
  chosenFeedback.ready        := stateReg === TopState.RUN
  adapter.io.feedback.valid   := chosenFeedback.fire
  adapter.io.feedback.payload := chosenFeedback.payload

  val bReadWordsCycle = mpeEngines.flatMap(m =>
    (0 until 8).map(i => m.io.memoryRequests(i).fire.asUInt.resize(64))
  ).reduce(_ + _)
  when(bReadWordsCycle =/= 0) {
    bWordsReadReg := bWordsReadReg + bReadWordsCycle
  }

  // 8.2 Pass 诞生（passStart）、行快照发布（contextValid）、发射计数与发射关闭（passClosing）
  val activeIssueSlot   = Mux(manager.io.passStart, allocPtrReg, issueSlotReg)
  val actualActiveCount = (0 until 8).map(i => manager.io.activeMask(i).asUInt.resize(4)).reduce(_ + _)

  when((stateReg === TopState.RUN) && manager.io.passStart) {
    val bSlot = allocPtrReg
    when(slotValidReg(bSlot)) {
      topFatalReg := True
    } otherwise {
      slotValidReg(bSlot)        := True
      slotGenReg(bSlot)          := slotGenReg(bSlot) + 1
      slotPassSeqReg(bSlot)      := passSeqReg
      slotContextReadyReg(bSlot) := False
      slotIssueClosedReg(bSlot)  := False
      slotAdaptSealedReg(bSlot)  := False
      slotPassDoneSentReg(bSlot) := False
      slotStartRowReg(bSlot)     := U(0, cfg.indexBits bits)
      slotEndRowReg(bSlot)       := U(0, cfg.indexBits bits)
      slotActiveMaskReg(bSlot)   := B(0, 8 bits)
      slotAlphaReg(bSlot)        := manager.io.passAlpha
      slotBetaReg(bSlot)         := manager.io.passBeta
      slotRemResultsReg(bSlot)   := manager.io.passAlpha
      slotIssuedReg(bSlot)       := U(0, 32 bits)
      slotFbDoneReg(bSlot)       := U(0, 32 bits)
      slotWbDoneReg(bSlot)       := U(0, 32 bits)
      issueSlotReg               := bSlot
      allocPtrReg                := bSlot + 1
      passSeqReg                 := passSeqReg + 1
    }
  }

  when((stateReg === TopState.RUN) && manager.io.contextValid) {
    slotContextReadyReg(activeIssueSlot) := True
    slotStartRowReg(activeIssueSlot)     := manager.io.passStartRow
    slotEndRowReg(activeIssueSlot)       := manager.io.processedRows
    slotActiveMaskReg(activeIssueSlot)   := manager.io.activeMask
    for (r <- 0 until 8) {
      slotActiveRowsReg(activeIssueSlot)(r) := manager.io.activeRows(r)
    }
    slotAlphaReg(activeIssueSlot)        := manager.io.passAlpha
    slotBetaReg(activeIssueSlot)         := manager.io.passBeta
    slotRemResultsReg(activeIssueSlot)   := actualActiveCount
    when(actualActiveCount === 0) {
      slotPassDoneSentReg(activeIssueSlot) := True
    }
  }

  when((stateReg === TopState.RUN) && manager.io.task.fire) {
    slotIssuedReg(issueSlotReg) := slotIssuedReg(issueSlotReg) + 1
    totalTasksReg               := totalTasksReg + 1
  }

  when((stateReg === TopState.RUN) && manager.io.passClosing) {
    slotIssueClosedReg(activeIssueSlot) := True
  }

  // 8.3 按槽位汇总同拍多路 MPE 描述符写回完成事件（wbDoneInc）
  val wbDoneInc = Vec(UInt(32 bits), maxInFlightPasses)
  for (s <- 0 until maxInFlightPasses) {
    wbDoneInc(s) := mpeEngines.map { m =>
      val hit = (stateReg === TopState.RUN) && m.io.done.valid &&
        slotValidReg(s) && (m.io.doneSlot === s) && (m.io.doneGen === slotGenReg(s))
      hit.asUInt.resize(32)
    }.reduce(_ + _)

    when((stateReg === TopState.RUN) && slotValidReg(s) && (wbDoneInc(s) =/= 0)) {
      val nextWbDone = slotWbDoneReg(s) + wbDoneInc(s)
      slotWbDoneReg(s) := nextWbDone
      when(slotIssueClosedReg(s) && (nextWbDone > slotIssuedReg(s))) {
        topFatalReg := True
      }
    }
  }

  // 8.4 当前 adaptPtrReg 槽位的耗时样本累加与封口提交（严禁跨 Band 泄露晚反馈）
  val issueClosedNowAdapt = slotIssueClosedReg(adaptPtrReg) ||
    (manager.io.passClosing && (activeIssueSlot === adaptPtrReg))
  val contextReadyNowAdapt = slotContextReadyReg(adaptPtrReg) ||
    (manager.io.contextValid && (activeIssueSlot === adaptPtrReg))
  val adaptFbInc      = chosenFeedback.fire.asUInt.resize(32)
  val adaptNextFbDone = slotFbDoneReg(adaptPtrReg) + adaptFbInc
  val canSealAdaptNow = (stateReg === TopState.RUN) && slotValidReg(adaptPtrReg) &&
    contextReadyNowAdapt && issueClosedNowAdapt &&
    !slotAdaptSealedReg(adaptPtrReg) && (adaptNextFbDone === slotIssuedReg(adaptPtrReg))

  adapter.io.passEnd := canSealAdaptNow && (slotIssuedReg(adaptPtrReg) =/= 0)

  when((stateReg === TopState.RUN) && slotValidReg(adaptPtrReg) && chosenFeedback.fire) {
    slotFbDoneReg(adaptPtrReg) := adaptNextFbDone
  }
  when(canSealAdaptNow) {
    slotAdaptSealedReg(adaptPtrReg) := True
    adaptPtrReg                     := adaptPtrReg + 1
  }

  // 8.5 红线保障：仅当某 Pass 发射已关闭且全部 RowWriter 描述符均被 tracker 接收后，才按其快照发送 passDone
  val readyPassDoneMask = Bits(maxInFlightPasses bits)
  for (s <- 0 until maxInFlightPasses) {
    readyPassDoneMask(s) := slotValidReg(s) && slotContextReadyReg(s) &&
      slotIssueClosedReg(s) && (slotWbDoneReg(s) === slotIssuedReg(s)) && !slotPassDoneSentReg(s)
  }

  val chosenMarkSlot = UInt(frontierBits bits)
  val foundMarkSlot  = Bool()
  chosenMarkSlot := frontierHeadReg
  foundMarkSlot  := False
  for (offset <- (0 until maxInFlightPasses).reverse) {
    val cand = (frontierHeadReg + offset).resize(frontierBits)
    when(readyPassDoneMask(cand)) {
      chosenMarkSlot := cand
      foundMarkSlot  := True
    }
  }

  tracker.io.passDone.valid := (stateReg === TopState.RUN) && markActiveReg &&
    slotActiveMaskReg(markSlotPtrReg)(markRowIdxReg)
  tracker.io.passDone.payload := slotActiveRowsReg(markSlotPtrReg)(markRowIdxReg)

  when(stateReg === TopState.RUN) {
    when(!markActiveReg) {
      when(foundMarkSlot) {
        markActiveReg  := True
        markSlotPtrReg := chosenMarkSlot
        markRowIdxReg  := 0
      }
    } otherwise {
      when(markRowIdxReg === 7) {
        slotPassDoneSentReg(markSlotPtrReg) := True
        markActiveReg                       := False
        markRowIdxReg                       := 0
      } otherwise {
        markRowIdxReg := markRowIdxReg + 1
      }
    }
  }

  // 8.6 乱序结果行落盘归属匹配与队首最老 Pass 严格按序退休推进 committedRowsReg
  when((stateReg === TopState.RUN) && resTable.io.committed.valid) {
    val cRow = resTable.io.committed.payload
    val matchMask = Bits(maxInFlightPasses bits)
    for (s <- 0 until maxInFlightPasses) {
      val hit = slotValidReg(s) && slotContextReadyReg(s) &&
        (cRow >= slotStartRowReg(s)) && (cRow < slotEndRowReg(s))
      matchMask(s) := hit
      when(hit) {
        when(slotRemResultsReg(s) === 0) {
          topFatalReg := True
        } otherwise {
          slotRemResultsReg(s) := slotRemResultsReg(s) - 1
        }
      }
    }
    val matchCount = matchMask.asBools.map(_.asUInt.resize(4)).reduce(_ + _)
    when(matchCount =/= 1) {
      topFatalReg := True
    }
  }

  val headCanRetire = (stateReg === TopState.RUN) &&
    slotValidReg(frontierHeadReg) &&
    slotContextReadyReg(frontierHeadReg) &&
    slotIssueClosedReg(frontierHeadReg) &&
    slotAdaptSealedReg(frontierHeadReg) &&
    slotPassDoneSentReg(frontierHeadReg) &&
    (slotWbDoneReg(frontierHeadReg) === slotIssuedReg(frontierHeadReg)) &&
    (slotRemResultsReg(frontierHeadReg) === 0)

  when(headCanRetire) {
    committedRowsReg              := slotEndRowReg(frontierHeadReg)
    slotValidReg(frontierHeadReg) := False
    frontierHeadReg               := frontierHeadReg + 1
  }

  // 8.7 提前解锁下一 Pass：固定窗口在具备信用时立即解锁，自适应模式在统计封口后立即解锁，跨 Band 边界先封口再结束
  val canUnlockMidBand = hasNewPassCredit &&
    Mux(jobContextReg.fixedAlpha === 0, slotAdaptSealedReg(issueSlotReg), True)
  manager.io.continuePass := (stateReg === TopState.RUN) && manager.io.passIssueDone &&
    Mux(manager.io.atBandEnd, slotAdaptSealedReg(issueSlotReg), canUnlockMidBand)

  when(
    (stateReg === TopState.RUN) && manager.io.done && !manager.io.busy &&
    scanner.io.done && !scanner.io.busy && !bandPart.io.output.valid &&
    !slotValidReg.asBits.orR && !markActiveReg && !adapter.io.busy &&
    !tracker.io.busy && !resTable.io.busy && allEnginesIdle
  ) {
    stateReg := TopState.FINAL_WAIT
  }
  when((stateReg === TopState.FINAL_WAIT) && finalizer.io.done && cache.io.idle && (pagePool.io.allocated === 0)) {
    stateReg := TopState.IDLE
    doneReg  := True
  }

  // 8.8 仿真与波形可观测信号：支持按真实 32 位 Pass 序号精确追踪全链路跨 Pass 重叠事件
  slotValidReg.foreach(_.simPublic())
  slotGenReg.foreach(_.simPublic())
  slotPassSeqReg.foreach(_.simPublic())
  slotContextReadyReg.foreach(_.simPublic())
  slotIssueClosedReg.foreach(_.simPublic())
  slotAdaptSealedReg.foreach(_.simPublic())
  slotPassDoneSentReg.foreach(_.simPublic())
  slotAlphaReg.foreach(_.simPublic())
  slotBetaReg.foreach(_.simPublic())
  slotIssuedReg.foreach(_.simPublic())
  slotFbDoneReg.foreach(_.simPublic())
  slotWbDoneReg.foreach(_.simPublic())
  slotRemResultsReg.foreach(_.simPublic())
  val obsIssueSlot         = issueSlotReg.simPublic()
  val obsPassStart         = manager.io.passStart.simPublic()
  val obsContextValid      = manager.io.contextValid.simPublic()
  val obsContinuePass      = manager.io.continuePass.simPublic()
  val obsAdaptPassEnd      = adapter.io.passEnd.simPublic()
  val obsPassDoneValid     = tracker.io.passDone.valid.simPublic()
  val obsPassDoneRow       = tracker.io.passDone.payload.simPublic()
  val obsPassDoneSlot      = markSlotPtrReg.simPublic()
  val obsRowResultAckValid = resTable.io.committed.valid.simPublic()
  val obsRowResultAckRow   = resTable.io.committed.payload.simPublic()
  val obsPoolAvailable     = pagePool.io.available.simPublic()
  val obsPoolAllocated     = pagePool.io.allocated.simPublic()

  // ---------- 9. 180 路逻辑访存收敛至 16 个物理缓存端口 ----------
  val allLogicalRequests = Seq(
    scanner.io.memoryRequest, manager.io.memoryRequest,
    resTable.io.memoryRequest, finalizer.io.memoryRequest
  ) ++ mpeEngines.flatMap(m => (0 until 16).map(m.io.memoryRequests(_))) ++
    apeEngines.flatMap(a => (0 until 9).map(a.io.memoryRequests(_)))

  val allLogicalResponses = Seq(
    scanner.io.memoryResponse, manager.io.memoryResponse,
    resTable.io.memoryResponse, finalizer.io.memoryResponse
  ) ++ mpeEngines.flatMap(m => (0 until 16).map(m.io.memoryResponses(_))) ++
    apeEngines.flatMap(a => (0 until 9).map(a.io.memoryResponses(_)))

  for (portIdx <- 0 until physicalPorts) {
    val mappedIndices = allLogicalRequests.indices.filter(_ % physicalPorts == portIdx)
    val portMux       = new TaggedPortMux(mappedIndices.size, 16, cfg.indexBits)
    for ((logicalIdx, localIdx) <- mappedIndices.zipWithIndex) {
      portMux.io.requests(localIdx)   << allLogicalRequests(logicalIdx)
      allLogicalResponses(logicalIdx) << portMux.io.responses(localIdx)
    }
    cache.io.requests(portIdx) << portMux.io.memoryRequest
    portMux.io.memoryResponse  << cache.io.responses(portIdx)
  }

  for (bankIdx <- 0 until cfg.memoryChannels) {
    io.memoryRequests(bankIdx)        << cache.io.memoryRequests(bankIdx)
    cache.io.memoryResponses(bankIdx) << io.memoryResponses(bankIdx)
  }

  val anyFatal = topFatalReg || pagePool.io.failed || scanner.io.failed || manager.io.failed ||
    resTable.io.failed || finalizer.io.failed ||
    mpeEngines.map(_.io.failed).reduce(_ || _) || apeEngines.map(_.io.failed).reduce(_ || _)

  when((stateReg =/= TopState.IDLE) && anyFatal) {
    stateReg := TopState.FAILED
    doneReg  := False
  }
}

object SpadaTopGenerate extends App {
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new SpadaTop())
}
