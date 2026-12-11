package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// BFetcher：MPE 单条通道的 B 矩阵行读取器（对应论文 Figure 4 中的 B fetcher）
// 功能说明：
//   1. 接收一条 LaneTask，得知要读取的 B 行起始地址 bAddress 和非零元个数 bLength。
//   2. 每个非零元占 2 个 64-bit word：先发读请求取列号（INDEX），再发读请求取数值（VALUE）。
//   3. 内部维护一个深度为 depth 的小型移位缓冲队列，始终向后面的 PairSortArray 展示队首 2 项。
// ============================================================================
class BFetcher(
  depth: Int     = 4,
  indexBits: Int = 32,
  taskBits: Int  = 16,
  tagBits: Int   = 16
) extends Component {
  // ---------- 1. 参数检查 ----------
  require(depth >= 2, "BFetcher 至少需要缓存 2 个候选元素供 PairSortArray 比较")
  require(indexBits > 0 && indexBits <= 64)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val start        = slave(Stream(LaneTask(indexBits, taskBits)))
    val cmd          = master(Stream(MemoryRequest(tagBits, indexBits)))
    val rsp          = slave(Stream(MemoryResponse(tagBits)))

    val candidates   = out(PQueueBatch(indexBits, taskBits))  // 向 PairSortArray 展示的队首 2 项
    val consumeCount = in(UInt(2 bits))                       // 本拍被下游真正取走的个数（0、1 或 2）
    val scalarA      = out(Bits(64 bits))                     // 当前通道绑定的 A 标量值

    val completed    = out(Bool())                            // B 行所有元素已全部取回缓冲区
    val done         = master(Flow(UInt(taskBits bits)))      // 取回最后一项（或空行）时的单拍完成脉冲
    val busy         = out(Bool())                            // 仍在读取或缓冲区尚未排空
    val failed       = out(Bool())                            // 内存响应错误标志
    val occupancy    = out(UInt(log2Up(depth + 1) bits))      // 当前缓冲区内的有效元素个数
  }

  // ---------- 3. 状态机枚举与内部寄存器 ----------
  object FetchState extends SpinalEnum {
    val IDLE, INDEX_CMD, INDEX_RSP, VALUE_CMD, VALUE_RSP = newElement()
  }

  val stateReg       = Reg(FetchState()) init (FetchState.IDLE)
  val taskReg        = Reg(LaneTask(indexBits, taskBits))
  val elemIndexReg   = Reg(UInt(32 bits)) init (0)
  val localTagBits   = scala.math.min(tagBits, 8)
  val tagCounterReg  = Reg(UInt(localTagBits bits)) init (0)
  val expectedTagReg = Reg(UInt(tagBits bits)) init (0)
  val fetchedColReg  = Reg(UInt(indexBits bits)) init (0)
  val fetchDoneReg   = Reg(Bool()) init (False)
  val failedReg      = Reg(Bool()) init (False)

  // 候选元素移位缓冲槽与有效计数
  val bufferSlots = Vec.fill(depth)(Reg(SparseElement(indexBits, taskBits)))
  val countReg    = Reg(UInt(log2Up(depth + 1) bits)) init (0)

  // ---------- 4. 组合逻辑与数据通路 ----------
  io.occupancy  := countReg
  io.failed     := failedReg
  io.scalarA    := taskReg.a
  io.completed  := fetchDoneReg
  io.busy       := (stateReg =/= FetchState.IDLE) || (countReg =/= 0)
  io.start.ready := (stateReg === FetchState.IDLE) && (countReg === 0) && !failedReg

  // 发出 VALUE_CMD 前必须确保缓冲区有空位（countReg < depth），防止数据回来没地方放而堵死缓存响应端口
  val canSendCmd = (stateReg === FetchState.INDEX_CMD) ||
    ((stateReg === FetchState.VALUE_CMD) && (countReg < depth))
  val isValueStep = stateReg === FetchState.VALUE_CMD

  io.cmd.valid     := canSendCmd && !failedReg
  io.cmd.address   := taskReg.bAddress + (elemIndexReg.resize(64) |<< 1) + Mux(isValueStep, U(1, 64 bits), U(0, 64 bits))
  io.cmd.write     := False
  io.cmd.data      := 0
  io.cmd.tag       := tagCounterReg.resize(tagBits)
  io.cmd.cacheable := True
  io.cmd.isPsum    := False
  io.cmd.fiber     := taskReg.bRow.resize(64)
  io.cmd.ownerRow  := taskReg.row

  val canAcceptValueRsp = (countReg < depth) || (io.consumeCount =/= 0)
  io.rsp.ready := !failedReg && (
    (stateReg === FetchState.INDEX_RSP) ||
    ((stateReg === FetchState.VALUE_RSP) && canAcceptValueRsp)
  )

  // 始终对外展示槽位 0 和槽位 1
  io.candidates.items(0) := bufferSlots(0)
  io.candidates.items(1) := bufferSlots(1)
  io.candidates.mask     := 0
  when(countReg >= 1) { io.candidates.mask(0) := True }
  when(countReg >= 2) { io.candidates.mask(1) := True }

  val rspIsValid  = !io.rsp.error && (io.rsp.tag === expectedTagReg)
  val enqueueNow  = io.rsp.fire && (stateReg === FetchState.VALUE_RSP) && rspIsValid
  val isLastElem  = elemIndexReg === (taskReg.bLength - 1)
  val isEmptyStart = io.start.fire && (io.start.bLength === 0)

  io.done.valid   := (enqueueNow && isLastElem) || isEmptyStart
  io.done.payload := Mux(io.start.fire, io.start.task, taskReg.task)

  // ---------- 5. 缓冲区移位与状态机更新 ----------
  val insertPos = countReg - io.consumeCount.resize(countReg.getWidth)
  for (slotIdx <- 0 until depth) {
    when(io.consumeCount === 1) {
      if (slotIdx + 1 < depth) bufferSlots(slotIdx) := bufferSlots(slotIdx + 1)
    }
    when(io.consumeCount === 2) {
      if (slotIdx + 2 < depth) bufferSlots(slotIdx) := bufferSlots(slotIdx + 2)
    }
    when(enqueueNow && (insertPos === slotIdx)) {
      bufferSlots(slotIdx).row   := taskReg.row
      bufferSlots(slotIdx).col   := fetchedColReg
      bufferSlots(slotIdx).value := io.rsp.data
      bufferSlots(slotIdx).task  := taskReg.task
      bufferSlots(slotIdx).last  := isLastElem
    }
  }
  countReg := countReg - io.consumeCount.resize(countReg.getWidth) + enqueueNow.asUInt.resize(countReg.getWidth)

  // 请求握手后记录期待返回的 tag，并推进到等待响应状态
  when(io.cmd.fire) {
    expectedTagReg := tagCounterReg.resize(tagBits)
    tagCounterReg  := tagCounterReg + 1
    stateReg       := Mux(stateReg === FetchState.INDEX_CMD, FetchState.INDEX_RSP, FetchState.VALUE_RSP)
  }

  // 响应握手后保存列号或数值，推进下一个元素
  when(io.rsp.fire) {
    when(!rspIsValid) {
      failedReg := True
      stateReg  := FetchState.IDLE
    } elsewhen (stateReg === FetchState.INDEX_RSP) {
      fetchedColReg := io.rsp.data.asUInt.resize(indexBits)
      if (indexBits < 64) {
        when(io.rsp.data(63 downto indexBits).orR) {
          failedReg := True
          stateReg  := FetchState.IDLE
        } otherwise {
          stateReg := FetchState.VALUE_CMD
        }
      } else {
        stateReg := FetchState.VALUE_CMD
      }
    } otherwise {
      when(isLastElem) {
        stateReg     := FetchState.IDLE
        fetchDoneReg := True
      } otherwise {
        elemIndexReg := elemIndexReg + 1
        stateReg     := FetchState.INDEX_CMD
      }
    }
  }

  // 接收新通道任务
  when(io.start.fire) {
    taskReg      := io.start.payload
    elemIndexReg := 0
    fetchDoneReg := io.start.bLength === 0
    stateReg     := Mux(io.start.bLength === 0, FetchState.IDLE, FetchState.INDEX_CMD)
  }
}
