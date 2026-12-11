package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import scala.util.Random
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common._
import spada.mpe._

// ============================================================================
// TwoLaneFrontEnd：将 2 × BFetcher + 1 × PairSortArray + 2 × MultiplyLane 串成双通道前端
// 作用：在进入 Verilator 全闭环仿真时，检验长短行算力借用、consumeCount 弹出计数及 scalarA 配对
// ============================================================================
class TwoLaneFrontEnd(fetchDepth: Int = 4, mulLatency: Int = 3, indexBits: Int = 32, taskBits: Int = 16)
    extends Component {
  val io = new Bundle {
    val start        = Vec(slave(Stream(LaneTask(indexBits, taskBits))), 2)
    val allowSharing = in(Bool())
    val cmd          = Vec(master(Stream(MemoryRequest(16, indexBits))), 2)
    val rsp          = Vec(slave(Stream(MemoryResponse(16))), 2)
    val results      = Vec(master(Stream(SparseElement(indexBits, taskBits))), 2)
    val busy         = out(Bool())
  }

  val fetchers       = Array.fill(2)(new BFetcher(fetchDepth, indexBits, taskBits))
  val selector       = new PairSortArray(indexBits, taskBits)
  val lanes          = Array.fill(2)(new MultiplyLane(mulLatency, indexBits, taskBits))
  val pairPendingReg = RegInit(False) // 锁存已进选择器但尚未完整派发给两条乘法通道的在途批次

  for (i <- 0 until 2) {
    fetchers(i).io.start        << io.start(i)
    io.cmd(i)                   << fetchers(i).io.cmd
    fetchers(i).io.rsp          << io.rsp(i)
    io.results(i)               << lanes(i).io.output
    fetchers(i).io.consumeCount := 0
  }

  // 高 2 位放右通道，低 2 位放左通道，对应槽位 0,1 属左、槽位 2,3 属右
  val candMask    = fetchers(1).io.candidates.mask ## fetchers(0).io.candidates.mask
  val leftReady   = fetchers(0).io.candidates.mask(1) || fetchers(0).io.completed
  val rightReady  = fetchers(1).io.candidates.mask(1) || fetchers(1).io.completed
  val canDispatch = !pairPendingReg && candMask.orR && (!io.allowSharing || (leftReady && rightReady))

  selector.io.input.valid                := canDispatch
  selector.io.input.payload.mask         := candMask
  selector.io.input.payload.allowSharing := io.allowSharing
  for (j <- 0 until 2) {
    selector.io.input.payload.items(j)     := fetchers(0).io.candidates.items(j)
    selector.io.input.payload.items(j + 2) := fetchers(1).io.candidates.items(j)
  }
  when(selector.io.input.fire) { pairPendingReg := True }

  val outSel     = selector.io.output.payload
  val lane0Ready = !outSel.mask(0) || lanes(0).io.input.ready
  val lane1Ready = !outSel.mask(1) || lanes(1).io.input.ready
  selector.io.output.ready := pairPendingReg && lane0Ready && lane1Ready

  for (j <- 0 until 2) {
    val peerReady = if (j == 0) lane1Ready else lane0Ready
    lanes(j).io.input.valid           := pairPendingReg && selector.io.output.valid && outSel.mask(j) && peerReady
    lanes(j).io.input.payload.element := outSel.items(j)
    // 根据来源槽号 source(j) 精确挑选匹配左路（<2）还是右路（>=2）的 scalarA 标量
    lanes(j).io.input.payload.scalarA := Mux(outSel.source(j) < 2, fetchers(0).io.scalarA, fetchers(1).io.scalarA)
  }

  when(selector.io.output.fire) {
    fetchers(0).io.consumeCount := (outSel.mask(0) && (outSel.source(0) < 2)).asUInt.resize(2) +
      (outSel.mask(1) && (outSel.source(1) < 2)).asUInt.resize(2)
    fetchers(1).io.consumeCount := (outSel.mask(0) && (outSel.source(0) >= 2)).asUInt.resize(2) +
      (outSel.mask(1) && (outSel.source(1) >= 2)).asUInt.resize(2)
    pairPendingReg := False
  }

  io.busy := fetchers.map(_.io.busy).reduce(_ || _) || pairPendingReg ||
    selector.io.output.valid || lanes.map(_.io.busy).reduce(_ || _)
}

object PairMultiplySim extends App {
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

  def packWord(col: Long, bf16Bits: Int): BigInt = (BigInt(col & 0xffffffffL) << 32) | BigInt(bf16Bits & 0xffff)
  def bf16MulGolden(a16: Int, b16: Int): Int     = doubleToBf16Ftz(bf16ToDoubleFtz(a16) * bf16ToDoubleFtz(b16))

  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new PairSortArray())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new MultiplyLane())
  println("[Verilog] 已生成 generated_verilog/PairSortArray.v 与 generated_verilog/MultiplyLane.v")

  // 验证一：PairSortArray（共享 4 选 2、同列平局、共享单有效项边界、跨行退回独立模式、反压停顿保持稳定）
  SimConfig.withVerilator.withWave.compile(new PairSortArray()).doSim("wave") { dut =>
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    def testCase(name: String, allow: Boolean, cfg: Seq[(Int, Int, Int, Int)]): Unit = {
      dut.io.input.valid                #= true
      dut.io.input.payload.allowSharing #= allow
      dut.io.input.payload.mask         #= cfg.zipWithIndex.map { case ((v, _, _, _), idx) => v << idx }.sum
      for (((_, row, col, task), i) <- cfg.zipWithIndex) {
        dut.io.input.payload.items(i).row   #= row
        dut.io.input.payload.items(i).col   #= col
        dut.io.input.payload.items(i).value #= 0x3f80 + i
        dut.io.input.payload.items(i).task  #= task
        dut.io.input.payload.items(i).last  #= false
      }
      dut.clockDomain.waitSampling()
      sleep(1)
      dut.io.input.valid #= false
      val p = dut.io.output.payload
      println(f"[PairSortArray][$name] shared=${p.shared.toBoolean}%-5s mask=${p.mask.toInt}%d src=(${p.source(0).toInt},${p.source(1).toInt}) col=(${p.items(0).col.toLong},${p.items(1).col.toLong})")
    }

    testCase("共享4选2", allow = true, Seq((1, 3, 1, 7), (1, 3, 2, 7), (1, 3, 5, 7), (1, 3, 8, 7)))
    assert(dut.io.output.payload.shared.toBoolean && dut.io.output.payload.source(0).toInt == 0 && dut.io.output.payload.source(1).toInt == 1)

    testCase("同列平局", allow = true, Seq((1, 3, 4, 7), (1, 3, 7, 7), (1, 3, 4, 7), (1, 3, 9, 7)))
    assert(dut.io.output.payload.source(0).toInt == 0 && dut.io.output.payload.source(1).toInt == 2, "同列平局必须保留编号更小槽位")

    // 回归验证第 60 行：共享模式下全组仅剩槽 2 有效时，mask 必须为 0b01（第 1 路置 False）
    testCase("共享单有效项", allow = true, Seq((0, 3, 99, 7), (0, 3, 99, 7), (1, 3, 5, 7), (0, 3, 99, 7)))
    assert(
      dut.io.output.payload.shared.toBoolean &&
      dut.io.output.payload.mask.toInt == 1 &&
      dut.io.output.payload.source(0).toInt == 2 &&
      dut.io.output.payload.items(0).col.toLong == 5,
      "共享模式下仅 1 项有效时，输出 mask(1) 必须保持 False"
    )

    testCase("跨行退回独立", allow = true, Seq((1, 3, 1, 7), (1, 3, 2, 7), (1, 4, 5, 7), (1, 4, 8, 7)))
    assert(!dut.io.output.payload.shared.toBoolean && dut.io.output.payload.source(0).toInt == 0 && dut.io.output.payload.source(1).toInt == 2)

    dut.io.output.ready              #= false
    dut.io.input.valid               #= true
    dut.io.input.payload.items(0).col #= 99
    for (_ <- 0 until 3) {
      dut.clockDomain.waitSampling()
      sleep(1)
      assert(dut.io.output.valid.toBoolean && dut.io.output.payload.items(0).col.toLong == 1 && dut.io.output.payload.source(1).toInt == 2, "反压期间输出不得跳变")
    }
    dut.io.output.ready #= true
    dut.io.input.valid  #= false
    dut.clockDomain.waitSampling()
    println("[PairSortArray] 全部 5 组定向规则与反压保持断言通过")
  }
  SimEnv.exportWave("PairSortArray")

  // 验证二：MultiplyLane（300 拍随机反压下的 BF16 乘积与元数据零错位）
  SimConfig.withVerilator.withWave.compile(new MultiplyLane(latency = 3)).doSim("wave") { dut =>
    val rng = new Random(20261117L)
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    val vecs = Seq((0x4000, 0xbfc0), (0x0000, 0x7f80), (0x8000, 0x4060), (0x7f7f, 0x4000), (0x0080, 0x3f00)) ++
      Vector.fill(295)((rng.nextInt(0x10000), rng.nextInt(0x10000)))
    val expQ = mutable.Queue.empty[(Int, Int, Int, Boolean, Int)]
    var sent, recv = 0

    while (recv < vecs.length) {
      dut.io.output.ready #= (rng.nextInt(4) != 0)
      dut.io.input.valid  #= (sent < vecs.length)
      if (sent < vecs.length) {
        val (a16, b16) = vecs(sent)
        dut.io.input.payload.scalarA       #= a16
        dut.io.input.payload.element.row   #= sent + 10
        dut.io.input.payload.element.col   #= sent * 2 + 1
        dut.io.input.payload.element.value #= b16
        dut.io.input.payload.element.task  #= (sent & 0x1f)
        dut.io.input.payload.element.last  #= (sent == vecs.length - 1)
      }
      dut.clockDomain.waitSampling()
      if (dut.io.input.valid.toBoolean && dut.io.input.ready.toBoolean) {
        val (a16, b16) = vecs(sent)
        expQ.enqueue((sent + 10, sent * 2 + 1, sent & 0x1f, sent == vecs.length - 1, bf16MulGolden(a16, b16)))
        sent += 1
      }
      if (dut.io.output.valid.toBoolean && dut.io.output.ready.toBoolean) {
        val (r, c, t, l, v) = expQ.dequeue()
        val p = dut.io.output.payload
        assert(p.row.toLong == r && p.col.toLong == c && p.task.toInt == t && p.last.toBoolean == l && (p.value.toInt & 0xffff) == v)
        recv += 1
      }
      sleep(1)
    }
    dut.io.input.valid #= false
    dut.clockDomain.waitSampling()
    sleep(1)
    assert(!dut.io.busy.toBoolean, "排空后 MultiplyLane.busy 必须拉低")
    println(f"[MultiplyLane] 通过 $recv%d 组随机反压测试，乘积编码与元数据 100%% 对齐")
  }
  SimEnv.exportWave("MultiplyLane")

  // 验证三：双通道协同前端 TwoLaneFrontEnd 闭环联调（长短行 4+1 奇数项算力借用 + scalarA 精确配对）
  SimConfig.withVerilator.withWave.compile(new TwoLaneFrontEnd()).doSim("wave") { dut =>
    val rng     = new Random(99L)
    val wordMem = mutable.Map.empty[Long, BigInt]
    val respQ   = Array.fill(2)(mutable.Queue.empty[(Int, BigInt, Int)])

    val leftEntries  = Seq((1L, 0x3fc0), (2L, 0xc000), (3L, 0x3f00), (9L, 0x4040)) // +2.0 * (1.5, -2.0, 0.5, 3.0)
    val rightEntries = Seq((6L, 0x4000))                                           // -1.5 * (2.0) -> 总数 5 项触发单有效收尾
    for (((c, v), i) <- leftEntries.zipWithIndex) wordMem(0x1000L + i) = packWord(c, v)
    for (((c, v), i) <- rightEntries.zipWithIndex) wordMem(0x2000L + i) = packWord(c, v)

    dut.io.allowSharing #= true
    for (k <- 0 until 2) {
      dut.io.start(k).valid   #= false
      dut.io.cmd(k).ready     #= false
      dut.io.rsp(k).valid     #= false
      dut.io.results(k).ready #= false
    }
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    val specs = Seq((0x4000, 0x1000L, leftEntries.length), (0xbfc0, 0x2000L, rightEntries.length))
    for (k <- 0 until 2) {
      val s = dut.io.start(k).payload
      dut.io.start(k).valid #= true
      s.row #= 3; s.a #= specs(k)._1; s.bRow #= 5 + k; s.bAddress #= specs(k)._2; s.bLength #= specs(k)._3; s.task #= 7
    }
    val outLog  = Array.fill(2)(mutable.ArrayBuffer.empty[(Long, Int)])
    var started = false
    var cycles  = 0

    while (!started || dut.io.busy.toBoolean || respQ.exists(_.nonEmpty)) {
      for (k <- 0 until 2) {
        dut.io.cmd(k).ready     #= (rng.nextDouble() < 0.85)
        dut.io.results(k).ready #= (rng.nextDouble() < 0.75)
        if (respQ(k).nonEmpty && respQ(k).head._1 == 0) {
          dut.io.rsp(k).valid         #= true
          dut.io.rsp(k).payload.data  #= respQ(k).head._2
          dut.io.rsp(k).payload.tag   #= respQ(k).head._3
          dut.io.rsp(k).payload.error #= false
        } else {
          dut.io.rsp(k).valid #= false
        }
      }
      dut.clockDomain.waitSampling()
      cycles += 1
      for (k <- 0 until 2) {
        if (dut.io.rsp(k).valid.toBoolean && dut.io.rsp(k).ready.toBoolean) respQ(k).dequeue()
        for (i <- respQ(k).indices) if (respQ(k)(i)._1 > 0) respQ(k)(i) = (respQ(k)(i)._1 - 1, respQ(k)(i)._2, respQ(k)(i)._3)
        if (dut.io.cmd(k).valid.toBoolean && dut.io.cmd(k).ready.toBoolean) {
          respQ(k).enqueue((1 + rng.nextInt(3), wordMem(dut.io.cmd(k).payload.address.toBigInt.toLong), dut.io.cmd(k).payload.tag.toInt))
        }
        if (dut.io.results(k).valid.toBoolean && dut.io.results(k).ready.toBoolean) {
          outLog(k) += ((dut.io.results(k).payload.col.toLong, dut.io.results(k).payload.value.toInt & 0xffff))
        }
      }
      sleep(1)
      if (!started) { started = true; for (k <- 0 until 2) dut.io.start(k).valid #= false }
    }

    for (k <- 0 until 2) {
      val cols = outLog(k).map(_._1)
      assert(cols == cols.sorted, s"通道 $k 输出列号未按升序排列: $cols")
      println(f"[TwoLaneFrontEnd][lane=$k%d] 输出列与乘积 = ${outLog(k).map { case (c, v) => f"(col=$c, val=0x$v%04X/${bf16ToDoubleFtz(v)}%.2f)" }.mkString(" ")}")
    }
    assert(outLog(1).length >= 2, s"右侧空余乘法通道必须借用到左通道元素，实际仅输出 ${outLog(1).length} 项")
    val totalCount = outLog(0).length + outLog(1).length
    assert(totalCount == leftEntries.length + rightEntries.length, s"总输出元素数必须等于 5，实际为 $totalCount")
    val gotAll = (outLog(0) ++ outLog(1)).toMap
    val expAll = (leftEntries.map { case (c, b) => c -> bf16MulGolden(0x4000, b) } ++
                  rightEntries.map { case (c, b) => c -> bf16MulGolden(0xbfc0, b) }).toMap
    assert(gotAll == expAll, s"协同联调乘积结果不匹配: got=$gotAll exp=$expAll")
    println(f"[TwoLaneFrontEnd] 通过长短行 4+1 奇数收尾协同借用联调（共耗时 $cycles%d 拍，乘积与 scalarA 100%% 正确）")
  }
  SimEnv.exportWave("TwoLaneFrontEnd")
}
