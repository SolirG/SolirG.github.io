package spada.ape

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Fp64Add

// ============================================================================
// ComparatorCandidates / ComparatorWinner / ComparatorCell：APE 比较树数据包
// ============================================================================
case class ComparatorCandidates(radix: Int, indexBits: Int, taskBits: Int) extends Bundle {
  val items = Vec(SparseElement(indexBits, taskBits), radix)
  val mask  = Bits(radix bits)  // 标识哪几路输入当前确实有候选元素
}

case class ComparatorWinner(radix: Int, indexBits: Int, taskBits: Int) extends Bundle {
  val element     = SparseElement(indexBits, taskBits)
  val winnerIndex = UInt(scala.math.max(1, log2Up(radix)) bits)  // 胜出元素来自第几路（通知该路补入下一个）
}

case class ComparatorCell(radix: Int, indexBits: Int, taskBits: Int) extends Bundle {
  val valid   = Bool()
  val element = SparseElement(indexBits, taskBits)
  val index   = UInt(scala.math.max(1, log2Up(radix)) bits)
}

// ============================================================================
// ComparatorTree：APE 多路归并二叉比较器树（对应论文 §4.2 Figure 4 左上角）
// 功能说明：
//   从 radix（默认 8）路有序部分和流的队首元素中，通过 log2(radix) 层两两比较，
//   每拍选出列号（col）最小的那 1 个元素及它所属的路号 winnerIndex。
// ============================================================================
class ComparatorTree(
  radix: Int     = 8,
  indexBits: Int = 32,
  taskBits: Int  = 16
) extends Component {
  require(radix > 0 && isPow2(radix), "比较器树路数 radix 必须是 2 的幂")

  val io = new Bundle {
    val input  = slave(Stream(ComparatorCandidates(radix, indexBits, taskBits)))
    val output = master(Stream(ComparatorWinner(radix, indexBits, taskBits)))
  }

  /** 判断候选 a 是否应排在候选 b 前面（有效优先，再按 task -> row -> col -> index 升序） */
  def isSmaller(a: ComparatorCell, b: ComparatorCell): Bool = {
    val sameTask = a.element.task === b.element.task
    val sameRow  = a.element.row === b.element.row
    val sameCol  = a.element.col === b.element.col

    val keyLess = (a.element.task < b.element.task) ||
      (sameTask && (a.element.row < b.element.row)) ||
      (sameTask && sameRow && (a.element.col < b.element.col)) ||
      (sameTask && sameRow && sameCol && (a.index < b.index))

    (a.valid && !b.valid) || ((a.valid === b.valid) && keyLess)
  }

  var currentLevel: Seq[ComparatorCell] = (0 until radix).map { i =>
    val cell = ComparatorCell(radix, indexBits, taskBits)
    cell.valid   := io.input.mask(i)
    cell.element := io.input.items(i)
    cell.index   := i
    cell
  }

  while (currentLevel.length > 1) {
    currentLevel = currentLevel.grouped(2).map { pair =>
      val parentCell = ComparatorCell(radix, indexBits, taskBits)
      parentCell := Mux(isSmaller(pair(1), pair(0)), pair(1), pair(0))
      parentCell
    }.toSeq
  }

  val winnerCell     = currentLevel.head
  val selectedStream = Stream(ComparatorWinner(radix, indexBits, taskBits))

  selectedStream.valid       := io.input.valid && winnerCell.valid
  io.input.ready             := selectedStream.ready || !winnerCell.valid
  selectedStream.element     := winnerCell.element
  selectedStream.winnerIndex := winnerCell.index

  io.output << selectedStream.m2sPipe()
}

// ============================================================================
// Accumulator：APE 顺序同列累加器（对应论文 §4.2 Figure 4 左上角 Accumulator）
// 功能说明：
//   接收 ComparatorTree 选出的单调升序元素流：
//   - 若新元素的 (task, row, col) 与当前寄存器中的元素相同，则送入 Fp64Add 相加合并；
//   - 若新元素的列号发生变化（或收到 flush 结束信号），则把累加好的当前元素输出给 RowWriter。
// ============================================================================
class Accumulator(
  indexBits: Int    = 32,
  taskBits: Int     = 16,
  adderLatency: Int = 4
) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(SparseElement(indexBits, taskBits)))
    val output = master(Stream(SparseElement(indexBits, taskBits)))
    val start  = in(Bool())
    val flush  = in(Bool())
    val done   = out(Bool())
    val idle   = out(Bool())
  }

  object AccState extends SpinalEnum {
    val EMPTY, HOLD_CURRENT, WAIT_ADD, EMIT_CURRENT = newElement()
  }

  val stateReg        = Reg(AccState()) init (AccState.EMPTY)
  val currentElemReg  = Reg(SparseElement(indexBits, taskBits))
  val nextElemReg     = Reg(SparseElement(indexBits, taskBits))
  val hasNextElemReg  = Reg(Bool()) init (False)
  val flushPendingReg = Reg(Bool()) init (False)
  val completedReg    = Reg(Bool()) init (False)

  val fpAdder = new Fp64Add(adderLatency)

  val isSameKey = (io.input.row === currentElemReg.row) &&
    (io.input.task === currentElemReg.task) &&
    (io.input.col === currentElemReg.col)

  def loadIntoCurrent(elem: SparseElement): Unit = {
    currentElemReg.row   := elem.row
    currentElemReg.task  := elem.task
    currentElemReg.col   := elem.col
    currentElemReg.value := elem.value
    currentElemReg.last  := False
  }

  io.input.ready        := False
  io.output.valid       := stateReg === AccState.EMIT_CURRENT
  io.output.payload     := currentElemReg
  fpAdder.io.input.valid := False
  fpAdder.io.input.a     := currentElemReg.value
  fpAdder.io.input.b     := io.input.value
  fpAdder.io.output.ready := stateReg === AccState.WAIT_ADD
  io.done               := completedReg
  io.idle               := stateReg === AccState.EMPTY

  when(io.flush) {
    flushPendingReg := True
  }

  switch(stateReg) {
    is(AccState.EMPTY) {
      io.input.ready := !flushPendingReg && !io.flush && !completedReg
      when(io.input.fire) {
        loadIntoCurrent(io.input.payload)
        stateReg := AccState.HOLD_CURRENT
      }
      when(flushPendingReg || io.flush) {
        completedReg := True
      }
    }

    is(AccState.HOLD_CURRENT) {
      when(flushPendingReg || io.flush) {
        currentElemReg.last := True
        stateReg            := AccState.EMIT_CURRENT
      } otherwise {
        when(isSameKey) {
          fpAdder.io.input.valid := io.input.valid
          io.input.ready         := fpAdder.io.input.ready
          when(io.input.fire) {
            stateReg := AccState.WAIT_ADD
          }
        } otherwise {
          io.input.ready := True
          when(io.input.fire) {
            nextElemReg         := io.input.payload
            hasNextElemReg      := True
            currentElemReg.last := (io.input.row =/= currentElemReg.row) || (io.input.task =/= currentElemReg.task)
            stateReg            := AccState.EMIT_CURRENT
          }
        }
      }
    }

    is(AccState.WAIT_ADD) {
      when(fpAdder.io.output.fire) {
        currentElemReg.value := fpAdder.io.output.payload
        stateReg             := AccState.HOLD_CURRENT
      }
    }

    is(AccState.EMIT_CURRENT) {
      when(io.output.fire) {
        when(hasNextElemReg) {
          loadIntoCurrent(nextElemReg)
          hasNextElemReg := False
          stateReg       := AccState.HOLD_CURRENT
        } otherwise {
          stateReg := AccState.EMPTY
          when(flushPendingReg || io.flush) {
            completedReg := True
          }
        }
      }
    }
  }

  when(io.start) {
    assert(stateReg === AccState.EMPTY, "Accumulator 启动时必须处于 EMPTY 空闲状态")
    stateReg        := AccState.EMPTY
    hasNextElemReg  := False
    flushPendingReg := False
    completedReg    := False
  }
}
