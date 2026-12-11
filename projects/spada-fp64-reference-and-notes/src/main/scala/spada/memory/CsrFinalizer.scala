package spada.memory

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// FinalizerConfig：CSR 终结打包器（CsrFinalizer）的配置数据包
// ============================================================================
case class FinalizerConfig(indexBits: Int = 32) extends Bundle {
  val rows       = UInt(indexBits bits)  // 输出矩阵 C 的总行数 M
  val columns    = UInt(indexBits bits)  // 输出矩阵 C 的总列数 N（也是单行长度上界）
  val cOffsets   = UInt(64 bits)         // C 矩阵 CSR offsets 数组起始 word 地址（共 M+1 个 word）
  val cEntries   = UInt(64 bits)         // C 矩阵 CSR 非零元素（col, value 交错）起始 word 地址
  val rowResults = UInt(64 bits)         // 每行最终部分和描述表（address, length）的起始 word 地址
}

// ============================================================================
// CsrFinalizer：将按行分散存储的最终部分和打包为连续的 C 矩阵 CSR 数组
// 功能说明：
//   1. 先向 cOffsets[0] 写入 0（INIT_CMD -> INIT_ACK）。
//   2. 当第 row 行已经完成提交（row < io.availableRows）时，从 rowResults 表读取该行的（page, length）。
//   3. 依次从该页面读取每个非零元的（col, value），紧凑追加写入 cEntries[2 * nnz] 和 cEntries[2 * nnz + 1]。
//   4. 该行全部元素写完后，将新的累计非零元总数 nnz 写入 cOffsets[row + 1]，并向 PageAllocator 归还页面！
// ============================================================================
class CsrFinalizer(
  indexBits: Int = 32,
  tagBits: Int   = 16
) extends Component {
  // ---------- 1. 参数检查 ----------
  require(indexBits >= 1 && indexBits <= 32 && tagBits >= 1)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val configure      = slave(Stream(FinalizerConfig(indexBits)))
    val availableRows  = in(UInt(indexBits bits))
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val release        = master(Stream(UInt(64 bits)))
    val busy           = out(Bool())
    val done           = out(Bool())
    val failed         = out(Bool())
    val nnz            = out(UInt(64 bits))
  }

  // ---------- 3. 状态定义与内部寄存器 ----------
  object FinalState extends SpinalEnum {
    val IDLE, INIT_CMD, INIT_ACK,
        ROW_ADDRESS_CMD, ROW_ADDRESS_ACK, ROW_LENGTH_CMD, ROW_LENGTH_ACK,
        COL_CMD, COL_ACK, VALUE_CMD, VALUE_ACK,
        C_COL_CMD, C_COL_ACK, C_VALUE_CMD, C_VALUE_ACK,
        OFFSET_CMD, OFFSET_ACK, RELEASE_PAGE = newElement()
  }

  val stateReg       = Reg(FinalState()) init (FinalState.IDLE)
  val contextReg     = Reg(FinalizerConfig(indexBits))
  val rowReg         = Reg(UInt(indexBits bits)) init (0)
  val pageReg        = Reg(UInt(64 bits)) init (0)
  val lengthReg      = Reg(UInt(64 bits)) init (0)
  val elemIdxReg     = Reg(UInt(64 bits)) init (0)
  val columnReg      = Reg(UInt(64 bits)) init (0)
  val prevColReg     = Reg(UInt(64 bits)) init (0)
  val valueReg       = Reg(Bits(64 bits)) init (0)
  val nnzReg         = Reg(UInt(64 bits)) init (0)
  val doneReg        = Reg(Bool()) init (False)
  val failedReg      = Reg(Bool()) init (False)
  val tagSeqReg      = Reg(UInt(scala.math.min(tagBits, 8) bits)) init (0)
  val expectedTagReg = Reg(UInt(tagBits bits)) init (0)

  // ---------- 4. 组合逻辑 ----------
  val descAddr65   = contextReg.rowResults.resize(65) + (rowReg.resize(65) |<< 1)
  val srcAddr65    = pageReg.resize(65) + (elemIdxReg.resize(65) |<< 1)
  val dstAddr65    = contextReg.cEntries.resize(65) + (nnzReg.resize(65) |<< 1)
  val offsetAddr65 = contextReg.cOffsets.resize(65) + rowReg.resize(65) + 1

  val reqAddr65 = UInt(65 bits)
  reqAddr65 := 0
  switch(stateReg) {
    is(FinalState.INIT_CMD)        { reqAddr65 := contextReg.cOffsets.resize(65) }
    is(FinalState.ROW_ADDRESS_CMD) { reqAddr65 := descAddr65 }
    is(FinalState.ROW_LENGTH_CMD)  { reqAddr65 := descAddr65 + 1 }
    is(FinalState.COL_CMD)         { reqAddr65 := srcAddr65 }
    is(FinalState.VALUE_CMD)       { reqAddr65 := srcAddr65 + 1 }
    is(FinalState.C_COL_CMD)       { reqAddr65 := dstAddr65 }
    is(FinalState.C_VALUE_CMD)     { reqAddr65 := dstAddr65 + 1 }
    is(FinalState.OFFSET_CMD)      { reqAddr65 := offsetAddr65 }
  }

  val isPsumRead   = (stateReg === FinalState.COL_CMD) || (stateReg === FinalState.VALUE_CMD)
  val isFinalWrite = (stateReg === FinalState.C_COL_CMD) || (stateReg === FinalState.C_VALUE_CMD)
  val isReadCmd    = (stateReg === FinalState.ROW_ADDRESS_CMD) || (stateReg === FinalState.ROW_LENGTH_CMD) || isPsumRead
  val isWriteCmd   = (stateReg === FinalState.INIT_CMD) || (stateReg === FinalState.OFFSET_CMD) || isFinalWrite
  val isCmdState   = isReadCmd || isWriteCmd
  val rowReady     = (stateReg =/= FinalState.ROW_ADDRESS_CMD) || (rowReg < io.availableRows)

  val isAckState = (stateReg === FinalState.INIT_ACK) || (stateReg === FinalState.ROW_ADDRESS_ACK) ||
    (stateReg === FinalState.ROW_LENGTH_ACK) || (stateReg === FinalState.COL_ACK) ||
    (stateReg === FinalState.VALUE_ACK) || (stateReg === FinalState.C_COL_ACK) ||
    (stateReg === FinalState.C_VALUE_ACK) || (stateReg === FinalState.OFFSET_ACK)

  val addrOverflow = reqAddr65(64) || (isFinalWrite && nnzReg(63))

  io.configure.ready      := (stateReg === FinalState.IDLE) && !failedReg
  io.busy                 := stateReg =/= FinalState.IDLE
  io.done                 := doneReg
  io.failed               := failedReg
  io.nnz                  := nnzReg
  io.release.valid        := (stateReg === FinalState.RELEASE_PAGE) && !failedReg
  io.release.payload      := pageReg

  io.memoryRequest.valid     := isCmdState && rowReady && !addrOverflow && !failedReg
  io.memoryRequest.address   := reqAddr65.resize(64)
  io.memoryRequest.write     := isWriteCmd
  io.memoryRequest.data      := 0
  switch(stateReg) {
    is(FinalState.C_COL_CMD)   { io.memoryRequest.data := columnReg.asBits }
    is(FinalState.C_VALUE_CMD) { io.memoryRequest.data := valueReg }
    is(FinalState.OFFSET_CMD)  { io.memoryRequest.data := nnzReg.asBits }
  }
  io.memoryRequest.tag       := tagSeqReg.resize(tagBits)
  io.memoryRequest.cacheable := isPsumRead
  io.memoryRequest.isPsum    := isPsumRead
  io.memoryRequest.fiber     := Mux(isPsumRead, pageReg, U(0, 64 bits))
  io.memoryRequest.ownerRow  := rowReg
  io.memoryResponse.ready    := isAckState && !failedReg

  // ---------- 5. 状态机与时序更新 ----------
  def advanceToNextRow(): Unit = {
    when(rowReg === contextReg.rows - 1) {
      stateReg := FinalState.IDLE
      doneReg  := True
    } otherwise {
      rowReg   := rowReg + 1
      stateReg := FinalState.ROW_ADDRESS_CMD
    }
  }

  when(isCmdState && addrOverflow) {
    failedReg := True
    stateReg  := FinalState.IDLE
  }

  when(io.memoryRequest.fire) {
    expectedTagReg := tagSeqReg.resize(tagBits)
    tagSeqReg      := tagSeqReg + 1
    switch(stateReg) {
      is(FinalState.INIT_CMD)        { stateReg := FinalState.INIT_ACK }
      is(FinalState.ROW_ADDRESS_CMD) { stateReg := FinalState.ROW_ADDRESS_ACK }
      is(FinalState.ROW_LENGTH_CMD)  { stateReg := FinalState.ROW_LENGTH_ACK }
      is(FinalState.COL_CMD)         { stateReg := FinalState.COL_ACK }
      is(FinalState.VALUE_CMD)       { stateReg := FinalState.VALUE_ACK }
      is(FinalState.C_COL_CMD)       { stateReg := FinalState.C_COL_ACK }
      is(FinalState.C_VALUE_CMD)     { stateReg := FinalState.C_VALUE_ACK }
      is(FinalState.OFFSET_CMD)      { stateReg := FinalState.OFFSET_ACK }
    }
  }

  when(io.memoryResponse.fire) {
    when(io.memoryResponse.error || (io.memoryResponse.tag =/= expectedTagReg)) {
      failedReg := True
      stateReg  := FinalState.IDLE
    } otherwise {
      switch(stateReg) {
        is(FinalState.INIT_ACK) {
          stateReg := FinalState.ROW_ADDRESS_CMD
        }
        is(FinalState.ROW_ADDRESS_ACK) {
          pageReg  := io.memoryResponse.data.asUInt
          stateReg := FinalState.ROW_LENGTH_CMD
        }
        is(FinalState.ROW_LENGTH_ACK) {
          val recvLen  = io.memoryResponse.data.asUInt
          val pageLast = pageReg.resize(65) + (recvLen.resize(65) |<< 1) - 1
          when(
            (recvLen > contextReg.columns.resize(64)) || ((pageReg === 0) && (recvLen =/= 0)) ||
            ((recvLen =/= 0) && (recvLen(63) || pageLast(64)))
          ) {
            failedReg := True
            stateReg  := FinalState.IDLE
          } otherwise {
            lengthReg  := recvLen
            elemIdxReg := 0
            prevColReg := 0
            stateReg   := Mux(recvLen === 0, FinalState.OFFSET_CMD, FinalState.COL_CMD)
          }
        }
        is(FinalState.COL_ACK) {
          val recvCol = io.memoryResponse.data.asUInt
          when((recvCol >= contextReg.columns.resize(64)) || ((elemIdxReg =/= 0) && (recvCol <= prevColReg))) {
            failedReg := True
            stateReg  := FinalState.IDLE
          } otherwise {
            columnReg  := recvCol
            prevColReg := recvCol
            stateReg   := FinalState.VALUE_CMD
          }
        }
        is(FinalState.VALUE_ACK) {
          valueReg := io.memoryResponse.data
          stateReg := FinalState.C_COL_CMD
        }
        is(FinalState.C_COL_ACK) {
          stateReg := FinalState.C_VALUE_CMD
        }
        is(FinalState.C_VALUE_ACK) {
          nnzReg     := nnzReg + 1
          elemIdxReg := elemIdxReg + 1
          stateReg   := Mux((elemIdxReg + 1) === lengthReg, FinalState.OFFSET_CMD, FinalState.COL_CMD)
        }
        is(FinalState.OFFSET_ACK) {
          when(pageReg =/= 0) {
            stateReg := FinalState.RELEASE_PAGE
          } otherwise {
            advanceToNextRow()
          }
        }
      }
    }
  }

  when(io.release.fire) {
    advanceToNextRow()
  }

  when(io.configure.fire) {
    when((io.configure.rows === 0) || (io.configure.columns === 0)) {
      failedReg := True
    } otherwise {
      contextReg := io.configure.payload
      rowReg     := 0
      pageReg    := 0
      lengthReg  := 0
      elemIdxReg := 0
      columnReg  := 0
      prevColReg := 0
      valueReg   := 0
      nnzReg     := 0
      doneReg    := False
      stateReg   := FinalState.INIT_CMD
    }
  }
}
