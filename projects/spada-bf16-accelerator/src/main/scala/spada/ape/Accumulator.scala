package spada.ape

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Bf16Add

// ============================================================================
// Accumulator：APE 顺序同列流式累加器（对应论文 §4.2 Figure 4 左上 Accumulator）
//   接收 ComparatorTree 吐出的全局严格升序稀疏元素流（相同 col 必紧挨到来）：
//   - EMPTY       ：空闲等待本轮第 1 个有效元素（或直接 flush 全空收工）；
//   - HOLD_CURRENT：握住当前 (row, col) 累加和，同列进 Bf16Add，换列暂存吐旧，flush 标 last 吐出；
//   - WAIT_ADD    ：静等 3 拍 Bf16Add(3) 算出部分和后更新当前值并返回 HOLD_CURRENT；
//   - EMIT_CURRENT：向下游输出已完成元素，若有暂存 nextElemReg 则无缝接班回 HOLD_CURRENT。
// ============================================================================
class Accumulator(
  indexBits: Int        = 32,                                       // 行/列索引位宽（默认 32 bit）
  taskBits: Int         = 16,                                       // 任务编号位宽（默认 16 bit）
  val adderLatency: Int = 3                                         // BF16 加法器级数（带 val 便于外部读取）
) extends Component {
  require(adderLatency >= 1, "Accumulator 加法器流水级数至少为 1")   // 编译期断言：流水级数至少为 1

  val io = new Bundle {
    val input  = slave(Stream(SparseElement(indexBits, taskBits)))  // 上游输入流（来自比较树的升序元素）
    val output = master(Stream(SparseElement(indexBits, taskBits))) // 下游输出流（已合并同列且标好 last）
    val start  = in(Bool())                                         // 新一轮归并启动脉冲（复位内部标志）
    val flush  = in(Bool())                                         // 抽干信号（8 路排空后触发吐出末项）
    val done   = out(Bool())                                        // 本轮归并全部吐完完成标志
    val idle   = out(Bool())                                        // 状态机处于 EMPTY 空闲状态指示
  }

  object AccState extends SpinalEnum {                              // 定义 4 状态有限状态机枚举（2 bit 编码）
    val EMPTY, HOLD_CURRENT, WAIT_ADD, EMIT_CURRENT = newElement()  // 空闲 / 握当前项 / 等加法 / 吐结果
  }

  val stateReg        = RegInit(AccState.EMPTY)                     // 当前状态机寄存器（复位为 EMPTY）
  val currentElemReg  = Reg(SparseElement(indexBits, taskBits))     // 当前握在手里正在累加的元素寄存器
  val nextElemReg     = Reg(SparseElement(indexBits, taskBits))     // 换列时用来暂存新元素的接班寄存器
  val hasNextElemReg  = RegInit(False)                              // 标记 nextElemReg 里是否暂存了待接班新数
  val flushPendingReg = RegInit(False)                              // 锁存外部抽干脉冲（防忙状态漏接单拍 flush）
  val completedReg    = RegInit(False)                              // 本轮全部完成标志寄存器（驱动 io.done）

  val bfAdder = new Bf16Add(adderLatency)                           // 例化 Lab 01 的 3 拍 BF16 加法器

  val isSameKey =
    (io.input.row  === currentElemReg.row)  &&                      // 新来元素与当前元素同行
    (io.input.task === currentElemReg.task) &&                      // 且同任务
    (io.input.col  === currentElemReg.col)                          // 且同列（三者全等才合并相加）

  def loadIntoCurrent(elem: SparseElement): Unit = {                // 辅助过程：把新元素装入当前寄存器
    currentElemReg.row   := elem.row                                // 载入行号
    currentElemReg.task  := elem.task                               // 载入任务号
    currentElemReg.col   := elem.col                                // 载入列号
    currentElemReg.value := elem.value                              // 载入 16 位 BF16 数值
    currentElemReg.last  := False                                   // 新载入项默认先清零 last，吐出时再定
  }

  // ---------- 默认输出与加法器连线（各状态分支内按需覆盖） ----------
  io.input.ready          := False                                  // 默认暂停接收上游输入
  io.output.valid         := stateReg === AccState.EMIT_CURRENT     // 仅在 EMIT_CURRENT 状态向下游吐出
  io.output.payload       := currentElemReg                         // 出口载荷固定连当前元素寄存器
  bfAdder.io.input.valid  := False                                  // 默认不向 BF16 加法器送新数
  bfAdder.io.input.a      := currentElemReg.value                   // 加法器 a 口固定接当前累加和
  bfAdder.io.input.b      := io.input.value                         // 加法器 b 口固定接新到元素的数值
  bfAdder.io.output.ready := stateReg === AccState.WAIT_ADD         // 仅在 WAIT_ADD 状态接收加法器输出
  io.done                 := completedReg                           // 透传完成标志
  io.idle                 := stateReg === AccState.EMPTY            // 处于 EMPTY 即对外报告空闲

  when(io.flush) {                                                  // 只要外部拉高过一次抽干信号
    flushPendingReg := True                                         // 立刻锁存进寄存器，防忙态错过
  }

  // ---------- 4 状态核心流转逻辑 ----------
  switch(stateReg) {
    is(AccState.EMPTY) {                                            // ① 空闲等待首项（或全空直接收工）
      io.input.ready := !flushPendingReg && !io.flush && !completedReg // 未抽干且未完工时允许接第 1 个数
      when(io.input.fire) {                                         // 收到本轮第 1 个元素
        loadIntoCurrent(io.input.payload)                           // 装入 currentElemReg
        stateReg := AccState.HOLD_CURRENT                           // 切入 HOLD_CURRENT 握住该数
      }
      when(flushPendingReg || io.flush) {                           // 若 8 路全空直接抽干（无任何输入）
        completedReg := True                                        // 不吐假数据，直接拉高完成灯 done
      }
    }

    is(AccState.HOLD_CURRENT) {                                     // ② 手里握着当前累加和，偷看下一输入
      when(flushPendingReg || io.flush) {                           // 岔路 A：已收到抽干信号
        currentElemReg.last := True                                 // 给手里最后一项打上行尾标志 last=True
        stateReg            := AccState.EMIT_CURRENT                // 切去吐出最后一项
      } otherwise {
        when(isSameKey) {                                           // 岔路 B：新元素坐标相同（同列连加）
          bfAdder.io.input.valid := io.input.valid                  // 把新元素直送 BF16 加法器
          io.input.ready         := bfAdder.io.input.ready          // 用加法器入口 ready 控制上游握手
          when(io.input.fire) {                                     // 握手成交送入加法器
            stateReg := AccState.WAIT_ADD                           // 切去 WAIT_ADD 静等 3 拍和
          }
        } otherwise {                                               // 岔路 C：新元素换列/换行/换任务
          io.input.ready := True                                    // 立刻签收新元素（存进暂存格）
          when(io.input.fire) {                                     // 签收成交当拍
            nextElemReg         := io.input.payload                 // 新元素放进下一格暂存寄存器防丢数
            hasNextElemReg      := True                             // 标记暂存格已有接班新数
            currentElemReg.last := (io.input.row =/= currentElemReg.row) || (io.input.task =/= currentElemReg.task) // 跨行或跨任务则旧项标 last=True
            stateReg            := AccState.EMIT_CURRENT            // 切去 EMIT_CURRENT 吐出旧结果
          }
        }
      }
    }

    is(AccState.WAIT_ADD) {                                         // ③ 等待 3 拍 BF16 加法器出结果
      when(bfAdder.io.output.fire) {                                // 加法器吐出新累加和
        currentElemReg.value := bfAdder.io.output.payload           // 更新当前元素的 16 位 BF16 数值
        stateReg             := AccState.HOLD_CURRENT               // 回到 HOLD_CURRENT 继续看下一项
      }
    }

    is(AccState.EMIT_CURRENT) {                                     // ④ 向下游吐出已算完的当前元素
      when(io.output.fire) {                                        // 下游 ready=1 成功收走当前元素
        when(hasNextElemReg) {                                      // 若暂存格里躺着换列时接住的新数
          loadIntoCurrent(nextElemReg)                              // 零气泡提拔为新的 currentElemReg
          hasNextElemReg := False                                   // 清空暂存标志
          stateReg       := AccState.HOLD_CURRENT                   // 无缝切回 HOLD_CURRENT 继续累加
        } otherwise {                                               // 无暂存新数（说明刚吐出的是抽干末项）
          stateReg := AccState.EMPTY                                // 回到 EMPTY 空闲态
          when(flushPendingReg || io.flush) {                       // 确认处于抽干收尾流程
            completedReg := True                                    // 点亮本轮完成灯 done
          }
        }
      }
    }
  }

  // ---------- 末尾启动复位（利用 SpinalHDL 后赋值胜出规则，一键覆盖清零） ----------
  when(io.start) {                                                  // 外部拉高新一轮启动脉冲
    assert(stateReg === AccState.EMPTY, "Accumulator 启动时必须处于 EMPTY 空闲状态") // 仿真纪律检查
    stateReg        := AccState.EMPTY                               // 状态保持/复位为 EMPTY
    hasNextElemReg  := False                                        // 清空暂存标志
    flushPendingReg := False                                        // 清空抽干锁存标志
    completedReg    := False                                        // 熄灭上一轮完成灯 done
  }
}
