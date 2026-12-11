# Lab 03 · 相邻通道共享选择与 BF16 弹性乘法流水线（`PairSortArray` 与 `MultiplyLane`）

承接 `Lab 01`（`Bf16Mul` 三级流水乘法核）与 `Lab 02`（`BFetcher` 与 `DualPeekFifo` 双项窥视队列），本章完成 MPE（Multiplication Processing Element，乘法处理单元）前端最关键的**算力调度与同步乘法通道**——解决真实稀疏矩阵里各行长度不均导致的乘法器空转问题，并让 `Bf16Mul` 携带着行列号、任务号和结束标记安全穿越带反压的 3 级流水线。

---

## 目录

- [手打工作流与运行方式](#手打工作流与运行方式)
- [本章路线图](#本章路线图)
- [第 1 步：搞清稀疏长短行为什么会拖慢乘法器，以及相邻通道互借算力的三条硬件规则](#第-1-步搞清稀疏长短行为什么会拖慢乘法器以及相邻通道互借算力的三条硬件规则)
  - [1.1 全局定位：MPE 前端的模块连接关系与长短行空转问题](#11-全局定位mpe-前端的模块连接关系与长短行空转问题)
  - [1.2 两条规则决定开关：什么时候 4 选 2 共享，什么时候各算各的？](#12-两条规则决定开关什么时候-4-选-2-共享什么时候各算各的)
  - [1.3 为什么必须带着 2 位来源编号 source？一举决定两件大事](#13-为什么必须带着-2-位来源编号-source一举决定两件大事)
  - [1.4 提前避坑：为什么没读完的通道必须等够 2 个元素才能参与 4 选 2？](#14-提前避坑为什么没读完的通道必须等够-2-个元素才能参与-4-选-2)
- [第 2 步：不写代码，先在纸上算通 4 选 2 比较网络与双支路原子同步流水线](#第-2-步不写代码先在纸上算通-4-选-2-比较网络与双支路原子同步流水线)
  - [2.1 手算一轮 4 选 2 选择与同列平局裁决](#21-手算一轮-4-选-2-选择与同列平局裁决)
  - [2.2 为什么 Bf16Mul 必须并排配一条 3 级元数据陪跑管道？](#22-为什么-bf16mul-必须并排配一条-3-级元数据陪跑管道)
  - [2.3 拆开入口分叉与出口汇合的 6 根握手线（正确写法 vs 漏写互锁错误）](#23-拆开入口分叉与出口汇合的-6-根握手线正确写法-vs-漏写互锁错误)
- [第 3 步：搭建相邻双通道共享选择器，按列号选出最多两项（手打 PairSortArray.scala）](#第-3-步搭建相邻双通道共享选择器按列号选出最多两项手打-pairsortarrayscala)
- [第 4 步：给乘法器配上等长陪跑元数据管道，做到反压不断线不错位（手打 MultiplyLane.scala）](#第-4-步给乘法器配上等长陪跑元数据管道做到反压不断线不错位手打-multiplylanescala)
- [第 5 步：跑通单模块校验与双通道长短行协同联调（手打 PairMultiplySim.scala）](#第-5-步跑通单模块校验与双通道长短行协同联调手打-pairmultiplysimscala)
- [课后思考与动手小问题（共 3 题）](#课后思考与动手小问题共-3-题)
- [交付自检清单](#交付自检清单)

---

## 手打工作流与运行方式

工程中已为你建好以下 3 个空白起始源文件（均不含任何演示外壳，敲完后直接作为整芯真实模块接入后续 `Lab 04 / Lab 05`）：

1. **相邻通道共享选择器**：`src/main/scala/spada/mpe/PairSortArray.scala`（第 3 步敲入）
2. **BF16 弹性同步乘法通道**：`src/main/scala/spada/mpe/MultiplyLane.scala`（第 4 步敲入，直接例化你在 `Lab 01` 写的 `Bf16Mul`）
3. **三层协同仿真验证台**：`src/main/scala/spada/sim/PairMultiplySim.scala`（第 5 步敲入，串联你在 `Lab 02` 写的 `BFetcher` 共同联调）

全部敲完保存后，任选一种方式生成 Verilog 并运行 Verilator 硬件仿真：

- **方式 A（推荐）**：在 VS Code 中打开 `PairMultiplySim.scala`，点击 `object PairMultiplySim extends App` 上方的 **`run`**（或在左侧运行面板选中 `PairMultiplySim`）。
- **方式 B（终端命令）**：在工程根目录 `D:\Paper\Spada\Spada_hardware\2026_11_3_code` 下执行：

```powershell
sbt "runMain spada.sim.PairMultiplySim"
```

---

## 本章路线图

| 步骤 | 解决什么具体痛点 | 本步产出 | 和上一步的关系 | 关键 / 转折点 |
|---|---|---|---|---|
| **第&nbsp;1&nbsp;步** | 不清楚相邻通道互借乘法器时，如何保证输出行号不混、顺序不错且 `scalarA` 不张冠李戴 | MPE 前端数据流全图与三条硬件安全规则 | 直接承接 `Lab 02` 里 `BFetcher` 为什么要一次展示队首 2 项的悬念 | 搞清 `source`、`allowSharing` 与“每路须有 2 项或读完”的防乱序铁律 |
| **第&nbsp;2&nbsp;步** | 直接写代码容易把比较循环、元数据对齐和反压握手写乱 | 纸面 4 选 2 逐槽算例与双支路 `Fork / Join` 真值表 | 把第 1 步的调度规则落到纯数学比较和逐拍握手信号上 | 认清 `<` 与 `<=` 在平局时的区别，以及入口互锁 `&&` 的必要性 |
| **第&nbsp;3&nbsp;步** | 需要一个纯硬件、无时钟浪费且反压锁稳输出的 4 选 2 选择器 | `PairSortArray.scala`（95 行，通过 `4` 组规则断言） | 把第 2.1 节的比较树翻译成 SpinalHDL 电路，并用 `m2sPipe()` 锁稳输出 | 看懂 `winner` 中 `for + var` 如何展开为纯组合逻辑 `Mux` 树（0 拍延迟） |
| **第&nbsp;4&nbsp;步** | `Bf16Mul` 只有 16 位输入输出，带着 `row/col/task/last` 进流水遇到反压极易错位 | `MultiplyLane.scala`（71 行，通过 `300` 拍随机反压） | 把第 2.2～2.3 节的双支路 `Fork/Join` 连上 `Lab 01` 的 `Bf16Mul(3)` | **全章范式核心**：`for (_ <- 0 until 3) delayedMeta = delayedMeta.m2sPipe()` 串联 3 级触发器 |
| **第&nbsp;5&nbsp;步** | 单个模块通过还不够，需要验证 `2 × BFetcher + PairSortArray + 2 × MultiplyLane` 闭环借算力 | `PairMultiplySim.scala`（284 行，生成 `.v` 并跑通闭环联调） | 把第 3、4 步与 `Lab 02` 的 `BFetcher` 连成完整双通道前端 `TwoLaneFrontEnd` | 亲眼看到右通道通过 `source` 借算左通道元素并算对 `2.0 × (-2.0) = -4.0` |

> - **一句话总结**：第 1～2 步先在纸上算清相邻双通道如何安全共享乘法器、乘法数值与元数据如何并排走过 3 级流水；第 3～4 步将其固化为两个标准生产组件；第 5 步把它们与 `Lab 02` 的 `BFetcher` 连成前端闭环完成签收。
> - **如果时间紧只盯一步，重点盯第 4 步（`MultiplyLane.scala`）**——“计算引擎 + 等长 `.m2sPipe()` 元数据陪跑 + 入口 Fork / 出口 Join 原子握手”是后续归约树（`FlexibleReductionTree`）等所有多周期硬件模块的标准写法。

---

## 第 1 步：搞清稀疏长短行为什么会拖慢乘法器，以及相邻通道互借算力的三条硬件规则

### 1.1 全局定位：MPE 前端的模块连接关系与长短行空转问题

在 SPADA 稀疏矩阵加速器（$C = A \times B$）里，核心算力阵叫 **MPE**（Multiplication Processing Element，乘法处理单元，与后端的 **APE** 即 Addition Processing Element 加法处理单元共同构成算力核心），内部一共有 8 条并行的乘法通道（`lane 0`～`lane 7`），每相邻的 2 条通道（`(0,1)`、`(2,3)`、`(4,5)`、`(6,7)`）结成一个局部共享对。

> **原论文术语与本工程代码模块名对照**：原论文 §4.1 Figure 4 中将相邻双通道共享选择器称为 **`Sort Array`（简称 `SA`）**，将乘法器出口缓冲称为 **`P queue`（`P for psum`，部分和队列）**；本工程代码将它们分别命名为 **`PairSortArray`**（以便与后端 16 宽双调归并网络 `BitonicNetwork` 区分）和 **`PQueue`**。

本讲只看这一对（2 条通道）如何配合，它们在整芯数据流中的前后位置如下：

<svg viewBox="0 0 760 165" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px;">
  <defs>
    <marker id="arr1" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="arr1red" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#b91c1c"/>
    </marker>
  </defs>
  <rect x="28" y="16" width="140" height="40" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="98" y="40" text-anchor="middle" font-size="12" font-weight="bold" fill="#166534">BFetcher 0（左通道）</text>
  <rect x="28" y="76" width="140" height="40" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="98" y="100" text-anchor="middle" font-size="12" font-weight="bold" fill="#166534">BFetcher 1（右通道）</text>
  <path d="M 168 36 L 272 56" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr1)"/>
  <text x="220" y="34" text-anchor="middle" font-size="10.5" fill="#334155">队首2项 + scalarA₀</text>
  <path d="M 168 96 L 272 76" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr1)"/>
  <text x="220" y="103" text-anchor="middle" font-size="10.5" fill="#334155">队首2项 + scalarA₁</text>
  <rect x="276" y="38" width="166" height="56" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.8"/>
  <text x="359" y="61" text-anchor="middle" font-size="12" font-weight="bold" fill="#1e3a8a">PairSortArray (论文 SA)</text>
  <text x="359" y="80" text-anchor="middle" font-size="10.5" fill="#1d4ed8">4选2 共享 / 2×独立2选1</text>
  <path d="M 442 54 L 498 36" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr1)"/>
  <path d="M 442 78 L 498 96" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr1)"/>
  <rect x="502" y="16" width="132" height="40" rx="6" fill="#fef2f2" stroke="#dc2626" stroke-width="1.6"/>
  <text x="568" y="40" text-anchor="middle" font-size="12" font-weight="bold" fill="#991b1b">MultiplyLane 0</text>
  <rect x="502" y="76" width="132" height="40" rx="6" fill="#fef2f2" stroke="#dc2626" stroke-width="1.6"/>
  <text x="568" y="100" text-anchor="middle" font-size="12" font-weight="bold" fill="#991b1b">MultiplyLane 1</text>
  <path d="M 634 36 L 666 36" stroke="#334155" stroke-width="1.6" marker-end="url(#arr1)"/>
  <path d="M 634 96 L 666 96" stroke="#334155" stroke-width="1.6" marker-end="url(#arr1)"/>
  <rect x="670" y="16" width="78" height="40" rx="6" fill="#f1f5f9" stroke="#64748b" stroke-width="1.4"/>
  <text x="709" y="40" text-anchor="middle" font-size="11.5" fill="#334155">PQueue 0</text>
  <rect x="670" y="76" width="78" height="40" rx="6" fill="#f1f5f9" stroke="#64748b" stroke-width="1.4"/>
  <text x="709" y="100" text-anchor="middle" font-size="11.5" fill="#334155">PQueue 1</text>
  <path d="M 420 94 L 420 138 L 12 138 L 12 36 L 26 36" stroke="#b91c1c" stroke-width="1.5" stroke-dasharray="5,3" fill="none" marker-end="url(#arr1red)"/>
  <circle cx="12" cy="96" r="2.5" fill="#b91c1c"/>
  <path d="M 12 96 L 26 96" stroke="#b91c1c" stroke-width="1.5" stroke-dasharray="5,3" fill="none" marker-end="url(#arr1red)"/>
  <text x="220" y="155" text-anchor="middle" font-size="11" font-weight="bold" fill="#b91c1c">输出握手成交时回传 consumeCount（左/右 BFetcher 各自弹 0、1 或 2 项）</text>
</svg>

先看一组具体数字，明白为什么要多加这个 `PairSortArray`。假设本轮计算同一输出行 `C[3, :]`：
- **通道 0（左）**：负责 $A[3, 5] \times B[5, :]$，$B$ 的第 5 行是个长行，有 **6 个**非零元（列号为 `1, 2, 3, 7, 9, 12`）；
- **通道 1（右）**：负责 $A[3, 6] \times B[6, :]$，$B$ 的第 6 行很稀疏，只有 **1 个**非零元（列号为 `10`）。

| 调度策略 | 每拍左、右两颗乘法器各自干什么？ | 总共耗时几拍送完 7 项？ | 问题在哪里？ |
|---|---|---|---|
| **不共享（各自算各自的）** | 第 1 拍算完 `(col=1, col=10)` 后，右乘法器空闲 5 拍干等左通道 | **6 拍** | 稀疏矩阵大量短行造成半数以上乘法器长期闲置 |
| **相邻共享（4 选 2）** | 因左通道 `1, 2, 3, 7` 列号均小于右通道 `10`，前 3 拍右乘法器先帮左通道分担，两路满载齐发 `(1,2)`、`(3,7)`、`(9,10)`，第 4 拍收尾 `col=12` | **4 拍** | 只要属于同一输出组，两路算力几乎满载 |

回到你在 `Lab 02` 费心思设计的 `DualPeekFifo`：如果 `BFetcher` 每拍只能偷看（peek）队首 1 项，那么当最小两项 `col=1` 和 `col=2` 全都在通道 0 里时，通道 1 看不到 `col=2`，右乘法器依然没活干！正因为 `BFetcher` 同时摆出队首前 2 项，后面的 `PairSortArray` 才真正能做到“一拍同时从左边拿 2 项分给两个乘法器”。

### 1.2 两条规则决定开关：什么时候 4 选 2 共享，什么时候各算各的？

SPADA 芯片为了兼顾矩阵 $A$ 与矩阵 $B$ 的局部性，支持运行时配置窗口形状参数 $(\alpha, \beta)$（满足 $\alpha \times \beta = 8$）：
- 当 $\alpha = 8, \beta = 1$：8 条通道分别算 C 的 **8 个不同行**（分别取矩阵 A 中至多 8 个不同行的各 1 个压缩非零元 `a[m, k]`，对应输出矩阵 C 的不同行）。此时两条相邻通道在算矩阵 $C$ 的**不同行**，各自的结果要写去不同的目标行队列，绝不能混在一起拿去比列号，必须 **关闭共享（独立模式：左通道 2 选 1，右通道 2 选 1）**。
- 当 $\beta \in \{2, 4, 8\}$：至少每 2 条相邻通道协力计算 C 的**同一行（并且是同一个窗口任务 `task`）**，顶层会拉高允许共享标志 **`allowSharing = True`**。

但仅有顶层 `allowSharing = True` 还不够！实际执行窗口切换与分组时，仍可能出现两种跨组情况，因此 **`PairSortArray` 内部执行双重安全检查**：
1. 当同一个窗口按分组并发，或相邻两项任务在 MPE 内背靠背流水切换（task pipelining，下一项任务无需等上一项完全排空即可进场）时，左右通道各自持有的有效候选可能分属不同的输出行 `row` 或任务号 `task`，`allOneGroup` 在硬件层确保只有 `(row, task)` 完全一致的有效元素才合并进同一条列号升序流；
2. 反之，如果相邻某条通道因空行或短行提前算完而使候选位 `mask=0`，判断条件中的 `!inPay.mask(i)` 会直接豁免空槽并放行共享，另一条忙碌通道依然可以合法借用伙伴那颗闲置乘法器。

> **安全总开关 `useShared = allowSharing && allOneGroup`**
> 其中 `allOneGroup` 要求：4 个候选槽位中，**任意两个同时有效的元素，它们的 `row`（输出行号）和 `task`（任务编号）必须完全相等**。
> 只要发现任何一对有效候选的 `row` 或 `task` 不一致，或者 `allowSharing = False`，硬件立刻无延迟切换为独立模式（槽 `0,1` 选 1 项给左路，槽 `2,3` 选 1 项给右路）。

### 1.3 为什么必须带着 2 位来源编号 `source`？一举决定两件大事

原论文 §4.1 Step ❶ 指出，窗口中的每个非零元 $a_{m,k}$ 会同时送到本通道及配对伙伴通道的乘法器旁以供负载均衡；在独立模式下，物理乘法通道 0 只接左 `BFetcher` 的数据，物理乘法通道 1 只接右 `BFetcher` 的数据，但在 **4 选 2 共享模式** 下，右边的物理乘法器 `MultiplyLane 1` 经常会“借算”左 `BFetcher` 传来的元素，这就需要靠 `source(j)` 来从两路 `scalarA` 中二选一精准配对。

这同时一并解决了另一个控制回传问题——全都依靠 `PairSelection` 附带的 **2 位无符号来源编号 `source(j)`（取值 `0, 1, 2, 3`）** 来一次性解决：

| 输出槽 `j` 携带的来源编号 `source(j)` | 代表该元素原本来自哪个物理 `BFetcher` 槽？ | 送入物理乘法器 `j` 时，`scalarA` 必须取谁的？ | 当输出批被接收时，哪边 `BFetcher` 的 `consumeCount` 加 1？ |
|---|---|---|---|
| `0` 或 `1`（即 `source(j) < 2`） | 左边通道 `BFetcher(0)`（`0` 为队首、`1` 为次老） | 必须选 **`fetchers(0).io.scalarA`** | **`fetchers(0)` 的 `consumeCount` 贡献 `+1`** |
| `2` 或 `3`（即 `source(j) >= 2`） | 右边通道 `BFetcher(1)`（`2` 为队首、`3` 为次老） | 必须选 **`fetchers(1).io.scalarA`** | **`fetchers(1)` 的 `consumeCount` 贡献 `+1`** |

举个具体例子看错用会有多严重：假设左通道算的是 `2.0 × B_left`（`scalarA_0 = 2.0`），右通道算的是 `-1.5 × B_right`（`scalarA_1 = -1.5`）。当右边的乘法器 `MultiplyLane 1` 帮左通道计算 `col = 2`（数值 `-2.0`）时，`source(1) = 1 < 2`——所以必须把 `scalarA_0 = 2.0` 跟着配过去算 `2.0 × (-2.0) = -4.0`！如果偷懒让右边乘法器固定乘自己的 `scalarA_1 = -1.5`，就会错算成 `+3.0`！

同理，当这一对输出 `mask = 2'b11` 且 `source = (0, 1)` 被两台乘法器同时收下时：
- 左通道 `fetchers(0)` 贡献了 2 项（槽 `0` 和槽 `1`），所以它的 `consumeCount = 2`（一次弹光两项）；
- 右通道 `fetchers(1)` 1 项也没被拿走，所以它的 `consumeCount = 0`（队首稳稳保留不动）。

### 1.4 提前避坑：为什么没读完的通道必须等够 2 个元素才能参与 4 选 2？

既然 4 选 2 看哪个列号小就拿哪个，能不能只要左边有 1 个数、右边有 1 个数就立刻开选呢？**绝对不行！会直接破坏单条乘法通道写入 `P queue` 时必须严格保持列号升序的架构不变量！**

用真实两拍反例看穿原因（左通道实际待读 `col = [1, 2, 3]`，右通道已经读好 `col = [5, 8]`）：
1. **第 1 拍**：左 `BFetcher` 刚从内存取回第 1 个数 `col = 1`（`mask(0)=1, mask(1)=0`，且 `completed = 0` 还没读完！）；右通道已有 `5` 和 `8`。
2. **假如第 1 拍不等待，直接开选 4 选 2**：此时候选里只有 `{1, 5, 8}`，最小两项就是 **`col = 1`（送左路）和 `col = 5`（送右路）**！
3. **第 2 拍**：左 `BFetcher` 的第 2 个数 `col = 2`、第 3 个数 `col = 3` 从内存回来了。这时最小两项是 `col = 2`（送左路）和 `col = 3`（送右路）。
4. **看结果**：右边那条乘法通道吐出的列号顺序变成了 **`5 -> 3`**——**先出了大列号 5，后出了小列号 3，发生逆序！** 原论文 §4.1 明确依赖一条核心结构不变量：每条乘法通道进入 `P queue` 的部分和列号严格按升序排列，供后端双调归并网络按列归并；一旦流式通道在此处逆序，整颗矩阵乘法就会彻底出错！

所以流式前端在接入多体变延迟缓存时，必须遵守**共享准入铁律**：

> 启用共享时，对左右任意一条通道 `k`：要么它的双窥视队列**至少已有 2 项（`candidates.mask(1) === True`）**，要么它已经**整行全部读完（`completed === True`）**！因为同一个 `BFetcher` 内部绝对按升序逐字取回数据，只要第 2 项已经摆在面前，后面还没回来的数据列号必定都比第 2 项更大，绝对不可能再蹦出一个更小值来抢先！

---

## 第 2 步：不写代码，先在纸上算通 4 选 2 比较网络与双支路原子同步流水线

### 2.1 手算一轮 4 选 2 选择与同列平局裁决

`PairSortArray` 内部是零延迟（纯组合逻辑）的**两轮串联最小选择器**：
- **第 1 轮（选出第 1 名 `items(0)`）**：在下标 `{0, 1, 2, 3}` 中顺序扫描寻找合法且 `col` 最小的槽，记录其索引 `sharedFirstIdx`；
- **第 2 轮（选出第 2 名 `items(1)`）**：同样扫描下标 `{0, 1, 2, 3}`，但加上排除条件 **`i != sharedFirstIdx`**（只要 `sharedFirstValid` 为真就跳过第 1 名），得到剩余 3 个槽中的最小值 `sharedSecondIdx`。

为了保证更新到硬件时不出现歧义，每当把新候选 `i` 和当前优胜者 `bestIdx` 比对时，使用**严格小于 `<`**：
$$\text{takeNew} = \text{eligible} \ \&\& \ \big(!\text{bestValid} \ || \ (\text{col}[i] < \text{col}[\text{bestIdx}])\big)$$

让我们用两组具体输入，按槽位 `0 -> 1 -> 2 -> 3` 手算一遍每一步的 `bestIdx`（当前获胜下标）和 `bestValid`（是否已有合法候选）：

**算例 A（普通 4 选 2）**：输入 `{槽0: col=1, 槽1: col=2, 槽2: col=5, 槽3: col=8}`（`mask = 4'b1111`）

| 扫描阶段 | 检查槽 `i` | `eligible` | `col[i] < col[bestIdx]`？ | 更新后的 `(bestIdx, bestValid)` | 最终选出槽位与列号 |
|---|---|---|---|---|---|
| **第 1 轮**（无排除） | 起点 `i = 0` | `1` | 初始赋给 `槽0` | `(0, true)` | — |
| | `i = 1` | `1` | `2 < 1` 为假 | 保持 `(0, true)` | — |
| | `i = 2` | `1` | `5 < 1` 为假 | 保持 `(0, true)` | — |
| | `i = 3` | `1` | `8 < 1` 为假 | 保持 **`(0, true)`** | 第 1 名 = **`槽 0 (col=1)`** |
| **第 2 轮**（排除 `0`） | 起点 `i = 0` | **`0`（被排除！）** | — | `(0, false)` | — |
| | `i = 1` | `1` | `!bestValid` 为真！ | 换为 `(1, true)` | — |
| | `i = 2` | `1` | `5 < 2` 为假 | 保持 `(1, true)` | — |
| | `i = 3` | `1` | `8 < 2` 为假 | 保持 **`(1, true)`** | 第 2 名 = **`槽 1 (col=2)`** |

**算例 B（同列平局裁决）**：输入 `{槽0: col=4, 槽1: col=7, 槽2: col=4, 槽3: col=9}`（`槽 0` 和 `槽 2` 列号同为 `4`）
- 第 1 轮扫到 `i = 2` 时，判断 `4 < 4` 为**假**，因此保留较早/编号更小的 **`槽 0`**（得第 1 名 `src0 = 0`）；
- 第 2 轮排除 `0` 后扫 `1(col=7)` 与 `2(col=4)`，最终选出 **`槽 2`**（得第 2 名 `src1 = 2`）。

> **为什么不能改成 `<=`（小于等于）？**
> 假设同一个 `BFetcher` 的槽 0 和槽 1 在特殊测试中恰好出现同列号（或者左通道 `0` 和右通道 `2` 同列），用 `<` 时总是优先挑选编号更小的旧槽（确保“队首 `0` 永远比次老 `1` 先走”）。一旦错写成 `<=`，`i = 1` 就会把 `槽 0` 顶替掉，直接跳过队首把第 2 个元素先弹出去！这也是课后第 3 题动手实验要亲手验证的陷阱。

### 2.2 为什么 `Bf16Mul` 必须并排配一条 3 级元数据陪跑管道？

打开你在 `Lab 01` 写的 `Bf16Mul`，它的输入只有 `a`（16 位）、`b`（16 位），输出只有 `16` 位乘积——**算术核自身并不关心也不保存元素属于哪一行 `row`、哪一列 `col`、哪次任务 `task` 以及是不是行尾 `last`！**

如果在外部简单打 3 个普通数组寄存器延迟 `row/col/task/last`，遇到下游反压（`output.ready = 0`）就立刻完蛋：因为 `Bf16Mul` 用了 `m2sPipe()`，下游停 1 拍时里面的 3 拍数据全部原地冻结，普通计数器却可能空转或丢对齐。因此，`MultiplyLane` 的标准工业结构是**双支路并行弹性同步流水线**：

<svg viewBox="0 0 760 128" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px;">
  <defs>
    <marker id="arr2" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
  </defs>
  <rect x="14" y="42" width="122" height="44" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.6"/>
  <text x="75" y="61" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#1e3a8a">MultiplyLane.input</text>
  <text x="75" y="77" text-anchor="middle" font-size="10" fill="#1d4ed8">(element + scalarA)</text>
  <path d="M 136 64 L 172 64" stroke="#334155" stroke-width="1.6" marker-end="url(#arr2)"/>
  <rect x="176" y="42" width="84" height="44" rx="6" fill="#fff7ed" stroke="#ea580c" stroke-width="1.6"/>
  <text x="218" y="61" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#9a3412">Fork 互锁</text>
  <text x="218" y="77" text-anchor="middle" font-size="10" fill="#c2410c">双支路同进停</text>
  <path d="M 260 52 L 306 32" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr2)"/>
  <path d="M 260 76 L 306 96" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr2)"/>
  <rect x="310" y="12" width="224" height="40" rx="6" fill="#fef2f2" stroke="#dc2626" stroke-width="1.6"/>
  <text x="422" y="36" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#991b1b">Bf16Mul (3 级流水 s1 → s2 → s3)</text>
  <rect x="310" y="76" width="224" height="40" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="422" y="100" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#166534">3 级 m2sPipe 陪跑 (row, col, task, last)</text>
  <path d="M 534 32 L 580 52" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr2)"/>
  <path d="M 534 96 L 580 76" stroke="#334155" stroke-width="1.6" fill="none" marker-end="url(#arr2)"/>
  <rect x="584" y="42" width="76" height="44" rx="6" fill="#fff7ed" stroke="#ea580c" stroke-width="1.6"/>
  <text x="622" y="61" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#9a3412">Join 互锁</text>
  <text x="622" y="77" text-anchor="middle" font-size="10" fill="#c2410c">拼装结果</text>
  <path d="M 660 64 L 686 64" stroke="#334155" stroke-width="1.6" marker-end="url(#arr2)"/>
  <rect x="690" y="42" width="58" height="44" rx="6" fill="#f1f5f9" stroke="#475569" stroke-width="1.5"/>
  <text x="719" y="68" text-anchor="middle" font-size="11" font-weight="bold" fill="#0f172a">output</text>
</svg>

下面用包含**连续入队 + 下游突然反压停顿 2 拍**的 6 拍真实例子，看清两条 3 级管道如何死死咬合同步（表中 `valid / ready` 为当拍上升沿前握手信号，三级寄存器列为当拍上升沿锁存后的状态）：

| 拍号 `T` | 上游 `input.valid` | 下游 `output.ready` | 上升沿后 `Bf16Mul` 三级存的数值 (`S1 \| S2 \| S3`) | 上升沿后元数据三级存的 `col` (`M1 \| M2 \| M3`) | 出口成交 `output.fire` 与拼合输出 |
|---|---|---|---|---|---|
| `T=0` | `1`（送入 `A*B0, col=1`） | `1` | `[P0 \| - \| -]` | `[col=1 \| - \| -]` | — |
| `T=1` | `1`（送入 `A*B1, col=2`） | `1` | `[P1 \| P0 \| -]` | `[col=2 \| col=1 \| -]` | — |
| `T=2` | `1`（送入 `A*B2, col=3`） | `1` | `[P2 \| P1 \| P0]` | `[col=3 \| col=2 \| col=1]` | 出口已有 `P0 + col=1` |
| **`T=3`** | `1`（试图送 `col=9`） | **`0`（下游停！）** | **`[P2 \| P1 \| P0]`（全冻结！）** | **`[col=3 \| col=2 \| col=1]`（全冻结！）** | 反压回传 `input.ready=0`，停收 `col=9` |
| **`T=4`** | `1`（继续停等 `col=9`） | **`0`（继续停！）** | **`[P2 \| P1 \| P0]`（依然不动！）** | **`[col=3 \| col=2 \| col=1]`（依然不动！）** | 两路原地锁死，不丢数也不错位 |
| `T=5` | `1`（送入 `col=9`） | `1`（恢复接收！） | `[P9 \| P2 \| P1]` | `[col=9 \| col=3 \| col=2]` | 出口准时吐出 **`P0 + col=1`**，同时 `col=9` 进第 1 级 |

### 2.3 拆开入口分叉与出口汇合的 6 根握手线（正确写法 vs 漏写互锁错误）

让双支路并排走时，最容易写错的就是入口分叉（**Fork**）和出口汇合（**Join**）那 6 根控制线。我们把正确写法与常见的“偷懒直连错误写法”放在一起对比：

```scala
// ✅ 正确入口 Fork 互锁（两条都 ready 才放行，单边 blocked 就彼此拉住）
multiplier.io.input.valid := io.input.valid && metaEntry.ready
metaEntry.valid           := io.input.valid && multiplier.io.input.ready
io.input.ready            := multiplier.io.input.ready && metaEntry.ready

// ✅ 正确出口 Join 互锁（两条都 valid 且下游 ready 才同时消费）
io.output.valid            := multiplier.io.output.valid && delayedMeta.valid
multiplier.io.output.ready := io.output.ready && delayedMeta.valid
delayedMeta.ready          := io.output.ready && multiplier.io.output.valid
```

假设把入口错写成 `multiplier.io.input.valid := io.input.valid` 且 `metaEntry.valid := io.input.valid`（漏掉了互锁 `&&`）：

| 某拍场景（乘法器空了 `mul.ready=1`，元数据满格 `meta.ready=0`） | 正确互锁写法结果 | 漏写 `&&` 错误写法结果 |
|---|---|---|
| `io.input.valid = 1`（携带第 5 个数） | `mul.valid = 0`（不吞），`meta.valid = 1`，`io.input.ready = 0`；**两边都不进第 5 个数，100% 同步** | **`mul` 偷偷吞进了第 5 个数，`meta` 却被自己的 `ready=0` 挡在门外没吞！** |
| 3 拍后出口汇合结果 | 乘积 `k` 永远配元数据 `k` | **`Bf16Mul` 比元数据管道多出 1 个元素**：第 4 个元素的元数据错配上了第 5 个元素的乘积！彻底错乱！ |

> **作用域说明**：在本章 `MultiplyLane` 中，因为两条支路都是完全对称的 3 级 `m2sPipe()` 且出口加了 Join 互锁，正常跑起来两路 `ready` 会同拍升降；但只要漏掉出口 Join，或者把算术支路换成带内部气泡或可变周期的除法/开方核，`mul.ready` 与 `meta.ready` 就会立刻出现一高一低——因此成对写全入口 Fork 与出口 Join 是双支路弹性流水的通用铁律。

---

## 第 3 步：搭建相邻双通道共享选择器，按列号选出最多两项（手打 `PairSortArray.scala`）

打开空白文件 `src/main/scala/spada/mpe/PairSortArray.scala`，将第 1 行的占位注释删掉，敲入以下 95 行代码并保存：

```scala
package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// PairSortArray：MPE 相邻两条通道的局部共享比较选择器（4 选 2 或 2 × 2 选 1）
// 功能说明：
//   1. 输入来自左（0,1 槽）、右（2,3 槽）相邻两颗 BFetcher 的队首共 4 个候选非零元。
//   2. 当 allowSharing 为真且所有有效候选属于同一输出组（row 与 task 均相同）时，
//      执行全局 4 选 2（优先按列号严格升序，同列时选编号更小的槽位），实现空闲通道借用算力。
//   3. 否则退回独立模式：左通道从 0,1 槽选 1 项，右通道从 2,3 槽选 1 项，互不干扰。
// ============================================================================

/** 相邻两通道共同送入比较网络的一批次候选元素（共 4 个候选槽） */
case class PairCandidates(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val items        = Vec(SparseElement(indexBits, taskBits), 4) // 槽 0,1 属左通道；槽 2,3 属右通道
  val mask         = Bits(4 bits)                               // 4 个候选槽各自是否有效的掩码
  val allowSharing = Bool()                                     // 窗口宽度 beta >= 2 时允许相邻共享
}

/** 比较选择网络输出的 2 路待乘元素及来源编号（同时决定后续乘哪个 scalarA 与弹出计数） */
case class PairSelection(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val items  = Vec(SparseElement(indexBits, taskBits), 2) // 分发给左、右两条物理乘法通道的元素
  val mask   = Bits(2 bits)                               // 输出槽 0,1 各自是否有效的标志
  val source = Vec(UInt(2 bits), 2)                       // 原候选槽编号 0..3（<2 来自左，>=2 来自右）
  val shared = Bool()                                     // 本拍实际是否启用了 4 选 2 共享模式
}

class PairSortArray(indexBits: Int = 32, taskBits: Int = 16) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(PairCandidates(indexBits, taskBits)))  // 上游 4 候选输入流
    val output = master(Stream(PairSelection(indexBits, taskBits)))  // 下游 2 路分发输出流
  }

  // 判断两个稀疏元素是否属于同一个累加输出组（同一输出行 row 且同一窗口任务 task）
  def sameGroup(a: SparseElement, b: SparseElement): Bool = {
    (a.row === b.row) && (a.task === b.task)
  }

  // 检查 4 个槽中任意两个同时有效的元素是否全部同组（共 6 对组合）；若为空槽则默认兼容
  val inPay = io.input.payload
  val allOneGroup = (0 until 4).flatMap { i =>
    (i + 1 until 4).map { j =>
      !inPay.mask(i) || !inPay.mask(j) || sameGroup(inPay.items(i), inPay.items(j))
    }
  }.reduce(_ && _)

  // 仅当顶层允许共享（beta >= 2）且全部有效候选同组时，才允许跨通道借用乘法器
  val useShared = inPay.allowSharing && allOneGroup

  // 组合比较树：从给定索引列表 indices 中选出列号最小的合法槽（可排除某个已被第 1 名选走的槽）
  def winner(indices: Seq[Int], excludeIdx: UInt, useExclude: Bool): (UInt, Bool) = {
    var bestIdx   = U(indices.head, 2 bits)
    var bestValid = inPay.mask(indices.head) && (!useExclude || (excludeIdx =/= indices.head))
    for (i <- indices.tail) {
      val eligible = inPay.mask(i) && (!useExclude || (excludeIdx =/= i))
      val bestCol  = inPay.items(bestIdx).col
      // 必须用严格小于（<）：若列号相等，保留编号更小的旧槽位，保证同通道队内严格先进先出顺序
      val takeNew  = eligible && (!bestValid || (inPay.items(i).col < bestCol))
      bestIdx   = Mux(takeNew, U(i, 2 bits), bestIdx)
      bestValid = bestValid || eligible
    }
    (bestIdx, bestValid)
  }

  // 1. 共享模式（4 选 2）：第 1 轮全局挑最小，第 2 轮排除第 1 名后挑次小
  val (sharedFirstIdx, sharedFirstValid)   = winner(0 until 4, U(0, 2 bits), False)
  val (sharedSecondIdx, sharedSecondValid) = winner(0 until 4, sharedFirstIdx, sharedFirstValid)

  // 2. 独立模式（2 × 2 选 1）：左通道只从 0,1 挑 1 项，右通道只从 2,3 挑 1 项
  val (leftOnlyIdx, leftOnlyValid)         = winner(Seq(0, 1), U(0, 2 bits), False)
  val (rightOnlyIdx, rightOnlyValid)       = winner(Seq(2, 3), U(0, 2 bits), False)

  // 根据 useShared 在两组结果之间做 2 选 1 切换
  val chosenIdx0   = Mux(useShared, sharedFirstIdx, leftOnlyIdx)
  val chosenIdx1   = Mux(useShared, sharedSecondIdx, rightOnlyIdx)
  val chosenValid0 = Mux(useShared, sharedFirstValid, leftOnlyValid)
  val chosenValid1 = Mux(useShared, sharedSecondValid, rightOnlyValid)

  // 先组装到内部组合流，再通过 m2sPipe() 打 1 拍输出寄存器，锁稳数据与握手反压边界
  val selected = Stream(PairSelection(indexBits, taskBits))
  selected.valid             := io.input.valid
  io.input.ready             := selected.ready
  selected.payload.items(0)  := inPay.items(chosenIdx0)
  selected.payload.items(1)  := inPay.items(chosenIdx1)
  selected.payload.source(0) := chosenIdx0
  selected.payload.source(1) := chosenIdx1
  selected.payload.mask(0)   := chosenValid0
  selected.payload.mask(1)   := chosenValid1
  selected.payload.shared    := useShared

  io.output << selected.m2sPipe()
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **两个数据包 `PairCandidates` 与 `PairSelection`（第 17～30 行）**：
   - 沿用 `Lab 02` 见过的 `case class ... extends Bundle`，用来把多根并行的电线打包成一个统一接口类型（`indexBits: Int = 32` 这种带有 `=` 的构造参数叫**默认参数**，不传就默认用 `32`）：`Vec(SparseElement(...), 4)` 表示把 4 个 `SparseElement` 线束排成下标 `0..3` 的硬件数组；`Bits(4 bits)` 表示 4 根独立的布尔标志位电线；`Vec(UInt(2 bits), 2)` 表示 2 个 2 位无符号槽号（取值 `0, 1, 2, 3`）。
2. **用 `flatMap / map / reduce` 生成 6 对安全检查与门（第 43～51 行）**：
   - `val inPay = io.input.payload` 只是给长名字 `io.input.payload` 取一个简短别名，方便后文少写重复前缀，不产生新电路。
   - `0 until 4`：生成左闭右开整数区间 `0, 1, 2, 3`（不含 4）；内层的 `i + 1 until 4` 则只配对编号比 `i` 大的槽。
   - 外层 `.flatMap { i => ... }` 与内层 `(i + 1 until 4).map { j => ... }` 联手枚举出 4 个槽位的所有 **6 组两两配对**：`(0,1), (0,2), (0,3), (1,2), (1,3), (2,3)`，并把它们压平成一个包含 6 根 `Bool` 线的普通一维列表。与单纯的 `.map` 相比（`map` 会生成嵌套的二维列表“列表套列表”），`flatMap` 顺手把嵌套剥掉一层变成平铺的 6 项列表。
   - `!inPay.mask(i) || !inPay.mask(j) || sameGroup(...)`：复习布尔逻辑`“如果 i 无效，或者 j 无效，或者两人 (row, task) 相等”`，就认为这对槽安全兼容。
   - `.reduce(_ && _)`：Scala 集合归约方法，这里把两个下划线占位符完全展开等同于 `.reduce((a, b) => a && b)`，意思是把列表里的这 6 根 `Bool` 线用**连串与门**（`c0 && c1 && c2 && c3 && c4 && c5`）全部连起来——在硬件里综合成一个 6 输入与门树！
3. **重点彻底展开 `winner` 函数中的 `for` 循环与 `var`（第 54～74 行）**：
   - **返回类型 `(UInt, Bool)` 与解构赋值（第 69～74 行）**：括号包两个类型代表一个“二元元组（Tuple）”，一次同时返回获胜下标（`UInt`）和是否合法（`Bool`）。写 `val (sharedFirstIdx, sharedFirstValid) = winner(...)` 是 Scala 的**元组拆包语法**，把返回的双结果直接分别装进两个好记的名字，避免后续出现难读的 `._1`、`._2`。
   - **`.head` 与 `.tail`**：`indices` 是一个 Scala 整数序列（比如 `0 until 4` 或 `Seq(0, 1)`）。`.head` 取出第 1 个整数（`0` 或 `2`）；`.tail` 取出“除了第 1 个之外其余的所有整数”（例如对 `0 until 4`，`indices.tail` 就是 `1, 2, 3`；对 `Seq(0, 1)`，`indices.tail` 就只有 `1`）。
   - **`for + var` 在硬件里到底生成了什么电路？** 初学者最容易误会这里的 `for` 在运行时一步步“循环计算 3 拍”。**完全不是！** `winner` 是在 Scala 生成 Verilog 的那一瞬间执行完的“硬件连线生成器”。对 `0 until 4`，这段 5 行的循环在综合时会瞬间展开成下面这个**纯组合逻辑 3 级串联比较与选通电路**（`Mux(cond, a, b)` 是 SpinalHDL 的二选一多路选择器，`cond` 为真选 `a` 否则选 `b`）：
     ```text
     初始起点线: bestIdx_0 = 0,  bestValid_0 = mask(0) && !排除0
     第 1 级比较(i=1): 比 col[1] 与 col[bestIdx_0] ──▶ 输出导线 bestIdx_1, bestValid_1
     第 2 级比较(i=2): 比 col[2] 与 col[bestIdx_1] ──▶ 输出导线 bestIdx_2, bestValid_2
     第 3 级比较(i=3): 比 col[3] 与 col[bestIdx_2] ──▶ 最终输出 sharedFirstIdx = bestIdx_3
     ```
     整个比较链里没有任何 `Reg` 触发器，**延迟为 0 个时钟周期**——这就是为什么把 `bestIdx` 声明成 Scala 可变引用 `var`，每次循环只是把“连往下一步比较器的导线名字”换成新一层 `Mux` 输出线！
4. **独立模式与输出锁存 `<<` 和 `m2sPipe()`（第 73～94 行）**：
   - 第 73～74 行复用了同一份 `winner` 函数，但只传入 `Seq(0, 1)` 和 `Seq(2, 3)`，分别只比 1 次就得到左右独立通道各自最优项。
   - **符号 `<<`**：与 `Lab 01` 用过的 `>>`（左向右连）正好方向相反：`io.output << selected.m2sPipe()` 表示“**把右边这条经过 `.m2sPipe()` 寄存打 1 拍的 `Stream` 总线（连同 `valid`、`ready`、`payload` 三组导线），按相同方向接进左边的 `io.output` 端口**”。加了 `.m2sPipe()` 后，比较树在 1 拍内算出结果并锁在出口触发器里，万一下游 `MultiplyLane` 反压，比较结果纹丝不动且彻底斩断下游到 `BFetcher` 队列的组合长路径！

---

## 第 4 步：给乘法器配上等长陪跑元数据管道，做到反压不断线不错位（手打 `MultiplyLane.scala`）

打开空白文件 `src/main/scala/spada/mpe/MultiplyLane.scala`，将第 1 行的占位注释删掉，敲入以下 71 行代码并保存：

```scala
package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Bf16Mul

// ============================================================================
// MultiplyLane：SPADA 的单条 BF16 弹性同步乘法通道
// 功能说明：
//   1. 接收元素元信息 element（row, col, value=B, task, last）与匹配的 16 位 A 标量 scalarA。
//   2. 入口原子分叉（Fork）：只有 Bf16Mul 与元数据陪跑管道同时 ready，才一同吞入数据。
//   3. 中途两条支路各自走完 latency（默认 3）级 m2sPipe()，反压时同进同停，绝不错位。
//   4. 出口原子汇合（Join）：拼合算出的 16 位 BF16 乘积与陪伴到达的元数据输出，并维护在途计数。
// ============================================================================

/** 送入单条 BF16 乘法通道的成对输入：B 非零元包 + 对应 A 矩阵标量 */
case class MultiplyLaneInput(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val element = SparseElement(indexBits, taskBits) // 携带 row/col/task/last，value 字段存 B 的 16 位编码
  val scalarA = Bits(16 bits)                      // 与该元素来源通道匹配的 16 位 BF16 A 标量值
}

class MultiplyLane(val latency: Int = 3, indexBits: Int = 32, taskBits: Int = 16) extends Component {
  require(latency >= 1, "MultiplyLane 流水线级数 latency 至少为 1")

  val countBits = log2Up(latency + 1)

  val io = new Bundle {
    val input  = slave(Stream(MultiplyLaneInput(indexBits, taskBits))) // 上游输入流
    val output = master(Stream(SparseElement(indexBits, taskBits)))    // 下游乘积输出流（value 为 A*B）
    val busy   = out(Bool())                                           // 通道内尚有未吐出的在途乘积
  }

  val multiplier = new Bf16Mul(latency)                  // 例化 Lab 01 写好的 3 级 BF16 浮点乘法器
  val metaEntry  = Stream(SparseElement(indexBits, taskBits)) // 与乘法器并排出发的元数据陪跑入口流

  // ---------- 1. 入口原子分叉（Fork）：两条支路必须同一拍进、同一拍停 ----------
  multiplier.io.input.payload.a := io.input.payload.scalarA
  multiplier.io.input.payload.b := io.input.payload.element.value
  metaEntry.payload             := io.input.payload.element

  multiplier.io.input.valid := io.input.valid && metaEntry.ready
  metaEntry.valid           := io.input.valid && multiplier.io.input.ready
  io.input.ready            := multiplier.io.input.ready && metaEntry.ready

  // ---------- 2. 元数据等长陪跑管道：串联 latency 级 m2sPipe() ----------
  var delayedMeta = metaEntry
  for (_ <- 0 until latency) {
    delayedMeta = delayedMeta.m2sPipe()
  }

  // ---------- 3. 出口原子汇合（Join）：乘法结果与延迟元数据同拍对齐交出 ----------
  io.output.valid         := multiplier.io.output.valid && delayedMeta.valid
  io.output.payload.row   := delayedMeta.payload.row
  io.output.payload.col   := delayedMeta.payload.col
  io.output.payload.task  := delayedMeta.payload.task
  io.output.payload.last  := delayedMeta.payload.last
  io.output.payload.value := multiplier.io.output.payload

  multiplier.io.output.ready := io.output.ready && delayedMeta.valid
  delayedMeta.ready          := io.output.ready && multiplier.io.output.valid

  // ---------- 4. 在途元素计数器：精确判断何时整条管道彻底排空 ----------
  val inFlightReg = RegInit(U(0, countBits bits))
  when(io.input.fire && !io.output.fire) {
    inFlightReg := inFlightReg + 1
  } elsewhen (!io.input.fire && io.output.fire) {
    inFlightReg := inFlightReg - 1
  }
  io.busy := inFlightReg =/= 0
}
```

### 逐段代码与新语法拆解（对照 `PairSortArray` 看清同样 `for + var` 的两种电路结局）

1. **构造参数 `val latency: Int = 3` 与编译期检查 `require`（第 23～26 行）**：
   - 在参数 `latency` 前加上 `val`，除了能在类内部使用，还能让外部模块（比如 `dut.latency`）把这颗乘法通道配了几级流水读出来。
   - `require(latency >= 1, ...)` 是 Scala 在构建电路图纸最开始执行的检查（你在 `Lab 02` 的 `DualPeekFifo` 见过类似写法）；如果有人误传 `latency = 0` 会当场中断并打印中文报错。
   - `log2Up(latency + 1)`：当 `latency = 3` 时最多同时有 `3` 个在途乘积，计数范围是 `0..3`（共 `4` 个状态），`log2Up(4) = 2` 位恰好够装下。
2. **例化内部乘法器与入口原子分叉（第 34～44 行）**：
   - `new Bf16Mul(latency)` 直接生成你在 `Lab 01` 手写的 3 级 BF16 乘法核实例。
   - `metaEntry = Stream(...)` 注意前面**没有** `slave` 或 `master`：它只是模块内部自产自销、用来把元素打包进陪跑管道入口的一束内部 `Stream` 线束（包了 `valid`、`ready`、`payload`）。
   - 第 42～44 行就是第 2.3 节手算通过的 Fork 互锁：两条支路任意一条 `ready` 拉低，另一条的 `valid` 立刻跟着被拉低，而且顶层 `io.input.ready` 跟着拉低，确保两支路第 `k` 拍吞入的永远是同一笔输入。
3. **同样是 `for (_ <- 0 until latency)` + `var`，为什么这里变成了 3 级串联寄存器？（第 47～50 行）**：
   - 括号里的下划线 **`_`** 表示“只借用 `0 until 3` 跑够 3 轮，循环下标本身用不到，不起变量名了”。
   - 仔细把这两章里的 `for + var` 放在一起比较，是看懂 SpinalHDL 循环本质的最佳对照：
     - 在上一步 `PairSortArray` 的 `winner` 中，循环体里接的是纯组合电路 `Mux(...)`——所以 3 轮循环生成的是 **0 拍延迟的组合逻辑比较树**；
     - 而在这几行里，每跑一轮都给 `delayedMeta` 串接了一颗官方 **`.m2sPipe()`（内部自带有 1 级时钟触发器）**：
       ```text
       metaEntry ─▶ [第 1 级 m2sPipe 寄存器] ─▶ [第 2 级 m2sPipe 寄存器] ─▶ [第 3 级 m2sPipe 寄存器] ─▶ delayedMeta
       ```
       所以 3 轮循环在芯片里实打实生出了 **串联的 3 级流水触发器，严格耗费 3 个时钟周期**，恰好与 `Bf16Mul(3)` 内部 `mulStage1~3`（经 `pipeThreeStages` 串联 3 级寄存器）产生的 3 拍延迟完全等长！
4. **出口原子汇合（Join）与精确 `inFlightReg` 计数（第 53～70 行）**：
   - 第 54～58 行把陪跑管道尾端送来的 `row/col/task/last` 重新贴回 `io.output.payload`，而把 `io.output.payload.value` 换成 `Bf16Mul` 刚算好的 16 位乘积 `multiplier.io.output.payload`。
   - 第 64～70 行用 `when / elsewhen` 分开三种状态更新在途数 `inFlightReg`（复习：`===` 等价比较、`=/=` 不等比较、`.fire` 为 `valid && ready` 成交瞬间，`elsewhen` 代表如果前面条件不成立再检查下一支条件）：
     - 只进不出（`input.fire && !output.fire`）：在途个数加 `1`；
     - 只出不进（`!input.fire && output.fire`）：在途个数减 `1`；
     - **同进同出** 或 **既不进也不出**（两个分支都不满足）：保持寄存器原值不变，从而完美避开无符号减法的临时下溢问题！

---

## 第 5 步：跑通单模块校验与双通道长短行协同联调（手打 `PairMultiplySim.scala`）

打开空白文件 `src/main/scala/spada/sim/PairMultiplySim.scala`，将第 1 行的占位注释删掉，敲入以下 284 行验证代码并保存：

```scala
package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import scala.util.Random
import spinal.core._
import spinal.core.sim._
import spinal.lib._
import spada.common._
import spada.mpe._

// 将 2 × BFetcher + 1 × PairSortArray + 2 × MultiplyLane 连成双通道 MPE 前端闭环
class TwoLaneFrontEnd(fetchDepth: Int = 4, mulLatency: Int = 3, indexBits: Int = 32, taskBits: Int = 16)
    extends Component {
  val io = new Bundle {
    val start        = Vec(slave(Stream(LaneTask(indexBits, taskBits))), 2)
    val allowSharing = in(Bool())
    val cmd          = Vec(master(Stream(MemoryRequest(16, indexBits))), 2)
    val rsp          = Vec(slave(Stream(MemoryResponse(16))), 2)
    val results      = Vec(master(Stream(SparseElement(indexBits, taskBits))), 2)
    val busy         = out(Bool())
  }

  val fetchers       = Array.fill(2)(new BFetcher(fetchDepth, indexBits, taskBits))
  val selector       = new PairSortArray(indexBits, taskBits)
  val lanes          = Array.fill(2)(new MultiplyLane(mulLatency, indexBits, taskBits))
  val pairPendingReg = RegInit(False) // 锁存已进选择器但尚未分发给乘法通道的在途批次

  for (i <- 0 until 2) {
    fetchers(i).io.start        << io.start(i)
    io.cmd(i)                   << fetchers(i).io.cmd
    fetchers(i).io.rsp          << io.rsp(i)
    io.results(i)               << lanes(i).io.output
    fetchers(i).io.consumeCount := 0
  }

  // 高 2 位放右通道，低 2 位放左通道，使槽位序号 0,1 属左，2,3 属右
  val candMask   = fetchers(1).io.candidates.mask ## fetchers(0).io.candidates.mask
  val leftReady  = fetchers(0).io.candidates.mask(1) || fetchers(0).io.completed
  val rightReady = fetchers(1).io.candidates.mask(1) || fetchers(1).io.completed
  val canDispatch = !pairPendingReg && candMask.orR && (!io.allowSharing || (leftReady && rightReady))

  selector.io.input.valid                := canDispatch
  selector.io.input.payload.mask         := candMask
  selector.io.input.payload.allowSharing := io.allowSharing
  for (j <- 0 until 2) {
    selector.io.input.payload.items(j)     := fetchers(0).io.candidates.items(j)
    selector.io.input.payload.items(j + 2) := fetchers(1).io.candidates.items(j)
  }
  when(selector.io.input.fire) { pairPendingReg := True }

  val outSel     = selector.io.output.payload
  val lane0Ready = !outSel.mask(0) || lanes(0).io.input.ready
  val lane1Ready = !outSel.mask(1) || lanes(1).io.input.ready
  selector.io.output.ready := pairPendingReg && lane0Ready && lane1Ready

  for (j <- 0 until 2) {
    val peerReady = if (j == 0) lane1Ready else lane0Ready
    lanes(j).io.input.valid           := pairPendingReg && selector.io.output.valid && outSel.mask(j) && peerReady
    lanes(j).io.input.payload.element := outSel.items(j)
    lanes(j).io.input.payload.scalarA := Mux(outSel.source(j) < 2, fetchers(0).io.scalarA, fetchers(1).io.scalarA)
  }

  when(selector.io.output.fire) {
    fetchers(0).io.consumeCount := (outSel.mask(0) && (outSel.source(0) < 2)).asUInt.resize(2) +
      (outSel.mask(1) && (outSel.source(1) < 2)).asUInt.resize(2)
    fetchers(1).io.consumeCount := (outSel.mask(0) && (outSel.source(0) >= 2)).asUInt.resize(2) +
      (outSel.mask(1) && (outSel.source(1) >= 2)).asUInt.resize(2)
    pairPendingReg := False
  }

  io.busy := fetchers.map(_.io.busy).reduce(_ || _) || pairPendingReg ||
    selector.io.output.valid || lanes.map(_.io.busy).reduce(_ || _)
}

object PairMultiplySim extends App {
  SimEnv.init()

  def bf16ToDoubleFtz(bits16: Int): Double = {
    val u16     = bits16 & 0xffff
    val flushed = if ((u16 & 0x7f80) == 0) (u16 & 0x8000) else u16
    java.lang.Float.intBitsToFloat(flushed << 16).toDouble
  }

  def doubleToBf16Ftz(value: Double): Int = {
    if (java.lang.Double.isNaN(value)) return 0x7fc0
    val raw64 = java.lang.Double.doubleToRawLongBits(value)
    val sign  = ((raw64 >>> 63) & 1L).toInt
    val exp64 = ((raw64 >>> 52) & 0x7ffL).toInt
    val frac  = raw64 & 0x000fffffffffffffL
    if (exp64 == 0x7ff) return (sign << 15) | 0x7f80
    if (exp64 == 0) return sign << 15
    val sig53     = (1L << 52) | frac
    val retained8 = (sig53 >>> 45).toInt
    val guard     = ((sig53 >>> 44) & 1L) != 0L
    val sticky    = (sig53 & ((1L << 44) - 1L)) != 0L
    val roundInc  = if (guard && (sticky || ((retained8 & 1) != 0))) 1 else 0
    val rounded9  = retained8 + roundInc
    val carry     = rounded9 >>> 8
    val bf16Exp   = (exp64 - 1023 + 127) + carry
    val finalFrac = (if (carry == 1) (rounded9 >>> 1) else rounded9) & 0x7f
    if (bf16Exp <= 0) sign << 15
    else if (bf16Exp >= 255) (sign << 15) | 0x7f80
    else (sign << 15) | (bf16Exp << 7) | finalFrac
  }

  def packWord(col: Long, bf16Bits: Int): BigInt = (BigInt(col & 0xffffffffL) << 32) | BigInt(bf16Bits & 0xffff)
  def bf16MulGolden(a16: Int, b16: Int): Int     = doubleToBf16Ftz(bf16ToDoubleFtz(a16) * bf16ToDoubleFtz(b16))

  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new PairSortArray())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new MultiplyLane())
  println("[Verilog] 已生成 generated_verilog/PairSortArray.v 与 generated_verilog/MultiplyLane.v")

  // 验证一：PairSortArray（共享 4 选 2、同列平局、跨行退回独立模式、反压停顿保持稳定）
  SimConfig.withVerilator.compile(new PairSortArray()).doSim { dut =>
    dut.io.input.valid #= false
    dut.io.output.ready #= true
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    def testCase(name: String, allow: Boolean, cfg: Seq[(Int, Int, Int, Int)]): Unit = {
      dut.io.input.valid #= true
      dut.io.input.payload.allowSharing #= allow
      dut.io.input.payload.mask #= cfg.zipWithIndex.map { case ((v, _, _, _), idx) => v << idx }.sum
      for (((_, row, col, task), i) <- cfg.zipWithIndex) {
        dut.io.input.payload.items(i).row   #= row
        dut.io.input.payload.items(i).col   #= col
        dut.io.input.payload.items(i).value #= 0x3f80 + i
        dut.io.input.payload.items(i).task  #= task
        dut.io.input.payload.items(i).last  #= false
      }
      dut.clockDomain.waitSampling()
      sleep(1)
      dut.io.input.valid #= false
      val p = dut.io.output.payload
      println(f"[PairSortArray][$name] shared=${p.shared.toBoolean}%-5s mask=${p.mask.toInt}%d src=(${p.source(0).toInt},${p.source(1).toInt}) col=(${p.items(0).col.toLong},${p.items(1).col.toLong})")
    }

    testCase("共享4选2", allow = true, Seq((1, 3, 1, 7), (1, 3, 2, 7), (1, 3, 5, 7), (1, 3, 8, 7)))
    assert(dut.io.output.payload.shared.toBoolean && dut.io.output.payload.source(0).toInt == 0 && dut.io.output.payload.source(1).toInt == 1)

    testCase("同列平局", allow = true, Seq((1, 3, 4, 7), (1, 3, 7, 7), (1, 3, 4, 7), (1, 3, 9, 7)))
    assert(dut.io.output.payload.source(0).toInt == 0 && dut.io.output.payload.source(1).toInt == 2, "同列平局必须保留编号更小槽位")

    testCase("跨行退回独立", allow = true, Seq((1, 3, 1, 7), (1, 3, 2, 7), (1, 4, 5, 7), (1, 4, 8, 7)))
    assert(!dut.io.output.payload.shared.toBoolean && dut.io.output.payload.source(0).toInt == 0 && dut.io.output.payload.source(1).toInt == 2)

    dut.io.output.ready #= false
    dut.io.input.valid  #= true
    dut.io.input.payload.items(0).col #= 99
    for (_ <- 0 until 3) {
      dut.clockDomain.waitSampling()
      sleep(1)
      assert(dut.io.output.valid.toBoolean && dut.io.output.payload.items(0).col.toLong == 1 && dut.io.output.payload.source(1).toInt == 2, "反压期间输出不得跳变")
    }
    dut.io.output.ready #= true
    dut.io.input.valid  #= false
    dut.clockDomain.waitSampling()
    println("[PairSortArray] 全部 4 组定向规则与反压保持断言通过")
  }

  // 验证二：MultiplyLane（300 拍随机反压下的 BF16 乘积与元数据零错位）
  SimConfig.withVerilator.compile(new MultiplyLane(latency = 3)).doSim { dut =>
    val rng = new Random(20261117L)
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    val vecs = Seq((0x4000, 0xbfc0), (0x0000, 0x7f80), (0x8000, 0x4060), (0x7f7f, 0x4000), (0x0080, 0x3f00)) ++
      Vector.fill(295)((rng.nextInt(0x10000), rng.nextInt(0x10000)))
    val expQ = mutable.Queue.empty[(Int, Int, Int, Boolean, Int)]
    var sent, recv = 0

    while (recv < vecs.length) {
      dut.io.output.ready #= (rng.nextInt(4) != 0)
      dut.io.input.valid  #= (sent < vecs.length)
      if (sent < vecs.length) {
        val (a16, b16) = vecs(sent)
        dut.io.input.payload.scalarA       #= a16
        dut.io.input.payload.element.row   #= sent + 10
        dut.io.input.payload.element.col   #= sent * 2 + 1
        dut.io.input.payload.element.value #= b16
        dut.io.input.payload.element.task  #= (sent & 0x1f)
        dut.io.input.payload.element.last  #= (sent == vecs.length - 1)
      }
      dut.clockDomain.waitSampling()
      if (dut.io.input.valid.toBoolean && dut.io.input.ready.toBoolean) {
        val (a16, b16) = vecs(sent)
        expQ.enqueue((sent + 10, sent * 2 + 1, sent & 0x1f, sent == vecs.length - 1, bf16MulGolden(a16, b16)))
        sent += 1
      }
      if (dut.io.output.valid.toBoolean && dut.io.output.ready.toBoolean) {
        val (r, c, t, l, v) = expQ.dequeue()
        val p = dut.io.output.payload
        assert(p.row.toLong == r && p.col.toLong == c && p.task.toInt == t && p.last.toBoolean == l && (p.value.toInt & 0xffff) == v)
        recv += 1
      }
      sleep(1)
    }
    dut.io.input.valid #= false
    dut.clockDomain.waitSampling()
    sleep(1)
    assert(!dut.io.busy.toBoolean, "排空后 MultiplyLane.busy 必须拉低")
    println(f"[MultiplyLane] 通过 $recv%d 组随机反压测试，乘积编码与元数据 100%% 对齐")
  }

  // 验证三：双通道协同前端 TwoLaneFrontEnd 闭环联调（长短行算力借用 + scalarA 精确配对）
  SimConfig.withVerilator.compile(new TwoLaneFrontEnd()).doSim { dut =>
    val rng     = new Random(99L)
    val wordMem = mutable.Map.empty[Long, BigInt]
    val respQ   = Array.fill(2)(mutable.Queue.empty[(Int, BigInt, Int)])

    val leftEntries  = Seq((1L, 0x3fc0), (2L, 0xc000), (3L, 0x3f00), (9L, 0x4040)) // +2.0 * (1.5, -2.0, 0.5, 3.0)
    val rightEntries = Seq((6L, 0x4000), (10L, 0xc080))                            // -1.5 * (2.0, -4.0)
    for (((c, v), i) <- leftEntries.zipWithIndex) wordMem(0x1000L + i) = packWord(c, v)
    for (((c, v), i) <- rightEntries.zipWithIndex) wordMem(0x2000L + i) = packWord(c, v)

    dut.io.allowSharing #= true
    for (k <- 0 until 2) {
      dut.io.start(k).valid #= false
      dut.io.cmd(k).ready   #= false
      dut.io.rsp(k).valid   #= false
      dut.io.results(k).ready #= false
    }
    dut.clockDomain.forkStimulus(10)
    dut.clockDomain.waitSampling()
    sleep(1)

    val specs = Seq((0x4000, 0x1000L, leftEntries.length), (0xbfc0, 0x2000L, rightEntries.length))
    for (k <- 0 until 2) {
      val s = dut.io.start(k).payload
      dut.io.start(k).valid #= true
      s.row #= 3; s.a #= specs(k)._1; s.bRow #= 5 + k; s.bAddress #= specs(k)._2; s.bLength #= specs(k)._3; s.task #= 7
    }
    val outLog = Array.fill(2)(mutable.ArrayBuffer.empty[(Long, Int)])
    var started = false
    var cycles  = 0

    while (!started || dut.io.busy.toBoolean || respQ.exists(_.nonEmpty)) {
      for (k <- 0 until 2) {
        dut.io.cmd(k).ready     #= (rng.nextDouble() < 0.85)
        dut.io.results(k).ready #= (rng.nextDouble() < 0.75)
        if (respQ(k).nonEmpty && respQ(k).head._1 == 0) {
          dut.io.rsp(k).valid         #= true
          dut.io.rsp(k).payload.data  #= respQ(k).head._2
          dut.io.rsp(k).payload.tag   #= respQ(k).head._3
          dut.io.rsp(k).payload.error #= false
        } else {
          dut.io.rsp(k).valid #= false
        }
      }
      dut.clockDomain.waitSampling()
      cycles += 1
      for (k <- 0 until 2) {
        if (dut.io.rsp(k).valid.toBoolean && dut.io.rsp(k).ready.toBoolean) respQ(k).dequeue()
        for (i <- respQ(k).indices) if (respQ(k)(i)._1 > 0) respQ(k)(i) = (respQ(k)(i)._1 - 1, respQ(k)(i)._2, respQ(k)(i)._3)
        if (dut.io.cmd(k).valid.toBoolean && dut.io.cmd(k).ready.toBoolean) {
          respQ(k).enqueue((1 + rng.nextInt(3), wordMem(dut.io.cmd(k).payload.address.toBigInt.toLong), dut.io.cmd(k).payload.tag.toInt))
        }
        if (dut.io.results(k).valid.toBoolean && dut.io.results(k).ready.toBoolean) {
          outLog(k) += ((dut.io.results(k).payload.col.toLong, dut.io.results(k).payload.value.toInt & 0xffff))
        }
      }
      sleep(1)
      if (!started) { started = true; for (k <- 0 until 2) dut.io.start(k).valid #= false }
    }

    for (k <- 0 until 2) {
      val cols = outLog(k).map(_._1)
      assert(cols == cols.sorted, s"通道 $k 输出列号未按升序排列: $cols")
      println(f"[TwoLaneFrontEnd][lane=$k%d] 输出列与乘积 = ${outLog(k).map { case (c, v) => f"(col=$c, val=0x$v%04X/${bf16ToDoubleFtz(v)}%.2f)" }.mkString(" ")}")
    }
    assert(outLog(1).length >= 3, s"右侧空余乘法通道必须借用到左通道元素，实际仅输出 ${outLog(1).length} 项")
    val gotAll = (outLog(0) ++ outLog(1)).toMap
    val expAll = (leftEntries.map { case (c, b) => c -> bf16MulGolden(0x4000, b) } ++
                  rightEntries.map { case (c, b) => c -> bf16MulGolden(0xbfc0, b) }).toMap
    assert(gotAll == expAll, s"协同联调乘积结果不匹配: got=$gotAll exp=$expAll")
    println(f"[TwoLaneFrontEnd] 通过长短行 4+2 协同借用联调（共耗时 $cycles%d 拍，乘积与 scalarA 100%% 正确）")
  }
}
```

### 点击 `run` 后的实测终端输出

```text
[Verilog] 已生成 generated_verilog/PairSortArray.v 与 generated_verilog/MultiplyLane.v
...
[PairSortArray][共享4选2] shared=true  mask=3 src=(0,1) col=(1,2)
[PairSortArray][同列平局] shared=true  mask=3 src=(0,2) col=(4,4)
[PairSortArray][跨行退回独立] shared=false mask=3 src=(0,2) col=(1,5)
[PairSortArray] 全部 4 组定向规则与反压保持断言通过
...
[MultiplyLane] 通过 300 组随机反压测试，乘积编码与元数据 100% 对齐
...
[TwoLaneFrontEnd][lane=0] 输出列与乘积 = (col=1, val=0x4040/3.00) (col=3, val=0x3F80/1.00) (col=9, val=0x40C0/6.00)
[TwoLaneFrontEnd][lane=1] 输出列与乘积 = (col=2, val=0xC080/-4.00) (col=6, val=0xC040/-3.00) (col=10, val=0x40C0/6.00)
[TwoLaneFrontEnd] 通过长短行 4+2 协同借用联调（共耗时 26 拍，乘积与 scalarA 100% 正确）
[success]
```

**本段仿真与写法要点拆解**：

- **为什么在 `TwoLaneFrontEnd` 端口把输出流命名为 `results` 而不是 `out`？**
  SpinalHDL 定义组件输出端口的方向关键词就叫 **`out(Bool())`**；如果同一层级里面已经定义了一个名为 `val out = Vec(...)` 的变量，紧跟着写 `val busy = out(Bool())` 时，Scala 编译器会把后面的 `out(...)` 当成调用那个数组变量取下标，立刻报 `overloaded method apply` 错误！因此改用 `results` 避开重名。
- **`Array.fill(2)(new BFetcher(...))` 与 `Vec(..., 2)` 有何不同（第 24～26 行）？**
  - `Vec(数据类型, 2)` 用来装**一束束信号线或寄存器**（例如 `start` 端口或 `items` 数组）；
  - `Array.fill(2)(new 模块名)` 用来在电路内部一次性例化 **2 颗独立存在的硬件子模块实例**（这里是 2 颗 `BFetcher`、2 条 `MultiplyLane`）。
- **位拼接顺序 `fetchers(1).io.candidates.mask ## fetchers(0).io.candidates.mask`（第 38 行）**：
  还记得 `##`（位拼接符）永远是 **左边的进高位，右边的进低位** 吗？`mask` 各宽 2 位：把右通道 `fetchers(1)` 放左边就占了 `[3:2]` 位（对应候选槽 `2, 3`），把左通道 `fetchers(0)` 放右边就占了 `[1:0]` 位（对应候选槽 `0, 1`）——恰好与 `items(0..1)` 填左通道、`items(2..3)` 填右通道的下标完全一致！另外 `.orR` 是 SpinalHDL 的 **按位或归约**，检查 4 位 `candMask` 中是否至少有 1 位为 `1`（等同于 `candMask =/= 0`）。
- **为什么 `TwoLaneFrontEnd` 一定要加一个 1 位标志寄存器 `pairPendingReg`（第 27、41、50～69 行）？**
  因为 `DualPeekFifo` 是“窥视（只看不拿）”，在 `PairSortArray` 耗掉第 1 拍打完 `m2sPipe()` 并且两路乘法器正式签收 `consumeCount` 之前，`BFetcher` 队首摆的依然是同一批旧元素！`pairPendingReg` 像门锁一样，从送入 `selector` 起就上锁（阻止把同一批旧元素再重送第二遍），直到 `selector.io.output.fire` 把 `consumeCount` 真正回传并弹出 `BFetcher` 的那一拍才解锁。
- **聚焦联调真实结果里的“借算瞬间”**：
  左通道要算 `(+2.0) × [(1, 1.5), (2, -2.0), (3, 0.5), (9, 3.0)]`，右通道要算 `(-1.5) × [(6, 2.0), (10, -4.0)]`。注意看打印日志：**右侧 `lane=1` 拿走并算出了 `col = 2, val = 0xC080 (-4.00)`——恰好是左通道 `scalarA (+2.0) × (-2.0)`！** 长行 4 个元素被两位伙伴分担成各算 3 个（`lane=0` 吐 `1, 3, 9`；`lane=1` 吐 `2, 6, 10`），两侧均保持严格升序且比独算少耗数拍。
- **其余常用 Scala 仿真小工具（第 123～281 行）**：
  - `def testCase(...): Unit`：返回类型写 `: Unit` 表示函数只负责运行和断言、不返回任何数值（等价于 C 语言里的 `void`）；调用时写的 `allow = true` 叫**具名传参**，能一眼看清布尔参数传给了谁；
  - `cfg.zipWithIndex`（第 126 行）：给测试配置的 4 个槽分别配上序号 `0..3`；`v << idx` 是普通整数二进制左移（与前面电路里连接 `Stream` 总线的 `<<` 不同，这里表示把第 `idx` 位的掩码放到对应二进制位上，再用 `.sum` 相加拼成 4 位整数掩码）；
  - `0x1000L`（第 219 行）：十六进制数字后面带的 `L` 表示这是一个 64 位长整数（`Long` 类型），用来匹配 64 位地址映射表 `wordMem`；Tuple 字段 `._1 / ._2 / ._3`（第 233 行）分别按位置取出元组第 1、2、3 项；
  - `Vector.fill(295)(...)` 与 `Array.fill(2)(mutable.Queue.empty[...])`：生成 295 组随机测试向量以及 2 条互相独立的模拟内存延迟队列；
  - `mutable.ArrayBuffer`（可变增长数组）：`+= ((c, v))` 用双层括号往数组末尾追加一对 `(col, value)` 元组；`.sorted` 返回升序副本比对列号有序性；`.mkString(" ")` 把数组里每项拼成一个空格分隔的字符串打印；`.toMap` 将收集到的 `(col -> 编码)` 转成键值查询表与黄金 `expAll` 全集合比对；
  - `.exists(_.nonEmpty)`：只要两条返回队列里有任意一条还没排空，仿真主循环就继续推进；
  - `f"... %-5s ... %04X ... %.2f ... 100%%"`：在 Scala 格式化字符串 `f"..."` 内部，`%-5s` 表示左对齐占 5 格的字符串、`%04X` 表示 4 位大写十六进制（不足补 0）、`%.2f` 表示保留 2 位小数，要原样打印一个 `%` 号则必须写成两个百分号 `%%`。

---

## 课后思考与动手小问题（共 3 题）

| 题号 | 你产出什么 / 本题练透什么核心机制 | 在后续整芯哪一处直接派上用场 |
|---|---|---|
| **第 1 题** | 两张 `winner` 逐槽推演结果表，吃透无效槽过滤与 `<` 平局规则 | 理解后续 `Lab 05` 的 `BitonicNetwork` 如何按 `(task, row, col, source)` 多级比较排序 |
| **第 2 题** | 一张 `consumeCount` 与 `scalarA` 路由真值表，算清源槽号译码电路 | 直接对应 `Lab 06` 装配 8 通道 `Mpe.scala` 中的 4 对并行控制代码 |
| **第 3 题（收口动手题）** | 故意改错 `<` 并捕获真实 Verilator 断言失败，亲手定位修复并重跑过关 | 养成修改比较规则与流水互锁前必查回归断言的硬件工程习惯 |

1. **带无效槽位与同列平局的 `winner` 手算填表题（对应第 2.1 节与第 3 步）**
   - 设某拍 `PairCandidates`：`allowSharing = True`，`槽 0` 无效（`mask(0)=0, col=1` 脏旧数据），`槽 1/2/3` 均有效且 `row=2, task=4`（其中 `槽 1: col=6`、`槽 2: col=6`、`槽 3: col=3`）。请填出经过 1 拍 `.m2sPipe()` 后期望输出的全部字段：

   | 输出字段 | `shared` | `mask`（二进制 2 位 `[1:0]`） | `source(0)` 与 `items(0).col` | `source(1)` 与 `items(1).col` |
   |---|---|---|---|---|
   | **期望值与理由** | `?` | `?` | `?` | `?` |

   - *(自检核对：`槽 0` 因 `mask(0)=0` 被忽略；`槽 1~3` 同为 `(2,4)` 故 `shared = true`、`mask = 2'b11`；第 1 轮在 `1(6), 2(6), 3(3)` 中选最小得 **`source(0) = 3, col = 3`**；第 2 轮排除 `3` 后 `6 < 6` 为假保留小号槽 **`source(1) = 1, col = 6`**。)*

2. **`source` 译码与跨通道 `scalarA` 配对对照题（对应第 1.3 节与第 5 步）**
   - 假设某拍 `TwoLaneFrontEnd` 中，`fetchers(0).io.scalarA = 0x4000 (+2.0)`、`fetchers(1).io.scalarA = 0xC000 (-2.0)`。下表给出 3 种不同的 `selector.io.output.payload` 输出，请分别算出左/右 `BFetcher` 的 `consumeCount` 与两条乘法通道实际收到的 `scalarA`：

   | `mask` (`[1:0]`) | `source(0)` | `source(1)` | 左 `BFetcher.consumeCount` | 右 `BFetcher.consumeCount` | `lanes(0).scalarA` | `lanes(1).scalarA` |
   |---|---|---|---|---|---|---|
   | `2'b11` | `0` | `1` | `?` | `?` | `?` | `?` |
   | `2'b11` | `2` | `0` | `?` | `?` | `?` | `?` |
   | `2'b01`（仅槽 0 有效） | `2` | `0` | `?` | `?` | `?` | 无效不乘 |

   - *(自检核对：第 1 行左通道被拿 2 个 `consumeCount = 2`、右 `0`，两条都乘左通道 `0x4000 (+2.0)`；第 2 行左拿 1 个(`source(1)=0`)、右拿 1 个(`source(0)=2`)，故 `consumeCount` 均为 `1`，`lanes(0)` 用右通道 `0xC000 (-2.0)`、`lanes(1)` 用左通道 `0x4000 (+2.0)`；第 3 行仅 `mask(0)=1` 且 `source(0)=2`，因此 **`mask(1)=0` 绝不计入左通道 `consumeCount`**，结果为左 `0`、右 `1`，`lanes(0)` 乘 `0xC000 (-2.0)`。)*

3. **动手实验：把严格小于 `<` 误改成 `<=` 会发生什么？（本章收口题）**
   - 把 `PairSortArray.scala` 第 61 行临时改为 `inPay.items(i).col <= bestCol` 后运行 `PairMultiplySim`，观察 `[PairSortArray][同列平局]` 是否输出 `src=(2,0)` 并触发断言报错；核对后 `Ctrl + Z` 恢复 `<` 重跑通过。

## 交付自检清单

敲完保存并跑通后，逐项核对以下 4 条（已复查正文涉及的所有 Scala/SpinalHDL 符号均已紧跟代码拆解完毕）：

1. ☐ `PairSortArray.scala` 第 61 行使用的是严格小于 `<`（而非 `<=`），且尾部通过 `io.output << selected.m2sPipe()` 输出
2. ☐ `MultiplyLane.scala` 入口和出口都完整保留了互锁 `&&`，且陪跑管道循环层数与传入 `Bf16Mul(latency)` 的级数一致
3. ☐ 点击 `PairMultiplySim` 上方的 `run` 后，在 `generated_verilog/` 下生成了 `PairSortArray.v` 与 `MultiplyLane.v`
4. ☐ 终端打印 `PairSortArray` 4 组测试、`MultiplyLane` 300 组随机反压测试以及 `TwoLaneFrontEnd` 6 项协同联调（`lane=0` 吐 `col=1, 3, 9`，`lane=1` 吐 `col=2, 6, 10`）全部通过并显示 `[success]`
