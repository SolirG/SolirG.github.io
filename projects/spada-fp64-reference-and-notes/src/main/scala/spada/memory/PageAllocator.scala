package spada.memory

import spinal.core._
import spinal.lib._

// ============================================================================
// PagePoolConfig：部分和外存页面池的配置数据包
// ============================================================================
case class PagePoolConfig() extends Bundle {
  val base      = UInt(64 bits)  // 第 0 页的起始 word 地址（必须对齐到页面大小）
  val pageShift = UInt(6 bits)   // 每页包含 2^pageShift 个 64-bit word
  val limit     = UInt(64 bits)  // 页面池允许使用的地址上界（不含此地址）
}

// ============================================================================
// PageAllocator：基于空闲页号 FIFO 的外存页面分配与回收器
// 功能说明：
//   1. 初始化时将 0 .. pages-1 的空闲页号依次推入 freeFifo。
//   2. 分配（allocate）：从 freeFifo 弹出一个空闲页号 pageIdx，计算起始地址 base + (pageIdx << pageShift)，
//      并将 ownedReg(pageIdx) 标记为 True（表示已借出）。
//   3. 归还（release）：检查归还地址是否对齐、是否在池范围内且 ownedReg 为 True；
//      校验通过后将页号重新推回 freeFifo 并清除 ownedReg，实现外存空间的循环复用！
// ============================================================================
class PageAllocator(
  pages: Int     = 512,
  lineWords: Int = 16
) extends Component {
  // ---------- 1. 参数检查与位宽计算 ----------
  require(pages >= 2 && isPow2(pages), "页面总数 pages 必须是 2 的幂")
  require(lineWords >= 1 && isPow2(lineWords), "缓存行字数 lineWords 必须是 2 的幂")

  val pageBits  = log2Up(pages)
  val countBits = log2Up(pages + 1)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val configure   = slave(Stream(PagePoolConfig()))
    val allocate    = master(Stream(UInt(64 bits)))
    val release     = slave(Stream(UInt(64 bits)))
    val available   = out(UInt(countBits bits))
    val allocated   = out(UInt(countBits bits))
    val initialized = out(Bool())
    val failed      = out(Bool())
  }

  // ---------- 3. 内部存储与状态寄存器 ----------
  val freeFifo        = StreamFifo(UInt(pageBits bits), pages, latency = 1)
  val ownedReg        = Vec.fill(pages)(Reg(Bool()) init (False))
  val allocatedCntReg = Reg(UInt(countBits bits)) init (0)
  val baseAddrReg     = Reg(UInt(64 bits)) init (0)
  val pageShiftReg    = Reg(UInt(6 bits)) init (0)
  val configuredReg   = Reg(Bool()) init (False)
  val initializingReg = Reg(Bool()) init (False)
  val nextFreeIdxReg  = Reg(UInt(pageBits bits)) init (0)
  val failedReg       = Reg(Bool()) init (False)

  // ---------- 4. 组合逻辑 ----------
  io.configure.ready := !initializingReg && (allocatedCntReg === 0)
  val doReconfigure  = io.configure.fire
  freeFifo.io.flush  := doReconfigure

  val cfgPageWords = U(1, 64 bits) |<< io.configure.payload.pageShift
  val cfgPageMask  = cfgPageWords - 1
  val cfgPoolEnd65 = io.configure.payload.base.resize(65) +
    (U(pages, 65 bits) |<< io.configure.payload.pageShift)

  val configValid = (io.configure.payload.pageShift >= log2Up(lineWords)) &&
    (io.configure.payload.pageShift <= (63 - pageBits)) &&
    ((io.configure.payload.base & cfgPageMask) === 0) &&
    !cfgPoolEnd65.msb && (cfgPoolEnd65 <= io.configure.payload.limit.resize(65))

  val isRunning = configuredReg && !initializingReg && !failedReg && !doReconfigure

  io.allocate.valid   := isRunning && freeFifo.io.pop.valid
  io.allocate.payload := baseAddrReg + (freeFifo.io.pop.payload.resize(64) |<< pageShiftReg)
  freeFifo.io.pop.ready := isRunning && io.allocate.ready

  val currPageWords  = U(1, 64 bits) |<< pageShiftReg
  val releaseOffset  = io.release.payload - baseAddrReg
  val releasePageNum = releaseOffset |>> pageShiftReg
  val releaseIdx     = releasePageNum.resize(pageBits)
  val releaseInRange = (io.release.payload >= baseAddrReg) && (releasePageNum < pages)
  val releaseAligned = (releaseOffset & (currPageWords - 1)) === 0
  val releaseValid   = releaseInRange && releaseAligned && ownedReg(releaseIdx)

  io.release.ready       := isRunning && (!releaseValid || freeFifo.io.push.ready)
  freeFifo.io.push.valid := initializingReg || (isRunning && io.release.valid && releaseValid)
  freeFifo.io.push.payload := Mux(initializingReg, nextFreeIdxReg, releaseIdx)

  io.available   := Mux(configuredReg && !initializingReg, freeFifo.io.occupancy, U(0, countBits bits))
  io.allocated   := allocatedCntReg
  io.initialized := configuredReg && !initializingReg && !failedReg
  io.failed      := failedReg

  // ---------- 5. 时序状态更新 ----------
  when(doReconfigure) {
    baseAddrReg     := io.configure.payload.base
    pageShiftReg    := io.configure.payload.pageShift
    configuredReg   := configValid
    initializingReg := configValid
    nextFreeIdxReg  := 0
    failedReg       := !configValid
    for (i <- 0 until pages) ownedReg(i) := False
  }

  when(initializingReg && freeFifo.io.push.fire) {
    when(nextFreeIdxReg === pages - 1) {
      initializingReg := False
    } otherwise {
      nextFreeIdxReg := nextFreeIdxReg + 1
    }
  }

  val acceptedRelease = io.release.fire && releaseValid
  when(io.release.fire && !releaseValid) {
    failedReg := True
  }
  when(io.allocate.fire) {
    ownedReg(freeFifo.io.pop.payload) := True
  }
  when(acceptedRelease) {
    ownedReg(releaseIdx) := False
  }
  when(io.allocate.fire =/= acceptedRelease) {
    when(io.allocate.fire) {
      allocatedCntReg := allocatedCntReg + 1
    } otherwise {
      allocatedCntReg := allocatedCntReg - 1
    }
  }
}
