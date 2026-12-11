package spada.scheduler

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// OffsetScanConfig：启动 CSR 行偏移扫描器（OffsetScanner）的配置包
// ============================================================================
case class OffsetScanConfig(indexBits: Int = 32) extends Bundle {
  val rows       = UInt(indexBits bits)  // 矩阵 A 与最终矩阵 C 的总行数 M
  val aOffsets   = UInt(64 bits)         // A 矩阵 CSR offsets 数组的起始 word 地址
  val rowResults = UInt(64 bits)         // 输出行最终结果描述表的起始 word 地址（每行占 2 个 word：address, length）
}

// ============================================================================
// OffsetScanner：CSR 行偏移扫描器
// 功能说明：
//   1. 顺序读取矩阵 A 的 CSR 行偏移数组 offsets[0 .. M]，相邻偏移相减得出每行长度 length。
//   2. 在输出每行长度前，先把该行在 rowResults 表中的描述（address, length）初始化为 (0, 0)，
//      等两次写请求均收到写入确认（ACK）后，再将该行的 RowLength 发送给 BandPartitioner。
// ============================================================================
class OffsetScanner(
  indexBits: Int = 32,
  tagBits: Int   = 16
) extends Component {
  // ---------- 1. 参数检查 ----------
  require(indexBits >= 1 && indexBits <= 32 && tagBits >= 8)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val configure      = slave(Stream(OffsetScanConfig(indexBits)))
    val lengths        = master(Stream(RowLength(indexBits)))
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val busy           = out(Bool())
    val done           = out(Bool())
    val failed         = out(Bool())
  }

  // ---------- 3. 状态定义与内部寄存器 ----------
  object ScanState extends SpinalEnum {
    val IDLE, READ_FIRST_OFFSET, READ_NEXT_OFFSET, ZERO_ADDR_WORD, ZERO_LEN_WORD, WAIT_RSP, EMIT_LENGTH = newElement()
  }

  val stateReg       = Reg(ScanState()) init (ScanState.IDLE)
  val returnStateReg = Reg(ScanState()) init (ScanState.IDLE)
  val contextReg     = Reg(OffsetScanConfig(indexBits))
  val rowReg         = Reg(UInt(indexBits bits)) init (0)
  val prevOffsetReg  = Reg(UInt(64 bits)) init (0)
  val nextOffsetReg  = Reg(UInt(64 bits)) init (0)
  val rowLengthReg   = Reg(UInt(32 bits)) init (0)
  val isFirstReadReg = Reg(Bool()) init (False)
  val isNextReadReg  = Reg(Bool()) init (False)
  val tagSeqReg      = Reg(UInt(8 bits)) init (0)
  val expectedTagReg = Reg(UInt(tagBits bits)) init (0)
  val doneReg        = Reg(Bool()) init (False)
  val failedReg      = Reg(Bool()) init (False)

  // ---------- 4. 组合逻辑 ----------
  io.configure.ready      := stateReg === ScanState.IDLE
  io.busy                 := stateReg =/= ScanState.IDLE
  io.done                 := doneReg
  io.failed               := failedReg
  io.lengths.valid        := stateReg === ScanState.EMIT_LENGTH
  io.lengths.payload.row  := rowReg
  io.lengths.payload.length := rowLengthReg
  io.lengths.payload.last := (rowReg.resize(indexBits + 1) + 1) === contextReg.rows.resize(indexBits + 1)

  val isCmdState = (stateReg === ScanState.READ_FIRST_OFFSET) ||
    (stateReg === ScanState.READ_NEXT_OFFSET) ||
    (stateReg === ScanState.ZERO_ADDR_WORD) ||
    (stateReg === ScanState.ZERO_LEN_WORD)

  val targetAddr65 = UInt(65 bits)
  targetAddr65 := contextReg.aOffsets.resize(65)
  when(stateReg === ScanState.READ_NEXT_OFFSET) {
    targetAddr65 := contextReg.aOffsets.resize(65) + rowReg.resize(65) + 1
  }
  when(stateReg === ScanState.ZERO_ADDR_WORD) {
    targetAddr65 := contextReg.rowResults.resize(65) + (rowReg.resize(65) |<< 1)
  }
  when(stateReg === ScanState.ZERO_LEN_WORD) {
    targetAddr65 := contextReg.rowResults.resize(65) + (rowReg.resize(65) |<< 1) + 1
  }

  io.memoryRequest.valid             := isCmdState && !targetAddr65.msb
  io.memoryRequest.payload.address   := targetAddr65.resize(64)
  io.memoryRequest.payload.write     := (stateReg === ScanState.ZERO_ADDR_WORD) || (stateReg === ScanState.ZERO_LEN_WORD)
  io.memoryRequest.payload.data      := 0
  io.memoryRequest.payload.tag       := tagSeqReg.resize(tagBits)
  io.memoryRequest.payload.cacheable := False
  io.memoryRequest.payload.isPsum    := False
  io.memoryRequest.payload.fiber     := 0
  io.memoryRequest.payload.ownerRow  := rowReg
  io.memoryResponse.ready            := stateReg === ScanState.WAIT_RSP

  // ---------- 5. 状态机与时序更新 ----------
  when(io.configure.fire) {
    contextReg    := io.configure.payload
    rowReg        := 0
    prevOffsetReg := 0
    nextOffsetReg := 0
    rowLengthReg  := 0
    tagSeqReg     := 0
    doneReg       := False
    failedReg     := False
    when(io.configure.payload.rows === 0) {
      failedReg := True
    } otherwise {
      stateReg := ScanState.READ_FIRST_OFFSET
    }
  }

  when(isCmdState && targetAddr65.msb) {
    stateReg  := ScanState.IDLE
    failedReg := True
  }

  when(io.memoryRequest.fire) {
    expectedTagReg := tagSeqReg.resize(tagBits)
    tagSeqReg      := tagSeqReg + 1
    isFirstReadReg := stateReg === ScanState.READ_FIRST_OFFSET
    isNextReadReg  := stateReg === ScanState.READ_NEXT_OFFSET

    returnStateReg := ScanState.READ_NEXT_OFFSET
    when(stateReg === ScanState.READ_NEXT_OFFSET) {
      returnStateReg := ScanState.ZERO_ADDR_WORD
    }
    when(stateReg === ScanState.ZERO_ADDR_WORD) {
      returnStateReg := ScanState.ZERO_LEN_WORD
    }
    when(stateReg === ScanState.ZERO_LEN_WORD) {
      returnStateReg := ScanState.EMIT_LENGTH
    }
    stateReg := ScanState.WAIT_RSP
  }

  val rspOffset = io.memoryResponse.payload.data.asUInt
  val offsetDiff = rspOffset - prevOffsetReg

  when(io.memoryResponse.fire) {
    when(io.memoryResponse.payload.error || (io.memoryResponse.payload.tag =/= expectedTagReg)) {
      stateReg  := ScanState.IDLE
      failedReg := True
    } otherwise {
      stateReg := returnStateReg
      when(isFirstReadReg) {
        prevOffsetReg := rspOffset
        when(rspOffset =/= 0) {
          stateReg  := ScanState.IDLE
          failedReg := True
        }
      }
      when(isNextReadReg) {
        when((rspOffset < prevOffsetReg) || (offsetDiff(63 downto 32) =/= 0)) {
          stateReg  := ScanState.IDLE
          failedReg := True
        } otherwise {
          nextOffsetReg := rspOffset
          rowLengthReg  := offsetDiff.resize(32)
        }
      }
    }
  }

  when(io.lengths.fire) {
    prevOffsetReg := nextOffsetReg
    when(io.lengths.payload.last) {
      doneReg  := True
      stateReg := ScanState.IDLE
    } otherwise {
      rowReg   := rowReg + 1
      stateReg := ScanState.READ_NEXT_OFFSET
    }
  }
}
