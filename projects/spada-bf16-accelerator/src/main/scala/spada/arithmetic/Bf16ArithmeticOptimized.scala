// BF16 优化对照版：沿用原版的类名、函数名和定义顺序。
// 数值规则：输入次正规数按带符号零处理；RNE 舍入；输出次正规数 FTZ；NaN 统一为 0x7fc0。
// 流水规则：无反压时输入到输出为 3 拍，连续输入时每拍可输出一组结果。
// 优化重点：把原第二级的串行计算改成提前计算候选值、后级选择，代价是更多寄存器和 LUT。
// 本文件中的 for/map 在 Scala 生成 RTL 时展开为并行电路，不表示增加执行拍数。
package spada.arithmetic.optimized

import spinal.core._
import spinal.lib._

/** 输入仍是两个原始 BF16 编码：符号 1 位、指数 8 位、小数 7 位。 */
case class Bf16Operands() extends Bundle {
  val a = Bits(16 bits)
  val b = Bits(16 bits)
}

/** 加法第一级寄存器：保存粗对阶结果、近路径差值，以及并行算好的指数候选。 */
case class AddStage1Payload() extends Bundle {
  val largeSign = Bool() // 绝对值较大操作数的符号。
  val sameSign = Bool() // 同号做尾数加法，异号做尾数减法。
  val largeSig11 = UInt(11 bits) // 较大尾数：隐藏位 + 7 位小数 + 3 位 GRS。
  val coarseSmall = UInt(11 bits) // 较小尾数已完成 4/8 位粗移位，并保留 sticky。
  val fineShift = UInt(2 bits) // 剩余的 0～3 位移位量，留给第二级。
  val overRange = Bool() // 阶差 >= 11，较小数只贡献 sticky。
  val nearPath = Bool() // 异号且阶差为 0/1；这类减法可能出现大量抵消。
  val nearDiff = UInt(9 bits) // 近路径精确差值，额外保留阶差为 1 时的半位精度。
  val exponentBytes = Vec(UInt(8 bits), 11) // 指数候选：largeExp - 8 到 largeExp + 2
  val underflows = Bits(11 bits) // 各候选指数 <= 0，必须在截成 8 位前判断。
  val overflows = Bits(11 bits) // 各候选指数 >= 255。
  val special = Bool() // 零、次正规、Inf 或 NaN 走预先算好的特殊值结果。
  val specialBits = Bits(16 bits) // 与普通数值路径一起经过三级寄存器，最后才选择。
}

/** 加法第二级寄存器：尾数已经归一，指数分别对应“舍入不进位/进位”。 */
case class AddStage2Payload() extends Bundle {
  val resultSign = Bool()
  val normalizedSig = UInt(11 bits) // [10:3] 为待保留 8 位，[2:0] 为 G/R/S。
  val exponent0 = UInt(8 bits) // 第三级尾数舍入没有溢出时使用。
  val exponent1 = UInt(8 bits) // 第三级尾数舍入溢出时使用。
  val underflow0 = Bool()
  val underflow1 = Bool()
  val overflow0 = Bool()
  val overflow1 = Bool()
  val special = Bool()
  val specialBits = Bits(16 bits)
}

/** 乘法第一级寄存器：8 位尾数和 expA + expB - 127 + k，k = 0/1/2。 */
case class MulStage1Payload() extends Bundle {
  val resultSign = Bool()
  val sigA = UInt(8 bits)
  val sigB = UInt(8 bits)
  val exponentBytes = Vec(UInt(8 bits), 3) // 乘积归一最多 +1，随后舍入最多再 +1。
  val underflows = Bits(3 bits)
  val overflows = Bits(3 bits)
  val special = Bool()
  val specialBits = Bits(16 bits)
}

/** 乘法第二级寄存器：乘积已截成 8 位尾数 + GRS，指数等待舍入进位选择。 */
case class MulStage2Payload() extends Bundle {
  val resultSign = Bool()
  val adjustedSig = UInt(11 bits) // 与 normalizedSig 使用相同的 [尾数8位 | G | R | S] 布局。
  val exponent0 = UInt(8 bits)
  val exponent1 = UInt(8 bits)
  val underflow0 = Bool()
  val underflow1 = Bool()
  val overflow0 = Bool()
  val overflow1 = Bool()
  val special = Bool()
  val specialBits = Bits(16 bits)
}

object Bf16Logic {
  val canonicalNaN = 0x7fc0 // 所有 NaN 输入和非法运算统一输出这个 quiet NaN。

  /** 原版公共函数，保留供对照。优化数据路径不先清零整个输入，而是用特殊值旁路覆盖结果。 */
  def flushSubnormal (rawBits: Bits): Bits = {
    val expIsZero = rawBits(14 downto 7) === 0
    Mux(expIsZero,rawBits.msb ## B(0, 15 bits),rawBits) // 保留符号位，指数为 0 时把其余 15 位清零。
  }

  /** 判断原始编码是否为 +/-0；若也要把次正规视为零，应先 flushSubnormal 或直接检查指数。 */
  def isZero (rawBits: Bits): Bool = {
    rawBits(14 downto 0) === 0
  }

  /** Inf 的指数全为 1，小数全为 0；符号位不影响这个判断。 */
  def isInf (rawBits: Bits): Bool = {
    (rawBits (14 downto 7).andR) && (rawBits ( 6 downto 0) === 0)
  }

  /** NaN 的指数全为 1，小数至少有一位为 1。 */
  def isNaN (rawBits: Bits): Bool = {
    (rawBits (14 downto 7).andR) && (rawBits (6 downto 0 ) =/= 0)
  }

  /**
    * 原版通用“右移并合并 sticky”，保留供双屏对照；优化加法实际使用 coarseAlign/fineAlign。
    * 被右移丢掉的位只要有一个 1，就把结果最低位置 1，保存舍入需要的“低位非零”信息。
    */
  def shiftRightWithStick(value: UInt, shiftAmount: UInt): UInt = {
    val width = value.getWidth
    val maxShiftBits = log2Up(width + 1) // 移位量需要能表示 0～width，因此按 width + 1 计算位宽。
    val clippedShift = Mux(shiftAmount >= width, U(width,maxShiftBits bits),shiftAmount.resize(maxShiftBits))
    val shiftedValue = value |>> clippedShift
    val droppedValue = value |<< (U(width,maxShiftBits bits) - clippedShift)
    val stickBits = droppedValue.orR
    (shiftedValue(width - 1 downto 1).asBits ## (stickBits || shiftedValue(0))).asUInt
  }

  /**
    * 第三级共用的 RNE 舍入与打包。significand11 的布局为 [待保留8位 | G | R | S]。
    * exponent0/1 及其边界标志已在前级算好，本级只选结果，避免“尾数进位 -> 指数加法 -> 比较”串联。
    * RNE：超过一半时加 1；恰好一半时，仅当待保留尾数为奇数才加 1，使最终尾数为偶数。
    * FTZ 在规格化精度的舍入之后判断，保持原工程的下溢边界语义。
    */
  def roundAndPack(
      sign: Bool, significand11: UInt, exponent0: UInt, exponent1: UInt,
      underflow0: Bool, underflow1: Bool, overflow0: Bool, overflow1: Bool): Bits = {
    val retained8 = significand11(10 downto 3)
    val guardBit = significand11(2)
    val roundBit = significand11(1)
    val stickyBits = significand11(0)
    // G=1 且 (R/S 非零或保留末位为 1) 时加 1；仅 G=1、R=S=0 就是恰好一半。
    val roundIncrement = guardBit && (roundBit || stickyBits || significand11(3))
    val rounded9 = retained8.resize(9) + roundIncrement.asUInt.resize(9)
    val carryOut = rounded9.msb
    // 例如 1.1111111 舍入成 10.0000000：尾数右移一位，并选择预计算的 +1 指数。
    val finalExponent = Mux(carryOut, exponent1, exponent0)
    val finalSignificand = Mux(carryOut, rounded9(8 downto 1), rounded9(7 downto 0))
    val underflow = Mux(carryOut, underflow1, underflow0)
    val overflow = Mux(carryOut, overflow1, overflow0)

    val packed = Bits(16 bits)
    packed := sign ## finalExponent.asBits ## finalSignificand(6 downto 0).asBits
    // 精确抵消导致隐藏位为 0，或者最终指数 <= 0，都输出带符号零。
    when(!finalSignificand.msb || underflow) {
      packed := sign ## B(0, 15 bits)
    }
    when(overflow) {
      packed := sign ## B(0x7f80, 15 bits)
    }
    packed
  }

  /**
    * 加法第一级：比较绝对值、做粗对阶、预计算近路径差值与所有可能的指数。
    * 与原版相比，把部分对阶和减法移到本级，让第二级不必串联完成全部工作。
    * 普通数值路径与特殊值路径并行计算，特殊值结果仍到第三级才选出。
    */
  def addStage1(ops: Bf16Operands): AddStage1Payload = {
    val out = AddStage1Payload()
    val a = ops.a
    val b = ops.b
    val aSign = a.msb
    val bSign = b.msb
    val expA = a(14 downto 7).asUInt
    val expB = b(14 downto 7).asUInt
    val fracA = a(6 downto 0)
    val fracB = b(6 downto 0)
    // 普通路径只负责正规数，隐藏位直接接 1，省掉由“是否为零”控制的输入门控。
    // 零/次正规/Inf/NaN 的普通路径结果无效，后面由 specialBits 覆盖。
    val sigA = (True ## fracA).asUInt
    val sigB = (True ## fracB).asUInt
    val sigA11 = (sigA.asBits ## B(0, 3 bits)).asUInt
    val sigB11 = (sigB.asBits ## B(0, 3 bits)).asUInt
    val diffAB = expA - expB
    val diffBA = expB - expA
    // 同时算 A-B、B-A，再按大小选择；避免先交换两个指数，再串联做一次减法。
    val aLessThanB = magnitudeLess(a(14 downto 0).asUInt, b(14 downto 0).asUInt)
    // 这是给 Vivado 的扇出优化提示；它不改变数值功能，也不增加流水级。
    aLessThanB.addAttribute("max_fanout", 24)
    val sameSign = aSign === bSign
    // nearPath 只可能阶差为 0/1，因此指数奇偶相同就表示阶差为 0，否则为 1。
    // 阶差更大时也会计算下面的候选，但 nearPath=false，结果不会被选用。
    val sameExponentParity = expA(0) === expB(0)
    val twiceA = (sigA.asBits ## False).asUInt
    val twiceB = (sigB.asBits ## False).asUInt
    // 用 9 位整数表达 2*大尾数-2*小尾数（同阶）或 2*大尾数-小尾数（差一阶）。
    // 整体放大 2 倍，保留小尾数右移一位产生的半位，避免近路径过早丢失精度。
    val nearAB = twiceA - Mux(sameExponentParity, twiceB, sigB.resize(9))
    val nearBA = twiceB - Mux(sameExponentParity, twiceA, sigA.resize(9))

    out.largeSign := Mux(aLessThanB, bSign, aSign)
    out.sameSign := sameSign
    out.largeSig11 := Mux(aLessThanB, sigB11, sigA11)
    // 阶差的 bit[3:2] 在本级做 0/4/8/12 位移位；bit[1:0] 留给第二级做 0～3 位移位。
    out.coarseSmall := Mux(aLessThanB, coarseAlign(sigA11, diffBA), coarseAlign(sigB11, diffAB))
    out.fineShift := Mux(aLessThanB, diffBA(1 downto 0), diffAB(1 downto 0))
    // 11 位扩展尾数被移出范围后只剩 sticky=1；普通路径的隐藏位为 1，保证它非零。
    out.overRange := Mux(aLessThanB, diffBA >= 11, diffAB >= 11)
    out.nearPath := !sameSign && Mux(aLessThanB, diffBA <= 1, diffAB <= 1)
    out.nearDiff := Mux(aLessThanB, nearBA, nearAB)

    val aExp = expA.resize(10).asSInt
    val bExp = expB.resize(10).asSInt
    // index=0 对应 largeExp-8，index=8 对应 largeExp，index=10 对应 largeExp+2。
    // 近路径最多左移 8 位；远路径最多右移 1 位，再考虑舍入最多 +1，故覆盖 -8～+2。
    // 候选先用有符号 10 位判断上下溢，再只传 8 位指数；不能在截断后判断边界。
    for(index <- 0 until 11) {
      val aCandidate = aExp + S(index - 8, 10 bits)
      val bCandidate = bExp + S(index - 8, 10 bits)
      out.exponentBytes(index) := Mux(aLessThanB, bCandidate, aCandidate).asUInt.resize(8)
      out.underflows(index) := Mux(aLessThanB, bCandidate <= 0, aCandidate <= 0)
      out.overflows(index) := Mux(aLessThanB, bCandidate >= 255, aCandidate >= 255)
    }

    // 输入次正规和零统一按“指数为 0”识别，实现原工程的输入 DAZ 规则。
    val aZero = expA === 0
    val bZero = expB === 0
    val aInf = isInf(a)
    val bInf = isInf(b)
    val aNaN = isNaN(a)
    val bNaN = isNaN(b)
    val infMinusInf = aInf && bInf && !sameSign
    out.special := aZero || bZero || expA.andR || expB.andR
    // 一个输入为零时返回另一个数；后面的 when 按顺序覆盖，NaN/非法运算优先级最高。
    out.specialBits := Mux(aZero, b, a)
    when(aZero && bZero) {
      out.specialBits := (aSign && bSign) ## B(0, 15 bits)
    }
    when(aInf || bInf) {
      out.specialBits := Mux(aInf, aSign, bSign) ## B(0x7f80, 15 bits)
    }
    when(aNaN || bNaN || infMinusInf) {
      out.specialBits := B(canonicalNaN, 16 bits)
    }
    out
  }

  /**
    * 加法第二级同时计算两条路径，再由 nearPath 选择：
    * 远路径 = 细对阶 -> 加/减 -> 仅选择右移1位、不移位、左移1位。
    * 近路径 = 使用上一级差值 -> 独热前导位检测 -> 固定移位结果与指数一起选择。
    * 这样去掉原版第二级中“前导零编码 -> 动态移位 -> 指数减法”的串行依赖。
    */
  def addStage2(s1: AddStage1Payload): AddStage2Payload = {
    val out = AddStage2Payload()
    val alignedSmall = Mux(s1.overRange, U(1, 11 bits), fineAlign(s1.coarseSmall, s1.fineShift))
    val rawSum12 = Mux(s1.sameSign, s1.largeSig11.resize(12) + alignedSmall.resize(12), s1.largeSig11.resize(12) - alignedSmall.resize(12))
    val carry = rawSum12.msb
    // 同号相加最多右移 1 位；异号且阶差 >= 2 时抵消有限，最多左移 1 位。
    val leftOne = !carry && !rawSum12(10)
    // 右移丢掉的两位并入最低 sticky，不能直接截断。
    val carryShifted = (rawSum12(11 downto 2).asBits ## (rawSum12(1) || rawSum12(0))).asUInt
    val leftShifted = (rawSum12(9 downto 0).asBits ## False).asUInt
    val farSig = Mux(carry, carryShifted, Mux(leftOne, leftShifted, rawSum12(10 downto 0)))

    // leading(bit)=1 表示 bit 是 nearDiff 的最高非零位；非零差值只会有一位命中。
    // 不先编码成一个移位量，而让该独热位直接选择固定连线和对应指数。
    val leading = Bits(9 bits)
    for(bit <- 0 until 9) {
      if(bit == 8) leading(bit) := s1.nearDiff(bit)
      else leading(bit) := s1.nearDiff(bit) && !s1.nearDiff(8 downto bit + 1).orR
    }
    val nearNormalized = (0 until 9).map { bit =>
      Mux(leading(bit), s1.nearDiff |<< (8 - bit), U(0, 9 bits))
    }.reduce(_ | _)
    // 归一后的 9 位差值补两位 0，组成 [8位保留尾数 | G | R | S]。
    val nearSig = (nearNormalized.asBits ## B(0, 2 bits)).asUInt
    val nearExp = (0 until 9).map { bit =>
      Mux(leading(bit), s1.exponentBytes(bit), U(0, 8 bits))
    }.reduce(_ | _)
    val nearUnderflow = (0 until 9).map(bit => leading(bit) && s1.underflows(bit)).reduce(_ || _)
    val nearOverflow = (0 until 9).map(bit => leading(bit) && s1.overflows(bit)).reduce(_ || _)
    // 指数表索引 7/8/9 对应 E-1/E/E+1；下一个候选同时考虑第三级舍入可能再进位。
    val farExp0 = Mux(carry, s1.exponentBytes(9), Mux(leftOne, s1.exponentBytes(7), s1.exponentBytes(8)))
    val farExp1 = Mux(carry, s1.exponentBytes(10), Mux(leftOne, s1.exponentBytes(8), s1.exponentBytes(9)))
    val farUnder0 = Mux(carry, s1.underflows(9), Mux(leftOne, s1.underflows(7), s1.underflows(8)))
    val farUnder1 = Mux(carry, s1.underflows(10), Mux(leftOne, s1.underflows(8), s1.underflows(9)))
    val farOver0 = Mux(carry, s1.overflows(9), Mux(leftOne, s1.overflows(7), s1.overflows(8)))
    val farOver1 = Mux(carry, s1.overflows(10), Mux(leftOne, s1.overflows(8), s1.overflows(9)))
    // 近路径精确抵消输出 +0；-0 + -0 的符号由第一级特殊值路径单独保存。
    out.resultSign := s1.largeSign && !(s1.nearPath && !s1.nearDiff.orR)
    out.normalizedSig := Mux(s1.nearPath, nearSig, farSig)
    out.exponent0 := Mux(s1.nearPath, nearExp, farExp0)
    // 近路径不会因 RNE 产生尾数溢出：需要左移时 G=0；不需左移时尾数小于 1.5。
    // 因此近路径的两个指数候选相同，远路径则保留舍入 +1 的候选。
    out.exponent1 := Mux(s1.nearPath, nearExp, farExp1)
    out.underflow0 := Mux(s1.nearPath, nearUnderflow, farUnder0)
    out.underflow1 := Mux(s1.nearPath, nearUnderflow, farUnder1)
    out.overflow0 := Mux(s1.nearPath, nearOverflow, farOver0)
    out.overflow1 := Mux(s1.nearPath, nearOverflow, farOver1)
    out.special := s1.special
    out.specialBits := s1.specialBits
    out
  }

  /** 加法第三级：做 RNE 和指数候选选择，最后用特殊值旁路覆盖普通计算结果。 */
  def addStage3(s2: AddStage2Payload): Bits = {
    val result = Bits(16 bits)
    result := roundAndPack(s2.resultSign, s2.normalizedSig, s2.exponent0, s2.exponent1,
      s2.underflow0, s2.underflow1, s2.overflow0, s2.overflow1)
    when(s2.special) {
      result := s2.specialBits
    }
    result
  }

  /**
    * 乘法第一级：拆出两个 8 位尾数，预计算特殊值和 3 个指数候选。
    * 基础指数是 expA+expB-127；乘积归一可能 +1，随后舍入还可能 +1，因此需 k=0/1/2。
    * 本级不计算乘积，尾数乘法留在第二级 DSP 中完成。
    */
  def mulStage1(ops: Bf16Operands): MulStage1Payload = {
    val out = MulStage1Payload()
    val a = ops.a
    val b = ops.b
    val expA = a(14 downto 7).asUInt
    val expB = b(14 downto 7).asUInt
    val aZero = expA === 0
    val bZero = expB === 0
    val aInf = isInf(a)
    val bInf = isInf(b)
    val aNaN = isNaN(a)
    val bNaN = isNaN(b)
    val zeroTimesInf = (aZero && bInf) || (bZero && aInf)
    val anyNaN = aNaN || bNaN || zeroTimesInf
    out.resultSign := a(15) ^ b(15)
    // 普通数值路径隐藏位固定为 1；指数为 0 或 255 的输入由 specialBits 覆盖。
    out.sigA := (True ## a(6 downto 0)).asUInt
    out.sigB := (True ## b(6 downto 0)).asUInt
    val exponentSum = expA.resize(9) + expB.resize(9)
    // exponentBytes 只保存模 256 的低 8 位，边界标志由未截断的 9 位和判断。
    // E=EA+EB-127+k：E<=0 等价于 EA+EB<=127-k；E>=255 等价于 EA+EB>=382-k。
    for(index <- 0 until 3) {
      out.exponentBytes(index) := exponentByte(expA, expB, index)
      out.underflows(index) := exponentSum <= 127 - index
      out.overflows(index) := exponentSum >= 382 - index
    }
    out.special := aZero || bZero || expA.andR || expB.andR
    // 默认特殊结果为带符号零；Inf 覆盖它，NaN/0*Inf 再覆盖 Inf。
    out.specialBits := out.resultSign ## B(0, 15 bits)
    when(aInf || bInf) {
      out.specialBits := out.resultSign ## B(0x7f80, 15 bits)
    }
    when(anyNaN) {
      out.specialBits := B(canonicalNaN, 16 bits)
    }
    out
  }

  /**
    * 乘法第二级：8x8 尾数乘法产生 16 位乘积，use_dsp 提示 Vivado 使用 DSP 资源。
    * 正规尾数乘积属于 [1,4)：最高位为 1 时右移一位归一，否则保留原位。
    * 两种切片都留下 8 位尾数与 G/R/S；其余低位 OR 归约为 sticky，避免丢失舍入信息。
    */
  def mulStage2(s1: MulStage1Payload): MulStage2Payload = {
    val out = MulStage2Payload()
    val product16 = s1.sigA * s1.sigB
    product16.addAttribute("use_dsp", "yes")
    val msbIsOne = product16.msb
    val compactWhenCarry = (product16(15 downto 6).asBits ## product16(5 downto 0).orR).asUInt
    val compactNoCarry = (product16(14 downto 5).asBits ## product16(4 downto 0).orR).asUInt
    out.resultSign := s1.resultSign
    out.adjustedSig := Mux(msbIsOne, compactWhenCarry, compactNoCarry)
    // 先按乘积归一选择指数对：{E,E+1} 或 {E+1,E+2}；第三级再按舍入进位二选一。
    out.exponent0 := Mux(msbIsOne, s1.exponentBytes(1), s1.exponentBytes(0))
    out.exponent1 := Mux(msbIsOne, s1.exponentBytes(2), s1.exponentBytes(1))
    out.underflow0 := Mux(msbIsOne, s1.underflows(1), s1.underflows(0))
    out.underflow1 := Mux(msbIsOne, s1.underflows(2), s1.underflows(1))
    out.overflow0 := Mux(msbIsOne, s1.overflows(1), s1.overflows(0))
    out.overflow1 := Mux(msbIsOne, s1.overflows(2), s1.overflows(1))
    out.special := s1.special
    out.specialBits := s1.specialBits
    out
  }

  /** 乘法第三级：复用相同 RNE/FTZ 逻辑，并输出预先保存的零、Inf 或 NaN。 */
  def mulStage3(s2: MulStage2Payload): Bits = {
    val result = Bits(16 bits)
    result := roundAndPack(s2.resultSign, s2.adjustedSig, s2.exponent0, s2.exponent1,
      s2.underflow0, s2.underflow1, s2.overflow0, s2.overflow1)
    when(s2.special) {
      result := s2.specialBits
    }
    result
  }

  /**
    * 沿用原版的三级装配入口，每一级组合计算之后各接一个可反压的寄存器。
    * latency 必须为 3；反压会延长事务的实际等待时间，但不会丢失/重排已经接受的数据。
    * ready 仍沿三级向上游传播，没有在这里插入额外缓冲或计算级。
    */
  def pipeThreeStages[S1 <: Data, S2 <: Data](
      inputStream: Stream[Bf16Operands], outputStream: Stream[Bits],
      stage1Fn: Bf16Operands => S1, stage2Fn: S1 => S2,
      stage3Fn: S2 => Bits, latency: Int): Unit = {
    require(latency == 3)
    val s1Raw = inputStream.translateWith(stage1Fn(inputStream.payload))
    val s1 = stage(s1Raw)
    val s2Raw = s1.translateWith(stage2Fn(s1.payload))
    val s2 = stage(s2Raw)
    val s3 = stage(s2.translateWith(stage3Fn(s2.payload)))
    s3 >> outputStream
  }

  // 以下为优化新增的辅助函数；原有阶段函数仍按原顺序放在上面。
  // 与原版公共辅助函数统一使用 def。Scala 的 private 只控制源码访问权限，不会改变硬件门数或流水深度。

  /**
    * 固定距离的右移并合并 sticky（jam = 把所有丢弃位压到最低位）。
    * 输出最低位来自 value[distance:0] 的 OR：其中 value(distance) 是原本移到 bit0 的位，
    * 更低的位则是被丢弃的位。其余高位用固定切片连接，因此没有动态移位量输入。
    * 这里仅由 coarseAlign/fineAlign 使用 distance=1/2/4/8，且输入宽度均为 11。
    */
  def jamStep(value: UInt, distance: Int): UInt = {
    val width = value.getWidth
    (U(0, distance bits).asBits ## value(width - 1 downto distance + 1).asBits ## value(distance downto 0).orR.asBits).asUInt
  }

  /**
    * 第一级粗对阶：先按 shift(2) 选择是否右移 4，再按 shift(3) 选择是否再右移 8。
    * 总移位为 0/4/8/12，每一步都保留 sticky；shift 的低两位由第二级 fineAlign 处理。
    * 阶差 >= 11 时，第二级直接选 sticky=1，因此本函数不需要处理更高的移位控制位。
    */
  def coarseAlign(sig: UInt, shift: UInt): UInt = {
    val byFour = Mux(shift(2), jamStep(sig, 4), sig)
    Mux(shift(3), jamStep(byFour, 8), byFour)
  }

  /** 第二级细对阶：按低两位再右移 0/1/2/3 位；与粗移位合起来等于原本完整的阶差。 */
  def fineAlign(sig: UInt, shift: UInt): UInt = {
    val byOne = Mux(shift(0), jamStep(sig, 1), sig)
    Mux(shift(1), jamStep(byOne, 2), byOne)
  }

  /**
    * 比较不含符号位的 15 位 BF16 编码；对正规正数，指数/尾数的无符号顺序就是绝对值顺序。
    * 每组 3 位并行算 equal/less，再从高组向低组合并，避免直接写 15 位 < 所形成的宽比较路径。
    * group=0 是最低 3 位，group=4 是最高 3 位；某组 less 只有在所有更高组都相等时才有效。
    * 零/次正规/Inf/NaN 也会经过这个比较，但最后由特殊值结果覆盖，不能拿它代替特殊值判定。
    */
  def magnitudeLess(a: UInt, b: UInt): Bool = {
    val equal = (0 until 5).map { group =>
      !(a(group * 3 + 2 downto group * 3) ^ b(group * 3 + 2 downto group * 3)).orR
    }
    val less = (0 until 5).map { group =>
      val x = a(group * 3 + 2 downto group * 3)
      val y = b(group * 3 + 2 downto group * 3)
      // 从组内最高位向最低位判断：第一处不同必须是 x=0、y=1，才有 x<y。
      (!x(2) && y(2)) ||
        ((x(2) === y(2)) && !x(1) && y(1)) ||
        ((x(2) === y(2)) && (x(1) === y(1)) && !x(0) && y(0))
    }
    (0 until 5).map { group =>
      if(group == 4) less(group)
      else less(group) && (group + 1 until 5).map(equal(_)).reduce(_ && _)
    }.reduce(_ || _)
  }

  /**
    * 返回 (expA + expB - 127 + increment) 的低 8 位，increment 只取 0/1/2。
    * 8 位模运算中 -127 等于 129，所以常数写作 129+increment。
    * 三个加数先用 XOR 求无进位和，用多数函数求进位，再做一次最终加法（carry-save 压缩）。
    * 本函数不负责判断上下溢，调用方用完整的 9 位指数和预先保存边界标志。
    */
  def exponentByte(a: UInt, b: UInt, increment: Int): UInt = {
    val constant = U(129 + increment, 8 bits)
    val sum = a ^ b ^ constant
    val carry = ((a & b) | (a & constant) | (b & constant)) |<< 1
    sum + carry
  }

  /**
    * 一层可反压的 Stream 寄存器，对应一拍计算流水。
    * 空寄存器可以接收数据；已有有效数据时，只有下游 ready 才允许整体更新。
    * 下游阻塞且本级 valid=1 时，source.ready=0，valid 和 payload 都保持原值。
    * 复位只需把 valid 清零，表示没有在途事务；payload 没有有效事务时不应被使用。
    * extract_reset="no" 是 payload 的 Vivado 映射提示；validReg 仍保留 RegInit(False) 的复位。
    */
  def stage[T <: Data](source: Stream[T]): Stream[T] = {
    val result = Stream(cloneOf(source.payload))
    val validReg = RegInit(False)
    val dataReg = Reg(cloneOf(source.payload))
    dataReg.flatten.foreach(_.addAttribute("extract_reset", "no"))
    source.ready := !validReg || result.ready
    when(source.ready) {
      validReg := source.valid
      dataReg := source.payload
    }
    result.valid := validReg
    result.payload := dataReg
    result
  }
}

  /** 原版同名加法封装；位于 optimized 包，可与原版同时编译，接口仍为 input/output Stream。 */
  class Bf16Add(val latency: Int = 3) extends Component {
    val io = new Bundle {
      val input = slave(Stream(Bf16Operands()))
      val output = master(Stream(Bits(16 bits)))
    }
    Bf16Logic.pipeThreeStages(
      io.input,
      io.output,
      Bf16Logic.addStage1,
      Bf16Logic.addStage2,
      Bf16Logic.addStage3,
      latency
    )
  }

  /** 原版同名乘法封装；与加法一样只允许 latency=3，特殊值也经过相同三级握手。 */
  class Bf16Mul(val latency: Int = 3) extends Component {
    val io = new Bundle {
      val input = slave(Stream(Bf16Operands()))
      val output = master(Stream(Bits(16 bits)))
    }
    Bf16Logic.pipeThreeStages(
      io.input,
      io.output,
      Bf16Logic.mulStage1,
      Bf16Logic.mulStage2,
      Bf16Logic.mulStage3,
      latency
    )
  }
