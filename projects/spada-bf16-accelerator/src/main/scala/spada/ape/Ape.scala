package spada.ape

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// Ape：8 路归并加法处理单元核心（Addition Processing Element，对应论文 Figure 4 左上）
//   1. 为 8 路升序输入流各配 1 格队首寄存器（headSlots）。
//   2. 全员到齐栅栏 allUnfinishedHaveHead = (headValidReg | streamEndedReg).andR：
//      未结束的路必须全亮出队首才允许启动 ComparatorTree，严防快路抢跑乱序。
//   3. 1 拍在途锁 winnerPendingReg 防止比较树出口锁存空窗期内重复送入同一批队首；
//      每次比较树吐出赢家后只清空赢家路 headValid 并补入下一项，同时交给 Accumulator 累加。
// ============================================================================
class Ape(
  val radix: Int = 8,                                               // 归并输入路数（默认 8 路，须为 2 的幂）
  indexBits: Int = 32,                                              // 行/列索引位宽（默认 32 bit）
  taskBits: Int  = 16                                               // 任务编号位宽（默认 16 bit）
) extends Component {
  require(radix > 0 && isPow2(radix), "APE 归并路数 radix 必须是 2 的幂") // 编译期断言：路数必须为 2 的幂

  val io = new Bundle {
    val inputs        = Vec(slave(Stream(SparseElement(indexBits, taskBits))), radix) // 8 路已排好序的部分和输入流
    val start         = in(Bool())                                  // 启动新一轮多路归并脉冲
    val inputComplete = in(Bits(radix bits))                        // 静态/动态空路与结束掩码（1=该路无数据/已结束）
    val output        = master(Stream(SparseElement(indexBits, taskBits)))            // 归并累加后的单路有序输出流
    val done          = out(Bool())                                 // 本轮归并全部输出完毕标志
    val idle          = out(Bool())                                 // APE 彻底空闲可接新任务指示
  }

  val activeReg        = RegInit(False)                             // APE 运行中状态标志寄存器
  val headSlots        = Vec.fill(radix)(Reg(SparseElement(indexBits, taskBits)))     // 8 格各自独立的队首暂存寄存器
  val headValidReg     = RegInit(B(0, radix bits))                  // 8 位标志：哪几格队首当前存着待比元素
  val streamEndedReg   = RegInit(B(0, radix bits))                  // 8 位标志：哪几条输入流已经结束/为空
  val winnerPendingReg = RegInit(False)                             // 1 拍在途锁：比较树内已有未交接赢家时为 True

  val comparator  = new ComparatorTree(radix, indexBits, taskBits)  // 例化 8 路 3 层二叉比较树（含 1 拍出口锁存）
  val accumulator = new Accumulator(indexBits, taskBits, adderLatency = 3)            // 例化 4 状态 3 拍 BF16 顺序累加器

  // ---------- 1. 全员到齐闸门与比较树入口控制 ----------
  val allUnfinishedHaveHead = (headValidReg | streamEndedReg).andR  // 8 路全满足“有队首 或 已结束”才为 True
  comparator.io.input.valid := activeReg && allUnfinishedHaveHead && headValidReg.orR && !winnerPendingReg // 4 条件齐备才放 1 批进比较树
  comparator.io.input.mask  := headValidReg                         // 把当前 8 格有效掩码交给比较树

  when(activeReg) {                                                 // 运行期间支持动态报空（按位或永久锁住）
    streamEndedReg := streamEndedReg | io.inputComplete             // 外部某拍拉高 inputComplete(i) 即记住该路结束
  }

  // ---------- 2. 8 路队首入槽、末项识别与“只清赢家那一格” ----------
  for (i <- 0 until radix) {                                        // 展开 8 条输入通道的队首管理逻辑
    comparator.io.input.items(i) := headSlots(i)                    // 第 i 格队首直连比较树第 i 路输入
    io.inputs(i).ready           := activeReg && !headValidReg(i) && !streamEndedReg(i) // 运行中、本格空、且本路未结束才要新数

    when(io.inputs(i).fire) {                                       // 第 i 路握手收到 1 个新元素
      headSlots(i)    := io.inputs(i).payload                       // 写入第 i 格队首暂存寄存器
      headValidReg(i) := True                                       // 点亮第 i 格队首有效标志
      when(io.inputs(i).last) {                                     // 若该元素已带行尾 last=True
        streamEndedReg(i) := True                                   // 标记第 i 路不再要新数（但本项仍留在队首待比）
      }
    }

    when(comparator.io.output.fire && (comparator.io.output.winnerIndex === i)) { // 比较树出口交接赢家且正是第 i 路
      headValidReg(i) := False                                      // 只清空赢家第 i 格队首，下拍自动补入下一项
    }
  }

  when(comparator.io.input.fire)  { winnerPendingReg := True  }     // 放进 1 批立刻上锁，防止下拍重复比同一批队首
  when(comparator.io.output.fire) { winnerPendingReg := False }     // 赢家交给累加器并清空对应格后立刻解锁

  // ---------- 3. 比较树出口接累加器入口 ----------
  accumulator.io.input.valid := comparator.io.output.valid          // 传递胜出元素有效信号
  accumulator.io.input.row   := comparator.io.output.element.row    // 传递行号
  accumulator.io.input.task  := comparator.io.output.element.task   // 传递任务号
  accumulator.io.input.col   := comparator.io.output.element.col    // 传递列号
  accumulator.io.input.value := comparator.io.output.element.value  // 传递 16 位 BF16 数值
  accumulator.io.input.last  := False                               // 输入流的旧 last 清零，由累加器重新统一标注
  comparator.io.output.ready := accumulator.io.input.ready          // 累加器反压回传给比较树出口

  // ---------- 4. 5 重排空判据、抽干触发与顶层启停闭环 ----------
  val allStreamsDrained =
    activeReg && streamEndedReg.andR &&                             // ① 运行中 && ② 8 路全已结束
    !headValidReg.orR && !winnerPendingReg && !comparator.io.output.valid // ③ 队首全空 && ④ 树内无在途 && ⑤ 树出口已空

  accumulator.io.flush := allStreamsDrained                         // 5 条件全满足时向累加器发抽干收工信号
  accumulator.io.start := io.start && !activeReg && accumulator.io.idle // 空闲态收到启动脉冲时同步复位累加器
  io.output            << accumulator.io.output                     // 累加器输出流直连 APE 顶层输出
  io.done              := activeReg && accumulator.io.done          // 运行中且累加器收工即拉高顶层 done
  io.idle              := !activeReg && accumulator.io.idle         // 未运行且累加器空闲即对外报告空闲

  when(io.done) {                                                   // 本轮归并彻底收工
    activeReg := False                                              // 熄灭运行标志，回到 idle 准备下轮复用
  }
  when(io.start) {                                                  // 收到新一轮归并启动脉冲
    assert(io.idle, "APE 启动时必须处于完全空闲状态")                // 仿真纪律检查：必须空闲后才能重启
    activeReg        := True                                        // 进入运行态
    headValidReg     := 0                                           // 清空 8 格队首有效位
    streamEndedReg   := io.inputComplete                            // 加载本轮初始静态空路掩码
    winnerPendingReg := False                                       // 复位在途锁
  }
}
