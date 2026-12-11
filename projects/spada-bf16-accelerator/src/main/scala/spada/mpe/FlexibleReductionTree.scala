package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Bf16Add

// ============================================================================
// ReductionStep：可重构 4 层归约树单级流水线的“陪跑数据包”
// 作用：Bf16Add 算完要等 adderLatency（默认 3）拍，但只接收两个 16 位 BF16 数值；
//      其余 3 拍后要用的上下文全打包在这里，走等长 3 级 m2sPipe() 同步汇合。
// ============================================================================
case class ReductionStep(
  indexBits: Int = 32,                                              // 矩阵行/列号位宽（默认 32 bit）
  taskBits: Int  = 16,                                              // 窗口任务编号位宽（默认 16 bit）
  nodeCount: Int = 8                                                // 本层节点数（第 0..3 层为 8/4/2/1）
) extends Bundle {
  val batch      = BitonicOutput(indexBits, taskBits)               // 本层 16 槽数据与已清零左槽后的 mask
  val combine    = Bits(nodeCount bits)                             // 各节点是否真正发生合并（1 bit/节点）
  val targetSlot = Vec(UInt(4 bits), nodeCount)                     // 各节点累加和回填槽号（0..15，4 bit）
  val mergedLast = Bits(nodeCount bits)                             // 各节点合并后的 last（任一方为 1 即 1）
}

// ============================================================================
// FlexibleReductionTree：4 层 15 核 BF16 可重构归约树（对应论文 Figure 4 & 5）
//   1. 共 4 层二叉树：spanWidth = 2 -> 4 -> 8 -> 16，节点数 8 -> 4 -> 2 -> 1（共 15 颗 Bf16Add）。
//   2. 每节点左半区找“最靠右有效槽” leftRep，右半区找“最靠左有效槽” rightRep。
//   3. 两边有效、未跨组（beta >= spanWidth/2）且 (row,task,col) 相同时：和写回 rightRep，清零 leftRep。
// ============================================================================
class FlexibleReductionTree(
  indexBits: Int        = 32,                                       // 行/列索引位宽（默认 32 bit）
  taskBits: Int         = 16,                                       // 任务号位宽（默认 16 bit）
  val adderLatency: Int = 3                                         // 加法器级数（带 val 供仿真读 dut.adderLatency）
) extends Component {
  require(adderLatency >= 1, "归约树 BF16 加法器流水线级数必须至少为 1") // 编译期断言：阻止 <= 0 级流水线

  val io = new Bundle {
    val input  = slave(Stream(BitonicOutput(indexBits, taskBits)))  // 上游输入流（排好序的 16 槽 + beta）
    val output = master(Stream(BitonicOutput(indexBits, taskBits))) // 下游输出流（累加完且重标 last 的 16 槽）
    val idle   = out(Bool())                                        // 空闲信号：入口无输入且 4 层全空时为 True
  }

  def hasSamePosition(a: SparseElement, b: SparseElement): Bool =   // 判定两元素是否落在输出矩阵同一坐标
    (a.row === b.row) && (a.task === b.task) && (a.col === b.col)   // 同行、同任务、同列三者全等才可相加

  // ---------- 0. 入口 beta 合法性闸门（仅放行 beta ∈ {1, 2, 4, 8}） ----------
  val isLegalBeta =
    (io.input.beta === 1) || (io.input.beta === 2) ||               // 合法配置：beta 为 1 或 2
    (io.input.beta === 4) || (io.input.beta === 8)                  // 或为 4 或 8（其余视为非法）

  val entryStream = Stream(BitonicOutput(indexBits, taskBits))      // 内部入口中转流（第 0 层起点）
  entryStream.valid   := io.input.valid && isLegalBeta              // beta 合法才允许放进归约树
  entryStream.payload := io.input.payload                           // 载荷线束直连
  io.input.ready      := entryStream.ready && isLegalBeta           // beta 合法才向上游回 ready 成交

  // ---------- 1. 串联 4 层可变边界二叉树（spanWidth = 2, 4, 8, 16） ----------
  val stageValidFlags = Vec(Bool(), 4)                              // 4 根状态线，记录第 0..3 层是否有在途批次
  var currentStage    = entryStream                                 // 当前层输入流（每层末尾更新为本层输出流）

  for ((spanWidth, levelIdx) <- Seq(2, 4, 8, 16).zipWithIndex) {    // 按层展开 4 级归约树：(2,0)..(16,3)
    val nodeCount    = 16 / spanWidth                               // 本层节点数：8 -> 4 -> 2 -> 1
    val preparedStep = Stream(ReductionStep(indexBits, taskBits, nodeCount)) // 本层送入陪跑线的内部流

    preparedStep.batch.beta := currentStage.beta                    // 透传当前层的 beta 进陪跑包
    for (i <- 0 until 16) {                                         // 展开 16 槽基础字段连线
      preparedStep.batch.items(i)  := currentStage.items(i)         // 先原样带入 16 槽元素（出口再覆盖合并项）
      preparedStep.batch.source(i) := currentStage.source(i)        // 原样带入 16 槽原通道号
    }

    val removeMask = Vec(Bool(), 16)                                // 16 槽清零标志：被合走的左槽置 True

    // 例化本层 nodeCount 颗 Bf16Add，并搭出左右代表槽寻址与同组合并判定逻辑
    val levelAdders = (0 until nodeCount).map { nodeIdx =>          // 遍历本层每个二叉树节点
      val startSlot = nodeIdx * spanWidth                           // 本节点管辖区间起点（含）
      val midSlot   = startSlot + spanWidth / 2                     // 左右半区分界：左[start,mid) 右[mid,end)
      val endSlot   = startSlot + spanWidth                         // 本节点管辖区间终点（不含）

      var leftRep = U(startSlot, 4 bits)                            // 左代表槽初值（若左半全空会被 leftHasValid 拦截）
      for (i <- startSlot until midSlot) {                          // 左半区正向扫描：后赋值优先，留下最靠右有效槽
        leftRep = Mux(currentStage.mask(i), U(i, 4 bits), leftRep)  // 槽 i 有效就更新为 i，否则保持原值
      }

      var rightRep = U(midSlot, 4 bits)                             // 右代表槽初值（若右半全空会被 rightHasValid 拦截）
      for (i <- (midSlot until endSlot).reverse) {                  // 右半区逆向扫描：低位最后覆盖，留下最靠左有效槽
        rightRep = Mux(currentStage.mask(i), U(i, 4 bits), rightRep)// 槽 i 有效就更新为 i，否则保持原值
      }

      val leftHasValid  = currentStage.mask(midSlot - 1 downto startSlot).orR // 左半区至少有 1 个有效槽
      val rightHasValid = currentStage.mask(endSlot - 1 downto midSlot).orR   // 右半区至少有 1 个有效槽

      val withinSameGroup = currentStage.beta >= (spanWidth / 2)    // 组宽防火墙：spanWidth <= 2*beta 才未跨组
      val shouldCombine =
        leftHasValid && rightHasValid && withinSameGroup &&         // 左右均有效、未跨当前 beta 组边界
        hasSamePosition(currentStage.items(leftRep), currentStage.items(rightRep)) // 且 (row,task,col) 全相同

      preparedStep.combine(nodeIdx)    := shouldCombine             // 记录本节点 3 拍后是否需要覆盖回填
      preparedStep.targetSlot(nodeIdx) := rightRep                  // 记录结果应写回右半区哪一个槽号
      preparedStep.mergedLast(nodeIdx) :=                           // 合并后的 last：左右任一方带 last 则继承
        currentStage.items(leftRep).last || currentStage.items(rightRep).last

      for (i <- startSlot until endSlot) {                          // 生成本节点槽位的清零掩码
        removeMask(i) := (if (i < midSlot) shouldCombine && (leftRep === i) else False) // 仅清左半 leftRep；右半编期接死 False
      }

      val bfAdder = new Bf16Add(latency = adderLatency)             // 例化 1 颗 Lab 01 BF16 加法器（默认 3 拍）
      bfAdder.io.input.payload.a := currentStage.items(leftRep).value  // 取出左代表槽 16 位 BF16 送给 a 口
      bfAdder.io.input.payload.b := currentStage.items(rightRep).value // 取出右代表槽 16 位 BF16 送给 b 口
      bfAdder                                                       // 返回该加法器实例收集进 levelAdders
    }

    // ---------- 1a. 入口多路 Fork 互锁：陪跑线与全部加法器同 ready 才放行 ----------
    val allInputsReady =
      preparedStep.ready && levelAdders.map(_.io.input.ready).reduce(_ && _) // 全支路 ready 相与得总开关

    currentStage.ready := allInputsReady                            // 向上一层回馈总就绪信号
    preparedStep.valid := currentStage.valid && allInputsReady      // 互锁：全 ready 才送陪跑线（防偷跑）
    for (bfAdder <- levelAdders) {                                  // 遍历本层所有加法器
      bfAdder.io.input.valid := currentStage.valid && allInputsReady// 互锁：全 ready 才送加法器（严防错拍）
    }

    for (i <- 0 until 16) {                                         // 更新陪跑包里的 16 位有效掩码
      preparedStep.batch.mask(i) := currentStage.mask(i) && !removeMask(i) // 原有效且未被清零才保留有效
    }

    // ---------- 1b. 元数据陪跑延迟线：串联 adderLatency（默认 3）级 m2sPipe() ----------
    var pipedMetadata = preparedStep                                // 陪跑延迟线起点
    for (_ <- 0 until adderLatency) {                               // 插入与 Bf16Add 等长的流水级数
      pipedMetadata = pipedMetadata.m2sPipe()                       // 每级生成带 valid/ready 反压的寄存器
    }

    // ---------- 1c. 出口多路 Join 汇合：等陪跑线与全部加法器到齐后合体 ----------
    val nextStage       = Stream(BitonicOutput(indexBits, taskBits))// 本层输出流（接给下一层当 currentStage）
    val allOutputsValid =
      pipedMetadata.valid && levelAdders.map(_.io.output.valid).reduce(_ && _) // 全支路出口均有效才到齐
    val inFlightReg     = RegInit(U(0, log2Up(adderLatency + 1) bits))         // 在途批次计数（0..3，2 bit）

    nextStage.valid     := allOutputsValid                          // 全员到齐后向下一层拉高 valid
    nextStage.payload   := pipedMetadata.batch                      // 先把陪跑包整包作为默认输出
    pipedMetadata.ready := nextStage.ready && allOutputsValid       // Join 互锁：同步消费陪跑线

    when(currentStage.fire && !nextStage.fire) {                    // 本拍只进不出
      inFlightReg := inFlightReg + 1                                // 在途批次数 +1
    } elsewhen (!currentStage.fire && nextStage.fire) {             // 本拍只出不进
      inFlightReg := inFlightReg - 1                                // 在途批次数 -1
    }
    stageValidFlags(levelIdx) := inFlightReg =/= 0                  // 非 0 表示本层流水内仍有在途批次

    for ((bfAdder, nodeIdx) <- levelAdders.zipWithIndex) {          // 遍历本层每颗加法器出口
      bfAdder.io.output.ready := nextStage.ready && allOutputsValid // Join 互锁：同步消费加法器输出
      for (i <- 0 until 16) {                                       // 扫描 16 槽匹配本节点目标回填槽
        when(pipedMetadata.combine(nodeIdx) && (pipedMetadata.targetSlot(nodeIdx) === i)) { // 合并成立且命中目标槽
          nextStage.items(i).value := bfAdder.io.output.payload     // 覆盖回填 16 位 BF16 累加和
          nextStage.items(i).last  := pipedMetadata.mergedLast(nodeIdx) // 覆盖回填继承后的 last
        }
      }
    }

    currentStage = nextStage                                        // 本层输出流接给下一层作为输入流
  }

  // ---------- 2. 出口整理 last：把行尾标记锚定到该组同行的最右幸存槽 ----------
  io.output.valid    := currentStage.valid                          // 第 3 层出口有效直连模块 output.valid
  currentStage.ready := io.output.ready                             // 下游反压直连回第 3 层 ready
  io.output.beta     := currentStage.beta                           // 透传分组参数 beta
  io.output.mask     := currentStage.mask                           // 透传最终幸存有效掩码

  def inSameBetaGroup(slotA: Int, slotB: Int): Bool =               // 判断两槽在当前动态 beta 下是否同组
    Seq(1, 2, 4, 8).map { betaVal =>                                // 穷举 4 种合法 beta 配置
      (currentStage.beta === betaVal) &&                            // 匹配当前 beta
      Bool(slotA / (2 * betaVal) == slotB / (2 * betaVal))          // 编译期整除商相同即同组（每组宽 2*beta）
    }.reduce(_ || _)                                                // 4 路相或得最终同组标志

  for (i <- 0 until 16) {                                           // 逐槽透传字段并重算最终 last
    io.output.source(i)      := currentStage.source(i)              // 透传来源通道号
    io.output.items(i).row   := currentStage.items(i).row           // 透传输出行号
    io.output.items(i).task  := currentStage.items(i).task          // 透传任务号
    io.output.items(i).col   := currentStage.items(i).col           // 透传输出列号
    io.output.items(i).value := currentStage.items(i).value         // 透传归约累加后的 BF16 数值

    val groupHasLast = (0 until 16).map { j =>                      // 检查同组同行同任务所有幸存槽是否含 last
      currentStage.mask(j) && currentStage.items(j).last && inSameBetaGroup(i, j) && // j 有效、带 last、同组
      (currentStage.items(i).row  === currentStage.items(j).row) && // 且同一行
      (currentStage.items(i).task === currentStage.items(j).task)   // 且同一任务
    }.reduce(_ || _)                                                // 只要有任意一槽带 last 即为 True

    val laterValidInGroup = (i + 1 until 16).map { j =>             // 检查槽 i 右侧（i+1..15）是否还有同组同行有效槽
      currentStage.mask(j) && inSameBetaGroup(i, j) &&              // j 有效且与 i 同组
      (currentStage.items(i).row  === currentStage.items(j).row) && // 且同一行
      (currentStage.items(i).task === currentStage.items(j).task)   // 且同一任务
    }
    val isLastValidInGroup =                                        // 判断槽 i 是否是本组本行最右幸存槽
      if (laterValidInGroup.isEmpty) True else !laterValidInGroup.reduce(_ || _) // 槽 15 必为最后；否则要求右侧全无

    io.output.items(i).last := currentStage.mask(i) && groupHasLast && isLastValidInGroup // 仅标在唯一最右幸存槽
  }

  io.idle := !io.input.valid && !stageValidFlags.asBits.orR         // 入口无有效输入且 4 层全空时置空闲
}
