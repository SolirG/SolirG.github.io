# Lab 04 · 动态分组安全阈值与乘积缓冲队列（`GroupThreshold` 与 `PQueue`）

承接 `Lab 03`（`PairSortArray` 与 `MultiplyLane`），此时 8 条并行的 BF16 乘法通道已经能够互相分担长短行计算任务，并把带着 `row / col / task / last` 元数据的乘积源源不断地吐向出口。然而，不同通道读取内存的延迟各不相同、各自负责的矩阵行长短也不一样：有的通道 2 拍就吐出了 `col = 9`，另一条慢通道 5 拍后才慢吞吞送出 `col = 3`。如果直接把这 8 条乘法出口硬接进后端排序归约树，就会出现严重的**跨拍乱序**与**同列撕裂**——本节要实现的 **`GroupThreshold`**（动态分组安全阈值器）与 **`PQueue`**（部分和队列，原论文 `P queue`），正是把“时间错位的流式乘积”稳稳规整成“跨拍严格升序、同列号齐刷刷同拍汇聚”的最后一道闸门。

---

## 目录

- [手打工作流与运行方式](#手打工作流与运行方式)
- [本章路线图](#本章路线图)
- [第 1 步：搞清安全阈值 threshold 从哪里来，以及 8 × PQueue 如何配合阻止跨拍乱序](#第-1-步搞清安全阈值-threshold-从哪里来以及-8--pqueue-如何配合阻止跨拍乱序)
  - [1.1 硬件位置与完整信号连线拓扑（谁上报 bound、谁算 threshold、谁执行弹出）](#11-硬件位置与完整信号连线拓扑谁上报-bound谁算-threshold谁执行弹出)
  - [1.2 反例数值推演：没有安全阈值门控时，快慢双通道直推后端会出哪两种致命错误？](#12-反例数值推演没有安全阈值门控时快慢双通道直推后端会出哪两种致命错误)
  - [1.3 threshold 是怎么得来的？从单队列 5 种状态算 bound 到组内取 min 的完整三步推导](#13-threshold-是怎么得来的从单队列-5-种状态算-bound-到组内取-min-的完整三步推导)
- [第 2 步：不写代码，用多组数值算例与逐拍表格走透全部边界逻辑与收敛过程](#第-2-步不写代码用多组数值算例与逐拍表格走透全部边界逻辑与收敛过程)
  - [2.1 完整算例一：从 8 颗队列原始存货推导出四种窗口宽度（beta = 1/2/4/8）下的 threshold](#21-完整算例一从-8-颗队列原始存货推导出四种窗口宽度beta--1248下的-threshold)
  - [2.2 完整算例二：为什么边界线要扩宽成 33 位（2^32），以及反压锁存时为何收紧到 slot1.col](#22-完整算例二为什么边界线要扩宽成-33-位232以及反压锁存时为何收紧到-slot1col)
  - [2.3 完整逐拍推演：对照验证三的 9 个独立周期状态追踪（一拍一行不省略）](#23-完整逐拍推演对照验证三的-9-个独立周期状态追踪一拍一行不省略)
  - [2.4 总结图解：Algorithm 2 五态安全边界决策流与 33 位逻辑无穷大编码](#24-总结图解algorithm-2-五态安全边界决策流与-33-位逻辑无穷大编码)
- [第 3 步：造出按窗口宽度动态分组求最小值的安全阈值器（手打 GroupThreshold.scala）](#第-3-步造出按窗口宽度动态分组求最小值的安全阈值器手打-groupthresholdscala)
- [第 4 步：实现零整体移位、零组合反压的环形乘积缓冲队列（手打 PQueue.scala）](#第-4-步实现零整体移位零组合反压的环形乘积缓冲队列手打-pqueuescala)
  - [4.1 为什么抛弃 8 槽整体移位寄存器，改用固定槽位 + 3 位环形读写指针？](#41-为什么抛弃-8-槽整体移位寄存器改用固定槽位--3-位环形读写指针)
  - [4.2 推演 3 位无符号指针的初始读写推进与跨越 6 -> 7 -> 0 -> 1 回绕过程](#42-推演-3-位无符号指针的初始读写推进与跨越-6---7---0---1-回绕过程)
  - [4.3 完整写出环形队列硬件模块（手打 PQueue.scala）](#43-完整写出环形队列硬件模块手打-pqueuescala)
- [第 5 步：跑通分组仲裁、指针回绕与同列同拍对齐三层仿真（手打 PQueueThresholdSim.scala）](#第-5-步跑通分组仲裁指针回绕与同列同拍对齐三层仿真手打-pqueuethresholdsimscala)
- [课后思考与动手小问题（共 3 题）](#课后思考与动手小问题共-3-题)
- [交付自检清单](#交付自检清单)

---

## 手打工作流与运行方式

请在工程根目录 `D:\Paper\Spada\Spada_hardware\2026_11_3_code` 下新建以下 3 个源文件（敲完后直接作为整芯真实组件接入后续 `Lab 05` 与 `Lab 06`）：

1. **动态分组安全阈值计算器**：`src/main/scala/spada/mpe/GroupThreshold.scala`（第 3 步敲入）
2. **环形读写指针乘积缓冲队列**：`src/main/scala/spada/mpe/PQueue.scala`（第 4.3 节敲入）
3. **三层仿真与硬件验证台**：`src/main/scala/spada/sim/PQueueThresholdSim.scala`（第 5 步敲入）

全部敲完保存后，任选一种方式生成 Verilog 并运行 Verilator 硬件仿真：

- **方式 A（推荐）**：在 VS Code 中打开 `PQueueThresholdSim.scala`，点击 `object PQueueThresholdSim extends App` 上方的 **`run`**（或在左侧运行面板选中 `PQueueThresholdSim`）。
- **方式 B（终端命令）**：在工程根目录 `D:\Paper\Spada\Spada_hardware\2026_11_3_code` 下执行：

```powershell
sbt "runMain spada.sim.PQueueThresholdSim"
```

---

## 本章路线图

| 步骤 | 解决什么具体痛点 | 本步产出 | 和上一步的关系 | 关键 / 转折点 |
|---|---|---|---|---|
| **第&nbsp;1&nbsp;步** | 不清楚安全阈值 `threshold` 到底是怎么算出来的，以及 `PQueue` 为什么要按 5 种存货状态上报 `bound` | 信号闭环拓扑图、无门控错乱反例、以及 `bound` 到 `threshold` 完整三步推导 | 紧接 `Lab 03` 的 8 路 `MultiplyLane` 出口，解释为何前后端之间必须插入同步闸门 | 彻底弄清为何取 `slot2.col`（而非 `slot1/slot3`）、取 `tailSlot.col`、`+∞` 与严格 `<` |
| **第&nbsp;2&nbsp;步** | 只看公式容易一知半解，必须拿多组具体队列与逐拍状态验证所有边界情况和四种 `beta` 切分 | 8 路全配置 `threshold` 算例、33 位/反压锁存算例、以及 9 拍独立状态追踪表 | 把第 1 步推导出的数学规则放到真实 8 通道场景与 33 位硬件位宽上逐一走通 | 认清“单弹反压锁存收紧至 `slot1.col`”与“第 32 位表示 $+\infty$”的电路细节 |
| **第&nbsp;3&nbsp;步** | 硬件需要按照运行时参数 `beta`（`1, 2, 4, 8`）实时划组求组内 `min`，并孤立封锁未就绪组 | `GroupThreshold.scala`（56 行，通过 4 种宽度与孤立掩码断言） | 把第 2.1 节的动态划组规则实现为 0 拍纯组合多路译码与比较归约树 | 看清 `(0 to log2Up(lanes))` 与 `by groupSize` 如何展开为并行译码树 |
| **第&nbsp;4&nbsp;步** | 用整体移位寄存器实现 8 槽队列会产生 776 位全阵搬移；下游停顿时又易把反压透传回乘法核 | `PQueue.scala`（145 行，通过跨界回绕与反压锁存断言） | 把第 1～2 步的边界计算与门控弹出接入 3 位环形指针存储器 | **全章结构核心**：`rdPtr/wrPtr` 模 8 索引 `slot0..2/tailSlot` + `push.ready` 零反压隔离 |
| **第&nbsp;5&nbsp;步** | 单队列与阈值器单独正确不足以证明跨拍协调能力，须验证多通道长短失衡与同列齐发行为 | `PQueueThresholdSim.scala`（226 行，生成 `.v` 并跑通三层闭环） | 把 `2 × PQueue` 与 `GroupThreshold` 连成 `beta=2` 同组门控验证电路 | 亲眼看到第 2.3 节手算过的双路 `col=5` 同步汇聚在 Verilator 中逐拍重现 |

> - **一句话总结**：第 1 步把“`PQueue` 上报 `bound` → `GroupThreshold` 算组 `threshold` → 严格 `<` 门控弹出”的来龙去脉从零推透；第 2 步用多组具体矩阵与逐拍表格把每种边界算死；第 3～4 步将其固化为两个纯硬件模块；第 5 步完成 Verilator 三层联调闭环。
> - **如果时间紧只盯一步，先吃透第 1.3 节的 5 种 `bound` 来源，再盯紧第 4.3 节 `PQueue.scala`**——只有先把“为什么这么算 `threshold`”彻底算通，看代码里几十行连线才不会晕。

---

## 第 1 步：搞清安全阈值 `threshold` 从哪里来，以及 `8 × PQueue` 如何配合阻止跨拍乱序

### 1.1 硬件位置与完整信号连线拓扑（谁上报 `bound`、谁算 `threshold`、谁执行弹出）

在 SPADA 芯片的 **MPE（Multiplication Processing Element，乘法处理单元）** 中，前端有 8 条并行的乘法流水线（`MultiplyLane 0..7`），后端是一级 **16 槽双调排序网络 `BitonicNetwork`** 与 **4 层加法归约树 `FlexibleReductionTree`**（下一章 `Lab 05` 实现）。

先看清物理结构上的一个核心矛盾：**后端归约树是没有跨拍记忆的组合型流水线——它只会把“同一拍”送进去的最多 16 个元素按列号相加合并**。如果同一个计算输出位置 `(row, col)` 的两个部分积在不同时钟拍才先后进入后端，后端就不会把它们加在一起，而是直接吐出两个拆散的部分和！

为了把“上游 8 条时间异步的乘法输出流”规整成“同拍汇聚、跨拍严格升序”的批次送进后端，原论文 §4.1 在前端与后端之间插入了两类紧耦合硬件模块——**8 颗乘积缓冲队列 `PQueue`（原论文称为 `P queue`，`P for psum`）** 与 **1 颗分组安全阈值计算器 `GroupThreshold`**。它们的完整硬件接口与信号流向如下：

<svg viewBox="0 0 820 300" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="arr_g1" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="arr_g1_blue" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#2563eb"/>
    </marker>
    <marker id="arr_g1_orange" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#ea580c"/>
    </marker>
  </defs>
  <text x="410" y="20" text-anchor="middle" font-size="12" font-weight="bold" fill="#0f172a">图 1 · 8 × PQueue 与 0 拍纯组合 GroupThreshold 的完整信号闭环拓扑</text>
  <rect x="14" y="34" width="150" height="122" rx="6" fill="#fef2f2" stroke="#dc2626" stroke-width="1.6"/>
  <text x="89" y="55" text-anchor="middle" font-size="11" font-weight="bold" fill="#991b1b">8 × MultiplyLane</text>
  <text x="89" y="73" text-anchor="middle" font-size="9.5" fill="#b91c1c">BF16 三级乘法流水</text>
  <rect x="24" y="84" width="130" height="32" rx="4" fill="#ffffff" stroke="#fca5a5" stroke-width="1"/>
  <text x="89" y="99" text-anchor="middle" font-size="8.8" fill="#7f1d1d">每通道吐出 SparseElement</text>
  <text x="89" y="111" text-anchor="middle" font-size="8.5" fill="#7f1d1d">(row, col, val, task, last)</text>
  <text x="89" y="133" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#991b1b">排空后由 Mpe 发出</text>
  <text x="89" y="146" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#991b1b">producerComplete 脉冲</text>
  <path d="M 164 78 L 222 78" stroke="#334155" stroke-width="1.6" marker-end="url(#arr_g1)"/>
  <text x="193" y="71" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#334155">push(97b)</text>
  <path d="M 164 136 L 222 136" stroke="#b91c1c" stroke-width="1.4" stroke-dasharray="4,2" marker-end="url(#arr_g1)"/>
  <text x="193" y="129" text-anchor="middle" font-size="8.2" font-weight="bold" fill="#b91c1c">complete</text>
  <rect x="226" y="34" width="244" height="122" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.7"/>
  <text x="348" y="53" text-anchor="middle" font-size="11.2" font-weight="bold" fill="#166534">8 × PQueue（每颗深度 depth = 8）</text>
  <rect x="238" y="61" width="220" height="26" rx="4" fill="#ffffff" stroke="#16a34a" stroke-width="1"/>
  <text x="348" y="78" text-anchor="middle" font-size="9.2" fill="#15803d">PQueue 0：ram[0..7] 存升序元素，报 bound₀</text>
  <rect x="238" y="92" width="220" height="26" rx="4" fill="#ffffff" stroke="#16a34a" stroke-width="1"/>
  <text x="348" y="109" text-anchor="middle" font-size="9.2" fill="#15803d">PQueue 1：ram[0..7] 存升序元素，报 bound₁</text>
  <rect x="238" y="123" width="220" height="25" rx="4" fill="#f0fdf4" stroke="#86efac" stroke-width="1"/>
  <text x="348" y="140" text-anchor="middle" font-size="9.2" fill="#166534">…… PQueue 2 ～ 7（每拍各门控弹出 0/1/2 项）</text>
  <path d="M 470 90 L 584 90" stroke="#334155" stroke-width="1.8" marker-end="url(#arr_g1)"/>
  <text x="527" y="74" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#0f172a">pop: 最多 8×2=16 槽</text>
  <text x="527" y="106" text-anchor="middle" font-size="8.8" fill="#166534">仅当 col &lt; threshold 才弹出</text>
  <rect x="588" y="34" width="218" height="122" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.6"/>
  <text x="697" y="56" text-anchor="middle" font-size="11" font-weight="bold" fill="#1e3a8a">阶段 2（Lab 05 后端）</text>
  <rect x="600" y="66" width="194" height="36" rx="4" fill="#ffffff" stroke="#60a5fa" stroke-width="1.1"/>
  <text x="697" y="82" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#1d4ed8">BitonicNetwork（16 宽）</text>
  <text x="697" y="96" text-anchor="middle" font-size="8.5" fill="#334155">同拍 16 槽按列升序排齐</text>
  <rect x="600" y="109" width="194" height="36" rx="4" fill="#ffffff" stroke="#60a5fa" stroke-width="1.1"/>
  <text x="697" y="125" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#15803d">FlexibleReductionTree</text>
  <text x="697" y="139" text-anchor="middle" font-size="8.5" fill="#334155">4 层 15 核 Bf16Add(3) 同拍累加</text>
  <rect x="190" y="190" width="468" height="96" rx="7" fill="#fff7ed" stroke="#ea580c" stroke-width="1.7"/>
  <text x="424" y="211" text-anchor="middle" font-size="11.2" font-weight="bold" fill="#9a3412">GroupThreshold（0 拍纯组合仲裁电路：输入变则输出当拍立刻变）</text>
  <text x="424" y="229" text-anchor="middle" font-size="9.5" fill="#7c2d12">1. 根据配置 beta ∈ {1, 2, 4, 8}，把 8 路划成 alpha = 8 / beta 个互不干扰的合作组</text>
  <text x="424" y="246" text-anchor="middle" font-size="9.5" fill="#7c2d12">2. 每组内求“全组是否全知”：groupAllKnown = laneKnown 按位全与（AND）</text>
  <text x="424" y="263" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#c2410c">3. 每组内求“全组安全上限”：groupMinBound = 组内所有通道 laneBound 的最小值 min</text>
  <text x="424" y="279" text-anchor="middle" font-size="8.8" fill="#9a3412">将 (groupAllKnown, groupMinBound) 广播回本组每一路 → thresholdKnown(i) &amp; threshold(i)</text>
  <path d="M 296 156 L 296 186" stroke="#2563eb" stroke-width="1.7" marker-end="url(#arr_g1_blue)"/>
  <rect x="130" y="162" width="160" height="22" rx="3" fill="#eff6ff" stroke="#93c5fd" stroke-width="0.9"/>
  <text x="210" y="177" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#1d4ed8">上报 laneKnown(8b) &amp; bound(8×33b)</text>
  <path d="M 408 190 L 408 160" stroke="#ea580c" stroke-width="1.7" stroke-dasharray="4,2" marker-end="url(#arr_g1_orange)"/>
  <rect x="415" y="162" width="182" height="22" rx="3" fill="#fff7ed" stroke="#fdba74" stroke-width="0.9"/>
  <text x="506" y="177" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#c2410c">广播 thresholdKnown &amp; threshold(8×33b)</text>
  <rect x="14" y="214" width="136" height="48" rx="5" fill="#f1f5f9" stroke="#64748b" stroke-width="1.3"/>
  <text x="82" y="234" text-anchor="middle" font-size="9.8" font-weight="bold" fill="#0f172a">Mpe 顶层任务配置</text>
  <text x="82" y="250" text-anchor="middle" font-size="9.2" fill="#334155">beta (4 bits): 1 / 2 / 4 / 8</text>
  <path d="M 150 238 L 186 238" stroke="#334155" stroke-width="1.5" marker-end="url(#arr_g1)"/>
</svg>

盯住图 1 中最容易被初学者忽略的一件事——**闭环时序性质**：
- `PQueue` 里的存储器 `ram[0..7]`、`countReg`、`doneReg` 是受时钟边沿驱动的触发器；
- 但 **`bound` 上报、`GroupThreshold` 计算组内最小值、广播回 `threshold`、以及 `col < threshold` 决定本拍能不能弹**，这整圈是一条 **0 个时钟周期延迟的纯组合反馈环（在同一拍内部完成）**：
  只要上一拍上升沿有新元素写进 `ram`（或置起 `doneReg`），本拍组合电路立刻重新算出新的 `bound` $\to$ `GroupThreshold` 当拍立刻重新算出新的 `threshold` $\to$ 满足 `col < threshold` 的元素**当拍**就能在 `pop` 口拉高 `valid` 弹出！

---

### 1.2 反例数值推演：没有安全阈值门控时，快慢双通道直推后端会出哪两种致命错误？

在推演 `threshold` 公式之前，先用一组带具体数字的小矩阵乘积看清：**假如去掉 `GroupThreshold`，只要 `PQueue` 里有货就直接往 `BitonicNetwork` 弹出，究竟会搞坏什么？**

设当前窗口配置为 $\beta = 2$，通道 `0` 和通道 `1` 共同计算输出行 `C[0, :]`：
- **通道 `0`（缓存命中，1 拍就出数）**：要算的部分积依次为 **`(col=1, 2.0)`**、**`(col=5, 3.0)`**、**`(col=9, 4.0)`**（分别在第 1、2、3 拍送达）；
- **通道 `1`（缓存未命中，延迟慢了 3 拍）**：要算的部分积依次为 **`(col=3, 1.0)`**、**`(col=5, 6.0)`**（分别到第 4、5 拍才从内存回来）。

如果没有 `GroupThreshold` 门控、见数就立刻弹出送进后端排序归约树：

| 时钟拍 | 通道 `0` 到达 | 通道 `1` 到达 | 若“见数就弹”，当拍进归约树元素 | 归约树当拍输出写入内存 | 发生的硬件灾难 |
|---|---|---|---|---|---|
| **第 1 拍** | `(1, 2.0)` | 无 | `[(col=1, 2.0)]` | `(col=1, 2.0)` | 暂正常 |
| **第 2 拍** | `(5, 3.0)` | 无 | `[(col=5, 3.0)]` | **`(col=5, 3.0)`** | 通道 1 的 `col=3` 和 `col=5` 还在路上，这拍直接把残缺的 `col=5` 放出去了！ |
| **第 3 拍** | `(9, 4.0)` | 无 | `[(col=9, 4.0)]` | **`(col=9, 4.0)`** | **大列号 `col=9` 已经先写出！** |
| **第 4 拍** | 已无新数 | **`(3, 1.0)`** | `[(col=3, 1.0)]` | **`(col=3, 1.0)`** | **灾难 ① 跨拍逆序！** 行内顺序变成 `1 -> 5 -> 9 -> 3`，彻底违背 CSR 升序不变量！ |
| **第 5 拍** | 已无新数 | **`(5, 6.0)`** | `[(col=5, 6.0)]` | **`(col=5, 6.0)`** | **灾难 ② 同列撕裂！** `col=5` 写成了两个分离项 `3.0` 和 `6.0`，没有合并成 `9.0`！ |

为了同时根除这两个灾难，全组必须建立一条铁的同步门控规则：**任何元素只有满足“列号 $c$ 严格小于本组当前公共安全阈值 `threshold`”，才准从 `PQueue` 弹出进后端**。这就引出了全章最核心的问题——这个神奇的数字 `threshold` 究竟是怎么算出来的？

---

### 1.3 `threshold` 是怎么得来的？从单队列 5 种状态算 `bound` 到组内取 `min` 的完整三步推导

要把 `threshold` 的由来彻底讲透，只需拆成**逻辑完全严谨的 4 个步骤**。先记住一句话核心定义：

> **`threshold` 的物理定义**：对同一合作组 $G$ 而言，`threshold` 是在当前这一拍，**全组所有通道共同担保“在本拍之后还可能留在队列里、或者未来还会新进来的全部剩余元素中，列号绝对不会小于的那个最小上界”**。换句话说：**只要某个列号 $c < \text{threshold}$，全组任何角落都绝不可能再藏着任何 $\le c$ 的延迟元素，因此此刻全组所有 $c$ 都已经全部聚齐，可以安全放行！**

#### 第一步前置保证：为什么同一颗 `PQueue` 内部列号一定严格递增、绝无重复？

在推导每颗队列自己上报多少之前，必须先确认一条在 `Lab 02`、`Lab 03` 中已经铺垫好的底层定理（原论文 §4.1 依赖的核心不变量）：

**同一条 `MultiplyLane` 推进同一颗 `PQueue` 的元素，列号必定严格单调递增（$c_0 < c_1 < c_2 < \dots$），绝不会在同一颗 `PQueue` 里出现两个相等的列号！**

推理链只有 3 环：
1. **源头无重**：每个 `BFetcher` 读取稀疏矩阵 $B$ 的同一行，同一行 CSR 存储的非零元列号本来就严格递增无重复；
2. **分发拆重**：如果 $\beta = 1$（独立模式），`PairSortArray` 只把左 `BFetcher` 传给左通道、右传右通道，列号自然无重复；如果 $\beta \ge 2$（共享模式）且左右两家碰巧都有同一个 `col = 5`，`PairSortArray` 用严格 `<` 第一轮挑走左槽的 `col = 5` 送去 `MultiplyLane 0`，第二轮排除左槽后挑出右槽的 `col = 5` 送去 `MultiplyLane 1`——**两个 `col = 5` 被物理拆进两条不同的 `PQueue`，同一条路径自身绝对只含最多 1 个 `col = 5`**；
3. **等长保序**：再加上 `Lab 03` 的准入规则（未读完通道须满 2 项才参与 4 选 2）和 `MultiplyLane` 等长 3 级流水，进入同一颗 `PQueue` 的列号永远满足严格递增 $c_0 < c_1 < c_2 < \dots$（且队尾元素 `tailSlot.col` 之后的未来所有未入队元素必定**严格大于** `tailSlot.col`）。

---

#### 第二步：每颗 `PQueue` 自己怎么算出自己的安全边界 `(boundKnown_i, bound_i)`？

在每一拍，每颗 `PQueue` 都要盯着自己内部的存货与完成标志 `doneReg`，回答一个极其具体的问题：

> **“如果后端这拍最多允许我弹走 `2` 个元素（每颗 `PQueue` 出口带宽固定最多弹 `2` 槽：`slot0` 与 `slot1`），那么在本拍之后仍然可能留在我这里、或者晚几拍才从上游乘法器新送进来的所有元素里，列号最小的最小保障界（`bound_i`）是多少？”**

下面把单颗 `PQueue` 的**全部 5 种真实物理处境**逐一掰开，用具体数组数字让你一眼看到底为什么这么定：

| 处境分类 | 具体判断条件 | 这颗队列手上的情况与例子（假设升序排列） | 它上报的 `(boundKnown, bound)` | **为什么非取这个值不可？（逐条证伪其他写法）** |
|---|---|---|---|---|
| **处境 1**<br>全空且未完 | `count == 0` 且 `done == 0` | 队列为空 `[]`，且上游 `MultiplyLane` 还没宣告结束 | **`boundKnown = 0`**<br>（`bound` 输出 $+\infty$ 但无效） | 上游下一拍可能送来 `col = 1`，也可能送来 `col = 999`，你什么安全保证都给不出来，只能举手宣告“未知”（`boundKnown = 0`）把本组先拦住！ |
| **处境 2a**<br>仅 1 项且未完 | `count == 1` 且 `done == 0` | 队列 `[slot0 = 5]`（`tailSlot` 就是 `slot0 = 5`），上游未完 | **`boundKnown = 1`**<br>**`bound = tailSlot.col = 5`** | 未来新元素必定 $> 5$（可能 `6` 或 `7`），而 `5` 自己还没走。上报 `5` 后，全组 `threshold = min(..., 5) <= 5`，于是 **`5 < threshold` 必为假**——恰好稳稳卡住 `5` 等上游多送或等 `done`！ |
| **处境 2b**<br>有 2 项且未完 | `count == 2` 且 `done == 0` | 队列 `[slot0 = 3, slot1 = 5]`（`tailSlot` 是 `slot1 = 5`），上游未完 | **`boundKnown = 1`**<br>**`bound = tailSlot.col = 5`** | **最妙的一步！** 上游未来元素保证 $> 5$，但本队列现在已经牢牢握住了 `3` 和 `5`。只要队友那边汇报比如 `bound = 8`，组门槛就是 `min(5, 8) = 5`：此时 `3 < 5` 为真，**`slot0 = 3` 无需傻等上游就能提前安全弹出**！而 `slot1 = 5` 因 `5 < 5` 为假，留在原地等着和队友可能到来的 `col=5` 汇合！ |
| **处境 3**<br>已有 3 项及以上 | **`count >= 3`**<br>（无论 `done` 是 0 还是 1） | 队列 `[slot0 = 1, slot1 = 3, slot2 = 5, slot3 = 9]`（`count = 4`） | **`boundKnown = 1`**<br>**`bound = slot2.col = 5`** | 因为这颗队列每拍**最多只能弹走前 `2` 项**（`slot0=1, slot1=3`），第 3 项 `slot2 = 5` 是**本拍无论如何都弹不走、必定留下的最小列号**！<br>• **为什么不能报错为 `slot1.col = 3`？** 会把组门槛压死在 $\le 3$，导致 `slot1=3` 永远满足不了 `3 < threshold`，队列每拍弹 2 项退化成每拍只能弹 1 项！<br>• **为什么不能贪心报错为 `slot3.col = 9`？** 万一队友只有 `[5, 8]` 且 `done=1`（队友报 `bound = +∞`），组门槛就会飙到 `min(9, +∞) = 9`；于是本拍队友会顺利弹出 `5`，**但我这边因每次限弹 2 个只能弹 `1` 和 `3`、把自家的 `slot2 = 5` 遗留在队列里**——两个 `col = 5` 当场撕裂成前后两拍！ |
| **处境 4**<br>不足 3 项且已完 | `count < 3` 且 **`done == 1`**<br>（含 `count=0,1,2`） | 队列 `[]` 或 `[5]` 或 `[3, 5]`，且上游 `done = 1` | **`boundKnown = 1`**<br>**`bound = +∞`（$2^{32}$）** | 上游已经彻底封口不会再有任何新元素，而队内最多只有 2 个元素，**1 拍之内全都能一次性弹光**，不会再卡住任何列号！因此上报逻辑无穷大 $+\infty$，在组内求 `min` 时自动隐身退出限制（只听还在生产的慢队友决定门槛；若全员都完结，门槛跃为 $+\infty$ 排空全场）。 |
| **处境 5**<br>反压单弹锁存 | `heldReg = 1` 且 `heldSecondReg = 0` 且 `count >= 2` | 例如上拍 `[1, 5, 9]` 按 `threshold = 4` 只允许弹 `1`（`mask = 2'b01`），但下游 `pop.ready = 0` 停住并锁存 | **`boundKnown = 1`**<br>**`bound = slot1.col = 5`**（覆盖上表结果） | 按 `Stream` 协议，在 `pop` 握手成交前，这拍已经锁死只能弹 `slot0=1`，**绝对不允许把 `slot1=5` 放走**。假如恰好队友在本拍结束导致门槛突然升成 `+∞`，如果我不把自己上报改压成 `slot1.col = 5`，队友手里的 `col=5` 就会趁着高门槛抢先跑掉，和我被锁在队里的 `5` 拆成两拍！收紧成 `slot1.col = 5` 后，全组门槛被稳稳压在 $\le 5$，保护同组 `5` 齐步等待！ |

把这张表再读一遍，原论文 §4.1 Algorithm 2 的全部数学智慧就在这几行里了：**每一条分支都精确卡在“既让已经安全的尽量多流走，又绝不比任何未走元素超前半步”的物理边界上**！

---

#### 第三步：`GroupThreshold` 按当前 $\beta$ 分组求组公共 `threshold`

8 颗 `PQueue` 在组合电路上实时送出各自的 `(boundKnown_i, bound_i)` 后，`GroupThreshold` 依据当前窗口参数 $\beta \in \{1, 2, 4, 8\}$，把通道 `0..7` 划成 $\alpha = 8 / \beta$ 个合作组，对每一组 $G$ 并发执行两条纯门电路运算：

$$\text{thresholdKnown}_G = \text{组内所有通道 } i \in G \text{ 的 } \text{boundKnown}_i \text{ 按位全与（AND）}$$

$$\text{threshold}_G = \min_{i \in G}\big(\text{bound}_i\big) \text{（比较树取最小值 } \min\text{）}$$

随后 `GroupThreshold` 把算出的 $(\text{thresholdKnown}_G, \text{threshold}_G)$ 原样广播回组内每一条通道 $i \in G$。

- **为什么组内必须取最小值 $\min$（木桶短板原理），而不是取最大值 $\max$ 或平均值？**
  假如通道 0 担保“我后面没有比 `9` 小的”（`bound_0 = 9`），而通道 1 只能担保“我后面没有比 `3` 小的”（`bound_1 = 3`）：只有对于同时满足 $c < 9$ 且 $c < 3$（即 $c < \min(9, 3) = 3$）的列号，两家才**同时都集齐了**！若错取 $\max(9, 3) = 9$，通道 0 就会把 `col = 5` 放出去，而通道 1 此刻也许连自己的 `col = 5` 都还没从内存读回来！

---

#### 第四步：`PQueue` 用严格小于 `col < threshold` 决定本拍弹出 `0 / 1 / 2` 项（含 `<` vs `<=` 数值反例）

收到组内广播回来的 `thresholdKnown` 和 `threshold` 后，每颗 `PQueue` 同一拍检验：
- 第 1 项能不能弹：`firstCanPop = active && thresholdKnown && (count >= 1) && (slot0.col < threshold)`
- 第 2 项能不能顺带一起弹：`secondCanPop = firstCanPop && (count >= 2) && (slot1.col < threshold)`

**一定要看清：这里为什么必须是严格小于 `<`，绝不能改写成小于等于 `<=`？** 用一条直观的两通道数值反例一击必杀：
- 设 $\beta = 2$，当前队列状态：
  - **通道 0**：`[1, 3, 7, 9]`（`count = 4 >= 3`，因此按处境 3 上报 `bound_0 = slot2.col = 7`）；
  - **通道 1**：`[2, 7]`（`count = 2, done = 0`，按处境 2b 上报 `bound_1 = tailSlot.col = 7`）。
- `GroupThreshold` 算得公共门槛：$\text{threshold} = \min(7, 7) = 7$。
- **采用严格小于 `< 7`（正确）**：
  - 通道 0 检查 `1 < 7`（真）、`3 < 7`（真）$\to$ 弹出 `1` 和 `3`，剩下 **`[7, 9]`**（`7` 来到队首 `slot0`）；
  - 通道 1 检查 `2 < 7`（真）、**`7 < 7`（假！）** $\to$ 只弹出 `2`，剩下 **`[7]`**；
  - 下一拍：两边都把 `col = 7` 推到了队首，随着门槛升过 `7`，两家的 **`col = 7` 在同一拍整齐弹出，在后端相加合并！**
- **若误改成小于等于 `<= 7`（出错！）**：
  - 通道 0 受“单拍最多弹 2 个槽”的硬件限制，只能弹走 `1` 和 `3`，**它的 `col = 7` 依然被迫留在通道 0 里**；
  - 而通道 1 检查 **`7 <= 7` 为真！直接把自己的 `col = 7` 连同 `2` 一起提前弹走！**
  - 结果：**通道 1 的 `7` 在本拍就冲进了归约树并写回内存，通道 0 的 `7` 下一拍才慢慢进来，同一列的两个部分和被撕成两半！**

这就是为什么 `threshold` 的全套机制必须“**单队列严格递增 + 5 种处境精算 `bound` + 组内与门与最小值 `min` + 出口严格小于 `<`**”四者严丝合缝咬合。

---

## 第 2 步：不写代码，用多组数值算例与逐拍表格走透全部边界逻辑与收敛过程

光讲一遍规则还不够，我们现在用 **4 套完全具体、逐个数字可手算核对的算例**，把 `GroupThreshold` 与 `PQueue` 的每条连线在纸上算透。

### 2.1 完整算例一：从 8 颗队列原始存货推导出四种窗口宽度（`beta = 1/2/4/8`）下的 `threshold`

假设某拍 `Mpe` 正运行着同一个窗口，8 颗 `PQueue`（`Lane 0..7`）当前真实的队列存货、`doneReg` 如下表第 2～4 列。请先用第 1.3 节刚推出来的规则，亲自算出每一路向 `GroupThreshold` 上报的 `(boundKnown, bound)`：

| 通道号 | `PQueue` 内有效元素 `[slot0, slot1, ...]` | `count` | `done` | 命中第 1.3 节哪条处境规则？ | 算出的 `boundKnown` | 算出的 `bound`（传给 `GroupThreshold`） |
|---|---|---|---|---|---|---|
| **`Lane 0`** | `[2, 5, 9, 14]` | `4` | `0` | 处境 3（`count >= 3` $\to$ 取第 3 项 `slot2.col`） | **`1`** | **`9`** |
| **`Lane 1`** | `[3, 8]` | `2` | `0` | 处境 2b（`count < 3 && !done` $\to$ 取 `tailSlot.col`） | **`1`** | **`8`** |
| **`Lane 2`** | `[15]` | `1` | `0` | 处境 2a（`count < 3 && !done` $\to$ 取 `tailSlot.col`） | **`1`** | **`15`** |
| **`Lane 3`** | `[4, 7, 12]` | `3` | `1` | 处境 3（注意！哪怕 `done=1`，只要 `count >= 3` 仍只取 **`slot2.col`**） | **`1`** | **`12`** |
| **`Lane 4`** | `[20]` | `1` | `0` | 处境 2a（`tailSlot.col`） | **`1`** | **`20`** |
| **`Lane 5`** | `[5]` | `1` | `1` | 处境 4（`count < 3 && done == 1` $\to$ 逻辑无穷大） | **`1`** | **`+∞` (`2^32`)** |
| **`Lane 6`** | `[6, 7]` | `2` | `0` | 处境 2b（`tailSlot.col`） | **`1`** | **`7`** |
| **`Lane 7`** | `[4, 11, 18]` | `3` | `0` | 处境 3（取 `slot2.col`） | **`1`** | **`18`** |

> **先对照 `Lane 3` 与 `Lane 5` 自检一次**：
> - `Lane 3` 虽然 `done = 1`，但它此刻队列里还有 **3 项** `[4, 7, 12]`，一拍最多只能弹 `4, 7`，`12` 本拍留守队内，所以它必须上报 **`12`** 而不能报 `+∞`；
> - `Lane 5` 队列只有 1 项 `[5]` 且 `done = 1`，一拍能全走且再无后续，所以它上报 **`+∞`**。

现在，把这同一份 `[9, 8, 15, 12, 20, +∞, 7, 18]` 送进 **`GroupThreshold`**，看改变运行时窗口形状 $(\alpha, \beta)$ 后，每组算出的 `threshold` 与最终各通道实际弹出的列号会发生怎样截然不同的变化（逐路检验 `col < threshold`）：

| 窗口配置 | 划组方式 | 每组 `min(bound)` 算出的 8 路 `threshold` | 各路按照 **`col < threshold`** 当拍实际弹出的列号 |
|---|---|---|---|
| **$\alpha=8, \beta=1$**<br>（8 个独立组） | `(0)(1)(2)(3)(4)(5)(6)(7)` | `(9, 8, 15, 12, 20, +∞, 7, 18)`<br>（各用各的 `bound`） | `L0:[2,5]`、`L1:[3]`、`L2:[]`、`L3:[4,7]`、`L4:[]`、`L5:[5]`、`L6:[6]`、`L7:[4,11]` |
| **$\alpha=4, \beta=2$**<br>（4 个双路组） | `(0,1)` $\to$ `min(9,8)=8`<br>`(2,3)` $\to$ `min(15,12)=12`<br>`(4,5)` $\to$ `min(20,+∞)=20`<br>`(6,7)` $\to$ `min(7,18)=7` | **`(8, 8, 12, 12, 20, 20, 7, 7)`** | • 组0(`th=8`): `L0:[2,5]`, `L1:[3]`（留8）<br>• 组1(`th=12`): `L2:[]`, `L3:[4,7]`（留12）<br>• 组2(`th=20`): `L4:[]`, `L5:[5]`（`+∞` 让 `5` 放行，留 `20`）<br>• 组3(`th=7`): `L6:[6]`（留7）, **`L7:[4]`**（看！刚才 $\beta=1$ 时能弹出 `11` 的 `L7`，现在受组内 `L6` 的 `7` 制约只弹 `4`，保留 `11` 等 `L6` 的 `7`！） |
| **$\alpha=2, \beta=4$**<br>（2 个四路组） | `(0..3)` $\to$ `min(9,8,15,12)=8`<br>`(4..7)` $\to$ `min(20,+∞,7,18)=7` | **`(8, 8, 8, 8, 7, 7, 7, 7)`** | • 组0(`th=8`): `L0:[2,5]`, `L1:[3]`, `L2:[]`, `L3:[4,7]`<br>• 组1(`th=7`): `L4:[]`, `L5:[5]`, `L6:[6]`, `L7:[4]` |
| **$\alpha=1, \beta=8$**<br>（全芯 1 大组） | `(0..7)` $\to$ `min(9,8,15,12,20,+∞,7,18)=7` | **`(7, 7, 7, 7, 7, 7, 7, 7)`** | **全局同步！** `L0:[2,5]`, `L1:[3]`, **`L3:[4]`**（注意 `L3` 的 `7` 不再于本拍放出！而是稳稳留住和 `L6` 里的 `7` 等下一拍同行汇聚！）, `L5:[5]`, `L6:[6]`, `L7:[4]` |

**再多算一步“组内缺边界孤立场景”**：假设依然按 $\beta = 2$（4 组），此刻只有 **`Lane 1` 变成空队列且 `done = 0`**（即 `laneKnown = 8'b1111_1101 = 0xFD`）：
- 第 0 组 `(0, 1)` 执行与门 `1 && 0 = 0` $\to$ `thresholdKnown(1:0) = 2'b00`（仅封锁第 0 组暂停弹出）；
- 第 1、2、3 组各自的 `boundKnown` 全为 `1` $\to$ `thresholdKnown(7:2) = 6'b11_1111`（合并得 **`thresholdKnown = 8'b1111_1100 = 0xFC`**），其余 6 条通道照常按 `(12, 12, 20, 20, 7, 7)` 满速运行——这正是第 5 步 `PQueueThresholdSim.scala` 验证一第 78 行日志 `knownMask=0xFD -> thKnow=0xFC` 背后的全部含义！

---

### 2.2 完整算例二：为什么边界线要扩宽成 33 位（$2^{32}$），以及反压锁存时为何收紧到 `slot1.col`

#### 场景 A：如果只用 32 位表示 $+\infty$，最后一列为什么会永久死锁？

因为矩阵列号 `col` 占满完整的 **32 位**无符号整数空间（`0` 到 `0xFFFF_FFFF`，即 $2^{32}-1$）：
- 假如有人省掉最高 1 位，把 `32` 位的 `0xFFFF_FFFF` 当成无穷大 $+\infty$。现在假设某稀疏矩阵真有一个元素列号恰巧是最后一列 `col = 0xFFFF_FFFF`，留在只剩 1 项且 `done = 1` 的队列里。
- 此时队列检查弹出条件 `slot0.col < threshold`：即比较 **`0xFFFF_FFFF < 0xFFFF_FFFF`** —— 严格小于比较结果为 **`False`**！这最后一列会永远卡死在 `PQueue` 里无法弹出！
- 解决只需极低成本的 1 根高位电线：把 `bound` 与 `threshold` 扩宽成 **33 位**（`indexBits + 1`）。令 **`plusInfinity = U(BigInt(1) << 32, 33 bits)`（即 `0x1_0000_0000`，第 32 位为 `1`、其余 32 位全 `0`）**。比较前所有 32 位列号在最高位补 `0` 零扩展成 `0_xxxx_xxxx`，无论列号大到多少（哪怕 `0_FFFF_FFFF`），都永远严格小于 `1_0000_0000`！

#### 场景 B：下游反压只弹 1 项时（`heldReg && !heldSecondReg`），不收紧 `bound` 到 `slot1.col` 会发生什么？

来看一个连续 2 拍的精密协议攻防战（设 $\beta = 2$，通道 `0` 与通道 `1` 同组）：

- **第 $T$ 拍**：
  - `Lane 0` 存有 `[1, 5, 9]`（`count=3, done=0`，`bound_0 = 9`）；
  - `Lane 1` 存有 `[4]`（`count=1, done=0`，`bound_1 = 4`）；
  - `GroupThreshold` 算出 `threshold = min(9, 4) = 4`。
  - 此时看 `Lane 0`：`1 < 4` 真、`5 < 4` 假 $\to$ `Lane 0` 对外拉高 `pop.valid = 1`，并承诺**本拍只弹 1 项 `slot0 = 1`（`pop.mask = 2'b01`）**！
  - **偏偏此时下游 `BitonicNetwork` 把 `pop.ready` 拉成 `0`（施加反压！）**。按照 SpinalHDL `Stream` 协议铁律，在握手成交前，`Lane 0` 必须维持 `pop.valid = 1, items(0) = 1, mask = 2'b01` 纹丝不动，于是上升沿后 `Lane 0` 置起 `heldReg = 1, heldSecondReg = 0`。
- **第 $T+1$ 拍（假设恰在此时 `Lane 1` 又到达了 `col=5` 且拉高 `done=1`）**：
  - 此时 `Lane 1` 存有 `[4, 5]` 且 `done = 1` $\to$ `Lane 1` 报出 `bound_1 = +∞`！
  - **如果不写第 1.3 节处境 5 的最高优先级收紧分支**：`Lane 0` 此时因 `count = 3` 继续报 `bound_0 = slot2.col = 9`，于是 `GroupThreshold` 立刻算出 `threshold = min(9, +∞) = 9`！若某变体后端对两路分别先收或 `Lane 1` 趁高门槛直接准备弹出 `[4, 5]`，而 `Lane 0` 因为上一拍锁死 `heldSecondReg = 0` 成交时只能弹走 `1`、把自家的 `col = 5` 留在原地，两个 `col = 5` 就会被拆成两拍！
  - **加上“单弹锁存收紧到 `slot1.col`”分支（第 82 行：`when(heldReg && !heldSecondReg && countReg >= 2) io.bound := slot1.col`）**：
    - 在 `Lane 0` 锁着只弹 `slot0 = 1` 期间，`Lane 0` 强行把自己的 `bound_0` 收紧到留在队首后面的第 2 项 **`slot1.col = 5`**！
    - 于是第 $T+1$ 拍就算 `Lane 1` 变成了 `+∞`，全组 `threshold` 也被死死摁在 `min(5, +∞) = 5`！`Lane 1` 里的 **`col = 5` 因为 `5 < 5` 为假，乖乖原地等 `Lane 0` 把锁住的 `1` 交付完后，在下一拍与 `Lane 0` 的 `5` 齐刷刷同拍汇合！**

---

### 2.3 完整逐拍推演：对照验证三的 9 个独立周期状态追踪（一拍一行不省略）

下面把第 5 步 `PQueueThresholdSim.scala` 验证三（`TwoPQueueGroupTop`，配置 $\beta = 2$，通道 `0` 与 `1` 同组，通道 `2..7` 恒挂 `known=1, bound=+∞`）中真实运行的每一个独立时钟周期逐拍展开，**一拍占一行，绝不合并省略**，彻底看清每拍寄存器状态如何驱动当拍组合 `bound`、组 `threshold` 与弹出行为（表内“当前状态”指该拍上升沿锁存后、在下一拍上升沿前呈现到组合连线上的数值快照）：

| 拍号 `T` | 本拍激励（`push` / `complete`） | 边沿后 `Lane 0` 队列与 `done` | 边沿后 `Lane 1` 队列与 `done` | `Lane 0` 组合算出的 `known / bound` | `Lane 1` 组合算出的 `known / bound` | `GroupThreshold` 当拍算出的 `known / threshold` | 接下来上升沿 `Lane 0 / 1` 谁能弹出？ |
|---|---|---|---|---|---|---|---|
| **`T = 0`** | `start = 1`（清零启动） | `ram=[]`, `count=0, done=0` | `ram=[]`, `count=0, done=0` | `0 / +∞`（空且未完） | `0 / +∞`（空且未完） | **`0 / 0`**（`0 & 0 = 0`） | 都拦截（无数可弹） |
| **`T = 1`** | `Lane 0` 推入 **`1`** | **`[1]`**, `count=1, done=0` | `[]`, `count=0, done=0` | **`1 / 1`**（处境 2a：`tailSlot=1`） | **`0 / +∞`**（空且未完） | **`0 / 0`**（`1 & 0 = 0`！） | **拦截**：`Lane 1` 未知！ |
| **`T = 2`** | `Lane 0` 推入 **`5`** | **`[1, 5]`**, `count=2, done=0` | `[]`, `count=0, done=0` | **`1 / 5`**（处境 2b：`tailSlot=5`） | **`0 / +∞`** | **`0 / 0`** | **拦截**：`Lane 1` 仍未知！ |
| **`T = 3`** | `Lane 0` 推入 **`9`** | **`[1, 5, 9]`**, `count=3, done=0` | `[]`, `count=0, done=0` | **`1 / 9`**（处境 3：`slot2=9`） | **`0 / +∞`** | **`0 / 0`** | **拦截**：`Lane 1` 仍未知！ |
| **`T = 4`** | 两路空闲 1 拍（断言保持锁定） | `[1, 5, 9]`, `count=3, done=0` | `[]`, `count=0, done=0` | `1 / 9` | `0 / +∞` | **`0 / 0`** | `Lane 0` 纹丝不动等慢通道 |
| **`T = 5`** | **`Lane 1` 推入 `3`** | `[1, 5, 9]`, `count=3, done=0` | **`[3]`**, `count=1, done=0` | `1 / 9`（`slot2=9`） | **`1 / 3`**（处境 2a：`tailSlot=3`） | **`1 / 3`**（`min(9, 3)=3`！） | **`Lane 0` 弹 `1`**（`1<3` 真；`5<3` 假）；`Lane 1` 留 `3` |
| **`T = 6`** | 边沿 `L0` 弹走 `1`；同时 **`Lane 1` 推入 `5`** | **`[5, 9]`**, `count=2, done=0` | **`[3, 5]`**, `count=2, done=0` | **`1 / 9`**（处境 2b：`tailSlot=9`） | **`1 / 5`**（处境 2b：`tailSlot=5`） | **`1 / 5`**（`min(9, 5)=5`！） | **`Lane 1` 弹 `3`**（`3<5` 真；`5<5` 假）；**双路 `5` 全留！** |
| **`T = 7`** | 边沿 `L1` 弹走 `3`；同时 **两路 `complete=1`** | **`[5, 9]`**, `count=2`, **`done=1`** | **`[5]`**, `count=1`, **`done=1`** | **`1 / +∞`**（处境 4：`2<3 && done=1`） | **`1 / +∞`**（处境 4：`1<3 && done=1`） | **`1 / +∞`**（`2^32`！） | **同列齐发！`Lane 0` 弹 `[5, 9]`（`mask=11`）同时 `Lane 1` 弹 `[5]`（`mask=01`）！** |
| **`T = 8`** | 边沿双路齐弹排空 | `[]`, `count=0, done=1` | `[]`, `count=0, done=1` | `1 / +∞` | `1 / +∞` | `1 / +∞` | `pop.valid = 0`，双路 `col=5` 同步进排序树合并！ |

把 `T = 5 -> T = 6 -> T = 7` 这三行串联起来看：`Lane 0` 的 `col = 5` 从 `T = 2` 就进来了，整整等待了 `T = 2..6` 共 5 拍；而慢 3 拍的 `Lane 1` 的 `col = 5` 在 `T = 6` 抵达后，两人共同被 `threshold = 5`（严格 `<`）压在队首，直到 `T = 7` 门槛抬升至 $+\infty$ 时才齐步跃入后端归约树，一拍汇合相加！

---

### 2.4 总结图解：Algorithm 2 五态安全边界决策流与 33 位逻辑无穷大编码

学完前面三步推导与 4 套数值算例后，把单颗 `PQueue` 计算 `boundKnown` 与 `bound` 的完整决策优先级浓缩成下面这张硬件结构总图，便于第 4 步直接对照写出代码：

<svg viewBox="0 0 760 256" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="arr_g2" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="arr_g2_red" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#dc2626"/>
    </marker>
  </defs>
  <rect x="14" y="20" width="144" height="50" rx="6" fill="#f1f5f9" stroke="#475569" stroke-width="1.5"/>
  <text x="86" y="40" text-anchor="middle" font-size="11" font-weight="bold" fill="#0f172a">当前队列状态</text>
  <text x="86" y="57" text-anchor="middle" font-size="9.5" fill="#334155">active, count, done, held</text>
  <path d="M 158 45 L 182 45" stroke="#334155" stroke-width="1.5" fill="none" marker-end="url(#arr_g2)"/>
  <rect x="186" y="20" width="180" height="50" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.6"/>
  <text x="276" y="40" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#1e3a8a">active &amp;&amp; (count != 0 || done) ?</text>
  <text x="276" y="57" text-anchor="middle" font-size="9.5" fill="#1d4ed8">是否具备输出安全边界条件</text>
  <path d="M 276 70 L 276 104" stroke="#dc2626" stroke-width="1.6" fill="none" marker-end="url(#arr_g2_red)"/>
  <text x="284" y="91" text-anchor="start" font-size="9.5" font-weight="bold" fill="#b91c1c">否 (0)：队空且未完</text>
  <rect x="186" y="108" width="180" height="48" rx="6" fill="#fef2f2" stroke="#dc2626" stroke-width="1.6"/>
  <text x="276" y="128" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#991b1b">boundKnown = 0</text>
  <text x="276" y="145" text-anchor="middle" font-size="9.5" fill="#b91c1c">拖住本组 thresholdKnown = 0</text>
  <path d="M 366 45 L 398 45" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr_g2)"/>
  <text x="382" y="36" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#15803d">是(1)</text>
  <line x1="390" y1="35" x2="390" y2="142" stroke="#334155" stroke-width="1.3"/>
  <path d="M 390 88 L 400 88" stroke="#334155" stroke-width="1.3" fill="none" marker-end="url(#arr_g2)"/>
  <path d="M 390 142 L 400 142" stroke="#334155" stroke-width="1.3" fill="none" marker-end="url(#arr_g2)"/>
  <rect x="404" y="14" width="342" height="42" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="575" y="31" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#166534">处境 3：countReg &gt;= 3  →  bound = slot2.col（第 3 项）</text>
  <text x="575" y="47" text-anchor="middle" font-size="9.3" fill="#15803d">就算本拍最多弹走前 2 项，第 3 项及以后全 ≥ slot2.col</text>
  <rect x="404" y="66" width="342" height="42" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.6"/>
  <text x="575" y="83" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#1e3a8a">处境 2：countReg &lt; 3 &amp;&amp; !done  →  bound = tailSlot.col</text>
  <text x="575" y="99" text-anchor="middle" font-size="9.3" fill="#1d4ed8">生产者未完，取队尾列号：1项保稳留住，2项放行slot0留tail</text>
  <rect x="404" y="118" width="342" height="42" rx="6" fill="#f1f5f9" stroke="#475569" stroke-width="1.6"/>
  <text x="575" y="135" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#0f172a">处境 4：countReg &lt; 3 &amp;&amp; done  →  bound = 2^32 (+∞)</text>
  <text x="575" y="151" text-anchor="middle" font-size="9.3" fill="#334155">上游已彻底结束无新元素，彻底松绑放行剩余队尾元素</text>
  <rect x="14" y="172" width="732" height="40" rx="6" fill="#fff7ed" stroke="#ea580c" stroke-width="1.7"/>
  <text x="380" y="189" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#9a3412">处境 5（反压锁定最高优先级覆写）：when (heldReg &amp;&amp; !heldSecondReg &amp;&amp; countReg &gt;= 2)</text>
  <text x="380" y="204" text-anchor="middle" font-size="9.5" fill="#c2410c">上拍“只弹 1 项”遭遇下游反压被锁存 → 在成交前强制收紧 bound = slot1.col，防止组阈值涨过 slot1</text>
  <rect x="14" y="222" width="520" height="24" rx="4" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.2"/>
  <text x="274" y="238" text-anchor="middle" font-size="9.5" fill="#166534">33 位编码 [0 .. 2^32 - 1]（最高位 bit[32] = 0）：全部合法 32 位列号空间</text>
  <rect x="542" y="222" width="204" height="24" rx="4" fill="#fef2f2" stroke="#dc2626" stroke-width="1.2"/>
  <text x="644" y="238" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#991b1b">2^32 (0x1_0000_0000)：+∞ (bit[32]=1)</text>
</svg>

---

## 第 3 步：造出按窗口宽度动态分组求最小值的安全阈值器（手打 `GroupThreshold.scala`）

请在工程目录 `src/main/scala/spada/mpe/` 下新建文件 `GroupThreshold.scala`，完整敲入以下 56 行代码并保存：

```scala
package spada.mpe

import spinal.core._

// ============================================================================
// GroupThreshold：MPE 通道分组安全阈值计算器（对应论文 §4.1 Algorithm 2）
// 功能说明：
//   1. 根据窗口宽度 beta（1、2、4 或 8），把 lanes 条通道划分为 alpha = lanes / beta 个合并组。
//   2. 在每个合并组内部，只有当组内全部通道都已知边界（laneKnown 全为 1）时，该组阈值才有效。
//   3. 组内的公共安全阈值 threshold = 组内所有通道汇报的 bound 的最小值（min），并广播回组内各通道。
// ============================================================================
class GroupThreshold(val lanes: Int = 8, indexBits: Int = 32) extends Component {
  require(lanes > 0 && isPow2(lanes), "通道总数 lanes 必须是 2 的幂")

  val io = new Bundle {
    val beta           = in(UInt(log2Up(lanes + 1) bits))             // 当前合并组宽度（1、2、4 或 8）
    val laneKnown      = in(Bits(lanes bits))                         // 各通道的边界值是否有效可知
    val laneBound      = in(Vec(UInt((indexBits + 1) bits), lanes))   // 各通道上报的边界（含 +∞ 最高位）
    val thresholdKnown = out(Bits(lanes bits))                        // 广播回各通道：本组阈值是否有效
    val threshold      = out(Vec(UInt((indexBits + 1) bits), lanes))  // 广播回各通道的组内公共安全阈值
    val legalBeta      = out(Bool())                                  // 当前配置的 beta 是否合法
  }

  // 默认清零，再由命中的合法 groupSize 覆盖对应合并组的阈值
  io.thresholdKnown := 0
  io.legalBeta      := False
  for (laneIdx <- 0 until lanes) {
    io.threshold(laneIdx) := 0
  }

  // 当 lanes = 8 时，validBetas = Seq(1, 2, 4, 8)
  val validBetas = (0 to log2Up(lanes)).map(shift => 1 << shift)

  for (groupSize <- validBetas) {
    when(io.beta === groupSize) {
      io.legalBeta := True
      for (groupBase <- 0 until lanes by groupSize) {
        val groupIndices = groupBase until (groupBase + groupSize)

        // 组内每一条通道都必须已就绪，整组安全阈值才有效
        val groupAllKnown = groupIndices.map(i => io.laneKnown(i)).reduce(_ && _)

        // 求组内所有通道上报边界 bound 的最小值
        val groupMinBound = groupIndices
          .map(i => io.laneBound(i))
          .reduce((left, right) => Mux(left < right, left, right))

        // 把算出的组内公共阈值同时广播回组内每一条通道
        for (i <- groupIndices) {
          io.thresholdKnown(i) := groupAllKnown
          io.threshold(i)      := groupMinBound
        }
      }
    }
  }
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **构造校验 `isPow2` 与位数计算 `log2Up(lanes + 1)`（第 12～22 行）**：
   - **`isPow2(lanes)`**：SpinalHDL 提供的编译期数学工具函数，检查参数 `lanes` 是否为 2 的幂（1, 2, 4, 8, ...）；配合 **`require(...)`**（在生成电路图纸最开始执行的条件检查，不满足立刻中止并报中文错误），确保后续按 2 的幂切分组时不会多出半吊子通道。
   - **`UInt(log2Up(lanes + 1) bits)`**：复习 `log2Up(N)`——表示能够装下 `N` 种状态所需的最少二进制位数。当 `lanes = 8` 时，`beta` 的最大合法取值恰好就是 **`8`**（取值范围 $0 \sim 8$ 共 `9` 个整数），所以必须写 `log2Up(8 + 1) = log2Up(9) = 4` 位！如果粗心少写了 `+ 1` 写成 `log2Up(8) = 3` 位，3 位无符号数最大只能表达 `7`，配置 `beta = 8` 就会直接溢出回绕成 `0`！
   - **`Vec(UInt((indexBits + 1) bits), lanes)`**：构造一个长度为 `8` 的硬件信号数组，每个元素都是 **`33` 位**无符号整数导线（复习：`indexBits = 32` 留给列号，额外加 `1` 位给 $+\infty$ 标志位）。
2. **默认清零写法避免组合逻辑锁存器（第 25～29 行）**：
   - 注意看这 5 行把 `thresholdKnown`、`legalBeta` 以及全部 8 路 `threshold` 先行清 `0` / 置 `False`。这是因为 `GroupThreshold` 是一个**纯组合逻辑电路**（里面没有任何 `Reg` 时钟触发器）；在 SpinalHDL 里如果只写了后面的 `when(io.beta === groupSize)` 而没给默认赋值，一旦出现非法的 `beta`（比如 `0` 或 `3`），输出信号没有被赋值驱动，生成器就会直接报错（悬空未赋值的组合输出在 Verilog 中会综合出意料之外的锁存器 Latch）。先写默认值、后由命中分支覆盖（后写优先），是编写纯组合仲裁器的标准安全习惯。
3. **闭区间 `0 to ...` 与编译期位移 `1 << shift`（第 32 行）**：
   - 前面几个实验反复用过左闭右开区间 **`until`**（`0 until 8` 只到 `7`），而第 32 行用的是闭区间关键字 **`to`**！`0 to log2Up(8)` 就是包含右端点 `3` 的整数区间 `0, 1, 2, 3`。
   - `.map(shift => 1 << shift)` 对区间里每个整数做编译期左移：`1 << 0 = 1`、`1 << 1 = 2`、`1 << 2 = 4`、`1 << 3 = 8`，于是得到不可变序列 `validBetas = Seq(1, 2, 4, 8)`。
4. **带步长的区间 `by` 与双重 `for` 循环展开的硬件电路图（第 34～55 行）**：
   - **`0 until lanes by groupSize`**：`by` 指定遍历步长！例如当 `groupSize = 2` 时，取出的 `groupBase` 依次为 `0, 2, 4, 6`；再由 `groupBase until (groupBase + groupSize)` 切出这组所辖的通道号 `groupIndices`（如 `0 until 2` 即 `0, 1`）。
   - **一定要看透这里的 `for` 展开成了什么硬件！** 这 3 层循环和上面的 `require` 一样，全部在生成 Verilog 时瞬间执行展开完毕，最终生成 4 组并行的组合选择电路：
     - `groupAllKnown = groupIndices.map(i => io.laneKnown(i)).reduce(_ && _)`：把本组内所有 `laneKnown` 线用**与门**连起来（例如 `groupSize = 4` 时综合出一个 4 输入与门）。
     - `groupMinBound = groupIndices.map(i => io.laneBound(i)).reduce((left, right) => Mux(left < right, left, right))`：这里的 `.reduce` 没有用下划线简写，而是明写两个参数 `(left, right) => Mux(left < right, left, right)`——`Mux` 是二选一多路选择器（条件为真选 `left` 否则选 `right`），作用是“谁更小就输出谁”；经过 `reduce` 一级级串下去，综合成组内求最小值的比较器网络（当 `groupSize = 4` 时生成 3 颗 33 位比较器 + 3 颗 `Mux`）。
     - 内层 `for (i <- groupIndices)` 把算好的单组结果同时接回本组各个成员端口；外层再由 `when(io.beta === groupSize)` 包成一个 4 选 1 译码多路选择器——**整个 `GroupThreshold` 延迟严格为 0 个时钟周期**！

---

## 第 4 步：实现零整体移位、零组合反压的环形乘积缓冲队列（手打 `PQueue.scala`）

### 4.1 为什么抛弃 8 槽整体移位寄存器，改用固定槽位 + 3 位环形读写指针？

按照论文 §4.1 的估算，每条通道的 `PQueue` 默认深度为 $8$ 槽，而每个 `SparseElement` 携带 `row (32b) + col (32b) + value (16b) + task (16b) + last (1b)` 共 **$97$ 比特**。若照直觉采用传统的“移位寄存器数组队列”（永远让队首待在 `reg(0)`）：每次出队弹走 1 或 2 个元素，就必须把全队列剩下的 $8 \times 97 = 776$ 比特触发器在时钟沿集体搬移 1 格或 2 格；同时入队还要根据 `count` 经过复杂的 8 选 1 选通才写得进去，关键路径又长、翻转功耗又大。

本工程采用**基于 3 位无符号回绕读写指针的环形队列**重构：8 个 `ram[0..7]` 寄存器位置原地不动（写入哪个槽就一直待到被弹走覆盖为止），仅靠 3 个控制指针即可在 0 拍组合逻辑内索引出所有需要比对的槽位：
- **写指针 `wrPtrReg`（3 位，初始 `0`）**：指向“下一个新入队元素该写进哪个槽”。每次 `push.fire` 时写入 `ram(wrPtrReg)` 并让 `wrPtrReg + 1`；所以当前**最后刚写入的队尾元素**一定躺在上一格 **`tailSlot = ram(wrPtrReg - 1)`**！
- **读指针 `rdPtrReg`（3 位，初始 `0`）**：指向“当前全队最老的第 0 项”。因此队首连续 3 项直接固定连线到 **`slot0 = ram(rdPtrReg)`**、**`slot1 = ram(rdPtrReg + 1)`**、**`slot2 = ram(rdPtrReg + 2)`**；每次 `pop.fire` 弹出 1 项或 2 项时，只需让 `rdPtrReg + 1` 或 `+ 2`，完全不搬动 `ram` 中其余元素！
- **存量计数器 `countReg`（4 位，范围 `0..8`）**：每拍按 `- popCount + push.fire` 精确更新有效个数，`push.ready` 只需本地读取 `countReg < 8`，彻底切断下游 `pop.ready` 向乘法器的组合反压路径。

<svg viewBox="0 0 760 264" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px;">
  <defs>
    <marker id="arr_g3" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="arr_g3_red" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#dc2626"/>
    </marker>
    <marker id="arr_g3_blue" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#2563eb"/>
    </marker>
  </defs>
  <rect x="12" y="10" width="256" height="244" rx="8" fill="#fef2f2" fill-opacity="0.5" stroke="#dc2626" stroke-width="1.5"/>
  <text x="140" y="30" text-anchor="middle" font-size="11" font-weight="bold" fill="#991b1b">旧版方案：整体移位寄存器阵列</text>
  <g font-size="9.5" text-anchor="middle" fill="#7f1d1d">
    <rect x="24" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="38" y="70">R0</text>
    <rect x="53" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="67" y="70">R1</text>
    <rect x="82" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="96" y="70">R2</text>
    <rect x="111" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="125" y="70">R3</text>
    <rect x="140" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="154" y="70">R4</text>
    <rect x="169" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="183" y="70">R5</text>
    <rect x="198" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="212" y="70">R6</text>
    <rect x="227" y="50" width="28" height="32" fill="#ffffff" stroke="#dc2626" stroke-width="1.2"/><text x="241" y="70">R7</text>
  </g>
  <path d="M 67 84 L 67 98 L 38 98 L 38 85" stroke="#dc2626" stroke-width="1.1" fill="none" marker-end="url(#arr_g3_red)"/>
  <path d="M 96 84 L 96 107 L 38 107 L 38 86" stroke="#b91c1c" stroke-width="1.1" stroke-dasharray="3,2" fill="none"/>
  <path d="M 125 84 L 125 98 L 96 98 L 96 85" stroke="#dc2626" stroke-width="1.1" fill="none" marker-end="url(#arr_g3_red)"/>
  <path d="M 183 84 L 183 98 L 154 98 L 154 85" stroke="#dc2626" stroke-width="1.1" fill="none" marker-end="url(#arr_g3_red)"/>
  <path d="M 241 84 L 241 98 L 212 98 L 212 85" stroke="#dc2626" stroke-width="1.1" fill="none" marker-end="url(#arr_g3_red)"/>
  <rect x="24" y="124" width="232" height="114" rx="5" fill="#ffffff" stroke="#fca5a5" stroke-width="1.2"/>
  <text x="140" y="146" text-anchor="middle" font-size="10" font-weight="bold" fill="#991b1b">移位方案的两大硬件代价</text>
  <text x="34" y="168" font-size="9.5" fill="#334155">1. 每拍弹 1 或 2 项时，全队 8×97b</text>
  <text x="44" y="183" font-size="9.5" fill="#334155">= 776 位触发器集体搬移</text>
  <text x="34" y="204" font-size="9.5" fill="#334155">2. 写入与读取位置随 count 耦合，</text>
  <text x="44" y="219" font-size="9.5" fill="#334155">组合多路选择器扇出大、功耗高</text>
  <rect x="282" y="10" width="466" height="244" rx="8" fill="#eff6ff" fill-opacity="0.45" stroke="#2563eb" stroke-width="1.5"/>
  <text x="515" y="30" text-anchor="middle" font-size="11" font-weight="bold" fill="#1e3a8a">本章新版 PQueue：8 槽固定寄存器 + 3 位回绕指针 + 零反压隔离</text>
  <text x="454" y="48" text-anchor="middle" font-size="9" font-weight="bold" fill="#1d4ed8">3位无符号+2 模8回绕：(6+2)%8 = 0 → slot2</text>
  <text x="628" y="69" text-anchor="middle" font-size="9" font-weight="bold" fill="#15803d">rdPtr=6</text>
  <path d="M 628 73 L 628 84" stroke="#16a34a" stroke-width="1.4" fill="none" marker-end="url(#arr_g3)"/>
  <text x="676" y="69" text-anchor="middle" font-size="9" font-weight="bold" fill="#15803d">+1=7</text>
  <path d="M 674 73 L 674 84" stroke="#16a34a" stroke-width="1.4" fill="none" marker-end="url(#arr_g3)"/>
  <path d="M 608 86 C 590 54, 338 54, 338 82" stroke="#2563eb" stroke-width="1.35" stroke-dasharray="4,2" fill="none" marker-end="url(#arr_g3_blue)"/>
  <rect x="314" y="86" width="48" height="36" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="338" y="102" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#166534">ram(0)</text>
  <text x="338" y="115" text-anchor="middle" font-size="8.6" fill="#1d4ed8">slot2/tail</text>
  <rect x="362" y="86" width="48" height="36" fill="#f1f5f9" stroke="#64748b" stroke-width="1.2"/>
  <text x="386" y="102" text-anchor="middle" font-size="9.5" fill="#475569">ram(1)</text>
  <text x="386" y="115" text-anchor="middle" font-size="8.5" fill="#64748b">待写入</text>
  <rect x="410" y="86" width="48" height="36" fill="#f1f5f9" stroke="#64748b" stroke-width="1.2"/>
  <text x="434" y="102" text-anchor="middle" font-size="9.5" fill="#475569">ram(2)</text>
  <text x="434" y="115" text-anchor="middle" font-size="8.5" fill="#64748b">空闲</text>
  <rect x="458" y="86" width="48" height="36" fill="#f1f5f9" stroke="#64748b" stroke-width="1.2"/>
  <text x="482" y="102" text-anchor="middle" font-size="9.5" fill="#475569">ram(3)</text>
  <text x="482" y="115" text-anchor="middle" font-size="8.5" fill="#64748b">空闲</text>
  <rect x="506" y="86" width="48" height="36" fill="#f1f5f9" stroke="#64748b" stroke-width="1.2"/>
  <text x="530" y="102" text-anchor="middle" font-size="9.5" fill="#475569">ram(4)</text>
  <text x="530" y="115" text-anchor="middle" font-size="8.5" fill="#64748b">空闲</text>
  <rect x="554" y="86" width="48" height="36" fill="#f1f5f9" stroke="#64748b" stroke-width="1.2"/>
  <text x="578" y="102" text-anchor="middle" font-size="9.5" fill="#475569">ram(5)</text>
  <text x="578" y="115" text-anchor="middle" font-size="8.5" fill="#64748b">空闲</text>
  <rect x="602" y="86" width="48" height="36" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="626" y="102" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#166534">ram(6)</text>
  <text x="626" y="115" text-anchor="middle" font-size="8.6" fill="#166534">slot0(首)</text>
  <rect x="650" y="86" width="48" height="36" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="674" y="102" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#166534">ram(7)</text>
  <text x="674" y="115" text-anchor="middle" font-size="8.6" fill="#166534">slot1(次)</text>
  <path d="M 338 143 L 338 125" stroke="#2563eb" stroke-width="1.3" fill="none" marker-end="url(#arr_g3_blue)"/>
  <text x="338" y="156" text-anchor="middle" font-size="8.8" fill="#1e3a8a">tailSlot = wrPtr - 1</text>
  <path d="M 386 143 L 386 125" stroke="#ea580c" stroke-width="1.5" fill="none" marker-end="url(#arr_g3)"/>
  <text x="394" y="143" text-anchor="start" font-size="9.2" font-weight="bold" fill="#c2410c">wrPtrReg = 1（只写 1 槽，其余数据原地不动）</text>
  <rect x="298" y="170" width="212" height="58" rx="5" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.5"/>
  <text x="404" y="187" text-anchor="middle" font-size="10" font-weight="bold" fill="#166534">入队端：push.ready 零反压直通</text>
  <text x="404" y="203" text-anchor="middle" font-size="9.1" fill="#15803d">active &amp;&amp; !done &amp;&amp; !start &amp;&amp; count &lt; 8</text>
  <text x="404" y="218" text-anchor="middle" font-size="8.9" fill="#15803d">（只读本地状态寄存器，绝不看 pop.ready！）</text>
  <line x1="523" y1="170" x2="523" y2="229" stroke="#dc2626" stroke-width="2" stroke-dasharray="4,3"/>
  <text x="523" y="242" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#dc2626">切断组合路径</text>
  <rect x="536" y="170" width="198" height="58" rx="5" fill="#fff7ed" stroke="#ea580c" stroke-width="1.5"/>
  <text x="635" y="187" text-anchor="middle" font-size="10" font-weight="bold" fill="#9a3412">出队端：pop.ready 反压锁存</text>
  <text x="635" y="203" text-anchor="middle" font-size="9.1" fill="#c2410c">下游停顿时用 heldReg 锁住掩码</text>
  <text x="635" y="218" text-anchor="middle" font-size="8.9" fill="#c2410c">由 8 槽内部存量独立吸收停顿脉冲</text>
</svg>

### 4.2 推演 3 位无符号指针的初始读写推进与跨越 `6 -> 7 -> 0 -> 1` 回绕过程

因为默认队列深度 `depth = 8`，`ptrBits = log2Up(8) = 3` 位。在 SpinalHDL 中，两个 3 位无符号整数 `UInt(3 bits)` 直接相加或相减，结果仍保留 **3 位宽度**——硬件自然把第 4 位溢出进位/借位舍去，效果等价于自动模 8（`% 8`）回绕！

先看起步 5 拍（验证二从 `rdPtr=0, wrPtr=0, count=0` 起步连续推进前几项时）指针怎样定位 `slot0..2` 与 `tailSlot`（此时 `threshold = 100`）：

| 起步拍 | 本拍动作 | 边沿后有效槽位内容 | `rdPtr / wrPtr / count` | `slot0..2` 与 `tailSlot` 指向 | 本拍组合算出的 `bound` 与弹出 |
|---|---|---|---|---|---|
| `T=0`（复位） | `start=1` | 全空 | `0 / 0 / 0` | 无有效项 | `boundKnown=0`（空且未完） |
| `T=1` | 推入 `col=2` | `ram(0)=2` | `0 / 1 / 1` | `slot0=ram(0)=2`, `tail=ram(0)=2` | `bound=2`（`2<2` 假，不弹） |
| `T=2` | 推入 `col=4` | `ram(0)=2, ram(1)=4` | `0 / 2 / 2` | `slot0=ram(0)=2, slot1=ram(1)=4`, `tail=ram(1)=4` | `bound=4`（`2<4` 真！弹出 `2`） |
| `T=3` | 弹 `2` 且推入 `col=6` | `ram(1)=4, ram(2)=6` | `1 / 3 / 2` | `slot0=ram(1)=4, slot1=ram(2)=6`, `tail=ram(2)=6` | `bound=6`（`4<6` 真！弹出 `4`） |
| `T=4..5` | 一路推进直到跨越边界 | 有效项依次推进到槽 `5, 6, 7` | `5 / 6 / 1` | 紧接进入下方绕回边界表！ | 详见下表 `idx=6..9` |

再看 4 个高频回绕边界处的 **3 位无符号指针直算下标对照表**：

| 指针表达式 | 指针当前十进制与 3 位二进制 | 3 位加减二进制过程（保留低 3 位） | 结果十进制与实际读取物理槽位 |
|---|---|---|---|
| `rdPtrReg + U(1, 3 bits)` | `rdPtrReg = 6`（`3'b110`） | `3'b110 + 3'b001 = 3'b111` | `7` → 直取 `ram(7)` 作 `slot1` |
| `rdPtrReg + U(2, 3 bits)` | `rdPtrReg = 6`（`3'b110`） | `3'b110 + 3'b010 = 4'b1000` → **丢弃最高位 `1` 得 `3'b000`** | **`0` → 直取 `ram(0)` 作 `slot2`** |
| `rdPtrReg + U(2, 3 bits)` | `rdPtrReg = 7`（`3'b111`） | `3'b111 + 3'b010 = 4'b1001` → **丢弃最高位 `1` 得 `3'b001`** | **`1` → 直取 `ram(1)` 作 `slot2`** |
| `wrPtrReg - U(1, 3 bits)` | `wrPtrReg = 0`（`3'b000`） | `3'b000 - 3'b001` → 无符号借位后低 3 位为 **`3'b111`** | **`7` → 直取 `ram(7)` 作 `tailSlot`** |

最后直接追踪 `PQueueThresholdSim.scala` 验证二（12 个连续元素入队，且在第 7 拍 `idx == 7` 故意拉低 `pop.ready = false` 施加 1 拍反压）跨过 `6 -> 7 -> 0 -> 1` 指针边界的真实硬件每拍状态表（此期间 `thresholdKnown=1, threshold=100`）：

| 仿真步 `idx` | 上升沿前状态 (`rdPtr / wrPtr / count`) | 入队写入槽 (`push.fire`) | 下游 `pop.ready` | 当拍是否反压锁定？(`heldReg` 次拍值) | 出队弹出项与个数 (`popCount`) | 上升沿后新指针 (`rdPtr' / wrPtr' / count'`) | 关键微架构现象 |
|---|---|---|---|---|---|---|---|
| **`idx = 6`** | `5(3'b101) / 6(3'b110) / 1`（`ram(5)=12`） | 写 `ram(6) = 14` | `1` | 无反压（`held=0`） | 弹 `ram(5)=12`（`popCount=1`） | **`6(3'b110) / 7(3'b111) / 1`**（剩 `ram(6)=14`） | 读写指针并肩推进至边界 `6` 与 `7` |
| **`idx = 7`** | `6(3'b110) / 7(3'b111) / 1`（`ram(6)=14`） | **正常写 `ram(7) = 16`！** | **`0`（人为反压！）** | `pop.valid=1` 且 `!ready` → **`held=1, heldSecond=0`** | **`0`（反压被截！）** | **`6(3'b110) / 0(3'b000) / 2`**（`ram(6)=14, ram(7)=16`） | **亮点 1**：`pop.ready=0` 时 `push` 仍写通！且 **`wrPtr` 7→0 回绕**！ |
| **`idx = 8`** | `6(3'b110) / 0(3'b000) / 2`（`ram(6)=14, ram(7)=16`） | 写 `ram(0) = 18`（已回绕到槽 0！） | **`1`（恢复）** | `held=1, heldSecond=0` 生效 → 成交后 `held` 清 **`0`** | 虽 `count=2`，因 `heldSecond=0` **仅弹 `ram(6)=14`**（`1` 项） | **`7(3'b111) / 1(3'b001) / 2`**（`ram(7)=16, ram(0)=18`） | **亮点 2**：死守协议仅弹 1 项不跳变，同时用 `tailSlot = ram(0-1) = ram(7)` |
| **`idx = 9`** | `7(3'b111) / 1(3'b001) / 2`（`ram(7)=16, ram(0)=18`） | 写 `ram(1) = 20` | `1` | 无反压（`held=0`） | **`slot0=ram(7)=16`, `slot1=ram(7+1=0)=18`**，齐弹 **`2` 项**！ | **`1(3'b001) / 2(3'b010) / 1`**（剩 `ram(1)=20`） | **亮点 3**：`rdPtr=7` 加 2 自动越界回绕为 `1`（`7 -> 0 -> 1`）！ |

### 4.3 完整写出环形队列硬件模块（手打 `PQueue.scala`）

请在工程目录 `src/main/scala/spada/mpe/` 下新建文件 `PQueue.scala`，完整敲入以下 145 行代码并保存：

```scala
package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// PQueueBatch：PQueue 单拍向双调排序网络弹出的最多 2 个元素批次
// ============================================================================
case class PQueueBatch(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val items = Vec(SparseElement(indexBits, taskBits), 2) // 队首第 0 项与第 1 项
  val mask  = Bits(2 bits)                               // bit 0 / bit 1 指示对应槽位是否有效
}

// ============================================================================
// PQueue：环形读写指针实现的安全阈值门控乘积队列（对应论文 §4.1 Algorithm 2 与 Figure 4 中下）
// 设计亮点：
//   1. 采用 2 的幂深度（默认 8 槽）+ 3 位环形读写指针（rdPtrReg / wrPtrReg），
//      入队只写 ram(wrPtrReg)，出队只加 rdPtrReg（+1 或 +2），零整体寄存器移位开销！
//   2. 按 Algorithm 2 计算 33 位安全边界 bound：
//      - 存量 >= 3：第 3 项列号 slot2.col（防队首全走后仍能守住后续最小列）；
//      - 存量 < 3 且生产者未完：队尾列号 tailSlot.col（防止未入队的更近列号被同组超前）；
//      - 存量 < 3 且生产者已完：+∞（2^indexBits，彻底解除对同组其他通道的限制）。
//   3. 只有当队首元素 col 严格小于组阈值 threshold 时才允许弹出（同时守住跨拍序与同列同拍汇聚）。
// ============================================================================
class PQueue(
  val depth: Int = 8,
  indexBits: Int = 32,
  taskBits: Int  = 16
) extends Component {
  require(depth >= 4 && isPow2(depth), "环形 PQueue 至少需访问第 3 项且依赖无符号回绕，depth 须为 >= 4 的 2 的幂")

  private val ptrBits      = log2Up(depth)
  private val countBits    = log2Up(depth + 1)
  private val plusInfinity = U(BigInt(1) << indexBits, (indexBits + 1) bits)

  val io = new Bundle {
    val start            = in(Bool())                                     // 启动新任务（清空完成与锁存标志）
    val producerComplete = in(Bool())                                     // 上游乘法通道已彻底生产完毕脉冲
    val push             = slave(Stream(SparseElement(indexBits, taskBits)))
    val thresholdKnown   = in(Bool())                                     // 本组公共阈值是否有效
    val threshold        = in(UInt((indexBits + 1) bits))                 // 组公共安全阈值（含 +∞ 高位）
    val pop              = master(Stream(PQueueBatch(indexBits, taskBits)))
    val occupancy        = out(UInt(countBits bits))                      // 当前有效存量（0..depth）
    val boundKnown       = out(Bool())                                    // 本队列是否已能提供安全边界
    val bound            = out(UInt((indexBits + 1) bits))                // 本队列上报的安全边界值
    val started          = out(Bool())                                    // 队列是否处于激活状态
    val complete         = out(Bool())                                    // 上游是否已宣告生产结束
  }

  // ---------- 1. 环形寄存器存储器与指针状态 ----------
  val ram           = Vec.fill(depth)(Reg(SparseElement(indexBits, taskBits)))
  val rdPtrReg      = RegInit(U(0, ptrBits bits))
  val wrPtrReg      = RegInit(U(0, ptrBits bits))
  val countReg      = RegInit(U(0, countBits bits))
  val activeReg     = RegInit(False)
  val doneReg       = RegInit(False)
  val heldReg       = RegInit(False) // 下游反压时锁住已展出的弹出批次，确保握手稳定性
  val heldSecondReg = RegInit(False) // 反压锁定期间是否连同第 2 项一起弹出

  // 利用 ptrBits 位无符号加减自动模 depth 回绕，直取前 3 项与队尾项
  val slot0    = ram(rdPtrReg)
  val slot1    = ram(rdPtrReg + U(1, ptrBits bits))
  val slot2    = ram(rdPtrReg + U(2, ptrBits bits))
  val tailSlot = ram(wrPtrReg - U(1, ptrBits bits))

  // ---------- 2. 论文 Algorithm 2 安全边界计算 ----------
  io.occupancy := countReg
  io.started   := activeReg
  io.complete  := doneReg

  io.boundKnown := activeReg && ((countReg =/= 0) || doneReg)
  io.bound      := plusInfinity

  when(countReg >= 3) {
    io.bound := slot2.col.resize(indexBits + 1)
  } elsewhen (!doneReg && (countReg =/= 0)) {
    io.bound := tailSlot.col.resize(indexBits + 1)
  }

  // 若上一拍因下游反压而锁定“仅弹 1 项”，在成交前不能放宽组阈值越过仍在队中的 slot1
  when(heldReg && !heldSecondReg && (countReg >= 2)) {
    io.bound := slot1.col.resize(indexBits + 1)
  }

  // ---------- 3. 阈值门控弹出与零组合反压入队 ----------
  val firstCanPop = activeReg && io.thresholdKnown && (countReg =/= 0) &&
    (slot0.col.resize(indexBits + 1) < io.threshold)
  val secondCanPop = firstCanPop && (countReg >= 2) &&
    (slot1.col.resize(indexBits + 1) < io.threshold)
  val popTwoItems = Mux(heldReg, heldSecondReg, secondCanPop)

  io.pop.valid    := (heldReg || firstCanPop) && !io.start
  io.pop.items(0) := slot0
  io.pop.items(1) := slot1
  when(!popTwoItems) {
    io.pop.items(1).row   := 0
    io.pop.items(1).col   := 0
    io.pop.items(1).value := 0
    io.pop.items(1).task  := 0
    io.pop.items(1).last  := False
  }
  io.pop.mask := Mux(popTwoItems, B"11", B"01")

  val popCount = UInt(countBits bits)
  popCount := 0
  when(io.pop.fire) {
    popCount := Mux(popTwoItems, U(2, countBits bits), U(1, countBits bits))
  }

  // push.ready 仅取决于自身存量与状态寄存器，彻底切断下游 ready -> 上游 ready 的组合路径
  io.push.ready := activeReg && !doneReg && !io.start && (countReg < depth)

  // ---------- 4. 指针步进、反压锁定与新任务复位 ----------
  when(io.pop.valid && !io.pop.ready && !heldReg) {
    heldReg       := True
    heldSecondReg := secondCanPop
  }
  when(io.pop.fire || io.start) {
    heldReg := False
  }

  when(io.pop.fire) {
    rdPtrReg := rdPtrReg + popCount.resize(ptrBits)
  }
  when(io.push.fire) {
    ram(wrPtrReg) := io.push.payload
    wrPtrReg      := wrPtrReg + 1
  }
  countReg := countReg - popCount + io.push.fire.asUInt.resize(countBits)

  when(io.producerComplete && activeReg) {
    doneReg := True
  }
  when(io.start) {
    assert(countReg === 0, "PQueue 启动新任务时队列必须处于空状态")
    rdPtrReg      := 0
    wrPtrReg      := 0
    countReg      := 0
    activeReg     := True
    doneReg       := io.producerComplete
    heldReg       := False
    heldSecondReg := False
  }
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **`PQueueBatch`、`private` 修饰符与 `BigInt(1) << indexBits`（第 10～35 行）**：
   - `PQueueBatch`：打包了 `items(0..1)` 与 `mask`（`Bits(2 bits)`，最低位 `mask(0)` 恒在有效弹出时为 `1`，`mask(1)` 为 `1` 表示当拍弹出 2 项），供后端 `BitonicNetwork` 直接拆成 2 个输入槽位。
   - **`private val ptrBits / countBits / plusInfinity`**：在 `val` 前加上 **`private`**，代表这三个内部常量仅在 `PQueue` 类自己花括号内部可见，既方便复用位宽表达式，也不会暴露成对外属性。
   - **为什么必须写成 `BigInt(1) << indexBits` 而不是 `1 << indexBits`？**：这是 Scala 初学者的高危暗坑！普通字面量 `1` 是 `32` 位有符号整数 `Int`，在 JVM/Scala 规范中对 `Int` 左移 `32` 位会先将移位量对 `32` 取模，即 **`1 << 32` 的计算结果竟然等于 `1` 而不是 $2^{32}$**！用任意精度大整数 **`BigInt(1)`** 执行左移 `32`，才会老老实实得到精确的 $2^{32} = 4294967296$，再通过 `U(..., 33 bits)` 构造出第 32 位为 `1`、低 32 位全 `0` 的 33 位常量 `plusInfinity`。
2. **所有 IO 端口与 7 个状态寄存器（第 37～59 行）**：
   - 控制与状态接口：`start`（高电平启动新任务）、`producerComplete`（上游 `MultiplyLane` 排空后发来的生产结束脉冲）、`occupancy`（当前存量 `0..depth`）、`boundKnown` / `bound`（上报给 `GroupThreshold`）、`thresholdKnown` / `threshold`（接收回传的组安全阈值）、`started` / `complete`（供顶层 `Mpe` 判断前端排空时机）。
   - **`val ram = Vec.fill(depth)(Reg(SparseElement(indexBits, taskBits)))`**：复习 `Vec.fill(N)(...)`，它在电路里创建 `8` 个可硬件下标直接读取的 `SparseElement` 寄存器槽。注意这里使用的是不带复位初值的 **`Reg(...)`**（而非 `RegInit(...)`），因为 `8 × 97 = 776` 比特存储体无需全局复位清零，只要由 `rdPtrReg / wrPtrReg / countReg` 门控即可绝不读出未写过的垃圾值，大幅节约芯片复位树布线面积！
   - 反压锁定寄存器 **`heldReg`** 与 **`heldSecondReg`**：只要某拍 `pop.valid = 1` 且下游 `pop.ready = 0`（反压！），`heldReg` 就立刻记下“我已经亮出一批有效输出还没成交”，同时用 `heldSecondReg` 记下“亮出的那批到底是 1 项还是 2 项”。在握手成交前（`pop.fire` 之前），队首只能一直保持当时承诺的那 1 项或 2 项不变。
3. **无符号指针直接加减回绕与 `.resize(indexBits + 1)`（第 62～65、75～84 行）**：
   - 第 62～65 行用 `rdPtrReg + U(1, ptrBits bits)`、`rdPtrReg + U(2, ptrBits bits)`、`wrPtrReg - U(1, ptrBits bits)` 直接索引出 `slot0`、`slot1`、`slot2` 和 `tailSlot`。因为两操作数都是 **`3` 位无符号数 `UInt(3 bits)`**，相加相减后依然只有 `3` 位（自动模 `8` 回绕），硬件只需几颗极小的 3 位全加器与 8 选 1 读多路器，没有任何比较跳转或取模运算。
   - **`.resize(indexBits + 1)`**：`slot2.col` 原生位宽是 `32` 位，而 `io.bound` 是 `33` 位。调用 `.resize(33)` 会在高位自动补 `1` 个 `0` 进行**无符号零扩展**，使之既保留完整数值，又能与 `plusInfinity` 统一比大小。
   - **后写优先（Last Assignment Wins）覆盖规律（第 73～84 行）**：注意第 73 行默认先赋 `io.bound := plusInfinity`，接着用 `when(countReg >= 3)` / `elsewhen` 处理第 2.1 节的分支 1 与分支 2，最后在第 82 行单独补了一个 `when(heldReg && !heldSecondReg && (countReg >= 2))`。当下游反压锁住“只弹第 0 项”时，虽然第 75 行的 `countReg >= 3` 可能先把它赋成了 `slot2.col`，但第 82 行的语句在代码更靠后，SpinalHDL 会按“后写覆盖先写”把它安全收紧成 **`slot1.col`**！
4. **严格 `<` 门控弹出、二进制字面量 `B"11"` 与零反压 `push.ready`（第 87～112 行）**：
   - 第 87～90 行定义 `firstCanPop`（队首 `slot0.col < threshold`）和 `secondCanPop`（在第 1 项能弹且至少有 2 项时，检查 `slot1.col < threshold`）。这里必须全部用**严格小于 `<`**。
   - 第 91 行 `val popTwoItems = Mux(heldReg, heldSecondReg, secondCanPop)`：若正处于反压锁定中，绝不看此刻新计算出来的 `secondCanPop`（防 `threshold` 忽然变大引发多弹 1 项破坏握手稳定！），必须沿用锁定时记录的 `heldSecondReg`。
   - 第 96～103 行：当仅弹出 1 项时把不用的 `items(1)` 所有子字段清零，并用二进制位串字面量 **`B"11"`** / **`B"01"`** 输出 `mask`（表示 2 位 `Bits` 常量 `11` 或 `01`）。
   - 第 112 行 **`io.push.ready := activeReg && !doneReg && !io.start && (countReg < depth)`**：整条赋值右侧只包含内部状态寄存器与 `io.start`，彻底断开了“下游 `pop.ready` → 本级组合逻辑 → 上游 `push.ready`”的反压传播链。
5. **位宽截取 `.resize(ptrBits)`、`Bool` 转 `UInt` 与仿真时序断言 `assert`（第 123～144 行）**：
   - **`popCount.resize(ptrBits)`**（第 124 行）：`popCount` 为表示 `0..8` 存量差，位宽是 `countBits = 4` 位；而读指针 `rdPtrReg` 只有 `3` 位（`ptrBits = 3`），所以必须显式 `.resize(ptrBits)` 把它截窄回 `3` 位后才能与 `rdPtrReg` 无符号回绕相加。
   - **`io.push.fire.asUInt.resize(countBits)`**（第 130 行）：`.fire`（即 `valid && ready` 成交脉冲）是个 1 位布尔 `Bool`，先调用 `.asUInt` 变成 1 位无符号 `0/1`，再 `.resize(4)` 扩成 4 位无符号数，从而在单行内实现“同拍只进（`+1`）、同拍只出（`-1` 或 `-2`）、同进同出（净变化 `0` 或 `-1`）”的精确存量更新。因为弹出 1 项前必有 `countReg >= 1`、弹出 2 项前必有 `countReg >= 2`，`countReg - popCount` 永不发生下溢！
   - **`assert(countReg === 0, "...")`**（第 136 行）：区别于第 31 行在生成 Verilog 前跑一次的 Scala **`require`**，这里的 **`assert`** 是 SpinalHDL 的**硬件仿真期时序断言**！它会随电路一起综合进仿真模型里，在仿真每个时钟沿检查是否违背条件——若有人在队列尚未排空时强行打高 `io.start`，仿真会立即打断并报错。
   - **第 141 行 `doneReg := io.producerComplete`**：因为写在 `when(io.start)` 花括号内且在上面第 132 行的 `when(io.producerComplete && activeReg)` 之后，如果遇到空行任务使得 `start` 和 `producerComplete` 在同一拍拉高（此时 `activeReg` 尚为 `False`），这句也能靠后写优先精确把 `doneReg` 置 `True`，不丢结束脉冲！

---

## 第 5 步：跑通分组仲裁、指针回绕与同列同拍对齐三层仿真（手打 `PQueueThresholdSim.scala`）

请在工程目录 `src/main/scala/spada/sim/` 下新建文件 `PQueueThresholdSim.scala`，完整敲入以下 226 行代码并保存：

```scala
package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common._
import spada.mpe._

// 将 2 颗环形 PQueue 与 1 颗 GroupThreshold 连成同组（beta = 2）门控弹出验证子系统
class TwoPQueueGroupTop(depth: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Component {
  val io = new Bundle {
    val start            = in(Bool())
    val producerComplete = in(Bits(2 bits))
    val push             = Vec(slave(Stream(SparseElement(indexBits, taskBits))), 2)
    val pop              = Vec(master(Stream(PQueueBatch(indexBits, taskBits))), 2)
    val threshold        = out(UInt((indexBits + 1) bits))
    val thresholdKnown   = out(Bool())
    val occupancy        = Vec(out(UInt(log2Up(depth + 1) bits)), 2)
  }

  val queues = Array.fill(2)(new PQueue(depth, indexBits, taskBits))
  val gt     = new GroupThreshold(lanes = 8, indexBits = indexBits)

  gt.io.beta := 2
  val plusInfinity = U(BigInt(1) << indexBits, (indexBits + 1) bits)
  for (i <- 2 until 8) {
    gt.io.laneKnown(i) := True
    gt.io.laneBound(i) := plusInfinity
  }

  for (i <- 0 until 2) {
    queues(i).io.start            := io.start
    queues(i).io.producerComplete := io.producerComplete(i)
    queues(i).io.push             << io.push(i)
    io.pop(i)                     << queues(i).io.pop
    io.occupancy(i)               := queues(i).io.occupancy
    gt.io.laneKnown(i)            := queues(i).io.boundKnown
    gt.io.laneBound(i)            := queues(i).io.bound
    queues(i).io.thresholdKnown   := gt.io.thresholdKnown(i)
    queues(i).io.threshold        := gt.io.threshold(i)
  }
  io.threshold      := gt.io.threshold(0)
  io.thresholdKnown := gt.io.thresholdKnown(0)
}

object PQueueThresholdSim extends App {
  SimEnv.init()

  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new GroupThreshold())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new PQueue())
  println("[Verilog] 已生成 generated_verilog/GroupThreshold.v 与 generated_verilog/PQueue.v")

  // 验证一：GroupThreshold 对 beta = 1, 2, 4, 8 四种窗口宽度与局部未就绪掩码的精确裁决
  SimConfig.withVerilator.compile(new GroupThreshold(8, 32)).doSim { dut =>
    val bounds = Seq(9L, 8L, 15L, 12L, 20L, 5L, 7L, 11L)
    for (i <- 0 until 8) dut.io.laneBound(i) #= bounds(i)

    def checkBeta(betaVal: Int, knownMask: Int, expKnown: Int, expThresh: Seq[Long]): Unit = {
      dut.io.beta      #= betaVal
      dut.io.laneKnown #= knownMask
      sleep(1)
      assert(dut.io.legalBeta.toBoolean, s"beta=$betaVal 应合法")
      assert(dut.io.thresholdKnown.toInt == expKnown, s"thresholdKnown=${dut.io.thresholdKnown.toInt} != $expKnown")
      for (i <- 0 until 8 if ((expKnown >> i) & 1) == 1) {
        val got = dut.io.threshold(i).toBigInt.toLong
        assert(got == expThresh(i), s"beta=$betaVal lane=$i threshold=$got != ${expThresh(i)}")
      }
      println(f"[GroupThreshold][beta=$betaVal] knownMask=0x$knownMask%02X -> thKnow=0x${dut.io.thresholdKnown.toInt}%02X th=(${expThresh.mkString(",")})")
    }

    checkBeta(1, 0xff, 0xff, Seq(9, 8, 15, 12, 20, 5, 7, 11))
    checkBeta(2, 0xff, 0xff, Seq(8, 8, 12, 12, 5, 5, 7, 7))
    checkBeta(4, 0xff, 0xff, Seq(8, 8, 8, 8, 5, 5, 5, 5))
    checkBeta(8, 0xff, 0xff, Seq.fill(8)(5L))
    checkBeta(2, 0xfd, 0xfc, Seq(0, 0, 12, 12, 5, 5, 7, 7)) // lane1 未知仅封锁第 0 组，其余 3 组不受阻！
    println("[PASS] 验证一：GroupThreshold 全部 4 种窗口分组与组间隔离门控断言通过！")
  }

  // 验证二：单 PQueue 环形指针越界回绕（6 -> 7 -> 0 -> 1）与反压锁存稳定性
  SimConfig.withVerilator.compile(new PQueue(8, 32, 16)).doSim { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.start            #= false
    dut.io.producerComplete #= false
    dut.io.push.valid       #= false
    dut.io.thresholdKnown   #= false
    dut.io.threshold        #= 0
    dut.io.pop.ready        #= true
    dut.clockDomain.waitSampling()

    dut.io.start #= true
    dut.clockDomain.waitSampling()
    dut.io.start #= false

    val sentCols = mutable.ArrayBuffer[Long]()
    val gotCols  = mutable.ArrayBuffer[Long]()

    // 连续推入 12 个元素（超过 depth=8 触发 rdPtr/wrPtr 越过 7 回绕到 0..3），其间故意加反压测试 heldReg
    for (idx <- 0 until 12) {
      val col = (idx + 1) * 2L
      dut.io.push.valid         #= true
      dut.io.push.payload.row   #= 3
      dut.io.push.payload.col   #= col
      dut.io.push.payload.value #= 0x3f80 + idx
      dut.io.push.payload.task  #= 1
      dut.io.push.payload.last  #= (idx == 11)
      // 在存量 >= 3 时拉高大阈值允许弹出，但第 7 拍故意拉低 pop.ready 测试反压锁定
      val stallNow = (idx == 7)
      dut.io.thresholdKnown #= true
      dut.io.threshold      #= 100L
      dut.io.pop.ready      #= !stallNow
      sleep(1)

      while (!dut.io.push.ready.toBoolean) {
        if (dut.io.pop.valid.toBoolean && dut.io.pop.ready.toBoolean) {
          val m = dut.io.pop.mask.toInt
          if ((m & 1) != 0) gotCols += dut.io.pop.items(0).col.toLong
          if ((m & 2) != 0) gotCols += dut.io.pop.items(1).col.toLong
        }
        dut.clockDomain.waitSampling()
        sleep(1)
      }
      if (dut.io.pop.valid.toBoolean && dut.io.pop.ready.toBoolean) {
        val m = dut.io.pop.mask.toInt
        if ((m & 1) != 0) gotCols += dut.io.pop.items(0).col.toLong
        if ((m & 2) != 0) gotCols += dut.io.pop.items(1).col.toLong
      }
      sentCols += col
      dut.clockDomain.waitSampling()
      dut.io.push.valid #= false
      sleep(1)
    }

    // 生产结束，触发 +∞（2^32）放行最后不足 3 项的队尾元素
    dut.io.producerComplete #= true
    dut.io.pop.ready        #= true
    dut.io.threshold        #= (BigInt(1) << 32)
    sleep(1)
    var cycles = 0
    while (gotCols.length < 12 && cycles < 40) {
      if (dut.io.pop.valid.toBoolean && dut.io.pop.ready.toBoolean) {
        val m = dut.io.pop.mask.toInt
        if ((m & 1) != 0) gotCols += dut.io.pop.items(0).col.toLong
        if ((m & 2) != 0) gotCols += dut.io.pop.items(1).col.toLong
      }
      dut.clockDomain.waitSampling()
      sleep(1)
      cycles += 1
    }
    assert(gotCols == sentCols, s"环形回绕前后列号序列不匹配: got=$gotCols, expected=$sentCols")
    println(s"[PQueue][环形指针回绕] 顺序入队并反压回绕共 12 项: ${gotCols.mkString(",")} (occupancy=${dut.io.occupancy.toInt})")
    println("[PASS] 验证二：PQueue 环形读写指针回绕与反压锁存稳定性断言通过！")
  }

  // 验证三：双 PQueue 同组门控弹出——停顿等待慢通道、并强制同列 col=5 在同一拍齐发
  SimConfig.withVerilator.compile(new TwoPQueueGroupTop(8, 32, 16)).doSim { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.start            #= false
    dut.io.producerComplete #= 0
    for (i <- 0 until 2) {
      dut.io.push(i).valid #= false
      dut.io.pop(i).ready  #= true
    }
    dut.clockDomain.waitSampling()

    dut.io.start #= true
    dut.clockDomain.waitSampling()
    dut.io.start #= false

    def pushOne(lane: Int, col: Long): Unit = {
      dut.io.push(lane).valid         #= true
      dut.io.push(lane).payload.row   #= 0
      dut.io.push(lane).payload.col   #= col
      dut.io.push(lane).payload.value #= 0x3f80
      dut.io.push(lane).payload.task  #= 0
      dut.io.push(lane).payload.last  #= false
    }

    // 通道 0 先推进 1, 5, 9（此时通道 1 尚无数据，boundKnown=0 应阻止通道 0 抢跑！）
    for (c <- Seq(1L, 5L, 9L)) {
      pushOne(0, c)
      dut.clockDomain.waitSampling()
    }
    dut.io.push(0).valid #= false
    dut.clockDomain.waitSampling()
    assert(!dut.io.thresholdKnown.toBoolean && !dut.io.pop(0).valid.toBoolean, "通道 1 未给边界前，通道 0 不得抢先弹出！")
    println("[TwoPQueue][门控停等] 通道 0 已有 [1,5,9]，但因通道 1 边界未知，thresholdKnown=false 安全拦截未弹出")

    // 通道 1 到达 col=3：此时通道 0 bound=slots(2)=9，通道 1 bound=tail=3 -> threshold = min(9,3) = 3！
    // 只有严格小于 3 的 col=1 能弹出，同为 5 的通道 0 必须留待 col=5 到齐！
    pushOne(1, 3L)
    dut.clockDomain.waitSampling()
    dut.io.push(1).valid #= false
    sleep(1)
    val popCycle1 = (0 until 2).map { i =>
      if (dut.io.pop(i).valid.toBoolean) (0 until 2).filter(s => ((dut.io.pop(i).mask.toInt >> s) & 1) == 1).map(s => dut.io.pop(i).items(s).col.toLong) else Seq.empty
    }
    assert(dut.io.threshold.toBigInt.toLong == 3L && popCycle1(0) == Seq(1L) && popCycle1(1).isEmpty)
    println(s"[TwoPQueue][门槛=3] 仅弹出 col=1；通道0的 col=5 因 5<3 为假被准确留住，等待通道1后续小列")
    dut.clockDomain.waitSampling()

    // 通道 1 到达 col=5：此时通道 0 bound=tail=9，通道 1 bound=tail=5 -> threshold = 5！
    // 通道 1 弹出 col=3（3 < 5），而双路的 col=5 因 5 < 5 为假全被截住，绝不提前放走任一侧！
    pushOne(1, 5L)
    dut.clockDomain.waitSampling()
    dut.io.push(1).valid #= false
    sleep(1)
    def peekPopCols(i: Int): Seq[Long] =
      if (dut.io.pop(i).valid.toBoolean) (0 until 2).filter(s => ((dut.io.pop(i).mask.toInt >> s) & 1) == 1).map(s => dut.io.pop(i).items(s).col.toLong) else Seq.empty
    assert(dut.io.threshold.toBigInt.toLong == 5L && peekPopCols(0).isEmpty && peekPopCols(1) == Seq(3L))
    println(s"[TwoPQueue][门槛=5] 仅 Lane1 弹出 col=3；双路 col=5 因 5<5 为假被同期拦截，强制齐步等待")
    dut.clockDomain.waitSampling()

    // 双通道均宣告完工 -> threshold 升至 +∞（2^32），两条队列里的 col=5 在同一拍齐发入排序树！
    dut.io.producerComplete #= 3
    dut.clockDomain.waitSampling()
    sleep(1)
    assert(dut.io.threshold.toBigInt == (BigInt(1) << 32))
    val sameCycleCols = (0 until 2).map(peekPopCols)
    assert(sameCycleCols(0) == Seq(5L, 9L) && sameCycleCols(1) == Seq(5L))
    println(s"[TwoPQueue][同列汇聚同拍齐发] threshold=+Inf，Lane0 弹出 ${sameCycleCols(0).mkString(",")}，Lane1 弹出 ${sameCycleCols(1).mkString(",")}（双路 col=5 同拍汇聚！）")
    println("[PASS] 验证三：Algorithm 2 跨拍保序与同列同拍汇聚断言全部通过！")
  }
}
```

### 点击 `run` 后的实测终端输出

```text
[Verilog] 已生成 generated_verilog/GroupThreshold.v 与 generated_verilog/PQueue.v
...
[GroupThreshold][beta=1] knownMask=0xFF -> thKnow=0xFF th=(9,8,15,12,20,5,7,11)
[GroupThreshold][beta=2] knownMask=0xFF -> thKnow=0xFF th=(8,8,12,12,5,5,7,7)
[GroupThreshold][beta=4] knownMask=0xFF -> thKnow=0xFF th=(8,8,8,8,5,5,5,5)
[GroupThreshold][beta=8] knownMask=0xFF -> thKnow=0xFF th=(5,5,5,5,5,5,5,5)
[GroupThreshold][beta=2] knownMask=0xFD -> thKnow=0xFC th=(0,0,12,12,5,5,7,7)
[PASS] 验证一：GroupThreshold 全部 4 种窗口分组与组间隔离门控断言通过！
...
[PQueue][环形指针回绕] 顺序入队并反压回绕共 12 项: 2,4,6,8,10,12,14,16,18,20,22,24 (occupancy=0)
[PASS] 验证二：PQueue 环形读写指针回绕与反压锁存稳定性断言通过！
...
[TwoPQueue][门控停等] 通道 0 已有 [1,5,9]，但因通道 1 边界未知，thresholdKnown=false 安全拦截未弹出
[TwoPQueue][门槛=3] 仅弹出 col=1；通道0的 col=5 因 5<3 为假被准确留住，等待通道1后续小列
[TwoPQueue][门槛=5] 仅 Lane1 弹出 col=3；双路 col=5 因 5<5 为假被同期拦截，强制齐步等待
[TwoPQueue][同列汇聚同拍齐发] threshold=+Inf，Lane0 弹出 5,9，Lane1 弹出 5（双路 col=5 同拍汇聚！）
[PASS] 验证三：Algorithm 2 跨拍保序与同列同拍汇聚断言全部通过！
[success]
```

### 本段仿真与写法要点拆解

1. **为什么 `TwoPQueueGroupTop` 要把未使用的 `2..7` 通道赋成 `True` 和 `plusInfinity`？（第 28～31 行）**：
   - 仿真用的 `GroupThreshold` 仍是完整的 8 通道生产版组件；如果不给 `laneKnown(2..7)` 和 `laneBound(2..7)` 驱动值，Verilator 编译 Verilog 时就会检测到未连接的悬浮输入端口或不定态 `X` 传播。把空闲通道全置已知且边界设为 $+\infty$，既消除任何悬浮端口告警，又不影响第 0 组（通道 `0, 1`）的工作。
2. **用 `toBigInt.toLong` 读取 33 位信号与 Scala 带守卫 `for` 循环（第 67～70 行）**：
   - 第 67 行 **`for (i <- 0 until 8 if ((expKnown >> i) & 1) == 1)`**：括号末尾的 `if ...` 叫 **Scala 循环守卫（Guard）**，意思是仅当期望掩码 `expKnown` 第 `i` 位是 `1`（即该组阈值有效）时才进循环检查数值；第 `0` 组被屏蔽时（如 `knownMask = 0xFD`、`expKnown = 0xFC`）自动跳过未就绪的 `0, 1` 通道。
   - 第 68 行 **`toBigInt.toLong`**：复习 `col` / `threshold` 宽 `33` 位，超出 Java/Scala 32 位有符号整数 `.toInt` 范围；因此必须先调用 `.toBigInt` 读取完整 33 位大整数，在常规测试范围可转 `.toLong` 比对，而验证三第 220 行校验 $+\infty$（$2^{32}$）时直接比对 **`BigInt(1) << 32`**，确保高精度零截断。
   - 第 71 行里的 `0x$knownMask%02X`（`%02X` 表示两位大写十六进制补零）与第 77 行的 **`Seq.fill(8)(5L)`**（后缀 `L` 表示 64 位长整数 `Long`，生成 8 个 `5L` 构成的列表），刚好对应第 78 行中 `0xFD (8'b1111_1101) -> 0xFC (8'b1111_1100)` 的组间隔离验证。
3. **验证二和验证三中常用的 Scala 集合方法（第 141～225 行）**：
   - **`mutable.ArrayBuffer[Long]()`**（第 97～98 行）：可变长度数组缓冲，按时间顺序用 `+=` 收集出队的所有列号；最后直接用 `gotCols == sentCols` 比对整个序列的值与顺序完全一致。
   - **`dut.io.producerComplete #= 3`**（第 217 行）：`producerComplete` 是 2 位宽向量 `Bits(2 bits)`，赋值十进制整数 `3`（二进制 `2'b11`）即表示同时拉高 `lane 0` 和 `lane 1` 的完成标志。
   - **`(0 until 2).filter(...).map(...)`**（第 198、211 行）：辅助函数 `peekPopCols(i)` 先用 `.filter` 检查 `mask` 中哪些位是 `1` 留作有效槽，再用 `.map` 抽出对应槽的列号，最后汇总成每条通道本拍弹出的列号列表（例如 `[5, 9]` 与 `[5]`）。

---

## 课后思考与动手小问题（共 3 题）

| 题号 | 你产出什么 / 本题练透什么核心机制 | 在后续整芯哪一处直接派上用场 |
|---|---|---|
| **第 1 题** | 一张 `PQueue` 全状态边界 `bound` 与反压收紧手算表 | 理解 `Lab 06` 顶层 `Mpe.scala` 如何利用 `bound` / `complete` 协调 8 通道并发任务切换 |
| **第 2 题** | 一张跨分组 `beta=4` 孤立仲裁表及跨边界 `slot2 / tailSlot` 物理槽号计算结果 | 直接对应 `Lab 05` 从 8 颗队列中按 `beta` 汇聚最多 16 项给 `BitonicNetwork` 与末尾 `last` 标记 |
| **第 3 题（收口动手题）** | 故意改错 `<` 并捕获 `PQueueThresholdSim` 验证三的真实断言报错，复原并重跑过关 | 养成修改门控比较不等号前后必运行回归校验确保同列汇聚不撕裂的工程习惯 |

1. **Algorithm 2 全分支边界 `bound` 与反压收紧状态手算题（对应第 1.3 节、第 2.4 节与第 4.3 节）**
   - 设 `PQueue(depth = 8, indexBits = 32)` 当前配置指针 `rdPtrReg = 7 (3'b111)`、`wrPtrReg = 3 (3'b011)`，存储体中有效元素从队首起依次为 `ram(7).col = 4`、`ram(0).col = 8`、`ram(1).col = 12`、`ram(2).col = 19`（其余各状态下的队列元素截取前面对应项）。请在下表按 `PQueue.scala` 第 72～84 行优先级逻辑算出全部 5 种独立场景的输出 `boundKnown` 与 `bound`：

   | 场景编号 | `activeReg` | `countReg` | `doneReg` | `heldReg` | `heldSecondReg` | 期望 `boundKnown` | 期望 `bound` 值（若为 $+\infty$ 写出十六进制或表达式） | 命中源码哪条优先级分支？ |
   |---|---|---|---|---|---|---|---|---|
   | **场景 1** | `1` | `0` | `0` | `0` | `0` | `?` | `?`（不影响组内计算还是阻断？） | `?` |
   | **场景 2** | `1` | `2`（仅 `col=4, 8`） | `0` | `0` | `0` | `?` | `?` | `?` |
   | **场景 3** | `1` | `4`（`col=4, 8, 12, 19`） | `0` | `0` | `0` | `?` | `?` | `?` |
   | **场景 4** | `1` | `4`（`col=4, 8, 12, 19`） | `0` | **`1`** | **`0`** | `?` | `?` | `?` |
   | **场景 5** | `1` | `2`（仅 `col=4, 8`） | **`1`** | `0` | `0` | `?` | `?` | `?` |

   - *(自检核对：场景 1 为 `boundKnown = 0`（阻断整组等待），`bound` 线为 `2^32 (+∞)`；场景 2 为 `boundKnown = 1`、`bound = 8`（`count < 3 && !done` 取 `tailSlot.col`）；场景 3 为 `boundKnown = 1`、`bound = 12`（`count >= 3` 取 `slot2.col = ram((7+2)%8).col = ram(1).col = 12`）；场景 4 因满足第 82 行最高优先级后写覆盖分支，强行收紧为 **`bound = 8`**（`slot1.col = ram((7+1)%8).col = ram(0).col = 8`）；场景 5 为 `boundKnown = 1`、`bound = 2^32 (0x1_0000_0000, +∞)`。)*

2. **宽组 $\beta = 4$ 混合隔离仲裁与 3 位指针跨越槽位计算题（对应第 2.1 节与第 4.2 节）**
   - 设 `GroupThreshold(lanes = 8)` 当前配置 `beta = 4`，`laneKnown = 8'b1111_0111`（注意：`bit 3` 为 `0`，即 **`lane 3` 边界未知**！其余全已知），各通道上报的 `laneBound = [18, 6, 21, 99, 10, 14, 7, 25]`（下标 `0..7`）。同时设另一条单独运行的 `PQueue(depth = 8)` 处于 `rdPtrReg = 7, wrPtrReg = 2, countReg = 3`。请算出下表空缺项：

   | 待填项目 | 第 0 组（`lane 0..3`）`thresholdKnown` | 第 1 组（`lane 4..7`）`thresholdKnown` 与 `threshold` | `rdPtr=7, wrPtr=2` 时 `slot1` 物理槽号 | `rdPtr=7, wrPtr=2` 时 `slot2` 与 `tailSlot` 物理槽号 |
   |---|---|---|---|---|
   | **期望值与算式** | `?` | `?` | `?` | `?` |

   - *(自检核对：`beta = 4` 分为 `(0..3)` 和 `(4..7)` 两组。`lane 3` 未知只拉垮第 0 组全部 4 位 `thresholdKnown[3:0] = 4'b0000`；第 1 组 4 路全已知，故 `thresholdKnown[7:4] = 4'b1111` 且 `threshold[7:4] = min(10, 14, 7, 25) = 7`！环形队列侧：`slot1 = ram((3'b111 + 3'b001) & 3'b111) = ram(0)`；`slot2 = ram((3'b111 + 3'b010) & 3'b111) = ram(1)`；`tailSlot = ram((3'b010 - 3'b001) & 3'b111) = ram(1)`——此时队列恰有 3 项，第 3 项正好就是队尾项！)*

3. **收口动手实验：把严格小于 `<` 误改成 `<=` 会发生什么？**
   - 临时打开 `PQueue.scala`，把第 88 行与第 90 行的 `< io.threshold` 改成 `<= io.threshold`，然后重新点击 `PQueueThresholdSim` 的 `run`（或运行 `sbt "runMain spada.sim.PQueueThresholdSim"`）。观察到 Verilator 仿真在运行到验证三 `TwoPQueueGroupTop` 的 **`threshold = 3` 阶段**（第 200 行断言）时，是否会因为 `Lane 1` 自己队首的 `col = 3` 满足 `3 <= 3` 而提前错误抢跑弹出、导致 `popCycle1(1).isEmpty` 断言失败崩溃？验证完毕后立即 `Ctrl + Z` 还原为严格 `<` 并重跑确认全绿 `[success]`！

---

## 交付自检清单

敲完保存并跑通后，逐项核对以下 4 条（已复查正文涉及的所有 Scala/SpinalHDL 符号均已紧跟代码拆解完毕）：

1. ☐ `GroupThreshold.scala` 对 `beta`（`1, 2, 4, 8`）采用编译期展开并行译码，输入 `laneBound` 与输出 `threshold` 均具备 `indexBits + 1 = 33` 位宽且组合路径先默认清零
2. ☐ `PQueue.scala` 第 88、90 行弹出判断使用的是严格小于 `< io.threshold`（而非 `<=`），且 `io.push.ready` 中绝不含 `io.pop.ready`，同时保留了第 82～84 行单弹反压收紧至 `slot1.col` 的后写覆写逻辑
3. ☐ 点击 `PQueueThresholdSim` 上方的 `run` 后，在 `generated_verilog/` 下成功生成 `GroupThreshold.v` 与 `PQueue.v`
4. ☐ 终端打印 `GroupThreshold` 4 种窗口与组间隔离验证、`PQueue` 12 项反压跨界回绕验证，以及 `TwoPQueueGroupTop` 同组门控拦截与双路 `col = 5` 同拍汇聚齐发断言全部通过并显示 `[success]`
