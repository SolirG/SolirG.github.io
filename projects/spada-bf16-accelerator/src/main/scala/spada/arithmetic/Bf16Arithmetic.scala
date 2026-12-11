package spada.arithmetic

import spinal.core._
import spinal.lib._

case class Bf16Operands() extends Bundle {
  val a = Bits(16 bits)
  val b = Bits(16 bits)
}

case class AddStage1Payload() extends Bundle {
  val aSign = Bool()
  val bSign = Bool()
  val largeSign = Bool() //绝对值较大数的符号位
  val sameSign = Bool()
  val largeExp = SInt(10 bits) //为什么是10位
  val expDiff = UInt(8 bits)
  val largeSig11 = UInt(11 bits)
  val smallSig11 = UInt(11 bits)
  val specialInf = Bool()
  val specialInfSign = Bool()
  val specialNaN = Bool()
}

case class AddStage2Payload() extends Bundle {
  val resultSign = Bool()
  val normalizedSig = UInt(11 bits)
  val normalizedExp = SInt(10 bits) //为什么是10位
  val specialInf = Bool()
  val specialInfSign = Bool()
  val specialNaN = Bool()
}

case class MulStage1Payload() extends Bundle {
  val resultSign = Bool()
  val sigA = UInt(8 bits)
  val sigB = UInt(8 bits)
  val biasedExpBase = SInt(10 bits) //预指数相加 expA + expB - 127
  val specialZero = Bool()
  val specialInf = Bool()
  val specialNaN = Bool()
}

case class MulStage2Payload() extends Bundle {
  val resultSign = Bool()
  val adjustedSig = UInt(11 bits)
  val adjustedExp = SInt(10 bits)
  val specialZero = Bool()
  val specialInf = Bool()
  val specialNaN = Bool()
}

object Bf16Logic {
  val canonicalNaN = 0x7fc0

  def flushSubnormal (rawBits: Bits): Bits = {
    val expIsZero = rawBits(14 downto 7) === 0
    Mux(expIsZero,rawBits.msb ## B(0, 15 bits),rawBits) //保留最高位 并将后15位全部置为0
  }

  def isZero (rawBits: Bits): Bool = {
    rawBits(14 downto 0) === 0
  }

  def isInf (rawBits: Bits): Bool = {
    (rawBits (14 downto 7).andR) && (rawBits ( 6 downto 0) === 0)
  }

  def isNaN (rawBits: Bits): Bool = {
    (rawBits (14 downto 7).andR) && (rawBits (6 downto 0 ) =/= 0)//downto 返回的是什么
  }

  def shiftRightWithStick(value: UInt, shiftAmount: UInt): UInt = {
    val width = value.getWidth
    val maxShiftBits = log2Up(width + 1) //解释 
    val clippedShift = Mux(shiftAmount >= width, U(width,maxShiftBits bits),shiftAmount.resize(maxShiftBits))
    val shiftedValue = value |>> clippedShift
    val droppedValue = value |<< (U(width,maxShiftBits bits) - clippedShift)
    val stickBits = droppedValue.orR
    (shiftedValue(width - 1 downto 1).asBits ## (stickBits || shiftedValue(0))).asUInt
  }

  def roundAndPack(sign: Bool, significand11: UInt, biasedExponent: SInt): Bits = {
    val retained8 = significand11(10 downto 3)
    val guardBit = significand11(2)
    val roundBit = significand11(1)
    val stickyBits = significand11(0)
    val roundIncrement = guardBit && (roundBit || stickyBits || significand11(3))
    val rounded9 = retained8.resize(9) + roundIncrement.asUInt.resize(9)
    val carryOut = rounded9.msb
    val finalExponent = biasedExponent + carryOut.asUInt.resize(10).asSInt
    val finalSignificand = Mux(carryOut,rounded9(8 downto 1),rounded9(7 downto 0))
    
    val packed = Bits(16 bits)
    packed := sign ## finalExponent.asUInt.resize(8).asBits ## finalSignificand (6 downto 0).asBits
    when((!finalSignificand.msb) || (finalExponent <= 0)) {
      packed := sign ## B(0, 15 bits)
    }
    when(finalExponent >= 255) {
      packed := sign ## B(0x7f80, 15 bits)
    }
    packed
  }

//////////////////////////////////////////////////////////////////////////////////////////////////////////////////////
  def addStage1(ops: Bf16Operands): AddStage1Payload = {
    val out = AddStage1Payload ()
    val a = flushSubnormal(ops.a)
    val b = flushSubnormal(ops.b)
    val aSign = a.msb
    val bSign = b.msb
    val aInf =  isInf(a)
    val bInf = isInf(b)
    val aNaN = isNaN(a)
    val bNaN = isNaN(b)
    val infMinusInf = aInf && bInf && (aSign =/= bSign)
    val aLessThanB = a(14 downto 0).asUInt < b(14 downto 0).asUInt
    val large = Mux(aLessThanB,b,a)
    val small = Mux(aLessThanB,a,b)
    val largeExpRaw = large(14 downto 7).asUInt
    val smallExpRaw = small(14 downto 7).asUInt

    out.aSign := aSign
    out.bSign := bSign
    out.largeSign := large.msb
    out.sameSign := aSign === bSign
    out.largeExp := largeExpRaw.resize(10).asSInt
    out.expDiff := largeExpRaw - smallExpRaw
    out.largeSig11 := (!isZero(large) ## large(6 downto 0) ## B(0,3 bits)).asUInt
    out.smallSig11 := (!isZero(small) ## small(6 downto 0) ## B(0,3 bits)).asUInt
    out.specialInf := (aInf || bInf) && !infMinusInf && !aNaN && !bNaN
    out.specialInfSign := Mux(aInf,aSign,bSign)
    out.specialNaN := aNaN || bNaN || infMinusInf
    out
  }

  def addStage2(s1: AddStage1Payload): AddStage2Payload = {
    val out = AddStage2Payload()
    val alignedSmall = shiftRightWithStick(s1.smallSig11,s1.expDiff)
    val rawSum12 = Mux(s1.sameSign,s1.largeSig11.resize(12) + alignedSmall.resize(12),s1.largeSig11.resize(12) - alignedSmall.resize(12))
    val carry = rawSum12.msb
    val carryShifted = (rawSum12(11 downto 2).asBits ## (rawSum12(1) || rawSum12(0))).asUInt
    val afterCarry = Mux(carry,carryShifted,rawSum12(10 downto 0))
    val expAfterAdd = s1.largeExp + carry.asUInt.resize(10).asSInt
    val exactZero = afterCarry === 0
    val leadingZeros = CountLeadingZeroes(afterCarry.asBits)
    val normalizedsig = afterCarry |<< leadingZeros
    val normalizedExp = expAfterAdd - leadingZeros.resize(10).asSInt
    out.resultSign := Mux(exactZero,s1.aSign && s1.bSign,s1.largeSign)
    out.normalizedSig := normalizedsig
    out.normalizedExp := normalizedExp
    out.specialInf := s1.specialInf
    out.specialInfSign := s1.specialInfSign
    out.specialNaN := s1.specialNaN
    out
  }

  def addStage3 (s2: AddStage2Payload): Bits = {
    val result = Bits(16 bits)
    result := roundAndPack(s2.resultSign, s2.normalizedSig, s2.normalizedExp)
    when(s2.specialInf) {
      result := s2.specialInfSign ## B(0x7f80, 15 bits)
    }
    when(s2.specialNaN){
      result := B(canonicalNaN, 16 bits)
    }
    result
  }

  def mulStage1(ops: Bf16Operands): MulStage1Payload = {
    val out = MulStage1Payload()
    val a = flushSubnormal(ops.a)
    val b = flushSubnormal(ops.b)
    val expA = a(14 downto 7).asUInt
    val expB = b(14 downto 7).asUInt
    val aZero = isZero(a)
    val bZero = isZero(b)
    val aInf = isInf(a)
    val bInf = isInf(b)
    val aNaN = isNaN(a)
    val bNaN = isNaN(b)
    val zeroTimesInf = (aZero && bInf) || (bZero && aInf)
    val anyNaN = aNaN || bNaN || zeroTimesInf
    out.resultSign := a(15) ^ b(15)
    out.sigA := ((expA =/= 0) ## a(6 downto 0)).asUInt
    out.sigB := ((expB =/= 0) ## b(6 downto 0)).asUInt
    out.biasedExpBase := expA.resize(10).asSInt + expB.resize(10).asSInt - S(127, 10 bits)
    out.specialZero := (aZero || bZero) && !anyNaN
    out.specialInf := (aInf || bInf) && !anyNaN
    out.specialNaN := anyNaN
    out
  }

  def mulStage2(s1:MulStage1Payload): MulStage2Payload = {
    val out = MulStage2Payload()
    val product16 = s1.sigA * s1.sigB
    val msbIsOne = product16.msb
    val compactWhenCarry = (product16(15 downto 6).asBits ## product16 (5 downto 0 ).orR).asUInt
    val compactNoCarry = (product16(14 downto 5).asBits ## product16 (4 downto 0 ).orR).asUInt
    out.resultSign := s1.resultSign
    out.adjustedExp := s1.biasedExpBase + msbIsOne.asUInt.resize(10).asSInt
    out.adjustedSig := Mux(msbIsOne,compactWhenCarry,compactNoCarry)
    out.specialZero := s1.specialZero
    out.specialInf := s1.specialInf
    out.specialNaN := s1.specialNaN
    out
  }

  def mulStage3(s2:MulStage2Payload): Bits = {
    val result = Bits(16 bits)
    result := roundAndPack(s2.resultSign,s2.adjustedSig,s2.adjustedExp)
    when(s2.specialZero) {
      result := s2.resultSign ## B(0,15 bits)
    }
    when(s2.specialInf) {
      result := s2.resultSign ## B(0x7f80, 15 bits)
    }
    when(s2.specialNaN) {
      result := B(canonicalNaN, 16 bits)
    }
    result
  }

  def pipeThreeStages[S1 <: Data, S2 <: Data] (
    inputStream: Stream[Bf16Operands],
    outputStream: Stream[Bits],
    stage1Fn: Bf16Operands => S1,
    stage2Fn: S1 => S2,
    stage3Fn: S2 => Bits,
    latency: Int): Unit = {
      require(latency >= 1)
      val s1Raw = inputStream.translateWith(stage1Fn(inputStream.payload))
      val s1 = if (latency >= 2) s1Raw.m2sPipe() else s1Raw
      val s2Raw = s1.translateWith(stage2Fn(s1.payload))
      val s2 = if (latency >= 3) s2Raw.m2sPipe() else s2Raw
      var s3 = s2.translateWith(stage3Fn(s2.payload)).m2sPipe()
      for (_ <- 3 until latency) {
        s3 = s3.m2sPipe()
      }
      s3 >> outputStream
  }
}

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





























