package spada.ape

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// ComparatorCandidates / ComparatorWinner / ComparatorCell：APE 比较树数据包
// ============================================================================
case class ComparatorCandidates(
  radix: Int     = 8,                                               // 归并输入路数（默认 8 路，须为 2 的幂）
  indexBits: Int = 32,                                              // 行/列索引位宽（默认 32 bit）
  taskBits: Int  = 16                                               // 任务编号位宽（默认 16 bit）
) extends Bundle {
  val items = Vec(SparseElement(indexBits, taskBits), radix)        // 各输入流当前的队首稀疏元素
  val mask  = Bits(radix bits)                                      // 各输入路当前是否持有有效元素（1=有效）
}

case class ComparatorWinner(
  radix: Int     = 8,                                               // 归并输入路数（默认 8）
  indexBits: Int = 32,                                              // 行/列索引位宽
  taskBits: Int  = 16                                               // 任务编号位宽
) extends Bundle {
  val element     = SparseElement(indexBits, taskBits)              // 本轮胜出的全局最小元素
  val winnerIndex = UInt(scala.math.max(1, log2Up(radix)) bits)     // 赢家来源路号（至少 1 bit，8 路时为 3 bit）
}

case class ComparatorCell(
  radix: Int     = 8,                                               // 归并输入路数（默认 8）
  indexBits: Int = 32,                                              // 行/列索引位宽
  taskBits: Int  = 16                                               // 任务编号位宽
) extends Bundle {
  val valid   = Bool()                                              // 当前候选槽是否有效（1 bit）
  val element = SparseElement(indexBits, taskBits)                  // 当前候选槽的稀疏元素
  val index   = UInt(scala.math.max(1, log2Up(radix)) bits)         // 当前候选槽对应的源路号（0..7）
}

// ============================================================================
// ComparatorTree：APE 多路归并二叉锦标赛比较树（对应论文 §4.2 Figure 4 左上）
//   从 radix（默认 8）路升序流的队首元素中，经 log2(radix) = 3 层（共 7 颗二选一比较器）
//   每拍选出 (task, row, col, index) 最小的唯一胜者并输出其源路号 winnerIndex。
// ============================================================================
class ComparatorTree(
  val radix: Int = 8,                                               // 归并路数（带 val 便于外部读取）
  indexBits: Int = 32,                                              // 行/列索引位宽
  taskBits: Int  = 16                                               // 任务编号位宽
) extends Component {
  require(radix > 0 && isPow2(radix), "比较器树路数 radix 必须是 2 的幂") // 编译期断言：保证逐层两两配对可整除

  val io = new Bundle {
    val input  = slave(Stream(ComparatorCandidates(radix, indexBits, taskBits))) // 上游输入：8 路队首候选与有效掩码
    val output = master(Stream(ComparatorWinner(radix, indexBits, taskBits)))    // 下游输出：唯一最小元素 + 赢家路号
  }

  // ---------- 胜出判定：有效槽恒赢空槽；均有效时按 task -> row -> col -> index 升序 ----------
  def isSmaller(a: ComparatorCell, b: ComparatorCell): Bool = {
    val sameTask = a.element.task === b.element.task                // 判断任务号是否相等
    val sameRow  = a.element.row  === b.element.row                 // 判断行号是否相等
    val sameCol  = a.element.col  === b.element.col                 // 判断列号是否相等

    val keyLess =
      (a.element.task < b.element.task) ||                          // 第 1 优先级：task 更小
      (sameTask && (a.element.row < b.element.row)) ||              // 第 2 优先级：row 更小
      (sameTask && sameRow && (a.element.col < b.element.col)) ||   // 第 3 优先级：col 更小
      (sameTask && sameRow && sameCol && (a.index < b.index))       // 第 4 优先级：路号更小（同列平局选低路）

    (a.valid && !b.valid) || ((a.valid === b.valid) && keyLess)     // 有效恒赢空路；同有效性时按 keyLess 决胜
  }

  // ---------- 第 0 层（叶子层）：将 radix 路输入候选与各路编号绑定 ----------
  var currentLevel: Seq[ComparatorCell] = (0 until radix).map { i =>
    val cell = ComparatorCell(radix, indexBits, taskBits)           // 声明第 i 路叶子比较单元
    cell.valid   := io.input.mask(i)                                // 接入第 i 路有效位
    cell.element := io.input.items(i)                               // 接入第 i 路队首稀疏元素
    cell.index   := i                                               // 绑定固定路号（0..7 常量）
    cell                                                            // 收集进第 0 层列表
  }

  // ---------- 逐层两两晋级归约：8 -> 4 -> 2 -> 1，构建 3 层（7 颗）组合比较树 ----------
  while (currentLevel.length > 1) {                                 // 编译期逐层建树，直到只剩 1 个冠军
    currentLevel = currentLevel.grouped(2).map { pair =>            // 相邻 2 路打包为一对 (pair(0), pair(1))
      val parentCell = ComparatorCell(radix, indexBits, taskBits)   // 声明本对的晋级输出节点
      parentCell := Mux(isSmaller(pair(1), pair(0)), pair(1), pair(0)) // pair(1) 更小则选 pair(1)，否则选 pair(0)
      parentCell                                                    // 返回晋级节点进入下一层
    }.toSeq                                                         // 迭代器转回可索引 Seq
  }

  val winnerCell     = currentLevel.head                            // 取出最终唯一冠军节点
  val selectedStream = Stream(ComparatorWinner(radix, indexBits, taskBits)) // 内部中转流（不贴 master/slave）

  selectedStream.valid       := io.input.valid && winnerCell.valid  // 仅当输入有效且至少有 1 路有效时才出数
  io.input.ready             := selectedStream.ready || !winnerCell.valid   // 全空包直接吸收防死锁
  selectedStream.element     := winnerCell.element                  // 装入胜出的最小稀疏元素
  selectedStream.winnerIndex := winnerCell.index                    // 装入赢家源路号（供外部只补这一路）

  io.output << selectedStream.m2sPipe()                             // 出口打 1 拍寄存器切开长比较链并隔离反压
}
