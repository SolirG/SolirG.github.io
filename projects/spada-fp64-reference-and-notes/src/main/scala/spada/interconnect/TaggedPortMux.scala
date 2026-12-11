package spada.interconnect

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// TaggedPortMux：带来源标签的多客户端访存复用器
// 功能说明：
//   1. 请求路径：将 clients 个逻辑客户端合并到 1 个物理缓存端口；在 tag 的高 originBits 位写入客户端编号。
//   2. 响应路径：根据返回应答中 tag 的高 originBits 位解码出原客户端编号，精准路由回对应客户端。
// ============================================================================
class TaggedPortMux(
  clients: Int   = 12,
  tagBits: Int   = 16,
  indexBits: Int = 32
) extends Component {
  // ---------- 1. 参数检查与位宽计算 ----------
  require(clients >= 1, "客户端数量 clients 必须至少为 1")
  val originBits   = log2Up(clients)
  val localTagBits = tagBits - originBits
  require(localTagBits >= 1, "tagBits 必须大于 originBits，以保留客户端本地请求序号")

  // ---------- 2. IO 端口定义 ----------
  val io = new Bundle {
    val requests       = Vec(slave(Stream(MemoryRequest(tagBits, indexBits))), clients)
    val responses      = Vec(master(Stream(MemoryResponse(tagBits))), clients)
    val memoryRequest  = master(Stream(MemoryRequest(tagBits, indexBits)))
    val memoryResponse = slave(Stream(MemoryResponse(tagBits)))
  }

  // ---------- 3. 请求仲裁与响应路由 ----------
  if (clients == 1) {
    io.memoryRequest << io.requests(0)
    io.responses(0)  << io.memoryResponse
  } else {
    val candidateStreams = (0 until clients).map { clientIdx =>
      val taggedReq = Stream(MemoryRequest(tagBits, indexBits))
      taggedReq.valid            := io.requests(clientIdx).valid
      io.requests(clientIdx).ready := taggedReq.ready
      taggedReq.address          := io.requests(clientIdx).address
      taggedReq.write            := io.requests(clientIdx).write
      taggedReq.data             := io.requests(clientIdx).data
      taggedReq.cacheable        := io.requests(clientIdx).cacheable
      taggedReq.isPsum           := io.requests(clientIdx).isPsum
      taggedReq.fiber            := io.requests(clientIdx).fiber
      taggedReq.ownerRow         := io.requests(clientIdx).ownerRow
      taggedReq.tag              := (U(clientIdx, originBits bits) ##
        io.requests(clientIdx).tag(localTagBits - 1 downto 0)).asUInt
      taggedReq
    }

    // 轮询仲裁，transactionLock 确保反压期间不切换当前选中的客户端请求
    io.memoryRequest << StreamArbiterFactory().roundRobin.transactionLock.on(candidateStreams)

    val originClient = io.memoryResponse.tag(tagBits - 1 downto localTagBits)
    io.memoryResponse.ready := False
    for (clientIdx <- 0 until clients) {
      val isTarget = originClient === clientIdx
      io.responses(clientIdx).valid := io.memoryResponse.valid && isTarget
      io.responses(clientIdx).data  := io.memoryResponse.data
      io.responses(clientIdx).error := io.memoryResponse.error
      io.responses(clientIdx).tag   := io.memoryResponse.tag(localTagBits - 1 downto 0).resize(tagBits)
      when(isTarget) {
        io.memoryResponse.ready := io.responses(clientIdx).ready
      }
    }
  }
}
