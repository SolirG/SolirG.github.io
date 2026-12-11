package spada.scheduler

import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common.{SpadaJob, MultiplyTask, MemoryRequest, MemoryResponse}

// ============================================================================
// TaskManager：二维自适应窗口任务生成器（对应论文 Figure 3 左上角 Task Manager）
// 功能说明：
//   1. 接收 BandPartitioner 划分出的连续行区域（Band）以及 WindowAdapter 给出的窗口形状（alpha, beta）。
//   2. 在每一轮 Pass 中，先收集最多 alpha 条非空 A 行（跳过空行），记录每行的起止非零元位置，
//      并在行收集完成瞬间发出 contextValid 快照脉冲供顶层独立 Pass 上下文表锁存。
//   3. 随后从左到右按宽度 beta 切分窗口：对窗口内的每个有效通道（laneIndex = group * beta + within），
//      依次调用 CsrWindowReader 读取 A 元素（列号 k、标量值 a）以及 B 矩阵第 k 行的起止偏移，
//      打包成 8 通道 MultiplyTask 发送给 MPE。
//   4. 当本 Pass 任务发完进入 PASS_WAIT 等待下一 Pass 准入或形状提交期间，自动利用空闲的
//      CsrWindowReader 提前预读当前 Band 内后续至多 8 条物理行的原始 CSR 行偏移（形状无关预读），
//      且不修改当前 Pass 的行状态寄存器，在下一 Pass 的 FIND_ROW 阶段零访存周期直接命中消费！
// ============================================================================
class TaskManager(
  indexBits: Int = 32,
  taskBits: Int  = 16,
  tagBits: Int   = 16
) extends Component {
  // ---------- 1. 参数检查 ----------
  require(indexBits > 0 && indexBits <= 64 && taskBits > 0)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val job            = slave(Stream(SpadaJob(indexBits)))
    val band           = slave(Stream(Band(indexBits)))
    val shape          = in(WindowShape())
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
    val task           = master(Stream(MultiplyTask(8, indexBits, taskBits)))
    val passIssueDone  = out(Bool())
    val activeRows     = out(Vec(UInt(indexBits bits), 8))
    val activeMask     = out(Bits(8 bits))
    val processedRows  = out(UInt(indexBits bits))
    val passStartRow   = out(UInt(indexBits bits))
    val passAlpha      = out(UInt(4 bits))
    val passBeta       = out(UInt(4 bits))
    val contextValid   = out(Bool())
    val passClosing    = out(Bool())
    val atBandEnd      = out(Bool())
    val isLastBand     = out(Bool())
    val continuePass   = in(Bool())
    val busy           = out(Bool())
    val done           = out(Bool())
    val failed         = out(Bool())
    val bandStart      = master(Flow(Band(indexBits)))
    val bandEnd        = out(Bool())
    val passStart      = out(Bool())
  }

  // ---------- 3. 状态定义、子模块与内部寄存器 ----------
  object ManagerState extends SpinalEnum {
    val IDLE, WAIT_BAND, LOCK_SHAPE, FIND_ROW, READ_A_ROW, WAIT_A_ROW,
        START_WINDOW, SELECT_LANE, READ_A_ENTRY, WAIT_A_ENTRY,
        READ_B_ROW, WAIT_B_ROW, EMIT_TASK, PASS_WAIT, END_BAND, FAILED = newElement()
  }

  val stateReg        = Reg(ManagerState()) init (ManagerState.IDLE)
  val jobReg          = Reg(SpadaJob(indexBits))
  val bandReg         = Reg(Band(indexBits))
  val bandLimitReg    = Reg(UInt(65 bits)) init (0)
  val nextRowReg      = Reg(UInt(indexBits bits)) init (0)
  val passStartRowReg = Reg(UInt(indexBits bits)) init (0)
  val alphaReg        = Reg(UInt(4 bits)) init (1)
  val betaReg         = Reg(UInt(4 bits)) init (8)
  val activeCountReg  = Reg(UInt(4 bits)) init (0)

  val rowsReg         = Vec.fill(8)(Reg(UInt(indexBits bits)) init (0))
  val positionsReg    = Vec.fill(8)(Reg(UInt(64 bits)) init (0))
  val limitsReg       = Vec.fill(8)(Reg(UInt(64 bits)) init (0))
  val prevColReg      = Vec.fill(8)(Reg(UInt(indexBits bits)) init (0))
  val prevKnownReg    = Vec.fill(8)(Reg(Bool()) init (False))

  val groupReg        = Reg(UInt(4 bits)) init (0)
  val withinReg       = Reg(UInt(4 bits)) init (0)
  val scalarReg       = Reg(Bits(64 bits)) init (0)
  val columnReg       = Reg(UInt(indexBits bits)) init (0)
  val taskSeqReg      = Reg(UInt(taskBits bits)) init (0)
  val outTaskReg      = Reg(MultiplyTask(8, indexBits, taskBits))
  val doneReg         = RegInit(False)
  val passStartReg    = RegInit(False)

  // 形状无关的原始 CSR 行偏移预读缓冲（最多缓存当前 Band 内后续 8 条物理行的 (first, end) 偏移对）
  val laHeadReg          = Reg(UInt(3 bits)) init (0)
  val laTailReg          = Reg(UInt(3 bits)) init (0)
  val laCountReg         = Reg(UInt(4 bits)) init (0)
  val laCursorReg        = Reg(UInt(indexBits bits)) init (0)
  val laInFlightReg      = Reg(Bool()) init (False)
  val laReqRowReg        = Reg(UInt(indexBits bits)) init (0)
  val continuePendingReg = Reg(Bool()) init (False)
  val laRowReg           = Vec.fill(8)(Reg(UInt(indexBits bits)) init (0))
  val laFirstReg         = Vec.fill(8)(Reg(UInt(64 bits)) init (0))
  val laEndReg           = Vec.fill(8)(Reg(UInt(64 bits)) init (0))
  val laErrReg           = Vec.fill(8)(Reg(Bool()) init (False))

  val reader = new CsrWindowReader(indexBits, tagBits)

  // ---------- 4. 组合逻辑 ----------
  io.memoryRequest         << reader.io.memoryRequest
  reader.io.memoryResponse << io.memoryResponse
  reader.io.command.valid    := False
  reader.io.command.address  := 0
  reader.io.command.pair     := True
  reader.io.command.ownerRow := nextRowReg
  reader.io.result.ready     := (stateReg === ManagerState.WAIT_A_ROW) ||
    (stateReg === ManagerState.WAIT_A_ENTRY) ||
    (stateReg === ManagerState.WAIT_B_ROW) ||
    ((stateReg === ManagerState.PASS_WAIT) && laInFlightReg)

  val findRowDone = (stateReg === ManagerState.FIND_ROW) &&
    ((activeCountReg === alphaReg) || (nextRowReg.resize(65) >= bandLimitReg))
  val allWindowsExhausted = (0 until 8)
    .map(i => (U(i, 4 bits) >= activeCountReg) || (positionsReg(i) >= limitsReg(i)))
    .reduce(_ && _)

  io.job.ready           := stateReg === ManagerState.IDLE
  io.band.ready          := stateReg === ManagerState.WAIT_BAND
  io.task.valid          := stateReg === ManagerState.EMIT_TASK
  io.task.payload        := outTaskReg
  io.passIssueDone       := (stateReg === ManagerState.PASS_WAIT) && !continuePendingReg
  io.activeRows          := rowsReg
  io.processedRows       := nextRowReg
  io.passStartRow        := passStartRowReg
  io.passAlpha           := alphaReg
  io.passBeta            := betaReg
  io.contextValid        := findRowDone
  io.passClosing         := (findRowDone && (activeCountReg === 0)) ||
    ((stateReg === ManagerState.START_WINDOW) && allWindowsExhausted)
  io.atBandEnd           := nextRowReg.resize(65) >= bandLimitReg
  io.isLastBand          := bandReg.last
  for (i <- 0 until 8) {
    io.activeMask(i) := U(i, 4 bits) < activeCountReg
  }
  io.busy                := ((stateReg =/= ManagerState.IDLE) && (stateReg =/= ManagerState.FAILED)) ||
    reader.io.busy || laInFlightReg
  io.done                := doneReg
  io.failed              := stateReg === ManagerState.FAILED
  io.bandStart.valid     := io.band.fire
  io.bandStart.payload   := io.band.payload
  io.bandEnd             := stateReg === ManagerState.END_BAND
  io.passStart           := passStartReg
  passStartReg           := False

  // 仿真与波形可观测信号：区分普通 CSR 读、PASS_WAIT 跨 Pass 预读以及预读缓冲命中
  val obsCsrReadFire       = (io.memoryRequest.fire).simPublic()
  val obsLookaheadReadFire = (io.memoryRequest.fire && ((stateReg === ManagerState.PASS_WAIT) && (laInFlightReg || reader.io.busy))).simPublic()
  val obsLookaheadHit      = Bool().simPublic()
  obsLookaheadHit := False

  val groupIdx = groupReg.resize(3)
  val laneIdx  = (groupReg * betaReg + withinReg).resize(3)
  val fixedLegal = (io.job.fixedAlpha === 0) || (io.job.fixedAlpha === 1) ||
    (io.job.fixedAlpha === 2) || (io.job.fixedAlpha === 4) || (io.job.fixedAlpha === 8)

  // ---------- 5. 状态机与时序更新 ----------
  when(io.job.fire) {
    jobReg             := io.job.payload
    nextRowReg         := 0
    passStartRowReg    := 0
    activeCountReg     := 0
    taskSeqReg         := 0
    doneReg            := False
    laHeadReg          := 0
    laTailReg          := 0
    laCountReg         := 0
    laCursorReg        := 0
    laInFlightReg      := False
    continuePendingReg := False
    stateReg           := ManagerState.WAIT_BAND
    when((io.job.rows === 0) || (io.job.inner === 0) || (io.job.columns === 0) || !fixedLegal) {
      stateReg := ManagerState.FAILED
    }
  }

  when(io.band.fire) {
    val endRow = io.band.start.resize(65) + io.band.rows.resize(65)
    bandReg            := io.band.payload
    bandLimitReg       := endRow
    laHeadReg          := 0
    laTailReg          := 0
    laCountReg         := 0
    laCursorReg        := io.band.start
    laInFlightReg      := False
    continuePendingReg := False
    stateReg           := ManagerState.LOCK_SHAPE
    when(
      (io.band.start =/= nextRowReg) || (io.band.rows === 0) ||
      (endRow > jobReg.rows.resize(65)) || (io.band.last =/= (endRow === jobReg.rows.resize(65)))
    ) {
      stateReg := ManagerState.FAILED
    }
  }

  switch(stateReg) {
    is(ManagerState.LOCK_SHAPE) {
      val selectedAlpha = Mux(jobReg.fixedAlpha === 0, io.shape.alpha, jobReg.fixedAlpha)
      val selectedBeta  = UInt(4 bits)
      selectedBeta := io.shape.beta
      when(jobReg.fixedAlpha =/= 0) {
        selectedBeta := 8
        when(jobReg.fixedAlpha === 2) { selectedBeta := 4 }
        when(jobReg.fixedAlpha === 4) { selectedBeta := 2 }
        when(jobReg.fixedAlpha === 8) { selectedBeta := 1 }
      }
      val legalAlpha = (selectedAlpha === 1) || (selectedAlpha === 2) ||
        (selectedAlpha === 4) || (selectedAlpha === 8)
      when(!legalAlpha || ((selectedAlpha * selectedBeta) =/= 8)) {
        stateReg := ManagerState.FAILED
      } otherwise {
        alphaReg        := selectedAlpha
        betaReg         := selectedBeta
        passStartRowReg := nextRowReg
        activeCountReg  := 0
        for (i <- 0 until 8) prevKnownReg(i) := False
        passStartReg    := True
        stateReg        := ManagerState.FIND_ROW
      }
    }

    is(ManagerState.FIND_ROW) {
      when((activeCountReg === alphaReg) || (nextRowReg.resize(65) >= bandLimitReg)) {
        when(activeCountReg === 0) {
          stateReg := ManagerState.PASS_WAIT
        } otherwise {
          stateReg := ManagerState.START_WINDOW
        }
      } elsewhen ((laCountReg =/= 0) && (laRowReg(laHeadReg) === nextRowReg)) {
        // 命中 PASS_WAIT 期间预读好的原始 CSR 行偏移，1 拍直接消费无需再次发起外存读取
        obsLookaheadHit := True
        val first  = laFirstReg(laHeadReg)
        val end    = laEndReg(laHeadReg)
        val err    = laErrReg(laHeadReg)
        val length = end - first
        laHeadReg  := laHeadReg + 1
        laCountReg := laCountReg - 1
        when(
          err || (end < first) ||
          (length > U(BigInt("ffffffff", 16), 64 bits)) || (length > jobReg.inner.resize(64))
        ) {
          stateReg := ManagerState.FAILED
        } otherwise {
          nextRowReg := nextRowReg + 1
          when(length =/= 0) {
            rowsReg(activeCountReg.resize(3))      := nextRowReg
            positionsReg(activeCountReg.resize(3)) := first
            limitsReg(activeCountReg.resize(3))    := end
            activeCountReg                         := activeCountReg + 1
          }
        }
      } otherwise {
        when(laCountReg =/= 0) {
          laHeadReg   := 0
          laTailReg   := 0
          laCountReg  := 0
          laCursorReg := nextRowReg
        }
        stateReg := ManagerState.READ_A_ROW
      }
    }

    is(ManagerState.READ_A_ROW) {
      val addr65 = jobReg.aOffsets.resize(65) + nextRowReg.resize(65)
      when(addr65(64)) {
        stateReg := ManagerState.FAILED
      } otherwise {
        reader.io.command.valid   := True
        reader.io.command.address := addr65.resize(64)
        when(reader.io.command.fire) {
          stateReg := ManagerState.WAIT_A_ROW
        }
      }
    }

    is(ManagerState.WAIT_A_ROW) {
      when(reader.io.result.fire) {
        val first  = reader.io.result.first.asUInt
        val end    = reader.io.result.second.asUInt
        val length = end - first
        when(
          reader.io.result.error || (end < first) ||
          (length > U(BigInt("ffffffff", 16), 64 bits)) || (length > jobReg.inner.resize(64))
        ) {
          stateReg := ManagerState.FAILED
        } otherwise {
          nextRowReg := nextRowReg + 1
          when((laCountReg === 0) && !laInFlightReg) {
            laCursorReg := nextRowReg + 1
          }
          when(length =/= 0) {
            rowsReg(activeCountReg.resize(3))      := nextRowReg
            positionsReg(activeCountReg.resize(3)) := first
            limitsReg(activeCountReg.resize(3))    := end
            activeCountReg                         := activeCountReg + 1
          }
          stateReg := ManagerState.FIND_ROW
        }
      }
    }

    is(ManagerState.START_WINDOW) {
      when(allWindowsExhausted) {
        stateReg := ManagerState.PASS_WAIT
      } otherwise {
        outTaskReg.alpha := alphaReg
        outTaskReg.beta  := betaReg
        outTaskReg.mask  := 0
        outTaskReg.task  := taskSeqReg
        for (i <- 0 until 8) {
          outTaskReg.lanesData(i).row      := 0
          outTaskReg.lanesData(i).a        := 0
          outTaskReg.lanesData(i).bRow     := 0
          outTaskReg.lanesData(i).bAddress := 0
          outTaskReg.lanesData(i).bLength  := 0
          outTaskReg.lanesData(i).task     := taskSeqReg
        }
        groupReg  := 0
        withinReg := 0
        stateReg  := ManagerState.SELECT_LANE
      }
    }

    is(ManagerState.SELECT_LANE) {
      when(groupReg >= activeCountReg) {
        stateReg := ManagerState.EMIT_TASK
      } elsewhen ((withinReg === betaReg) || (positionsReg(groupIdx) >= limitsReg(groupIdx))) {
        groupReg  := groupReg + 1
        withinReg := 0
      } otherwise {
        stateReg := ManagerState.READ_A_ENTRY
      }
    }

    is(ManagerState.READ_A_ENTRY) {
      val addr66 = jobReg.aEntries.resize(66) + (positionsReg(groupIdx).resize(66) |<< 1)
      when(addr66(65 downto 64).orR) {
        stateReg := ManagerState.FAILED
      } otherwise {
        reader.io.command.valid    := True
        reader.io.command.address  := addr66.resize(64)
        reader.io.command.ownerRow := rowsReg(groupIdx)
        when(reader.io.command.fire) {
          stateReg := ManagerState.WAIT_A_ENTRY
        }
      }
    }

    is(ManagerState.WAIT_A_ENTRY) {
      when(reader.io.result.fire) {
        val colIdx = reader.io.result.first.asUInt
        val fits   = if (indexBits == 64) True else !colIdx(63 downto indexBits).orR
        when(
          reader.io.result.error || !fits || (colIdx >= jobReg.inner.resize(64)) ||
          (prevKnownReg(groupIdx) && (colIdx.resize(indexBits) <= prevColReg(groupIdx)))
        ) {
          stateReg := ManagerState.FAILED
        } otherwise {
          scalarReg              := reader.io.result.second
          columnReg              := colIdx.resize(indexBits)
          prevKnownReg(groupIdx) := True
          prevColReg(groupIdx)   := colIdx.resize(indexBits)
          stateReg               := ManagerState.READ_B_ROW
        }
      }
    }

    is(ManagerState.READ_B_ROW) {
      val addr65 = jobReg.bOffsets.resize(65) + columnReg.resize(65)
      when(addr65(64)) {
        stateReg := ManagerState.FAILED
      } otherwise {
        reader.io.command.valid    := True
        reader.io.command.address  := addr65.resize(64)
        reader.io.command.ownerRow := rowsReg(groupIdx)
        when(reader.io.command.fire) {
          stateReg := ManagerState.WAIT_B_ROW
        }
      }
    }

    is(ManagerState.WAIT_B_ROW) {
      when(reader.io.result.fire) {
        val first    = reader.io.result.first.asUInt
        val end      = reader.io.result.second.asUInt
        val length   = end - first
        val addr66   = jobReg.bEntries.resize(66) + (first.resize(66) |<< 1)
        val lastAddr = jobReg.bEntries.resize(66) + (end.resize(66) |<< 1) - 1
        when(
          reader.io.result.error || (end < first) || (length > U(BigInt("ffffffff", 16), 64 bits)) ||
          (length > jobReg.columns.resize(64)) || addr66(65 downto 64).orR ||
          ((length =/= 0) && lastAddr(65 downto 64).orR)
        ) {
          stateReg := ManagerState.FAILED
        } otherwise {
          outTaskReg.mask(laneIdx)               := True
          outTaskReg.lanesData(laneIdx).row      := rowsReg(groupIdx)
          outTaskReg.lanesData(laneIdx).a        := scalarReg
          outTaskReg.lanesData(laneIdx).bRow     := columnReg
          outTaskReg.lanesData(laneIdx).bAddress := addr66.resize(64)
          outTaskReg.lanesData(laneIdx).bLength  := length.resize(32)
          outTaskReg.lanesData(laneIdx).task     := taskSeqReg
          positionsReg(groupIdx)                 := positionsReg(groupIdx) + 1
          withinReg                              := withinReg + 1
          stateReg                               := ManagerState.SELECT_LANE
        }
      }
    }

    is(ManagerState.EMIT_TASK) {
      when(!outTaskReg.mask.orR) {
        stateReg := ManagerState.FAILED
      } elsewhen (io.task.fire) {
        taskSeqReg := taskSeqReg + 1
        stateReg   := ManagerState.START_WINDOW
      }
    }

    is(ManagerState.PASS_WAIT) {
      val wantContinue = io.continuePass || continuePendingReg
      when(io.continuePass && laInFlightReg) {
        continuePendingReg := True
      }

      when(laInFlightReg) {
        when(reader.io.result.fire) {
          laRowReg(laTailReg)   := laReqRowReg
          laFirstReg(laTailReg) := reader.io.result.first.asUInt
          laEndReg(laTailReg)   := reader.io.result.second.asUInt
          laErrReg(laTailReg)   := reader.io.result.error
          laTailReg             := laTailReg + 1
          laCountReg            := laCountReg + 1
          laInFlightReg         := False
        }
      } elsewhen (wantContinue) {
        continuePendingReg := False
        when(nextRowReg.resize(65) >= bandLimitReg) {
          laHeadReg  := 0
          laTailReg  := 0
          laCountReg := 0
          stateReg   := ManagerState.END_BAND
        } otherwise {
          stateReg := ManagerState.LOCK_SHAPE
        }
      } otherwise {
        val laAddr65 = jobReg.aOffsets.resize(65) + laCursorReg.resize(65)
        when((laCountReg < 8) && (laCursorReg.resize(65) < bandLimitReg) && !laAddr65(64)) {
          reader.io.command.valid    := True
          reader.io.command.address  := laAddr65.resize(64)
          reader.io.command.ownerRow := laCursorReg
          when(reader.io.command.fire) {
            laInFlightReg := True
            laReqRowReg   := laCursorReg
            laCursorReg   := laCursorReg + 1
          }
        }
      }
    }

    is(ManagerState.END_BAND) {
      activeCountReg     := 0
      laHeadReg          := 0
      laTailReg          := 0
      laCountReg         := 0
      laInFlightReg      := False
      continuePendingReg := False
      when(bandReg.last) {
        doneReg  := True
        stateReg := ManagerState.IDLE
      } otherwise {
        stateReg := ManagerState.WAIT_BAND
      }
    }
  }
}
