package spada.common

import spinal.core._

// ============================================================================
// SpadaTypes：全芯片通用的硬件数据包定义（Bundle）
// 说明：
//   1. 每个 case class 都继承自 SpinalHDL 的 Bundle，表示把多根信号线绑成一个整体。
//   2. Bundle 本身不带方向；当在模块里用 in(...)、out(...) 或 Stream(...) 包裹时才决定方向。
// ============================================================================

/** 1. 双精度浮点运算单元（FP64）的两个输入操作数包 */
case class Fp64Operands() extends Bundle {
  val a = Bits(64 bits)  // 第一个操作数的 64 位 IEEE-754 二进制编码
  val b = Bits(64 bits)  // 第二个操作数的 64 位 IEEE-754 二进制编码
}

/** 2. 芯片内部流动的单个稀疏矩阵非零元素包 */
case class SparseElement(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val row   = UInt(indexBits bits)  // 该元素归属的输出矩阵 C 的行号 m
  val col   = UInt(indexBits bits)  // 该元素的列号 n（行内按列号升序排列）
  val value = Bits(64 bits)         // 该元素的 64 位双精度浮点数值
  val task  = UInt(taskBits bits)   // 产生该元素的窗口任务编号（防止不同任务的数据误合并）
  val last  = Bool()                // 标记当前有序数据流的最后一个元素
}

/** 3. 发往缓存或片外内存的一次 64 位字（Word）读写请求包 */
case class MemoryRequest(tagBits: Int = 16, indexBits: Int = 32) extends Bundle {
  val address   = UInt(64 bits)         // 读写地址（以 64-bit word 为单位，不是字节地址）
  val write     = Bool()                // 读写控制：True 为写请求，False 为读请求
  val data      = Bits(64 bits)         // 写入时的 64 位数据（读请求时填 0）
  val tag       = UInt(tagBits bits)    // 请求标签：响应返回时原样带回，用于区分是谁发的请求
  val cacheable = Bool()                // 是否进全局缓存：B 行与 C 部分和为 True，A 与元数据为 False
  val isPsum    = Bool()                // 数据类别：True 表示 C 的部分和（psum），False 表示 B 的输入行
  val fiber     = UInt(64 bits)         // 数据流标识：读 B 时填 B 行号，访问部分和时填页面起始地址
  val ownerRow  = UInt(indexBits bits)  // 最近使用该数据的 A 矩阵行号（供 RidxLRU 缓存替换策略使用）
}

/** 4. 缓存或片外内存返回的响应包（读请求返回数据，写请求返回写入确认 ACK） */
case class MemoryResponse(tagBits: Int = 16) extends Bundle {
  val data  = Bits(64 bits)       // 读回的 64 位数据，或写请求确认载荷
  val tag   = UInt(tagBits bits)  // 对应原请求的标签
  val error = Bool()              // 访问越界或硬件错误标志
}

/** 5. MPE 中单条乘法通道（Lane）的任务描述包：用 1 个 A 标量乘以 1 条 B 行 */
case class LaneTask(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val row      = UInt(indexBits bits)  // A 元素所在的行号 m（即输出矩阵 C 的行号）
  val a        = Bits(64 bits)         // A 元素的 64 位浮点数值 a[m, k]
  val bRow     = UInt(indexBits bits)  // 匹配的 B 矩阵行号 k（等于 A 元素的列号 k）
  val bAddress = UInt(64 bits)         // B 矩阵第 k 行在内存中的起始 word 地址
  val bLength  = UInt(32 bits)         // B 矩阵第 k 行的非零元素个数（0 表示该 B 行为空行）
  val task     = UInt(taskBits bits)   // 所属的窗口乘法任务编号
}

/** 6. 派发给整个 MPE 的一个窗口乘法任务包（包含 8 条通道的任务描述） */
case class MultiplyTask(lanes: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val alpha     = UInt(4 bits)                              // 窗口高度 alpha（取 1, 2, 4, 8）
  val beta      = UInt(4 bits)                              // 窗口宽度 beta（取 8, 4, 2, 1，满足 alpha * beta = 8）
  val mask      = Bits(lanes bits)                          // 通道有效掩码：第 i 位为 1 表示第 i 条通道有真实数据
  val lanesData = Vec(LaneTask(indexBits, taskBits), lanes) // 8 条通道各自的具体任务参数
  val task      = UInt(taskBits bits)                       // 当前窗口任务的唯一编号
}

/** 7. 顶层启动一次稀疏矩阵乘法 C = A * B 的全局作业配置包 */
case class SpadaJob(indexBits: Int = 32) extends Bundle {
  // 矩阵维度：A 为 M * K，B 为 K * N，C 为 M * N
  val rows    = UInt(indexBits bits)  // A 和 C 的行数 M
  val inner   = UInt(indexBits bits)  // A 的列数 / B 的行数 K
  val columns = UInt(indexBits bits)  // B 和 C 的列数 N

  // A、B、C 三个矩阵的 CSR 数组起始 word 地址
  val aOffsets = UInt(64 bits)  // A 的行偏移数组（offsets）起始地址
  val aEntries = UInt(64 bits)  // A 的非零元素数组（列号、数值交错存放）起始地址
  val bOffsets = UInt(64 bits)  // B 的行偏移数组（offsets）起始地址
  val bEntries = UInt(64 bits)  // B 的非零元素数组起始地址
  val cOffsets = UInt(64 bits)  // C 的行偏移数组输出起始地址
  val cEntries = UInt(64 bits)  // C 的非零元素数组输出起始地址

  // 硬件中间工作区地址与窗口模式配置
  val rowResults   = UInt(64 bits)  // 记录每行最终部分和 (address, length) 的结果表起始地址
  val scratch      = UInt(64 bits)  // 存放中间部分和页面的临时内存池起始地址
  val scratchLimit = UInt(64 bits)  // 临时内存池的地址上界（防止越界覆盖）
  val fixedAlpha   = UInt(4 bits)   // 窗口高度模式：0 表示硬件自适应，1/2/4/8 表示固定窗口高度
}
