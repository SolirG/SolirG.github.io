package spada.sim                                                               // 所属包：SPADA 仿真验证包

import java.nio.file.{Files, Paths, StandardCopyOption}                         // 导入文件系统目录创建与波形拷贝工具
import scala.collection.mutable                                                 // 导入可变队列用于暂存期望输出
import scala.util.Random                                                        // 导入随机数生成器用于压力测试
import spinal.core._                                                            // 导入 SpinalHDL 核心类型与 Verilog 生成器
import spinal.core.sim._                                                        // 导入 SpinalSim / Verilator 仿真接口
import spinal.lib._                                                             // 导入 spinal.lib.Stream（避免误用 Scala 标准库 Stream）
import spada.arithmetic._                                                       // 导入待测的 BF16 加法器与乘法器模块

object Bf16ArithmeticSim extends App {                                          // BF16 三级流水算术单元生成与仿真入口
  SimEnv.init()                                                                 // 自动配置本地便携 JDK、Verilator 与无空格工作区

  def bf16ToDoubleFtz(bits16: Int): Double = {                                  // 软件参考：将 16 位 BF16 按输入 FTZ 规则解码为 Double
    val u16     = bits16 & 0xffff                                               // 截取低 16 位无符号编码
    val flushed = if ((u16 & 0x7f80) == 0) (u16 & 0x8000) else u16              // 若 8 位指数全 0 则保留符号位并将尾数清零
    java.lang.Float.intBitsToFloat(flushed << 16).toDouble                      // 左移 16 位还原为精确 FP32 位模式再转 Double
  }                                                                             // 结束 bf16ToDoubleFtz

  def doubleToBf16Ftz(value: Double): Int = {                                   // 软件参考：将 Double 按 RNE 舍入与输出 FTZ 编码回 BF16
    if (java.lang.Double.isNaN(value)) return 0x7fc0                            // NaN 统一编码为标准静默 NaN（0x7FC0）
    val raw64 = java.lang.Double.doubleToRawLongBits(value)                     // 提取 IEEE-754 双精度原始 64 位整数表示
    val sign  = ((raw64 >>> 63) & 1L).toInt                                     // 提取最高位符号位（0 或 1）
    val exp64 = ((raw64 >>> 52) & 0x7ffL).toInt                                 // 提取 11 位双精度偏置指数（bias = 1023）
    val frac  = raw64 & 0x000fffffffffffffL                                     // 提取低 52 位双精度小数位
    if (exp64 == 0x7ff) return (sign << 15) | 0x7f80                            // 双精度无穷大直接映射为 BF16 的 ±Inf
    if (exp64 == 0) return sign << 15                                           // 双精度零或极小次正规数直接映射为带符号零

    val sig53     = (1L << 52) | frac                                           // 补齐隐含整数位 1，得到完整 53 位有效尾数
    val retained8 = (sig53 >>> 45).toInt                                        // 截取高 8 位作为 BF16 候选有效尾数
    val guard     = ((sig53 >>> 44) & 1L) != 0L                                 // 第 44 位对应 BF16 的保护位 G
    val sticky    = (sig53 & ((1L << 44) - 1L)) != 0L                           // 低 44 位或归约对应 R | S 综合粘滞标志
    val roundInc  = if (guard && (sticky || ((retained8 & 1) != 0))) 1 else 0   // RNE 舍入判据：过半或奇尾数恰半时加 1
    val rounded9  = retained8 + roundInc                                        // 执行尾数舍入加 1
    val carry     = rounded9 >>> 8                                              // 检查第 8 位是否产生尾数满溢进位
    val bf16Exp   = (exp64 - 1023 + 127) + carry                                // 换算回 BF16 偏置指数并叠加进位修正
    val finalFrac = (if (carry == 1) (rounded9 >>> 1) else rounded9) & 0x7f     // 提取规格化后的 7 位 BF16 小数位
    if (bf16Exp <= 0) sign << 15                                                // 输出 FTZ：偏置指数 <= 0 一律冲刷为带符号零
    else if (bf16Exp >= 255) (sign << 15) | 0x7f80                              // 偏置指数 >= 255 饱和为 ±Inf
    else (sign << 15) | (bf16Exp << 7) | finalFrac                              // 正常拼装 1 位符号 + 8 位指数 + 7 位小数
  }                                                                             // 结束 doubleToBf16Ftz

  def f2bf16(value: Float): Int = doubleToBf16Ftz(value.toDouble)               // 辅助函数：将浮点字面量转为 16 位 BF16 编码

  val verilogDir = Paths.get("generated_verilog")                               // 指定 Verilog 输出目录路径
  val waveDir    = Paths.get("waveforms")                                       // 指定工程内全量 VCD 波形输出目录路径
  Files.createDirectories(verilogDir)                                           // 若 Verilog 目录不存在则自动创建
  Files.createDirectories(waveDir)                                              // 若波形目录不存在则自动创建
  SpinalConfig(targetDirectory = verilogDir.toString).generateVerilog(new Bf16Add(latency = 3)) // 生成三级流水加法器 Verilog
  SpinalConfig(targetDirectory = verilogDir.toString).generateVerilog(new Bf16Mul(latency = 3)) // 生成三级流水乘法器 Verilog
  println("[Verilog] 已生成 generated_verilog/Bf16Add.v 与 generated_verilog/Bf16Mul.v") // 打印 RTL 生成完成提示

  val addDirected = Seq(                                                        // 构造加法器定向边界测试集
    (f2bf16(3.25f), f2bf16(-4.0f)),                                             // 手算示例：(+3.25) + (-4.0) = -0.75 (0xBF40)
    (0x3f7f, 0x3c84),                                                           // 同号进位右移粘滞位边界：期望进位为 0x3F82
    (f2bf16(1.0f), f2bf16(-Math.scalb(1.0f, -9))),                              // 异号退位 1 位后恰落半点向偶数进位：期望 0x3F80
    (0x0001, 0x3f80),                                                           // 输入 FTZ：正次正规数 + 1.0 = 1.0
    (0x00c0, 0x8080),                                                           // 输出 FTZ：最小正规数相减落入次正规区冲刷为 +0.0
    (0x80c0, 0x0080),                                                           // 输出 FTZ：负向抵消落入次正规区冲刷为 -0.0 (0x8000)
    (0x8000, 0x8000),                                                           // 负零加负零保持 -0.0 (0x8000)
    (0x8000, 0x0000),                                                           // 负零加正零按 RNE 规则得 +0.0 (0x0000)
    (0x7f7f, 0x7f7f),                                                           // 最大正规数相加触发上溢为 +Inf (0x7F80)
    (0x7f80, 0x3f80),                                                           // +Inf + 1.0 触发 specialInf 保持 +Inf (0x7F80)
    (0x7f80, 0xff80),                                                           // +Inf + (-Inf) 触发非法运算得 NaN (0x7FC0)
    (0x7fc0, 0x3f80)                                                            // NaN 传播测试
  )                                                                             // 结束加法定向用例

  val mulDirected = Seq(                                                        // 构造乘法器定向边界测试集
    (f2bf16(-1.75f), f2bf16(1.5f)),                                             // 手算示例：(-1.75) * (+1.5) = -2.625 (0xC028)
    (0x1ffe, 0x2001),                                                           // 舍入前指数为 0 但 RNE 进位跨入最小正规数 0x0080
    (0x7f80, f2bf16(2.0f)),                                                     // +Inf * 2.0 触发 specialInf 保持 +Inf (0x7F80)
    (0x0001, 0x7f80),                                                           // 输入 FTZ 后次正规变 +0.0，再乘 +Inf 得 NaN (0x7FC0)
    (0x8000, f2bf16(3.5f)),                                                     // (-0.0) * (+3.5) 保持负零符号得 -0.0 (0x8000)
    (0x7f7f, f2bf16(2.0f)),                                                     // 最大正规数乘 2 触发上溢得 +Inf (0x7F80)
    (0x0080, f2bf16(0.5f)),                                                     // 最小正规数乘 0.5 触发输出 FTZ 得 +0.0 (0x0000)
    (0x8080, f2bf16(0.5f))                                                      // 负最小正规数乘 0.5 触发输出 FTZ 得 -0.0 (0x8000)
  )                                                                             // 结束乘法定向用例

  val rng        = new Random(20261103)                                         // 固定随机种子保证每次回归结果完全可复现
  val randomVecs = Vector.fill(1000)((rng.nextInt(0x10000), rng.nextInt(0x10000))) // 随机生成 1000 组任意 16 位模式对

  def verifyPipeline[T <: Component](                                           // 通用带反压三级流水线 RTL 验证函数（导出全信号 VCD）
    name: String,                                                               // 算术单元名称（用于日志输出与波形文件命名）
    dutGen: => T,                                                               // 待测硬件模块构造器
    ioAccess: T => (Stream[Bf16Operands], Stream[Bits]),                        // 提取模块 input 与 output 端口的函数
    vectors: Seq[(Int, Int)],                                                   // 待测操作数向量序列
    goldenFn: (Double, Double) => Double                                        // 软件双精度参考运算函数
  ): Unit = {                                                                   // 无返回值，不一致时直接触发 assert 失败
    SimConfig.withWave.compile(dutGen).doSim("wave") { dut =>                   // 开启全信号 VCD 波形录制并启动 Verilator 周期精确仿真
      val (inPort, outPort) = ioAccess(dut)                                     // 取得待测模块的输入流与输出流端口引用
      inPort.valid #= false                                                     // 初始拉低输入有效信号
      inPort.payload.a #= 0                                                     // 初始清零输入操作数 a
      inPort.payload.b #= 0                                                     // 初始清零输入操作数 b
      outPort.ready #= true                                                     // 初始允许下游接收结果
      dut.clockDomain.forkStimulus(10)                                          // 启动周期为 10 个仿真时间单位的时钟与复位激励
      dut.clockDomain.waitSampling()                                            // 等待复位释放后的第 1 个有效时钟上升沿

      val expectedQueue = mutable.Queue.empty[(Int, Int, Int)]                  // 队列按先进先出保存（a, b, 期望编码）
      val backpressure  = new Random(42)                                        // 独立随机源用于在流水线运行中随机拉低 ready
      var sendIdx       = 0                                                     // 当前待发送向量下标
      var recvCount     = 0                                                     // 已成功校验的输出结果计数
      var cycle         = 0                                                     // 仿真时钟周期计数

      while (recvCount < vectors.length) {                                      // 循环推进时钟直到所有测试向量全部收回校验完毕
        outPort.ready #= (cycle < 6) || (backpressure.nextInt(4) != 0)          // 前 6 拍保持畅通以观察 3 拍延迟，随后注入 25% 反压
        if (sendIdx < vectors.length) {                                         // 若仍有待发送的输入测试对
          val (aBits, bBits) = vectors(sendIdx)                                 // 取出当前待测的 16 位操作数对
          inPort.valid #= true                                                  // 拉高上游 valid 请求送入流水线
          inPort.payload.a #= aBits                                             // 驱动 16 位操作数 a
          inPort.payload.b #= bBits                                             // 驱动 16 位操作数 b
        } else {                                                                // 所有测试对均已送完
          inPort.valid #= false                                                 // 拉低 valid 停止送数，等待流水线排空
        }                                                                       // 结束输入驱动分支

        dut.clockDomain.waitSampling()                                          // 推进 1 个时钟上升沿，采样握手与寄存器更新前状态
        val inFire  = inPort.valid.toBoolean && inPort.ready.toBoolean          // 判断本拍上升沿输入端是否成功握手吞入数据
        val outFire = outPort.valid.toBoolean && outPort.ready.toBoolean        // 判断本拍上升沿输出端是否成功握手吐出结果

        if (cycle < 4) {                                                        // 打印前 4 个周期的流水线推进轨迹以验证 3 级延迟
          println(f"[$name][cycle=$cycle%d] inFire=$inFire%-5s outValid=${outPort.valid.toBoolean}%-5s") // 输出周期握手快照
        }                                                                       // 结束前 4 拍轨迹打印

        if (inFire) {                                                           // 若本拍成功送入一组操作数
          val (aBits, bBits) = vectors(sendIdx)                                 // 读取刚送入的操作数编码
          val goldenBits     = doubleToBf16Ftz(goldenFn(bf16ToDoubleFtz(aBits), bf16ToDoubleFtz(bBits))) // 计算软件黄金编码
          expectedQueue.enqueue((aBits, bBits, goldenBits))                     // 将期望结果压入队列等待 3 拍后比对
          sendIdx += 1                                                          // 推进发送指针到下一组测试向量
        }                                                                       // 结束输入握手记录

        if (outFire) {                                                          // 若本拍下游成功握手收到计算结果
          val gotBits                  = outPort.payload.toInt & 0xffff         // 读取硬件输出的 16 位 BF16 编码
          val (aBits, bBits, expBits)  = expectedQueue.dequeue()                // 弹出队列头部对应的期望编码
          if (recvCount == 0) {                                                 // 打印首条手算用例的完整硬件实测比对结果
            println(f"[$name][首条校验] a=0x$aBits%04X b=0x$bBits%04X -> 硬件=0x$gotBits%04X 期望=0x$expBits%04X (数值=${bf16ToDoubleFtz(gotBits)}%.4f)") // 打印首条编码与十进制值
          }                                                                     // 结束首条结果打印
          assert(                                                               // 逐比特断言硬件输出与软件黄金模型完全一致
            gotBits == expBits,                                                 // 比对全部 16 个比特（含正负零符号位与 NaN 编码）
            f"[$name] 校验失败: a=0x$aBits%04X, b=0x$bBits%04X, 硬件=0x$gotBits%04X, 期望=0x$expBits%04X" // 失败时报错详情
          )                                                                     // 结束断言
          recvCount += 1                                                        // 累加已通过校验的向量数
        }                                                                       // 结束输出握手校验
        cycle += 1                                                              // 周期计数加 1
      }                                                                         // 结束主仿真循环
      println(f"[$name] 通过全部 $recvCount%d 组定向边界 + 随机反压流水线逐比特验证（总计耗时 $cycle%d 拍）") // 打印通过总结
    }                                                                           // 结束 doSim 会话

    val ws = sys.env.getOrElse("SPINALSIM_WORKSPACE", "simWorkspace")
    val rawVcd = Paths.get(ws, name, "wave", "wave.vcd") // 定位 Verilator 导出的全信号原始波形
    if (Files.exists(rawVcd)) {                                                 // 若波形文件已生成
      val localVcd = waveDir.resolve(s"$name.vcd")                              // 目标路径：项目根目录 waveforms/<模块名>.vcd
      Files.copy(rawVcd, localVcd, StandardCopyOption.REPLACE_EXISTING)         // 原样拷贝包含全部 80+ 根内部信号的完整 VCD
      println(s"[$name][全信号波形已导出] ${localVcd.toAbsolutePath}")          // 打印波形文件绝对路径
    }                                                                           // 结束波形导出
  }                                                                             // 结束 verifyPipeline

  verifyPipeline(                                                               // 启动 BF16 三级流水加法器硬件验证
    "Bf16Add",                                                                  // 模块名标识
    new Bf16Add(latency = 3),                                                   // 实例化 3 级流水加法器
    (d: Bf16Add) => (d.io.input, d.io.output),                                  // 绑定加法器输入输出流端口
    addDirected ++ randomVecs,                                                  // 合并 11 组定向边界用例与 1000 组随机向量
    _ + _                                                                       // 传入双精度加法参考运算
  )                                                                             // 结束加法器验证

  verifyPipeline(                                                               // 启动 BF16 三级流水乘法器硬件验证
    "Bf16Mul",                                                                  // 模块名标识
    new Bf16Mul(latency = 3),                                                   // 实例化 3 级流水乘法器
    (d: Bf16Mul) => (d.io.input, d.io.output),                                  // 绑定乘法器输入输出流端口
    mulDirected ++ randomVecs,                                                  // 合并 7 组定向边界用例与 1000 组随机向量
    _ * _                                                                       // 传入双精度乘法参考运算
  )                                                                             // 结束乘法器验证
}                                                                               // 结束 Bf16ArithmeticSim
