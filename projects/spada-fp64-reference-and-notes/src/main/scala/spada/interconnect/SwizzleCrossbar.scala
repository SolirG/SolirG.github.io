package spada.interconnect

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// RoutedMemoryRequest / RoutedMemoryResponse：交叉开关内部带源端口编号的访存包
// ============================================================================
case class RoutedMemoryRequest(clients: Int, tagBits: Int = 16, indexBits: Int = 32) extends Bundle {
  val client  = UInt(log2Up(clients) bits)       // 发起请求的源物理端口号 [0 .. clients-1]
  val request = MemoryRequest(tagBits, indexBits) // 完整的原始访存请求载荷
}

case class RoutedMemoryResponse(clients: Int, tagBits: Int = 16) extends Bundle {
  val client   = UInt(log2Up(clients) bits)       // 响应应送回的目标物理端口号 [0 .. clients-1]
  val response = MemoryResponse(tagBits)          // 完整的原始访存响应载荷
}

// ============================================================================
// SwizzleCrossbar：异或地址扰乱交叉开关（对应论文 §4.4 与 Figure 3 Swizzle Crossbar）
// 功能说明：
//   1. 地址扰乱（XOR Swizzling）：去掉缓存行内偏移（offsetBits）得到缓存行号 block，
//      再用 block 的低 bankBits 位与次低 bankBits 位按位异或计算出目标缓存 Bank 编号：
//      bank = block[bankBits-1 : 0] ^ block[2*bankBits-1 : bankBits]
//   2. 请求交换：每个 Bank 通过轮询仲裁器从所有指向该 Bank 的客户端中选出 1 个请求。
//   3. 响应交换：每个客户端通过轮询仲裁器从所有返回给该客户端的 Bank 应答中选出 1 个响应。
// ============================================================================
class SwizzleCrossbar(
  clients: Int   = 16,
  banks: Int     = 16,
  lineWords: Int = 16,
  tagBits: Int   = 16,
  indexBits: Int = 32
) extends Component {
  // ---------- 1. 参数检查与位宽计算 ----------
  require(clients >= 2 && banks >= 2 && isPow2(banks), "banks 必须是 >= 2 的 2 的幂")
  require(lineWords >= 1 && isPow2(lineWords), "每条缓存行的 word 数 lineWords 必须是 2 的幂")

  val bankBits   = log2Up(banks)
  val offsetBits = log2Up(lineWords)

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val requests      = Vec(slave(Stream(MemoryRequest(tagBits, indexBits))), clients)
    val responses     = Vec(master(Stream(MemoryResponse(tagBits))), clients)
    val bankRequests  = Vec(master(Stream(RoutedMemoryRequest(clients, tagBits, indexBits))), banks)
    val bankResponses = Vec(slave(Stream(RoutedMemoryResponse(clients, tagBits))), banks)
  }

  // ---------- 3. 异或地址扰乱函数 ----------
  def targetBankOf(wordAddress: UInt): UInt = {
    val blockIdx = wordAddress >> offsetBits
    blockIdx.resize(bankBits) ^ (blockIdx >> bankBits).resize(bankBits)
  }

  // ---------- 4. 请求方向：Client -> Bank ----------
  for (clientIdx <- 0 until clients) {
    io.requests(clientIdx).ready := False
  }

  for (bankIdx <- 0 until banks) {
    val bankCandidates = (0 until clients).map { clientIdx =>
      val reqStream = Stream(RoutedMemoryRequest(clients, tagBits, indexBits))
      val isHitBank = targetBankOf(io.requests(clientIdx).payload.address) === bankIdx
      reqStream.valid           := io.requests(clientIdx).valid && isHitBank
      reqStream.payload.client  := clientIdx
      reqStream.payload.request := io.requests(clientIdx).payload
      when(isHitBank) {
        io.requests(clientIdx).ready := reqStream.ready
      }
      reqStream
    }
    io.bankRequests(bankIdx) << StreamArbiterFactory().roundRobin.transactionLock.on(bankCandidates)
  }

  // ---------- 5. 响应方向：Bank -> Client ----------
  for (bankIdx <- 0 until banks) {
    io.bankResponses(bankIdx).ready := False
  }

  for (clientIdx <- 0 until clients) {
    val clientCandidates = (0 until banks).map { bankIdx =>
      val rspStream   = Stream(MemoryResponse(tagBits))
      val isHitClient = io.bankResponses(bankIdx).payload.client === clientIdx
      rspStream.valid   := io.bankResponses(bankIdx).valid && isHitClient
      rspStream.payload := io.bankResponses(bankIdx).payload.response
      when(isHitClient) {
        io.bankResponses(bankIdx).ready := rspStream.ready
      }
      rspStream
    }
    io.responses(clientIdx) << StreamArbiterFactory().roundRobin.transactionLock.on(clientCandidates)
  }
}
