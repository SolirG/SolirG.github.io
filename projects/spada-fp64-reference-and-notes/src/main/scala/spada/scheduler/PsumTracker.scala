package spada.scheduler

import spinal.core._
import spinal.lib._

// ============================================================================
// PsumDescriptor / MergeDescriptor：部分和行描述与 APE 归并任务描述数据包
// ============================================================================

/** 一条已经写入内存（或缓存）的部分和行（Psum Row）的地址与长度描述 */
case class PsumDescriptor(indexBits: Int = 32) extends Bundle {
  val row       = UInt(indexBits bits)  // 归属的最终输出矩阵 C 的行号 m
  val address   = UInt(64 bits)         // 该部分和行在内存中的起始 word 地址
  val length    = UInt(32 bits)         // 该部分和行包含的有效非零元个数
  val fromMerge = Bool()                // True 表示由 APE 归并产生，False 表示由 MPE 乘法产生
}

/** 派发给单个 APE 的多路归并任务包（最多同时归并 radix = 8 条部分和行） */
case class MergeDescriptor(radix: Int = 8, indexBits: Int = 32) extends Bundle {
  val row       = UInt(indexBits bits)               // 归属的最终输出矩阵 C 的行号 m
  val count     = UInt(log2Up(radix + 1) bits)       // 本次实际参与归并的部分和行数量（2 ~ radix）
  val addresses = Vec(UInt(64 bits), radix)          // 各条待归并部分和行的起始 word 地址
  val lengths   = Vec(UInt(32 bits), radix)          // 各条待归并部分和行的非零元长度
}

// ============================================================================
// PsumTracker：部分和硬件跟踪表（对应论文 §4.3 Figure 6）
// 功能说明：
//   1. 内部维护 entries（默认 16）个表项，每个表项跟踪矩阵 C 的某一行 c_m。
//   2. 每个表项内有一个深度为 listDepth（默认 10）的环形缓冲区，存放该行尚未归并的部分和地址。
//   3. 当某行积攒的部分和数量 >= radix（8），或该行在本 Pass 的乘法已全部完成（done=True）且数量 > 1 时，
//      自动弹出最多 8 条部分和生成 MergeDescriptor 派发给 APE，并预留 1 个返回槽位（inFlight + 1）。
//   4. 当某行乘法全部完成、没有在途 APE 任务（inFlight == 0）且只剩最后 1 条部分和时，
//      将该部分和作为该行的最终结果（result）输出给 ResultTableWriter！
// ============================================================================
class PsumTracker(
  entries: Int   = 16,
  listDepth: Int = 10,
  radix: Int     = 8,
  indexBits: Int = 32,
  probePorts: Int = 1
) extends Component {
  // ---------- 1. 参数检查与位宽计算 ----------
  require(entries >= 2 && isPow2(entries), "表项数 entries 必须是 2 的幂")
  require(listDepth >= radix && radix >= 2, "环形列表深度 listDepth 必须至少容纳一轮 radix 归并")
  require(probePorts >= 1)

  val slotBits    = log2Up(entries)
  val pointerBits = log2Up(listDepth)
  val countBits   = log2Up(listDepth + 1)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val push       = slave(Stream(PsumDescriptor(indexBits)))
    val passDone   = slave(Flow(UInt(indexBits bits)))            // 通知某行的所有 MPE 乘法任务已结束
    val merge      = master(Stream(MergeDescriptor(radix, indexBits)))
    val result     = master(Stream(PsumDescriptor(indexBits)))
    val pushProbes = in(Vec(PsumDescriptor(indexBits), probePorts)) // 仲裁前预查询各来源是否可入表
    val pushAdmit  = out(Bits(probePorts bits))
    val busy       = out(Bool())
  }

  // ---------- 3. 硬件表寄存器阵列（对应 Figure 6 的每一行与环形队列） ----------
  val entryActiveReg = Vec.fill(entries)(Reg(Bool()) init (False))
  val entryRowReg    = Vec.fill(entries)(Reg(UInt(indexBits bits)) init (0))
  val mulDoneReg     = Vec.fill(entries)(Reg(Bool()) init (False))
  val itemCountReg   = Vec.fill(entries)(Reg(UInt(countBits bits)) init (0))
  val headPtrReg     = Vec.fill(entries)(Reg(UInt(pointerBits bits)) init (0))
  val tailPtrReg     = Vec.fill(entries)(Reg(UInt(pointerBits bits)) init (0))
  val inFlightReg    = Vec.fill(entries)(Reg(UInt(32 bits)) init (0))

  val addrListReg    = Vec.fill(entries)(Vec.fill(listDepth)(Reg(UInt(64 bits)) init (0)))
  val lenListReg     = Vec.fill(entries)(Vec.fill(listDepth)(Reg(UInt(32 bits)) init (0)))

  // 输出挂起寄存器
  val pendingMergeReg  = Reg(Bool()) init (False)
  val pendingResultReg = Reg(Bool()) init (False)
  val selectedSlotReg  = Reg(UInt(slotBits bits)) init (0)
  val mergePayloadReg  = Reg(MergeDescriptor(radix, indexBits))
  val resultPayloadReg = Reg(PsumDescriptor(indexBits))

  // ---------- 4. 组合逻辑：环形指针计算、表项查找与准入检查 ----------
  io.merge.valid    := pendingMergeReg
  io.merge.payload  := mergePayloadReg
  io.result.valid   := pendingResultReg
  io.result.payload := resultPayloadReg

  /** 环形队列指针加法：超过 listDepth（如 10）时减去 listDepth 环绕回头部 */
  def wrapPointer(ptr: UInt, step: UInt): UInt = {
    val sum     = ptr.resize(pointerBits + 2) + step.resize(pointerBits + 2)
    val wrapped = UInt(pointerBits bits)
    wrapped := sum.resized
    when(sum >= listDepth) {
      wrapped := (sum - listDepth).resized
    }
    wrapped
  }

  // 查找当前 push 进来的行号是否已在表中，以及表中是否有空闲行
  val rowHit      = Bool()
  val hitSlotIdx  = UInt(slotBits bits)
  val hasFreeSlot = Bool()
  val freeSlotIdx = UInt(slotBits bits)

  rowHit      := False
  hitSlotIdx  := 0
  hasFreeSlot := False
  freeSlotIdx := 0

  for (i <- 0 until entries) {
    when(entryActiveReg(i) && (entryRowReg(i) === io.push.payload.row)) {
      rowHit     := True
      hitSlotIdx := i
    }
    when(!entryActiveReg(i)) {
      hasFreeSlot := True
      freeSlotIdx := i
    }
    when(io.passDone.valid && entryActiveReg(i) && (entryRowReg(i) === io.passDone.payload)) {
      mulDoneReg(i) := True
    }
  }
  val targetSlot = Mux(rowHit, hitSlotIdx, freeSlotIdx)

  // 扫描所有表项，寻找可输出最终结果（finalReady）或可发起归并（mergeReady）的候选表项
  val hasCandidate     = Bool()
  val candidateSlot    = UInt(slotBits bits)
  val candidateIsFinal = Bool()

  hasCandidate     := False
  candidateSlot    := 0
  candidateIsFinal := False

  for (i <- 0 until entries) {
    val finalReady = mulDoneReg(i) && (itemCountReg(i) === 1) && (inFlightReg(i) === 0)
    val mergeReady = (itemCountReg(i) >= radix) || (mulDoneReg(i) && (itemCountReg(i) > 1))
    when(entryActiveReg(i) && (finalReady || mergeReady)) {
      hasCandidate     := True
      candidateSlot    := i
      candidateIsFinal := finalReady
    }
  }

  val noOutputPending = !pendingMergeReg && !pendingResultReg

  /** 判断一条部分和描述 desc 当前是否允许入表（避免新 MPE 结果占满列表导致 APE 归并结果无处放回） */
  def canAdmit(desc: PsumDescriptor): Bool = {
    val found = Bool()
    val slot  = UInt(slotBits bits)
    found := False
    slot  := 0
    for (i <- 0 until entries) {
      when(entryActiveReg(i) && (entryRowReg(i) === desc.row)) {
        found := True
        slot  := i
      }
    }
    val totalReserved = itemCountReg(slot).resize(33) + inFlightReg(slot).resize(33)
    val allowFromMpe  = (!found && hasFreeSlot) || (found && (totalReserved < listDepth))
    val allowFromApe  = found && (inFlightReg(slot) =/= 0) && (itemCountReg(slot) < listDepth)

    !pendingResultReg &&
      Mux(desc.fromMerge, allowFromApe, allowFromMpe) &&
      (desc.fromMerge || pendingMergeReg || !hasCandidate)
  }

  io.push.ready := canAdmit(io.push.payload)
  for (p <- 0 until probePorts) {
    io.pushAdmit(p) := canAdmit(io.pushProbes(p))
  }

  // ---------- 5. 时序逻辑：入表、弹出归并任务与输出最终结果 ----------
  when(io.merge.fire) {
    pendingMergeReg := False
  }
  when(io.result.fire) {
    pendingResultReg                 := False
    entryActiveReg(selectedSlotReg)  := False
    itemCountReg(selectedSlotReg)    := U(0, countBits bits)
    mulDoneReg(selectedSlotReg)      := False
  }

  when(io.push.fire) {
    when(!rowHit) {
      entryActiveReg(targetSlot)  := True
      entryRowReg(targetSlot)     := io.push.payload.row
      // 注意：动态下标访问 Vec 时，常量必须显式写出位宽，否则 SpinalHDL 会推断出 0/1 位宽导致 WIDTH MISMATCH
      headPtrReg(targetSlot)      := U(0, pointerBits bits)
      tailPtrReg(targetSlot)      := U(1, pointerBits bits)
      itemCountReg(targetSlot)    := U(1, countBits bits)
      inFlightReg(targetSlot)     := U(0, 32 bits)
      mulDoneReg(targetSlot)      := io.passDone.valid && (io.passDone.payload === io.push.payload.row)
      addrListReg(targetSlot)(0)  := io.push.payload.address
      lenListReg(targetSlot)(0)   := io.push.payload.length
    } otherwise {
      val writePos = tailPtrReg(targetSlot)
      addrListReg(targetSlot)(writePos) := io.push.payload.address
      lenListReg(targetSlot)(writePos)  := io.push.payload.length
      tailPtrReg(targetSlot)            := wrapPointer(writePos, U(1, pointerBits + 1 bits))
      itemCountReg(targetSlot)          := itemCountReg(targetSlot) + 1
      when(io.push.payload.fromMerge) {
        inFlightReg(targetSlot) := inFlightReg(targetSlot) - 1
      }
    }
  }

  // 当没有正在挂起的输出且本拍没有 push 写入时，弹出归并任务或最终行结果
  when(noOutputPending && hasCandidate && !io.push.fire) {
    selectedSlotReg := candidateSlot
    when(candidateIsFinal) {
      val readPos = headPtrReg(candidateSlot)
      pendingResultReg           := True
      resultPayloadReg.row       := entryRowReg(candidateSlot)
      resultPayloadReg.address   := addrListReg(candidateSlot)(readPos)
      resultPayloadReg.length    := lenListReg(candidateSlot)(readPos)
      resultPayloadReg.fromMerge := False
    } otherwise {
      val takeCount = UInt(log2Up(radix + 1) bits)
      takeCount := radix
      when(itemCountReg(candidateSlot) < radix) {
        takeCount := itemCountReg(candidateSlot).resized
      }
      pendingMergeReg        := True
      mergePayloadReg.row    := entryRowReg(candidateSlot)
      mergePayloadReg.count  := takeCount
      for (j <- 0 until radix) {
        val pos = wrapPointer(headPtrReg(candidateSlot), U(j, pointerBits + 1 bits))
        mergePayloadReg.addresses(j) := addrListReg(candidateSlot)(pos)
        mergePayloadReg.lengths(j)   := lenListReg(candidateSlot)(pos)
        when(U(j) >= takeCount) {
          mergePayloadReg.addresses(j) := 0
          mergePayloadReg.lengths(j)   := 0
        }
      }
      headPtrReg(candidateSlot)  := wrapPointer(headPtrReg(candidateSlot), takeCount)
      itemCountReg(candidateSlot) := itemCountReg(candidateSlot) - takeCount.resized
      inFlightReg(candidateSlot)  := inFlightReg(candidateSlot) + 1
    }
  }

  io.busy := entryActiveReg.asBits.orR || pendingMergeReg || pendingResultReg
}
