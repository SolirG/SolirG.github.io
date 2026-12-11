package spada.memory

import spinal.core._
import spinal.lib._
import spada.common._
import spada.scheduler.PsumDescriptor

// ============================================================================
// WriterStart：启动行写回器（RowWriter）的配置数据包
// ============================================================================
case class WriterStart(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val row              = UInt(indexBits bits)  // 输出行号 m
  val address          = UInt(64 bits)         // 预分配的内存页面起始 word 地址
  val capacityElements = UInt(32 bits)         // 页面最多可容纳的非零元素个数
  val task             = UInt(taskBits bits)   // 所属任务编号
  val fromMerge        = Bool()                // 标记该行来自 APE 归并还是 MPE 乘法
}

// ============================================================================
// RowWriter：稀疏部分和行写回器
// 功能说明：
//   1. 将 MPE 或 APE 算出的有序稀疏元素流逐个写入预分配的内存页面。
//   2. 每个非零元素写 2 个 word：先写列号（INDEX_CMD -> INDEX_ACK），再写数值（VALUE_CMD -> VALUE_ACK）。
//   3. 整行写完且全部收到写入确认（ACK）后，输出一条 PsumDescriptor 交给 PsumTracker。
// ============================================================================
class RowWriter(
  indexBits: Int = 32,
  taskBits: Int  = 16,
  tagBits: Int   = 16
) extends Component {
  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val start          = slave(Stream(WriterStart(indexBits, taskBits)))
    val input          = slave(Stream(SparseElement(indexBits, taskBits)))
    val finish         = in(Bool())
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val output         = master(Stream(PsumDescriptor(indexBits)))
    val busy           = out(Bool())
    val failed         = out(Bool())
  }

  // ---------- 2. 状态定义与内部寄存器 ----------
  object WriteState extends SpinalEnum {
    val IDLE, RECEIVE, INDEX_CMD, INDEX_ACK, VALUE_CMD, VALUE_ACK, RESULT = newElement()
  }

  val stateReg       = Reg(WriteState()) init (WriteState.IDLE)
  val contextReg     = Reg(WriterStart(indexBits, taskBits))
  val pendingElemReg = Reg(SparseElement(indexBits, taskBits))
  val writtenLenReg  = Reg(UInt(32 bits)) init (0)
  val closingReg     = Reg(Bool()) init (False)
  val failedReg      = Reg(Bool()) init (False)
  val tagCounterReg  = Reg(UInt(scala.math.min(tagBits, 8) bits)) init (0)
  val expectedTagReg = Reg(UInt(tagBits bits)) init (0)

  // ---------- 3. 组合逻辑 ----------
  val isValueCmd   = stateReg === WriteState.VALUE_CMD
  val writeAddr65  = contextReg.address.resize(65) + (writtenLenReg.resize(65) |<< 1) +
    Mux(isValueCmd, U(1, 65 bits), U(0, 65 bits))
  val addrOverflow = writeAddr65(64)

  io.failed      := failedReg
  io.busy        := stateReg =/= WriteState.IDLE
  io.start.ready := (stateReg === WriteState.IDLE) && !failedReg
  io.input.ready := (stateReg === WriteState.RECEIVE) && !closingReg && !failedReg

  io.memoryRequest.valid     := ((stateReg === WriteState.INDEX_CMD) || (stateReg === WriteState.VALUE_CMD)) &&
    !failedReg && !addrOverflow
  io.memoryRequest.address   := writeAddr65.resize(64)
  io.memoryRequest.write     := True
  io.memoryRequest.data      := Mux(
    stateReg === WriteState.INDEX_CMD,
    pendingElemReg.col.asBits.resize(64),
    pendingElemReg.value
  )
  io.memoryRequest.tag       := tagCounterReg.resize(tagBits)
  io.memoryRequest.cacheable := True
  io.memoryRequest.isPsum    := True
  io.memoryRequest.fiber     := contextReg.address
  io.memoryRequest.ownerRow  := contextReg.row

  io.memoryResponse.ready := ((stateReg === WriteState.INDEX_ACK) || (stateReg === WriteState.VALUE_ACK)) && !failedReg

  io.output.valid     := (stateReg === WriteState.RESULT) && !failedReg
  io.output.row       := contextReg.row
  io.output.address   := contextReg.address
  io.output.length    := writtenLenReg
  io.output.fromMerge := contextReg.fromMerge

  // ---------- 4. 状态机与时序更新 ----------
  when(io.finish && (stateReg =/= WriteState.IDLE)) {
    closingReg := True
  }
  when((stateReg === WriteState.RECEIVE) && closingReg) {
    stateReg := WriteState.RESULT
  }

  when(io.input.fire) {
    val metadataMismatch = (io.input.row =/= contextReg.row) ||
      (io.input.task =/= contextReg.task) ||
      (writtenLenReg >= contextReg.capacityElements)

    when(metadataMismatch) {
      failedReg := True
      stateReg  := WriteState.IDLE
    } otherwise {
      pendingElemReg := io.input.payload
      closingReg     := closingReg || io.input.last || io.finish
      stateReg       := WriteState.INDEX_CMD
    }
  }

  when(((stateReg === WriteState.INDEX_CMD) || (stateReg === WriteState.VALUE_CMD)) && addrOverflow) {
    failedReg := True
    stateReg  := WriteState.IDLE
  }

  when(io.memoryRequest.fire) {
    expectedTagReg := tagCounterReg.resize(tagBits)
    tagCounterReg  := tagCounterReg + 1
    stateReg       := Mux(stateReg === WriteState.INDEX_CMD, WriteState.INDEX_ACK, WriteState.VALUE_ACK)
  }

  when(io.memoryResponse.fire) {
    when(io.memoryResponse.error || (io.memoryResponse.tag =/= expectedTagReg)) {
      failedReg := True
      stateReg  := WriteState.IDLE
    } elsewhen (stateReg === WriteState.INDEX_ACK) {
      stateReg := WriteState.VALUE_CMD
    } otherwise {
      writtenLenReg := writtenLenReg + 1
      stateReg      := Mux(closingReg, WriteState.RESULT, WriteState.RECEIVE)
    }
  }

  when(io.output.fire) {
    stateReg   := WriteState.IDLE
    closingReg := False
  }

  when(io.start.fire) {
    contextReg    := io.start.payload
    writtenLenReg := 0
    closingReg    := io.finish
    stateReg      := Mux(io.finish, WriteState.RESULT, WriteState.RECEIVE)
  }
}
