package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// BitonicInput：送入双调排序网络的 16 槽输入数据包
// ============================================================================
case class BitonicInput(
  indexBits: Int = 32,                                    // 行/列索引位宽（默认 32 bit）
  taskBits: Int  = 16                                     // 任务编号位宽（默认 16 bit）
) extends Bundle {
  val beta  = UInt(4 bits)                                // 当前分组配置（合法值 1/2/4/8，组宽 2/4/8/16）
  val items = Vec(SparseElement(indexBits, taskBits), 16) // 16 个输入稀疏元素槽位
  val mask  = Bits(16 bits)                               // 16 位有效掩码（1 = 有效，0 = 空槽）
}

// ============================================================================
// BitonicOutput：双调排序网络输出 & 归约树共用的 16 槽数据包
// ============================================================================
case class BitonicOutput(
  indexBits: Int = 32,                                    // 行/列索引位宽（默认 32 bit）
  taskBits: Int  = 16                                     // 任务编号位宽（默认 16 bit）
) extends Bundle {
  val beta   = UInt(4 bits)                               // 当前分组配置 beta（向后透传）
  val items  = Vec(SparseElement(indexBits, taskBits), 16)// 排序后（或归约后）的 16 个槽位
  val mask   = Bits(16 bits)                              // 16 位有效掩码（有效项左靠、空槽右沉）
  val source = Vec(UInt(4 bits), 16)                      // 各元素最初来自哪个输入槽（0..15，4 bit）
}

// ============================================================================
// SortCell：排序网络内部各级导线之间的单槽临时打包
// ============================================================================
case class SortCell(
  indexBits: Int = 32,                                    // 行/列索引位宽
  taskBits: Int  = 16                                     // 任务编号位宽
) extends Bundle {
  val valid   = Bool()                                    // 当前槽是否有效（1 bit）
  val element = SparseElement(indexBits, taskBits)        // 当前槽携带的稀疏元素（97 bit）
  val source  = UInt(4 bits)                              // 当前槽元素的原始输入槽号（0..15）
}

// ============================================================================
// BitonicNetwork：可重构 4 级双调排序网络（1 套 80 颗比较器，按 beta 抽头）
//   Level 0 (groupWidth =  2, beta = 1)：每  2 槽升序，有效左靠、空槽右沉
//   Level 1 (groupWidth =  4, beta = 2)：每  4 槽升序
//   Level 2 (groupWidth =  8, beta = 4)：每  8 槽升序
//   Level 3 (groupWidth = 16, beta = 8)：全 16 槽全局升序
// ============================================================================
class BitonicNetwork(
  indexBits: Int = 32,                                              // 行/列索引位宽
  taskBits: Int  = 16                                               // 任务编号位宽
) extends Component {

  val io = new Bundle {
    val input  = slave(Stream(BitonicInput(indexBits, taskBits)))   // 上游输入流（未排序 16 槽 + beta）
    val output = master(Stream(BitonicOutput(indexBits, taskBits))) // 下游输出流（组内排好序的 16 槽）
  }

  // ---------- 辅助函数 1：比较规则 comesBefore（True 表示 a 排在 b 前面） ----------
  def comesBefore(a: SortCell, b: SortCell): Bool = {
    val sameTask = a.element.task === b.element.task                // 判断任务号是否相等
    val sameRow  = a.element.row  === b.element.row                 // 判断行号是否相等
    val sameCol  = a.element.col  === b.element.col                 // 判断列号是否相等

    val keySmaller =
      (a.element.task < b.element.task) ||                          // 第 1 优先级：task 升序
      (sameTask && (a.element.row < b.element.row)) ||              // 第 2 优先级：row 升序
      (sameTask && sameRow && (a.element.col < b.element.col)) ||   // 第 3 优先级：col 升序
      (sameTask && sameRow && sameCol && (a.source < b.source))     // 第 4 优先级：原槽号升序（稳定排序）

    (a.valid && !b.valid) || ((a.valid === b.valid) && keySmaller)  // 有效项恒排空槽前；同有效性看 keySmaller
  }

  // ---------- 辅助函数 2：生成 1 轮并行比较交换器（共 8 颗） ----------
  def compareAndSwapStage(
    currentCells: Seq[SortCell],                                    // 上一轮传来的 16 路 SortCell 导线
    pairIndexFn: Int => Int                                         // 编译期配对函数：槽 i 的搭档 j
  ): Seq[SortCell] = {
    val nextCells = (0 until 16).map(_ => SortCell(indexBits, taskBits)) // 声明本轮输出的 16 路导线

    for (i <- 0 until 16) {                                         // 遍历 16 个槽位索引
      val j = pairIndexFn(i)                                        // 算出槽 i 的配对槽号 j
      if (j > i) {                                                  // 每对 (i,j) 只在 j > i 时建 1 颗比较器
        val shouldSwap = comesBefore(currentCells(j), currentCells(i))   // j 应排在 i 前面则交换
        nextCells(i) := Mux(shouldSwap, currentCells(j), currentCells(i))// 低槽 i 放较小者
        nextCells(j) := Mux(shouldSwap, currentCells(i), currentCells(j))// 高槽 j 放较大者
      }
    }
    nextCells                                                       // 返回本轮输出导线供下一轮串联
  }

  // ---------- 辅助函数 3：搭建单级双调合并块（groupWidth = 2, 4, 8, 16） ----------
  def buildBitonicBlockLevel(
    inputCells: Seq[SortCell],                                      // 前一级输出的 16 路导线
    groupWidth: Int                                                 // 本级目标升序块宽度（2/4/8/16）
  ): Seq[SortCell] = {
    var stageCells = compareAndSwapStage(inputCells, i => i ^ (groupWidth - 1)) // 第 1 轮镜像异或折成双调序列
    var distance   = groupWidth / 4                                 // 后续折半比较的初始步长

    while (distance >= 1) {                                         // 步长 >= 1 时逐轮折半比较
      val stepDist = distance                                       // 锁住当前步长，供闭包安全捕获
      stageCells   = compareAndSwapStage(stageCells, i => i ^ stepDist)  // 按跨度 stepDist 做一轮比较交换
      distance    /= 2                                              // 步长折半（4 -> 2 -> 1）
    }
    stageCells                                                      // 返回本级排好序的 16 路导线
  }

  // ---------- 0. 输入打包：封装 16 路初始 SortCell 并贴上原槽号 0..15 ----------
  val initialCells = (0 until 16).map { i =>
    val cell = SortCell(indexBits, taskBits)                        // 声明第 i 槽的临时打包线束
    cell.valid   := io.input.mask(i)                                // 接入输入第 i 槽有效位
    cell.element := io.input.items(i)                               // 接入输入第 i 槽稀疏元素
    cell.source  := i                                               // 贴上原始输入槽号（0..15 常量）
    cell                                                            // 收集进 initialCells 序列
  }

  // ---------- 1. 串联 4 级组合排序网络，并保留各级抽头点 ----------
  val level0Out = buildBitonicBlockLevel(initialCells, groupWidth = 2)  // beta = 1 抽头（1 轮 = 8 颗比较器）
  val level1Out = buildBitonicBlockLevel(level0Out,    groupWidth = 4)  // beta = 2 抽头（2 轮 = 16 颗比较器）
  val level2Out = buildBitonicBlockLevel(level1Out,    groupWidth = 8)  // beta = 4 抽头（3 轮 = 24 颗比较器）
  val level3Out = buildBitonicBlockLevel(level2Out,    groupWidth = 16) // beta = 8 抽头（4 轮 = 32 颗比较器）

  // ---------- 2. 按 beta 分层抽头，并在出口打 1 拍锁稳时序 ----------
  val selectedStream = Stream(BitonicOutput(indexBits, taskBits))   // 内部中转流（不贴 master/slave）
  val isLegalBeta =
    (io.input.beta === 1) || (io.input.beta === 2) ||               // 合法配置检查：beta 为 1 或 2
    (io.input.beta === 4) || (io.input.beta === 8)                  // 或为 4 或 8（其余视为非法）

  selectedStream.valid := io.input.valid && isLegalBeta             // 合法 beta 才向后放行
  io.input.ready       := selectedStream.ready && isLegalBeta       // 合法 beta 才向上游回 ready
  selectedStream.beta  := io.input.beta                             // 透传分组配置 beta

  for (i <- 0 until 16) {                                           // 16 槽各自搭 4 选 1 抽头开关
    val tappedCell = SortCell(indexBits, taskBits)                  // 第 i 槽的抽头结果线
    tappedCell := level0Out(i)                                      // 默认选 Level 0（beta = 1）
    when(io.input.beta === 2) { tappedCell := level1Out(i) }        // beta = 2 切到 Level 1
    when(io.input.beta === 4) { tappedCell := level2Out(i) }        // beta = 4 切到 Level 2
    when(io.input.beta === 8) { tappedCell := level3Out(i) }        // beta = 8 切到 Level 3

    selectedStream.items(i)  := tappedCell.element                  // 拆包输出排序后的稀疏元素
    selectedStream.mask(i)   := tappedCell.valid                    // 拆包输出排序后的有效位
    selectedStream.source(i) := tappedCell.source                   // 拆包输出排序后的原槽号
  }

  io.output << selectedStream.m2sPipe()                             // 出口打 1 拍主到从寄存器切开组合长路径
}
