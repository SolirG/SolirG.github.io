package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import scala.util.Random
import spinal.core._
import spinal.core.sim._
import spada.common._
import spada.mpe.BFetcher

object BFetcherSim extends App {
  SimEnv.init()

  def packWord(col: Long, bf16Bits: Int): BigInt = {
    (BigInt(col & 0xffffffffL) << 32) | BigInt(bf16Bits & 0xffff)
  }

  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new DualPeekFifo(UInt(16 bits), depth = 4))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new BFetcher(depth = 4))
  println("[Verilog] 已生成 generated_verilog/DualPeekFifo.v 与 generated_verilog/BFetcher.v")

  // ==========================================================================
  // 验证一：单独测试 DualPeekFifo（手算逐拍核对 + 500 拍满载反压与 0/1/2 随机弹出）
  // ==========================================================================
  SimConfig.withVerilator.withWave.compile(new DualPeekFifo(UInt(16 bits), depth = 4)).doSim("wave") { dut =>
    dut.io.push.valid   #= false
    dut.io.push.payload #= 0
    dut.io.consumeCount #= 0
    dut.io.flush        #= false
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    val steps = Seq((true, 10, 0), (true, 20, 0), (true, 30, 1), (true, 40, 0), (false, 0, 2))
    for (((doPush, value, popCnt), idx) <- steps.zipWithIndex) {
      dut.io.push.valid   #= doPush
      dut.io.push.payload #= value
      dut.io.consumeCount #= popCnt
      dut.clockDomain.waitSampling()
      sleep(1)
      val mask = dut.io.candidates.mask.toInt
      val c0   = if ((mask & 1) != 0) dut.io.candidates.items(0).toInt else -1
      val c1   = if ((mask & 2) != 0) dut.io.candidates.items(1).toInt else -1
      println(f"[DualPeekFifo][step=$idx%d] occ=${dut.io.occupancy.toInt}%d mask=$mask%d c0=$c0%2d c1=$c1%2d")
    }

    dut.io.push.valid   #= false
    dut.io.consumeCount #= 0
    dut.io.flush        #= true
    dut.clockDomain.waitSampling()
    sleep(1)
    dut.io.flush #= false
    assert(dut.io.occupancy.toInt == 0 && dut.io.candidates.mask.toInt == 0, "flush 后队列必须立即清空")

    val rng      = new Random(20261104L)
    val refQueue = mutable.Queue.empty[Int]
    var nextVal  = 100
    for (_ <- 0 until 500) {
      val mask = dut.io.candidates.mask.toInt
      assert(dut.io.occupancy.toInt == refQueue.size, "队列存量 occupancy 与参考模型不符")
      if (refQueue.nonEmpty) assert((mask & 1) == 1 && dut.io.candidates.items(0).toInt == refQueue.head)
      else assert(mask == 0)
      if (refQueue.size >= 2) assert(mask == 3 && dut.io.candidates.items(1).toInt == refQueue(1))

      val maxPop   = scala.math.min(2, refQueue.size)
      val popCnt   = if (maxPop == 0) 0 else rng.nextInt(maxPop + 1)
      val wantPush = rng.nextDouble() < 0.7

      dut.io.consumeCount #= popCnt
      dut.io.push.valid   #= wantPush
      dut.io.push.payload #= nextVal
      dut.clockDomain.waitSampling()
      val pushReadyAtEdge = dut.io.push.ready.toBoolean
      assert(pushReadyAtEdge == (refQueue.size < 4), "push.ready 满载边界错误")
      sleep(1)

      for (_ <- 0 until popCnt) refQueue.dequeue()
      if (wantPush && pushReadyAtEdge) {
        refQueue.enqueue(nextVal)
        nextVal = (nextVal + 1) & 0xffff
      }
    }
    println("[DualPeekFifo] 通过手算序列核对与 500 拍随机满载反压 + 0/1/2 弹出验证")
  }
  SimEnv.exportWave("DualPeekFifo")

  // ==========================================================================
  // 验证二：测试 BFetcher（单字解包 + 随机访存延迟 + 空行 + 满缓冲反压 + 错误拦截）
  // ==========================================================================
  SimConfig.withVerilator.withWave.compile(new BFetcher(depth = 4)).doSim("wave") { dut =>
    dut.io.start.valid  #= false
    dut.io.cmd.ready    #= false
    dut.io.rsp.valid    #= false
    dut.io.rsp.data     #= 0
    dut.io.rsp.tag      #= 0
    dut.io.rsp.error    #= false
    dut.io.consumeCount #= 0
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    val rng       = new Random(42L)
    val wordMem   = mutable.Map.empty[Long, BigInt]
    val respDelay = mutable.Queue.empty[(Int, BigInt, Int, Boolean)]

    def runTaskAndVerify(
      row: Int,
      scalarABits: Int,
      bRow: Int,
      baseAddr: Long,
      entries: Seq[(Long, Int)],
      taskId: Int,
      stallCyclesAtStart: Int = 0
    ): Unit = {
      for (((col, bf16), idx) <- entries.zipWithIndex) {
        wordMem(baseAddr + idx) = packWord(col, bf16)
      }

      dut.io.start.valid    #= true
      dut.io.start.row      #= row
      dut.io.start.a        #= scalarABits
      dut.io.start.bRow     #= bRow
      dut.io.start.bAddress #= baseAddr
      dut.io.start.bLength  #= entries.length
      dut.io.start.task     #= taskId

      var started  = false
      var doneSeen = false
      val received = mutable.ArrayBuffer.empty[(Long, Int, Boolean)]
      var cycles   = 0

      while (!started || dut.io.busy.toBoolean || respDelay.nonEmpty) {
        dut.io.cmd.ready #= (rng.nextDouble() < 0.8)
        if (respDelay.nonEmpty && respDelay.head._1 == 0) {
          val (_, data, tag, err) = respDelay.head
          dut.io.rsp.valid #= true
          dut.io.rsp.data  #= data
          dut.io.rsp.tag   #= tag
          dut.io.rsp.error #= err
        } else {
          dut.io.rsp.valid #= false
        }

        val mask      = dut.io.candidates.mask.toInt
        val availCand = if (mask == 3) 2 else if (mask == 1) 1 else 0
        val popCnt    = if (!started || cycles < stallCyclesAtStart || availCand == 0) 0 else rng.nextInt(availCand + 1)
        dut.io.consumeCount #= popCnt

        dut.clockDomain.waitSampling()
        cycles += 1

        val startFire = dut.io.start.valid.toBoolean && dut.io.start.ready.toBoolean
        val cmdFire   = dut.io.cmd.valid.toBoolean && dut.io.cmd.ready.toBoolean
        val rspFire   = dut.io.rsp.valid.toBoolean && dut.io.rsp.ready.toBoolean

        for (i <- 0 until popCnt) {
          assert(dut.io.candidates.items(i).row.toLong == row && dut.io.candidates.items(i).task.toInt == taskId)
          assert(dut.io.scalarA.toInt == scalarABits, "scalarA 输出不匹配")
          received += ((
            dut.io.candidates.items(i).col.toLong,
            dut.io.candidates.items(i).value.toInt,
            dut.io.candidates.items(i).last.toBoolean
          ))
        }
        if (dut.io.done.valid.toBoolean) {
          assert(dut.io.done.payload.toInt == taskId, "done 脉冲 taskId 不匹配")
          doneSeen = true
        }

        if (rspFire) respDelay.dequeue()
        for (idx <- respDelay.indices) {
          val (w, d, t, e) = respDelay(idx)
          if (w > 0) respDelay(idx) = (w - 1, d, t, e)
        }
        if (cmdFire) {
          val cmdAddr = dut.io.cmd.address.toBigInt.toLong
          val cmdTag  = dut.io.cmd.tag.toInt
          respDelay.enqueue((1 + rng.nextInt(4), wordMem(cmdAddr), cmdTag, false))
        }

        sleep(1)
        if (startFire) {
          started = true
          dut.io.start.valid #= false
        }
      }

      dut.io.consumeCount #= 0
      assert(doneSeen && dut.io.completed.toBoolean && !dut.io.failed.toBoolean)
      assert(received.length == entries.length)
      for (i <- entries.indices) {
        val (expCol, expVal)          = entries(i)
        val (gotCol, gotVal, gotLast) = received(i)
        assert(gotCol == expCol && gotVal == expVal && gotLast == (i == entries.length - 1))
      }
      println(f"[BFetcher][task=$taskId%d] 成功读取并按 0/1/2 消费 ${entries.length}%2d 个非零元（耗时 $cycles%2d 拍）")
    }

    val row1 = Seq((1L, 0x3fc0), (2L, 0xc000), (5L, 0x4050), (8L, 0x3f00), (13L, 0xbf40))
    runTaskAndVerify(row = 3, scalarABits = 0x4000, bRow = 7, baseAddr = 0x1000L, entries = row1, taskId = 11)
    runTaskAndVerify(row = 4, scalarABits = 0x3f80, bRow = 8, baseAddr = 0x2000L, entries = Seq.empty, taskId = 12)
    val row3 = (0 until 12).map(i => ((i * 3 + 1).toLong, 0x3f80 + i))
    runTaskAndVerify(row = 6, scalarABits = 0xbf80, bRow = 9, baseAddr = 0x3000L, entries = row3, taskId = 13, stallCyclesAtStart = 25)

    // 内存错误拦截测试：注入 error = true，验证 failed 拉高且脏数据绝不进入队列
    dut.io.start.valid    #= true
    dut.io.start.row      #= 1
    dut.io.start.a        #= 0x3f80
    dut.io.start.bRow     #= 2
    dut.io.start.bAddress #= 0x4000L
    dut.io.start.bLength  #= 2
    dut.io.start.task     #= 99
    dut.io.cmd.ready      #= true
    dut.clockDomain.waitSampling()
    sleep(1)
    dut.io.start.valid #= false
    val badTag = dut.io.cmd.tag.toInt
    dut.clockDomain.waitSampling()
    sleep(1)
    dut.io.rsp.valid #= true
    dut.io.rsp.data  #= packWord(99L, 0x3fc0)
    dut.io.rsp.tag   #= badTag
    dut.io.rsp.error #= true
    dut.clockDomain.waitSampling()
    sleep(1)
    dut.io.rsp.valid #= false
    assert(dut.io.failed.toBoolean && dut.io.occupancy.toInt == 0, "错误响应必须拉高 failed 且不得污染队列")
    println("[BFetcher] 通过全部 4 组稀疏行读取、空行脉冲、满载反压与错误拦截验证")
  }
  SimEnv.exportWave("BFetcher")
}
