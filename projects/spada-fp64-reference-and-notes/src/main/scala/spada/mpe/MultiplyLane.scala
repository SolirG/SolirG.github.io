package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common._
import spada.arithmetic.Fp64Mul

// ============================================================================
// MultiplyLaneInput：单条乘法通道的输入数据包
// ============================================================================
case class MultiplyLaneInput(indexBits: Int, taskBits: Int) extends Bundle {
  val element = SparseElement(indexBits, taskBits)  // 来自 B 矩阵行的非零元素（含行号、列号、数值）
  val scalarA = Bits(64 bits)                       // 匹配的 A 矩阵非零标量值 a[m, k]
}

// ============================================================================
// MultiplyLane：MPE 中的单条标量-元素乘法通道
// 功能说明：
//   1. 将标量 scalarA 与 B 元素数值 element.value 送入 Fp64Mul 计算浮点乘积。
//   2. 同时将行号、列号、任务号、结束标记等元数据经过相同拍数（latency）的寄存器流水线。
//   3. 在出口处把算出的乘积与同步到达的元数据重新拼成 SparseElement 输出。
// ============================================================================
class MultiplyLane(
  latency: Int   = 4,
  indexBits: Int = 32,
  taskBits: Int  = 16
) extends Component {
  // ---------- 1. 参数检查 ----------
  require(latency >= 1, "乘法通道流水线拍数必须至少为 1")

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val input  = slave(Stream(MultiplyLaneInput(indexBits, taskBits)))
    val output = master(Stream(SparseElement(indexBits, taskBits)))
    val busy   = out(Bool())  // 通道内是否还有正在计算、尚未输出的元素
  }

  // ---------- 3. 子模块与内部寄存器 ----------
  val fpMultiplier     = new Fp64Mul(latency)
  val metadataStream   = Stream(SparseElement(indexBits, taskBits))
  val inFlightCountReg = Reg(UInt(log2Up(latency + 1) bits)) init (0)

  // ---------- 4. 组合逻辑与流水线对齐 ----------
  // 输入分叉：只有浮点乘法器和元数据通道都准备好时，才接收上游输入
  fpMultiplier.io.input.a     := io.input.scalarA
  fpMultiplier.io.input.b     := io.input.element.value
  metadataStream.payload      := io.input.element

  fpMultiplier.io.input.valid := io.input.valid && metadataStream.ready
  metadataStream.valid        := io.input.valid && fpMultiplier.io.input.ready
  io.input.ready              := fpMultiplier.io.input.ready && metadataStream.ready

  // 让元数据走过与浮点乘法器完全相同级数的 m2sPipe 寄存器
  var delayedMetadata = metadataStream
  for (_ <- 0 until latency) {
    delayedMetadata = delayedMetadata.m2sPipe()
  }

  // 输出汇合：乘法结果与延迟后的元数据同步握手输出
  io.output.valid := fpMultiplier.io.output.valid && delayedMetadata.valid
  io.output.row   := delayedMetadata.row
  io.output.col   := delayedMetadata.col
  io.output.task  := delayedMetadata.task
  io.output.last  := delayedMetadata.last
  io.output.value := fpMultiplier.io.output.payload

  fpMultiplier.io.output.ready := io.output.ready && delayedMetadata.valid
  delayedMetadata.ready        := io.output.ready && fpMultiplier.io.output.valid

  // ---------- 5. 时序状态更新 ----------
  // 进一个加 1，出一个减 1，记录通道内滞留的元素个数
  val entered = io.input.fire.asUInt.resize(inFlightCountReg.getWidth)
  val exited  = io.output.fire.asUInt.resize(inFlightCountReg.getWidth)
  inFlightCountReg := inFlightCountReg + entered - exited
  io.busy          := inFlightCountReg =/= 0
}
