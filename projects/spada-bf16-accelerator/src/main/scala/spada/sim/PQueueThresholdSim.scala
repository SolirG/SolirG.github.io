package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common._
import spada.mpe._

// 将 2 颗环形 PQueue 与 1 颗 GroupThreshold 连成同组（beta = 2）门控弹出验证子系统
class TwoPQueueGroupTop(depth: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Component {
  val io = new Bundle {
    val start            = in(Bool())
    val producerComplete = in(Bits(2 bits))
    val push             = Vec(slave(Stream(SparseElement(indexBits, taskBits))), 2)
    val pop              = Vec(master(Stream(PQueueBatch(indexBits, taskBits))), 2)
    val threshold        = out(UInt((indexBits + 1) bits))
    val thresholdKnown   = out(Bool())
    val occupancy        = Vec(out(UInt(log2Up(depth + 1) bits)), 2)
  }

  val queues = Array.fill(2)(new PQueue(depth, indexBits, taskBits))
  val gt     = new GroupThreshold(lanes = 8, indexBits = indexBits)

  gt.io.beta := 2
  val plusInfinity = U(BigInt(1) << indexBits, (indexBits + 1) bits)
  for (i <- 2 until 8) {
    gt.io.laneKnown(i) := True
    gt.io.laneBound(i) := plusInfinity
  }

  for (i <- 0 until 2) {
    queues(i).io.start            := io.start
    queues(i).io.producerComplete := io.producerComplete(i)
    queues(i).io.push             << io.push(i)
    io.pop(i)                     << queues(i).io.pop
    io.occupancy(i)               := queues(i).io.occupancy
    gt.io.laneKnown(i)            := queues(i).io.boundKnown
    gt.io.laneBound(i)            := queues(i).io.bound
    queues(i).io.thresholdKnown   := gt.io.thresholdKnown(i)
    queues(i).io.threshold        := gt.io.threshold(i)
  }
  io.threshold      := gt.io.threshold(0)
  io.thresholdKnown := gt.io.thresholdKnown(0)
}

object PQueueThresholdSim extends App {
  SimEnv.init()

  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new GroupThreshold())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new PQueue())
  println("[Verilog] 已生成 generated_verilog/GroupThreshold.v 与 generated_verilog/PQueue.v")

  // 验证一：GroupThreshold 对 beta = 1, 2, 4, 8 四种窗口宽度与局部未就绪掩码的精确裁决
  SimConfig.withVerilator.withWave.compile(new GroupThreshold(8, 32)).doSim("wave") { dut =>
    val bounds = Seq(9L, 8L, 15L, 12L, 20L, 5L, 7L, 11L)
    for (i <- 0 until 8) dut.io.laneBound(i) #= bounds(i)

    def checkBeta(betaVal: Int, knownMask: Int, expKnown: Int, expThresh: Seq[Long]): Unit = {
      dut.io.beta      #= betaVal
      dut.io.laneKnown #= knownMask
      sleep(10)
      assert(dut.io.legalBeta.toBoolean, s"beta=$betaVal 应合法")
      assert(dut.io.thresholdKnown.toInt == expKnown, s"thresholdKnown=${dut.io.thresholdKnown.toInt} != $expKnown")
      for (i <- 0 until 8 if ((expKnown >> i) & 1) == 1) {
        val got = dut.io.threshold(i).toBigInt.toLong
        assert(got == expThresh(i), s"beta=$betaVal lane=$i threshold=$got != ${expThresh(i)}")
      }
      println(f"[GroupThreshold][beta=$betaVal] knownMask=0x$knownMask%02X -> thKnow=0x${dut.io.thresholdKnown.toInt}%02X th=(${expThresh.mkString(",")})")
    }

    checkBeta(1, 0xff, 0xff, Seq(9, 8, 15, 12, 20, 5, 7, 11))
    checkBeta(2, 0xff, 0xff, Seq(8, 8, 12, 12, 5, 5, 7, 7))
    checkBeta(4, 0xff, 0xff, Seq(8, 8, 8, 8, 5, 5, 5, 5))
    checkBeta(8, 0xff, 0xff, Seq.fill(8)(5L))
    checkBeta(2, 0xfd, 0xfc, Seq(0, 0, 12, 12, 5, 5, 7, 7)) // lane1 未知仅封锁第 0 组，其余 3 组不受阻！
    println("[PASS] 验证一：GroupThreshold 全部 4 种窗口分组与组间隔离门控断言通过！")
  }
  SimEnv.exportWave("GroupThreshold")

  // 验证二：单 PQueue 环形指针越界回绕（6 -> 7 -> 0 -> 1）与反压锁存稳定性
  SimConfig.withVerilator.withWave.compile(new PQueue(8, 32, 16)).doSim("wave") { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.start            #= false
    dut.io.producerComplete #= false
    dut.io.push.valid       #= false
    dut.io.thresholdKnown   #= false
    dut.io.threshold        #= 0
    dut.io.pop.ready        #= true
    dut.clockDomain.waitSampling()

    dut.io.start #= true
    dut.clockDomain.waitSampling()
    dut.io.start #= false

    val sentCols = mutable.ArrayBuffer[Long]()
    val gotCols  = mutable.ArrayBuffer[Long]()

    // 连续推入 12 个元素（超过 depth=8 触发 rdPtr/wrPtr 越过 7 回绕到 0..3），其间故意加反压测试 heldReg
    for (idx <- 0 until 12) {
      val col = (idx + 1) * 2L
      dut.io.push.valid         #= true
      dut.io.push.payload.row   #= 3
      dut.io.push.payload.col   #= col
      dut.io.push.payload.value #= 0x3f80 + idx
      dut.io.push.payload.task  #= 1
      dut.io.push.payload.last  #= (idx == 11)
      // 在存量 >= 3 时拉高大阈值允许弹出，但第 7 拍故意拉低 pop.ready 测试反压锁定
      val stallNow = (idx == 7)
      dut.io.thresholdKnown #= true
      dut.io.threshold      #= 100L
      dut.io.pop.ready      #= !stallNow
      sleep(1)

      while (!dut.io.push.ready.toBoolean) {
        if (dut.io.pop.valid.toBoolean && dut.io.pop.ready.toBoolean) {
          val m = dut.io.pop.mask.toInt
          if ((m & 1) != 0) gotCols += dut.io.pop.items(0).col.toLong
          if ((m & 2) != 0) gotCols += dut.io.pop.items(1).col.toLong
        }
        dut.clockDomain.waitSampling()
        sleep(1)
      }
      if (dut.io.pop.valid.toBoolean && dut.io.pop.ready.toBoolean) {
        val m = dut.io.pop.mask.toInt
        if ((m & 1) != 0) gotCols += dut.io.pop.items(0).col.toLong
        if ((m & 2) != 0) gotCols += dut.io.pop.items(1).col.toLong
      }
      sentCols += col
      dut.clockDomain.waitSampling()
      dut.io.push.valid #= false
      sleep(1)
    }

    // 生产结束，触发 +∞（2^32）放行最后不足 3 项的队尾元素
    dut.io.producerComplete #= true
    dut.io.pop.ready        #= true
    dut.io.threshold        #= (BigInt(1) << 32)
    sleep(1)
    var cycles = 0
    while (gotCols.length < 12 && cycles < 40) {
      if (dut.io.pop.valid.toBoolean && dut.io.pop.ready.toBoolean) {
        val m = dut.io.pop.mask.toInt
        if ((m & 1) != 0) gotCols += dut.io.pop.items(0).col.toLong
        if ((m & 2) != 0) gotCols += dut.io.pop.items(1).col.toLong
      }
      dut.clockDomain.waitSampling()
      sleep(1)
      cycles += 1
    }
    assert(gotCols == sentCols, s"环形回绕前后列号序列不匹配: got=$gotCols, expected=$sentCols")
    println(s"[PQueue][环形指针回绕] 顺序入队并反压回绕共 12 项: ${gotCols.mkString(",")} (occupancy=${dut.io.occupancy.toInt})")
    println("[PASS] 验证二：PQueue 环形读写指针回绕与反压锁存稳定性断言通过！")
  }
  SimEnv.exportWave("PQueue")

  // 验证三：双 PQueue 同组门控弹出——停顿等待慢通道、并强制同列 col=5 在同一拍齐发
  SimConfig.withVerilator.withWave.compile(new TwoPQueueGroupTop(8, 32, 16)).doSim("wave") { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.start            #= false
    dut.io.producerComplete #= 0
    for (i <- 0 until 2) {
      dut.io.push(i).valid #= false
      dut.io.pop(i).ready  #= true
    }
    dut.clockDomain.waitSampling()

    dut.io.start #= true
    dut.clockDomain.waitSampling()
    dut.io.start #= false

    def pushOne(lane: Int, col: Long): Unit = {
      dut.io.push(lane).valid         #= true
      dut.io.push(lane).payload.row   #= 0
      dut.io.push(lane).payload.col   #= col
      dut.io.push(lane).payload.value #= 0x3f80
      dut.io.push(lane).payload.task  #= 0
      dut.io.push(lane).payload.last  #= false
    }

    // 通道 0 先推进 1, 5, 9（此时通道 1 尚无数据，boundKnown=0 应阻止通道 0 抢跑！）
    for (c <- Seq(1L, 5L, 9L)) {
      pushOne(0, c)
      dut.clockDomain.waitSampling()
    }
    dut.io.push(0).valid #= false
    dut.clockDomain.waitSampling()
    assert(!dut.io.thresholdKnown.toBoolean && !dut.io.pop(0).valid.toBoolean, "通道 1 未给边界前，通道 0 不得抢先弹出！")
    println("[TwoPQueue][门控停等] 通道 0 已有 [1,5,9]，但因通道 1 边界未知，thresholdKnown=false 安全拦截未弹出")

    // 通道 1 到达 col=3：此时通道 0 bound=slots(2)=9，通道 1 bound=tail=3 -> threshold = min(9,3) = 3！
    // 只有严格小于 3 的 col=1 能弹出，同为 5 的通道 0 必须留待 col=5 到齐！
    pushOne(1, 3L)
    dut.clockDomain.waitSampling()
    dut.io.push(1).valid #= false
    sleep(1)
    val popCycle1 = (0 until 2).map { i =>
      if (dut.io.pop(i).valid.toBoolean) (0 until 2).filter(s => ((dut.io.pop(i).mask.toInt >> s) & 1) == 1).map(s => dut.io.pop(i).items(s).col.toLong) else Seq.empty
    }
    assert(dut.io.threshold.toBigInt.toLong == 3L && popCycle1(0) == Seq(1L) && popCycle1(1).isEmpty)
    println(s"[TwoPQueue][门槛=3] 仅弹出 col=1；通道0的 col=5 因 5<3 为假被准确留住，等待通道1后续小列")
    dut.clockDomain.waitSampling()

    // 通道 1 到达 col=5：此时通道 0 bound=tail=9，通道 1 bound=tail=5 -> threshold = 5！
    // 通道 1 弹出 col=3（3 < 5），而双路的 col=5 因 5 < 5 为假全被截住，绝不提前放走任一侧！
    pushOne(1, 5L)
    dut.clockDomain.waitSampling()
    dut.io.push(1).valid #= false
    sleep(1)
    def peekPopCols(i: Int): Seq[Long] =
      if (dut.io.pop(i).valid.toBoolean) (0 until 2).filter(s => ((dut.io.pop(i).mask.toInt >> s) & 1) == 1).map(s => dut.io.pop(i).items(s).col.toLong) else Seq.empty
    assert(dut.io.threshold.toBigInt.toLong == 5L && peekPopCols(0).isEmpty && peekPopCols(1) == Seq(3L))
    println(s"[TwoPQueue][门槛=5] 仅 Lane1 弹出 col=3；双路 col=5 因 5<5 为假被同期拦截，强制齐步等待")
    dut.clockDomain.waitSampling()

    // 双通道均宣告完工 -> threshold 升至 +∞（2^32），两条队列里的 col=5 在同一拍齐发入排序树！
    dut.io.producerComplete #= 3
    dut.clockDomain.waitSampling()
    sleep(1)
    assert(dut.io.threshold.toBigInt == (BigInt(1) << 32))
    val sameCycleCols = (0 until 2).map(peekPopCols)
    assert(sameCycleCols(0) == Seq(5L, 9L) && sameCycleCols(1) == Seq(5L))
    println(s"[TwoPQueue][同列汇聚同拍齐发] threshold=+Inf，Lane0 弹出 ${sameCycleCols(0).mkString(",")}，Lane1 弹出 ${sameCycleCols(1).mkString(",")}（双路 col=5 同拍汇聚！）")
    println("[PASS] 验证三：Algorithm 2 跨拍保序与同列同拍汇聚断言全部通过！")
  }
  SimEnv.exportWave("TwoPQueueGroupTop")
}