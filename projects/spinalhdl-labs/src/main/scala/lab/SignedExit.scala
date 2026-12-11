package lab

import spinal.core._
import spinal.core.sim._

// ============================================================================
// 专项实验 B：出口声明成 SInt 时
//
//   val c = out(SInt(8 bits))
//   c := a + b
//
// 与上一版（c 声明成 UInt + .asUInt）对比：
//   1. c 的位模式一样吗？
//   2. c 读出来是多少？
//   3. 下游拿 c 做比较，结果一样吗？   ← 这是真正的差别
// ============================================================================

class SignedExit extends Component {
  val a = in(SInt(8 bits))
  val b = in(SInt(8 bits))

  val c = out(SInt(8 bits))       // ← 出口声明成 SInt
  c := a + b                     // ← 转换都省了

  // 下游比较：c < 0
  val cIsNegative = out(Bool())
  cIsNegative := c < 0

  // 顺便把位模式也引出来
  val cBits = out(UInt(8 bits))
  cBits := c.asUInt
}

// 对照组：出口声明成 UInt（上一版）
class UnsignedExit extends Component {
  val a = in(SInt(8 bits))
  val b = in(SInt(8 bits))

  val c = out(UInt(8 bits))
  c := (a + b).asUInt

  val cIsNegative = out(Bool())
  cIsNegative := c < 0

  val cBits = out(UInt(8 bits))
  cBits := c
}

object SignedExitSim extends App {
  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("SignedExit")
    .noOptimisation

  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new SignedExit)
  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new UnsignedExit)

  val compiled = simulator.compile(new SignedExit)
  compiled.doSim("SignedExitSim") { dut =>
    dut.a #= -1
    dut.b #= -1
    sleep(2)
    println("=== 出口声明成 SInt(8)：c := a + b，a = b = 1111_1111 ===")
    println("c 的位模式        = 0x" + f"${dut.cBits.toInt}%02X" + " = " + dut.cBits.toInt)
    println("c 按有符号读       = " + dut.c.toInt)
    println("c < 0             = " + dut.cIsNegative.toBoolean)
    println()
    println("=== 对照：出口声明成 UInt(8)：c := (a + b).asUInt ===")
  }

  val compiled2 = simulator.compile(new UnsignedExit)
  compiled2.doSim("UnsignedExitSim") { dut =>
    dut.a #= -1
    dut.b #= -1
    sleep(2)
    println("c 的位模式        = 0x" + f"${dut.cBits.toInt}%02X" + " = " + dut.cBits.toInt)
    println("c 按无符号读       = " + dut.c.toInt)
    println("c < 0             = " + dut.cIsNegative.toBoolean + "   <== 永远 false")
  }
}

// 把两组的完整对照表跑出来
object BothExitsSim extends App {
  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("BothExits")
    .noOptimisation

  val cases: Seq[(Int, Int)] = Seq(
    (-1, -1), (-1, 0), (1, 2), (100, 100), (127, 1), (-128, -1), (-128, -128), (127, 127)
  )

  // 两个模块分别编译、分别仿真，顺序执行（嵌套 doSim 不可靠）
  case class Row(av: Int, bv: Int, sv: Int, sNeg: Boolean, uv: Int, uNeg: Boolean, sb: Int, ub: Int)

  var signedRows = Seq.empty[Row]
  simulator.compile(new SignedExit).doSim("SignedPass") { dut =>
    signedRows = cases.map { case (av, bv) =>
      dut.a #= av; dut.b #= bv
      sleep(1)
      Row(av, bv, dut.c.toInt, dut.cIsNegative.toBoolean, 0, false, dut.cBits.toInt, 0)
    }
  }

  var unsignedRows = Seq.empty[Row]
  simulator.compile(new UnsignedExit).doSim("UnsignedPass") { dut =>
    unsignedRows = cases.map { case (av, bv) =>
      dut.a #= av; dut.b #= bv
      sleep(1)
      Row(av, bv, 0, false, dut.c.toInt, dut.cIsNegative.toBoolean, 0, dut.cBits.toInt)
    }
  }

  println("a       b     | SInt出口: c值   c<0 | UInt出口: c值   c<0 | 位模式相同")
  println("-" * 72)
  for ((s, u) <- signedRows.zip(unsignedRows)) {
    println(f"${s.av}%6d ${s.bv}%6d | ${s.sv}%10d ${s.sNeg}%6s | " +
      f"${u.uv}%10d ${u.uNeg}%6s | ${if (s.sb == u.ub) "是" else "否"}")
  }
}
