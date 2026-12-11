package spada.common

import spinal.core._

// ============================================================================
// SpadaConfig：生成 SPADA 硬件电路时的全局架构参数配置
// 说明：
//   1. 这里的字段全部是 Scala 的 Int 类型（生成电路阶段的参数），不是硬件寄存器。
//   2. 默认值完全对应论文 Table 1（Hardware configurations of Spada）。
// ============================================================================
case class SpadaConfig(
  // ---------- 1. 计算阵列规模（MPE 与 APE） ----------
  mpeCount: Int    = 2,   // 乘法处理单元（MPE）的数量，论文默认为 2 个
  lanesPerMpe: Int = 8,   // 每个 MPE 内的并行乘法通道（Lane）数量，等于窗口大小 alpha * beta = 8
  apeCount: Int    = 16,  // 加法处理单元（APE）的数量，论文默认为 16 个
  apeRadix: Int    = 8,   // 每个 APE 同时归并的有序部分和流路数（Radix R = 8）
  pQueueDepth: Int = 8,   // 每条乘法通道中乘积队列（P-Queue）的槽位数，论文默认为 8

  // ---------- 2. 索引位宽与调度器表规模 ----------
  indexBits: Int        = 32,  // 矩阵行号与列号的硬件位宽（32 位无符号整数）
  taskBits: Int         = 16,  // 任务编号的硬件位宽（区分不同窗口产生的乘积流）
  trackerEntries: Int   = 16,  // PsumTracker 同时跟踪的输出行表项数，论文 §4.3 默认为 16
  trackerListDepth: Int = 10,  // 每个表项内部保存部分和地址的环形队列深度，论文 §4.3 默认为 10

  // ---------- 3. 全局共享缓存与片外内存接口 ----------
  cacheBytes: Int     = 1572864,  // 全局缓存总字节数：1.5 MiB = 1.5 * 1024 * 1024 = 1,572,864 字节
  cacheBanks: Int     = 16,       // 全局缓存的独立分区（Bank）数量，论文默认为 16
  cacheWays: Int      = 16,       // 每个缓存组（Set）的相联度（Way），论文默认为 16
  memoryChannels: Int = 16,       // 片外 HBM 内存通道数量，论文默认为 16
  memoryDataBits: Int = 64        // 每个内存通道一次读写的数据位宽（固定 64 bit = 1 个 word）
) {
  // ---------- 参数合法性自检（在生成 Verilog 前执行，不合法直接报错停止） ----------
  require(mpeCount > 0 && apeCount > 0, "MPE 和 APE 的数量必须大于 0")
  require(lanesPerMpe > 0 && isPow2(lanesPerMpe), "每个 MPE 的通道数必须是 2 的幂")
  require(pQueueDepth >= 3, "论文算法 2 需要查看队列第 3 项，因此 pQueueDepth 至少为 3")
  require(apeRadix > 0 && isPow2(apeRadix), "APE 的归并路数 apeRadix 必须是 2 的幂")
  require(indexBits >= 1 && taskBits >= 1, "索引位宽和任务位宽必须至少为 1")
  require(cacheBytes > 0 && cacheBanks > 0 && cacheWays > 0, "缓存容量、分区数、相联度必须大于 0")
  require(memoryDataBits == 64, "片外内存通道的数据位宽固定为 64 bit（1 个 word）")
}
