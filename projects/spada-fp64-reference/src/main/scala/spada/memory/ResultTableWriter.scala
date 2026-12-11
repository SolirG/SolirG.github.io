package spada.memory

import spinal.core._
import spinal.lib._
import spada.common._
import spada.scheduler.PsumDescriptor

// ============================================================================
// ResultTableWriter：已完成行最终结果描述表写入器
// 功能说明：
//   1. 当某一行在 PsumTracker 中完成全部乘加与归并后，将其最终的（address, length）写入外存结果表。
//   2. 每行的描述占 2 个连续 word：base + 2 * row 存 address，base + 2 * row + 1 存 length。
//   3. 两次写请求均收到写入确认（ACK）后，发出 1 拍 committed 事件通知顶层控制器。
// ============================================================================
class ResultTableWriter(
  indexBits: Int = 32,
  tagBits: Int   = 16
) extends Component {
  // ---------- 1. 参数检查 ----------
  require(indexBits >= 1 && indexBits <= 32 && tagBits >= 1)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val input          = slave(Stream(PsumDescriptor(indexBits)))
    val base           = in(UInt(64 bits))
    val rows           = in(UInt(indexBits bits))
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val committed      = master(Flow(UInt(indexBits bits)))
    val busy           = out(Bool())
    val failed         = out(Bool())
  }

  // ---------- 3. 状态定义与内部寄存器 ----------
  object TableState extends SpinalEnum {
    val IDLE, ADDRESS_CMD, ADDRESS_ACK, LENGTH_CMD, LENGTH_ACK = newElement()
  }

  val stateReg       = Reg(TableState()) init (TableState.IDLE)
  val descReg        = Reg(PsumDescriptor(indexBits))
  val firstAddrReg   = Reg(UInt(64 bits)) init (0)
  val failedReg      = Reg(Bool()) init (False)
  val tagSeqReg      = Reg(UInt(scala.math.min(tagBits, 8) bits)) init (0)
  val expectedTagReg = Reg(UInt(tagBits bits)) init (0)

  // ---------- 4. 组合逻辑 ----------
  val inputFirstAddr65 = io.base.resize(65) + (io.input.row.resize(65) |<< 1)
  val inputLastAddr65  = inputFirstAddr65 + 1
  val isCmdState       = (stateReg === TableState.ADDRESS_CMD) || (stateReg === TableState.LENGTH_CMD)
  val isAckState       = (stateReg === TableState.ADDRESS_ACK) || (stateReg === TableState.LENGTH_ACK)

  io.input.ready             := (stateReg === TableState.IDLE) && !failedReg
  io.busy                    := stateReg =/= TableState.IDLE
  io.failed                  := failedReg
  io.memoryRequest.valid     := isCmdState && !failedReg
  io.memoryRequest.address   := firstAddrReg + Mux(stateReg === TableState.LENGTH_CMD, U(1, 64 bits), U(0, 64 bits))
  io.memoryRequest.write     := True
  io.memoryRequest.data      := Mux(
    stateReg === TableState.ADDRESS_CMD,
    descReg.address.asBits,
    descReg.length.asBits.resize(64)
  )
  io.memoryRequest.tag       := tagSeqReg.resize(tagBits)
  io.memoryRequest.cacheable := False
  io.memoryRequest.isPsum    := False
  io.memoryRequest.fiber     := 0
  io.memoryRequest.ownerRow  := descReg.row
  io.memoryResponse.ready    := isAckState && !failedReg

  io.committed.valid   := False
  io.committed.payload := descReg.row

  // ---------- 5. 状态机与时序更新 ----------
  when(io.input.fire) {
    when((io.rows === 0) || (io.input.row >= io.rows) || inputFirstAddr65(64) || inputLastAddr65(64)) {
      failedReg := True
    } otherwise {
      descReg      := io.input.payload
      firstAddrReg := inputFirstAddr65.resize(64)
      stateReg     := TableState.ADDRESS_CMD
    }
  }

  when(io.memoryRequest.fire) {
    expectedTagReg := tagSeqReg.resize(tagBits)
    tagSeqReg      := tagSeqReg + 1
    stateReg       := Mux(stateReg === TableState.ADDRESS_CMD, TableState.ADDRESS_ACK, TableState.LENGTH_ACK)
  }

  when(io.memoryResponse.fire) {
    when(io.memoryResponse.error || (io.memoryResponse.tag =/= expectedTagReg)) {
      failedReg := True
      stateReg  := TableState.IDLE
    } elsewhen (stateReg === TableState.ADDRESS_ACK) {
      stateReg := TableState.LENGTH_CMD
    } otherwise {
      io.committed.valid := True
      stateReg           := TableState.IDLE
    }
  }
}
