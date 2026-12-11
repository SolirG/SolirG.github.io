package spada.arithmetic

import spinal.core._
import spinal.lib._
import spada.common.Fp64Operands

// ============================================================================
// AddStage1Payload ~ MulStage3Payload：真正四级浮点算术流水线的级间寄存器数据包
// ============================================================================

/** 浮点加法第 1 级 -> 第 2 级寄存器载荷（绝对值比较交换与指数差结果） */
case class AddStage1Payload() extends Bundle {
  val aSign          = Bool()
  val bSign          = Bool()
  val largeSign      = Bool()
  val sameSign       = Bool()
  val largeExp       = SInt(14 bits)
  val expDiff        = UInt(11 bits)
  val largeSig56     = UInt(56 bits)
  val smallSig56Raw  = UInt(56 bits)
  val specialInf     = Bool()
  val specialInfBits = Bits(64 bits)
  val specialNaN     = Bool()
}

/** 浮点加法第 2 级 -> 第 3 级寄存器载荷（带粘滞位右移对阶与 57 位尾数加减结果） */
case class AddStage2Payload() extends Bundle {
  val aSign          = Bool()
  val bSign          = Bool()
  val largeSign      = Bool()
  val largeExp       = SInt(14 bits)
  val rawSum57       = UInt(57 bits)
  val specialInf     = Bool()
  val specialInfBits = Bits(64 bits)
  val specialNaN     = Bool()
}

/** 浮点加法第 3 级 -> 第 4 级寄存器载荷（前导零检测与左移规格化结果） */
case class AddStage3Payload() extends Bundle {
  val resultSign     = Bool()
  val normalizedSig  = UInt(56 bits)
  val normalizedExp  = SInt(14 bits)
  val specialInf     = Bool()
  val specialInfBits = Bits(64 bits)
  val specialNaN     = Bool()
}

/** 浮点乘法第 1 级 -> 第 2 级寄存器载荷（解包、次正规数前导零规格化与指数预相加结果） */
case class MulStage1Payload() extends Bundle {
  val resultSign    = Bool()
  val normSigA      = UInt(53 bits)
  val normSigB      = UInt(53 bits)
  val biasedExpBase = SInt(14 bits)
  val specialZero   = Bool()
  val specialInf    = Bool()
  val specialNaN    = Bool()
}

/** 浮点乘法第 2 级 -> 第 3 级寄存器载荷（独立隔离的 53x53 位无符号尾数乘法器输出） */
case class MulStage2Payload() extends Bundle {
  val resultSign    = Bool()
  val product106    = UInt(106 bits)
  val biasedExpBase = SInt(14 bits)
  val specialZero   = Bool()
  val specialInf    = Bool()
  val specialNaN    = Bool()
}

/** 浮点乘法第 3 级 -> 第 4 级寄存器载荷（乘积高位归一化与下溢次正规右移结果） */
case class MulStage3Payload() extends Bundle {
  val resultSign  = Bool()
  val adjustedSig = UInt(56 bits)
  val adjustedExp = SInt(14 bits)
  val specialZero = Bool()
  val specialInf  = Bool()
  val specialNaN  = Bool()
}

// ============================================================================
// Fp64Logic：IEEE-754 双精度浮点数（64-bit binary64）真正分段流水算术逻辑
// 位格式说明：
//   - [63]    ：1 位符号位 sign（0 为正，1 为负）
//   - [62:52] ：11 位偏置指数 exponent（偏置值 bias = 1023）
//   - [51:0]  ：52 位显式尾数 fraction（正规数隐含最高位 1，共 53 位有效数字）
// ============================================================================
object Fp64Logic {
  // 标准静默非数（Quiet NaN）的 64 位十六进制编码
  val canonicalNaN = BigInt("7ff8000000000000", 16)

  // ---------- 1. 基础位处理辅助方法 ----------

  /** 统计无符号整数 value 从最高位起连续 0 的个数（前导零计数） */
  def countLeadingZeros(value: UInt): UInt = {
    val width     = value.getWidth
    val countBits = log2Up(width + 1)
    var zeroCount = U(width, countBits bits)
    for (bitIndex <- 0 until width) {
      // 从低位到高位依次检查：只要 bitIndex 位为 1，前导零个数就是 width - 1 - bitIndex
      zeroCount = Mux(value(bitIndex), U(width - 1 - bitIndex, countBits bits), zeroCount)
    }
    zeroCount
  }

  /** 带粘滞位（Sticky Bit）的右移：右移被挤出的低位只要有 1，结果的最低位就置 1 */
  def shiftRightWithSticky(value: UInt, shiftAmount: UInt): UInt = {
    val width        = value.getWidth
    val maxShiftBits = log2Up(width + 1)
    val clippedShift = UInt(maxShiftBits bits)

    // 若右移位数超过自身位宽，最多按右移 width 位处理
    clippedShift := Mux(
      shiftAmount >= width,
      U(width, maxShiftBits bits),
      shiftAmount.resize(maxShiftBits)
    )

    val shiftedValue = value >> clippedShift
    val droppedBits  = value |<< (U(width, maxShiftBits bits) - clippedShift)
    val stickyBit    = droppedBits.orR

    (shiftedValue(width - 1 downto 1).asBits ## (shiftedValue(0) || stickyBit)).asUInt
  }

  /** 提取有效指数：次正规数（编码指数为 0）的有效指数按 1 计算 */
  def effectiveExponent(rawBits: Bits): UInt = {
    val rawExp = rawBits(62 downto 52).asUInt
    Mux(rawExp === 0, U(1, 11 bits), rawExp)
  }

  /** 提取 53 位有效尾数：正规数最高位补隐含的 1，零或次正规数最高位补 0 */
  def fullSignificand(rawBits: Bits): UInt = {
    val isNormal = rawBits(62 downto 52).asUInt =/= 0
    (isNormal ## rawBits(51 downto 0)).asUInt
  }

  /** 判断是否为非数 NaN（指数全 1 且尾数非 0） */
  def isNaN(rawBits: Bits): Bool =
    (rawBits(62 downto 52).asUInt === 2047) && rawBits(51 downto 0).orR

  /** 判断是否为无穷大 Inf（指数全 1 且尾数全 0） */
  def isInf(rawBits: Bits): Bool =
    (rawBits(62 downto 52).asUInt === 2047) && !rawBits(51 downto 0).orR

  /** 判断是否为零（除符号位外全 0，包含 +0.0 和 -0.0） */
  def isZero(rawBits: Bits): Bool =
    !rawBits(62 downto 0).orR

  /** 按就近舍入偶对齐（RNE）规则将 56 位扩展尾数打包回 64 位 IEEE-754 格式 */
  def roundAndPack(sign: Bool, significand56: UInt, biasedExponent: SInt): Bits = {
    require(significand56.getWidth == 56, "待舍入尾数固定为 56 位（53 位有效位 + 3 位 GRS 舍入位）")

    val retained53 = significand56(55 downto 3)
    val guardBit   = significand56(2)
    val roundBit   = significand56(1)
    val stickyBit  = significand56(0)

    // RNE 进位条件：超过一半（guard=1 且 round/sticky 有 1），或恰好一半且末位为奇数
    val roundIncrement = guardBit && (roundBit || stickyBit || retained53(0))
    val rounded54      = retained53.resize(54) + roundIncrement.asUInt.resize(54)
    val carryOut       = rounded54(53)

    val finalExponent    = biasedExponent + carryOut.asUInt.resize(14).asSInt
    val finalSignificand = Mux(carryOut, rounded54(53 downto 1), rounded54(52 downto 0))

    // 若最高隐含位为 0，说明是次正规数或零，编码指数写 0
    val encodedExponent = UInt(11 bits)
    encodedExponent := Mux(
      finalSignificand(52),
      finalExponent.asUInt.resize(11),
      U(0, 11 bits)
    )

    val packedResult = Bits(64 bits)
    packedResult := sign ## encodedExponent.asBits ## finalSignificand(51 downto 0).asBits

    // 指数上溢时输出带符号无穷大
    when(finalExponent >= 2047) {
      packedResult := sign ## B(BigInt("7ff0000000000000", 16), 63 bits)
    }
    packedResult
  }

  // ---------- 2. 双精度浮点加法：拆分为真实的 4 级流水段 ----------

  /** 加法第 1 级：绝对值比较、大小操作数交换、解包与指数差计算 */
  def addStage1(ops: Fp64Operands): AddStage1Payload = {
    val out       = AddStage1Payload()
    val bIsLarger = ops.a(62 downto 0).asUInt < ops.b(62 downto 0).asUInt
    val large     = Mux(bIsLarger, ops.b, ops.a)
    val small     = Mux(bIsLarger, ops.a, ops.b)
    val aInf      = isInf(ops.a)
    val bInf      = isInf(ops.b)

    out.aSign          := ops.a(63)
    out.bSign          := ops.b(63)
    out.largeSign      := large(63)
    out.sameSign       := large(63) === small(63)
    out.largeExp       := effectiveExponent(large).resize(14).asSInt
    out.expDiff        := effectiveExponent(large) - effectiveExponent(small)
    out.largeSig56     := (fullSignificand(large).asBits ## B(0, 3 bits)).asUInt
    out.smallSig56Raw  := (fullSignificand(small).asBits ## B(0, 3 bits)).asUInt
    out.specialInf     := aInf || bInf
    out.specialInfBits := Mux(aInf, ops.a, ops.b)
    out.specialNaN     := isNaN(ops.a) || isNaN(ops.b) || (aInf && bInf && (ops.a(63) =/= ops.b(63)))
    out
  }

  /** 加法第 2 级：桶形右移对阶（含粘滞位压缩）与 57 位尾数加减 */
  def addStage2(s1: AddStage1Payload): AddStage2Payload = {
    val out        = AddStage2Payload()
    val smallSig56 = shiftRightWithSticky(s1.smallSig56Raw, s1.expDiff)

    out.aSign          := s1.aSign
    out.bSign          := s1.bSign
    out.largeSign      := s1.largeSign
    out.largeExp       := s1.largeExp
    out.rawSum57       := Mux(
      s1.sameSign,
      s1.largeSig56.resize(57) + smallSig56.resize(57),
      s1.largeSig56.resize(57) - smallSig56.resize(57)
    )
    out.specialInf     := s1.specialInf
    out.specialInfBits := s1.specialInfBits
    out.specialNaN     := s1.specialNaN
    out
  }

  /** 加法第 3 级：进位右移修正、56 位前导零计数与左移规格化 */
  def addStage3(s2: AddStage2Payload): AddStage3Payload = {
    val out            = AddStage3Payload()
    val addCarry       = s2.rawSum57(56)
    val shiftedCarry56 = (s2.rawSum57(56 downto 2).asBits ## (s2.rawSum57(1) || s2.rawSum57(0))).asUInt
    val afterCarry     = Mux(addCarry, shiftedCarry56, s2.rawSum57.resize(56))
    val expAfterAdd    = s2.largeExp + addCarry.asUInt.resize(14).asSInt

    val leadingZeros = countLeadingZeros(afterCarry)
    val maxLeftShift = (expAfterAdd - 1).asUInt
    val actualShift  = Mux(leadingZeros.resize(14) > maxLeftShift, maxLeftShift.resize(6), leadingZeros)
    val exactZero    = s2.rawSum57 === 0

    out.resultSign     := Mux(exactZero, s2.aSign && s2.bSign, s2.largeSign)
    out.normalizedSig  := afterCarry |<< actualShift
    out.normalizedExp  := expAfterAdd - actualShift.resize(14).asSInt
    out.specialInf     := s2.specialInf
    out.specialInfBits := s2.specialInfBits
    out.specialNaN     := s2.specialNaN
    out
  }

  /** 加法第 4 级：RNE 舍入打包与 Inf / NaN 特殊值裁决 */
  def addStage4(s3: AddStage3Payload): Bits = {
    val result = Bits(64 bits)
    result := roundAndPack(s3.resultSign, s3.normalizedSig, s3.normalizedExp)
    when(s3.specialInf) {
      result := s3.specialInfBits
    }
    when(s3.specialNaN) {
      result := B(canonicalNaN, 64 bits)
    }
    result
  }

  // ---------- 3. 双精度浮点乘法：拆分为真实的 4 级流水段 ----------

  /** 乘法第 1 级：解包、次正规数前导零计数左移归一化与真实指数预求和 */
  def mulStage1(ops: Fp64Operands): MulStage1Payload = {
    val out      = MulStage1Payload()
    val sigA     = fullSignificand(ops.a)
    val sigB     = fullSignificand(ops.b)
    val zerosA   = countLeadingZeros(sigA)
    val zerosB   = countLeadingZeros(sigB)
    val trueExpA = effectiveExponent(ops.a).resize(14).asSInt - S(1023, 14 bits) - zerosA.resize(14).asSInt
    val trueExpB = effectiveExponent(ops.b).resize(14).asSInt - S(1023, 14 bits) - zerosB.resize(14).asSInt
    val aZero    = isZero(ops.a)
    val bZero    = isZero(ops.b)
    val aInf     = isInf(ops.a)
    val bInf     = isInf(ops.b)

    out.resultSign    := ops.a(63) ^ ops.b(63)
    out.normSigA      := sigA |<< zerosA
    out.normSigB      := sigB |<< zerosB
    out.biasedExpBase := trueExpA + trueExpB + S(1023, 14 bits)
    out.specialZero   := aZero || bZero
    out.specialInf    := aInf || bInf
    out.specialNaN    := isNaN(ops.a) || isNaN(ops.b) || (aInf && bZero) || (bInf && aZero)
    out
  }

  /** 乘法第 2 级：独立隔离的 53 位 x 53 位 -> 106 位无符号尾数乘法阵列 */
  def mulStage2(s1: MulStage1Payload): MulStage2Payload = {
    val out = MulStage2Payload()
    out.resultSign    := s1.resultSign
    out.product106    := s1.normSigA * s1.normSigB
    out.biasedExpBase := s1.biasedExpBase
    out.specialZero   := s1.specialZero
    out.specialInf    := s1.specialInf
    out.specialNaN    := s1.specialNaN
    out
  }

  /** 乘法第 3 级：106 位乘积高位检测定标压缩（至 56 位）与次正规数下溢右移 */
  def mulStage3(s2: MulStage2Payload): MulStage3Payload = {
    val out              = MulStage3Payload()
    val msbIsOne         = s2.product106(105)
    val combinedExp      = s2.biasedExpBase + msbIsOne.asUInt.resize(14).asSInt
    val compactWhenCarry = (s2.product106(105 downto 51).asBits ## s2.product106(50 downto 0).orR).asUInt
    val compactNoCarry   = (s2.product106(104 downto 50).asBits ## s2.product106(49 downto 0).orR).asUInt
    val compactSig       = Mux(msbIsOne, compactWhenCarry, compactNoCarry)

    val underflowShift = UInt(14 bits)
    underflowShift := 0
    when(combinedExp < 1) {
      underflowShift := (S(1, 14 bits) - combinedExp).asUInt
    }

    out.resultSign  := s2.resultSign
    out.adjustedSig := shiftRightWithSticky(compactSig, underflowShift)
    out.adjustedExp := Mux(combinedExp < 1, S(1, 14 bits), combinedExp)
    out.specialZero := s2.specialZero
    out.specialInf  := s2.specialInf
    out.specialNaN  := s2.specialNaN
    out
  }

  /** 乘法第 4 级：RNE 舍入打包与 0 / Inf / NaN 特殊值裁决 */
  def mulStage4(s3: MulStage3Payload): Bits = {
    val result = Bits(64 bits)
    result := roundAndPack(s3.resultSign, s3.adjustedSig, s3.adjustedExp)
    when(s3.specialZero) {
      result := s3.resultSign ## B(0, 63 bits)
    }
    when(s3.specialInf) {
      result := s3.resultSign ## B(BigInt("7ff0000000000000", 16), 63 bits)
    }
    when(s3.specialNaN) {
      result := B(canonicalNaN, 64 bits)
    }
    result
  }

  // ---------- 4. 在四个算术段之间按 latency 插入带握手反压的级间寄存器 ----------

  def pipeFourStages[S1 <: Data, S2 <: Data, S3 <: Data](
    inputStream: Stream[Fp64Operands],
    outputStream: Stream[Bits],
    stage1Fn: Fp64Operands => S1,
    stage2Fn: S1 => S2,
    stage3Fn: S2 => S3,
    stage4Fn: S3 => Bits,
    latency: Int
  ): Unit = {
    require(latency >= 1, "浮点单元流水线级数 latency 必须至少为 1")

    // 当 latency >= 4（默认 4 级）时，4 道 m2sPipe 寄存器精确切在 Stage1|Stage2|Stage3|Stage4 之间
    val s1Raw = inputStream.translateWith(stage1Fn(inputStream.payload))
    val s1    = if (latency >= 3) s1Raw.m2sPipe() else s1Raw

    val s2Raw = s1.translateWith(stage2Fn(s1.payload))
    val s2    = if (latency >= 2) s2Raw.m2sPipe() else s2Raw

    val s3Raw = s2.translateWith(stage3Fn(s2.payload))
    val s3    = if (latency >= 4) s3Raw.m2sPipe() else s3Raw

    var s4 = s3.translateWith(stage4Fn(s3.payload)).m2sPipe()
    for (_ <- 4 until latency) {
      s4 = s4.m2sPipe()
    }
    outputStream << s4
  }
}

/** 带 Stream 握手的 64 位双精度浮点四级流水加法器模块 */
class Fp64Add(latency: Int = 4) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(Fp64Operands()))
    val output = master(Stream(Bits(64 bits)))
  }

  Fp64Logic.pipeFourStages(
    io.input,
    io.output,
    Fp64Logic.addStage1,
    Fp64Logic.addStage2,
    Fp64Logic.addStage3,
    Fp64Logic.addStage4,
    latency
  )
}

/** 带 Stream 握手的 64 位双精度浮点四级流水乘法器模块 */
class Fp64Mul(latency: Int = 4) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(Fp64Operands()))
    val output = master(Stream(Bits(64 bits)))
  }

  Fp64Logic.pipeFourStages(
    io.input,
    io.output,
    Fp64Logic.mulStage1,
    Fp64Logic.mulStage2,
    Fp64Logic.mulStage3,
    Fp64Logic.mulStage4,
    latency
  )
}
