package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// BitonicInput / BitonicOutput / SortCell：双调排序网络的输入输出与内部排序单元
// ============================================================================
case class BitonicInput(indexBits: Int, taskBits: Int) extends Bundle {
  val beta  = UInt(4 bits)                                 // 当前分组宽度 beta（取 1, 2, 4, 8）
  val items = Vec(SparseElement(indexBits, taskBits), 16)  // 8 个 PQueue 各提供最多 2 项，共 16 项
  val mask  = Bits(16 bits)                                // 16 个槽位各自的有效掩码
}

case class BitonicOutput(indexBits: Int, taskBits: Int) extends Bundle {
  val beta   = UInt(4 bits)
  val items  = Vec(SparseElement(indexBits, taskBits), 16)
  val mask   = Bits(16 bits)
  val source = Vec(UInt(4 bits), 16)  // 记录每个元素排序前在 0..15 中的原始槽位编号
}

case class SortCell(indexBits: Int, taskBits: Int) extends Bundle {
  val valid   = Bool()
  val element = SparseElement(indexBits, taskBits)
  val source  = UInt(4 bits)
}

// ============================================================================
// BitonicNetwork：可重构 16 输入双调排序网络（对应论文 Figure 4 右下角与 Figure 5）
// 硬件设计亮点（严格对应论文 §4.1）：
//   1. 整个模块只有【一套】4 级（Level 0 ~ Level 3）双调排序硬件网络，而非复制 4 套网络：
//      - Level 0（groupWidth = 2 ，对应 beta = 1）：把每 2 个相邻元素排成升序；
//      - Level 1（groupWidth = 4 ，对应 beta = 2）：把每 2 组 2 元素合并成 4 元素升序；
//      - Level 2（groupWidth = 8 ，对应 beta = 4）：把每 2 组 4 元素合并成 8 元素升序；
//      - Level 3（groupWidth = 16，对应 beta = 8）：把全部 16 个元素合并成 16 元素升序。
//   2. 根据当前窗口宽度 beta，直接从对应层级（Level）引出结果并旁路后续层级（Level Tap）！
// ============================================================================
class BitonicNetwork(indexBits: Int = 32, taskBits: Int = 16) extends Component {
  // ---------- 1. IO 端口定义 ----------
  val io = new Bundle {
    val input  = slave(Stream(BitonicInput(indexBits, taskBits)))
    val output = master(Stream(BitonicOutput(indexBits, taskBits)))
  }

  // ---------- 2. 比较器规则：有效项优先，再按 task -> row -> col -> source 升序 ----------
  def comesBefore(a: SortCell, b: SortCell): Bool = {
    val sameTask = a.element.task === b.element.task
    val sameRow  = a.element.row === b.element.row
    val sameCol  = a.element.col === b.element.col

    val keySmaller = (a.element.task < b.element.task) ||
      (sameTask && (a.element.row < b.element.row)) ||
      (sameTask && sameRow && (a.element.col < b.element.col)) ||
      (sameTask && sameRow && sameCol && (a.source < b.source))

    (a.valid && !b.valid) || ((a.valid === b.valid) && keySmaller)
  }

  /** 对单个阶段中的 16 个单元，按配对函数 pairIndexFn 做一次并行比较交换（较小者放低位） */
  def compareAndSwapStage(currentCells: Seq[SortCell], pairIndexFn: Int => Int): Seq[SortCell] = {
    val nextCells = (0 until 16).map(_ => SortCell(indexBits, taskBits))
    for (i <- 0 until 16) {
      val j = pairIndexFn(i)
      if (j > i) {
        val shouldSwap = comesBefore(currentCells(j), currentCells(i))
        nextCells(i) := Mux(shouldSwap, currentCells(j), currentCells(i))
        nextCells(j) := Mux(shouldSwap, currentCells(i), currentCells(j))
      }
    }
    nextCells
  }

  /** 构建第 level 级双调合并块（groupWidth = 2, 4, 8, 16）：
    * 输入的左右半区各自已经是升序；第一步用镜像配对（i ^ (groupWidth - 1)）拼成双调序列，
    * 随后按步长 distance = groupWidth/4, ..., 1 逐级折半比较，输出完整的升序序列。
    */
  def buildBitonicBlockLevel(inputCells: Seq[SortCell], groupWidth: Int): Seq[SortCell] = {
    // 第一步：镜像比较交换，将两个升序子序列合并为一个双调序列
    var stageCells = compareAndSwapStage(inputCells, i => i ^ (groupWidth - 1))

    // 第二步：折半步长比较交换，将双调序列彻底排成升序
    var distance = groupWidth / 4
    while (distance >= 1) {
      val stepDist = distance
      stageCells = compareAndSwapStage(stageCells, i => i ^ stepDist)
      distance /= 2
    }
    stageCells
  }

  // ---------- 3. 搭建 4 级双调网络并保存每一级的抽头（Level Taps） ----------
  val initialCells = (0 until 16).map { i =>
    val cell = SortCell(indexBits, taskBits)
    cell.valid   := io.input.mask(i)
    cell.element := io.input.items(i)
    cell.source  := i
    cell
  }

  val level0Out = buildBitonicBlockLevel(initialCells, groupWidth = 2)  // beta = 1 抽头点
  val level1Out = buildBitonicBlockLevel(level0Out,    groupWidth = 4)  // beta = 2 抽头点
  val level2Out = buildBitonicBlockLevel(level1Out,    groupWidth = 8)  // beta = 4 抽头点
  val level3Out = buildBitonicBlockLevel(level2Out,    groupWidth = 16) // beta = 8 抽头点

  // ---------- 4. 按当前窗口宽度 beta 选择对应层级的输出 ----------
  val selectedStream = Stream(BitonicOutput(indexBits, taskBits))
  val isLegalBeta = (io.input.beta === 1) || (io.input.beta === 2) ||
    (io.input.beta === 4) || (io.input.beta === 8)

  selectedStream.valid := io.input.valid && isLegalBeta
  io.input.ready       := selectedStream.ready && isLegalBeta
  selectedStream.beta  := io.input.beta

  for (i <- 0 until 16) {
    // 默认取 Level 0（beta = 1），再按实际 beta 切换到对应层级的抽头
    val tappedCell = SortCell(indexBits, taskBits)
    tappedCell := level0Out(i)
    when(io.input.beta === 2) { tappedCell := level1Out(i) }
    when(io.input.beta === 4) { tappedCell := level2Out(i) }
    when(io.input.beta === 8) { tappedCell := level3Out(i) }

    selectedStream.items(i)  := tappedCell.element
    selectedStream.mask(i)   := tappedCell.valid
    selectedStream.source(i) := tappedCell.source
  }

  // ---------- 5. 输出级打一拍寄存器，保证下游反压时 16 项整批稳定 ----------
  io.output << selectedStream.m2sPipe()
}
