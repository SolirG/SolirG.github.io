package lab

import spinal.core._
import spinal.core.sim._

// ============================================================================
// 专项实验：a = 1111_1111, b = 1111_1111 时
//          c := (a + b).asUInt   （a、b 声明为 SInt(8)）
//
// 目的：把中间位模式一步步摊开，看清楚
//   1. 加法器的输出位模式
//   2. 第 9 位（进位）去哪了
//   3. asUInt 之后读出来的数
//   4. 如果 a、b 声明成 UInt 会怎样（对照）
//   5. 如果想保住第 9 位（+^）会怎样
// ============================================================================

class AllOnes extends Component {
  val a = in(SInt(8 bits))
  val b = in(SInt(8 bits))

  val c = out(UInt(8 bits))   // 用户代码的输出

  // 观察用的额外端口（不改变主逻辑，只把中间结果引出来看）
  val sumBits = out(UInt(8 bits))      // 8 位加法结果（截断后）
  val sumWideU = out(UInt(9 bits))     // 9 位加法结果（保留进位），按无符号读
  val cWide = out(UInt(9 bits))        // 9 位结果再 asUInt

  val sum8 = a + b          // SInt 加法，8 位
  val sum9 = a +^ b         // SInt 加法，9 位（保留进位）

  c := sum8.asUInt
  sumBits := sum8.asUInt
  sumWideU := sum9.asUInt
  cWide := sum9.asUInt
}

// 对照组：a、b 声明成 UInt 时，同样的位模式
class AllOnesUInt extends Component {
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val c = out(UInt(8 bits))
  c := a + b
}

object AllOnesSim extends App {
  // 打印为 MSB 在左的二进制串
  def bin(v: BigInt, w: Int): String = {
    val s = v.toString(2)
    ("0" * (w - s.length)) + s
  }

  val simulator = SimConfig.withVerilator.withWave
    .workspacePath("output/sim/CastLab")
    .workspaceName("AllOnes")
    .noOptimisation

  val compiled = simulator.compile(new AllOnes)
  compiled.doSim("AllOnesSim") { dut =>
    // a、b 都是 SInt(8)，1111_1111 在补码里是 -1
    dut.a #= -1
    dut.b #= -1
    sleep(2)

    val sum8u = dut.sumBits.toInt        // 8 位结果的位模式（当无符号读）
    val sum9u = dut.sumWideU.toInt       // 9 位结果的位模式
    val c = dut.c.toInt

    println("=== a = 1111_1111, b = 1111_1111（SInt(8)，即 -1 + -1）===")
    println("a 的有符号值            = " + dut.a.toInt)
    println("b 的有符号值            = " + dut.b.toInt)
    println("8 位加法位模式 sumBits  = 0x" + f"$sum8u%02X" + " = " + sum8u + "  (" + bin(BigInt(sum8u), 8) + ")")
    println("8 位结果按有符号读       = " + (sum8u.toInt - 256))
    println("9 位加法位模式 sumWideU = 0x" + f"$sum9u%03X" + " = " + sum9u + "  (" + bin(BigInt(sum9u), 9) + ")")
    println("c = sum8.asUInt          = " + c + "   <-- 最终答案")
    println("cWide = sum9.asUInt      = " + dut.cWide.toInt)
    println()
    println("二进制对照：")
    println("  a          = 1111_1111   (= -1)")
    println("  b          = 1111_1111   (= -1)")
    println("  9 位和     = " + bin(BigInt(sum9u), 9) + "   (= -2，第 9 位是进位 1)")
    println("  8 位和     = " + bin(BigInt(sum8u), 8) + "   (第 9 位被丢掉)")
    println("  c (UInt)   = " + c)
  }

  val compiled2 = simulator.compile(new AllOnesUInt)
  compiled2.doSim("AllOnesUIntSim") { dut =>
    dut.a #= 255
    dut.b #= 255
    sleep(2)
    val cv = dut.c.toInt
    println()
    println("=== 对照：a、b 声明成 UInt(8)，同样的位模式 1111_1111 ===")
    println("  255 + 255 = 510 = 0x1FE，截断到 8 位 = 0x" + f"$cv%02X" + " = " + cv)
    println("  位模式 " + bin(BigInt(cv), 8) + " —— 和上面 SInt 版本的结果位模式一样")
  }
}
