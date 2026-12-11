package spada.scheduler

import spinal.core._
import spinal.lib._
import spada.common.{MemoryRequest, MemoryResponse}

// ============================================================================
// CsrReadCommand / CsrReadResult：CSR 双字读取命令与返回结果包
// ============================================================================

/** 读取 CSR 数组（单 word 或连续双 word）的命令包 */
case class CsrReadCommand(indexBits: Int = 32) extends Bundle {
  val address  = UInt(64 bits)         // 起始 word 地址（不是字节地址）
  val pair     = Bool()                // True 表示连续读取两个相邻 word（如一对 offsets 或 col/val 对）
  val ownerRow = UInt(indexBits bits)  // 本次读取归属的原始 A/C 行号
}

/** CSR 读取器返回的相邻两个 word 结果包 */
case class CsrReadResult() extends Bundle {
  val first  = Bits(64 bits)  // 第 1 个 word 数据
  val second = Bits(64 bits)  // 第 2 个 word 数据（当 pair = False 时固定为 0）
  val error  = Bool()         // 外存错误、tag 不匹配或地址溢出标志
}

// ============================================================================
// CsrWindowReader：CSR 连续单字/双字读取器
// 功能说明：
//   1. 顺序读取 1 个或 2 个连续的 64 位 word（每次只发 1 个未决请求，收到应答后再发第 2 个）。
//   2. TaskManager 用它读取 A/B 矩阵的相邻行偏移（offsets[r], offsets[r+1]）或单个元素的（列号, 数值）对。
// ============================================================================
class CsrWindowReader(
  indexBits: Int = 32,
  tagBits: Int   = 16
) extends Component {
  // ---------- 1. 参数检查 ----------
  require(indexBits > 0 && indexBits <= 64 && tagBits > 0)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val command        = slave(Stream(CsrReadCommand(indexBits)))
    val result         = master(Stream(CsrReadResult()))
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val busy           = out(Bool())
  }

  // ---------- 3. 状态定义与内部寄存器 ----------
  object ReadState extends SpinalEnum {
    val IDLE, REQUEST_FIRST, WAIT_FIRST, REQUEST_SECOND, WAIT_SECOND, REPLY = newElement()
  }

  val stateReg   = Reg(ReadState()) init (ReadState.IDLE)
  val commandReg = Reg(CsrReadCommand(indexBits))
  val resultReg  = Reg(CsrReadResult())

  // ---------- 4. 组合逻辑 ----------
  val isSecondWord = (stateReg === ReadState.REQUEST_SECOND) || (stateReg === ReadState.WAIT_SECOND)

  io.command.ready := stateReg === ReadState.IDLE
  io.result.valid  := stateReg === ReadState.REPLY
  io.result.payload := resultReg
  io.busy          := stateReg =/= ReadState.IDLE

  io.memoryRequest.valid     := (stateReg === ReadState.REQUEST_FIRST) || (stateReg === ReadState.REQUEST_SECOND)
  io.memoryRequest.address   := commandReg.address + (stateReg === ReadState.REQUEST_SECOND).asUInt.resize(64)
  io.memoryRequest.write     := False
  io.memoryRequest.data      := 0
  io.memoryRequest.tag       := (stateReg === ReadState.REQUEST_SECOND).asUInt.resize(tagBits)
  io.memoryRequest.cacheable := False  // CSR 元数据与 A 矩阵采用直通访问，不占用 B/C 共享缓存
  io.memoryRequest.isPsum    := False
  io.memoryRequest.fiber     := commandReg.address
  io.memoryRequest.ownerRow  := commandReg.ownerRow

  io.memoryResponse.ready := (stateReg === ReadState.WAIT_FIRST) || (stateReg === ReadState.WAIT_SECOND)

  // ---------- 5. 状态机与时序更新 ----------
  when(io.command.fire) {
    commandReg        := io.command.payload
    resultReg.first   := 0
    resultReg.second  := 0
    resultReg.error   := False
    stateReg          := ReadState.REQUEST_FIRST

    // 若需要读连续两个 word 且起始地址已经是全 1（0xFFFF_FFFF_FFFF_FFFF），+1 会溢出
    when(io.command.pair && io.command.address.andR) {
      resultReg.error := True
      stateReg        := ReadState.REPLY
    }
  }

  when(io.memoryRequest.fire) {
    stateReg := Mux(stateReg === ReadState.REQUEST_FIRST, ReadState.WAIT_FIRST, ReadState.WAIT_SECOND)
  }

  when(io.memoryResponse.fire) {
    val waitingSecond = stateReg === ReadState.WAIT_SECOND
    val badResponse   = io.memoryResponse.error || (io.memoryResponse.tag =/= waitingSecond.asUInt.resize(tagBits))

    when(waitingSecond) {
      resultReg.second := io.memoryResponse.data
    } otherwise {
      resultReg.first := io.memoryResponse.data
    }

    when(badResponse) {
      resultReg.error := True
      stateReg        := ReadState.REPLY
    } elsewhen (!waitingSecond && commandReg.pair) {
      stateReg := ReadState.REQUEST_SECOND
    } otherwise {
      stateReg := ReadState.REPLY
    }
  }

  when(io.result.fire) {
    stateReg := ReadState.IDLE
  }
}
