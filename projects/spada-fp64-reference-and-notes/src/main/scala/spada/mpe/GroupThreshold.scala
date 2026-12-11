package spada.mpe

import spinal.core._

// ============================================================================
// GroupThreshold：MPE 通道分组安全阈值计算器（对应论文 §4.1 Algorithm 2）
// 功能说明：
//   1. 根据当前窗口宽度 beta（可取 1, 2, 4, 8），把 8 条通道划分为 alpha = 8 / beta 个独立合并组。
//   2. 在每个合并组内部，只有当组内所有通道的边界都已知（laneKnown 全为 1）时，该组才允许弹出。
//   3. 组内的公共安全阈值 threshold = 组内所有通道汇报的 bound 的最小值（min）。
// ============================================================================
class GroupThreshold(lanes: Int = 8, indexBits: Int = 32) extends Component {
  // ---------- 1. 参数检查 ----------
  require(lanes > 0 && isPow2(lanes), "通道总数 lanes 必须是 2 的幂")

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val beta           = in(UInt(log2Up(lanes + 1) bits))        // 当前每组包含的通道数（1、2、4 或 8）
    val laneKnown      = in(Bits(lanes bits))                    // 各通道的边界值是否已知
    val laneBound      = in(Vec(UInt((indexBits + 1) bits), lanes))
    val thresholdKnown = out(Bits(lanes bits))                   // 广播给各通道：所在组的阈值是否有效
    val threshold      = out(Vec(UInt((indexBits + 1) bits), lanes))
    val legalBeta      = out(Bool())                             // 当前输入的 beta 是否为合法的 2 的幂
  }

  // ---------- 3. 组合逻辑：按分组大小 beta 归约组内最小边界 ----------
  io.thresholdKnown := 0
  io.legalBeta      := False
  for (laneIdx <- 0 until lanes) {
    io.threshold(laneIdx) := 0
  }

  // 支持的所有合法组宽：当 lanes = 8 时，validBetas = Seq(1, 2, 4, 8)
  val validBetas = (0 to log2Up(lanes)).map(shift => 1 << shift)

  for (groupSize <- validBetas) {
    when(io.beta === groupSize) {
      io.legalBeta := True
      for (groupBase <- 0 until lanes by groupSize) {
        val groupIndices = groupBase until (groupBase + groupSize)

        // 组内每一条通道都必须已经知道边界，整组阈值才有效
        val groupAllKnown = groupIndices.map(i => io.laneKnown(i)).reduce(_ && _)

        // 求组内所有通道 bound 的最小值
        val groupMinBound = groupIndices
          .map(i => io.laneBound(i))
          .reduce((left, right) => Mux(left < right, left, right))

        // 把算出的组内公共阈值广播给该组内的每一条通道
        for (i <- groupIndices) {
          io.thresholdKnown(i) := groupAllKnown
          io.threshold(i)      := groupMinBound
        }
      }
    }
  }
}
