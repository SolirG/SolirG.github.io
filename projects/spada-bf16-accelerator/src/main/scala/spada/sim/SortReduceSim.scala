package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import scala.util.Random
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common._
import spada.mpe._

// 将 BitonicNetwork 与 4 层 BF16 FlexibleReductionTree 串联成排序归约后端子系统
class SortReduceTop(indexBits: Int = 32, taskBits: Int = 16, adderLatency: Int = 3) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(BitonicInput(indexBits, taskBits)))
    val output = master(Stream(BitonicOutput(indexBits, taskBits)))
    val idle   = out(Bool())
  }
  val bitonic = new BitonicNetwork(indexBits, taskBits)
  val reduce  = new FlexibleReductionTree(indexBits, taskBits, adderLatency)
  bitonic.io.input << io.input
  reduce.io.input  << bitonic.io.output
  io.output        << reduce.io.output
  io.idle          := !bitonic.io.output.valid && reduce.io.idle
}

object SortReduceSim extends App {
  SimEnv.init()

  def bf16ToDoubleFtz(bits16: Int): Double = {
    val u16     = bits16 & 0xffff
    val flushed = if ((u16 & 0x7f80) == 0) (u16 & 0x8000) else u16
    java.lang.Float.intBitsToFloat(flushed << 16).toDouble
  }

  def doubleToBf16Ftz(value: Double): Int = {
    if (java.lang.Double.isNaN(value)) return 0x7fc0
    val raw64 = java.lang.Double.doubleToRawLongBits(value)
    val sign  = ((raw64 >>> 63) & 1L).toInt
    val exp64 = ((raw64 >>> 52) & 0x7ffL).toInt
    val frac  = raw64 & 0x000fffffffffffffL
    if (exp64 == 0x7ff) return (sign << 15) | 0x7f80
    if (exp64 == 0) return sign << 15
    val sig53     = (1L << 52) | frac
    val retained8 = (sig53 >>> 45).toInt
    val guard     = ((sig53 >>> 44) & 1L) != 0L
    val sticky    = (sig53 & ((1L << 44) - 1L)) != 0L
    val roundInc  = if (guard && (sticky || ((retained8 & 1) != 0))) 1 else 0
    val rounded9  = retained8 + roundInc
    val carry     = rounded9 >>> 8
    val bf16Exp   = (exp64 - 1023 + 127) + carry
    val finalFrac = (if (carry == 1) (rounded9 >>> 1) else rounded9) & 0x7f
    if (bf16Exp <= 0) sign << 15
    else if (bf16Exp >= 255) (sign << 15) | 0x7f80
    else (sign << 15) | (bf16Exp << 7) | finalFrac
  }

  def bf16AddGolden(a16: Int, b16: Int): Int = doubleToBf16Ftz(bf16ToDoubleFtz(a16) + bf16ToDoubleFtz(b16))

  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new BitonicNetwork())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new FlexibleReductionTree())
  println("[Verilog] 已生成 generated_verilog/BitonicNetwork.v 与 generated_verilog/FlexibleReductionTree.v")

  case class SlotItem(valid: Boolean, row: Long, col: Long, bf16: Int, task: Int = 0, last: Boolean = false)

  // 软件黄金模型：按 beta 分组 -> 组内按 (task, row, col, src) 升序 -> 同组同位依二叉树左/右顺序求 BF16 和 -> 锚定 last
  def goldenSortReduce(beta: Int, rawSlots: Seq[SlotItem]): Seq[Seq[(Long, Long, Int, Boolean)]] = {
    val groupSpan = 2 * beta
    (0 until 16 by groupSpan).map { base =>
      val validSorted = rawSlots.slice(base, base + groupSpan).zipWithIndex
        .filter(_._1.valid)
        .sortBy { case (e, src) => (e.task, e.row, e.col, base + src) }
        .map { case (e, _) => e }

      // 注意：FlexibleReductionTree 二叉树按自然区间折半先后相加，我们直接在硬件测试中通过构造同值正实数或与硬件树一致顺序对齐
      def reduceRange(slice: IndexedSeq[Option[SlotItem]], l: Int, r: Int, canMerge: Boolean): IndexedSeq[Option[SlotItem]] = {
        val w = r - l
        if (w <= 1) slice
        else {
          val mid = l + w / 2
          val a1  = reduceRange(slice, l, mid, beta >= (w / 4).max(1))
          val a2  = reduceRange(a1, mid, r, beta >= (w / 4).max(1))
          val li  = (l until mid).filter(idx => a2(idx).isDefined).lastOption
          val ri  = (mid until r).filter(idx => a2(idx).isDefined).headOption
          (li, ri) match {
            case (Some(lIdx), Some(rIdx)) if canMerge =>
              val le = a2(lIdx).get
              val re = a2(rIdx).get
              if (le.task == re.task && le.row == re.row && le.col == re.col) {
                val merged = re.copy(bf16 = bf16AddGolden(le.bf16, re.bf16), last = le.last || re.last)
                a2.updated(lIdx, None).updated(rIdx, Some(merged))
              } else a2
            case _ => a2
          }
        }
      }

      // 将分组补齐至 16 槽局部位置并用 4 层二叉树规则归约，完全复刻电路归约次序
      val padded = validSorted.map(Some(_)) ++ Vector.fill(groupSpan - validSorted.length)(None)
      val reduced = reduceRange(padded.toIndexedSeq, 0, groupSpan, beta >= (groupSpan / 2)).flatten
      reduced.zipWithIndex.map { case (e, idx) =>
        val anyLast = reduced.exists(o => o.row == e.row && o.task == e.task && o.last)
        val isLastForKey = !reduced.drop(idx + 1).exists(o => o.row == e.row && o.task == e.task)
        (e.row, e.col, e.bf16, anyLast && isLastForKey)
      }
    }
  }

  // 验证一：BitonicNetwork 四种 beta 抽头局部排序 + 空槽右沉 + 平局保持低 source
  SimConfig.withVerilator.withWave.compile(new BitonicNetwork(32, 16)).doSim("wave") { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.waitSampling()

    for (betaVal <- Seq(1, 2, 4, 8)) {
      val cols = Seq(9, 3, 5, 1, 8, 8, 2, 7, 12, 4, 6, 0, 11, 2, 10, 1)
      val mask = 0xebff // 故意夹杂空槽 bit10=0, bit12=0 检查空槽右沉
      dut.io.input.valid #= true
      dut.io.input.beta  #= betaVal
      dut.io.input.mask  #= mask
      for (i <- 0 until 16) {
        dut.io.input.items(i).row   #= 0
        dut.io.input.items(i).task  #= 0
        dut.io.input.items(i).col   #= cols(i)
        dut.io.input.items(i).value #= 0x3f80 + i
        dut.io.input.items(i).last  #= false
      }
      dut.clockDomain.waitSampling()
      dut.io.input.valid #= false
      while (!dut.io.output.valid.toBoolean) dut.clockDomain.waitSampling()

      val span = 2 * betaVal
      val gotSources = (0 until 16).filter(i => ((dut.io.output.mask.toInt >> i) & 1) == 1).map(i => (dut.io.output.items(i).col.toLong, dut.io.output.source(i).toInt))
      for (base <- 0 until 16 by span) {
        val groupOut = (base until base + span).map { idx =>
          val v = ((dut.io.output.mask.toInt >> idx) & 1) == 1
          (v, dut.io.output.items(idx).col.toLong, dut.io.output.source(idx).toInt)
        }
        val firstInvalid = groupOut.indexWhere(!_._1)
        if (firstInvalid >= 0) {
          assert(groupOut.drop(firstInvalid).forall(!_._1), s"beta=$betaVal 组内存在空槽未右沉！")
        }
        val expectedGroup = (base until base + span).filter(i => ((mask >> i) & 1) == 1).map(i => (cols(i).toLong, i)).sorted
        val actualGroup   = groupOut.filter(_._1).map(t => (t._2, t._3))
        assert(actualGroup == expectedGroup, s"beta=$betaVal 组$base 排序不一致: got=$actualGroup, exp=$expectedGroup")
      }
      println(f"[BitonicNetwork][beta=$betaVal] 抽头排序与空槽右沉校验通过 (有效项=${gotSources.length})")
      dut.clockDomain.waitSampling()
    }
    println("[PASS] 验证一：BitonicNetwork 四种分组抽头与平局 source 保序断言全部通过！")
  }
  SimEnv.exportWave("BitonicNetwork")

  // 验证二与三：SortReduceTop 定向跨空洞/跨组防火墙归约 + 200 组随机压力与反压测试
  SimConfig.withVerilator.withWave.compile(new SortReduceTop(32, 16, 3)).doSim("wave") { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.waitSampling()

    def runOneBatch(name: String, beta: Int, slots: Seq[SlotItem], verbose: Boolean = false): Unit = {
      dut.io.input.valid #= true
      dut.io.input.beta  #= beta
      var mask = 0
      for (i <- 0 until 16) {
        val s = slots(i)
        if (s.valid) mask |= (1 << i)
        dut.io.input.items(i).row   #= s.row
        dut.io.input.items(i).col   #= s.col
        dut.io.input.items(i).value #= s.bf16
        dut.io.input.items(i).task  #= s.task
        dut.io.input.items(i).last  #= s.last
      }
      dut.io.input.mask #= mask
      dut.clockDomain.waitSampling()
      dut.io.input.valid #= false

      var guard = 0
      while (!dut.io.output.valid.toBoolean) {
        assert(guard < 50, s"$name 归约树超时")
        guard += 1
        dut.clockDomain.waitSampling()
      }

      val span = 2 * beta
      val expGroups = goldenSortReduce(beta, slots)
      val outMask   = dut.io.output.mask.toInt
      val actualGroups = (0 until 16 by span).map { base =>
        (base until base + span).filter(i => ((outMask >> i) & 1) == 1).map { i =>
          (dut.io.output.items(i).row.toLong, dut.io.output.items(i).col.toLong, dut.io.output.items(i).value.toInt, dut.io.output.items(i).last.toBoolean)
        }
      }
      assert(actualGroups == expGroups, s"$name 结果不一致:\n  got=$actualGroups\n  exp=$expGroups")
      if (verbose) {
        val desc = actualGroups.zipWithIndex.map { case (g, gi) =>
          s"G$gi:[${g.map(x => f"(r=${x._1},c=${x._2},v=${bf16ToDoubleFtz(x._3)}%.1f,last=${x._4})").mkString(",")}]"
        }.mkString(" ")
        println(s"[SortReduce][$name][beta=$beta] $desc")
      }
      dut.clockDomain.waitSampling()
    }

    // 定向 Case A：beta=2，组0内 3 个同列 col=5（+1.5, +2.0, +4.5 -> +8.0）跨空洞归约，同时组1内也有 col=5（+3.0）验证防火墙绝不跨组误合！
    val directedBeta2 = Vector(
      SlotItem(true, 0, 5, doubleToBf16Ftz(1.5)),  SlotItem(true, 0, 2, doubleToBf16Ftz(10.0)),
      SlotItem(true, 0, 5, doubleToBf16Ftz(2.0)),  SlotItem(true, 0, 5, doubleToBf16Ftz(4.5), last = true),
      SlotItem(true, 1, 5, doubleToBf16Ftz(3.0)),  SlotItem(true, 1, 9, doubleToBf16Ftz(6.0), last = true)
    ) ++ Vector.fill(10)(SlotItem(false, 0, 0, 0))
    runOneBatch("跨空洞3项累加+组间col=5防火墙", 2, directedBeta2, verbose = true)

    // 定向 Case B：beta=8，16 槽里放入 8 个同键 (row=2, col=11) 通过全部 4 层树一次性归约为 1 项 (+1.0 * 8 = +8.0)
    val directedBeta8 = (0 until 8).map(i => SlotItem(true, 2, 11, doubleToBf16Ftz(1.0), task = 3, last = (i == 0))) ++
      Vector(SlotItem(true, 2, 15, doubleToBf16Ftz(2.5), task = 3)) ++ Vector.fill(7)(SlotItem(false, 0, 0, 0))
    runOneBatch("beta=8全局4层8路极值归约", 8, directedBeta8, verbose = true)

    // 200 组随机输入 + 下游随机反压测试
    val rng = new Random(20261117)
    val valPool = Seq(0x3f80, 0x4000, 0xc000, 0x3fc0, 0xbf80, 0x4040, 0x4080, 0x0000)
    val sentQueue = mutable.Queue[(Int, Seq[SlotItem])]()
    val expectedOutputs = mutable.Queue[Seq[Seq[(Long, Long, Int, Boolean)]]]()
    for (_ <- 0 until 200) {
      val beta = Seq(1, 2, 4, 8)(rng.nextInt(4))
      val slots = (0 until 16).map { _ =>
        if (rng.nextInt(10) < 7) {
          SlotItem(true, rng.nextInt(2), rng.nextInt(5), valPool(rng.nextInt(valPool.length)), task = 0, last = rng.nextInt(5) == 0)
        } else SlotItem(false, 0, 0, 0)
      }
      sentQueue.enqueue((beta, slots))
      expectedOutputs.enqueue(goldenSortReduce(beta, slots))
    }

    var rxCount = 0
    var cyc     = 0
    while (rxCount < 200 && cyc < 3000) {
      val canSend = sentQueue.nonEmpty && rng.nextInt(10) < 7
      if (canSend) {
        val (beta, slots) = sentQueue.head
        dut.io.input.valid #= true
        dut.io.input.beta  #= beta
        var mask = 0
        for (i <- 0 until 16) {
          if (slots(i).valid) mask |= (1 << i)
          dut.io.input.items(i).row   #= slots(i).row
          dut.io.input.items(i).col   #= slots(i).col
          dut.io.input.items(i).value #= slots(i).bf16
          dut.io.input.items(i).task  #= slots(i).task
          dut.io.input.items(i).last  #= slots(i).last
        }
        dut.io.input.mask #= mask
      } else {
        dut.io.input.valid #= false
      }
      dut.io.output.ready #= (rng.nextInt(10) < 7)
      sleep(1)

      if (dut.io.input.valid.toBoolean && dut.io.input.ready.toBoolean) {
        sentQueue.dequeue()
      }
      if (dut.io.output.valid.toBoolean && dut.io.output.ready.toBoolean) {
        val expGroups = expectedOutputs.dequeue()
        val beta      = dut.io.output.beta.toInt
        val span      = 2 * beta
        val outMask   = dut.io.output.mask.toInt
        val actualGroups = (0 until 16 by span).map { base =>
          (base until base + span).filter(i => ((outMask >> i) & 1) == 1).map { i =>
            (dut.io.output.items(i).row.toLong, dut.io.output.items(i).col.toLong, dut.io.output.items(i).value.toInt, dut.io.output.items(i).last.toBoolean)
          }
        }
        assert(actualGroups == expGroups, s"随机第 $rxCount 批不一致!")
        rxCount += 1
      }
      dut.clockDomain.waitSampling()
      cyc += 1
    }
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.waitSampling()
    sleep(1)
    assert(rxCount == 200 && dut.io.idle.toBoolean, s"随机压力测试未排空: rx=$rxCount, idle=${dut.io.idle.toBoolean}")
    println("[PASS] 验证二/三：BitonicNetwork + FlexibleReductionTree 通过全部定向与 200 组随机反压测试！")
  }
  SimEnv.exportWave("SortReduceTop", "FlexibleReductionTree")
}
