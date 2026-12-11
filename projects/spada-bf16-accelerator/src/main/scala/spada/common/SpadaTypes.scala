// 请对照 labs/Lab02_同步FIFO与B矩阵行读取器.md 第 3 步，在此从第 1 行起亲手敲入 SpadaTypes 生产级通用数据包代码
package spada.common
import spinal.core._

// ============================================================================
// SpadaTypes：全芯片通用的硬件数据包定义（BF16 重构版）
// ============================================================================

/** 1. 芯片内部流动的单个稀疏矩阵非零元素包（共 97 bits，当 indexBits=32, taskBits=16） */
case class SparseElement(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val row   = UInt(indexBits bits) // 归属的输出矩阵 C 行号 m
  val col   = UInt(indexBits bits) // 元素列号 n（同一行内按列号严格升序排列）
  val value = Bits(16 bits)        // 16 位 BF16 浮点数值编码
  val task  = UInt(taskBits bits)  // 产生该元素的窗口任务编号
  val last  = Bool()               // 当前有序数据流的最后一个元素标志
}

/** 2. 稀疏非零元素在单个 64-bit 内存字（Word）中的统一拆装工具
  * 位域约定：[63:32] 存 32 位列号 col，[31:16] 保留置 0，[15:0] 存 16 位 BF16 编码
  */
object PackedEntryWord {

  /** 将列号 col 与 16 位 BF16 数值打包成一个 64 位内存字 */
  def pack(col: UInt, bf16Value: Bits): Bits = {
    col.resize(32).asBits ## B(0,16 bits) ## bf16Value
  }

  /** 从 64 位内存字的高 32 位切片提取列号，并调整为内部 indexBits 位宽 */
  def unpackCol(word: Bits, indexBits: Int = 32): UInt = {
    word(63 downto 32).asUInt.resize(indexBits)
  }

  /** 从 64 位内存字的低 16 位切片提取 BF16 数值 */
  def unpackValue(word: Bits): Bits = {
    word(15 downto 0)
  }

  /** 当内部配置 indexBits < 32 时，检查被截断的高位是否非零（防列号溢出静默出错） */
  def hasColOverflow(word: Bits, indexBits: Int = 32): Bool = {
    if (indexBits < 32) {
      word(63 downto (32 + indexBits)).orR
    }
    else
      False
  }
}

/** 3. 发往全局缓存或片外内存的一次 64-bit Word 读写请求包 */
case class MemoryRequest(tagBits: Int = 16, indexBits: Int = 32) extends Bundle {
  val address   = UInt(64 bits)        // 读写地址（以 64-bit word 为单位）
  val write     = Bool()               // True 为写请求，False 为读请求
  val data      = Bits(64 bits)        // 写入的 64 位数据（读请求时填 0）
  val tag       = UInt(tagBits bits)   // 请求标签（取件号牌），响应返回时原样带回核对
  val cacheable = Bool() //是否经过全局缓存
  val isPsum    = Bool()               // True 表示 C 的中间部分和，False 表示 B 的输入行
  val fiber     = UInt(64 bits) //数据流标识（读 B 时填 B 行号，部分和填页基址）
  val ownerRow  = UInt(indexBits bits) // 最近使用该数据的 A 行号（供缓存替换策略使用）
}

/** 4. 全局缓存或片外内存返回的 64-bit Word 响应包 */
case class MemoryResponse(tagBits: Int = 16) extends Bundle {
  val data  = Bits(64 bits)      // 读回的 64 位字数据（或写确认载荷）
  val tag   = UInt(tagBits bits) // 原样带回的请求标签
  val error = Bool() // 访存越界或硬件错误标志
}

/** 5. MPE 单条乘法通道（Lane）的任务描述包：1 个 A 标量乘 1 条 B 行 */
case class LaneTask(indexBits: Int = 32,taskBits: Int = 16) extends Bundle {
  val row      = UInt(indexBits bits) // A 元素所在行号 m（即输出矩阵 C 行号）
  val a        = Bits(16 bits)        // A 元素的 16 位 BF16 标量编码 a[m, k]
  val bRow     = UInt(indexBits bits) // 待读取的 B 矩阵行号 k
  val bAddress = UInt(64 bits)        // B 矩阵第 k 行的起始 64-bit word 地址
  val bLength  = UInt(32 bits)        // B 矩阵第 k 行的非零元素个数（0 表示空行）
  val task     = UInt(taskBits bits)  // 所属的窗口乘法任务编号
}

/** 6. 派发给整个 MPE 的窗口乘法任务包（含 8 条并行通道描述） */
case class MultiplyTask(lanes: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val alpha     = UInt(4 bits)                              // 窗口高度 alpha（1, 2, 4, 8）
  val beta      = UInt(4 bits)                              // 窗口宽度 beta（满足 alpha * beta = 8）
  val mask      = Bits(lanes bits)                          // 8 条通道各自是否有效的掩码
  val lanesData = Vec(LaneTask(indexBits,taskBits),lanes)   // 8 份并行通道各自的任务描述包
  val task      = UInt(taskBits bits)                       // 窗口任务唯一编号
}

/** 7. 顶层启动一次稀疏矩阵乘法 C = A * B 的全局作业配置包 */
case class SpadaJob(indexBits: Int = 32) extends Bundle {
  val rows         = UInt(indexBits bits) // A 与 C 的总行数 M
  val inner        = UInt(indexBits bits) // A 的列数 / B 的行数 K
  val columns      = UInt(indexBits bits) // B 与 C 的总列数 N
  val aOffsets     = UInt(64 bits)        // A 的 CSR 行偏移数组起始 word 地址
  val aEntries     = UInt(64 bits)        // A 的打包非零元数组起始 word 地址
  val bOffsets     = UInt(64 bits)        // B 的 CSR 行偏移数组起始 word 地址
  val bEntries     = UInt(64 bits)        // B 的打包非零元数组起始 word 地址
  val cOffsets     = UInt(64 bits)        // C 的 CSR 行偏移数组输出起始 word 地址
  val cEntries     = UInt(64 bits)        // C 的打包非零元数组输出起始 word 地址
  val rowResults   = UInt(64 bits)        // 每行最终部分和 (address, length) 表起始地址
  val scratch      = UInt(64 bits)        // 中间部分和页面内存池起始地址
  val scratchLimit = UInt(64 bits)        // 中间部分和页面内存池地址上界
  val fixedAlpha   = UInt(4 bits)         // 0 为硬件自适应窗口，1/2/4/8 为固定窗口高度
}
