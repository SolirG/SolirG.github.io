package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import scala.util.Random
import spinal.core._
import spinal.core.sim._
import spada.ape._

object ApeSim extends App {
  SimEnv.init()                                                     // 注入 Verilator / MinGW 仿真工具链环境

  // ---------- 软件 BF16 FTZ + RNE 参考运算（与 Lab 01 Bf16Add(3) 逐比特对齐） ----------
  def bf16ToDoubleFtz(bits16: Int): Double = {
    val u16     = bits16 & 0xffff                                   // 截取低 16 位无符号编码
    val flushed = if ((u16 & 0x7f80) == 0) (u16 & 0x8000) else u16  // 指数全 0（次正规数）冲刷为带符号 0
    java.lang.Float.intBitsToFloat(flushed << 16).toDouble          // 左移 16 位扩成 FP32 再转 Double
  }

  def doubleToBf16Ftz(value: Double): Int = {
    if (java.lang.Double.isNaN(value)) return 0x7fc0                // NaN 统一规范化为 0x7fc0
    val raw64 = java.lang.Double.doubleToRawLongBits(value)         // 读取 IEEE-754 双精度 64 位原始比特
    val sign  = ((raw64 >>> 63) & 1L).toInt                         // 提取 1 位符号位
    val exp64 = ((raw64 >>> 52) & 0x7ffL).toInt                     // 提取 11 位双精度指数
    val frac  = raw64 & 0x000fffffffffffffL                         // 提取 52 位双精度尾数
    if (exp64 == 0x7ff) return (sign << 15) | 0x7f80                // 无穷大编码为带符号 Inf
    if (exp64 == 0)     return sign << 15                           // 零或次正规数 FTZ 为带符号 0
    val sig53     = (1L << 52) | frac                               // 补上隐藏位 1 形成 53 位有效尾数
    val retained8 = (sig53 >>> 45).toInt                            // 保留高 8 位（1 隐藏位 + 7 小数位）
    val guard     = ((sig53 >>> 44) & 1L) != 0L                     // 提取舍入保护位 Guard
    val sticky    = (sig53 & ((1L << 44) - 1L)) != 0L               // 其余低 44 位相或得粘滞位 Sticky
    val roundInc  = if (guard && (sticky || ((retained8 & 1) != 0))) 1 else 0 // RNE 最近偶数舍入进位
    val rounded9  = retained8 + roundInc                            // 尾数加舍入进位（可能产生第 9 位进位）
    val carry     = rounded9 >>> 8                                  // 检查尾数是否溢出进位
    val bf16Exp   = (exp64 - 1023 + 127) + carry                    // 重偏置为 BF16 8 位指数并加上进位
    val finalFrac = (if (carry == 1) (rounded9 >>> 1) else rounded9) & 0x7f // 规格化并截取 7 位小数
    if (bf16Exp <= 0)        sign << 15                             // 下溢 FTZ 为带符号 0
    else if (bf16Exp >= 255) (sign << 15) | 0x7f80                  // 上溢饱和为带符号 Inf
    else                     (sign << 15) | (bf16Exp << 7) | finalFrac // 拼装最终 16 位 BF16 编码
  }

  def bf16AddGolden(a16: Int, b16: Int): Int =                      // 单次 BF16 加法软件黄金参考
    doubleToBf16Ftz(bf16ToDoubleFtz(a16) + bf16ToDoubleFtz(b16))    // 转 Double 相加再按 FTZ+RNE 舍入回 BF16

  // ---------- 软件黄金归并模型：按 (col, streamIdx) 升序吐出并按序做 BF16 累加 ----------
  def goldenMerge(streams: Seq[Seq[(Long, Int)]]): Seq[(Long, Int, Boolean)] = {
    val tagged = streams.zipWithIndex.flatMap { case (seq, sid) =>  // 把 8 条流拍扁并给每项打上源路号 sid
      seq.map { case (col, bf16) => (col, sid, bf16) }              // 转成 (列号, 路号, BF16值) 三元组
    }.sortBy { case (col, sid, _) => (col, sid) }                   // 严格按 (列号, 路号) 升序，与比较树一致

    val merged = mutable.ArrayBuffer[(Long, Int)]()                 // 动态数组存放合并后的 (列号, 累加和)
    for ((col, _, bf16) <- tagged) {                                // 按硬件吐出顺序逐项遍历
      if (merged.nonEmpty && merged.last._1 == col) {               // 与上一项同列则按序做 BF16 累加
        val prev = merged.last._2                                   // 取出当前列已有累加和
        merged(merged.length - 1) = (col, bf16AddGolden(prev, bf16))// 原地更新累加和（舍入顺序与硬件一致）
      } else {
        merged += ((col, bf16))                                     // 新列直接追加到末尾
      }
    }
    merged.zipWithIndex.map { case ((col, bf16), idx) =>            // 给最终序列的最后一项打上 last = true
      (col, bf16, idx == merged.length - 1)                         // 返回 (列号, 合并值, 是否末项)
    }.toSeq                                                         // 转为不可变 Seq 返回
  }

  // ---------- 1. 生成三个 APE 核心单元的独立 Verilog 文件 ----------
  Files.createDirectories(Paths.get("generated_verilog"))           // 确保输出目录存在
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new ComparatorTree()) // 生成比较树 Verilog
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new Accumulator())    // 生成累加器 Verilog
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new Ape())            // 生成 APE 顶层 Verilog
  println("[Verilog] 已生成 generated_verilog/ComparatorTree.v、Accumulator.v 与 Ape.v")

  // ---------- 2. 验证一：ComparatorTree 8 路单体测试 ----------
  SimConfig.withVerilator.withWave.compile(new ComparatorTree(8, 32, 16)).doSim("wave") { dut =>
    dut.clockDomain.forkStimulus(10)                                // 启动周期为 10 的仿真时钟与复位
    dut.io.input.valid  #= false                                    // 初始拉低输入有效
    dut.io.output.ready #= true                                     // 初始拉高下游接收开关
    dut.clockDomain.waitSampling()                                  // 等待复位完成并稳定 1 拍

    // Case 1：仅 0,2,5,7 路有效 (0xa5=1010_0101)，路 2/5 同为最小 col=3，必选低路 2
    dut.io.input.valid #= true                                      // 置输入有效
    dut.io.input.mask  #= 0xa5                                      // 有效掩码：第 0, 2, 5, 7 路有效
    val cols1 = Seq(9, 0, 3, 0, 0, 3, 0, 6)                         // 空路 1/3/4/6 故意放 col=0 检验空路必输
    for (i <- 0 until 8) {                                          // 逐路灌入候选数据
      dut.io.input.items(i).task  #= 0                              // 任务号统一为 0
      dut.io.input.items(i).row   #= 0                              // 行号统一为 0
      dut.io.input.items(i).col   #= cols1(i)                       // 填入第 i 路列号
      dut.io.input.items(i).value #= 0x3f80 + i                     // 填入区分用数值
      dut.io.input.items(i).last  #= false                          // last 置 false
    }
    dut.clockDomain.waitSampling()                                  // 采样打入比较树
    dut.io.input.valid #= false                                     // 撤销输入有效
    while (!dut.io.output.valid.toBoolean) dut.clockDomain.waitSampling() // 等待出口寄存器有效
    assert(dut.io.output.winnerIndex.toInt == 2, s"平局应选路 2，实得 ${dut.io.output.winnerIndex.toInt}")
    assert(dut.io.output.element.col.toLong == 3L, s"胜出列号应为 3，实得 ${dut.io.output.element.col.toLong}")
    dut.clockDomain.waitSampling()                                  // 消费本拍结果

    // Case 2：第 4 路 (row=0, col=9) 必须胜过第 0 路 (row=1, col=1)
    dut.io.input.valid #= true                                      // 置输入有效
    dut.io.input.mask  #= 0xff                                      // 全 8 路有效
    for (i <- 0 until 8) {                                          // 逐路灌入数据检验 row 优先于 col
      dut.io.input.items(i).task  #= 0                              // 任务号统一为 0
      dut.io.input.items(i).row   #= (if (i == 4) 0 else 1)         // 仅第 4 路 row=0，其余 row=1
      dut.io.input.items(i).col   #= (if (i == 4) 9 else 1)         // 第 4 路 col=9 更大，但 row 更小应胜
      dut.io.input.items(i).value #= 0x4000                         // 数值 2.0
      dut.io.input.items(i).last  #= false                          // last 置 false
    }
    dut.clockDomain.waitSampling()                                  // 采样打入比较树
    dut.io.input.valid #= false                                     // 撤销输入有效
    while (!dut.io.output.valid.toBoolean) dut.clockDomain.waitSampling() // 等待出口有效
    assert(dut.io.output.winnerIndex.toInt == 4, s"row=0 应优先于 row=1，实得 ${dut.io.output.winnerIndex.toInt}")
    dut.clockDomain.waitSampling()                                  // 消费本拍结果

    // Case 3：全空输入 (mask=0)，即使下游暂停 (ready=false) 也必须吸收不死锁且无假输出
    dut.io.output.ready #= false                                    // 模拟下游反压暂停
    dut.io.input.valid  #= true                                     // 灌入 1 个全空候选包
    dut.io.input.mask   #= 0x00                                     // 全 8 路无效
    sleep(1)                                                        // 推进组合逻辑稳定
    assert(dut.io.input.ready.toBoolean, "全空候选时 input.ready 必须拉高防死锁")
    dut.clockDomain.waitSampling()                                  // 走过 1 拍
    dut.io.input.valid #= false                                     // 撤销输入有效
    dut.clockDomain.waitSampling()                                  // 再等 1 拍检查出口
    assert(!dut.io.output.valid.toBoolean, "全空候选绝不可产生虚假输出")
    println("[PASS] 验证一：ComparatorTree 空路跳过、平局选低路、行号优先与全空防死锁全部通过！")
  }
  SimEnv.exportWave("ComparatorTree")

  // ---------- 3. 验证二 / 三 / 四：完整 Ape 单个核心单元仿真 ----------
  SimConfig.withVerilator.withWave.compile(new Ape(8, 32, 16)).doSim("wave") { dut =>
    dut.clockDomain.forkStimulus(10)                                // 启动仿真时钟与复位
    val rng = new Random(20261122)                                  // 固定随机种子，确保测试 100% 可复现

    // 通用单轮驱动助手：支持每路独立发送间隔、动态报空以及下游随机反压
    def runApeRound(
      streams: Seq[Seq[(Long, Int)]],                               // 8 路输入序列（每路内部按 col 升序）
      staticEmptyMask: Int,                                         // 启动当拍即已知的静态空路掩码
      dynamicEmptyAtCycle: Map[Int, Int] = Map.empty,               // 动态报空表：路号 -> 延迟报空的拍数
      laneInterval: Seq[Int]             = Seq.fill(8)(1),          // 每路每隔多少拍才能送出 1 个元素
      randomReadyProb: Int               = 70,                      // 下游 output.ready 为 1 的概率（%）
      randomSendProb: Int                = 100                      // 上游每路满足冷却后实际发送的概率（%）
    ): Seq[(Long, Int, Boolean)] = {
      dut.io.start         #= false                                 // 拉低启动脉冲
      dut.io.inputComplete #= staticEmptyMask                       // 预置静态空路掩码
      dut.io.output.ready  #= true                                  // 初始拉高下游 ready
      for (i <- 0 until 8) dut.io.inputs(i).valid #= false          // 清空 8 路输入有效位
      dut.clockDomain.waitSampling()                                // 稳定 1 拍
      assert(dut.io.idle.toBoolean, "启动新一轮归并前 APE 必须回到 idle 状态")

      dut.io.start #= true                                          // 发 1 拍启动脉冲加载 staticEmptyMask
      dut.clockDomain.waitSampling()                                // 采样启动
      dut.io.start #= false                                         // 撤销启动脉冲

      val ptrs     = Array.fill(8)(0)                               // 记录 8 路各自已经发到第几个元素
      val cooldown = Array.tabulate(8)(i => laneInterval(i) - 1)    // 每路距离下次可发送的剩余冷却拍数
      val outList  = mutable.ArrayBuffer[(Long, Int, Boolean)]()    // 收集本轮 APE 吐出的全部结果
      var dynMask  = staticEmptyMask                                // 当前已生效的 inputComplete 掩码
      var cycles   = 0                                              // 仿真超时防护拍数计数器

      while (!dut.io.done.toBoolean && cycles < 1500) {             // 循环驱动直到 done 拉高或超时
        for ((lane, cyc) <- dynamicEmptyAtCycle if cycles >= cyc) { // 到约定拍数后置位对应动态空路掩码
          dynMask |= (1 << lane)                                    // 把第 lane 位置 1
        }
        dut.io.inputComplete #= dynMask                             // 更新动态/静态完成掩码引脚

        for (p <- 0 until 8) {                                      // 逐路决定本拍是否送出数据
          val hasMore      = ptrs(p) < streams(p).length            // 第 p 路是否还有未发送元素
          val readyByDelay = cooldown(p) <= 0                       // 第 p 路慢速冷却倒计时是否归零
          val sendNow      = hasMore && readyByDelay && (randomSendProb >= 100 || rng.nextInt(100) < randomSendProb)
          if (sendNow) {                                            // 满足发送条件则驱动第 p 路载荷
            val (col, bf16) = streams(p)(ptrs(p))                   // 取出当前元素 (列号, BF16)
            val isLast      = ptrs(p) == streams(p).length - 1      // 判断是否为第 p 路最后一个元素
            dut.io.inputs(p).valid #= true                          // 拉高第 p 路有效
            dut.io.inputs(p).row   #= 0                             // 行号置 0
            dut.io.inputs(p).task  #= 0                             // 任务号置 0
            dut.io.inputs(p).col   #= col                           // 写入列号
            dut.io.inputs(p).value #= bf16                          // 写入 16 位 BF16 数值
            dut.io.inputs(p).last  #= isLast                        // 写入是否末项标志
          } else {
            dut.io.inputs(p).valid #= false                         // 本拍不发送则拉低 valid
          }
        }
        dut.io.output.ready #= (rng.nextInt(100) < randomReadyProb) // 随机施加下游反压
        sleep(1)                                                    // 推进组合逻辑，读取本拍真实握手状态

        for (p <- 0 until 8) {                                      // 检查 8 路输入握手与冷却倒计时
          if (dut.io.inputs(p).valid.toBoolean && dut.io.inputs(p).ready.toBoolean) {
            ptrs(p)    += 1                                         // 成交则指针前移 1 格
            cooldown(p) = laneInterval(p) - 1                       // 重装该路慢速冷却倒计时
          } else if (cooldown(p) > 0) {
            cooldown(p) -= 1                                        // 仍在冷却中则倒计时减 1
          }
        }
        if (dut.io.output.valid.toBoolean && dut.io.output.ready.toBoolean) { // 若出口握手成交则记录输出
          outList += ((dut.io.output.col.toLong, dut.io.output.value.toInt, dut.io.output.last.toBoolean))
        }
        dut.clockDomain.waitSampling()                              // 推进 1 个时钟周期
        cycles += 1                                                 // 拍数计数器 +1
      }
      assert(dut.io.done.toBoolean, s"APE 归并超时 (cycles=$cycles)")
      for (i <- 0 until 8) dut.io.inputs(i).valid #= false          // 收尾清空输入有效
      dut.io.output.ready #= true                                   // 恢复下游 ready
      dut.clockDomain.waitSampling()                                // 等待 1 拍让 activeReg 清零回 idle
      outList.toSeq                                                 // 返回本轮采集的全部输出
    }

    // ---------- 验证二：3 路定向同列累加 + 随机反压（对应教程第 2.2 节手算表） ----------
    val directedStreams = Seq(
      Seq((2L, 0x3f80), (5L, 0x4040)),                              // 第 0 路: col=2(+1.0), col=5(+3.0)
      Seq((2L, 0x4000), (8L, 0x4080)),                              // 第 1 路: col=2(+2.0), col=8(+4.0)
      Seq((2L, 0x4090), (8L, 0xc000), (12L, 0x3fc0)),               // 第 2 路: col=2(+4.5), col=8(-2.0), col=12(+1.5)
      Seq.empty, Seq.empty, Seq.empty, Seq.empty, Seq.empty         // 第 3..7 路为空
    )
    val out2 = runApeRound(directedStreams, staticEmptyMask = 0xf8, randomReadyProb = 70) // 0xf8 标 3..7 路空
    val exp2 = Seq(                                                 // 预期最终输出序列
      (2L,  doubleToBf16Ftz(7.5), false),                           // col=2: 1.0+2.0+4.5 = +7.5
      (5L,  doubleToBf16Ftz(3.0), false),                           // col=5: +3.0
      (8L,  doubleToBf16Ftz(2.0), false),                           // col=8: 4.0-2.0 = +2.0
      (12L, doubleToBf16Ftz(1.5), true)                             // col=12: +1.5 (last=true)
    )
    assert(out2 == exp2, s"验证二输出不一致: got=$out2, exp=$exp2")
    println(s"[Ape][3路同列累加+反压] 输出 = ${out2.map(x => f"(c=${x._1},v=${bf16ToDoubleFtz(x._2)}%.1f,last=${x._3})").mkString(" ")}")
    println("[PASS] 验证二：3 路定向同列累加与随机反压测试通过！")

    // ---------- 验证三：极端快慢不均保序栅栏 + 动态报空 + 全空复用 ----------
    val unevenStreams = Seq(
      Seq((1L, 0x3f80), (4L, 0x4000)),                              // 第 0 路慢路: col=1(+1.0), col=4(+2.0)
      Seq((1L, 0x4040), (7L, 0x4080)),                              // 第 1 路快路: col=1(+3.0), col=7(+4.0)
      Seq.empty,                                                    // 第 2 路延迟到第 3 拍才动态报空
      Seq((4L, 0x3fc0), (9L, 0xc000)),                              // 第 3 路快路: col=4(+1.5), col=9(-2.0)
      Seq.empty, Seq.empty, Seq.empty, Seq.empty                    // 第 4..7 路静态为空
    )
    val out3 = runApeRound(
      unevenStreams,
      staticEmptyMask     = 0xf0,                                   // 0xf0 标第 4..7 路静态为空
      dynamicEmptyAtCycle = Map(2 -> 3),                            // 第 2 路在第 3 拍动态报空
      laneInterval        = Seq(6, 1, 1, 1, 1, 1, 1, 1),            // 第 0 路每 6 拍才出 1 项，其余瞬发
      randomReadyProb     = 80                                      // 80% 概率下游 ready
    )
    val exp3 = goldenMerge(unevenStreams)                           // 软件黄金模型计算预期结果
    assert(out3 == exp3, s"验证三慢路保序失败: got=$out3, exp=$exp3")
    println(s"[Ape][极端慢路保序+动态空路] 输出 = ${out3.map(x => f"(c=${x._1},v=${bf16ToDoubleFtz(x._2)}%.1f,last=${x._3})").mkString(" ")}")

    // 紧接着测试全 8 路皆空（0xff），验证无残留状态直接拉高 done 且零输出
    val outEmpty = runApeRound(Seq.fill(8)(Seq.empty), staticEmptyMask = 0xff, randomReadyProb = 100)
    assert(outEmpty.isEmpty, s"全空输入应输出空序列，实得 $outEmpty")
    println("[PASS] 验证三：极端快慢不均保序栅栏与全空零输出复用测试通过！")

    // ---------- 验证四：30 轮 8 路全开随机归并 + 随机送入间隔 + 随机反压 ----------
    val valPool = Seq(0x3f80, 0x4000, 0xc000, 0x3fc0, 0xbf80, 0x4040, 0x4080, 0x4090) // 随机 BF16 值池
    for (round <- 0 until 30) {                                     // 连续跑 30 轮随机压力测试
      var staticMask = 0                                            // 本轮静态空路掩码
      val randStreams = (0 until 8).map { p =>                      // 为 8 路各自生成随机升序流
        val len = rng.nextInt(6)                                    // 每路随机长度 0..5
        if (len == 0) {                                             // 长度为 0 则标静态空路
          staticMask |= (1 << p)                                    // 置位第 p 路空掩码
          Seq.empty[(Long, Int)]                                    // 返回空序列
        } else {
          val cols = mutable.SortedSet[Long]()                      // 有序去重集合保证单路列号严格升序
          while (cols.size < len) cols += rng.nextInt(16).toLong    // 随机抽取 len 个不重复列号（0..15）
          cols.toSeq.map(c => (c, valPool(rng.nextInt(valPool.length)))) // 配对随机 BF16 值
        }
      }
      val got = runApeRound(randStreams, staticEmptyMask = staticMask, randomReadyProb = 70, randomSendProb = 60)
      val exp = goldenMerge(randStreams)                            // 与软件黄金归并模型逐比特比对
      assert(got == exp, s"随机第 $round 轮不一致:\n got=$got\n exp=$exp")
    }
    println("[PASS] 验证四：30 轮 8 路全开随机延迟与随机反压压力测试全部逐比特通过！")
  }
  SimEnv.exportWave("Ape")
}
