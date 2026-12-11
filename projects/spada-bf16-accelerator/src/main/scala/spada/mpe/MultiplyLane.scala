package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Bf16Mul

// ============================================================================
// MultiplyLane：单条弹性同步 BF16 乘法流水线通道
// 功能说明：
//   1. 接收元素元数据 element（row, col, value=B, task, last）与匹配的 16 位 A 标量。
//   2. 入口原子分叉（Fork）：只有 Bf16Mul 与元数据陪跑管道同时 ready 才收拍，避免两侧步调分裂。
//   3. 两条并行支路各自串联 latency（默认 3）级 m2sPipe()，在下游反压时同进同停、绝不错位。
//   4. 出口原子汇合（Join）：将 BF16 乘积结果回填至元数据打包输出，并精准维护在途元素计数。
// ============================================================================

/** 送入单条乘法通道的输入包：待乘 B 矩阵非零元 + 已配对的 A 矩阵标量 */
case class MultiplyLaneInput(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val element = SparseElement(indexBits, taskBits) // 携带 row/col/task/last，其中 value 为 B 编码
  val scalarA = Bits(16 bits)                      // 与来源通道对应的 16 位 BF16 A 标量值
}

class MultiplyLane(val latency: Int = 3, indexBits: Int = 32, taskBits: Int = 16) extends Component {
  require(latency >= 1, "MultiplyLane 流水线级数 latency 至少为 1")

  val countBits = log2Up(latency + 1) // 最多同时有 latency 笔在途元素（3 级对应 0..3，占 2 位）

  val io = new Bundle {
    val input  = slave(Stream(MultiplyLaneInput(indexBits, taskBits))) // 上游成对输入流
    val output = master(Stream(SparseElement(indexBits, taskBits)))    // 下游乘积输出流（value 为 A*B）
    val busy   = out(Bool())                                           // 管道内部仍有未吐出的在途乘积
  }

  val multiplier = new Bf16Mul(latency)                       // 例化 Lab 01 实现的 3 级 BF16 乘法器
  val metaEntry  = Stream(SparseElement(indexBits, taskBits)) // 元数据陪跑管道的组合入口流

  // ---------- 1. 入口原子分叉（Fork）：乘法核与陪跑链必须同一拍收数据 ----------
  multiplier.io.input.payload.a := io.input.payload.scalarA
  multiplier.io.input.payload.b := io.input.payload.element.value
  metaEntry.payload             := io.input.payload.element

  multiplier.io.input.valid := io.input.valid && metaEntry.ready
  metaEntry.valid           := io.input.valid && multiplier.io.input.ready
  io.input.ready            := multiplier.io.input.ready && metaEntry.ready

  // ---------- 2. 元数据等长陪跑管道：串联与乘法器相等的 latency 级寄存器 ----------
  var delayedMeta = metaEntry
  for (_ <- 0 until latency) {
    delayedMeta = delayedMeta.m2sPipe()
  }

  // ---------- 3. 出口原子汇合（Join）：仅当乘积与对应元数据均抵达出口才拉高 valid ----------
  io.output.valid         := multiplier.io.output.valid && delayedMeta.valid
  io.output.payload.row   := delayedMeta.payload.row
  io.output.payload.col   := delayedMeta.payload.col
  io.output.payload.task  := delayedMeta.payload.task
  io.output.payload.last  := delayedMeta.payload.last
  io.output.payload.value := multiplier.io.output.payload

  multiplier.io.output.ready := io.output.ready && delayedMeta.valid
  delayedMeta.ready          := io.output.ready && multiplier.io.output.valid

  // ---------- 4. 在途元素计数器：同拍一进一出时保持不变，彻底规避无符号下溢 ----------
  val inFlightReg = RegInit(U(0, countBits bits))
  when(io.input.fire && !io.output.fire) {
    inFlightReg := inFlightReg + 1
  } elsewhen (!io.input.fire && io.output.fire) {
    inFlightReg := inFlightReg - 1
  }
  io.busy := inFlightReg =/= 0
}
