package lab

import spinal.core._
import spinal.core.sim._

// ============================================================================
// 实验：a(7) 返回什么？when 需要什么？a(7) == 1 行不行？
//
// 三种写法分别编译，看谁过谁不过：
//   写法A：when(a(7))          ← a(7) 是 Bool，直接用
//   写法B：when(a(7) == 1)     ← 用户原来的写法
//   写法C：when(a(7) === B(1)) ← 硬件相等
// ============================================================================

class SignProbe extends Component {
  val a = in(SInt(8 bits))

  // 把 a(7) 引出来当端口，直接看它是什么类型、怎么接
  val signBit = out(Bool())
  signBit := a(7)
}

// ============================================================================
// 注意：写法B（when(a(7) == 1)）放在另一个文件 ScalaEqFails.scala 里，
// 它编译不过，是故意的。这里只放能编译的版本。
// ============================================================================

// 写法B 的变体：演示 a(7) == 1 在 Scala 层求值出什么
// 关键点：a(7) 是硬件 Bool；Bool 没有重载 Scala 的 ==（Data 只定义了 === 和 =/=）
// 所以 a(7) == 1 落到 Scala 原生 Any.==，比的是"是不是同一个对象"，
// 结果是编译期就定下来的常量，跟 a 的取值毫无关系。
class TryScalaBoolEq extends Component {
  val a = in(SInt(8 bits))
  val y = out(Bool())
  val signObj = a(7)              // spinal.core.Bool
  signObj.simPublic()             // 让仿真能读到这个内部信号
  val scalaResult: Boolean = (signObj == 1)   // Scala 原生 ==，编译期求值
  println("[Scala层] signObj 的类 = " + signObj.getClass.getName)
  println("[Scala层] (signObj == 1)  = " + scalaResult + "   <- 编译期常量")
  println("[Scala层] (signObj == True) = " + (signObj == True))
  when(True) {
    y := Bool(scalaResult)
  } otherwise {
    y := False
  }
}

// 演示 "硬件" 的相等：=== 才是真比较
class TryHardwareEq2 extends Component {
  val a = in(SInt(8 bits))
  val y = out(Bool())
  // a(7) === True 是硬件比较；a(7) == 1 是 Scala 比较
  y := a(7) === True
}

// 写法A：标准写法
class TryPlain extends Component {
  val a = in(SInt(8 bits))
  val y = out(UInt(8 bits))
  when(a(7)) {
    y := 1
  } otherwise {
    y := 0
  }
}

// 写法C：硬件相等（Bool === Bool）
class TryHardwareEq extends Component {
  val a = in(SInt(8 bits))
  val y = out(UInt(8 bits))
  when(a(7) === True) {
    y := 1
  } otherwise {
    y := 0
  }
}

object SignProbeSim extends App {
  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("SignProbe")
    .noOptimisation

  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new SignProbe)
  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new TryPlain)
  SpinalConfig(targetDirectory = "output/verilog").generateVerilog(new TryHardwareEq)

  val compiled = simulator.compile(new SignProbe)
  compiled.doSim("SignProbeSim") { dut =>
    println("=== a(7) 到底是什么 ===")
    for (v <- Seq(0, 1, -1, 127, -128)) {
      dut.a #= v
      sleep(1)
      println("a = " + v + "  ->  a(7) = " + dut.signBit.toBoolean)
    }
  }
}

object TryPlainSim extends App {
  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("TryPlain")
    .noOptimisation

  val compiled = simulator.compile(new TryPlain)
  compiled.doSim("TryPlainSim") { dut =>
    println("=== when(a(7)) 是否正确识别负数 ===")
    for (v <- Seq(0, 1, -1, 127, -128)) {
      dut.a #= v
      sleep(1)
      println("a = " + v + "  ->  y = " + dut.y.toInt)
    }
  }

  println()
  println("=== Scala 层 vs 硬件层 的 == ===")
  simulator.compile(new TryScalaBoolEq).doSim("ScalaEq") { dut =>
    dut.a #= -1
    sleep(1)
    println("a = -1 时硬件 a(7) = " + dut.y.toBoolean + "  (y 由编译期常量驱动)")
  }
  simulator.compile(new TryHardwareEq2).doSim("HwEq") { dut =>
    dut.a #= -1
    sleep(1)
    println("a = -1 时 a(7) === True = " + dut.y.toBoolean + "  (y 由硬件比较驱动)")
  }
}
