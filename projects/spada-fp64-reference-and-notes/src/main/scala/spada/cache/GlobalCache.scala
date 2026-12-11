package spada.cache

import spinal.core._
import spinal.lib._
import spada.common._
import spada.interconnect._

// ============================================================================
// CacheWayMeta：缓存单路标签与 RidxLRU 替换策略元数据项（存入按路独立的同步 Tag SRAM）
// ============================================================================
case class CacheWayMeta(indexBits: Int) extends Bundle {
  val isPsum    = Bool()               // True 表示 C 的中间部分和行，False 表示 B 矩阵输入行
  val blockAddr = UInt(64 bits)        // 缓存块号（word 地址右移 log2(lineWords) 位）
  val ownerRow  = UInt(indexBits bits) // 最近访问该缓存块的 A 矩阵行号（RidxLRU 核心依据）
  val accessAge = UInt(64 bits)        // 最近访问时间戳序号（同级时退化为标准 LRU）
}

// ============================================================================
// CacheBank：支持 RidxLRU 优先级替换策略的单个缓存分区（对应论文 §4.4）
// 功能说明：
//   1. 组相联存储：包含 sets 个组、每组 ways 路，每条缓存行保存 lineWords（16）个 64-bit word。
//      标签与替换元数据按路保存在同步 Tag RAM（metaRams）中，有效位与脏位保存在二维触发器阵列中以支持单拍全局失效。
//   2. RidxLRU 替换策略（论文 §4.4）：
//      - 空闲行（!valid）最优先被替换；
//      - 若全为有效行，优先淘汰 B 矩阵输入行（!isPsum），保留 C 的中间部分和（isPsum）；
//      - 在 B 矩阵行之间，优先淘汰 ownerRow（最近使用该行的 A 矩阵行号）最小的行，
//        因为 TaskManager 按行号递增扫描 A，ownerRow 越小说明越早用过；
//      - 若同为部分和行或 ownerRow 相同，则退化为标准 LRU（比较访问序号 age）。
// ============================================================================
class CacheBank(
  clients: Int,
  sets: Int,
  ways: Int,
  lineWords: Int,
  tagBits: Int   = 16,
  indexBits: Int = 32
) extends Component {
  // ---------- 1. 参数检查与位宽计算 ----------
  require(sets > 0 && ways >= 2 && lineWords >= 2 && isPow2(lineWords))
  val totalSlots = sets * ways
  val slotBits   = scala.math.max(1, log2Up(totalSlots))
  val setBits    = scala.math.max(1, log2Up(sets))
  val wayBits    = scala.math.max(1, log2Up(ways))
  val memSets    = scala.math.max(2, sets)
  val wordBits   = log2Up(totalSlots * lineWords)
  val offsetBits = log2Up(lineWords)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val request        = slave(Stream(RoutedMemoryRequest(clients, tagBits, indexBits)))
    val response       = master(Stream(RoutedMemoryResponse(clients, tagBits)))
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val invalidate     = in(Bool()) default (False)
    val idle           = out(Bool())
    val hits           = out(UInt(64 bits))
    val misses         = out(UInt(64 bits))
    val writebacks     = out(UInt(64 bits))
  }

  // ---------- 3. 状态定义与内部存储阵列 ----------
  object BankState extends SpinalEnum {
    val IDLE, LOOKUP, HIT_WAIT, RESPONSE,
        BYPASS_SEND, BYPASS_WAIT,
        WRITEBACK_READ, WRITEBACK_WAIT, WRITEBACK_SEND, WRITEBACK_RSP,
        REFILL_SEND, REFILL_RSP = newElement()
  }

  val stateReg        = Reg(BankState()) init (BankState.IDLE)
  val contextReg      = Reg(RoutedMemoryRequest(clients, tagBits, indexBits))
  val chosenSetReg    = Reg(UInt(setBits bits)) init (0)
  val chosenWayReg    = Reg(UInt(wayBits bits)) init (0)
  val victimBlockReg  = Reg(UInt(64 bits)) init (0)
  val beatReg         = Reg(UInt(offsetBits bits)) init (0)
  val replyReg        = Reg(MemoryResponse(tagBits))
  val selectedWordReg = Reg(Bits(64 bits)) init (0)
  val wbWordReg       = Reg(Bits(64 bits)) init (0)

  // 二维有效位/脏位触发器阵列（支持单拍清零失效）+ 按路独立的同步 Tag SRAM 与数据 SRAM
  val validReg     = Vec.fill(ways)(Vec.fill(sets)(Reg(Bool()) init (False)))
  val dirtyReg     = Vec.fill(ways)(Vec.fill(sets)(Reg(Bool()) init (False)))
  val metaRams     = Array.fill(ways)(Mem(CacheWayMeta(indexBits), memSets))
  val dataRam      = Mem(Bits(64 bits), totalSlots * lineWords)

  val accessSeqReg = Reg(UInt(64 bits)) init (0)
  val hitCountReg  = Reg(UInt(64 bits)) init (0)
  val missCountReg = Reg(UInt(64 bits)) init (0)
  val wbCountReg   = Reg(UInt(64 bits)) init (0)

  def readValid(wayIdx: Int, set: UInt): Bool =
    if (sets == 1) validReg(wayIdx)(0) else validReg(wayIdx)(set)

  def readDirty(wayIdx: Int, set: UInt): Bool =
    if (sets == 1) dirtyReg(wayIdx)(0) else dirtyReg(wayIdx)(set)

  def writeValid(way: UInt, set: UInt, value: Bool): Unit = {
    for (w <- 0 until ways) {
      when(way === w) {
        if (sets == 1) validReg(w)(0) := value else validReg(w)(set) := value
      }
    }
  }

  def writeDirty(way: UInt, set: UInt, value: Bool): Unit = {
    for (w <- 0 until ways) {
      when(way === w) {
        if (sets == 1) dirtyReg(w)(0) := value else dirtyReg(w)(set) := value
      }
    }
  }

  // ---------- 4. 组合逻辑：组索引计算、同步读 Tag、命中查找与 RidxLRU 牺牲路选择 ----------
  when(io.invalidate) {
    for (w <- 0 until ways; s <- 0 until sets) {
      validReg(w)(s) := False
      dirtyReg(w)(s) := False
    }
    hitCountReg  := 0
    missCountReg := 0
    wbCountReg   := 0
    accessSeqReg := 0
  }

  io.hits             := hitCountReg
  io.misses           := missCountReg
  io.writebacks       := wbCountReg
  io.idle             := stateReg === BankState.IDLE
  io.request.ready    := (stateReg === BankState.IDLE) && !io.invalidate
  io.response.valid   := stateReg === BankState.RESPONSE
  io.response.payload.client   := contextReg.client
  io.response.payload.response := replyReg

  io.memoryRequest.valid             := False
  io.memoryRequest.payload.address   := contextReg.request.address
  io.memoryRequest.payload.write     := contextReg.request.write
  io.memoryRequest.payload.data      := contextReg.request.data
  io.memoryRequest.payload.tag       := contextReg.request.tag
  io.memoryRequest.payload.isPsum    := contextReg.request.isPsum
  io.memoryRequest.payload.fiber     := contextReg.request.fiber
  io.memoryRequest.payload.ownerRow  := contextReg.request.ownerRow
  io.memoryRequest.payload.cacheable := False
  io.memoryResponse.ready            := False

  // 在接收请求当拍提前启动各路 Tag RAM 同步读取，下一拍进入 LOOKUP 时 16 路元数据同时就绪
  val incomingBlock = (io.request.payload.request.address >> offsetBits).resize(64)
  val incomingSet   = if (sets == 1) U(0, 1 bits) else (incomingBlock % sets).resize(setBits)
  val wayMetaVec    = Vec((0 until ways).map(w => metaRams(w).readSync(incomingSet, io.request.fire)))

  val reqBlock    = (contextReg.request.address >> offsetBits).resize(64)
  val reqOffset   = contextReg.request.address.resize(offsetBits)
  val setIdx      = if (sets == 1) U(0, 1 bits) else (reqBlock % sets).resize(setBits)
  val wayValidVec = Vec((0 until ways).map(w => readValid(w, setIdx)))
  val wayDirtyVec = Vec((0 until ways).map(w => readDirty(w, setIdx)))

  val isHit  = Bool()
  val hitWay = UInt(wayBits bits)
  isHit  := False
  hitWay := 0
  for (wayIdx <- 0 until ways) {
    when(wayValidVec(wayIdx) && (wayMetaVec(wayIdx).blockAddr === reqBlock)) {
      isHit  := True
      hitWay := wayIdx
    }
  }

  // RidxLRU 牺牲路比较链
  var victimWay: UInt = U(0, wayBits bits)
  for (wayIdx <- 1 until ways) {
    val candMeta   = wayMetaVec(wayIdx)
    val currMeta   = wayMetaVec(victimWay)
    val nextVictim = UInt(wayBits bits)
    val candidateBetterEvict =
      (!candMeta.isPsum && currMeta.isPsum) ||
      ((candMeta.isPsum === currMeta.isPsum) &&
        ((!candMeta.isPsum && (candMeta.ownerRow < currMeta.ownerRow)) ||
         ((candMeta.isPsum || (candMeta.ownerRow === currMeta.ownerRow)) &&
          (candMeta.accessAge < currMeta.accessAge))))

    nextVictim := Mux(
      !wayValidVec(wayIdx) || (wayValidVec(victimWay) && candidateBetterEvict),
      U(wayIdx, wayBits bits),
      victimWay
    )
    victimWay = nextVictim
  }

  // Tag RAM 更新端口与同步数据 RAM 读写端口
  val metaWriteEn   = Bool()
  val metaWriteSet  = UInt(setBits bits)
  val metaWriteWay  = UInt(wayBits bits)
  val metaWriteData = CacheWayMeta(indexBits)
  metaWriteEn            := False
  metaWriteSet           := 0
  metaWriteWay           := 0
  metaWriteData.isPsum    := contextReg.request.isPsum
  metaWriteData.blockAddr := reqBlock
  metaWriteData.ownerRow  := contextReg.request.ownerRow
  metaWriteData.accessAge := accessSeqReg

  for (w <- 0 until ways) {
    metaRams(w).write(metaWriteSet, metaWriteData, metaWriteEn && (metaWriteWay === w))
  }

  val ramWriteEn   = Bool()
  val ramWriteAddr = UInt(wordBits bits)
  val ramWriteData = Bits(64 bits)
  ramWriteEn   := False
  ramWriteAddr := 0
  ramWriteData := 0

  val ramReadEn   = Bool()
  val ramReadAddr = UInt(wordBits bits)
  ramReadEn   := False
  ramReadAddr := 0

  val ramReadData = dataRam.readSync(ramReadAddr, ramReadEn)
  dataRam.write(ramWriteAddr, ramWriteData, ramWriteEn)

  def computeRamWordAddr(set: UInt, way: UInt, wordOffset: UInt): UInt = {
    val slot = (set.resize(slotBits) * ways + way.resize(slotBits)).resize(slotBits)
    ((slot.resize(wordBits) |<< offsetBits) + wordOffset.resize(wordBits)).resize(wordBits)
  }

  // ---------- 5. 状态机与时序更新 ----------
  when(io.request.fire) {
    contextReg   := io.request.payload
    accessSeqReg := accessSeqReg + 1
    stateReg     := BankState.LOOKUP
  }

  when(stateReg === BankState.LOOKUP) {
    replyReg.tag   := contextReg.request.tag
    replyReg.error := False
    replyReg.data  := 0

    when(!contextReg.request.cacheable) {
      stateReg := BankState.BYPASS_SEND
    } otherwise {
      when(isHit) {
        hitCountReg  := hitCountReg + 1
        chosenSetReg := setIdx
        chosenWayReg := hitWay
        metaWriteEn  := True
        metaWriteSet := setIdx
        metaWriteWay := hitWay

        when(contextReg.request.write) {
          ramWriteEn   := True
          ramWriteAddr := computeRamWordAddr(setIdx, hitWay, reqOffset)
          ramWriteData := contextReg.request.data
          writeDirty(hitWay, setIdx, True)
          replyReg.data := contextReg.request.data
          stateReg      := BankState.RESPONSE
        } otherwise {
          ramReadEn   := True
          ramReadAddr := computeRamWordAddr(setIdx, hitWay, reqOffset)
          stateReg    := BankState.HIT_WAIT
        }
      } otherwise {
        missCountReg   := missCountReg + 1
        chosenSetReg   := setIdx
        chosenWayReg   := victimWay
        victimBlockReg := wayMetaVec(victimWay).blockAddr
        beatReg        := 0
        when(wayValidVec(victimWay) && wayDirtyVec(victimWay)) {
          stateReg   := BankState.WRITEBACK_READ
          wbCountReg := wbCountReg + 1
        } otherwise {
          stateReg := BankState.REFILL_SEND
        }
      }
    }
  }

  when(stateReg === BankState.HIT_WAIT) {
    replyReg.data := ramReadData
    stateReg      := BankState.RESPONSE
  }

  when((stateReg === BankState.RESPONSE) && io.response.fire) {
    stateReg := BankState.IDLE
  }

  when(stateReg === BankState.BYPASS_SEND) {
    io.memoryRequest.valid := True
    when(io.memoryRequest.fire) {
      stateReg := BankState.BYPASS_WAIT
    }
  }

  when(stateReg === BankState.BYPASS_WAIT) {
    io.memoryResponse.ready := True
    when(io.memoryResponse.fire) {
      replyReg.data  := io.memoryResponse.payload.data
      replyReg.tag   := contextReg.request.tag
      replyReg.error := io.memoryResponse.payload.error || (io.memoryResponse.payload.tag =/= contextReg.request.tag)
      stateReg       := BankState.RESPONSE
    }
  }

  when(stateReg === BankState.WRITEBACK_READ) {
    ramReadEn   := True
    ramReadAddr := computeRamWordAddr(chosenSetReg, chosenWayReg, beatReg)
    stateReg    := BankState.WRITEBACK_WAIT
  }

  when(stateReg === BankState.WRITEBACK_WAIT) {
    wbWordReg := ramReadData
    stateReg  := BankState.WRITEBACK_SEND
  }

  when(stateReg === BankState.WRITEBACK_SEND) {
    io.memoryRequest.valid           := True
    io.memoryRequest.payload.write   := True
    io.memoryRequest.payload.address := (victimBlockReg |<< offsetBits) + beatReg.resize(64)
    io.memoryRequest.payload.data    := wbWordReg
    when(io.memoryRequest.fire) {
      stateReg := BankState.WRITEBACK_RSP
    }
  }

  when(stateReg === BankState.WRITEBACK_RSP) {
    io.memoryResponse.ready := True
    when(io.memoryResponse.fire) {
      when(io.memoryResponse.payload.error || (io.memoryResponse.payload.tag =/= contextReg.request.tag)) {
        replyReg.error := True
        stateReg       := BankState.RESPONSE
      } otherwise {
        when(beatReg === lineWords - 1) {
          beatReg := 0
          writeDirty(chosenWayReg, chosenSetReg, False)
          stateReg := BankState.REFILL_SEND
        } otherwise {
          beatReg  := beatReg + 1
          stateReg := BankState.WRITEBACK_READ
        }
      }
    }
  }

  when(stateReg === BankState.REFILL_SEND) {
    io.memoryRequest.valid           := True
    io.memoryRequest.payload.write   := False
    io.memoryRequest.payload.address := (reqBlock |<< offsetBits) + beatReg.resize(64)
    when(io.memoryRequest.fire) {
      stateReg := BankState.REFILL_RSP
    }
  }

  when(stateReg === BankState.REFILL_RSP) {
    io.memoryResponse.ready := True
    when(io.memoryResponse.fire) {
      when(io.memoryResponse.payload.error || (io.memoryResponse.payload.tag =/= contextReg.request.tag)) {
        writeValid(chosenWayReg, chosenSetReg, False)
        replyReg.error := True
        stateReg       := BankState.RESPONSE
      } otherwise {
        ramWriteEn   := True
        ramWriteAddr := computeRamWordAddr(chosenSetReg, chosenWayReg, beatReg)
        ramWriteData := Mux(
          contextReg.request.write && (beatReg === reqOffset),
          contextReg.request.data,
          io.memoryResponse.payload.data
        )
        when(beatReg === reqOffset) {
          selectedWordReg := io.memoryResponse.payload.data
        }
        when(beatReg === lineWords - 1) {
          writeValid(chosenWayReg, chosenSetReg, True)
          writeDirty(chosenWayReg, chosenSetReg, contextReg.request.write)
          metaWriteEn  := True
          metaWriteSet := chosenSetReg
          metaWriteWay := chosenWayReg
          replyReg.data := Mux(
            contextReg.request.write,
            contextReg.request.data,
            Mux(beatReg === reqOffset, io.memoryResponse.payload.data, selectedWordReg)
          )
          stateReg := BankState.RESPONSE
        } otherwise {
          beatReg  := beatReg + 1
          stateReg := BankState.REFILL_SEND
        }
      }
    }
  }
}

// ============================================================================
// GlobalCache：包含 SwizzleCrossbar 与 16 个 CacheBank 的全局共享缓存系统
// ============================================================================
class GlobalCache(
  clients: Int    = 16,
  banks: Int      = 16,
  ways: Int       = 16,
  cacheBytes: Int = 1572864,
  lineWords: Int  = 16,
  tagBits: Int    = 16,
  indexBits: Int  = 32
) extends Component {
  require(cacheBytes % (banks * ways * lineWords * 8) == 0)
  val setsPerBank = cacheBytes / (banks * ways * lineWords * 8)

  val io = new Bundle {
    val requests        = Vec(slave(Stream(MemoryRequest(tagBits, indexBits))), clients)
    val responses       = Vec(master(Stream(MemoryResponse(tagBits))), clients)
    val memoryRequests  = Vec(master(Stream(MemoryRequest(tagBits, indexBits))), banks)
    val memoryResponses = Vec(slave(Stream(MemoryResponse(tagBits))), banks)
    val invalidate      = in(Bool()) default (False)
    val idle            = out(Bool())
    val hits            = out(UInt(64 bits))
    val misses          = out(UInt(64 bits))
    val writebacks      = out(UInt(64 bits))
  }

  val crossbar = new SwizzleCrossbar(clients, banks, lineWords, tagBits, indexBits)
  for (c <- 0 until clients) {
    crossbar.io.requests(c) << io.requests(c)
    io.responses(c)         << crossbar.io.responses(c)
  }

  val bankUnits = (0 until banks).map { b =>
    val bank = new CacheBank(clients, setsPerBank, ways, lineWords, tagBits, indexBits)
    bank.io.invalidate          := io.invalidate
    bank.io.request             << crossbar.io.bankRequests(b)
    crossbar.io.bankResponses(b) << bank.io.response
    io.memoryRequests(b)        << bank.io.memoryRequest
    bank.io.memoryResponse      << io.memoryResponses(b)
    bank
  }

  io.idle       := bankUnits.map(_.io.idle).reduce(_ && _)
  io.hits       := bankUnits.map(_.io.hits).reduce(_ + _)
  io.misses     := bankUnits.map(_.io.misses).reduce(_ + _)
  io.writebacks := bankUnits.map(_.io.writebacks).reduce(_ + _)
}
