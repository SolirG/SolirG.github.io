# Lab 05 · 把 16 个乘积按位置排整齐、再按列累加（`BitonicNetwork` 与 `FlexibleReductionTree`）

承接 `Lab 01`（`Bf16Add` 三级流水浮点加法核）、`Lab 02`（`BFetcher` 与 `DualPeekFifo`）、`Lab 03`（`PairSortArray` 与 `MultiplyLane`）以及 `Lab 04`（`GroupThreshold` 与 `PQueue` 乘积缓冲队列），本章完成 **MPE**（Multiplication Processing Element，乘法处理单元）最后一半的核心计算电路：先把 8 颗 `PQueue` 在同一拍送出的最多 **16 个乘积**按所在位置排整齐（让算同一输出行、同一列的乘积紧挨在一起），再送入 **4 层共 15 颗 `Bf16Add(3)` 加法器构成的二叉树**把同列数值合并累加——同时守住不同计算组之间的隔断边界，并保证每行末尾的结束标志 `last` 准确标在最终最后一个有效元素上。

---

## 目录

- [手打工作流与运行方式](#手打工作流与运行方式)
- [本章路线图](#本章路线图)
- [第 1 步：搞懂硬件怎么排好 16 个数，以及为什么只造一套 16-排序器就够用](#第-1-步搞懂硬件怎么排好-16-个数以及为什么只造一套-16-排序器就够用)
  - [1.1 硬件里的“排序器”到底是什么？先看懂最小的 2-输入比较交换器](#11-硬件里的排序器到底是什么先看懂最小的-2-输入比较交换器)
  - [1.2 为什么只造 1 套 16-排序器，就能顶“4 套独立排序器”用？（笨方法 vs 共享分叉方案）](#12-为什么只造-1-套-16-排序器就能顶4-套独立排序器用笨方法-vs-共享分叉方案)
  - [1.3 两个元素谁排前面？有效数据全放左边、空位放右边，再按 4 个字段先后比](#13-两个元素谁排前面有效数据全放左边空位放右边再按-4-个字段先后比)
  - [1.4 排完送去累加合并时，怎么防止跨组乱加、以及怎么防止行尾标记 last 丢掉](#14-排完送去累加合并时怎么防止跨组乱加以及怎么防止行尾标记-last-丢掉)
- [第 2 步：不写代码，拿真实数字从零算通“怎么排整齐”和“怎么隔空合并”](#第-2-步不写代码拿真实数字从零算通怎么排整齐和怎么隔空合并)
  - [2.1 左右两半都已经各自排好序时，为什么第 1 轮必须“一头一尾对称配对”](#21-左右两半都已经各自排好序时为什么第-1-轮必须一头一尾对称配对)
  - [2.2 推演表一：先手算 4 个数两两合并，再对照 16 个数在 4 个分叉口的输出](#22-推演表一先手算-4-个数两两合并再对照-16-个数在-4-个分叉口的输出)
  - [2.3 加法合并树怎样跳过已被清空的格子、守住组边界，以及流水线反压时怎样对齐](#23-加法合并树怎样跳过已被清空的格子守住组边界以及流水线反压时怎样对齐)
  - [2.4 推演表二：用 3 个 col=5 的实际数据手算穿过 4 层加法树](#24-推演表二用-3-个-col5-的实际数据手算穿过-4-层加法树)
  - [2.5 为什么累加完必须在出口重算行尾标记 last？手算 8 个 col=11 配 1 个 col=15 的例子](#25-为什么累加完必须在出口重算行尾标记-last手算-8-个-col11-配-1-个-col15-的例子)
- [第 3 步：写出能按配置切换 4 种分组宽度的 16 路排序电路（手打 BitonicNetwork.scala）](#第-3-步写出能按配置切换-4-种分组宽度的-16-路排序电路手打-bitonicnetworkscala)
- [第 4 步：写出能跨组拦断、也能跳过空槽把同列加起来的 4 层加法树（手打 FlexibleReductionTree.scala）](#第-4-步写出能跨组拦断也能跳过空槽把同列加起来的-4-层加法树手打-flexiblereductiontreescala)
- [第 5 步：用 Verilator 跑通 4 档模式切换、同列累加与 200 组随机反压测试（手打 SortReduceSim.scala）](#第-5-步用-verilator-跑通-4-档模式切换同列累加与-200-组随机反压测试手打-sortreducesimscala)
- [课后思考与动手小问题（共 3 题）](#课后思考与动手小问题共-3-题)
- [交付自检清单](#交付自检清单)

---

## 手打工作流与运行方式

请在工程目录 `D:\Paper\Spada\Spada_hardware\2026_11_3_code` 下创建或补全以下 3 个真实生产级源文件（敲完后直接在 `Lab 06` 中接入 8 通道 `Mpe` 顶层）：

1. **16 路分组排序电路**：`src/main/scala/spada/mpe/BitonicNetwork.scala`（第 3 步敲入，124 行）
2. **4 层 BF16 加法合并树**：`src/main/scala/spada/mpe/FlexibleReductionTree.scala`（第 4 步敲入，186 行，直接复用你在 `Lab 01` 写好的 `Bf16Add(latency = 3)`）
3. **排序与累加联合仿真台**：`src/main/scala/spada/sim/SortReduceSim.scala`（第 5 步敲入，283 行）

全部敲完保存后，任选一种方式生成 Verilog 并运行 Verilator 硬件仿真：

- **方式 A（推荐）**：在 VS Code 中打开 `SortReduceSim.scala`，点击 `object SortReduceSim extends App` 上方的 **`run`**（或在左侧运行面板选中 `SortReduceSim`）。
- **方式 B（终端命令）**：在工程根目录 `D:\Paper\Spada\Spada_hardware\2026_11_3_code` 下执行：

```powershell
sbt "runMain spada.sim.SortReduceSim"
```

---

## 本章路线图

| 步骤 | 解决什么具体痛点 | 本步产出 | 和上一步的关系 | 关键 / 转折点 |
|---|---|---|---|---|
| **第&nbsp;1&nbsp;步** | 没学过硬件里怎么用比较器连线排序，也不懂为什么只造 1 套排序电路就能顶 4 套用 | 1 套 16-排序器节省一半面积的对比图，以及 4 项先后比较规则 | 承接 `Lab 04` 8 颗 `PQueue` 同拍送出的最多 16 个乘积元素 | 看清“4 个独立排序器（160 颗比较器）”与“1 套中间拉分支线（80 颗比较器）”的实质区别 |
| **第&nbsp;2&nbsp;步** | 不明白排序连线为什么要首尾配对、加法树怎样隔空相加、以及行尾标记 `last` 为什么会跑偏 | 两张带完整数值的手算演练表与 3 幅电路图 | 把第 1 步的设计方案变成每个槽位逐轮变化的实际数字 | **思维分水岭**：看清第 1 轮首尾配对为什么能把小的全压到左半、大的全压到右半 |
| **第&nbsp;3&nbsp;步** | 需要一个只需改 `beta = 1/2/4/8` 就能实时切出 4 种局部有序结果的排序模块 | `BitonicNetwork.scala`（124 行，通过 4 档输出与空位检查） | 把第 2.1～2.2 节的手算连线翻译成自动搭电路的 Scala 代码 | 理解 `Int => Int`、`^` 按位异或、以及怎样用 `val` 冻住每轮比较跨度 |
| **第&nbsp;4&nbsp;步** | 排序后相同列号可能隔着已清零的空槽、还可能贴着邻组，且加法器有 3 拍延迟 | `FlexibleReductionTree.scala`（186 行，共 15 颗算 3 拍的 `Bf16Add`） | 把第 2.3～2.5 节的寻位、组边界拦截与重标 `last` 落成电路 | **全章核心写法**：左半正扫 + 右半反扫抓有效项、组边界拦截与 3 级同步延迟线 |
| **第&nbsp;5&nbsp;步** | 很难凭肉眼确认 13 拍流水线在随机反压和各种边缘输入下是否 100% 正确 | `SortReduceSim.scala`（283 行，生成 2 份 `.v` 并跑完 200 组压力测试） | 把第 3、4 步拼起来并逐比特核对软件参考模型 | 亲眼看到 3 个 `col=5` 跳过空槽加成 `+8.0` 以及 `last` 自动转标到 `col=15` |

> - **一句话总结**：第 1～2 步从零讲清“硬件怎么只靠 2-输入比较器排 16 个数”、“为什么只需造 1 套 16-排序器就顶 4 套用”，以及“4 层加法树怎样把相同列号加起来”；第 3～4 步写出这两个硬件模块；第 5 步用软件参考模型和 200 组反压彻底验证。
> - **如果时间紧只盯一步，重点盯第 1.2 节与第 4 步（`FlexibleReductionTree.scala`）**——先看懂 80 颗比较器为什么能顶 160 颗用，再看懂加法器怎么用并排的 3 级延迟线对齐元数据。

---

## 第 1 步：搞懂硬件怎么排好 16 个数，以及为什么只造一套 16-排序器就够用

### 1.1 硬件里的“排序器”到底是什么？先看懂最小的 2-输入比较交换器

写 C 或 Python 程序时，排序是用 `for` 循环在内存数组里来回搬移数字，几十行数据要花几百步。但在 SPADA 芯片里，每一拍都要吞进并吐出 **16 个乘积元素**，不可能用循环慢慢挑，必须用纯导线和开关**一拍之内直接排好**。

硬件排序器是由一种最简单的基本零件搭出来的，叫做 **2-输入比较交换器（简称 `CMP`）**：
- 它长着 **2 根输入线（`a` 和 `b`）** 和 **2 根输出线（上方是小编号槽位、下方是大编号槽位）**。
- 它内部只有一件事：**比较 `a` 和 `b` 谁应该排前面——谁小谁从上面那根线出去，谁大谁从下面那根线出去**。比如上面送进 `9`、下面送进 `3`，出口就会自动换成上面输出 `3`、下面输出 `9`；如果本来就是上面 `1`、下面 `5`，就原封不动直通出去。

把几十颗这种只有“两进两出”的小方块一轮一轮用导线接起来，就构成了一张**硬件排序网（Sorting Network）**。下图展示最小的 `1 颗 CMP` 和由 `6 颗 CMP` 搭出来的 **4-输入排序器**（输入乱序 `[9, 3, 5, 1]`，顺着导线一路比到右边自动变成升序 `[1, 3, 5, 9]`）：

<svg viewBox="0 0 820 220" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="arr_s1" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
  </defs>
  <text x="410" y="20" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 1 · 硬件排序器的基本积木：从 1 颗 2-输入比较交换器（CMP）到 4-输入排序网</text>
  <!-- 左侧：单个 CMP -->
  <rect x="14" y="34" width="270" height="172" rx="6" fill="#ffffff" stroke="#94a3b8" stroke-width="1.3"/>
  <text x="149" y="53" text-anchor="middle" font-size="10.2" font-weight="bold" fill="#1e3a8a">最小零件：1 颗 2-输入比较交换器 CMP</text>
  <text x="34" y="96" font-size="11" font-weight="bold" fill="#dc2626">a = 9</text>
  <text x="34" y="148" font-size="11" font-weight="bold" fill="#16a34a">b = 3</text>
  <path d="M 74 92 L 108 92" stroke="#334155" stroke-width="1.8" marker-end="url(#arr_s1)"/>
  <path d="M 74 144 L 108 144" stroke="#334155" stroke-width="1.8" marker-end="url(#arr_s1)"/>
  <rect x="112" y="76" width="84" height="84" rx="6" fill="#fff7ed" stroke="#ea580c" stroke-width="1.8"/>
  <text x="154" y="106" text-anchor="middle" font-size="11" font-weight="bold" fill="#9a3412">CMP</text>
  <text x="154" y="123" text-anchor="middle" font-size="8.6" fill="#c2410c">若 b 排在 a 前</text>
  <text x="154" y="137" text-anchor="middle" font-size="8.6" fill="#c2410c">则上下交换输出</text>
  <path d="M 196 92 L 228 92" stroke="#16a34a" stroke-width="1.8" marker-end="url(#arr_s1)"/>
  <path d="M 196 144 L 228 144" stroke="#dc2626" stroke-width="1.8" marker-end="url(#arr_s1)"/>
  <text x="256" y="96" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#15803d">3 (小)</text>
  <text x="256" y="148" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#b91c1c">9 (大)</text>
  <text x="149" y="182" text-anchor="middle" font-size="8.6" fill="#475569">0 拍延迟：只用 1 个比较器 + 2 个二选一开关 Mux</text>
  <text x="149" y="196" text-anchor="middle" font-size="8.4" fill="#64748b">下方连线图里每根竖线配两颗圆点，就代表这样 1 颗 CMP</text>
  <!-- 右侧：4-输入排序器由 6 颗 CMP 组成 -->
  <rect x="298" y="34" width="508" height="172" rx="6" fill="#ffffff" stroke="#2563eb" stroke-width="1.3"/>
  <text x="552" y="53" text-anchor="middle" font-size="10.2" font-weight="bold" fill="#1e3a8a">把 6 颗 CMP 接成一排，就变成一套完整的“4-输入排序器”（输入 [9,3,5,1] → 输出 [1,3,5,9]）</text>
  <!-- 4根导线 -->
  <g font-size="9.5" font-weight="bold" fill="#0f172a">
    <text x="314" y="84">槽0: 9</text>
    <text x="314" y="116">槽1: 3</text>
    <text x="314" y="148">槽2: 5</text>
    <text x="314" y="180">槽3: 1</text>
  </g>
  <g stroke="#94a3b8" stroke-width="1.5">
    <line x1="356" y1="80" x2="736" y2="80"/>
    <line x1="356" y1="112" x2="736" y2="112"/>
    <line x1="356" y1="144" x2="736" y2="144"/>
    <line x1="356" y1="176" x2="736" y2="176"/>
  </g>
  <!-- 第1段 (2颗 CMP) -->
  <rect x="378" y="59" width="84" height="130" rx="4" fill="#eff6ff" fill-opacity="0.65" stroke="#93c5fd" stroke-dasharray="3,2"/>
  <text x="420" y="70" text-anchor="middle" font-size="8.2" font-weight="bold" fill="#1d4ed8">第1段: 两两先排</text>
  <line x1="406" y1="80" x2="406" y2="112" stroke="#2563eb" stroke-width="2"/>
  <circle cx="406" cy="80" r="4" fill="#2563eb"/><circle cx="406" cy="112" r="4" fill="#2563eb"/>
  <line x1="406" y1="144" x2="406" y2="176" stroke="#2563eb" stroke-width="2"/>
  <circle cx="406" cy="144" r="4" fill="#2563eb"/><circle cx="406" cy="176" r="4" fill="#2563eb"/>
  <g font-size="8.8" font-weight="bold" fill="#1e40af" text-anchor="middle">
    <rect x="435" y="72" width="18" height="14" rx="2" fill="#dbeafe"/><text x="444" y="83">3</text>
    <rect x="435" y="104" width="18" height="14" rx="2" fill="#dbeafe"/><text x="444" y="115">9</text>
    <rect x="435" y="136" width="18" height="14" rx="2" fill="#dbeafe"/><text x="444" y="147">1</text>
    <rect x="435" y="168" width="18" height="14" rx="2" fill="#dbeafe"/><text x="444" y="179">5</text>
  </g>
  <!-- 第2段 (4颗 CMP = 2轮) -->
  <rect x="484" y="59" width="218" height="130" rx="4" fill="#fff7ed" fill-opacity="0.55" stroke="#fdba74" stroke-dasharray="3,2"/>
  <text x="593" y="70" text-anchor="middle" font-size="8.2" font-weight="bold" fill="#c2410c">第2段(共2轮): 把两段 2-有序 合并成 4-有序</text>
  <line x1="516" y1="80" x2="516" y2="176" stroke="#ea580c" stroke-width="2"/>
  <circle cx="516" cy="80" r="4" fill="#ea580c"/><circle cx="516" cy="176" r="4" fill="#ea580c"/>
  <line x1="542" y1="112" x2="542" y2="144" stroke="#ea580c" stroke-width="2"/>
  <circle cx="542" cy="112" r="4" fill="#ea580c"/><circle cx="542" cy="144" r="4" fill="#ea580c"/>
  <g font-size="8.8" font-weight="bold" fill="#9a3412" text-anchor="middle">
    <rect x="572" y="72" width="18" height="14" rx="2" fill="#ffedd5"/><text x="581" y="83">3</text>
    <rect x="572" y="104" width="18" height="14" rx="2" fill="#ffedd5"/><text x="581" y="115">1</text>
    <rect x="572" y="136" width="18" height="14" rx="2" fill="#ffedd5"/><text x="581" y="147">9</text>
    <rect x="572" y="168" width="18" height="14" rx="2" fill="#ffedd5"/><text x="581" y="179">5</text>
  </g>
  <line x1="636" y1="80" x2="636" y2="112" stroke="#7c3aed" stroke-width="2"/>
  <circle cx="636" cy="80" r="4" fill="#7c3aed"/><circle cx="636" cy="112" r="4" fill="#7c3aed"/>
  <line x1="636" y1="144" x2="636" y2="176" stroke="#7c3aed" stroke-width="2"/>
  <circle cx="636" cy="144" r="4" fill="#7c3aed"/><circle cx="636" cy="176" r="4" fill="#7c3aed"/>
  <g font-size="9.5" font-weight="bold" fill="#15803d">
    <text x="744" y="84">槽0 → 1</text>
    <text x="744" y="116">槽1 → 3</text>
    <text x="744" y="148">槽2 → 5</text>
    <text x="744" y="180">槽3 → 9</text>
  </g>
</svg>

现在立刻能看懂为什么 **MPE 后端一定要“先排序、再相加”**：
在上一章（`Lab 04`）中，8 条乘法通道每拍各自从 `PQueue` 最多弹出 **2 个**乘积元素，8 颗合在一起凑成 **16 个槽位（下标 `0..15`，第 `k` 颗 `PQueue` 固定连入槽 `2k` 和 `2k+1`）**，送入本章的两级电路里排序、合并，算完后再交给下一章（`Lab 06`）写入内存。

假如 `槽 0` 拿着 `col=5 (+1.5)`、`槽 1` 拿着 `col=2 (+10.0)`、`槽 2` 拿着 `col=5 (+2.0)`，由于后面的 15 颗 `Bf16Add` 加法树只能让相邻分支相加，如果两个 `col=5` 中间夹着一个 `col=2`，它们根本碰不到头！所以必须先经过排序网，把相同 `(task, row, col)` 的乘积全部排到挨在一起，后面的加法器才能一见面就把它们加起来。

下表列出上游 8 颗 `PQueue` 是如何一槽一槽接进这 16 根排序输入线的（表里的初始槽号 `source = 0..15` 在第 1.3 节立刻会用到）：

| 物理通道 `PQueue(k)` | 映射到 `BitonicInput` 槽位 `i` | `items(i)` 与 `mask(i)` 信号来源 | 初始携带 `source(i)` | 属于哪些输出组（随 $\beta$ 切分）？ |
|---|---|---|---|---|
| `PQueue(0)` | **槽 `0`、槽 `1`** | `pop(0).items(0..1)`、`valid && mask(0..1)` | `0, 1` | $\beta=1$ 独占组 `0`；$\beta=2$ 属组 `0[0..3]` |
| `PQueue(1)` | **槽 `2`、槽 `3`** | `pop(1).items(0..1)`、`valid && mask(0..1)` | `2, 3` | $\beta=1$ 独占组 `1`；$\beta=2$ 属组 `0[0..3]` |
| `PQueue(2), PQueue(3)` | **槽 `4, 5`、槽 `6, 7`** | 同上按 `2k, 2k+1` 顺次填入 | `4, 5, 6, 7` | $\beta=4$ 与 `0..3` 合组 `0[0..7]` |
| `PQueue(4) .. PQueue(7)` | **槽 `8, 9 .. 14, 15`** | 同上按 `2k, 2k+1` 顺次填入 | `8..15` | $\beta=8$ 全芯片 `0..15` 合为一组 |

---

### 1.2 为什么只造 1 套 16-排序器，就能顶“4 套独立排序器”用？（笨方法 vs 共享分叉方案）

为了让芯片既能独立并行算 8 行，也能 8 条通道合力猛攻 1 行，MPE 运行时按参数 $(\alpha, \beta)$（满足 $\alpha \times \beta = 8$）切换 **4 种工作宽度**。8 条通道会被划成 $\alpha$ 个互相独立的组，每组占 $\beta$ 条通道（即 $2\beta$ 个槽位）：

| 窗口形状 $(\alpha, \beta)$ | 独立输出组数量 $\alpha$ | 每组占几个输入槽位（$2\beta$） | 这组里面需要把几个数排好序？ | 应该取 16-排序器内部哪一段出口？ |
|---|---|---|---|---|
| $\alpha = 8, \beta = 1$ | **8 组** | **2 槽**：`[0..1], [2..3], ..., [14..15]` | 8 组各自 **每 2 个有序** | **第 1 段出口**（跳过后 3 段） |
| $\alpha = 4, \beta = 2$ | **4 组** | **4 槽**：`[0..3], [4..7], [8..11], [12..15]` | 4 组各自 **每 4 个有序** | **第 2 段出口**（跳过后 2 段） |
| $\alpha = 2, \beta = 4$ | **2 组** | **8 槽**：`[0..7], [8..15]` | 2 组各自 **每 8 个有序** | **第 3 段出口**（跳过最后 1 段） |
| $\alpha = 1, \beta = 8$ | **1 组** | **16 槽**：`[0..15]` | 1 组 **全部 16 个有序** | **第 4 段出口**（走完全程） |

#### 最关键的疑问：如果笨方法要“4 套排序器”，本工程不也是 4 段吗？到底省了什么？

看清楚了——这是很多人第一次看框图最容易误会的地方！**把“1 套完整的 16-排序器”拆开看，它内部本来就是由 4 个连续加工段（一共 10 轮 = 80 颗 `CMP`）接出来的**：
1. **第 1 段（仅 1 轮 = 8 颗 `CMP`）**：把 16 根线两两分组排好 $\to$ **输出已经是 `8 组、每组 2 个有序`（正好就是 $\beta=1$ 要的成品！）**。
2. **第 2 段（仅 2 轮 = 16 颗 `CMP`）**：**注意！它自己根本不是一套完整的 4-排序器**（完整的 4-排序器得像图 1 右边那样包含“第 1 段 + 第 2 段”共 3 轮）。第 2 段**只做后半截“把两个已经有序的 2 元小段合成为 4 元有序”**（共 2 轮）——因为前面第 1 段已经把半成品送过来了！走完第 2 段，**输出就是 `4 组、每组 4 个有序`（正好就是 $\beta=2$ 要的成品！）**。
3. **第 3 段（仅 3 轮 = 24 颗 `CMP`）**：同样**只做“把两个 4-有序段合成为 8-有序”**（共 3 轮）$\to$ **输出就是 $\beta=4$ 要的成品！**
4. **第 4 段（仅 4 轮 = 32 颗 `CMP`）**：**只做“把两个 8-有序段合成为全局 16-有序”**（共 4 轮）$\to$ **输出就是 $\beta=8$ 要的成品！**

现在把“笨方法”和“本工程做法”的真实硬件数量摆在一张对比图里，高下立判：
- **笨方法（照 4 种模式各自单独造 4 套完整排序器）**：
  - 给 $\beta=1$ 造一套 2-排序器（需要 `[第1段]` = **8 颗 `CMP`**）
  - 给 $\beta=2$ 再单独造一套 4-排序器（需要 `[第1段 + 第2段]` = $8 + 16$ = **24 颗 `CMP`**）
  - 给 $\beta=4$ 再单独造一套 8-排序器（需要 `[第1段 + 第2段 + 第3段]` = $8 + 16 + 24$ = **48 颗 `CMP`**）
  - 给 $\beta=8$ 再单独造一套 16-排序器（需要 `[第1段 + 第2段 + 第3段 + 第4段]` = $8 + 16 + 24 + 32$ = **80 颗 `CMP`**）
  - **合计共 `8 + 24 + 48 + 80 = 160` 颗 `CMP`！** 里面 `[第1段]` 被一模一样地重复造了 4 份、`[第2段]` 重复造了 3 份、`[第3段]` 重复造了 2 份！
- **论文与本工程做法（只造下面那 1 套 16-排序器，在每一段出口直接拉一根分叉导线出去）**：
  - 只造**唯一 1 套** 16-排序器（`[第1段] -> [第2段] -> [第3段] -> [第4段]`），**总计仅 `80` 颗 `CMP`**——上面那 3 套重复硬件直接**全部删掉不要**！
  - 在第 1、2、3、4 段每走完一段的导线上直接并出一根分支输出线，统一连进末尾那个 **4 选 1 开关（`4:1 MUX`）**，最后加 **1 拍输出缓冲寄存器** 锁稳信号，直接送进后面的加法树！

<svg viewBox="0 0 820 400" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="svg1arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="svg1blue" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#2563eb"/>
    </marker>
    <marker id="svg1red" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#dc2626"/>
    </marker>
  </defs>
  <text x="410" y="19" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 2 · 为什么只造 1 套 16-排序器就能顶 4 套用？（上半“笨方法 160 颗 CMP” vs 下半“共享中段引出 80 颗 CMP”）</text>
  <!-- 上半框：笨方法 4 套独立造 (160 颗 CMP) -->
  <rect x="10" y="30" width="800" height="170" rx="6" fill="#fef2f2" stroke="#fca5a5" stroke-width="1.4"/>
  <text x="22" y="47" font-size="10" font-weight="bold" fill="#991b1b">笨方法（4 套独立并排制造）：红色虚线框全是白白重复造出来的硬件，共需 8 + 24 + 48 + 80 = 160 颗 CMP！</text>
  <text x="24" y="72" font-size="8.8" font-weight="bold" fill="#7f1d1d">套1 (beta=1):</text>
  <rect x="108" y="56" width="110" height="22" rx="4" fill="#fee2e2" stroke="#ef4444" stroke-dasharray="3,2"/>
  <text x="163" y="71" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">第1段 (8 颗 · 重复)</text>
  <path d="M 218 67 L 642 67" stroke="#dc2626" stroke-width="1.2" stroke-dasharray="4,2" marker-end="url(#svg1red)"/>
  <text x="24" y="104" font-size="8.8" font-weight="bold" fill="#7f1d1d">套2 (beta=2):</text>
  <rect x="108" y="88" width="110" height="22" rx="4" fill="#fee2e2" stroke="#ef4444" stroke-dasharray="3,2"/>
  <text x="163" y="103" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">第1段 (8 颗 · 重复)</text>
  <path d="M 218 99 L 234 99" stroke="#991b1b" stroke-width="1.3" marker-end="url(#svg1red)"/>
  <rect x="238" y="88" width="118" height="22" rx="4" fill="#fee2e2" stroke="#ef4444" stroke-dasharray="3,2"/>
  <text x="297" y="103" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">第2段 (16颗 · 重复)</text>
  <path d="M 356 99 L 642 99" stroke="#dc2626" stroke-width="1.2" stroke-dasharray="4,2" marker-end="url(#svg1red)"/>
  <text x="24" y="136" font-size="8.8" font-weight="bold" fill="#7f1d1d">套3 (beta=4):</text>
  <rect x="108" y="120" width="110" height="22" rx="4" fill="#fee2e2" stroke="#ef4444" stroke-dasharray="3,2"/>
  <text x="163" y="135" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">第1段 (8 颗 · 重复)</text>
  <path d="M 218 131 L 234 131" stroke="#991b1b" stroke-width="1.3" marker-end="url(#svg1red)"/>
  <rect x="238" y="120" width="118" height="22" rx="4" fill="#fee2e2" stroke="#ef4444" stroke-dasharray="3,2"/>
  <text x="297" y="135" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">第2段 (16颗 · 重复)</text>
  <path d="M 356 131 L 372 131" stroke="#991b1b" stroke-width="1.3" marker-end="url(#svg1red)"/>
  <rect x="376" y="120" width="118" height="22" rx="4" fill="#fee2e2" stroke="#ef4444" stroke-dasharray="3,2"/>
  <text x="435" y="135" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">第3段 (24颗 · 重复)</text>
  <path d="M 494 131 L 642 131" stroke="#dc2626" stroke-width="1.2" stroke-dasharray="4,2" marker-end="url(#svg1red)"/>
  <text x="24" y="168" font-size="8.8" font-weight="bold" fill="#0f172a">套4 (beta=8):</text>
  <rect x="108" y="152" width="110" height="22" rx="4" fill="#ffffff" stroke="#64748b"/>
  <text x="163" y="167" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#334155">第1段 (8 颗)</text>
  <path d="M 218 163 L 234 163" stroke="#334155" stroke-width="1.3" marker-end="url(#svg1arr)"/>
  <rect x="238" y="152" width="118" height="22" rx="4" fill="#ffffff" stroke="#64748b"/>
  <text x="297" y="167" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#334155">第2段 (16 颗)</text>
  <path d="M 356 163 L 372 163" stroke="#334155" stroke-width="1.3" marker-end="url(#svg1arr)"/>
  <rect x="376" y="152" width="118" height="22" rx="4" fill="#ffffff" stroke="#64748b"/>
  <text x="435" y="167" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#334155">第3段 (24 颗)</text>
  <path d="M 494 163 L 510 163" stroke="#334155" stroke-width="1.3" marker-end="url(#svg1arr)"/>
  <rect x="514" y="152" width="118" height="22" rx="4" fill="#ffffff" stroke="#64748b"/>
  <text x="573" y="167" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#334155">第4段 (32 颗)</text>
  <path d="M 632 163 L 642 163" stroke="#334155" stroke-width="1.3" marker-end="url(#svg1arr)"/>
  <rect x="646" y="58" width="150" height="118" rx="5" fill="#fff1f2" stroke="#e11d48" stroke-width="1.4"/>
  <text x="721" y="102" text-anchor="middle" font-size="10" font-weight="bold" fill="#9f1239">4 选 1 开关</text>
  <text x="721" y="120" text-anchor="middle" font-size="9" font-weight="bold" fill="#be123c">共耗 160 颗 CMP</text>
  <text x="721" y="138" text-anchor="middle" font-size="8.2" fill="#881337">套1/2/3 与套4 前半完全重合!</text>
  <text x="22" y="191" font-size="8.5" font-weight="bold" fill="#b91c1c">→ 把套1、套2、套3（虚线部分共 80 颗 CMP）全部删掉！只保留最下面那 1 套，中途分叉接出即可！</text>

  <!-- 下半框：SPADA 唯一 1 套 16-排序器 (仅 80 颗 CMP) -->
  <rect x="10" y="210" width="800" height="182" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="22" y="228" font-size="10" font-weight="bold" fill="#166534">本工程做法：全芯片只造唯一这 1 套 16-排序器（仅 8 + 16 + 24 + 32 = 80 颗 CMP，面积直接减半！）</text>
  <rect x="20" y="242" width="84" height="62" rx="5" fill="#ffffff" stroke="#16a34a" stroke-width="1.4"/>
  <text x="62" y="261" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">8 × PQueue</text>
  <text x="62" y="276" text-anchor="middle" font-size="8.2" fill="#15803d">16 槽输入</text>
  <text x="62" y="290" text-anchor="middle" font-size="8" fill="#0f766e">带初始槽号 0..15</text>
  <path d="M 104 273 L 118 273" stroke="#334155" stroke-width="1.5" marker-end="url(#svg1arr)"/>
  <!-- Level 0 -->
  <rect x="122" y="240" width="112" height="66" rx="5" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="178" y="256" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#1e3a8a">第1段 (Level 0)</text>
  <text x="178" y="270" text-anchor="middle" font-size="8.2" fill="#1d4ed8">仅 1 轮 (8 颗 CMP)</text>
  <text x="178" y="284" text-anchor="middle" font-size="8" fill="#334155">两两先排好</text>
  <text x="178" y="297" text-anchor="middle" font-size="8" font-weight="bold" fill="#15803d">→ 每 2 槽已升序</text>
  <path d="M 234 273 L 248 273" stroke="#334155" stroke-width="1.5" marker-end="url(#svg1arr)"/>
  <!-- Level 1 -->
  <rect x="252" y="240" width="112" height="66" rx="5" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="308" y="256" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#1e3a8a">第2段 (Level 1)</text>
  <text x="308" y="270" text-anchor="middle" font-size="8.2" fill="#1d4ed8">仅 2 轮 (16 颗 CMP)</text>
  <text x="308" y="284" text-anchor="middle" font-size="8" fill="#334155">只合并 2+2 (2轮)</text>
  <text x="308" y="297" text-anchor="middle" font-size="8" font-weight="bold" fill="#15803d">→ 每 4 槽已升序</text>
  <path d="M 364 273 L 378 273" stroke="#334155" stroke-width="1.5" marker-end="url(#svg1arr)"/>
  <!-- Level 2 -->
  <rect x="382" y="240" width="112" height="66" rx="5" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="438" y="256" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#1e3a8a">第3段 (Level 2)</text>
  <text x="438" y="270" text-anchor="middle" font-size="8.2" fill="#1d4ed8">仅 3 轮 (24 颗 CMP)</text>
  <text x="438" y="284" text-anchor="middle" font-size="8" fill="#334155">只合并 4+4 (3轮)</text>
  <text x="438" y="297" text-anchor="middle" font-size="8" font-weight="bold" fill="#15803d">→ 每 8 槽已升序</text>
  <path d="M 494 273 L 508 273" stroke="#334155" stroke-width="1.5" marker-end="url(#svg1arr)"/>
  <!-- Level 3 -->
  <rect x="512" y="240" width="112" height="66" rx="5" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="568" y="256" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#1e3a8a">第4段 (Level 3)</text>
  <text x="568" y="270" text-anchor="middle" font-size="8.2" fill="#1d4ed8">仅 4 轮 (32 颗 CMP)</text>
  <text x="568" y="284" text-anchor="middle" font-size="8" fill="#334155">只合并 8+8 (4轮)</text>
  <text x="568" y="297" text-anchor="middle" font-size="8" font-weight="bold" fill="#15803d">→ 全 16 槽已升序</text>
  <!-- 4 根分叉导线 -->
  <circle cx="178" cy="306" r="3" fill="#2563eb"/>
  <path d="M 178 306 L 178 377 L 642 377" stroke="#2563eb" stroke-width="1.4" stroke-dasharray="4,2" fill="none" marker-end="url(#svg1blue)"/>
  <text x="275" y="372" font-size="8.5" font-weight="bold" fill="#1d4ed8">分叉线 beta=1 (只走第 1 段，跳过后 3 段)</text>
  <circle cx="308" cy="306" r="3" fill="#2563eb"/>
  <path d="M 308 306 L 308 358 L 642 358" stroke="#2563eb" stroke-width="1.4" stroke-dasharray="4,2" fill="none" marker-end="url(#svg1blue)"/>
  <text x="395" y="353" font-size="8.5" font-weight="bold" fill="#1d4ed8">分叉线 beta=2 (走完第 2 段，跳过后 2 段)</text>
  <circle cx="438" cy="306" r="3" fill="#2563eb"/>
  <path d="M 438 306 L 438 339 L 642 339" stroke="#2563eb" stroke-width="1.4" stroke-dasharray="4,2" fill="none" marker-end="url(#svg1blue)"/>
  <text x="530" y="334" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#1d4ed8">分叉线 beta=4 (取第 3 段)</text>
  <circle cx="568" cy="306" r="3" fill="#2563eb"/>
  <path d="M 568 306 L 568 320 L 642 320" stroke="#2563eb" stroke-width="1.5" fill="none" marker-end="url(#svg1blue)"/>
  <text x="605" y="315" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#1d4ed8">beta=8</text>
  <polygon points="646,298 698,312 698,384 646,390" fill="#fff7ed" stroke="#ea580c" stroke-width="1.7"/>
  <text x="672" y="341" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#9a3412">4:1</text>
  <text x="672" y="356" text-anchor="middle" font-size="10" font-weight="bold" fill="#9a3412">MUX</text>
  <text x="672" y="370" text-anchor="middle" font-size="7.8" fill="#c2410c">按 beta 挑</text>
  <text x="672" y="256" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">合法组宽检查</text>
  <text x="672" y="268" text-anchor="middle" font-size="7.8" fill="#991b1b">(仅 1/2/4/8 放行)</text>
  <path d="M 672 273 L 672 301" stroke="#b91c1c" stroke-width="1.4" marker-end="url(#svg1red)"/>
  <path d="M 698 345 L 714 345" stroke="#334155" stroke-width="1.6" marker-end="url(#svg1arr)"/>
  <rect x="718" y="302" width="82" height="82" rx="6" fill="#ffffff" stroke="#dc2626" stroke-width="1.5"/>
  <text x="759" y="328" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#991b1b">1 拍缓冲</text>
  <text x="759" y="344" text-anchor="middle" font-size="9" font-weight="bold" fill="#b91c1c">寄存器</text>
  <text x="759" y="362" text-anchor="middle" font-size="8" fill="#334155">16 槽排好序</text>
  <text x="759" y="375" text-anchor="middle" font-size="8" fill="#475569">送入加法树</text>
</svg>

> **名词小对照**：原论文把图中这 4 条“从主通路第 1/2/3/4 段中途直接拉出来送进 `4:1 MUX` 的分支线”称为 **动态抽头（`Level Tap`，“抽头”）**。以后再见到这个词，脑海里直接对应图 2 下半区那 4 根蓝色分叉导线即可，没有多造任何额外电路。

顺带把图 2 最右边那两块辅助控制也看懂：
- **为什么要接一个“合法组宽检查”开关？** 合法的 `beta` 只有 `1, 2, 4, 8` 四种；万一上游错传了 `0` 或 `3` 这种不存在的组宽，`4:1 MUX` 不知道选哪一路，这个开关就当场拒绝握手接收，防止错数流进后面电路。
- **最后那个“1 拍缓冲寄存器”是干嘛的？** 从左到右一气走完 4 段，最多会连续穿过 `10` 轮纯导线 `CMP` 比较器；路太长会导致信号跑不快（主频降不下来），而且万一下游加法树暂停（反压），没有寄存器兜住就全乱了。因此出口必须插 **1 拍缓冲寄存器**，先把排好的 16 个数稳稳存 1 拍再交给加法树。
- **为什么连 $\beta = 1$（同一通道弹出的 2 个元素本来已经排好升序）也不能省略第 1 段那 1 轮 8 颗比较器？**
  1. 有时某个通道这一拍可能只带 1 个有效元素（比如偶数 `槽 2k` 为空、有效元素落在奇数 `槽 2k+1`），第 1 段的一轮比较会把有效元素统一推到左边偶数格 `槽 2k`，把空槽甩到右边 `槽 2k+1`；
  2. 哪怕入口碰巧来了乱序测试向量，它也能当场把每 2 格排成升序，供第 2 段继续合并。

---

### 1.3 两个元素谁排前面？有效数据全放左边、空位放右边，再按 4 个字段先后比

上面图 1 里的 `CMP` 方块里写着“若 `b` 排在 `a` 前则交换”。那么面对携带了一堆信息的稀疏矩阵乘积，硬件到底按什么规则判断“谁排在左边（前面）”？

进入排序网前，每个槽位的数据都带着 3 样基本信息：
- **有效标志 `valid`**（`1` 表示这格真有数据，`0` 表示这是个空槽位）；
- **乘积内容**（包含 `task` 任务号、`row` 行号、`col` 列号、`value` 数值、`last` 行尾标记）；
- **初始槽位号 `source`**（进排序网之前原本站在 `0..15` 的第几号输入格）。

每个 `CMP` 比较器只按下面**两步简单规矩**比大小：

#### 规则 1：只要一个是真数据、另一个是空槽，真数据无条件排在左边，空槽一律甩到最右边！
- 如果 `a` 有效（`a.valid = 1`）而 `b` 是空槽（`b.valid = 0`），**直接判 `a` 排在前面**，看都不用看 `b` 里装着什么数！
- **为什么要先看是否有效，不直接比行列号？** 因为硬件导线不像软件会“清空对象”，上一拍留下来的无效空槽 `b` 里往往残留着旧数值或全 0（`task=0, row=0, col=0`）。如果不先检查有效性，这个装着假 `col=0` 的空位就会跑到真实的 `col=5` 前面占位！强制“**有效一律放左边、空槽一律放右边**”后，所有真数据自然挤在左半边挨在一起，空槽全部整齐退到每一组的最右端（日志里常把这种效果简称为“空槽右沉”）。
- 如果 `a` 和 `b` 同为空槽（全是没用的占位符），谁在前都不影响有效元素。

#### 规则 2：如果 `a` 和 `b` 都是有效数据，就像查日期一样，从大到小依次比 4 个字段！
比较日期时会先比**年**，年一样再比**月**，月一样再比**日**；硬件比两个有效乘积也完全一样，严格按 **“任务号 `task` → 输出行号 `row` → 列号 `col` → 进门前原槽号 `source`”** 从高到低依次对比（只有前一项打平，才继续比下一项，这种分层依次比较的规矩在计算机里常被称为“字典序”）：

| 比较顺序 | 对比哪一项？ | 举例对比（左边 vs 右边，假设均有效） | 为什么这一项非比不可？ |
|---|---|---|---|
| **第 1 顺位（最优先）** | **`task`**（第几次矩阵计算任务） | `task=0` vs `task=1` $\to$ `task=0` 在前 | 把前后相邻两次不同任务的元素隔开，防止跨任务混在一起相加 |
| **第 2 顺位** | **`row`**（结果属于第几行） | `(t=0, r=0, c=9)` vs `(t=0, r=1, c=2)` $\to$ `row=0` 在前（**即便 `c=9 > 2`!**） | 同一组里同时有第 0 行和第 1 行数据时，先把同一行的所有元素聚成一块；否则若把 `row=1` 夹在两个 `row=0, col=5` 中间，后面的加法树就合并不到它们 |
| **第 3 顺位** | **`col`**（列号） | `(t=0, r=0, c=2)` vs `(t=0, r=0, c=5)` $\to$ `col=2` 在前 | 把算同一输出点 `(task, row, col)` 的所有乘积紧挨着排在一起，准备送进后面的加法树相加 |
| **第 4 顺位（破平局用）** | **`source`**（进门前站在 `0..15` 第几格） | 两个完全相同的 `(t=0, r=0, c=6)`，来自 `槽 0` 和 `槽 3` $\to$ `source=0` 在前 | 两重作用：**①** 确保同列平局时的顺序 100% 固定不乱跳（因为 16 路输入初始 `source` 是 `0..15`，绝不会重复）；**②** 计算机里的 BF16 浮点小数精度有限（只有 7 位小数尾数），相加顺序一变算出来就会差出误差！比如 `0.25 + 0.25 + 16.0`：按 `(0.25 + 0.25) + 16.0` 先算小再加大的得 **`16.5`**，而若先拿 `16.0 + 0.25` 算，小数点对齐舍入后就被吞成 `16.0`，再加一次 `0.25` 还是 **`16.0`**！因此必须靠固定不重复的 `source` 锁死谁在左、谁在右，硬件加出来的和才跟软件算出的理论值一模一样！ |

---

### 1.4 排完送去累加合并时，怎么防止跨组乱加、以及怎么防止行尾标记 `last` 丢掉

排整齐的 16 个槽位紧接着送入后面的 **4 层加法合并树**（由 `8 + 4 + 2 + 1 = 15` 颗 `Bf16Add` 组成的一棵相加二叉树，每颗 `Bf16Add` 算一次需等 3 拍出和）。这里只需先看懂**为什么加法树会留下空槽位**以及**两大安全防线**：

1. **为什么合并时会留下空槽位？（原地置空而不整体左移）**
   - 当树里某个节点决定把左半的 `(col=5, +2.0)` 与右半的 `(col=5, +4.5)` 相加时，硬件把算好的和 `+6.5` 写回到**右边的槽位**，同时只把**左边那个槽位的有效开关改成 `0`**（原地变成空槽位），其它槽位一动不动——这样省去了昂贵的整体左移硬件。
   - **副作用**：再往下一层加的时候，另一个留在大左边的 `col=5` 要想和右边写好的 `+6.5` 相加，**中间就会隔着刚才清零留下的那个空槽位**（第 2.4 节马上会手算给你看！）。
2. **安全防线一：不许跨过 $\beta$ 分组线乱合并（组边界开关）**
   - 设想 $\beta = 2$（每 4 槽自成一组）：`组 0`（槽 `0..3`）在算第 0 行，`组 1`（槽 `4..7`）在算第 1 行。到了加法树第 2 层（一个节点同时看着 `[0..7]` 8 个槽位），左手拿着 `槽 3`，右手拿着 `槽 4`。即使这两个恰好列号相似，也**绝对不准跨组界合并**！第 2.3 节会用一张一目了然的表讲清哪几层开、哪几层关。
3. **安全防线二：出口必须把行尾标记 `last` 重新标在真正的最后一个元素上**
   - 为什么会跑偏？因为这 16 个槽位来自 **8 条不同的通道**：同一拍里可能出现“通道 0 拿着更大的 `col = 15 (last = false)`，而通道 2 拿着排在更后面弹出的小列号 `col = 11 (last = true)`”——经过按列号重新排序之后，`col = 11 (last = true)` 被挪到了 `col = 15 (last = false)` **前面**！如果不做处理，下游写回模块看到 `col = 11` 上写着 `last = true` 就提前收工了，把真正压轴的 `col = 15` 直接漏掉！
   - 所以在加法树最出口处，硬件会对同组内同一 `(row, task)` 做一次检查：只要这行里**有任何一个还活着的元素曾经带过 `last = true`**，就把旧槽上的 `last` 擦掉，**统一只标在同组同行排在最末尾的那个有效元素上**！

---

## 第 2 步：不写代码，拿真实数字从零算通“怎么排整齐”和“怎么隔空合并”

### 2.1 左右两半都已经各自排好序时，为什么第 1 轮必须“一头一尾对称配对”

> **先认清你现在站在整张图（图 2）的哪一步**：
> 前面第 1 步讲完 4 段流水线怎么选出口以及比大小规矩。从这里开始，我们拿放大镜走进 **第 3 个盒子（`Level 2`，共 8 根导线 `槽 0..7`）** 里面——此时前一段（`Level 1`）已经把左半 `槽 0..3` 和右半 `槽 4..7` **各自从小到大排好了**，现在唯一要解决的问题就是：**怎么只用 3 轮比较器，把“两半各自有序”合并成“整组 8 个全有序”？**

先不背任何代码公式，直接看下面 **图 3A** 对比“直觉上对上比”和“一头一尾交叉比”到底差在哪里（全节统一拿左半 **`[1, 8, 9, 10]`** + 右半 **`[2, 3, 4, 11]`** 来算）：

<svg viewBox="0 0 820 392" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="svg21arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#64748b"/>
    </marker>
    <marker id="svg21arrO" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#ea580c"/>
    </marker>
  </defs>
  <text x="410" y="20" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 3A · 先看清“我在哪一步”，再对比两种第 1 轮配对连线法</text>

  <!-- 顶部位置定位条 -->
  <rect x="12" y="30" width="796" height="54" rx="6" fill="#f1f5f9" stroke="#94a3b8" stroke-width="1.2"/>
  <text x="24" y="46" font-size="9" font-weight="bold" fill="#334155">你在图 2 中的当前位置（第 2.1 节专讲绿色加粗这 1 块内部连线）：</text>
  <rect x="24" y="53" width="150" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="99" y="69" text-anchor="middle" font-size="8.5" fill="#64748b">第1段 Level 0 (2有序 · 已完成)</text>
  <path d="M 176 65 L 194 65" stroke="#64748b" stroke-width="1.4" marker-end="url(#svg21arr)"/>
  <rect x="197" y="53" width="150" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="272" y="69" text-anchor="middle" font-size="8.5" fill="#64748b">第2段 Level 1 (4有序 · 已完成)</text>
  <path d="M 349 65 L 367 65" stroke="#ea580c" stroke-width="1.8" marker-end="url(#svg21arrO)"/>
  <rect x="370" y="51" width="252" height="28" rx="5" fill="#fff7ed" stroke="#ea580c" stroke-width="2"/>
  <text x="496" y="69" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#9a3412">👉 第3段 Level 2（这里！2个4有序 → 8有序）</text>
  <path d="M 624 65 L 642 65" stroke="#64748b" stroke-width="1.4" marker-end="url(#svg21arr)"/>
  <rect x="645" y="53" width="150" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="720" y="69" text-anchor="middle" font-size="8.5" fill="#64748b">第4段 Level 3 (16有序 · 同理)</text>

  <!-- 左栏：错误连法 -->
  <rect x="12" y="94" width="390" height="288" rx="6" fill="#fef2f2" stroke="#dc2626" stroke-width="1.4"/>
  <text x="207" y="114" text-anchor="middle" font-size="10.2" font-weight="bold" fill="#991b1b">❌ 直觉错法：上对上硬比 (0↔4, 1↔5, 2↔6, 3↔7)</text>
  <!-- 8 根横线 y = 140..215, 243..318 -->
  <g stroke="#cbd5e1" stroke-width="1.4">
    <line x1="68" y1="140" x2="262" y2="140"/><line x1="68" y1="165" x2="262" y2="165"/>
    <line x1="68" y1="190" x2="262" y2="190"/><line x1="68" y1="215" x2="262" y2="215"/>
    <line x1="68" y1="243" x2="262" y2="243"/><line x1="68" y1="268" x2="262" y2="268"/>
    <line x1="68" y1="293" x2="262" y2="293"/><line x1="68" y1="318" x2="262" y2="318"/>
  </g>
  <!-- 左边输入标签 -->
  <g font-size="9" font-weight="bold">
    <text x="22" y="143" fill="#1d4ed8">槽0: 1</text><text x="22" y="168" fill="#1d4ed8">槽1: 8</text>
    <text x="22" y="193" fill="#1d4ed8">槽2: 9</text><text x="22" y="218" fill="#1d4ed8">槽3: 10</text>
    <text x="22" y="246" fill="#15803d">槽4: 2</text><text x="22" y="271" fill="#15803d">槽5: 3</text>
    <text x="22" y="296" fill="#15803d">槽6: 4</text><text x="22" y="321" fill="#15803d">槽7: 11</text>
  </g>
  <!-- 4 根错误配对线 -->
  <g stroke="#dc2626" stroke-width="2">
    <line x1="100" y1="140" x2="100" y2="243"/><line x1="136" y1="165" x2="136" y2="268"/>
    <line x1="172" y1="190" x2="172" y2="293"/><line x1="208" y1="215" x2="208" y2="318"/>
  </g>
  <g fill="#dc2626">
    <circle cx="100" cy="140" r="3.8"/><circle cx="100" cy="243" r="3.8"/>
    <circle cx="136" cy="165" r="3.8"/><circle cx="136" cy="268" r="3.8"/>
    <circle cx="172" cy="190" r="3.8"/><circle cx="172" cy="293" r="3.8"/>
    <circle cx="208" cy="215" r="3.8"/><circle cx="208" cy="318" r="3.8"/>
  </g>
  <!-- 左半与右半结果框 -->
  <g font-size="9.5" font-weight="bold" text-anchor="middle">
    <rect x="242" y="130" width="28" height="19" rx="3" fill="#fff"/><text x="256" y="143" fill="#0f172a">1</text>
    <rect x="242" y="155" width="28" height="19" rx="3" fill="#fff"/><text x="256" y="168" fill="#0f172a">3</text>
    <rect x="242" y="180" width="28" height="19" rx="3" fill="#fff"/><text x="256" y="193" fill="#0f172a">4</text>
    <rect x="242" y="205" width="28" height="19" rx="3" fill="#fee2e2" stroke="#dc2626" stroke-width="1.5"/><text x="256" y="218" fill="#b91c1c">10</text>
    <rect x="242" y="233" width="28" height="19" rx="3" fill="#fee2e2" stroke="#dc2626" stroke-width="1.5"/><text x="256" y="246" fill="#b91c1c">2</text>
    <rect x="242" y="258" width="28" height="19" rx="3" fill="#fff"/><text x="256" y="271" fill="#0f172a">8</text>
    <rect x="242" y="283" width="28" height="19" rx="3" fill="#fff"/><text x="256" y="296" fill="#0f172a">9</text>
    <rect x="242" y="308" width="28" height="19" rx="3" fill="#fff"/><text x="256" y="321" fill="#0f172a">11</text>
  </g>
  <line x1="70" y1="229" x2="394" y2="229" stroke="#dc2626" stroke-width="1.6" stroke-dasharray="5,3"/>
  <rect x="278" y="220" width="114" height="17" rx="8" fill="#ffffff" stroke="#dc2626"/>
  <text x="335" y="232" text-anchor="middle" font-size="8" font-weight="bold" fill="#dc2626">后续跨不过的死墙!</text>
  <text x="336" y="164" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#991b1b">左半 [1, 3, 4, 10]</text>
  <text x="336" y="182" text-anchor="middle" font-size="8.2" fill="#b91c1c">10 比对面的 2 更大</text>
  <text x="336" y="198" text-anchor="middle" font-size="8.2" fill="#475569">第2/3轮只换上半区</text>
  <text x="336" y="268" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#991b1b">右半 [2, 8, 9, 11]</text>
  <text x="336" y="286" text-anchor="middle" font-size="8.2" fill="#b91c1c">2 留在下半出不去</text>
  <text x="336" y="302" text-anchor="middle" font-size="8.2" fill="#475569">第2/3轮只换下半区</text>
  <text x="207" y="362" text-anchor="middle" font-size="9" font-weight="bold" fill="#991b1b">10 和 2 永不再碰面 → 最终排错成 [1,3,4,10 | 2,8,9,11]!</text>

  <!-- 右栏：正确连法 -->
  <rect x="418" y="94" width="390" height="288" rx="6" fill="#f0fdf4" stroke="#16a34a" stroke-width="1.4"/>
  <text x="613" y="114" text-anchor="middle" font-size="10.2" font-weight="bold" fill="#166534">✅ 正确连法：一头一尾交叉比 (0↔7, 1↔6, 2↔5, 3↔4)</text>
  <g stroke="#cbd5e1" stroke-width="1.4">
    <line x1="474" y1="140" x2="668" y2="140"/><line x1="474" y1="165" x2="668" y2="165"/>
    <line x1="474" y1="190" x2="668" y2="190"/><line x1="474" y1="215" x2="668" y2="215"/>
    <line x1="474" y1="243" x2="668" y2="243"/><line x1="474" y1="268" x2="668" y2="268"/>
    <line x1="474" y1="293" x2="668" y2="293"/><line x1="474" y1="318" x2="668" y2="318"/>
  </g>
  <g font-size="9" font-weight="bold">
    <text x="428" y="143" fill="#1d4ed8">槽0: 1</text><text x="428" y="168" fill="#1d4ed8">槽1: 8</text>
    <text x="428" y="193" fill="#1d4ed8">槽2: 9</text><text x="428" y="218" fill="#1d4ed8">槽3: 10</text>
    <text x="428" y="246" fill="#15803d">槽4: 2</text><text x="428" y="271" fill="#15803d">槽5: 3</text>
    <text x="428" y="296" fill="#15803d">槽6: 4</text><text x="428" y="321" fill="#15803d">槽7: 11</text>
  </g>
  <!-- 4 根首尾对称连线 -->
  <g stroke="#ea580c" stroke-width="2">
    <line x1="504" y1="140" x2="504" y2="318"/><line x1="538" y1="165" x2="538" y2="293"/>
    <line x1="572" y1="190" x2="572" y2="268"/><line x1="606" y1="215" x2="606" y2="243"/>
  </g>
  <g fill="#ea580c">
    <circle cx="504" cy="140" r="3.8"/><circle cx="504" cy="318" r="3.8"/>
    <circle cx="538" cy="165" r="3.8"/><circle cx="538" cy="293" r="3.8"/>
    <circle cx="572" cy="190" r="3.8"/><circle cx="572" cy="268" r="3.8"/>
    <circle cx="606" cy="215" r="3.8"/><circle cx="606" cy="243" r="3.8"/>
  </g>
  <g font-size="9.5" font-weight="bold" text-anchor="middle">
    <rect x="646" y="130" width="28" height="19" rx="3" fill="#eff6ff" stroke="#3b82f6"/><text x="660" y="143" fill="#1e40af">1</text>
    <rect x="646" y="155" width="28" height="19" rx="3" fill="#eff6ff" stroke="#3b82f6"/><text x="660" y="168" fill="#1e40af">4</text>
    <rect x="646" y="180" width="28" height="19" rx="3" fill="#eff6ff" stroke="#3b82f6"/><text x="660" y="193" fill="#1e40af">3</text>
    <rect x="646" y="205" width="28" height="19" rx="3" fill="#eff6ff" stroke="#3b82f6"/><text x="660" y="218" fill="#1e40af">2</text>
    <rect x="646" y="233" width="28" height="19" rx="3" fill="#dcfce7" stroke="#16a34a"/><text x="660" y="246" fill="#166534">11</text>
    <rect x="646" y="258" width="28" height="19" rx="3" fill="#dcfce7" stroke="#16a34a"/><text x="660" y="271" fill="#166534">8</text>
    <rect x="646" y="283" width="28" height="19" rx="3" fill="#dcfce7" stroke="#16a34a"/><text x="660" y="296" fill="#166534">9</text>
    <rect x="646" y="308" width="28" height="19" rx="3" fill="#dcfce7" stroke="#16a34a"/><text x="660" y="321" fill="#166534">10</text>
  </g>
  <line x1="476" y1="229" x2="800" y2="229" stroke="#16a34a" stroke-width="1.6" stroke-dasharray="5,3"/>
  <rect x="684" y="220" width="114" height="17" rx="8" fill="#ffffff" stroke="#16a34a"/>
  <text x="741" y="232" text-anchor="middle" font-size="8" font-weight="bold" fill="#166534">小数全上 · 大数全下!</text>
  <text x="740" y="164" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#1e40af">左半 [1, 4, 3, 2]</text>
  <text x="740" y="182" text-anchor="middle" font-size="8.2" fill="#1d4ed8">全部 ≤ 4（1→4→3→2</text>
  <text x="740" y="198" text-anchor="middle" font-size="8.2" fill="#1d4ed8">先升后降，1座山峰）</text>
  <text x="740" y="268" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#166534">右半 [11, 8, 9, 10]</text>
  <text x="740" y="286" text-anchor="middle" font-size="8.2" fill="#15803d">全部 ≥ 8（11→8→9→10</text>
  <text x="740" y="302" text-anchor="middle" font-size="8.2" fill="#15803d">先降后升，1个山谷）</text>
  <text x="613" y="362" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">第 1 轮一招分家! 上半≤4、下半≥8 → 各自内部再比2轮全排好!</text>
</svg>

看着 **图 3A** 就能彻底明白：
- 左边错法里，`槽 3`（左半最大的 `10`）碰到 `槽 7`（右半更大的 `11`），结果 `10` 没被赶下去、`2` 也留在了下面；一旦越过第 1 轮，后续两轮只会在上半 `0..3` 和下半 `4..7` **各自关起门来比**，`10` 和 `2` 隔着中间那堵墙永远见不到面。
- 右边正确做法则像拉上拉链：让左半最大的 `10` 去撞右半最小的 `2`，把 `8` 去撞 `4`，`9` 去撞 `3`——大的全顺着橘线掉去下半区，小的全顺着橘线提回上半区！结果第 1 轮刚走完：
  - 上半变成 **`[1, 4, 3, 2]`**（先从 `1` 升到 `4`，再一路降回 `2`，**最多只拐 1 个弯的山峰**）；
  - 下半变成 **`[11, 8, 9, 10]`**（先从 `11` 降到 `8`，再一路升回 `10`，**最多只拐 1 个弯的山谷**）；
  - **算法书把这种“先升后降 或 先降后升、最多只拐 1 次弯的数列”叫做双调序列（Bitonic Sequence）**——模块之所以叫 `BitonicNetwork`，名字正是从这儿来的！

接下来看 **同一组数字 `[1, 8, 9, 10] + [2, 3, 4, 11]`** 顺着画完后面两轮比较器，是怎么收敛成 `[1, 2, 3, 4, 8, 9, 10, 11]` 的（**图 3B**）：

<svg viewBox="0 0 820 330" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <text x="410" y="20" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 3B · 接着往下走！同一组 [1,8,9,10] + [2,3,4,11] 走完 3 轮变成完整 8 有序</text>
  <rect x="12" y="34" width="136" height="128" rx="5" fill="#eff6ff" stroke="#93c5fd" stroke-width="1.2"/>
  <text x="80" y="47" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#1e40af">左半已升序 [1, 8, 9, 10]</text>
  <rect x="12" y="168" width="136" height="128" rx="5" fill="#ecfdf5" stroke="#86efac" stroke-width="1.2"/>
  <text x="80" y="291" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#166534">右半已升序 [2, 3, 4, 11]</text>
  <g font-size="10" fill="#1e293b">
    <text x="20" y="68">槽 0: <tspan font-weight="bold" fill="#1d4ed8">1</tspan></text>
    <text x="20" y="97">槽 1: <tspan font-weight="bold" fill="#1d4ed8">8</tspan></text>
    <text x="20" y="126">槽 2: <tspan font-weight="bold" fill="#1d4ed8">9</tspan></text>
    <text x="20" y="155">槽 3: <tspan font-weight="bold" fill="#1d4ed8">10</tspan></text>
    <text x="20" y="187">槽 4: <tspan font-weight="bold" fill="#15803d">2</tspan></text>
    <text x="20" y="216">槽 5: <tspan font-weight="bold" fill="#15803d">3</tspan></text>
    <text x="20" y="245">槽 6: <tspan font-weight="bold" fill="#15803d">4</tspan></text>
    <text x="20" y="274">槽 7: <tspan font-weight="bold" fill="#15803d">11</tspan></text>
  </g>
  <g stroke="#94a3b8" stroke-width="1.4">
    <line x1="92" y1="64" x2="704" y2="64"/><line x1="92" y1="93" x2="704" y2="93"/>
    <line x1="92" y1="122" x2="704" y2="122"/><line x1="92" y1="151" x2="704" y2="151"/>
    <line x1="92" y1="183" x2="704" y2="183"/><line x1="92" y1="212" x2="704" y2="212"/>
    <line x1="92" y1="241" x2="704" y2="241"/><line x1="92" y1="270" x2="704" y2="270"/>
  </g>
  <rect x="174" y="33" width="170" height="18" rx="4" fill="#fff7ed" stroke="#fdba74"/>
  <text x="259" y="46" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#9a3412">第 1 轮：首尾交叉 (0↔7, 1↔6...)</text>
  <line x1="196" y1="64" x2="196" y2="270" stroke="#ea580c" stroke-width="1.8"/>
  <circle cx="196" cy="64" r="4" fill="#ea580c"/><circle cx="196" cy="270" r="4" fill="#ea580c"/>
  <line x1="236" y1="93" x2="236" y2="241" stroke="#ea580c" stroke-width="1.8"/>
  <circle cx="236" cy="93" r="4" fill="#ea580c"/><circle cx="236" cy="241" r="4" fill="#ea580c"/>
  <line x1="276" y1="122" x2="276" y2="212" stroke="#ea580c" stroke-width="1.8"/>
  <circle cx="276" cy="122" r="4" fill="#ea580c"/><circle cx="276" cy="212" r="4" fill="#ea580c"/>
  <line x1="316" y1="151" x2="316" y2="183" stroke="#ea580c" stroke-width="1.8"/>
  <circle cx="316" cy="151" r="4" fill="#ea580c"/><circle cx="316" cy="183" r="4" fill="#ea580c"/>
  <g font-size="9.5" font-weight="bold" fill="#9a3412" text-anchor="middle">
    <rect x="348" y="54" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="67">1</text>
    <rect x="348" y="83" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="96">4</text>
    <rect x="348" y="112" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="125">3</text>
    <rect x="348" y="141" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="154">2</text>
    <rect x="348" y="173" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="186">11</text>
    <rect x="348" y="202" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="215">8</text>
    <rect x="348" y="231" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="244">9</text>
    <rect x="348" y="260" width="24" height="18" rx="3" fill="#fff7ed"/><text x="360" y="273">10</text>
  </g>
  <text x="360" y="299" text-anchor="middle" font-size="8.4" fill="#9a3412">左≤4 且 右≥8 已彻底分边</text>
  <rect x="394" y="33" width="140" height="18" rx="4" fill="#eff6ff" stroke="#93c5fd"/>
  <text x="464" y="46" text-anchor="middle" font-size="9" font-weight="bold" fill="#1e3a8a">第 2 轮：各半对半 (0↔2, 1↔3...)</text>
  <line x1="436" y1="64" x2="436" y2="122" stroke="#2563eb" stroke-width="1.8"/>
  <circle cx="436" cy="64" r="4" fill="#2563eb"/><circle cx="436" cy="122" r="4" fill="#2563eb"/>
  <line x1="436" y1="183" x2="436" y2="241" stroke="#2563eb" stroke-width="1.8"/>
  <circle cx="436" cy="183" r="4" fill="#2563eb"/><circle cx="436" cy="241" r="4" fill="#2563eb"/>
  <line x1="486" y1="93" x2="486" y2="151" stroke="#2563eb" stroke-width="1.8"/>
  <circle cx="486" cy="93" r="4" fill="#2563eb"/><circle cx="486" cy="151" r="4" fill="#2563eb"/>
  <line x1="486" y1="212" x2="486" y2="270" stroke="#2563eb" stroke-width="1.8"/>
  <circle cx="486" cy="212" r="4" fill="#2563eb"/><circle cx="486" cy="270" r="4" fill="#2563eb"/>
  <g font-size="9.5" font-weight="bold" fill="#1d4ed8" text-anchor="middle">
    <rect x="524" y="54" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="67">1</text>
    <rect x="524" y="83" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="96">2</text>
    <rect x="524" y="112" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="125">3</text>
    <rect x="524" y="141" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="154">4</text>
    <rect x="524" y="173" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="186">9</text>
    <rect x="524" y="202" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="215">8</text>
    <rect x="524" y="231" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="244">11</text>
    <rect x="524" y="260" width="24" height="18" rx="3" fill="#eff6ff"/><text x="536" y="273">10</text>
  </g>
  <rect x="568" y="33" width="124" height="18" rx="4" fill="#f3e8ff" stroke="#d8b4fe"/>
  <text x="630" y="46" text-anchor="middle" font-size="9" font-weight="bold" fill="#6b21a8">第 3 轮：相邻 (0↔1, 2↔3...)</text>
  <g stroke="#7e22ce" stroke-width="1.8">
    <line x1="629" y1="64" x2="629" y2="93"/><line x1="629" y1="122" x2="629" y2="151"/>
    <line x1="629" y1="183" x2="629" y2="212"/><line x1="629" y1="241" x2="629" y2="270"/>
  </g>
  <g fill="#7e22ce">
    <circle cx="629" cy="64" r="4"/><circle cx="629" cy="93" r="4"/>
    <circle cx="629" cy="122" r="4"/><circle cx="629" cy="151" r="4"/>
    <circle cx="629" cy="183" r="4"/><circle cx="629" cy="212" r="4"/>
    <circle cx="629" cy="241" r="4"/><circle cx="629" cy="270" r="4"/>
  </g>
  <rect x="706" y="34" width="102" height="262" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="757" y="47" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#166534">完整 8 槽升序输出</text>
  <g font-size="10.2" font-weight="bold" fill="#15803d" text-anchor="middle">
    <text x="757" y="68">槽 0 → 1</text><text x="757" y="97">槽 1 → 2</text>
    <text x="757" y="126">槽 2 → 3</text><text x="757" y="155">槽 3 → 4</text>
    <text x="757" y="187">槽 4 → 8</text><text x="757" y="216">槽 5 → 9</text>
    <text x="757" y="245">槽 6 → 10</text><text x="757" y="274">槽 7 → 11</text>
  </g>
  <text x="410" y="320" text-anchor="middle" font-size="8.5" fill="#475569">注：每根竖向连线配上下两个圆点 = 1 颗图 1 中的 CMP 比较交换器（小者放上方低槽位，大者放下方高槽位）</text>
</svg>

看清规律了吧！任意两段“已经排好序的序列”想合并成一整段：
1. **第 1 轮先一头一尾交叉比**（`0↔尾`、`1↔次尾`……）：一次把小的全部赶进上半区、大的全部沉入下半区；
2. **后面只剩上下半各自内部对半折半微调**（先隔半比、再相邻比）：全靠纯导线与 `CMP` 一拍直接排齐（8 根线只需 `3` 轮、`16` 根线同理只需 `4` 轮）！

---

### 2.2 推演表一：先手算 4 个数两两合并，再对照 16 个数在 4 个分叉口的输出

先看 **第 2 段（`beta = 2`，每组 4 个槽位）** 怎么把两对小序列合并成 4 个有序：`PQueue 0`（槽 `0, 1`）弹出 `[col=10, col=20]`，`PQueue 1`（槽 `2, 3`）弹出 `[col=3, col=7]`（均有效且同 `task` 同 `row`）。走完第 2 段的 2 轮比较：

| 当前进度 | 配对比较交换了哪几对？（小者去低槽位） | 槽 0 `(col, src)` | 槽 1 `(col, src)` | 槽 2 `(col, src)` | 槽 3 `(col, src)` |
|---|---|---|---|---|---|
| **进第 2 段初态** | 第 1 段已排好 `[0..1]` 和 `[2..3]` 各自内部 | `(10, src=0)` | `(20, src=1)` | `(3, src=2)` | `(7, src=3)` |
| **第 1 轮：首尾交叉** | `(0↔3)`: `7 < 10` 交换；`(1↔2)`: `3 < 20` 交换 | **`(7, src=3)`** | **`(3, src=2)`** | **`(20, src=1)`** | **`(10, src=0)`** |
| **第 2 轮：相邻两两比** | `(0↔1)`: `3 < 7` 交换；`(2↔3)`: `10 < 20` 交换 | **`(3, src=2)`** | **`(7, src=3)`** | **`(10, src=0)`** | **`(20, src=1)`** |

经过这两步连线，在第 2 段分叉口拿走输出就是 **`[3, 7, 10, 20]`**（原来源槽号记录为 `(2, 3, 0, 1)`）。

现在把视野放大到 **16 个槽位完整走过 4 段串联网络**，亲眼看看在 4 个不同出口各自能截出什么结果（这里故意把槽 `10` 和槽 `12` 设为没有数据的无效空槽 **`_`**）：

- **16 槽原始输入（列号）**：`[9, 3 | 5, 1 | 8, 8 | 2, 7 | 12, 4 | _, 0 | _, 2 | 10, 1]`（竖线 `|` 隔出每 2 槽小组）

| 选择哪段分叉出口（对应 `beta`） | 分几组 + 该段多跑哪几轮比较 | 全 16 槽最终输出结果（`_` 表示空槽全被甩到该组最右边，括号内为防平局的原槽号 `source`） |
|---|---|---|
| **第 1 段出口**<br>（`beta = 1`，2 槽/组） | `8` 组 × 2 槽<br>跑 1 轮：两两相邻比 (`0↔1`) | `[3, 9 \| 1, 5 \| 8(s4), 8(s5) \| 2, 7 \| 4, 12 \| 0, _ \| 2, _ \| 1, 10]`<br>注意看槽 `10..11` 和 `12..13`：原本靠左的空槽 `_` 全被甩到每一组的右侧，`0` 和 `2` 挤到左边！ |
| **第 2 段出口**<br>（`beta = 2`，4 槽/组） | `4` 组 × 4 槽<br>接着多跑 2 轮：4 槽首尾交叉 → 相邻 | **`[1, 3, 5, 9 \| 2, 7, 8(s4), 8(s5) \| 0, 4, 12, _ \| 1, 2, 10, _]`**<br>组 2 的空槽甩到槽 `11`，组 3 的空槽甩到槽 `15`；4 个小组完全各自独立！ |
| **第 3 段出口**<br>（`beta = 4`，8 槽/组） | `2` 组 × 8 槽<br>接着多跑 3 轮：8 槽首尾交叉 → 对半 → 相邻 | **`[1, 2, 3, 5, 7, 8(s4), 8(s5), 9 \| 0, 1, 2, 4, 10, 12, _, _]`**<br>右半组的 2 个空槽全部聚到组末 `[14, 15]`，6 个真数据紧密挨在一起！ |
| **第 4 段出口**<br>（`beta = 8`，16 槽全组） | `1` 组 × 16 槽<br>接着多跑 4 轮：16 槽首尾交叉 → 跨 4 → 对半 → 相邻 | **`[0, 1(s3), 1(s15), 2(s6), 2(s13), 3, 4, 5, 7, 8(s4), 8(s5), 9, 10, 12, _, _]`**<br>全部排成升序，而且同列号 `1(s3)` 排在 `1(s15)` 前、`2(s6)` 排在 `2(s13)` 前！ |

---

### 2.3 加法合并树怎样跳过已被清空的格子、守住组边界，以及流水线反压时怎样对齐

排好序的 16 个槽位随即走进 **4 层 BF16 加法合并树**（从上到下共 `8 + 4 + 2 + 1 = 15` 颗 `Bf16Add(3)` 加法器）。先看懂这棵树的 4 个设计关键：

- **4 层节点怎么分配（共 15 颗 3 拍加法器）**：
  - `Level 0`（每颗加法器管 **2 槽**）：`8` 颗加法器，分管 `[0..1], [2..3], ..., [14..15]`；
  - `Level 1`（每颗管 **4 槽**）：`4` 颗加法器，分管 `[0..3], [4..7], [8..11], [12..15]`；
  - `Level 2`（每颗管 **8 槽**）：`2` 颗加法器，分管 `[0..7], [8..15]`；
  - `Level 3`（每颗管 **16 槽**）：`1` 颗加法器，总管全局 `[0..15]`。
- **为什么每个节点只需要找“左半最靠右的有效格”和“右半最靠左的有效格”？**
  因为前面排序网已经把相同的 `(task, row, col)` **全挤成连续紧邻的一段**，空槽全在组末。假如某个节点跨着左半和右半之间还有相同列号要继续相加，它们唯一能见面的地方，就是**左半里站在最右边的那个有效数据**和**右半里站在最左边的那个有效数据**！就算前一层合并把中间某个格子置成了空槽（`mask = 0`），硬件只要“在左半从左往右找最后一个有效格、在右半从右往左找最靠左的有效格”，立刻就能跳过被清零的中间空槽抓到它们！
- **加完放哪里？**
  把加法器算出的和写进 **右半代表格**，并把 **左半代表格的有效开关清零**（原地标成空槽），其余槽位丝毫不动！
- **为什么每层旁边还要并联一条“3 拍旁路缓冲线”？**
  因为你在 `Lab 01` 写好的 `Bf16Add(3)` 算一次加法**需要等 3 个时钟周期才会吐出和**，而且它只吞吐两个 16 位数字，并不管其余 `row / col / task / beta` 和其它没参加加法的槽位！假如不把这批剩余数据也放进一条**同样耗 3 拍的缓冲线**里并排往前推，它们就会直接超前跑到出口，和 3 拍后才算完的加法结果彻底张冠李戴！把两条路都做成恰好 **3 拍**，第 3 拍到达出口时刚好拼回同一批数据！

<svg viewBox="0 0 820 388" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="svg3arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="svg3red" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#dc2626"/>
    </marker>
  </defs>
  <text x="410" y="19" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 4 · 4 层 15 颗 Bf16Add(3) 加法合并树级联流程与单节点内部结构</text>
  <!-- 宏观 4 层串联 -->
  <rect x="12" y="32" width="144" height="122" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="84" y="50" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#1e3a8a">Level 0 (管 2 槽)</text>
  <text x="84" y="66" text-anchor="middle" font-size="9" fill="#1d4ed8">8 节点 · 8 × Bf16Add(3)</text>
  <rect x="24" y="75" width="120" height="22" rx="3" fill="#fef2f2" stroke="#fca5a5"/>
  <text x="84" y="89" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#991b1b">算术: 8 × Bf16Add (3拍)</text>
  <rect x="24" y="102" width="120" height="22" rx="3" fill="#ecfdf5" stroke="#86efac"/>
  <text x="84" y="116" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#166534">旁路缓冲线: 3 拍对齐</text>
  <text x="84" y="142" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#9a3412">放行条件: beta &gt;= 1</text>
  <path d="M 156 93 L 178 93" stroke="#334155" stroke-width="1.6" marker-end="url(#svg3arr)"/>
  <rect x="182" y="32" width="144" height="122" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="254" y="50" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#1e3a8a">Level 1 (管 4 槽)</text>
  <text x="254" y="66" text-anchor="middle" font-size="9" fill="#1d4ed8">4 节点 · 4 × Bf16Add(3)</text>
  <rect x="194" y="75" width="120" height="22" rx="3" fill="#fef2f2" stroke="#fca5a5"/>
  <text x="254" y="89" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#991b1b">算术: 4 × Bf16Add (3拍)</text>
  <rect x="194" y="102" width="120" height="22" rx="3" fill="#ecfdf5" stroke="#86efac"/>
  <text x="254" y="116" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#166534">旁路缓冲线: 3 拍对齐</text>
  <text x="254" y="142" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#9a3412">放行条件: beta &gt;= 2</text>
  <path d="M 326 93 L 348 93" stroke="#334155" stroke-width="1.6" marker-end="url(#svg3arr)"/>
  <rect x="352" y="32" width="144" height="122" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="424" y="50" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#1e3a8a">Level 2 (管 8 槽)</text>
  <text x="424" y="66" text-anchor="middle" font-size="9" fill="#1d4ed8">2 节点 · 2 × Bf16Add(3)</text>
  <rect x="364" y="75" width="120" height="22" rx="3" fill="#fef2f2" stroke="#fca5a5"/>
  <text x="424" y="89" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#991b1b">算术: 2 × Bf16Add (3拍)</text>
  <rect x="364" y="102" width="120" height="22" rx="3" fill="#ecfdf5" stroke="#86efac"/>
  <text x="424" y="116" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#166534">旁路缓冲线: 3 拍对齐</text>
  <text x="424" y="142" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#9a3412">放行条件: beta &gt;= 4</text>
  <path d="M 496 93 L 518 93" stroke="#334155" stroke-width="1.6" marker-end="url(#svg3arr)"/>
  <rect x="522" y="32" width="144" height="122" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="594" y="50" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#1e3a8a">Level 3 (管 16 槽)</text>
  <text x="594" y="66" text-anchor="middle" font-size="9" fill="#1d4ed8">1 节点 · 1 × Bf16Add(3)</text>
  <rect x="534" y="75" width="120" height="22" rx="3" fill="#fef2f2" stroke="#fca5a5"/>
  <text x="594" y="89" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#991b1b">算术: 1 × Bf16Add (3拍)</text>
  <rect x="534" y="102" width="120" height="22" rx="3" fill="#ecfdf5" stroke="#86efac"/>
  <text x="594" y="116" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#166534">旁路缓冲线: 3 拍对齐</text>
  <text x="594" y="142" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#9a3412">放行条件: beta &gt;= 8</text>
  <path d="M 666 93 L 688 93" stroke="#334155" stroke-width="1.6" marker-end="url(#svg3arr)"/>
  <rect x="692" y="42" width="116" height="102" rx="6" fill="#fff7ed" stroke="#ea580c" stroke-width="1.6"/>
  <text x="750" y="68" text-anchor="middle" font-size="10" font-weight="bold" fill="#9a3412">重标行尾 last</text>
  <text x="750" y="86" text-anchor="middle" font-size="8.4" fill="#c2410c">组内有 last 且是</text>
  <text x="750" y="100" text-anchor="middle" font-size="8.4" fill="#c2410c">同行最末有效槽</text>
  <text x="750" y="122" text-anchor="middle" font-size="9" font-weight="bold" fill="#0f172a">→ 最终 16 槽输出</text>
  <text x="750" y="135" text-anchor="middle" font-size="8" fill="#475569">4层耗时 4×3 = 12 拍</text>
  <!-- 放大虚线框连接 -->
  <line x1="254" y1="154" x2="254" y2="174" stroke="#64748b" stroke-width="1.2" stroke-dasharray="4,2"/>
  <rect x="12" y="176" width="796" height="202" rx="6" fill="#ffffff" stroke="#64748b" stroke-width="1.4" stroke-dasharray="5,3"/>
  <text x="410" y="194" text-anchor="middle" font-size="10.5" font-weight="bold" fill="#0f172a">放大看 1 颗节点内部：怎样跳过空槽抓左/右代表格，并与 3 拍缓冲线对齐</text>
  <!-- 左区 -->
  <rect x="24" y="206" width="224" height="72" rx="5" fill="#f1f5f9" stroke="#64748b"/>
  <text x="136" y="222" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#1e3a8a">节点管辖的左半区</text>
  <text x="136" y="238" text-anchor="middle" font-size="8.8" fill="#334155">从左向右扫 → 留下最靠右的有效格</text>
  <text x="136" y="255" text-anchor="middle" font-size="9" font-weight="bold" fill="#dc2626">左半代表格（例：跳过左空槽拿 槽 1）</text>
  <text x="136" y="270" text-anchor="middle" font-size="8.2" fill="#475569">同时确认左半至少有 1 项有效</text>
  <rect x="24" y="290" width="224" height="76" rx="5" fill="#f1f5f9" stroke="#64748b"/>
  <text x="136" y="306" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#166534">节点管辖的右半区</text>
  <text x="136" y="322" text-anchor="middle" font-size="8.8" fill="#334155">从右向左扫 → 留下最靠左的有效格</text>
  <text x="136" y="339" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#15803d">右半代表格（越过已清零 槽 2 拿 槽 3）</text>
  <text x="136" y="355" text-anchor="middle" font-size="8.2" fill="#475569">同时确认右半至少有 1 项有效</text>
  <!-- 中左 -->
  <path d="M 248 242 L 272 258" stroke="#334155" stroke-width="1.4" marker-end="url(#svg3arr)"/>
  <path d="M 248 328 L 272 302" stroke="#334155" stroke-width="1.4" marker-end="url(#svg3arr)"/>
  <rect x="276" y="220" width="174" height="132" rx="5" fill="#fff7ed" stroke="#ea580c" stroke-width="1.4"/>
  <text x="363" y="238" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#9a3412">允许合并的 3 个条件</text>
  <text x="363" y="256" text-anchor="middle" font-size="8.5" fill="#334155">1. 左右半都有有效数据</text>
  <text x="363" y="272" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#b91c1c">2. 未跨组: beta &gt;= 节点宽/2</text>
  <text x="363" y="288" text-anchor="middle" font-size="8.5" fill="#334155">3. 同 (row, task, col)</text>
  <line x1="290" y1="297" x2="436" y2="297" stroke="#fdba74"/>
  <text x="363" y="313" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#0f172a">若 3 条全成立：</text>
  <text x="363" y="328" text-anchor="middle" font-size="8.3" fill="#dc2626">→ 把左代表格有效位清零</text>
  <text x="363" y="342" text-anchor="middle" font-size="8.3" fill="#15803d">→ 约定把和写回右代表格</text>
  <!-- 中右 -->
  <path d="M 450 264 L 474 246" stroke="#334155" stroke-width="1.4" marker-end="url(#svg3arr)"/>
  <path d="M 450 306 L 474 326" stroke="#334155" stroke-width="1.4" marker-end="url(#svg3arr)"/>
  <rect x="478" y="216" width="186" height="58" rx="5" fill="#fef2f2" stroke="#dc2626" stroke-width="1.5"/>
  <text x="571" y="236" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#991b1b">上支路：Bf16Add (算 3 拍)</text>
  <text x="571" y="252" text-anchor="middle" font-size="8.5" fill="#b91c1c">计算 左代表格值 + 右代表格值</text>
  <text x="571" y="266" text-anchor="middle" font-size="8" fill="#7f1d1d">双路都准备好才齐步进场</text>
  <rect x="478" y="294" width="186" height="66" rx="5" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.5"/>
  <text x="571" y="314" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#166534">下支路：3 拍旁路缓冲线</text>
  <text x="571" y="330" text-anchor="middle" font-size="8.5" fill="#15803d">暂存已清左槽后的其余 16 槽、</text>
  <text x="571" y="344" text-anchor="middle" font-size="8.5" fill="#15803d">以及写回哪一槽、是否含 last</text>
  <path d="M 664 245 L 688 268" stroke="#334155" stroke-width="1.4" marker-end="url(#svg3arr)"/>
  <path d="M 664 326 L 688 302" stroke="#334155" stroke-width="1.4" marker-end="url(#svg3arr)"/>
  <rect x="692" y="228" width="104" height="114" rx="5" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="744" y="249" text-anchor="middle" font-size="9.5" font-weight="bold" fill="#1e3a8a">出口等长汇合</text>
  <text x="744" y="268" text-anchor="middle" font-size="8.3" fill="#334155">若发生了合并：</text>
  <text x="744" y="281" text-anchor="middle" font-size="8.3" fill="#334155">只把目标右槽改为</text>
  <text x="744" y="298" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#15803d">新 BF16 和与</text>
  <text x="744" y="312" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#15803d">继承后的 last</text>
  <text x="744" y="330" text-anchor="middle" font-size="8" fill="#64748b">左代表格已是空槽</text>
</svg>

现在推导出图 4 中那个防止跨组误加的简单不等式：
- 每个独立计算组一共占 $2\beta$ 个相邻槽位；
- 第 $0, 1, 2, 3$ 层的单个节点各自管辖的宽度分别是 $2, 4, 8, 16$ 个槽位；
- 只要这颗节点管的槽位数**不超过一个组的宽度**（即 $\text{节点管辖宽度} \le 2\beta$），它的左半和右半就肯定还待在**同一个组里**，绝不可能跨过组边界！两边同时除以 2，即得：

$$\text{同一组内允许合并} \Longleftrightarrow \text{节点管辖宽度} \le 2\beta \Longleftrightarrow \beta \ge \frac{\text{节点管辖宽度}}{2}$$

把 4 档 $\beta$ 展开对照：

| 配置 $\beta$ | 每组占几个槽位 $2\beta$ | `Level 0` (管2槽, $\beta \ge 1$) | `Level 1` (管4槽, $\beta \ge 2$) | `Level 2` (管8槽, $\beta \ge 4$) | `Level 3` (管16槽, $\beta \ge 8$) |
|---|---|---|---|---|---|
| `beta = 1` | 2 槽/组 | **允许合并** | 越界禁止（直接透传） | 越界禁止（直接透传） | 越界禁止（直接透传） |
| `beta = 2` | 4 槽/组 | **允许合并** | **允许合并** | 越界禁止（直接透传） | 越界禁止（直接透传） |
| `beta = 4` | 8 槽/组 | **允许合并** | **允许合并** | **允许合并** | 越界禁止（直接透传） |
| `beta = 8` | 16 槽/组 | **允许合并** | **允许合并** | **允许合并** | **允许合并（全部 4 层全开）** |

最后看清楚**两批连续送入的数据遇到下游反压（暂停接收 1 拍）时，加法器和旁路延迟线怎么保证不乱拍**：整段电路从排序网出口（`1` 拍缓冲寄存器）+ 4 层加法树（$4 \times 3 = 12$ 拍）共有 $1 + 12 = 13$ 级流水线——第 1 批进门后经过 **13 拍**出结果，稳态下每拍都能连续吐出 1 批（而且每批自带各自的 `beta`，锁进同一条延迟线互不串扰）。若在第 13 拍下游突然把接收开关 `ready` 拉成 `0` 暂停 1 拍：

| 节拍 `T` | 下游接收开关 `ready` | `Batch A` 所在位置 | `Batch B`（晚 1 拍送入）位置 | 关键同步门动作（加法器通路与延迟线通路必须同进同停） |
|---|---|---|---|---|
| **`T = 0`** | `1` | 排序网入口握手 | 尚未进入 | `Batch A` 经过组合排序与 `4:1 MUX`，打入排序网出口那 1 拍缓冲寄存器 |
| **`T = 1`** | `1` | 排序网出口 → **`L0` 入口** | 排序网入口握手 | `L0` 入口要求“旁路缓冲线入口”和“8 颗加法器的输入端”全部就绪，才同时把本批数据送进 8 颗加法器和 3 拍旁路缓冲线 |
| **`T = 4`** | `1` | `L0` 出口 → **`L1` 入口** | `L0` 末级 → `L1` | `L0` 出口等待 3 拍缓冲线出口和 8 颗加法器出口同时算完，再一起交接给 `L1` |
| **`T = 7 / 10`** | `1` | 依次从 `L1`、`L2` 进 **`L3` 入口** | 严格落后 `A` 1 拍 | 若 `Batch A` 与 `Batch B` 的 `beta` 不同，各自携带的 `beta` 随本批数据一起走，互不影响 |
| **`T = 13`** | **`0`（下游暂停）** | **原地停在 `L3` 出口** | **停在 `L3` 第 2 级（不前推）** | 下游拉低接收开关后，出口汇合同步门同时把 `L3` 的旁路缓冲线出口与 1 颗加法器出口一起停住，寄存器内容丝毫不变 |
| **`T = 14`** | **`1`（恢复）** | **`Batch A` 成交输出** | `Batch B` 推进 `L3` 出口 | 下游恢复接收后，`Batch A` 交出，`L3` 解锁前进 1 步 |
| **`T = 15`** | `1` | 已离开后端 | **`Batch B` 紧随输出** | 无丢数、无气泡，算术和与延迟线里的其它元素 0 错拍 |

---

### 2.4 推演表二：用 3 个 `col=5` 的实际数据手算穿过 4 层加法树

现在拿一组带有空槽和组边界的具体数字（设定 `beta = 2`，每组 4 槽），从入口逐层手算到出口：

进排序网之前的原始数据（`组 G0` 占 4 槽、`组 G1` 只有 2 项有效和 2 个空槽、`G2/G3` 全空）：
- `G0` 原始槽 `0..3`：`[r=0,c=5(+1.5)]`、`[r=0,c=2(+10.0)]`、`[r=0,c=5(+2.0)]`、`[r=0,c=5(+4.5, last=true)]`
- `G1` 原始槽 `4..7`：`[r=1,c=5(+3.0)]`、`[r=1,c=9(+6.0, last=true)]`、`空`、`空`

先经过排序网（因为 `beta = 2`，所以从第 2 段分叉口取走）：`G0` 按 `(task, row, col, source)` 排成 `[c=2(+10.0, s1), c=5(+1.5, s0), c=5(+2.0, s2), c=5(+4.5, s3, last=T)]`；`G1` 保持 `[r=1,c=5(+3.0), r=1,c=9(+6.0, last=T), 空, 空]`。

紧接着进入 4 层加法合并树（当前 `beta = 2`，每层耗 3 拍）：

| 所在层级 | 组边界开关 (`2β=4 >= 节点宽?`) | 本层节点抓出了哪两个有效槽？ | `G0` 前 4 槽变化：`槽 0 \| 槽 1 \| 槽 2 \| 槽 3` | `G1` 槽 `4..7` |
|---|---|---|---|---|
| **加法树入口（刚排好序）** | — | — | `c=2(+10.0) \| c=5(+1.5) \| c=5(+2.0) \| c=5(+4.5, last=T)` | `r=1,c=5(+3.0) \| r=1,c=9(+6.0, last=T) \| 空 \| 空` |
| **第 0 层（每节点 2 槽）** | `4 >= 2` (**允许**) | 节点0(`[0,1]`): `c=2 != c=5` 不合<br>节点1(`[2,3]`): **抓 `槽2(c=5)` 与 `槽3(c=5)` 相加！** | `c=2(+10.0) \| c=5(+1.5) \|` **`已清零(空)`** `\|` **`c=5(+6.5, last=T)`** | 不变（`c=5 != c=9`） |
| **第 1 层（每节点 4 槽）** | `4 >= 4` (**允许**) | 节点0(`[0..3]`): 左半从左往右抓 **`槽1(c=5)`**；右半从右往左跳过已清零 `槽 2` 抓 **`槽3(c=5)`**！ | `c=2(+10.0) \|` **`已清零(空)`** `\| 已清零 \|` **`c=5(+8.0, last=T)`** | 不变（右半 `[6,7]` 全空） |
| **第 2 层（每节点 8 槽）** | `4 >= 8` 不成立 (**禁止跨组!**) | 节点0(`[0..7]`): 虽抓到 `槽3(r=0,c=5)` 与 `槽4(r=1,c=5)`，但越过 `beta=2` 组界，直接透传 | `c=2(+10.0) \| 已清零 \| 已清零 \| c=5(+8.0, last=T)` | `r=1,c=5(+3.0) \| r=1,c=9(+6.0, last=T) \| 空 \| 空` |
| **第 3 层（每节点 16 槽）** | `4 >= 16` 不成立 (**禁止跨组!**) | 全部直接透传 | 同上 | 同上 |
| **出口重标 `last` 并滤出** | — | `G0` 最后有效在 `槽 3`，`G1` 最后有效在 `槽 5` | **`G0: [(r=0,c=2,v=10.0,last=false), (r=0,c=5,v=8.0,last=true)]`** | **`G1: [(r=1,c=5,v=3.0,last=false), (r=1,c=9,v=6.0,last=true)]`** |

仔细看第 1 层的动作：当 `槽 2` 在第 0 层被算完清空成空槽后，第 1 层节点 0 的右半区 `[2, 3]` 如果只笨笨地看固定第 1 格 `槽 2`，就找不到躲在 `槽 3` 里的 `+6.5` 了！正是**左半从左向右找最靠右的有效格（命中 `槽 1`）+ 右半从右向左反找最靠左的有效格（命中 `槽 3`）**，才能跳过中间被清空的 `槽 2`，把 3 个 `col = 5` 的元素完整加成 `+8.0`！

---

### 2.5 为什么累加完必须在出口重算行尾标记 `last`？手算 8 个 `col=11` 配 1 个 `col=15` 的例子

再来看一个极易出错的边界场景（`beta = 8`，全 16 槽同属一组）：
同一行 `row = 2, task = 3` 里共来了 9 个元素——原始槽 `0..7` 全是 `col = 11 (+1.0)`（其中只有槽 `0` 带着上一级发来的 `last = true`），而槽 `8` 则是列号更大的 `col = 15 (+2.5, last = false)`，其余 `9..15` 全为空。若累加完不重算一遍行尾标记 `last`，`last = true` 就会随着 `col = 11` 错停在倒数第 2 个元素上！下面是它走完排序与 4 层加法树的逐层变化：

| 所在层级 | 组边界开关 (`beta = 8`，全 4 层均允许) | `槽 0..3` 状态 | `槽 4..7` 状态 | `槽 8` 状态（`9..15` 全空） |
|---|---|---|---|---|
| **排序后入口** | `beta = 8` 取第 4 段出口，`c=11` 按 `source 0..7` 落 `0..7`，`c=15` 落 `8` | `0:c=11(+1,last=T)`, `1..3:c=11(+1,F)` | `4..7:c=11(+1,F)` | `8:c=15(+2.5,last=F)` |
| **第 0 层（2 槽/节点）** | 节点 `0..3` 两两相加：`1<-0+1`, `3<-2+3`, `5<-4+5`, `7<-6+7`（左/右任一方带 `last=T` 即继承给右方）；节点 `4` 右半 `9` 空不合并 | `0:已清零`, **`1:c=11(+2,last=T)`**, `2:已清零`, `3:c=11(+2,F)` | `4:已清零`, `5:c=11(+2,F)`, `6:已清零`, `7:c=11(+2,F)` | `8:c=15(+2.5,F)` |
| **第 1 层（4 槽/节点）** | 节点 `0` 跳过已清零 `槽 2` 合并 `槽1+槽3 -> 槽3`；节点 `1` 合并 `槽5+槽7 -> 槽7` | `0..2:已清零`, **`3:c=11(+4,last=T)`** | `4..6:已清零`, **`7:c=11(+4,F)`** | `8:c=15(+2.5,F)` |
| **第 2 层（8 槽/节点）** | 节点 `0` 找到左代表 `槽3(last=T)` 与右代表 `槽7(last=F)`，写回 **`槽 7`** 并清零 `槽 3` | `0..3:全空` | `4..6:已清零`, **`7:c=11(+8,last=T)`** | `8:c=15(+2.5,F)` |
| **第 3 层（16 槽/节点）** | 全局节点 `0` 找到左代表 `槽7(c=11)` 与右代表 `槽8(c=15)`；**同组但列号不等（`11 != 15`），不合并!** | `0..3:全空` | `4..6:已清零`, **`7:c=11(+8,last=T)`** | **`8:c=15(+2.5,last=F)`** |
| **出口重算行尾 `last`** | 对 `槽 7`：后面还有同行有效 `槽 8` $\to$ 擦除旧标记改为 **`last=false`**；对 `槽 8`：本组这一行带有过 `last=T` 且后面无有效槽 $\to$ 标上 **`last=true`** | `全空 (last=0)` | `4..6:已清零`, **`7:c=11(+8.0, last=false)`** | **`8:c=15(+2.5, last=true)`** |

可见，如果出口不做最后这一步调整，硬件就会把 **`[(col=11, val=8.0, last=true), (col=15, val=2.5, last=false)]`** 交给下游——行尾标记停在了倒数第二项，造成后续模块把同一行切成两截或永远死等结尾信号！只要在加法树出口对每个槽位 `i` 检查以下 **3 条规则并同时满足**，就能一举把 `last` 锚定到真正的结尾元素上（仅在同组且同一 `(row, task)` 内统计）：

1. **自己还必须是有效元素**：被前几层合并清零成空槽的位置，就算原先残留着 `last = true` 也一律强制清 `false`。
2. **本组这一行里出现过行尾标记**：只要同一组、同一 `(row, task)` 里面有任意一个活着的有效格带着 `last = true`（树内部每合并一次都会通过逻辑或将 `last` 交接给幸存者，绝不会丢），整行就知道“这一拍真的算到了行尾”。
3. **自己后面再也没有同一行的有效格了**：往更高槽号方向一看，找不到同组、同 `(row, task)` 的其它有效格，说明自己就是整行压轴的最后一格，于是接过唯一的 **`last = true`**！

对照上面的例子：`槽 7`（`col = 11`）后面还有同行的 `槽 8`（`col = 15`），不满足第 3 条，旧 `last` 被擦成 `false`；`槽 8` 后面再无同行有效格，同时满足 3 条，因此 `last` 精准转移到 **`col = 15, last = true`** 上！

---

## 第 3 步：写出能按配置切换 4 种分组宽度的 16 路排序电路（手打 `BitonicNetwork.scala`）

新建或打开 `src/main/scala/spada/mpe/BitonicNetwork.scala`，敲入以下 124 行代码并保存：

```scala
package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// BitonicInput / BitonicOutput / SortCell：16 宽双调排序网络的数据包定义
// ============================================================================
case class BitonicInput(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val beta  = UInt(4 bits)                                 // 当前分组宽度（1、2、4 或 8）
  val items = Vec(SparseElement(indexBits, taskBits), 16)  // 来自 8 颗 PQueue（每颗最多 2 项）
  val mask  = Bits(16 bits)                                // 16 个槽位各自是否有效
}

case class BitonicOutput(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val beta   = UInt(4 bits)
  val items  = Vec(SparseElement(indexBits, taskBits), 16)
  val mask   = Bits(16 bits)
  val source = Vec(UInt(4 bits), 16)                       // 排序前原槽位 0..15，供同列保序与溯源
}

case class SortCell(indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val valid   = Bool()
  val element = SparseElement(indexBits, taskBits)
  val source  = UInt(4 bits)
}

// ============================================================================
// BitonicNetwork：可重构 16 输入双调排序网络（对应论文 §4.1 Figure 4 右下与 Figure 5）
// 设计亮点：
//   1. 全模块仅例化【一套】4 级（Level 0 ~ Level 3）双调合并网络，而非复制 4 套不同宽度网络：
//      - Level 0 (groupWidth =  2，beta = 1)：组内 2 项升序，有效左靠、空槽右沉；
//      - Level 1 (groupWidth =  4，beta = 2)：把相邻 2 个 2-升序组构造成双调序列并排成 4 项升序；
//      - Level 2 (groupWidth =  8，beta = 4)：把相邻 2 个 4-升序组排成 8 项升序；
//      - Level 3 (groupWidth = 16，beta = 8)：把全部 16 项排成全局升序。
//   2. 依据当前 beta 直接在对应层级抽取信号（Level Tap），旁路后续各级！
// ============================================================================
class BitonicNetwork(indexBits: Int = 32, taskBits: Int = 16) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(BitonicInput(indexBits, taskBits)))
    val output = master(Stream(BitonicOutput(indexBits, taskBits)))
  }

  /** 比较规则：有效项永远排在无效空槽之前；同有效时按 task -> row -> col -> source 严格升序 */
  def comesBefore(a: SortCell, b: SortCell): Bool = {
    val sameTask = a.element.task === b.element.task
    val sameRow  = a.element.row === b.element.row
    val sameCol  = a.element.col === b.element.col

    val keySmaller = (a.element.task < b.element.task) ||
      (sameTask && (a.element.row < b.element.row)) ||
      (sameTask && sameRow && (a.element.col < b.element.col)) ||
      (sameTask && sameRow && sameCol && (a.source < b.source))

    (a.valid && !b.valid) || ((a.valid === b.valid) && keySmaller)
  }

  /** 对 16 个单元按下标配对函数 pairIndexFn 并行做一轮比较交换（小者放低槽位，大者放高槽位） */
  def compareAndSwapStage(currentCells: Seq[SortCell], pairIndexFn: Int => Int): Seq[SortCell] = {
    val nextCells = (0 until 16).map(_ => SortCell(indexBits, taskBits))
    for (i <- 0 until 16) {
      val j = pairIndexFn(i)
      if (j > i) {
        val shouldSwap = comesBefore(currentCells(j), currentCells(i))
        nextCells(i) := Mux(shouldSwap, currentCells(j), currentCells(i))
        nextCells(j) := Mux(shouldSwap, currentCells(i), currentCells(j))
      }
    }
    nextCells
  }

  /** 搭建单级双调合并块（groupWidth = 2, 4, 8, 16）：
    * 左/右半区输入各自已是升序；第 1 轮镜像异或配对 i^(groupWidth-1) 折成双调序列，
    * 随后按步长 groupWidth/4 .. 1 逐轮折半比较，彻底排成长度为 groupWidth 的升序块。
    */
  def buildBitonicBlockLevel(inputCells: Seq[SortCell], groupWidth: Int): Seq[SortCell] = {
    var stageCells = compareAndSwapStage(inputCells, i => i ^ (groupWidth - 1))
    var distance   = groupWidth / 4
    while (distance >= 1) {
      val stepDist = distance
      stageCells = compareAndSwapStage(stageCells, i => i ^ stepDist)
      distance /= 2
    }
    stageCells
  }

  val initialCells = (0 until 16).map { i =>
    val cell = SortCell(indexBits, taskBits)
    cell.valid   := io.input.mask(i)
    cell.element := io.input.items(i)
    cell.source  := i
    cell
  }

  // ---------- 1. 串联搭建 4 级组合排序网络，并保存各级抽头点 ----------
  val level0Out = buildBitonicBlockLevel(initialCells, groupWidth = 2)  // beta = 1 抽头
  val level1Out = buildBitonicBlockLevel(level0Out,    groupWidth = 4)  // beta = 2 抽头
  val level2Out = buildBitonicBlockLevel(level1Out,    groupWidth = 8)  // beta = 4 抽头
  val level3Out = buildBitonicBlockLevel(level2Out,    groupWidth = 16) // beta = 8 抽头

  // ---------- 2. 按 beta 从对应层级抽头，并打 1 拍锁稳下游反压 ----------
  val selectedStream = Stream(BitonicOutput(indexBits, taskBits))
  val isLegalBeta = (io.input.beta === 1) || (io.input.beta === 2) ||
    (io.input.beta === 4) || (io.input.beta === 8)

  selectedStream.valid := io.input.valid && isLegalBeta
  io.input.ready       := selectedStream.ready && isLegalBeta
  selectedStream.beta  := io.input.beta

  for (i <- 0 until 16) {
    val tappedCell = SortCell(indexBits, taskBits)
    tappedCell := level0Out(i)
    when(io.input.beta === 2) { tappedCell := level1Out(i) }
    when(io.input.beta === 4) { tappedCell := level2Out(i) }
    when(io.input.beta === 8) { tappedCell := level3Out(i) }

    selectedStream.items(i)  := tappedCell.element
    selectedStream.mask(i)   := tappedCell.valid
    selectedStream.source(i) := tappedCell.source
  }

  io.output << selectedStream.m2sPipe()
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **三个核心数据包 `BitonicInput`、`BitonicOutput` 与 `SortCell`（第 10～27 行）**：
   - 沿用 `Lab 02` 与 `Lab 03` 学过的 `case class ... extends Bundle` 和带默认值的构造参数（`indexBits: Int = 32` 等）。
   - `BitonicInput` 与 `BitonicOutput` 对外传递 16 槽载荷（`Vec(SparseElement(...), 16)`）和 16 位有效掩码 `Bits(16 bits)`；`BitonicOutput` 额外带出 16 个 4 位无符号原槽号 `Vec(UInt(4 bits), 16)`（`0..15`），因为排序后不仅有效项和空槽重新摆过，相同列号也会移动位置，必须把原槽号一起带下去方便追溯与校验对比。
   - `SortCell` 是只存在于模块内部导线之间的临时小打包，把“是否有效 `valid` + 稀疏元素 `element` + 原槽号 `source`”捆成一个整体，省去在每轮连线里分别给 3 个数组接线的繁琐代码。
2. **比大小与“空槽甩到最右边”函数 `comesBefore`（第 46～57 行）**：
   - 符号复习：`===` 是硬件相等比较，`&&`、`||`、`!` 是布尔与、或、非，`<` 是无符号整数小于比较。
   - 第 56 行 `(a.valid && !b.valid) || ((a.valid === b.valid) && keySmaller)` 把第 1.3 节讲的两条规矩直接翻译成纯组合逻辑门：只要 `a` 有数据且 `b` 是空槽就无条件让 `a` 排前面（把所有空槽统一甩到本组最右边——源码注释简称为“空槽右沉”）；同有效或同无效时，再按 `task -> row -> col -> source` 依次从高到低比大小。
3. **重点拆解 `compareAndSwapStage` 中的 16 根输出线、`=>` 箭头与 `if (j > i)`（第 60～71 行）**：
   - **区分两种完全不同的 `=>`**：
     - 在参数声明 `pairIndexFn: Int => Int`（第 60 行）中，**`=>` 用在类型位置**，表示“这是一个函数类型，吃进一个 `Int` 槽位号，算出和它配对的 `Int` 槽位号”；
     - 在表达式 `_ => SortCell(indexBits, taskBits)`（第 61 行）以及下方的 `i => i ^ (groupWidth - 1)` 中，**`=>` 用在值位置**，代表匿名函数体，`_` 表示“不使用下标本身，每次都新建一根 `SortCell` 组合线束”。
   - **第 61 行 `(0 until 16).map(...)` 和第 64 行 `if (j > i)` 配合起来为什么不会漏掉槽 `8..15`？**
     第 61 行先提前开辟好 16 根各自独立的输出线 `nextCells(0)`～`nextCells(15)`。因为配对永远两两互补，当 `for` 循环走到 `i = 0`、比如在 16 宽首尾配对里算出 `j = 15`（`15 > 0` 为真）时，第 66～67 行**已经一次性把较小值接去 `nextCells(0)`、同时把较大值接去 `nextCells(15)`**！也就是说，`i = 0..7` 这一半循环走完，全 16 条输出线（包含 `8..15`）就已经全部接好了。等后面循环走到 `i = 15` 时算出 `j = 0`（`0 > 15` 为假），**必须跳过**——如果不写 `if (j > i)`，同一条输出线 `nextCells(0)` 会被两个不同分支重复连接两遍，报错或造出两倍面积的重复比较器！此外，这里的 `if` 是小写字母（Scala 在电脑上生成电路时的编译期条件），不会变成芯片里的二选一开关。
4. **重点彻底拆解 `buildBitonicBlockLevel` 中的按位异或 `^`、为何跳过 `groupWidth / 2`、`while` 建图与闭包冻结（第 77～86 行）**：
   - **运算符 `^`（按位异或，XOR）**：要把第 2 步图 3B 里画的那 3 轮连线写进代码，只需利用 `^`——**注意它在编程和硬件里不是“乘方”，而是把两个数化成二进制逐位比对（遇到 `1` 就把这一位 `0↔1` 翻转，遇到 `0` 就保持不变）**。以 8 个槽位（`0..7`，写成 3 位二进制 `000..111`）对照图 3B 的 3 轮连线：

   | 你在第 2.1 节图 3B 里画的连线 | `buildBitonicBlockLevel` 里的表达式 | 为什么这一句异或刚好算出那些连线？ |
   |---|---|---|
   | **第 1 轮（首尾交叉）**<br>`0↔7, 1↔6, 2↔5, 3↔4` | 第 78 行 `i ^ (groupWidth - 1)`<br>（`groupWidth = 8` 时即 **`i ^ 7`**） | `7` 的 3 位二进制是 **`111`**（全是 `1`）→ 3 个比特全部翻转！<br>例：`0(000) ^ 7(111) = 7(111)`、`1(001) ^ 7(111) = 6(110)`，同时槽 `8..15` 的第 3 位比特 `1` 与 `0` 异或保持原样，于是一行同时在左右两组各自完成首尾配对！ |
   | **第 2 轮（各自对半比）**<br>`(0↔2), (1↔3), (4↔6), (5↔7)` | 第 82 行 `i ^ stepDist`<br>（此时 `stepDist = 2`） | `2` 的 3 位二进制是 **`010`**（只有第 1 位是 `1`）→ 只翻转中间这一位，完美把距离为 `2` 的槽位配成一对！ |
   | **第 3 轮（两两相邻比）**<br>`(0↔1), (2↔3), (4↔5), (6↔7)` | 第 82 行 `i ^ stepDist`<br>（此时 `stepDist = 1`） | `1` 的 3 位二进制是 **`001`**（只有最后一位是 `1`）→ 只翻转最低位，自动将相邻槽两两配对！ |

   - **为什么第 79 行 `var distance = groupWidth / 4` 直接跳过 `groupWidth / 2`？**
     例如对第 4 段 `Level 3`（管 $W = 16$ 个槽）：把 16 个数合并排好共要 4 轮（$16 = 2^4$），直觉上每轮跨距应该依次折半成 `8 -> 4 -> 2 -> 1`。但仔细看第 78 行第 1 轮 `i ^ 15`（`0<->15, 1<->14, ..., 7<->8`）：它每次都刚好站在左半 `0..7` 与右半 `8..15` 之间对比并分裂大小——**这一轮已经一并完成了原本 `8`（即 $W / 2$）跨距的分边任务**！所以第 79 行进入各自 8 槽半区后，直接从 `16 / 4 = 4` 起步，接着 `2`，最后 `1`，总计刚好 `4` 轮！
   - **`while (distance >= 1)` + `var` 生成了什么电路？**
     与 `Lab 03` 的 `for + var` 完全同理：这里的 `while` **不在芯片运行时一个周期跑一次**，它是在 Scala 生成 Verilog 的那一刻，自动把多轮 `compareAndSwapStage` 一轮接一轮焊死的“自动连线生成器”！比如对第 4 段 `Level 3`（`groupWidth = 16`），先连 1 轮 `i ^ 15`，再依次跑 `distance = 4 -> 2 -> 1` 共 3 轮 `while`，一共摆出 **4 轮纯导线组合逻辑比较层**（`distance /= 2` 即把整数减半，`distance = distance / 2` 的简写），里面没有任何触发器，`buildBitonicBlockLevel` 本身延迟是 **0 个时钟周期**。
   - **为什么第 81 行多写了一句 `val stepDist = distance`？**
     `distance` 是一个会变小直到 `0` 的变量 `var`。如果直接在匿名函数 `i => i ^ distance` 里写可变变量 `distance`，后一轮修改 `distance` 可能会影响前面已经定义好的配对函数。用不可变常量 **`val stepDist = distance`** 在每轮开头先把当前数值冻住，才不会串台。
5. **装载输入、4 段串联分叉与末尾寄存器锁存（第 88～123 行）**：
   - 第 88～94 行把输入的 `input.mask(i)`、`items(i)` 和初始槽号 `i` 装进 16 个 `SortCell`。注意第 92 行的 **`cell.source := i`**：虽然 `i` 是 Scala 普通整数（`0..15`），而 `cell.source` 是硬件里的 4 位无符号信号 `UInt(4 bits)`，但 SpinalHDL 会在 `:=` 右边自动把整数字面量或循环下标 `i` 转成 4 位无符号常量 `U(i, 4 bits)`，不用自己再套一层转换。
   - 第 97～100 行用 **`groupWidth = 2`** 这种 **“具名传参”** 写法（把参数名字写出来一目了然，避免把多个整数参数传混），串联搭建出第 1～4 段的出口导线 `level0Out`～`level3Out`（源码注释简称为 `抽头` / `Level Tap`，对应第 1.2 节图 2 下半区那 4 条按 `beta` 分叉引出的连线）。
   - 第 104～108 行算 `isLegalBeta`：只有配置 `beta` 为合法值 `1 / 2 / 4 / 8` 之一时，才允许上下游握手成交；第 111～121 行搭出 4 选 1 开关 `tappedCell`（先默认接 `level0Out`，遇到 `beta` 为 `2 / 4 / 8` 再分别切换过去）。
   - 第 123 行 `io.output << selectedStream.m2sPipe()`（`<<` 是右向左流接口连接）：因为前面 10 轮比较交换（`1+2+3+4 = 10` 层比较器）全是纯组合导线，所以在出口打 **1 拍 `.m2sPipe()` 寄存器**，既能锁住下游暂停反压，也能防止组合导线一路穿进后面的加法树而拖慢芯片最高工作频率。

---

## 第 4 步：写出能跨组拦断、也能跳过空槽把同列加起来的 4 层加法树（手打 `FlexibleReductionTree.scala`）

新建或打开 `src/main/scala/spada/mpe/FlexibleReductionTree.scala`，敲入以下 186 行代码并保存：

```scala
package spada.mpe

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Bf16Add

// ============================================================================
// ReductionStep：可重构 4 层归约树单级流水线的陪跑数据包
// ============================================================================
case class ReductionStep(indexBits: Int = 32, taskBits: Int = 16, nodeCount: Int = 8) extends Bundle {
  val batch      = BitonicOutput(indexBits, taskBits) // 本层 16 槽元素与失效掩码更新
  val combine    = Bits(nodeCount bits)               // 本层各加法器节点是否真正发生累加
  val targetSlot = Vec(UInt(4 bits), nodeCount)       // 累加和回填到右半区最左有效槽位编号
  val mergedLast = Bits(nodeCount bits)               // 合并后的结束标记（任一方带 last 则继承）
}

// ============================================================================
// FlexibleReductionTree：4 层 15 核 BF16 可重构归约树（对应论文 Figure 4 中间与 Figure 5）
// 工作原理：
//   1. 共有 4 层二叉树（每层节点数 8 -> 4 -> 2 -> 1，合计 15 颗 Lab 01 的 Bf16Add(3)）。
//   2. 每个节点覆盖区间 [startSlot, endSlot)：寻找左半区最右有效槽 leftRep 与右半区最左有效槽 rightRep。
//   3. 仅当两边有效、未跨当前 beta 分组边界（beta >= spanWidth / 2）且 (task, row, col) 相同时：
//      把相加结果写回 rightRep，同时把 leftRep 的 valid 掩码清零，实现任意跨空洞与同列合并！
// ============================================================================
class FlexibleReductionTree(
  indexBits: Int        = 32,
  taskBits: Int         = 16,
  val adderLatency: Int = 3
) extends Component {
  require(adderLatency >= 1, "归约树 BF16 加法器流水线级数必须至少为 1")

  val io = new Bundle {
    val input  = slave(Stream(BitonicOutput(indexBits, taskBits)))
    val output = master(Stream(BitonicOutput(indexBits, taskBits)))
    val idle   = out(Bool()) // 入口无有效输入且 4 层流水内全空时为 True
  }

  def hasSamePosition(a: SparseElement, b: SparseElement): Bool =
    (a.row === b.row) && (a.task === b.task) && (a.col === b.col)

  val isLegalBeta = (io.input.beta === 1) || (io.input.beta === 2) ||
    (io.input.beta === 4) || (io.input.beta === 8)
  val entryStream = Stream(BitonicOutput(indexBits, taskBits))
  entryStream.valid   := io.input.valid && isLegalBeta
  entryStream.payload := io.input.payload
  io.input.ready      := entryStream.ready && isLegalBeta

  // ---------- 1. 串联 4 层可变边界二叉树（覆盖宽度 spanWidth = 2, 4, 8, 16） ----------
  val stageValidFlags = Vec(Bool(), 4)
  var currentStage    = entryStream

  for ((spanWidth, levelIdx) <- Seq(2, 4, 8, 16).zipWithIndex) {
    val nodeCount    = 16 / spanWidth
    val preparedStep = Stream(ReductionStep(indexBits, taskBits, nodeCount))

    preparedStep.batch.beta := currentStage.beta
    for (i <- 0 until 16) {
      preparedStep.batch.items(i)  := currentStage.items(i)
      preparedStep.batch.source(i) := currentStage.source(i)
    }

    val removeMask = Vec(Bool(), 16)

    // 例化本层 nodeCount 个 BF16 加法器，并生成左/右代表槽寻找与同组合并判定逻辑
    val levelAdders = (0 until nodeCount).map { nodeIdx =>
      val startSlot = nodeIdx * spanWidth
      val midSlot   = startSlot + spanWidth / 2
      val endSlot   = startSlot + spanWidth

      // 左半区正向扫描，最后命中的即最靠右有效槽 leftRep
      var leftRep = U(startSlot, 4 bits)
      for (i <- startSlot until midSlot) {
        leftRep = Mux(currentStage.mask(i), U(i, 4 bits), leftRep)
      }

      // 右半区逆向扫描，最后命中的即最靠左有效槽 rightRep
      var rightRep = U(midSlot, 4 bits)
      for (i <- (midSlot until endSlot).reverse) {
        rightRep = Mux(currentStage.mask(i), U(i, 4 bits), rightRep)
      }

      val leftHasValid  = currentStage.mask(midSlot - 1 downto startSlot).orR
      val rightHasValid = currentStage.mask(endSlot - 1 downto midSlot).orR

      // 组宽防火墙：每组占 2*beta 个槽；只有 spanWidth <= 2*beta（即 beta >= spanWidth/2）才在组内！
      val withinSameGroup = currentStage.beta >= (spanWidth / 2)
      val shouldCombine = leftHasValid && rightHasValid && withinSameGroup &&
        hasSamePosition(currentStage.items(leftRep), currentStage.items(rightRep))

      preparedStep.combine(nodeIdx)    := shouldCombine
      preparedStep.targetSlot(nodeIdx) := rightRep
      preparedStep.mergedLast(nodeIdx) := currentStage.items(leftRep).last || currentStage.items(rightRep).last

      for (i <- startSlot until endSlot) {
        removeMask(i) := (if (i < midSlot) shouldCombine && (leftRep === i) else False)
      }

      val bfAdder = new Bf16Add(latency = adderLatency)
      bfAdder.io.input.payload.a := currentStage.items(leftRep).value
      bfAdder.io.input.payload.b := currentStage.items(rightRep).value
      bfAdder
    }

    // 入口多路 Fork 互锁：陪跑管道与本层全部加法器同 ready 才一齐进场
    val allInputsReady = preparedStep.ready && levelAdders.map(_.io.input.ready).reduce(_ && _)
    currentStage.ready := allInputsReady
    preparedStep.valid := currentStage.valid && allInputsReady
    for (bfAdder <- levelAdders) {
      bfAdder.io.input.valid := currentStage.valid && allInputsReady
    }

    for (i <- 0 until 16) {
      preparedStep.batch.mask(i) := currentStage.mask(i) && !removeMask(i)
    }

    // 元数据走过与 Bf16Add 等长的 adderLatency 级 m2sPipe() 陪跑线
    var pipedMetadata = preparedStep
    for (_ <- 0 until adderLatency) {
      pipedMetadata = pipedMetadata.m2sPipe()
    }

    val nextStage       = Stream(BitonicOutput(indexBits, taskBits))
    val allOutputsValid = pipedMetadata.valid && levelAdders.map(_.io.output.valid).reduce(_ && _)
    val inFlightReg     = RegInit(U(0, log2Up(adderLatency + 1) bits))

    nextStage.valid     := allOutputsValid
    nextStage.payload   := pipedMetadata.batch
    pipedMetadata.ready := nextStage.ready && allOutputsValid

    when(currentStage.fire && !nextStage.fire) {
      inFlightReg := inFlightReg + 1
    } elsewhen (!currentStage.fire && nextStage.fire) {
      inFlightReg := inFlightReg - 1
    }
    stageValidFlags(levelIdx) := inFlightReg =/= 0

    for ((bfAdder, nodeIdx) <- levelAdders.zipWithIndex) {
      bfAdder.io.output.ready := nextStage.ready && allOutputsValid
      for (i <- 0 until 16) {
        when(pipedMetadata.combine(nodeIdx) && (pipedMetadata.targetSlot(nodeIdx) === i)) {
          nextStage.items(i).value := bfAdder.io.output.payload
          nextStage.items(i).last  := pipedMetadata.mergedLast(nodeIdx)
        }
      }
    }

    currentStage = nextStage
  }

  // ---------- 2. 出口整理 last：把行尾标记精准锚定到该组同行的最后一个幸存有效槽 ----------
  io.output.valid    := currentStage.valid
  currentStage.ready := io.output.ready
  io.output.beta     := currentStage.beta
  io.output.mask     := currentStage.mask

  def inSameBetaGroup(slotA: Int, slotB: Int): Bool =
    Seq(1, 2, 4, 8).map { betaVal =>
      (currentStage.beta === betaVal) && Bool(slotA / (2 * betaVal) == slotB / (2 * betaVal))
    }.reduce(_ || _)

  for (i <- 0 until 16) {
    io.output.source(i)      := currentStage.source(i)
    io.output.items(i).row   := currentStage.items(i).row
    io.output.items(i).task  := currentStage.items(i).task
    io.output.items(i).col   := currentStage.items(i).col
    io.output.items(i).value := currentStage.items(i).value

    val groupHasLast = (0 until 16).map { j =>
      currentStage.mask(j) && currentStage.items(j).last && inSameBetaGroup(i, j) &&
      (currentStage.items(i).row === currentStage.items(j).row) &&
      (currentStage.items(i).task === currentStage.items(j).task)
    }.reduce(_ || _)

    val laterValidInGroup = (i + 1 until 16).map { j =>
      currentStage.mask(j) && inSameBetaGroup(i, j) &&
      (currentStage.items(i).row === currentStage.items(j).row) &&
      (currentStage.items(i).task === currentStage.items(j).task)
    }
    val isLastValidInGroup = if (laterValidInGroup.isEmpty) True else !laterValidInGroup.reduce(_ || _)

    io.output.items(i).last := currentStage.mask(i) && groupHasLast && isLastValidInGroup
  }

  io.idle := !io.input.valid && !stageValidFlags.asBits.orR
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **同步延迟数据包 `ReductionStep` 与模块端口（第 11～47 行）**：
   - `nodeCount: Int = 8` 参数让 4 层树可以共用同一个 `case class ReductionStep` 定义（第 0～3 层例化时 `nodeCount` 分别传入 `8, 4, 2, 1`），用来打包该层每颗加法器节点是否真的需要累加 `combine`、累加完回写到哪个右半槽号 `targetSlot`、以及合并后继承的行尾标志 `mergedLast`（它和槽位数据一起走过与 `Bf16Add(3)` 等长的 `3` 级旁路延迟线，所以代码注释简称为“陪跑数据包”）。
   - `val adderLatency: Int = 3`：直接与你在 `Lab 01` 实现的 `Bf16Add(latency = 3)` 对齐（前加 `val` 让外部能直接读取 `dut.adderLatency`），并用 `require` 在编译期守住级数下限。
   - `entryStream`（第 42～47 行）：和 `BitonicNetwork` 一样先校验 `isLegalBeta`，非法 `beta` 绝不进入加法树。
2. **用 `zipWithIndex` 遍历 4 个层宽来构建整棵树（第 50～55 行）**：
   - `Seq(2, 4, 8, 16).zipWithIndex`：把 4 层的节点覆盖宽度表 `[2, 4, 8, 16]` 自动配对成 `(2, 0), (4, 1), (8, 2), (16, 3)`；紧跟着 `(spanWidth, levelIdx) <- ...` 用元组拆包取出每一层管的槽数 `spanWidth` 和层编号 `levelIdx`。
   - `stageValidFlags = Vec(Bool(), 4)` 用来汇总第 0～3 层各自内部是不是还有正在算的批次；`var currentStage = entryStream` 则在每层结尾（第 148 行）更新为本层输出流 `nextStage`，把 4 层首尾接起来。
3. **跳过中间已清空槽位的寻址关键：正向扫描 vs `.reverse` 逆向扫描（第 71～89 行）**：
   - **左半区正向扫描找最右有效槽 `leftRep`（第 72～75 行）**：
     假设某节点管 `[0..3]`（`startSlot=0, midSlot=2`），`for (i <- 0 until 2)` 按 `i = 0 -> 1` 展开成两条串联的 `Mux(mask(i), U(i), leftRep)`。**后执行的赋值在组合电路里优先级更高**——如果 `mask(0)=1` 且 `mask(1)=1`，`i = 1` 的结果会覆盖 `i = 0`，选中更靠右的 `槽 1`；如果 `槽 1` 在上一层已被清空（`mask(1)=0`），`Mux` 就保持前值不覆盖，稳稳选出 `槽 0`！
   - **右半区逆向扫描找最左有效槽 `rightRep`（第 78～81 行）**：
     `(midSlot until endSlot).reverse` 中的 **`.reverse`** 是 Scala 序列反转方法，把区间从前到后颠倒成从后往前（比如 `2 until 4` 会变成 `3, 2`）。因为同样是“越晚循环到的分支优先级越高”，逆序展开时 `i = 2` 最后被检查并拥有最高优先级：如果 `槽 2` 和 `槽 3` 都有效，最终胜出的是更靠左的 **`槽 2`**；如果 `槽 2` 已被清空，最后一步不覆盖，就保留住前面在 `槽 3` 命中的有效槽！
   - **为什么第 83～84 行还要用 `downto` + `.orR` 算 `leftHasValid` 与 `rightHasValid`？**
     仔细看第 72、78 行的初值：`leftRep` 初始给了 `startSlot`，`rightRep` 初始给了 `midSlot`。如果右半区**全部都是空槽**（所有 `mask` 都是 `0`），`rightRep` 依然停在默认初值 `midSlot` 上！此时绝不能拿空槽里的旧残余去和左边相加，因此必须用 `currentStage.mask(endSlot - 1 downto midSlot).orR`（`downto` 取连续位范围、`orR` 把多位做按位或检查是否至少有 1 位为 `1`）作为硬开关写进 `shouldCombine`！
4. **组边界保护与只在左半区生成清零掩码 `removeMask`（第 87～103 行）**：
   - `withinSameGroup = currentStage.beta >= (spanWidth / 2)` 就是第 2.3 节推演出的防跨组不等式。
   - **第 95～97 行为什么写 `if (i < midSlot) ... else False`？**
     因为每次合并永远把和写入**右半区**的 `rightRep`、**只清空左半区**被合走的 `leftRep`，右半区里的槽绝不可能被本层归约清零。同时这里用的是 **Scala 编译期小写 `if ... else ...`**（因为 `i` 和 `midSlot` 在生成电路时已是固定整数）：对所有右半区槽位 `i >= midSlot`，Verilog 里直接接死常低电平 `False`，连一扇判断门都不会多造！
   - 第 99～102 行直接例化你在 `Lab 01` 写好的 `new Bf16Add(latency = adderLatency)`，把选出来的左右两项 BF16 数值喂进加法双输入口 `a` 和 `b`。
5. **关键同步门槛：入口分路门（Fork）、3 拍旁路延迟线、出口汇合门（Join）与覆盖赋值（第 105～149 行）**：
   - **第 106～111 行：为什么入口 `.valid` 必须同时乘上 `&& allInputsReady`？**
     第 106 行 `preparedStep.ready && levelAdders.map(_.io.input.ready).reduce(_ && _)` 用 `.reduce(_ && _)` 把“旁路延迟线（`preparedStep`）”和“本层所有 BF16 加法器”的 `ready` 信号串成总开关 `allInputsReady`（`_.io.input.ready` 是 `bfAdder => bfAdder.io.input.ready` 的简写）。
     **绝对不能写成 `preparedStep.valid := currentStage.valid`！** 举个反例：假设某拍延迟线刚好空闲（`preparedStep.ready = 1`），但某颗加法器正忙（`ready = 0`），此时 `allInputsReady = 0`。如果直接把 `currentStage.valid = 1` 接给延迟线，延迟线就会独自偷偷把数据吞进去、提前往前跑 1 拍，而加法器还在原地不动——两条路从这一拍起永久错开 1 拍，算出来的浮点结果全张冠李戴到下一批身上！所以第 108、110 行**必须全部乘以 `&& allInputsReady`**，保证要进场就全部一起进、要停就一起停。
   - **第 113～121 行**：数据在**进入延迟线前**先按 `removeMask(i)` 把即将合并清零的 `leftRep` 掩码提前置 `0`（`currentStage.mask(i) && !removeMask(i)`），随后走过与 `Bf16Add` 等长的 `adderLatency`（默认 `3`）级 `.m2sPipe()` 延迟线。
   - **第 123～129 与 138～145 行：出口汇合同步门（Join）与“后赋值覆盖先赋值”**：
     - 出口同样用 `allOutputsValid = pipedMetadata.valid && levelAdders.map(_.io.output.valid).reduce(_ && _)` 等待旁路延迟线与本层所有加法器**全算完到齐**，且 `pipedMetadata.ready` 与每一颗 `bfAdder.io.output.ready` 都必须乘以 `&& allOutputsValid`——只要下游拉低 `nextStage.ready` 暂停、或有任何一路慢了一步，全部出口就一起定住不放行；第 131～136 行沿用 `Lab 03` 同款的 `when / elsewhen` 计数器 `inFlightReg` 追踪层内尚未排空的批次数。
     - **为什么第 128 行写了 `nextStage.payload := pipedMetadata.batch`，第 141～143 行又单独给 `.value` 和 `.last` 赋值却不冲突？** 这是 SpinalHDL 的 **“后赋值胜出（Last Assignment Wins）”** 规则：第 128 行先把 16 个槽位的所有数据原样直通到 `nextStage.payload` 当底版；后面第 141 行的 `when(本节点发生合并 && 槽号 === i)` 只在命中目标槽 `targetSlot` 的那一瞬间，精准把这一格的新浮点结果 `.value` 和行尾标志 `.last` 覆盖成加法器输出，其余未合并的槽位及 `row / col / task / source / mask` 依然沿用前面接好的直通连线。
6. **出口重算行尾 `last`：编译期整数除法防硬件开销与 `.isEmpty` 保护（第 157～185 行）**：
   - **第 157～160 行 `inSameBetaGroup` 里的 `===` 与 `Bool(... == ...)` 千万看清区别**：
     - `(currentStage.beta === betaVal)` 用 **3 个等号 `===`**，表示要在芯片里造硬件比较门，等流进来的批次切换 `beta` 时动态生效；
     - 后半句 `Bool(slotA / (2 * betaVal) == slotB / (2 * betaVal))` 里的 `/` 和 **2 个等号 `==`** 是 Scala 在电脑上生成电路期间做的整数计算——因为 `slotA`、`slotB`（`0..15`）和枚举出的 `betaVal ∈ {1, 2, 4, 8}` 全都是固定常数，算完直接通过 `Bool(...)` 焊死成常高 `True` 或常低 `False` 导线，**芯片里一颗硬件除法器都不会多造！**
   - **第 180 行的 `.isEmpty` 保护千万不能删！** 当 `for (i <- 0 until 16)` 走到最后一个槽 `i = 15` 时，`i + 1 until 16` 即 `16 until 16` 是一个**没有任何元素的空集合**；在空集合上调 `.reduce(_ || _)` 会在生成电路时直接报错。加上 `if (laterValidInGroup.isEmpty) True else ...` 后，第 15 槽天然没有更靠后的槽位，直接返回 `True`！
   - 第 185 行 `io.idle := !io.input.valid && !stageValidFlags.asBits.orR`：当入口无待算数据、且 4 层流水线内都已排空时，对外汇报彻底空闲。

---

## 第 5 步：用 Verilator 跑通 4 档模式切换、同列累加与 200 组随机反压测试（手打 `SortReduceSim.scala`）

新建或打开 `src/main/scala/spada/sim/SortReduceSim.scala`，敲入以下 283 行仿真验证代码并保存：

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

// 将 BitonicNetwork 与 4 层 BF16 FlexibleReductionTree 串联成排序归约后端子系统
class SortReduceTop(indexBits: Int = 32, taskBits: Int = 16, adderLatency: Int = 3) extends Component {
  val io = new Bundle {
    val input  = slave(Stream(BitonicInput(indexBits, taskBits)))
    val output = master(Stream(BitonicOutput(indexBits, taskBits)))
    val idle   = out(Bool())
  }
  val bitonic = new BitonicNetwork(indexBits, taskBits)
  val reduce  = new FlexibleReductionTree(indexBits, taskBits, adderLatency)
  bitonic.io.input << io.input
  reduce.io.input  << bitonic.io.output
  io.output        << reduce.io.output
  io.idle          := !bitonic.io.output.valid && reduce.io.idle
}

object SortReduceSim extends App {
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

  def bf16AddGolden(a16: Int, b16: Int): Int = doubleToBf16Ftz(bf16ToDoubleFtz(a16) + bf16ToDoubleFtz(b16))

  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new BitonicNetwork())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new FlexibleReductionTree())
  println("[Verilog] 已生成 generated_verilog/BitonicNetwork.v 与 generated_verilog/FlexibleReductionTree.v")

  case class SlotItem(valid: Boolean, row: Long, col: Long, bf16: Int, task: Int = 0, last: Boolean = false)

  // 软件黄金模型：按 beta 分组 -> 组内按 (task, row, col, src) 升序 -> 同组同位依二叉树左/右顺序求 BF16 和 -> 锚定 last
  def goldenSortReduce(beta: Int, rawSlots: Seq[SlotItem]): Seq[Seq[(Long, Long, Int, Boolean)]] = {
    val groupSpan = 2 * beta
    (0 until 16 by groupSpan).map { base =>
      val validSorted = rawSlots.slice(base, base + groupSpan).zipWithIndex
        .filter(_._1.valid)
        .sortBy { case (e, src) => (e.task, e.row, e.col, base + src) }
        .map { case (e, _) => e }

      // 注意：FlexibleReductionTree 二叉树按自然区间折半先后相加，我们直接在硬件测试中通过构造同值正实数或与硬件树一致顺序对齐
      def reduceRange(slice: IndexedSeq[Option[SlotItem]], l: Int, r: Int, canMerge: Boolean): IndexedSeq[Option[SlotItem]] = {
        val w = r - l
        if (w <= 1) slice
        else {
          val mid = l + w / 2
          val a1  = reduceRange(slice, l, mid, beta >= (w / 4).max(1))
          val a2  = reduceRange(a1, mid, r, beta >= (w / 4).max(1))
          val li  = (l until mid).filter(idx => a2(idx).isDefined).lastOption
          val ri  = (mid until r).filter(idx => a2(idx).isDefined).headOption
          (li, ri) match {
            case (Some(lIdx), Some(rIdx)) if canMerge =>
              val le = a2(lIdx).get
              val re = a2(rIdx).get
              if (le.task == re.task && le.row == re.row && le.col == re.col) {
                val merged = re.copy(bf16 = bf16AddGolden(le.bf16, re.bf16), last = le.last || re.last)
                a2.updated(lIdx, None).updated(rIdx, Some(merged))
              } else a2
            case _ => a2
          }
        }
      }

      // 将分组补齐至 16 槽局部位置并用 4 层二叉树规则归约，完全复刻电路归约次序
      val padded = validSorted.map(Some(_)) ++ Vector.fill(groupSpan - validSorted.length)(None)
      val reduced = reduceRange(padded.toIndexedSeq, 0, groupSpan, beta >= (groupSpan / 2)).flatten
      reduced.zipWithIndex.map { case (e, idx) =>
        val anyLast = reduced.exists(o => o.row == e.row && o.task == e.task && o.last)
        val isLastForKey = !reduced.drop(idx + 1).exists(o => o.row == e.row && o.task == e.task)
        (e.row, e.col, e.bf16, anyLast && isLastForKey)
      }
    }
  }

  // 验证一：BitonicNetwork 四种 beta 抽头局部排序 + 空槽右沉 + 平局保持低 source
  SimConfig.withVerilator.compile(new BitonicNetwork(32, 16)).doSim { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.waitSampling()

    for (betaVal <- Seq(1, 2, 4, 8)) {
      val cols = Seq(9, 3, 5, 1, 8, 8, 2, 7, 12, 4, 6, 0, 11, 2, 10, 1)
      val mask = 0xebff // 故意夹杂空槽 bit10=0, bit12=0 检查空槽右沉
      dut.io.input.valid #= true
      dut.io.input.beta  #= betaVal
      dut.io.input.mask  #= mask
      for (i <- 0 until 16) {
        dut.io.input.items(i).row   #= 0
        dut.io.input.items(i).task  #= 0
        dut.io.input.items(i).col   #= cols(i)
        dut.io.input.items(i).value #= 0x3f80 + i
        dut.io.input.items(i).last  #= false
      }
      dut.clockDomain.waitSampling()
      dut.io.input.valid #= false
      while (!dut.io.output.valid.toBoolean) dut.clockDomain.waitSampling()

      val span = 2 * betaVal
      val gotSources = (0 until 16).filter(i => ((dut.io.output.mask.toInt >> i) & 1) == 1).map(i => (dut.io.output.items(i).col.toLong, dut.io.output.source(i).toInt))
      for (base <- 0 until 16 by span) {
        val groupOut = (base until base + span).map { idx =>
          val v = ((dut.io.output.mask.toInt >> idx) & 1) == 1
          (v, dut.io.output.items(idx).col.toLong, dut.io.output.source(idx).toInt)
        }
        val firstInvalid = groupOut.indexWhere(!_._1)
        if (firstInvalid >= 0) {
          assert(groupOut.drop(firstInvalid).forall(!_._1), s"beta=$betaVal 组内存在空槽未右沉！")
        }
        val expectedGroup = (base until base + span).filter(i => ((mask >> i) & 1) == 1).map(i => (cols(i).toLong, i)).sorted
        val actualGroup   = groupOut.filter(_._1).map(t => (t._2, t._3))
        assert(actualGroup == expectedGroup, s"beta=$betaVal 组$base 排序不一致: got=$actualGroup, exp=$expectedGroup")
      }
      println(f"[BitonicNetwork][beta=$betaVal] 抽头排序与空槽右沉校验通过 (有效项=${gotSources.length})")
      dut.clockDomain.waitSampling()
    }
    println("[PASS] 验证一：BitonicNetwork 四种分组抽头与平局 source 保序断言全部通过！")
  }

  // 验证二与三：SortReduceTop 定向跨空洞/跨组防火墙归约 + 200 组随机压力与反压测试
  SimConfig.withVerilator.compile(new SortReduceTop(32, 16, 3)).doSim { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.waitSampling()

    def runOneBatch(name: String, beta: Int, slots: Seq[SlotItem], verbose: Boolean = false): Unit = {
      dut.io.input.valid #= true
      dut.io.input.beta  #= beta
      var mask = 0
      for (i <- 0 until 16) {
        val s = slots(i)
        if (s.valid) mask |= (1 << i)
        dut.io.input.items(i).row   #= s.row
        dut.io.input.items(i).col   #= s.col
        dut.io.input.items(i).value #= s.bf16
        dut.io.input.items(i).task  #= s.task
        dut.io.input.items(i).last  #= s.last
      }
      dut.io.input.mask #= mask
      dut.clockDomain.waitSampling()
      dut.io.input.valid #= false

      var guard = 0
      while (!dut.io.output.valid.toBoolean) {
        assert(guard < 50, s"$name 归约树超时")
        guard += 1
        dut.clockDomain.waitSampling()
      }

      val span = 2 * beta
      val expGroups = goldenSortReduce(beta, slots)
      val outMask   = dut.io.output.mask.toInt
      val actualGroups = (0 until 16 by span).map { base =>
        (base until base + span).filter(i => ((outMask >> i) & 1) == 1).map { i =>
          (dut.io.output.items(i).row.toLong, dut.io.output.items(i).col.toLong, dut.io.output.items(i).value.toInt, dut.io.output.items(i).last.toBoolean)
        }
      }
      assert(actualGroups == expGroups, s"$name 结果不一致:\n  got=$actualGroups\n  exp=$expGroups")
      if (verbose) {
        val desc = actualGroups.zipWithIndex.map { case (g, gi) =>
          s"G$gi:[${g.map(x => f"(r=${x._1},c=${x._2},v=${bf16ToDoubleFtz(x._3)}%.1f,last=${x._4})").mkString(",")}]"
        }.mkString(" ")
        println(s"[SortReduce][$name][beta=$beta] $desc")
      }
      dut.clockDomain.waitSampling()
    }

    // 定向 Case A：beta=2，组0内 3 个同列 col=5（+1.5, +2.0, +4.5 -> +8.0）跨空洞归约，同时组1内也有 col=5（+3.0）验证防火墙绝不跨组误合！
    val directedBeta2 = Vector(
      SlotItem(true, 0, 5, doubleToBf16Ftz(1.5)),  SlotItem(true, 0, 2, doubleToBf16Ftz(10.0)),
      SlotItem(true, 0, 5, doubleToBf16Ftz(2.0)),  SlotItem(true, 0, 5, doubleToBf16Ftz(4.5), last = true),
      SlotItem(true, 1, 5, doubleToBf16Ftz(3.0)),  SlotItem(true, 1, 9, doubleToBf16Ftz(6.0), last = true)
    ) ++ Vector.fill(10)(SlotItem(false, 0, 0, 0))
    runOneBatch("跨空洞3项累加+组间col=5防火墙", 2, directedBeta2, verbose = true)

    // 定向 Case B：beta=8，16 槽里放入 8 个同键 (row=2, col=11) 通过全部 4 层树一次性归约为 1 项 (+1.0 * 8 = +8.0)
    val directedBeta8 = (0 until 8).map(i => SlotItem(true, 2, 11, doubleToBf16Ftz(1.0), task = 3, last = (i == 0))) ++
      Vector(SlotItem(true, 2, 15, doubleToBf16Ftz(2.5), task = 3)) ++ Vector.fill(7)(SlotItem(false, 0, 0, 0))
    runOneBatch("beta=8全局4层8路极值归约", 8, directedBeta8, verbose = true)

    // 200 组随机输入 + 下游随机反压测试
    val rng = new Random(20261117)
    val valPool = Seq(0x3f80, 0x4000, 0xc000, 0x3fc0, 0xbf80, 0x4040, 0x4080, 0x0000)
    val sentQueue = mutable.Queue[(Int, Seq[SlotItem])]()
    val expectedOutputs = mutable.Queue[Seq[Seq[(Long, Long, Int, Boolean)]]]()
    for (_ <- 0 until 200) {
      val beta = Seq(1, 2, 4, 8)(rng.nextInt(4))
      val slots = (0 until 16).map { _ =>
        if (rng.nextInt(10) < 7) {
          SlotItem(true, rng.nextInt(2), rng.nextInt(5), valPool(rng.nextInt(valPool.length)), task = 0, last = rng.nextInt(5) == 0)
        } else SlotItem(false, 0, 0, 0)
      }
      sentQueue.enqueue((beta, slots))
      expectedOutputs.enqueue(goldenSortReduce(beta, slots))
    }

    var rxCount = 0
    var cyc     = 0
    while (rxCount < 200 && cyc < 3000) {
      val canSend = sentQueue.nonEmpty && rng.nextInt(10) < 7
      if (canSend) {
        val (beta, slots) = sentQueue.head
        dut.io.input.valid #= true
        dut.io.input.beta  #= beta
        var mask = 0
        for (i <- 0 until 16) {
          if (slots(i).valid) mask |= (1 << i)
          dut.io.input.items(i).row   #= slots(i).row
          dut.io.input.items(i).col   #= slots(i).col
          dut.io.input.items(i).value #= slots(i).bf16
          dut.io.input.items(i).task  #= slots(i).task
          dut.io.input.items(i).last  #= slots(i).last
        }
        dut.io.input.mask #= mask
      } else {
        dut.io.input.valid #= false
      }
      dut.io.output.ready #= (rng.nextInt(10) < 7)
      sleep(1)

      if (dut.io.input.valid.toBoolean && dut.io.input.ready.toBoolean) {
        sentQueue.dequeue()
      }
      if (dut.io.output.valid.toBoolean && dut.io.output.ready.toBoolean) {
        val expGroups = expectedOutputs.dequeue()
        val beta      = dut.io.output.beta.toInt
        val span      = 2 * beta
        val outMask   = dut.io.output.mask.toInt
        val actualGroups = (0 until 16 by span).map { base =>
          (base until base + span).filter(i => ((outMask >> i) & 1) == 1).map { i =>
            (dut.io.output.items(i).row.toLong, dut.io.output.items(i).col.toLong, dut.io.output.items(i).value.toInt, dut.io.output.items(i).last.toBoolean)
          }
        }
        assert(actualGroups == expGroups, s"随机第 $rxCount 批不一致!")
        rxCount += 1
      }
      dut.clockDomain.waitSampling()
      cyc += 1
    }
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.waitSampling()
    sleep(1)
    assert(rxCount == 200 && dut.io.idle.toBoolean, s"随机压力测试未排空: rx=$rxCount, idle=${dut.io.idle.toBoolean}")
    println("[PASS] 验证二/三：BitonicNetwork + FlexibleReductionTree 通过全部定向与 200 组随机反压测试！")
  }
}
```

### 点击 `run` 后的实测终端输出

```text
[Verilog] 已生成 generated_verilog/BitonicNetwork.v 与 generated_verilog/FlexibleReductionTree.v
...
[BitonicNetwork][beta=1] 抽头排序与空槽右沉校验通过 (有效项=14)
[BitonicNetwork][beta=2] 抽头排序与空槽右沉校验通过 (有效项=14)
[BitonicNetwork][beta=4] 抽头排序与空槽右沉校验通过 (有效项=14)
[BitonicNetwork][beta=8] 抽头排序与空槽右沉校验通过 (有效项=14)
[PASS] 验证一：BitonicNetwork 四种分组抽头与平局 source 保序断言全部通过！
...
[SortReduce][跨空洞3项累加+组间col=5防火墙][beta=2] G0:[(r=0,c=2,v=10.0,last=false),(r=0,c=5,v=8.0,last=true)] G1:[(r=1,c=5,v=3.0,last=false),(r=1,c=9,v=6.0,last=true)] G2:[] G3:[]
[SortReduce][beta=8全局4层8路极值归约][beta=8] G0:[(r=2,c=11,v=8.0,last=false),(r=2,c=15,v=2.5,last=true)]
[PASS] 验证二/三：BitonicNetwork + FlexibleReductionTree 通过全部定向与 200 组随机反压测试！
[success] elapsed time: 26 s, cache 60%, 12 disk cache hits, 8 onsite tasks
```

### 本段仿真代码与新语法拆解（同时顺带译清终端日志里的简化叫法）

1. **看清日志里的 3 个简化用词（对应第 1 步讲过的原理）**：
   仿真打印文本里出现了`抽头`、`空槽右沉`、`跨空洞`这三个代码简写：其中 `抽头` 就是第 1.2 节图 2 下半区那 4 条按 `beta` 分叉引出的连线；`空槽右沉` 就是第 1.3 节讲的“有效元素挤到左边、空槽全甩到最右边”；`跨空洞` 就是第 2.4 节讲的“前一层加法合并把左边格子清零成空槽之后，下一层越过它继续抓取左边有效数据相加”。
2. **`SortReduceTop` 的 `io.idle` 为何要写成 `!bitonic.io.output.valid && reduce.io.idle`（第 13～25 行）？**：
   `BitonicNetwork` 出口接了一级 `.m2sPipe()` 寄存器。如果最后一批数据刚从排序网出来、正暂存在 `bitonic.io.output` 里等加法树收走，此时加法树里面可能还是空的（`reduce.io.idle == true`）——因此必须把 `bitonic.io.output.valid` 为假也一起算上，才能确保这前后两级拼接起来的电路真正彻底算完排空。
3. **软件黄金模型里的切片重置、填充 `++ Vector.fill` 与递归阈值 `(w / 4).max(1)`（第 70～106 行）**：
   - **`.slice(base, base + groupSpan).zipWithIndex` 与 `base + src`（第 71～73 行）**：`0 until 16 by groupSpan` 按组跨度取出每组起始槽号 `base`（例如 `groupSpan = 4` 时给出 `0, 4, 8, 12`）。注意 `.slice(...)` 切出来的小片段下标永远**从 `0` 重新开始编**，所以后面用 `.sortBy` 按“任务号 → 行号 → 列号 → 原槽号”排序时，必须写 `base + src` 才能还原回整行里真正的 `0..15` 原槽位号！
   - **`Option` 盒子、`++ Vector.fill` 与 `reduceRange` 递归（第 77～100 行）**：
     - `Option[SlotItem]` 表示该格子要么有数据 **`Some(x)`**、要么已被清空为空槽 **`None`**；`.lastOption` 找左半区最靠右有效格（对应硬件 `leftRep`），`.headOption` 找右半区最靠左有效格（对应硬件 `rightRep`）；相加后通过 `.updated(lIdx, None).updated(rIdx, Some(merged))` 把左边清空、把右边覆写成和。
     - 第 82～83 行递归写着 **`beta >= (w / 4).max(1)`**（不是 `w / 2`）：因为第 82 行把区间切半喂给了宽度 `w / 2` 的子区，子区自己的防跨组阈值 `(子宽度 / 2)` 就是 `(w / 2) / 2 = w / 4`；再加上 `.max(1)` 是为了防止最底层 `w = 2` 时 `2 / 4 = 0` 出错，直接兜底为 `1`。
     - 第 100 行 **`++ Vector.fill(groupSpan - validSorted.length)(None)`**：`++` 把两个集合首尾拼起来，把排好序的有效项后面缺失的空位全用 `None` 补满到整组宽度 `groupSpan`；全部算完后用 `.flatten` 一键扔掉所有 `None` 空槽，再用 `.drop(idx + 1).exists(...)` 查后面还有没有同行元素来复刻出口重标 `last`。
4. **验证一（`0xebff`、元组取值 `_._1`、移位读比特 `(mask >> i) & 1` 与 `.toLong`，第 118～148 行）**：
   - `mask = 0xebff` 展开成 16 位二进制是 `1110_1011_1111_1111`，故意把第 `10` 槽（`bit 10 = 0`）和第 `12` 槽（`bit 12 = 0`）设为空槽。
   - **元组字段 `_._1` / `t._2` / `t._3`（第 141～146 行）**：`groupOut` 里存着一个个 3 元组 `(v, col, source)`。在 Scala 里，tuple 的成员编号从 **`._1`** 开始（不是 `0`），`.indexWhere(!_._1)` 中外层的 `_` 代表“当前这一项元组”，`._1` 就是取它的第 1 项布尔值 `v`——全句即在组内寻找**第 1 个无效空槽的下标**，再通过 `.drop(firstInvalid).forall(!_._1)` 断言它后面剩下的位置必须全都是无效空槽。
   - **二进制按位读取 `((... >> idx) & 1) == 1` 与置位 `mask |= (1 << i)`（第 138、243 行）**：`>> idx` 把第 `idx` 个比特右移到最末位，`& 1` 把其他所有高位抹成 `0`，正好取出第 `idx` 槽是 `0` 还是 `1`；反过来写掩码时，`1 << i` 把 `1` 左移到第 `i` 位，`mask |= ...`（即 `mask = mask | ...`）在不影响其他位的前提下把第 `i` 位点亮成 `1`。
   - **为什么 `row / col` 调 `.toLong`，而 `beta / source / value` 调 `.toInt`？** 因为 `row` 和 `col` 是 32 位无符号硬件信号 `UInt(32 bits)`，Scala 的普通 `Int` 有 1 个符号位（最大正数只有 $2^{31}-1$），遇到高位为 `1` 的 32 位索引会变负数；用 64 位的 `.toLong` 可以无损接住全部 32 位无符号数，而 `beta`（4 位）、`source`（4 位）和 BF16（16 位）位宽都不超过 16 位，用 `.toInt` 安全得多。
5. **验证二/三（`Case A/B` 与 200 组随机反压，第 204～281 行）**：
   - `Case A` 证明：3 个同列 `col = 5`（`+1.5, +2.0, +4.5`）越过第 2 槽已清零空槽加出 `+8.0`，同时组 `G1` 的 `col = 5 (+3.0)` 被组边界开关稳稳拦开；
   - `Case B` 证明：`beta = 8` 走穿全部 4 层把 8 个 `+1.0` 加成 `+8.0`，且行尾标记自动从停在前面的 `col = 11` 移交给行末 `col = 15`；
   - 最后用 200 组随机配置 `beta ∈ {1,2,4,8}` 配合每拍 `70%` 随机概率开闭 `output.ready`（模拟下游随机暂停反压），全部结果与软件参考模型逐比特一致且 `dut.io.idle` 拉高排空。

---

## 课后思考与动手小问题（共 3 题）

| 题号 | 你产出什么 / 本题练透什么核心机制 | 在后续整芯哪一处直接派上用场 |
|---|---|---|
| **第 1 题** | 两组带空槽和同列平局的 `BitonicNetwork` 手算输出表 | 理解 `Lab 06` 中 8 颗 `PQueue` 混合批次送入后如何按行按列对齐 |
| **第 2 题** | `beta = 4` 下 8 槽走过 4 层加法树 + 重标 `last` 逐层推演表 | 掌握 `Lab 06` 的 `RowWriter` 如何识别每组最终结果与 `last` 行尾脉冲 |
| **第 3 题（收口动手题）** | 亲手把 `BitonicNetwork` 第 1 轮首尾配对改成普通对齐比较，抓取错排报错并还原重跑 | 巩固 `i ^ (groupWidth - 1)` 首尾配对的作用，并养成改排序逻辑必跑测试的习惯 |

1. **带空槽、跨行混排与同列平局的 `BitonicNetwork` 手算填表题（对应第 1.3、2.2 节与第 3 步）**
   - 设某拍输入 `BitonicInput` 的 `beta = 2`（每组 4 槽），只看前 8 槽（`G0: 0..3`、`G1: 4..7`），且假定全部 `task = 0`：
     - `槽 0`: `mask=1, row=0, col=6`；`槽 1`: `mask=0, row=0, col=1`（无效残留旧数据！）；`槽 2`: `mask=1, row=0, col=4`；`槽 3`: `mask=1, row=0, col=6`
     - `槽 4`: `mask=1, row=1, col=2`；`槽 5`: `mask=1, row=0, col=9`；`槽 6`: `mask=0, row=0, col=0`；`槽 7`: `mask=1, row=1, col=2`
   - 请填出经过 `BitonicNetwork`（取第 2 段分叉口 `Level 1`）后 `G0` 与 `G1` 全部 8 槽的 `(mask, row, col, source)` 期望输出：

   | 输出位置 | `槽 0` | `槽 1` | `槽 2` | `槽 3` (`G0` 末) | `槽 4` (`G1` 首) | `槽 5` | `槽 6` | `槽 7` (`G1` 末) |
   |---|---|---|---|---|---|---|---|---|
   | **期望 `(mask, row, col, source)`** | `?` | `?` | `?` | `?` | `?` | `?` | `?` | `?` |

   - *(自检核对：`G0` 内 `槽 1` 无效被甩到末尾 `槽 3`，有效三项按 `col` 与原槽号 `source` 升序为 **`槽0=(1, 0, 4, src=2)`**、**`槽1=(1, 0, 6, src=0)`**、**`槽2=(1, 0, 6, src=3)`**、**`槽3=(0, 旧数据, src=1)`**（无效槽仍会带着原来的 `src`，但后面只看 `mask=1` 的槽）；`G1` 内因为先比 `row` 再比 `col`，`row=0` 一定排在 `row=1` 前面！两个 `row=1, col=2` 按 `source=4 < 7` 紧跟在后，`槽 6` 无效甩到末尾：**`槽4=(1, 0, 9, src=5)`**、**`槽5=(1, 1, 2, src=4)`**、**`槽6=(1, 1, 2, src=7)`**、**`槽7=(0, 旧数据, src=6)`**。)*

2. **4 个同列连续进 4 层加法树 + 重标 `last` 推演题（对应第 2.4、2.5 节与第 4 步）**
   - 设 `beta = 4`（仅看 `G0` 所在的前 8 槽 `0..7`），经 `BitonicNetwork` 排好后各槽均为有效（前 8 槽掩码全 `1`，即 `8'hFF`）且均属 `row = 1, task = 2`：
     `槽0=(col=3, +1.0, last=F)`、`槽1=(col=8, +1.0, last=T)`、`槽2=(col=8, +2.0, last=F)`、`槽3=(col=8, +3.0, last=F)`、`槽4=(col=8, +4.0, last=F)`、`槽5=(col=12, +5.0, last=F)`、`槽6=(col=12, +2.0, last=F)`、`槽7=(col=15, +9.0, last=F)`。
   - 请填出经过 `FlexibleReductionTree` 各层以及出口重标 `last` 后的有效幸存状态：

   | 阶段 | 组边界开关（`beta=4`） | 关键发生了什么合并（哪两个槽相加？和写入哪一槽？哪个槽被清空成空槽？） | 此时幸存的有效项 `(col, val, last)` |
   |---|---|---|---|
   | **`Level 0` 出口**（`span=2`） | 允许 | `?` | `?` |
   | **`Level 1` 出口**（`span=4`） | 允许 | `?` | `?` |
   | **`Level 2` 出口**（`span=8`） | 允许 | `?` | `?` |
   | **`Level 3` 出口**（`span=16`） | `?` | `?` | `?` |
   | **最终出口重标 `last`** | — | — | `?` |

   - *(自检核对：`Level 0` 中 `[0,1]` 不合，`[2,3]` 相加 `+2.0 + +3.0 = +5.0` 写入 **`槽 3`**（`槽 2` 清空），`[4,5]` 不合，`[6,7]` 不合（`col=12 != 15`）；`Level 1` 中 `[0..3]` 左半最右 `槽 1 (+1.0, last=T)` 跳过已清空的 `槽 2` 与右半最左 `槽 3 (+5.0)` 相加为 `+6.0 (last=T)` 写入 **`槽 3`**（`槽 1` 清空），`[4..7]` 左半最右 `槽 5 (c=12)` 与右半最左 `槽 6 (c=12)` 相加为 `+7.0` 写入 **`槽 6`**（`槽 5` 清空）；`Level 2` 中 `[0..7]` 左半最右 **`槽 3 (c=8, +6.0, last=T)`** 与右半 `[4..7]` 最左 **`槽 4 (c=8, +4.0)`** 相加为 `+10.0 (last=T)` 写入 **`槽 4`**（`槽 3` 清空！）；`Level 3` 因 `beta=4 < 8` 超过组边界禁止合并、原样透传；最终出口检查发现 `row=1, task=2` 在组内 `槽 4` 带着 `last=T`，但整组同行最后 1 个有效槽是 `槽 7 (col=15)`，于是将行尾标记重新标为 **`[(c=3,+1.0,F), (c=8,+10.0,F), (c=12,+7.0,F), (c=15,+9.0,T)]`**！)*

3. **动手实验（收口落点题）：把第 1 轮首尾配对误改成普通对齐比较会发生什么？**
   - 临时打开 `BitonicNetwork.scala`，把第 78 行的 `i ^ (groupWidth - 1)` 改成 `i ^ (groupWidth / 2)`，点击运行 `SortReduceSim`。
   - 对照第 2.1 节的例子，先预判在 `beta = 2`（`groupWidth = 4`）时，输入 `cols = [9, 3, 5, 1, ...]` 经 `Level 0` 排成 `[3, 9, 1, 5, ...]` 后，如果误用 `i ^ 2`（即 `0` 比 `2`、`1` 比 `3`）会错误排出什么顺序？
   - 观察 Verilator 仿真是否在验证一 `beta = 2` 处立刻断言报错并打印错排序列 `[1, 5, 3, 9]`；看懂报错原因后按 `Ctrl + Z` 恢复为 `i ^ (groupWidth - 1)` 并重跑通过全部测试。

---

## 交付自检清单

敲完保存并跑通后，请逐项核对以下 4 条（正文中涉及的所有关键标识符、符号与简写均已紧跟解释完毕）：

1. ☐ `BitonicNetwork.scala` 中 `buildBitonicBlockLevel` 第 1 轮使用的是首尾配对异或 `i ^ (groupWidth - 1)`、`val stepDist = distance` 固定步长，且按 `beta` 从 4 段出口择一接出并经 `.m2sPipe()` 锁存
2. ☐ `FlexibleReductionTree.scala` 中 `leftRep` 正向扫描、`rightRep` 使用 `.reverse` 逆向扫描、`withinSameGroup` 判断 `currentStage.beta >= (spanWidth / 2)`，且出口通过 `currentStage.mask(i) && groupHasLast && isLastValidInGroup` 重标 `last`
3. ☐ 运行 `SortReduceSim` 后，在工程根目录 `generated_verilog/` 下成功生成了 `BitonicNetwork.v` 与 `FlexibleReductionTree.v`
4. ☐ 终端完整打印出 `BitonicNetwork` 4 档模式校验、`Case A`（`G0` 中 3 个 `col=5` 跳过空槽加出 `+8.0` 且 `G1` 被组边界隔开）、`Case B`（`last` 自动转移至 `col=15`）以及 `200` 组随机反压测试全部通过并显示 `[success]`
