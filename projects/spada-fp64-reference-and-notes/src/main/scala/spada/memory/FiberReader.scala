package spada.memory

import spinal.core._
import spinal.lib._
import spada.common._
import spada.mpe.BFetcher

// ============================================================================
// FiberReader：APE 归并输入端的部分和行读取器
// 功能说明：
//   1. 内部复用 BFetcher 的按地址顺序读取逻辑。
//   2. 将发出的内存读请求标记为部分和（isPsum = True），并每次向 APE 提供队首第 0 项。
// ============================================================================
class FiberReader(
  indexBits: Int = 32,
  taskBits: Int  = 16,
  tagBits: Int   = 16,
  depth: Int     = 4
) extends Component {
  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val start          = slave(Stream(LaneTask(indexBits, taskBits)))
    val output         = master(Stream(SparseElement(indexBits, taskBits)))
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val done           = master(Flow(UInt(taskBits bits)))
    val busy           = out(Bool())
    val failed         = out(Bool())
  }

  // ---------- 2. 子模块与内部寄存器 ----------
  val fetcher    = new BFetcher(depth, indexBits, taskBits, tagBits)
  val activeReg  = Reg(Bool()) init (False)
  val taskReg    = Reg(UInt(taskBits bits)) init (0)
  val addressReg = Reg(UInt(64 bits)) init (0)

  // ---------- 3. 组合逻辑连接 ----------
  fetcher.io.start.valid   := io.start.valid && !activeReg
  fetcher.io.start.payload := io.start.payload
  io.start.ready           := fetcher.io.start.ready && !activeReg

  fetcher.io.rsp << io.memoryResponse

  io.memoryRequest.valid     := fetcher.io.cmd.valid
  fetcher.io.cmd.ready       := io.memoryRequest.ready
  io.memoryRequest.address   := fetcher.io.cmd.address
  io.memoryRequest.write     := fetcher.io.cmd.write
  io.memoryRequest.data      := fetcher.io.cmd.data
  io.memoryRequest.tag       := fetcher.io.cmd.tag
  io.memoryRequest.cacheable := True
  io.memoryRequest.isPsum    := True
  io.memoryRequest.fiber     := addressReg
  io.memoryRequest.ownerRow  := fetcher.io.cmd.ownerRow

  io.output.valid        := fetcher.io.candidates.mask(0) && !fetcher.io.failed
  io.output.payload      := fetcher.io.candidates.items(0)
  fetcher.io.consumeCount := io.output.fire.asUInt.resize(2)

  io.done.valid   := activeReg && !fetcher.io.busy && !fetcher.io.failed
  io.done.payload := taskReg
  io.busy         := activeReg || fetcher.io.busy
  io.failed       := fetcher.io.failed

  // ---------- 4. 时序更新 ----------
  when(io.start.fire) {
    activeReg  := True
    taskReg    := io.start.task
    addressReg := io.start.bAddress
  }
  when(io.done.valid) {
    activeReg := False
  }
}
