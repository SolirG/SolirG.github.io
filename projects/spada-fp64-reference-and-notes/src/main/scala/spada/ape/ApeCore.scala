package spada.ape

import spinal.core._
import spinal.lib._
import spada.common._
import spada.memory.{FiberReader, RowWriter}
import spada.scheduler.{MergeDescriptor, PsumDescriptor}

// ============================================================================
// ApeCore：加法处理单元核心（ComparatorTree + Accumulator，对应论文 Figure 4 左上角）
// 功能说明：
//   1. 为 8 路输入流各维护 1 个头元素寄存器（headSlots）。
//   2. 只有当所有尚未结束的输入路都已拿到头元素（allUnfinishedHaveHead）时，
//      才向 ComparatorTree 提交比较，防止某路因为内存慢还没到就被其他路的大列号抢跑！
// ============================================================================
class Ape(
  radix: Int     = 8,
  indexBits: Int = 32,
  taskBits: Int  = 16
) extends Component {
  require(radix > 0 && isPow2(radix))

  val io = new Bundle {
    val inputs        = Vec(slave(Stream(SparseElement(indexBits, taskBits))), radix)
    val start         = in(Bool())
    val inputComplete = in(Bits(radix bits))
    val output        = master(Stream(SparseElement(indexBits, taskBits)))
    val done          = out(Bool())
    val idle          = out(Bool())
  }

  val activeReg        = Reg(Bool()) init (False)
  val headSlots        = Vec(Reg(SparseElement(indexBits, taskBits)), radix)
  val headValidReg     = Reg(Bits(radix bits)) init (0)
  val streamEndedReg   = Reg(Bits(radix bits)) init (0)
  val winnerPendingReg = Reg(Bool()) init (False)

  val comparator  = new ComparatorTree(radix, indexBits, taskBits)
  val accumulator = new Accumulator(indexBits, taskBits, adderLatency = 4)

  // 安全比较条件：每一路要么已经有 head（headValid=1），要么已经彻底读完（streamEnded=1）
  val allUnfinishedHaveHead = (headValidReg | streamEndedReg).andR
  comparator.io.input.valid := activeReg && allUnfinishedHaveHead && headValidReg.orR && !winnerPendingReg
  comparator.io.input.mask  := headValidReg

  when(activeReg) {
    streamEndedReg := streamEndedReg | io.inputComplete
  }

  for (i <- 0 until radix) {
    comparator.io.input.items(i) := headSlots(i)
    io.inputs(i).ready           := activeReg && !headValidReg(i) && !streamEndedReg(i)

    when(io.inputs(i).fire) {
      headSlots(i)    := io.inputs(i).payload
      headValidReg(i) := True
      when(io.inputs(i).last) {
        streamEndedReg(i) := True
      }
    }

    when(comparator.io.output.fire && (comparator.io.output.winnerIndex === i)) {
      headValidReg(i) := False
    }
  }

  when(comparator.io.input.fire)  { winnerPendingReg := True }
  when(comparator.io.output.fire) { winnerPendingReg := False }

  accumulator.io.input.valid  := comparator.io.output.valid
  accumulator.io.input.row    := comparator.io.output.element.row
  accumulator.io.input.task   := comparator.io.output.element.task
  accumulator.io.input.col    := comparator.io.output.element.col
  accumulator.io.input.value  := comparator.io.output.element.value
  accumulator.io.input.last   := False
  comparator.io.output.ready  := accumulator.io.input.ready

  val allStreamsDrained = activeReg && streamEndedReg.andR &&
    !headValidReg.orR && !winnerPendingReg && !comparator.io.output.valid

  accumulator.io.flush := allStreamsDrained
  accumulator.io.start := io.start && !activeReg && accumulator.io.idle
  io.output << accumulator.io.output
  io.done := activeReg && accumulator.io.done
  io.idle := !activeReg && accumulator.io.idle

  when(io.done) {
    activeReg := False
  }
  when(io.start) {
    assert(io.idle, "APE 启动时必须处于空闲状态")
    activeReg        := True
    headValidReg     := 0
    streamEndedReg   := io.inputComplete
    winnerPendingReg := False
  }
}

// ============================================================================
// ApeEngine：带 8 路读取器、页面申请/释放与写回器的完整 APE 归并引擎
// ============================================================================
class ApeEngine(
  indexBits: Int  = 32,
  taskBits: Int   = 16,
  tagBits: Int    = 16,
  fetchDepth: Int = 4
) extends Component {
  val radix = 8

  val io = new Bundle {
    val merge            = slave(Stream(MergeDescriptor(radix, indexBits)))
    val page             = slave(Stream(UInt(64 bits)))
    val release          = master(Stream(UInt(64 bits)))
    val capacityElements = in(UInt(32 bits))
    val columnLimit      = in(UInt(indexBits bits))
    val memoryRequests   = Vec(master(Stream(MemoryRequest(tagBits, indexBits))), radix + 1)
    val memoryResponses  = Vec(slave(Stream(MemoryResponse(tagBits))), radix + 1)
    val output           = master(Stream(PsumDescriptor(indexBits)))
    val busy             = out(Bool())
    val failed           = out(Bool())
  }

  object EngineState extends SpinalEnum {
    val IDLE, WAIT_PAGE, START_WRITER, START_INPUTS, RUN, WAIT_DESCRIPTOR, RELEASE = newElement()
  }

  val stateReg        = Reg(EngineState()) init (EngineState.IDLE)
  val contextReg      = Reg(MergeDescriptor(radix, indexBits))
  val capacityReg     = Reg(UInt(32 bits)) init (0)
  val columnsReg      = Reg(UInt(indexBits bits)) init (0)
  val outputPageReg   = Reg(UInt(64 bits)) init (0)
  val taskCounterReg  = Reg(UInt(taskBits bits)) init (0)
  val currentTaskReg  = Reg(UInt(taskBits bits)) init (0)
  val completedReg    = Reg(Bits(radix bits)) init (0)
  val apeFinishedReg  = Reg(Bool()) init (False)
  val releaseIndexReg = Reg(UInt(log2Up(radix + 1) bits)) init (0)
  val failedReg       = Reg(Bool()) init (False)

  val readers = Array.fill(radix)(new FiberReader(indexBits, taskBits, tagBits, fetchDepth))
  val ape     = new Ape(radix, indexBits, taskBits)
  val writer  = new RowWriter(indexBits, taskBits, tagBits)

  val subFailed = readers.map(_.io.failed).reduce(_ || _) || writer.io.failed
  val badColumn = (stateReg === EngineState.RUN) && ape.io.output.valid && (ape.io.output.col >= columnsReg)
  val fatal     = failedReg || subFailed || badColumn

  io.failed      := fatal
  io.busy        := stateReg =/= EngineState.IDLE
  io.merge.ready := (stateReg === EngineState.IDLE) && !fatal
  io.page.ready  := (stateReg === EngineState.WAIT_PAGE) && !fatal

  val validCount   = (io.merge.count >= 1) && (io.merge.count <= radix) && (io.columnLimit =/= 0)
  val inputPagesOk = Bool()
  inputPagesOk := True
  for (i <- 0 until radix) {
    val sourceLast = io.merge.addresses(i).resize(65) + (io.merge.lengths(i).resize(65) |<< 1) - 1
    when((U(i) < io.merge.count) && (io.merge.lengths(i) =/= 0) && ((io.merge.addresses(i) === 0) || sourceLast(64))) {
      inputPagesOk := False
    }
    for (j <- 0 until i) {
      when((U(i) < io.merge.count) && (io.merge.addresses(i) =/= 0) && (io.merge.addresses(i) === io.merge.addresses(j))) {
        inputPagesOk := False
      }
    }
  }

  when(io.merge.fire) {
    when(!validCount || !inputPagesOk) {
      failedReg := True
    } otherwise {
      contextReg      := io.merge.payload
      capacityReg     := io.capacityElements
      columnsReg      := io.columnLimit
      currentTaskReg  := taskCounterReg
      taskCounterReg  := taskCounterReg + 1
      for (i <- 0 until radix) completedReg(i) := U(i) >= io.merge.count
      apeFinishedReg  := False
      releaseIndexReg := 0
      stateReg        := EngineState.WAIT_PAGE
    }
  }

  val outputPageOk = Bool()
  outputPageOk := io.page.payload =/= 0
  for (i <- 0 until radix) {
    when((U(i) < contextReg.count) && (io.page.payload === contextReg.addresses(i))) {
      outputPageOk := False
    }
  }

  when(io.page.fire) {
    when(!outputPageOk) {
      failedReg := True
      stateReg  := EngineState.IDLE
    } otherwise {
      outputPageReg := io.page.payload
      stateReg      := EngineState.START_WRITER
    }
  }

  writer.io.start.valid            := (stateReg === EngineState.START_WRITER) && !fatal
  writer.io.start.row              := contextReg.row
  writer.io.start.address          := outputPageReg
  writer.io.start.capacityElements := capacityReg
  writer.io.start.task             := currentTaskReg
  writer.io.start.fromMerge        := True
  when(writer.io.start.fire) {
    stateReg := EngineState.START_INPUTS
  }

  val allReadersReady = readers.zipWithIndex.map {
    case (reader, i) => (U(i) >= contextReg.count) || reader.io.start.ready
  }.reduce(_ && _)
  val launchNow = (stateReg === EngineState.START_INPUTS) && allReadersReady && ape.io.idle && !fatal

  ape.io.start         := launchNow
  ape.io.inputComplete := completedReg

  for (i <- 0 until radix) {
    val reader = readers(i)
    reader.io.start.valid    := launchNow && (U(i) < contextReg.count)
    reader.io.start.row      := contextReg.row
    reader.io.start.a        := 0
    reader.io.start.bRow     := 0
    reader.io.start.bAddress := contextReg.addresses(i)
    reader.io.start.bLength  := contextReg.lengths(i)
    reader.io.start.task     := currentTaskReg

    ape.io.inputs(i).valid   := reader.io.output.valid && (stateReg === EngineState.RUN) && !fatal
    ape.io.inputs(i).payload := reader.io.output.payload
    reader.io.output.ready   := ape.io.inputs(i).ready && (stateReg === EngineState.RUN) && !fatal

    when(reader.io.done.valid) {
      completedReg(i) := True
    }

    io.memoryRequests(i).valid       := reader.io.memoryRequest.valid && !fatal
    io.memoryRequests(i).payload     := reader.io.memoryRequest.payload
    reader.io.memoryRequest.ready    := io.memoryRequests(i).ready && !fatal
    reader.io.memoryResponse.valid   := io.memoryResponses(i).valid && !fatal
    reader.io.memoryResponse.payload := io.memoryResponses(i).payload
    io.memoryResponses(i).ready      := reader.io.memoryResponse.ready && !fatal
  }

  when(launchNow) {
    stateReg := EngineState.RUN
  }

  writer.io.input.valid   := ape.io.output.valid && (stateReg === EngineState.RUN) && !fatal
  writer.io.input.payload := ape.io.output.payload
  ape.io.output.ready     := writer.io.input.ready && (stateReg === EngineState.RUN) && !fatal
  writer.io.finish        := ape.io.done && (stateReg === EngineState.RUN) && !fatal

  when(ape.io.done && (stateReg === EngineState.RUN)) {
    apeFinishedReg := True
  }
  when((stateReg === EngineState.RUN) && apeFinishedReg && completedReg.andR) {
    stateReg := EngineState.WAIT_DESCRIPTOR
  }

  io.memoryRequests(radix).valid     := writer.io.memoryRequest.valid && !fatal
  io.memoryRequests(radix).payload   := writer.io.memoryRequest.payload
  writer.io.memoryRequest.ready      := io.memoryRequests(radix).ready && !fatal
  writer.io.memoryResponse.valid     := io.memoryResponses(radix).valid && !fatal
  writer.io.memoryResponse.payload   := io.memoryResponses(radix).payload
  io.memoryResponses(radix).ready    := writer.io.memoryResponse.ready && !fatal

  io.output.valid        := (stateReg === EngineState.WAIT_DESCRIPTOR) && writer.io.output.valid && !fatal
  io.output.payload      := writer.io.output.payload
  writer.io.output.ready := (stateReg === EngineState.WAIT_DESCRIPTOR) && io.output.ready && !fatal

  when(io.output.fire) {
    releaseIndexReg := 0
    stateReg        := EngineState.RELEASE
  }

  val currentInputPage = contextReg.addresses(releaseIndexReg.resize(log2Up(radix)))
  io.release.valid   := (stateReg === EngineState.RELEASE) && (releaseIndexReg < contextReg.count) &&
    (currentInputPage =/= 0) && !fatal
  io.release.payload := currentInputPage

  when((stateReg === EngineState.RELEASE) && !fatal) {
    when(releaseIndexReg >= contextReg.count) {
      stateReg := EngineState.IDLE
    } elsewhen ((currentInputPage === 0) || io.release.fire) {
      releaseIndexReg := releaseIndexReg + 1
    }
  }

  when(subFailed || badColumn) {
    failedReg := True
    stateReg  := EngineState.IDLE
  }
}
