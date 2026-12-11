package lab

import spinal.core._
import spinal.core.sim._

// ============================================================================
// 实验目标：验证 SpinalHDL 中 asUInt / asSInt 的确切语义
//
// 关键问题：
//   1. asUInt / asSInt 是"重新解释同一组位"，还是"数值转换"？
//   2. 转换后位宽变不变？
//   3. 生成的 Verilog 里有没有多出逻辑？
//   4. 用户代码  c := (a + b).asUInt  (a、b 都是 SInt(8))
//      到底算出了什么？
// ============================================================================

// ---------------------------------------------------------------------------
// Part 1：纯类型转换，不产生任何组合逻辑
// ---------------------------------------------------------------------------
class CastNoLogic extends Component {
  val raw = in(Bits(8 bits))
  val asU = out(UInt(8 bits))
  val asS = out(SInt(8 bits))

  asU := raw.asUInt
  asS := raw.asSInt
}

// ---------------------------------------------------------------------------
// Part 2：用户代码复刻 —— SInt 加法后 asUInt
// ---------------------------------------------------------------------------
class UserSnippet extends Component {
  val a = in(SInt(8 bits))
  val b = in(SInt(8 bits))
  val c = out(UInt(8 bits))

  val sum = a + b          // SInt 运算
  c := sum.asUInt
}

// ---------------------------------------------------------------------------
// Part 3：对照组 —— SInt 转 UInt 的三种不同做法
// ---------------------------------------------------------------------------
class ThreeWays extends Component {
  // 用 Bits 承载原始位模式，避免仿真器在赋值时按目标类型的值域报错。
  val raw = in(Bits(8 bits))
  val u = in(UInt(8 bits))

  // 方式A：asUInt —— 同样的位，重新解释为无符号（位宽不变）
  val reinterpret = out(UInt(8 bits))
  reinterpret := raw.asUInt

  // 方式B：resize —— 改变位宽，SInt 用符号扩展
  val widened = out(SInt(9 bits))
  widened := raw.asSInt.resize(9)

  // 方式C：intoSInt —— UInt 侧专属，MSB 补一个 0，位宽 +1，数值不变
  val keepValue = out(SInt(9 bits))
  keepValue := u.intoSInt
}

// ---------------------------------------------------------------------------
// Part 8：导出 Verilog，用来看 asUInt/asSInt 到底有没有生成额外逻辑
// ---------------------------------------------------------------------------
object DumpVerilog extends App {
  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new CastNoLogic)
  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new UserSnippet)
  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new ThreeWays)
  println("Verilog 已导出到 output/verilog")
}

// ---------------------------------------------------------------------------
// Part 4：打印位宽（纯 Scala 侧，不需要仿真器）
// ---------------------------------------------------------------------------
object Widths extends App {
  class Probe extends Component {
    val a = in(SInt(8 bits))
    val b = in(SInt(8 bits))
    val u = in(UInt(8 bits))

    val sum        = a + b
    val sumExpand  = a +^ b
    val asU        = s_of(a).asUInt
    val uAsS       = u.asSInt
    val uIntoS     = u.intoSInt

    def s_of(x: SInt): SInt = x

    println("=== 位宽 ===")
    println("a + b        : " + sum.getWidth + " bits, 类型 " + sum.getClass.getSimpleName)
    println("a +^ b       : " + sumExpand.getWidth + " bits")
    println("a.asUInt     : " + asU.getWidth + " bits, 类型 " + asU.getClass.getSimpleName)
    println("u.asSInt     : " + uAsS.getWidth + " bits")
    println("u.intoSInt   : " + uIntoS.getWidth + " bits")
  }
  SpinalConfig(targetDirectory = "output/widths").generateVerilog(new Probe)
}

// ---------------------------------------------------------------------------
// Part 5：仿真 —— 逐个数值看 asUInt / asSInt 的实际效果
// ---------------------------------------------------------------------------
object CastSim extends App {
  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("CastNoLogic")
    .noOptimisation

  val compiled = simulator.compile(new CastNoLogic)
  compiled.doSim("CastSim") { dut =>
    println("=== 同一组位，两种解释 ===")
    for (raw <- Seq(0, 1, 7, 8, 127, 128, 200, 254, 255)) {
      dut.raw #= raw
      sleep(1)
      val u = dut.asU.toInt
      val s = dut.asS.toInt
      println(f"位模式 0x$raw%02X ($raw%3d)  ->  asUInt = $u%3d   asSInt = $s%4d")
    }
  }
}

// ---------------------------------------------------------------------------
// Part 6：仿真 —— 用户代码 (a + b).asUInt 的实际数值
// ---------------------------------------------------------------------------
object UserSnippetSim extends App {
  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("UserSnippet")
    .noOptimisation

  val compiled = simulator.compile(new UserSnippet)
  compiled.doSim("UserSnippetSim") { dut =>
    println("=== c := (a + b).asUInt   (a、b 都是 SInt(8)) ===")
    println(f"${"a"}%5s ${"b"}%5s | ${"SInt加法(有符号)"}%16s | ${"c (asUInt)"}%12s")
    val cases = Seq(
      (1, 2), (100, 100), (-1, 0), (-1, -1), (-128, -1), (127, 1)
    )
    for ((av, bv) <- cases) {
      dut.a #= av
      dut.b #= bv
      sleep(1)
      val c = dut.c.toInt
      val signedSum = av + bv
      println(f"$av%5d $bv%5d | $signedSum%16d | $c%12d")
    }
  }
}

// ---------------------------------------------------------------------------
// Part 7：三种转换方式对照
// ---------------------------------------------------------------------------
object ThreeWaysSim extends App {
  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("ThreeWays")
    .noOptimisation

  val compiled = simulator.compile(new ThreeWays)
  compiled.doSim("ThreeWaysSim") { dut =>
    println("=== asUInt / resize / intoSInt 对照 ===")
    for (v <- Seq(0, 1, 127, 128, 200, 255)) {
      dut.raw #= v
      dut.u #= v
      sleep(1)
      println(f"输入位模式 $v%3d  ->  raw.asUInt = ${dut.reinterpret.toInt}%3d   " +
        f"raw.asSInt.resize(9) = ${dut.widened.toInt}%5d   u.intoSInt = ${dut.keepValue.toInt}%5d")
    }
  }
}
