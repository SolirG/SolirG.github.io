package spada.mpe

import spinal.core._

// ============================================================================
// GroupThreshold：MPE 通道分组安全阈值计算器（对应论文 §4.1 Algorithm 2）
// 功能说明：
//   1. 根据窗口宽度 beta（1、2、4 或 8），将 lanes 条通道划分为 alpha = lanes / beta 个合并组。
//   2. 每组内仅当全部通道的边界都已可知（laneKnown 全为 1）时，才拉高该组 thresholdKnown。
//   3. 组内公共安全阈值 threshold = 组内所有通道上报 bound 的最小值（min），并广播回本组各通道。
// ============================================================================
class GroupThreshold(val lanes: Int = 8, indexBits: Int = 32) extends Component {
  require(lanes > 0 && isPow2(lanes), "通道总数 lanes 必须是 2 的幂")

  val io = new Bundle {
    val beta           = in(UInt (log2Up(lanes + 1) bits))           // 当前合并组宽度（1、2、4 或 8，4 bits 以容纳 8）
    val laneKnown      = in(Bits (lanes bits))                        // 各通道安全边界是否有效可知
    val laneBound      = in(Vec(UInt((indexBits + 1) bits), lanes))   // 各通道上报的 33 位安全边界（最高位含 +∞）
    val thresholdKnown = out(Bits(lanes bits))                        // 广播回各通道：本组公共阈值是否有效
    val threshold      = out(Vec(UInt((indexBits + 1) bits), lanes))  // 广播回各通道的 33 位组内公共安全阈值
    val legalBeta      = out(Bool())                                  // 当前配置的 beta 是否为合法的 2 的幂
  }

  // 默认清零，防止非法 beta 时在纯组合电路中综合出锁存器（Latch）
  io.thresholdKnown := 0
  io.legalBeta := False
  for (laneIdx <- 0 until lanes) {
    io.threshold(laneIdx) := 0
  }

  val validBetas = (0 to log2Up(lanes)).map(shift => 1 << shift) //有效的beta范围：1，2，4，8

  for (groupSize <- validBetas) { 
    when(io.beta === groupSize) { //检索当前任务的beta,一组的lane个数为 groupSize
      io.legalBeta := True
      for (groupBase <- 0 until lanes by groupSize) { //步长为groupSize 8个lane 以groupsize分组
        val groupIndices = groupBase until (groupBase + groupSize) //检索不同组
        val groupAllKnown = groupIndices.map(i => io.laneKnown(i)).reduce(_ && _) //当前组的Known情况
        val groupMinBound = groupIndices.map(i => io.laneBound(i)).reduce((left, right) => Mux(left < right, left, right)) //当前组的MinBoud
        for (i <- groupIndices) {
          io.thresholdKnown(i) := groupAllKnown //将Known情况回传
          io.threshold(i) := groupMinBound //回传
        }
      }
    }
  }
}