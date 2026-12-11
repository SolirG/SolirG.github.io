# Lab 06 · 把最多 8 路有序部分和归并成 1 路有序输出（APE 加法处理单元）

在前面的 `Lab 03`～`Lab 05` 中，你已经搭好了 **MPE**（Multiplication Processing Element，乘法处理单元）的核心算力流水线：每个计算窗口吐出一条**按列号从小到大排好序**的部分和流。但是，当矩阵 $A$ 的某一行很长、包含几十上百个非零元时，一次窗口算不完，MPE 会把同一输出行分成多个窗口，产生**多条各自排好序的部分和流**——相同的列号会分散在不同流里，需要把它们重新合到一起相加。

本章专注把单个 **APE（Addition Processing Element，加法处理单元）** 核心算力模块从零讲透并亲手实现验证：它一口气接收最多 **8 路各自按列号升序排列的部分和流**，先靠“全员到齐闸门 + 3 层 7 颗二选一比较树”每拍挑出全局最小列号，再送入“4 状态顺序累加器”把紧挨在一起的相同列号用你在 `Lab 01` 写好的 `Bf16Add(3)` 逐一合并，最终吐出 **1 路严格升序、已合并完毕且带准确行尾标志 `last` 的输出流**。

> **本章边界说明**：本章只聚焦 **APE 单个核心单元**（比较树、累加器、8 路保序归并顶层及单体仿真），不涉及外部读写封装、任务派发或全局调度器——那些外围系统留到后续章节再接。

---

## 目录

- [手打工作流与运行方式](#手打工作流与运行方式)
- [本章路线图](#本章路线图)
- [第 1 步：搞懂单个 APE 内部三大部件的分工，以及为什么必须“等齐再比”](#第-1-步搞懂单个-ape-内部三大部件的分工以及为什么必须等齐再比)
  - [1.1 为什么算完 MPE 还需要 APE？先看懂多路有序归并全景图](#11-为什么算完-mpe-还需要-ape先看懂多路有序归并全景图)
  - [1.2 部件①：8 格队首暂存与“全员到齐闸门”——为什么绝不许快路抢跑](#12-部件①8-格队首暂存与全员到齐闸门为什么绝不许快路抢跑)
  - [1.3 部件②：3 层 7 颗比较树——怎样每拍挑出最小列号、又只补赢家那一路](#13-部件②3-层-7-颗比较树怎样每拍挑出最小列号又只补赢家那一路)
  - [1.4 部件③：4 状态顺序累加器——同列连加、换列接班与抽干收工](#14-部件③4-状态顺序累加器同列连加换列接班与抽干收工)
- [第 2 步：不写代码，拿真实数字从零算通慢路保序、3 路归并与 3 个防错细节](#第-2-步不写代码拿真实数字从零算通慢路保序3-路归并与-3-个防错细节)
  - [2.1 推演表一：快慢路混在一起时，全员到齐闸门如何一拍不差地拦住乱序](#21-推演表一快慢路混在一起时全员到齐闸门如何一拍不差地拦住乱序)
  - [2.2 推演表二：拿 3 路真实数字从第 1 步手算到最终合并输出](#22-推演表二拿-3-路真实数字从第-1-步手算到最终合并输出)
  - [2.3 必须提前看透的 3 个硬件边界场景（防重送、防丢数、全空收工）](#23-必须提前看透的-3-个硬件边界场景防重送防丢数全空收工)
- [第 3 步：写出 8 路 3 层二叉比较树（手打 ComparatorTree.scala）](#第-3-步写出-8-路-3-层二叉比较树手打-comparatortreescala)
- [第 4 步：写出带 3 拍 BF16 加法器的 4 状态顺序累加器（手打 Accumulator.scala）](#第-4-步写出带-3-拍-bf16-加法器的-4-状态顺序累加器手打-accumulatorscala)
- [第 5 步：用 8 格队首寄存器与全员到齐闸门拼出完整 APE 单元（手打 Ape.scala）](#第-5-步用-8-格队首寄存器与全员到齐闸门拼出完整-ape-单元手打-apescala)
- [第 6 步：用 Verilator 跑通比较树单体、慢路保序与 30 轮 8 路随机反压测试（手打 ApeSim.scala）](#第-6-步用-verilator-跑通比较树单体慢路保序与-30-轮-8-路随机反压测试手打-apesimscala)
- [课后思考与动手小问题（共 3 题）](#课后思考与动手小问题共-3-题)
- [交付自检清单](#交付自检清单)

---

## 手打工作流与运行方式

请在工程目录 `D:\Paper\Spada\Spada_hardware\2026_11_3_code` 下补全以下 **4 个聚焦 APE 单个单元的源文件**：

1. **8 路二叉比较树**：`src/main/scala/spada/ape/ComparatorTree.scala`（第 3 步敲入，86 行）
2. **4 状态 BF16 顺序累加器**：`src/main/scala/spada/ape/Accumulator.scala`（第 4 步敲入，140 行，直接复用你在 `Lab 01` 写好的 `Bf16Add(latency = 3)`）
3. **APE 单单元核心**：`src/main/scala/spada/ape/Ape.scala`（第 5 步敲入，98 行）
4. **APE 独立仿真台**：`src/main/scala/spada/sim/ApeSim.scala`（第 6 步敲入，267 行）

全部敲完保存后，任选一种方式生成 Verilog 并运行 Verilator 硬件仿真：

- **方式 A（推荐）**：在 VS Code 中打开 `ApeSim.scala`，点击 `object ApeSim extends App` 上方的 **`run`**（或在左侧运行面板选中 `ApeSim`）。
- **方式 B（终端命令）**：在工程根目录 `D:\Paper\Spada\Spada_hardware\2026_11_3_code` 下执行：

```powershell
sbt "runMain spada.sim.ApeSim"
```

---

## 本章路线图

| 步骤 | 解决什么具体痛点 | 本步产出 | 和上一步的关系 | 关键 / 转折点 |
|---|---|---|---|---|
| **第&nbsp;1&nbsp;步** | 不明白 8 条有序流为什么要配 8 格队首暂存、3 层比较树和 4 状态累加器 | APE 全景图与三大核心部件的 4 幅带定位标电路图 | 承接 `Lab 05` 排好序的部分和流，进入跨窗口归并阶段 | 看透“快慢路不均时，不装全员到齐闸门必然乱序”的根本原因 |
| **第&nbsp;2&nbsp;步** | 看框图能懂大概，但一到快慢路交错、换列暂存和防重复比较就容易算晕 | 两张完整真实数字推演表与 3 个防错边界分析 | 把第 1 步的结构图落成每一步可手算核对的具体数值 | **思维分水岭**：看懂“1 拍在途锁”为何能防重复加、“下一格暂存位”为何防换列丢数 |
| **第&nbsp;3&nbsp;步** | 需要一个每拍从 8 个队首里选出最小列号、且能安全跳过空路的比较电路 | `ComparatorTree.scala`（86 行，3 层 7 颗二选一比较器） | 把第 1.3 节的 8 路淘汰赛翻译成自动生成 3 层比较树的硬件代码 | 理解 `while + grouped(2)` 递归建树与“全空不死锁”的 `ready` 写法 |
| **第&nbsp;4&nbsp;步** | 比较树吐出的同列元素要进 3 拍 `Bf16Add` 相加，换列时还要防下游反压丢数 | `Accumulator.scala`（140 行，4 状态顺序 BF16 累加器） | 把第 1.4 节和第 2.3 节的 4 状态流转与暂存接班落成电路 | **全章状态机核心**：理清 4 状态切换、锁存抽干脉冲与末尾重置优先级 |
| **第&nbsp;5&nbsp;步** | 需要把 8 路输入流、全员到齐闸门、比较树和累加器稳稳串成一个闭环单元 | `Ape.scala`（98 行，完整 APE 单个核心单元） | 把第 3、4 步写好的两个部件放进第 1.2 节的 8 格队首与闸门框架里 | 看懂 `allUnfinishedHaveHead` 栅栏、`winnerPendingReg` 锁与 5 重排空判据 |
| **第&nbsp;6&nbsp;步** | 很难凭肉眼确认快慢路错拍、全空重启与随机反压下 100% 不丢不重不乱序 | `ApeSim.scala`（267 行，生成 3 份 `.v` 并通过 4 项验证） | 对第 3～5 步搭建的 APE 单元做定向与 30 轮 8 路全开随机压力验证 | 亲眼看到慢 6 拍的第 0 路稳稳保序，以及 30 轮 8 路随机归并逐比特通过 |

> - **一句话总结**：第 1～2 步纯用图和数字讲清 APE 内部三大部件怎么协作（零代码干扰）；第 3～5 步逐个敲出比较树、累加器与 APE 顶层；第 6 步用定向慢路测试和 30 轮随机反压彻底验通。
> - **如果时间紧只盯一步，重点盯第 1.2 节与第 5 步（`Ape.scala`）**——先看透“全员到齐闸门 + 1 拍在途锁”为什么是整个多路归并绝不乱序、绝不重加的命门。

---

## 第 1 步：搞懂单个 APE 内部三大部件的分工，以及为什么必须“等齐再比”

### 1.1 为什么算完 MPE 还需要 APE？先看懂多路有序归并全景图

经过前面 `Lab 03`～`Lab 05` 的学习，我们知道 **MPE** 每次按一个窗口计算，会把窗口内算出的乘积排好序、合并同列，产出一串**按列号从小到大排好序**的部分和。

但如果矩阵 $A$ 的某一行很长，MPE 分 3 次窗口才算完这一行，就会留下 **3 条各自排好序的部分和流**（同一列号分散在不同流里）：
- **第 0 路**：`col=2 (+1.0)` → `col=5 (+3.0)`
- **第 1 路**：`col=2 (+2.0)` → `col=8 (+4.0)`
- **第 2 路**：`col=2 (+4.5)` → `col=8 (-2.0)` → `col=12 (+1.5)`

**APE（Addition Processing Element，加法处理单元）** 干的事非常纯粹：把最多 **8 路各自排好序的部分和流**，合并成 **1 路按列号严格升序、相同列已经加完的最终结果流**：
- **最终输出**：`col=2 (+7.5)` → `col=5 (+3.0)` → `col=8 (+2.0)` → `col=12 (+1.5, 行尾 last=true)`！

因为每条输入流**本来就已经按列号从小到大排好了**，所以全局最小的列号**一定就藏在各条流最排头的那个元素（队首）里**——硬件根本不需要把所有数据全读进大内存重新排序，只要在 APE 内部依次摆好 **3 个部件** 就能像流水线一样边读、边挑最小、边加、边输出（见 **图 1**）：

<svg viewBox="0 0 820 278" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="ape1arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="ape1ora" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto-start-reverse">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#ea580c"/>
    </marker>
  </defs>
  <text x="410" y="20" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 1 · 单个 APE 加法处理单元全景图：3 大核心部件把最多 8 路有序流合并成 1 路输出</text>
  <!-- 左侧：8 路有序输入流 -->
  <rect x="12" y="34" width="150" height="176" rx="6" fill="#ffffff" stroke="#64748b" stroke-width="1.4"/>
  <text x="87" y="52" text-anchor="middle" font-size="9.6" font-weight="bold" fill="#0f172a">最多 8 路已排序输入流</text>
  <text x="87" y="66" text-anchor="middle" font-size="8" fill="#475569">（每路内部按列号升序）</text>
  <rect x="20" y="75" width="134" height="24" rx="4" fill="#eff6ff" stroke="#93c5fd"/>
  <text x="87" y="90" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#1e40af">路 0: c=2(+1), c=5(+3)</text>
  <rect x="20" y="104" width="134" height="24" rx="4" fill="#eff6ff" stroke="#93c5fd"/>
  <text x="87" y="119" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#1e40af">路 1: c=2(+2), c=8(+4)</text>
  <rect x="20" y="133" width="134" height="24" rx="4" fill="#eff6ff" stroke="#93c5fd"/>
  <text x="87" y="148" text-anchor="middle" font-size="8.2" font-weight="bold" fill="#1e40af">路 2: c=2(+4.5), c=8(-2)...</text>
  <rect x="20" y="162" width="134" height="38" rx="4" fill="#f1f5f9" stroke="#cbd5e1" stroke-dasharray="3,2"/>
  <text x="87" y="179" text-anchor="middle" font-size="8.2" fill="#64748b">路 3 ~ 路 7: 空路</text>
  <text x="87" y="193" text-anchor="middle" font-size="7.8" fill="#64748b">（通过完成掩码标为已结束）</text>
  <path d="M 162 122 L 184 122" stroke="#334155" stroke-width="1.8" marker-end="url(#ape1arr)"/>
  <!-- 部件 1：8 格队首暂存 + 全员到齐闸门 -->
  <rect x="188" y="34" width="166" height="176" rx="6" fill="#eff6ff" stroke="#2563eb" stroke-width="1.6"/>
  <text x="271" y="52" text-anchor="middle" font-size="9.8" font-weight="bold" fill="#1e3a8a">部件①：8 格队首暂存</text>
  <text x="271" y="66" text-anchor="middle" font-size="9" font-weight="bold" fill="#1d4ed8">+ 全员到齐闸门</text>
  <rect x="200" y="76" width="142" height="44" rx="4" fill="#ffffff" stroke="#93c5fd"/>
  <text x="271" y="93" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#1e40af">8 格队首寄存器</text>
  <text x="271" y="110" text-anchor="middle" font-size="8" fill="#334155">每路只握住当前最排头 1 项</text>
  <rect x="200" y="126" width="142" height="46" rx="4" fill="#fff7ed" stroke="#fdba74"/>
  <text x="271" y="143" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#9a3412">全员到齐闸门</text>
  <text x="271" y="157" text-anchor="middle" font-size="7.9" fill="#c2410c">未结束的路必须全亮出队首</text>
  <text x="271" y="168" text-anchor="middle" font-size="7.9" fill="#c2410c">才放行，严防快路抢跑!</text>
  <text x="271" y="196" text-anchor="middle" font-size="8" font-weight="bold" fill="#1e3a8a">每次只放 1 批进比较树</text>
  <path d="M 354 122 L 376 122" stroke="#334155" stroke-width="1.8" marker-end="url(#ape1arr)"/>
  <!-- 部件 2：3 层 7 颗比较树 -->
  <rect x="380" y="34" width="152" height="176" rx="6" fill="#fff7ed" stroke="#ea580c" stroke-width="1.6"/>
  <text x="456" y="52" text-anchor="middle" font-size="9.8" font-weight="bold" fill="#9a3412">部件②：3 层比较树</text>
  <text x="456" y="66" text-anchor="middle" font-size="8.6" fill="#c2410c">共 4 + 2 + 1 = 7 颗二选一</text>
  <rect x="392" y="76" width="128" height="58" rx="4" fill="#ffffff" stroke="#fdba74"/>
  <text x="456" y="93" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#9a3412">8 → 4 → 2 → 1 淘汰赛</text>
  <text x="456" y="109" text-anchor="middle" font-size="8" fill="#334155">空路自动判输；有效路按</text>
  <text x="456" y="123" text-anchor="middle" font-size="8" fill="#334155">(task, row, col, 路号) 选最小</text>
  <rect x="392" y="142" width="128" height="32" rx="4" fill="#fef2f2" stroke="#fca5a5"/>
  <text x="456" y="156" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#991b1b">出口 1 拍锁存寄存器</text>
  <text x="456" y="169" text-anchor="middle" font-size="7.8" fill="#b91c1c">送出最小元素 + 赢家路号</text>
  <text x="456" y="196" text-anchor="middle" font-size="8" font-weight="bold" fill="#9a3412">全局严格按升序吐出</text>
  <path d="M 532 122 L 554 122" stroke="#334155" stroke-width="1.8" marker-end="url(#ape1arr)"/>
  <!-- 部件 3：4 状态顺序累加器 -->
  <rect x="558" y="34" width="150" height="176" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.6"/>
  <text x="633" y="52" text-anchor="middle" font-size="9.8" font-weight="bold" fill="#166534">部件③：顺序累加器</text>
  <text x="633" y="66" text-anchor="middle" font-size="8.4" fill="#15803d">同列必相邻，1 颗加法核够用</text>
  <rect x="568" y="76" width="130" height="44" rx="4" fill="#ffffff" stroke="#86efac"/>
  <text x="633" y="93" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#166534">握住当前 (row, col)</text>
  <text x="633" y="109" text-anchor="middle" font-size="8" fill="#334155">同列送去加；换列则吐旧留新</text>
  <rect x="568" y="126" width="130" height="36" rx="4" fill="#fef2f2" stroke="#fca5a5"/>
  <text x="633" y="142" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#991b1b">1 颗 Bf16Add (3 拍)</text>
  <text x="633" y="156" text-anchor="middle" font-size="7.8" fill="#b91c1c">直接复用 Lab 01 加法核</text>
  <text x="633" y="182" text-anchor="middle" font-size="8" font-weight="bold" fill="#15803d">8 路抽干后给末项标</text>
  <text x="633" y="196" text-anchor="middle" font-size="8.2" font-weight="bold" fill="#15803d">last = true 并亮完成灯</text>
  <path d="M 708 122 L 724 122" stroke="#334155" stroke-width="1.8" marker-end="url(#ape1arr)"/>
  <!-- 右侧输出 -->
  <rect x="728" y="54" width="82" height="136" rx="6" fill="#f5f3ff" stroke="#7c3aed" stroke-width="1.5"/>
  <text x="769" y="74" text-anchor="middle" font-size="9" font-weight="bold" fill="#5b21b6">合并输出</text>
  <text x="769" y="98" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#1e293b">c=2 (+7.5)</text>
  <text x="769" y="118" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#1e293b">c=5 (+3.0)</text>
  <text x="769" y="138" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#1e293b">c=8 (+2.0)</text>
  <text x="769" y="158" text-anchor="middle" font-size="8.2" font-weight="bold" fill="#15803d">c=12(+1.5)</text>
  <text x="769" y="174" text-anchor="middle" font-size="7.8" font-weight="bold" fill="#7c3aed">last = true</text>
  <!-- 底部反馈回路：只清空赢家那一格 -->
  <path d="M 456 210 L 456 248 L 271 248 L 271 214" stroke="#ea580c" stroke-width="1.8" stroke-dasharray="5,3" fill="none" marker-end="url(#ape1ora)"/>
  <rect x="285" y="236" width="156" height="22" rx="4" fill="#fff7ed" stroke="#fdba74"/>
  <text x="363" y="250" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#9a3412">反馈赢家路号 → 只补那 1 路！</text>
  <text x="640" y="252" text-anchor="middle" font-size="8.2" fill="#475569">其余 7 路队首纹丝不动，继续等下一轮比大小</text>
</svg>

看清这三个部件的绝妙配合：
- 为什么 APE 只需要 **1 颗 `Bf16Add`**，不像 `Lab 05` 的加法树那样需要 15 颗？因为比较树每一拍最多只吐出 **1 个**当前最小的元素，并且严格按列号升序吐出——所以**所有相同列号的元素必然一个紧挨着一个连续到达累加器**！累加器只要把它们排着队送进 1 颗 `Bf16Add` 累加即可，面积极小！

---

### 1.2 部件①：8 格队首暂存与“全员到齐闸门”——为什么绝不许快路抢跑

硬件里最容易出致命 Bug 的地方，恰恰在最前面的 **部件①**。

现实电路中，8 路输入的数据**绝不是齐刷刷同一拍到达的**：有的路可能命中高速缓存，第 0 拍就亮出了数据；有的路可能遇到缓存缺失或总线拥堵，慢了 6 拍才送到第 1 个数；还有的路本来就是空的（比如本次只合并 3 条流，第 3～7 路根本没数据）。

因此，**绝对不能“谁先到就先拿谁比大小”**！看下面 **图 2** 的红绿对比一眼看破：

<svg viewBox="0 0 820 342" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="ape2arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#64748b"/>
    </marker>
    <marker id="ape2red" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#dc2626"/>
    </marker>
    <marker id="ape2grn" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#16a34a"/>
    </marker>
  </defs>
  <text x="410" y="20" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 2 · 放大部件①：为什么必须装“全员到齐闸门”才能开比？（错法 vs 对法）</text>
  <!-- 顶部定位条 -->
  <rect x="12" y="30" width="796" height="44" rx="6" fill="#f1f5f9" stroke="#94a3b8" stroke-width="1.2"/>
  <text x="24" y="56" font-size="9" font-weight="bold" fill="#334155">当前位置：</text>
  <rect x="92" y="39" width="240" height="26" rx="5" fill="#eff6ff" stroke="#2563eb" stroke-width="2"/>
  <text x="212" y="56" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#1e3a8a">👉 部件①：8 格队首暂存 + 全员到齐闸门</text>
  <path d="M 336 52 L 360 52" stroke="#64748b" stroke-width="1.5" marker-end="url(#ape2arr)"/>
  <rect x="364" y="40" width="180" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="454" y="56" text-anchor="middle" font-size="8.6" fill="#64748b">部件②：3 层 7 颗比较树</text>
  <path d="M 548 52 L 572 52" stroke="#64748b" stroke-width="1.5" marker-end="url(#ape2arr)"/>
  <rect x="576" y="40" width="218" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="685" y="56" text-anchor="middle" font-size="8.6" fill="#64748b">部件③：4 状态顺序累加器</text>
  <!-- 左栏：错误做法 -->
  <rect x="12" y="84" width="390" height="246" rx="6" fill="#fef2f2" stroke="#dc2626" stroke-width="1.4"/>
  <text x="207" y="104" text-anchor="middle" font-size="10.2" font-weight="bold" fill="#991b1b">❌ 错法：谁先到就先拿谁进比较树</text>
  <rect x="24" y="118" width="152" height="44" rx="5" fill="#ffffff" stroke="#dc2626" stroke-dasharray="3,2"/>
  <text x="100" y="136" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#991b1b">第 0 路（慢，堵车 2 拍）</text>
  <text x="100" y="152" text-anchor="middle" font-size="8.2" fill="#b91c1c">第 0 拍空着（其实藏着 col=1!）</text>
  <rect x="24" y="172" width="152" height="44" rx="5" fill="#ffffff" stroke="#2563eb"/>
  <text x="100" y="190" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#1e40af">第 1 路（快，第 0 拍已到）</text>
  <text x="100" y="206" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#0f172a">队首已到：col = 5 (+3.0)</text>
  <path d="M 176 194 L 222 194" stroke="#dc2626" stroke-width="1.8" marker-end="url(#ape2red)"/>
  <rect x="226" y="132" width="162" height="100" rx="5" fill="#fee2e2" stroke="#ef4444"/>
  <text x="307" y="152" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#991b1b">第 0 拍：不等第 0 路</text>
  <text x="307" y="170" text-anchor="middle" font-size="8.4" fill="#b91c1c">直接把 col=5 放进累加器</text>
  <text x="307" y="192" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#991b1b">第 2 拍：第 0 路 col=1 迟到</text>
  <text x="307" y="210" text-anchor="middle" font-size="8.4" fill="#b91c1c">此时 col=5 早就发走了!</text>
  <rect x="24" y="248" width="364" height="68" rx="5" fill="#ffffff" stroke="#dc2626"/>
  <text x="206" y="268" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#991b1b">致命后果：输出变成 [col=5, col=1]！</text>
  <text x="206" y="287" text-anchor="middle" font-size="8.4" fill="#334155">① 列号从大到小彻底乱序，破坏稀疏矩阵行格式；</text>
  <text x="206" y="304" text-anchor="middle" font-size="8.4" fill="#334155">② 如果第 1 路后面还有 col=1，累加器也再合不到一起！</text>
  <!-- 右栏：正确做法 -->
  <rect x="418" y="84" width="390" height="246" rx="6" fill="#f0fdf4" stroke="#16a34a" stroke-width="1.4"/>
  <text x="613" y="104" text-anchor="middle" font-size="10.2" font-weight="bold" fill="#166534">✅ 对法：装上“全员到齐闸门”（绝不抢跑）</text>
  <rect x="430" y="118" width="142" height="44" rx="5" fill="#ffffff" stroke="#f59e0b"/>
  <text x="501" y="136" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#9a3412">第 0 路（慢，未结束）</text>
  <text x="501" y="152" text-anchor="middle" font-size="8.2" fill="#c2410c">第 0~1 拍：未到齐 → 闸门关死!</text>
  <rect x="430" y="172" width="142" height="44" rx="5" fill="#ffffff" stroke="#2563eb"/>
  <text x="501" y="190" text-anchor="middle" font-size="8.6" font-weight="bold" fill="#1e40af">第 1 路（快，已存队首）</text>
  <text x="501" y="206" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#0f172a">col = 5 在格里乖乖等</text>
  <!-- 闸门竖条 -->
  <rect x="582" y="118" width="24" height="98" rx="4" fill="#dcfce7" stroke="#16a34a" stroke-width="1.8"/>
  <text x="594" y="150" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">全</text>
  <text x="594" y="164" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">员</text>
  <text x="594" y="178" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">闸</text>
  <text x="594" y="192" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">门</text>
  <path d="M 606 167 L 626 167" stroke="#16a34a" stroke-width="1.8" marker-end="url(#ape2grn)"/>
  <rect x="630" y="124" width="166" height="92" rx="5" fill="#dcfce7" stroke="#16a34a"/>
  <text x="713" y="144" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#166534">第 2 拍：第 0 路送达 col=1</text>
  <text x="713" y="162" text-anchor="middle" font-size="8.3" fill="#15803d">全 8 路非“有队首”即“已结束”</text>
  <text x="713" y="180" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#166534">闸门瞬间放行比大小!</text>
  <text x="713" y="198" text-anchor="middle" font-size="8.4" fill="#0f172a">稳稳先挑出 col=1，再出 col=5</text>
  <rect x="430" y="248" width="366" height="68" rx="5" fill="#ffffff" stroke="#16a34a"/>
  <text x="613" y="268" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#166534">放行铁律（每一条输入路必须满足二选一）：</text>
  <text x="613" y="288" text-anchor="middle" font-size="8.5" font-weight="bold" fill="#0f172a">“本路队首暂存格里已经有数”  或者  “本路已经明确结束/为空”</text>
  <text x="613" y="305" text-anchor="middle" font-size="8.2" fill="#475569">8 条路全都满足二选一时，才打开闸门把 8 格队首送进比较树！</text>
</svg>

注意看这里面一个特别关键的小细节：**“本路已结束”和“本路队首还有数”可以同时为真！**
- 举个例子：第 0 路只有 1 个元素 `col = 2 (last = true)`。当第 0 拍它被收进第 0 格队首寄存器时，硬件看到 `last = true` 就会立刻给第 0 路打上“**本路已结束（别再找上游要新数了）**”的标记；但此刻 **`col = 2` 还稳稳躺在队首暂存格里等着参加比较**！直到比较树选中并取走它，队首格才清空，第 0 路才彻底退场！

---

### 1.3 部件②：3 层 7 颗比较树——怎样每拍挑出最小列号、又只补赢家那一路

当全员到齐闸门一打开，8 格队首被同时送进 **部件②：3 层二叉比较树**。

它本质上是一场 **8 进 1 淘汰赛**：
- **第 1 层（4 颗二选一比较器）**：`(路0 vs 路1)`、`(路2 vs 路3)`、`(路4 vs 路5)`、`(路6 vs 路7)` → 决出 4 强；
- **第 2 层（2 颗二选一比较器）**：4 强两两捉对 → 决出 2 强；
- **第 3 层（1 颗二选一比较器）**：2 强决战 → 选出唯一的 **本轮最小元素 + 它来自哪一路（赢家路号 `0..7`）**！

每颗二选一比较器比大小遵循和 `Lab 05` 完全一致的两条规矩：
1. **有效永远赢过空路**：哪怕空路里残留着 `col = 0`，只要它是空路就无条件判输；
2. **都有效时，依次按 `task → row → col → 路号 (0..7)` 比谁小**：当两条有效路恰好都是同一个 `(task, row, col)` 时，**编号小的那一路先胜出**——这就保证了所有相同列号严格按 `路 0 → 路 1 → 路 2 → ...` 固定顺序进累加器，浮点加法结果 100% 确定可复现！

看 **图 3** 亲眼走一遍真实 3 路数据（`路0: c=2(+1.0)`、`路1: c=2(+2.0)`、`路2: c=2(+4.5)`、其余 5 路空）的淘汰赛：

<svg viewBox="0 0 820 356" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="ape3arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#475569"/>
    </marker>
    <marker id="ape3ora" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5" markerHeight="5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#ea580c"/>
    </marker>
  </defs>
  <text x="410" y="20" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 3 · 放大部件②：3 层 7 颗比较树 8 进 1 淘汰赛，以及“只补赢家那 1 路”</text>
  <!-- 顶部定位条 -->
  <rect x="12" y="29" width="796" height="44" rx="6" fill="#f1f5f9" stroke="#94a3b8" stroke-width="1.2"/>
  <text x="24" y="55" font-size="9" font-weight="bold" fill="#334155">当前位置：</text>
  <rect x="92" y="39" width="206" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="195" y="55" text-anchor="middle" font-size="8.6" fill="#64748b">部件①：8 格队首 + 全员闸门</text>
  <path d="M 302 51 L 326 51" stroke="#64748b" stroke-width="1.5" marker-end="url(#ape3arr)"/>
  <rect x="330" y="38" width="236" height="26" rx="5" fill="#fff7ed" stroke="#ea580c" stroke-width="2"/>
  <text x="448" y="55" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#9a3412">👉 部件②：3 层 7 颗比较树 (8→4→2→1)</text>
  <path d="M 570 51 L 594 51" stroke="#64748b" stroke-width="1.5" marker-end="url(#ape3arr)"/>
  <rect x="598" y="39" width="196" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="696" y="55" text-anchor="middle" font-size="8.6" fill="#64748b">部件③：4 状态顺序累加器</text>
  <!-- 叶子层 8 路输入 -->
  <text x="86" y="92" text-anchor="middle" font-size="9" font-weight="bold" fill="#1e3a8a">8 格队首输入</text>
  <g font-size="8.4" font-weight="bold">
    <rect x="16" y="100" width="140" height="24" rx="4" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/><text x="86" y="116" text-anchor="middle" fill="#1e40af">路0: c=2 (+1.0) ★</text>
    <rect x="16" y="129" width="140" height="24" rx="4" fill="#eff6ff" stroke="#93c5fd"/><text x="86" y="145" text-anchor="middle" fill="#1e40af">路1: c=2 (+2.0)</text>
    <rect x="16" y="160" width="140" height="24" rx="4" fill="#eff6ff" stroke="#93c5fd"/><text x="86" y="176" text-anchor="middle" fill="#1e40af">路2: c=2 (+4.5)</text>
    <rect x="16" y="189" width="140" height="24" rx="4" fill="#f1f5f9" stroke="#cbd5e1"/><text x="86" y="205" text-anchor="middle" fill="#94a3b8">路3: 空 (无效)</text>
    <rect x="16" y="220" width="140" height="24" rx="4" fill="#f1f5f9" stroke="#cbd5e1"/><text x="86" y="236" text-anchor="middle" fill="#94a3b8">路4: 空 (无效)</text>
    <rect x="16" y="249" width="140" height="24" rx="4" fill="#f1f5f9" stroke="#cbd5e1"/><text x="86" y="265" text-anchor="middle" fill="#94a3b8">路5: 空 (无效)</text>
    <rect x="16" y="280" width="140" height="24" rx="4" fill="#f1f5f9" stroke="#cbd5e1"/><text x="86" y="296" text-anchor="middle" fill="#94a3b8">路6: 空 (无效)</text>
    <rect x="16" y="309" width="140" height="24" rx="4" fill="#f1f5f9" stroke="#cbd5e1"/><text x="86" y="325" text-anchor="middle" fill="#94a3b8">路7: 空 (无效)</text>
  </g>
  <!-- 第 1 层：4 颗比较器 -->
  <text x="246" y="92" text-anchor="middle" font-size="9" font-weight="bold" fill="#9a3412">第 1 层 (4 颗)</text>
  <g stroke="#94a3b8" stroke-width="1.3">
    <line x1="156" y1="112" x2="188" y2="124"/><line x1="156" y1="141" x2="188" y2="128"/>
    <line x1="156" y1="172" x2="188" y2="184"/><line x1="156" y1="201" x2="188" y2="188"/>
    <line x1="156" y1="232" x2="188" y2="244"/><line x1="156" y1="261" x2="188" y2="248"/>
    <line x1="156" y1="292" x2="188" y2="304"/><line x1="156" y1="321" x2="188" y2="308"/>
  </g>
  <rect x="190" y="109" width="114" height="34" rx="5" fill="#fff7ed" stroke="#ea580c" stroke-width="1.5"/>
  <text x="247" y="123" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#9a3412">胜：路0 c=2</text>
  <text x="247" y="137" text-anchor="middle" font-size="7.6" fill="#c2410c">(同列平局选低路)</text>
  <rect x="190" y="169" width="114" height="34" rx="5" fill="#fff7ed" stroke="#fdba74"/>
  <text x="247" y="183" text-anchor="middle" font-size="8.3" font-weight="bold" fill="#9a3412">胜：路2 c=2</text>
  <text x="247" y="197" text-anchor="middle" font-size="7.6" fill="#c2410c">(空路自动判输)</text>
  <rect x="190" y="229" width="114" height="34" rx="5" fill="#f1f5f9" stroke="#cbd5e1"/>
  <text x="247" y="250" text-anchor="middle" font-size="8.3" fill="#94a3b8">空 vs 空 → 空</text>
  <rect x="190" y="289" width="114" height="34" rx="5" fill="#f1f5f9" stroke="#cbd5e1"/>
  <text x="247" y="310" text-anchor="middle" font-size="8.3" fill="#94a3b8">空 vs 空 → 空</text>
  <!-- 第 2 层：2 颗比较器 -->
  <text x="396" y="92" text-anchor="middle" font-size="9" font-weight="bold" fill="#1d4ed8">第 2 层 (2 颗)</text>
  <g stroke="#94a3b8" stroke-width="1.3">
    <line x1="304" y1="126" x2="338" y2="152"/><line x1="304" y1="186" x2="338" y2="160"/>
    <line x1="304" y1="246" x2="338" y2="272"/><line x1="304" y1="306" x2="338" y2="280"/>
  </g>
  <rect x="340" y="138" width="114" height="36" rx="5" fill="#eff6ff" stroke="#2563eb" stroke-width="1.5"/>
  <text x="397" y="153" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#1e40af">胜：路0 c=2</text>
  <text x="397" y="167" text-anchor="middle" font-size="7.6" fill="#1d4ed8">(路0 &lt; 路2 再次胜)</text>
  <rect x="340" y="258" width="114" height="36" rx="5" fill="#f1f5f9" stroke="#cbd5e1"/>
  <text x="397" y="280" text-anchor="middle" font-size="8.3" fill="#94a3b8">空 vs 空 → 空</text>
  <!-- 第 3 层：总决赛 + 1 拍锁存 -->
  <text x="546" y="92" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">第 3 层 (1 颗) + 1 拍锁存</text>
  <g stroke="#94a3b8" stroke-width="1.3">
    <line x1="454" y1="156" x2="486" y2="210"/><line x1="454" y1="276" x2="486" y2="220"/>
  </g>
  <rect x="488" y="182" width="124" height="66" rx="6" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.8"/>
  <text x="550" y="202" text-anchor="middle" font-size="9" font-weight="bold" fill="#166534">唯一冠军输出</text>
  <text x="550" y="220" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#0f172a">c=2 (+1.0)</text>
  <text x="550" y="237" text-anchor="middle" font-size="8.4" font-weight="bold" fill="#ea580c">赢家路号 = 0</text>
  <!-- 右侧两个联动动作 -->
  <path d="M 612 204 L 640 162" stroke="#16a34a" stroke-width="1.6" marker-end="url(#ape3arr)"/>
  <path d="M 612 228 L 640 264" stroke="#ea580c" stroke-width="1.6" marker-end="url(#ape3ora)"/>
  <rect x="644" y="122" width="162" height="74" rx="6" fill="#ffffff" stroke="#16a34a" stroke-width="1.4"/>
  <text x="725" y="142" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#166534">动作 1：交给累加器</text>
  <text x="725" y="160" text-anchor="middle" font-size="8.3" fill="#334155">把 c=2 (+1.0) 送入</text>
  <text x="725" y="176" text-anchor="middle" font-size="8.3" fill="#334155">部件③顺序累加器</text>
  <rect x="644" y="224" width="162" height="92" rx="6" fill="#fff7ed" stroke="#ea580c" stroke-width="1.5"/>
  <text x="725" y="244" text-anchor="middle" font-size="8.8" font-weight="bold" fill="#9a3412">动作 2：只补赢家路 0</text>
  <text x="725" y="263" text-anchor="middle" font-size="8.2" fill="#334155">立刻清空【第 0 格】并通知</text>
  <text x="725" y="279" text-anchor="middle" font-size="8.2" font-weight="bold" fill="#c2410c">路 0 补入下一项 c=5(+3.0)！</text>
  <text x="725" y="298" text-anchor="middle" font-size="8" fill="#64748b">路 1(c=2)、路 2(c=2) 留在原地</text>
</svg>

注意看图 3 最精彩的地方：**这一轮只消耗了赢家第 0 路的 `c=2(+1.0)`，所以只清空第 0 格并让第 0 路补进 `c=5(+3.0)`；第 1 路的 `c=2(+2.0)` 和第 2 路的 `c=2(+4.5)` 稳坐原位不动！** 下一轮再比时，第 1 路的 `c=2(+2.0)` 就会接力胜出，紧接着第 2 路的 `c=2(+4.5)` 胜出——3 个 `c=2` 就像接力棒一样紧挨着鱼贯送进累加器！

---

### 1.4 部件③：4 状态顺序累加器——同列连加、换列接班与抽干收工

比较树吐出的元素流已经保证了**全局严格升序**（相同 `(task, row, col)` 必定紧挨着到来）。但是，你在 `Lab 01` 写好的 BF16 加法器 `Bf16Add(3)` 每次相加都要等 **3 个时钟周期**，而且下游接口随时可能拉低接收开关 `ready` 暂停接收。

因此，**部件③（顺序累加器）** 需要用 **4 个清晰的工作状态**（见 **图 4**）来稳稳处理“等第 1 个数 → 同列连加 → 换列吐旧留新 → 抽干收工”：

<svg viewBox="0 0 820 356" width="100%" xmlns="http://www.w3.org/2000/svg" style="display:block; margin:8px auto; background:#f8fafc; border:1px solid #cbd5e1; border-radius:6px; page-break-inside:avoid;">
  <defs>
    <marker id="ape4arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#334155"/>
    </marker>
    <marker id="ape4red" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#dc2626"/>
    </marker>
    <marker id="ape4grn" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="5.5" markerHeight="5.5" orient="auto">
      <path d="M 0 1 L 10 5 L 0 9 z" fill="#16a34a"/>
    </marker>
  </defs>
  <text x="410" y="20" text-anchor="middle" font-size="11.5" font-weight="bold" fill="#0f172a">图 4 · 放大部件③：顺序累加器的 4 个工作状态流转图</text>
  <!-- 顶部定位条 -->
  <rect x="12" y="29" width="796" height="44" rx="6" fill="#f1f5f9" stroke="#94a3b8" stroke-width="1.2"/>
  <text x="24" y="55" font-size="9" font-weight="bold" fill="#334155">当前位置：</text>
  <rect x="92" y="39" width="198" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="191" y="55" text-anchor="middle" font-size="8.6" fill="#64748b">部件①：8 格队首 + 全员闸门</text>
  <path d="M 294 51 L 318 51" stroke="#64748b" stroke-width="1.5" marker-end="url(#ape4arr)"/>
  <rect x="322" y="39" width="186" height="24" rx="4" fill="#ffffff" stroke="#cbd5e1"/>
  <text x="415" y="55" text-anchor="middle" font-size="8.6" fill="#64748b">部件②：3 层 7 颗比较树</text>
  <path d="M 512 51 L 536 51" stroke="#64748b" stroke-width="1.5" marker-end="url(#ape4arr)"/>
  <rect x="540" y="38" width="256" height="26" rx="5" fill="#ecfdf5" stroke="#16a34a" stroke-width="2"/>
  <text x="668" y="55" text-anchor="middle" font-size="9.2" font-weight="bold" fill="#166534">👉 部件③：4 状态顺序累加器（看这里！）</text>
  <!-- 状态 1：空闲等待 -->
  <rect x="20" y="108" width="166" height="96" rx="8" fill="#f1f5f9" stroke="#475569" stroke-width="1.8"/>
  <text x="103" y="130" text-anchor="middle" font-size="10" font-weight="bold" fill="#0f172a">① 空闲等待</text>
  <text x="103" y="148" text-anchor="middle" font-size="8.3" fill="#334155">手里没有任何元素</text>
  <text x="103" y="165" text-anchor="middle" font-size="8.1" fill="#475569">• 收到第 1 个数 → 进 ②</text>
  <text x="103" y="182" text-anchor="middle" font-size="8.1" fill="#15803d">• 若 8 路全空抽干 →</text>
  <text x="103" y="195" text-anchor="middle" font-size="8.1" font-weight="bold" fill="#15803d">直接亮完成灯 done!</text>
  <!-- 1 -> 2 箭头 -->
  <path d="M 186 146 L 260 146" stroke="#334155" stroke-width="1.8" marker-end="url(#ape4arr)"/>
  <text x="223" y="138" text-anchor="middle" font-size="8" font-weight="bold" fill="#1e40af">收到首项</text>
  <text x="223" y="160" text-anchor="middle" font-size="7.6" fill="#475569">装入当前格</text>
  <!-- 状态 2：握住当前数 -->
  <rect x="266" y="96" width="212" height="114" rx="8" fill="#eff6ff" stroke="#2563eb" stroke-width="2"/>
  <text x="372" y="118" text-anchor="middle" font-size="10.2" font-weight="bold" fill="#1e3a8a">② 握住当前数（看下一数）</text>
  <text x="372" y="136" text-anchor="middle" font-size="8.3" fill="#1d4ed8">手里正握着当前 (row, col) 的部分和</text>
  <text x="372" y="155" text-anchor="middle" font-size="8.2" fill="#991b1b">• 新数坐标相同 → 送加法器进 ③</text>
  <text x="372" y="173" text-anchor="middle" font-size="8.2" fill="#166534">• 新数换列了 → 存入暂存格进 ④</text>
  <text x="372" y="191" text-anchor="middle" font-size="8.2" fill="#9a3412">• 8 路抽干信号来 → 标 last=true 进 ④</text>
  <!-- 2 <-> 3 往返箭头 -->
  <path d="M 478 134 L 580 134" stroke="#dc2626" stroke-width="1.8" marker-end="url(#ape4red)"/>
  <text x="529" y="126" text-anchor="middle" font-size="8" font-weight="bold" fill="#dc2626">同列：送入 Bf16Add</text>
  <path d="M 580 176 L 478 176" stroke="#16a34a" stroke-width="1.8" marker-end="url(#ape4grn)"/>
  <text x="529" y="192" text-anchor="middle" font-size="8" font-weight="bold" fill="#15803d">3 拍出和，更新当前值</text>
  <!-- 状态 3：等待 3 拍加法 -->
  <rect x="586" y="102" width="212" height="96" rx="8" fill="#fef2f2" stroke="#dc2626" stroke-width="1.8"/>
  <text x="692" y="124" text-anchor="middle" font-size="10" font-weight="bold" fill="#991b1b">③ 等待 3 拍 BF16 加法</text>
  <text x="692" y="144" text-anchor="middle" font-size="8.3" fill="#b91c1c">此时暂停接收新输入（ready = 0）</text>
  <text x="692" y="162" text-anchor="middle" font-size="8.2" fill="#334155">静候 Lab 01 的 Bf16Add(3)</text>
  <text x="692" y="179" text-anchor="middle" font-size="8.2" fill="#334155">算完当前值 + 新值后回 ②</text>
  <!-- 2 -> 4 箭头 -->
  <path d="M 352 210 L 352 252" stroke="#16a34a" stroke-width="1.8" marker-end="url(#ape4grn)"/>
  <text x="275" y="232" text-anchor="middle" font-size="8" font-weight="bold" fill="#166534">换列（记住新数）</text>
  <text x="275" y="245" text-anchor="middle" font-size="7.8" fill="#9a3412">或收到抽干（标 last=T）</text>
  <!-- 状态 4：吐出旧结果 -->
  <rect x="284" y="256" width="320" height="84" rx="8" fill="#ecfdf5" stroke="#16a34a" stroke-width="1.8"/>
  <text x="444" y="277" text-anchor="middle" font-size="10" font-weight="bold" fill="#166534">④ 向下游吐出已完成的结果</text>
  <text x="444" y="296" text-anchor="middle" font-size="8.3" fill="#0f172a">等待下游接收开关 ready = 1 成交输出当前格</text>
  <text x="444" y="314" text-anchor="middle" font-size="8.1" fill="#1e40af">• 若刚才记住了暂存新数 → 新数无缝变当前格，回 ②！</text>
  <text x="444" y="329" text-anchor="middle" font-size="8.1" fill="#9a3412">• 若无暂存新数（已抽干） → 回 ① 并拉高完成灯 done！</text>
  <!-- 4 -> 2 无缝接班箭头 -->
  <path d="M 432 256 L 432 214" stroke="#2563eb" stroke-width="1.8" marker-end="url(#ape4arr)"/>
  <text x="512" y="238" text-anchor="middle" font-size="8" font-weight="bold" fill="#1d4ed8">吐完且有暂存新数 → 接班回 ②</text>
  <!-- 4 -> 1 抽干收工箭头 -->
  <path d="M 284 298 L 103 298 L 103 208" stroke="#9a3412" stroke-width="1.8" stroke-dasharray="4,2" fill="none" marker-end="url(#ape4arr)"/>
  <text x="188" y="290" text-anchor="middle" font-size="8" font-weight="bold" fill="#9a3412">最后一项吐完 → 回 ① 亮 done</text>
</svg>

看一眼 **图 4**，顺序累加器的工作逻辑彻底透明了：
- 只要来的还是同一列，就在 **`② 握住当前数` ↔ `③ 等待 3 拍加法`** 之间来回打转，不断把同一列加厚；
- 一旦遇到更大的新列号（或者新行号），立刻说明“手里这一列再也不会有新数来了！”于是先把新来的数放进旁边的**下一格暂存位**，切进 **`④ 吐出旧结果`** 把旧列发给下游；下游一收走，立刻把暂存的新数提拔成当前数、无缝跳回 **`②`**！
- 等到上游 8 条流全部发完、队首全空、比较树也彻底排空后，外部拉高一次**抽干信号**，累加器就把手里攥着的最后一项打上 `last = true`，发完之后回到 **`① 空闲等待`** 并点亮完成灯 `done`！

---

## 第 2 步：不写代码，拿真实数字从零算通慢路保序、3 路归并与 3 个防错细节

### 2.1 推演表一：快慢路混在一起时，全员到齐闸门如何一拍不差地拦住乱序

设本轮开启前 4 条输入流（第 `4..7` 路一开始就在静态完成掩码里标为“已结束”）：
- **第 0 路（极慢，每 6 拍才送出 1 项）**：`c=1 (+1.0)`、`c=4 (+2.0)`
- **第 1 路（快，每拍瞬发）**：`c=1 (+3.0)`、`c=7 (+4.0)`
- **第 2 路（空路，延迟到第 3 拍才动态报“本路为空/结束”）**：无元素
- **第 3 路（快，每拍瞬发）**：`c=4 (+1.5)`、`c=9 (-2.0)`

看硬件按时间一步步怎么拦截快路、等待慢路和动态空路：

| 节拍阶段 | 路 0 队首（慢） | 路 1 队首（快） | 路 2 状态（空） | 路 3 队首（快） | 全员到齐闸门状态 | 本拍发生了什么？ |
|---|---|---|---|---|---|---|
| **第 0 拍** | 空（未结束） | 收到 `c=1(+3.0)` | 空（未报结束） | 收到 `c=4(+1.5)` | **🔒 锁死** | 路 1、3 虽已到达，但路 0、2 既没到也没结束，绝不放行！ |
| **第 1~2 拍** | 仍在路上 | 稳停 `c=1(+3.0)` | 仍在查询中 | 稳停 `c=4(+1.5)` | **🔒 锁死** | 路 1、3 的队首安稳留在暂存格里，入口自动停止再要新数 |
| **第 3 拍** | 仍在路上 | `c=1(+3.0)` | **报“本路已结束”** | `c=4(+1.5)` | **🔒 仍锁死** | 路 2 已满足条件，但路 0 还没到，闸门继续死守！ |
| **第 5 拍** | **收到 `c=1(+1.0)`** | `c=1(+3.0)` | 已结束 | `c=4(+1.5)` | **🔓 全员到齐！** | 8 路非“有数”即“结束”，闸门立刻放行送进比较树！ |
| **第 6 拍** | 比较树胜出 `路0: c=1(+1.0)` | `c=1(+3.0)` 不动 | 已结束 | `c=4(+1.5)` 不动 | **🔒 清空路0等补** | 路 0 队首被取走送进累加器，路 0 再次进入慢等待（等 `c=4`） |
| **第 11 拍** | **收到 `c=4(+2.0)`**（同时标路0结束） | `c=1(+3.0)` | 已结束 | `c=4(+1.5)` | **🔓 再次放行！** | 比较树挑出 **`路1: c=1(+3.0)`**，紧挨着送进累加器与刚才的 `+1.0` 加成 **`+4.0`**！ |
| **后续节拍** | 路 0 仅剩 `c=4(+2.0)` | 路 1 补入 `c=7(+4.0)` | 已结束 | 路 3 含 `c=4(+1.5)`→`c=9(-2.0)` | 依次放行 | 依次吐出 **`c=4(+2.0)`** → **`c=4(+1.5)`**（加成 `+3.5`）→ **`c=7(+4.0)`** → **`c=9(-2.0, last=true)`**！ |

全程哪怕第 0 路慢了整整 6 拍、第 2 路第 3 拍才动态报空，最终输出依然是严丝合缝的 **`[(c=1,+4.0,F), (c=4,+3.5,F), (c=7,+4.0,F), (c=9,-2.0,T)]`**，绝无一次抢跑乱序！

---

### 2.2 推演表二：拿 3 路真实数字从第 1 步手算到最终合并输出

现在手算开启第 `0, 1, 2` 三路（第 `3..7` 路静态标空）的完整 7 次比较与累加过程：
- **第 0 路**：`c=2 (+1.0)`、`c=5 (+3.0, last)`
- **第 1 路**：`c=2 (+2.0)`、`c=8 (+4.0, last)`
- **第 2 路**：`c=2 (+4.5)`、`c=8 (-2.0)`、`c=12 (+1.5, last)`

| 轮次 | 比较前 3 格队首 `[路0 \| 路1 \| 路2]` | 比较树选出赢家（空路判输、平局选低路） | 赢家那一路补入什么？ | 累加器内部动作（当前格 / 加法 / 吐出） | 已吐出的最终结果 |
|---|---|---|---|---|---|
| **第 1 轮** | `[c=2(+1.0) \| c=2(+2.0) \| c=2(+4.5)]` | **路 0：`c=2 (+1.0)`** | 路 0 补入 `c=5 (+3.0)`（并标路0已到尾） | 空闲状态收到首项 → 当前格装入 **`c=2 (+1.0)`** | （暂无） |
| **第 2 轮** | `[c=5(+3.0) \| c=2(+2.0) \| c=2(+4.5)]` | **路 1：`c=2 (+2.0)`** | 路 1 补入 `c=8 (+4.0)`（并标路1已到尾） | 同列 `c=2`！送进 3 拍加法器：`+1.0 + +2.0` → 更新当前格为 **`c=2 (+3.0)`** | （暂无） |
| **第 3 轮** | `[c=5(+3.0) \| c=8(+4.0) \| c=2(+4.5)]` | **路 2：`c=2 (+4.5)`** | 路 2 补入 `c=8 (-2.0)` | 同列 `c=2`！再送进 3 拍加法器：`+3.0 + +4.5` → 更新当前格为 **`c=2 (+7.5)`** | （暂无） |
| **第 4 轮** | `[c=5(+3.0) \| c=8(+4.0) \| c=8(-2.0)]` | **路 0：`c=5 (+3.0)`** | 路 0 已到尾，队首清为空（正式退场） | **换列了（`5 != 2`）！** 先把 `c=5(+3.0)` 存入暂存格 → 吐出 **`(c=2, +7.5, last=F)`** → `c=5(+3.0)` 接班成为当前格 | **`(c=2, +7.5, F)`** |
| **第 5 轮** | `[空 \| c=8(+4.0) \| c=8(-2.0)]` | **路 1：`c=8 (+4.0)`**（平局路1<路2） | 路 1 已到尾，队首清为空（正式退场） | **换列了（`8 != 5`）！** 暂存 `c=8(+4.0)` → 吐出 **`(c=5, +3.0, last=F)`** → `c=8(+4.0)` 接班 | **`(c=5, +3.0, F)`** |
| **第 6 轮** | `[空 \| 空 \| c=8(-2.0)]` | **路 2：`c=8 (-2.0)`** | 路 2 补入 `c=12 (+1.5)`（并标路2已到尾） | 同列 `c=8`！送进 3 拍加法器：`+4.0 + (-2.0)` → 更新当前格为 **`c=8 (+2.0)`** | （暂不吐出） |
| **第 7 轮** | `[空 \| 空 \| c=12(+1.5)]` | **路 2：`c=12 (+1.5)`** | 路 2 已到尾，队首清为空（**全 8 路空！**） | **换列了（`12 != 8`）！** 暂存 `c=12(+1.5)` → 吐出 **`(c=8, +2.0, last=F)`** → `c=12(+1.5)` 接班 | **`(c=8, +2.0, F)`** |
| **抽干收工** | `[空 \| 空 \| 空]`（且 8 路全已结束） | 无新元素，向累加器发**抽干脉冲** | 无需再补 | 累加器给手里最后一格 `c=12(+1.5)` 标 **`last=true`** 并吐出 → 回空闲状态并拉高 `done`！ | **`(c=12, +1.5, T)`** |

注意核对第 1～3 轮的顺序：因为比较树对相同 `c=2` 严格按 `路 0 → 路 1 → 路 2` 吐出，所以加法器固定先算 `1.0 + 2.0 = 3.0`，再算 `3.0 + 4.5 = 7.5`，结果丝毫不乱！

---

### 2.3 必须提前看透的 3 个硬件边界场景（防重送、防丢数、全空收工）

在动手写第 3～5 步代码前，先用白话把 3 个最容易写崩的细节看透：

1. **细节一：为什么比较树入口必须加一把“1 拍在途锁”（一次只放 1 批进比较树）？**
   - 想想看：比较树出口插了 **1 拍锁存寄存器**。假如第 0 拍，全员到齐闸门把 8 格队首放进了比较树，第 0 拍结束时比较树把赢家锁进了出口寄存器；注意此时赢家还没来得及被累加器收走，所以**第 0 格队首还没被清空**！
   - 如果第 1 拍累加器刚好在忙（没收走赢家），而比较树入口没有加“在途锁”，闸门一看“8 格队首还是满的呀”，就会把**一模一样的第 0 格 `c=2 (+1.0)` 第二次送进比较树**！结果同一项被凭空多加一遍！
   - **解法极简**：只要比较树入口刚成交放进 1 批，立刻拉起 1 位“**在途锁**”关闭入口；直到比较树出口把这 1 个赢家交给了累加器、同时清空了赢家那一格队首，才瞬间解锁放行下一批！
2. **细节二：为什么累加器换列时必须多配一个“下一格暂存位”？**
   - 设想累加器手里正握着算完的 `c=2 (+7.5)`，这时比较树递来了新列 `c=5 (+3.0)`。累加器必须先把 `c=2 (+7.5)` 发给下游，才能轮到 `c=5 (+3.0)` 上台。
   - 可是万一这一拍下游刚好暂停接收（`ready = 0`），`c=2 (+7.5)` 发不出去，又已经把 `c=5 (+3.0)` 签收进来了，放哪儿？就放进那个专用的 **下一格暂存位** 里安稳躺着！等下游恢复接收把 `c=2 (+7.5)` 拿走的那一拍，暂存位里的 `c=5 (+3.0)` 直接无缝顶替上位，1 拍气泡都不浪费、1 个数都不丢！
3. **细节三：如何判断整轮任务彻底“抽干”？如果 8 路全空怎么收工？**
   - 要向累加器发“抽干收工信号”，光看“8 路都已结束”还不够！必须 **5 个条件同时成立**：
     1) APE 正处于运行中；
     2) 8 条输入路全都已标记结束；
     3) 8 格队首寄存器已经全部清空（没有留着待比的最后一项）；
     4) 比较树里没有在途未交接的赢家（在途锁已解开）；
     5) 比较树出口寄存器也已空出（最后一位赢家已经真正走进累加器了）！
   - 假如本轮任务刚一启动，8 条输入路全都是空的，这 5 个条件在第 1 拍就瞬间全满足，抽干信号立刻送到正处于**空闲等待**状态的累加器——累加器一看自己手里本来就是空的，就不吐出任何虚假数据，直接拉高完成灯 `done` 通知收工！

---

## 第 3 步：写出 8 路 3 层二叉比较树（手打 `ComparatorTree.scala`）

新建或打开 `src/main/scala/spada/ape/ComparatorTree.scala`，敲入以下 86 行代码并保存：

```scala
package spada.ape

import spinal.core._
import spinal.lib._
import spada.common.SparseElement

// ============================================================================
// ComparatorCandidates / ComparatorWinner / ComparatorCell：APE 比较树数据包
// ============================================================================
case class ComparatorCandidates(radix: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val items = Vec(SparseElement(indexBits, taskBits), radix) // 各输入流的当前队首元素
  val mask  = Bits(radix bits)                               // 各输入路当前是否持有效元素
}

case class ComparatorWinner(radix: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val element     = SparseElement(indexBits, taskBits)                // 本轮胜出的最小元素
  val winnerIndex = UInt(scala.math.max(1, log2Up(radix)) bits)       // 来自第几路（用于精确通知补入下一项）
}

case class ComparatorCell(radix: Int = 8, indexBits: Int = 32, taskBits: Int = 16) extends Bundle {
  val valid   = Bool()
  val element = SparseElement(indexBits, taskBits)
  val index   = UInt(scala.math.max(1, log2Up(radix)) bits)
}

// ============================================================================
// ComparatorTree：APE 多路归并二叉锦标赛比较树（对应论文 §4.2 Figure 4 左上）
// 功能说明：
//   从 radix（默认 8）路升序部分和流的队首元素中，经 log2(radix) = 3 层（共 7 个二选一比较器）
//   每拍选出 (task, row, col, index) 最小的唯一胜者并记录其源路号 winnerIndex。
// ============================================================================
class ComparatorTree(
  val radix: Int = 8,
  indexBits: Int = 32,
  taskBits: Int  = 16
) extends Component {
  require(radix > 0 && isPow2(radix), "比较器树路数 radix 必须是 2 的幂")

  val io = new Bundle {
    val input  = slave(Stream(ComparatorCandidates(radix, indexBits, taskBits)))
    val output = master(Stream(ComparatorWinner(radix, indexBits, taskBits)))
  }

  /** 胜出判定：有效槽永远胜过无效空槽；均有效时按 task -> row -> col -> index 严格升序 */
  def isSmaller(a: ComparatorCell, b: ComparatorCell): Bool = {
    val sameTask = a.element.task === b.element.task
    val sameRow  = a.element.row === b.element.row
    val sameCol  = a.element.col === b.element.col

    val keyLess = (a.element.task < b.element.task) ||
      (sameTask && (a.element.row < b.element.row)) ||
      (sameTask && sameRow && (a.element.col < b.element.col)) ||
      (sameTask && sameRow && sameCol && (a.index < b.index))

    (a.valid && !b.valid) || ((a.valid === b.valid) && keyLess)
  }

  // 第 0 层（叶子层）：将 radix 路候选与各路编号绑定
  var currentLevel: Seq[ComparatorCell] = (0 until radix).map { i =>
    val cell = ComparatorCell(radix, indexBits, taskBits)
    cell.valid   := io.input.mask(i)
    cell.element := io.input.items(i)
    cell.index   := i
    cell
  }

  // 逐层两两晋级归约：8 -> 4 -> 2 -> 1，构建 3 层组合比较树
  while (currentLevel.length > 1) {
    currentLevel = currentLevel.grouped(2).map { pair =>
      val parentCell = ComparatorCell(radix, indexBits, taskBits)
      parentCell := Mux(isSmaller(pair(1), pair(0)), pair(1), pair(0))
      parentCell
    }.toSeq
  }

  val winnerCell     = currentLevel.head
  val selectedStream = Stream(ComparatorWinner(radix, indexBits, taskBits))

  selectedStream.valid       := io.input.valid && winnerCell.valid
  io.input.ready             := selectedStream.ready || !winnerCell.valid
  selectedStream.element     := winnerCell.element
  selectedStream.winnerIndex := winnerCell.index

  // 出口打 1 拍寄存器隔离长比较链与后续 Accumulator 的反压路径
  io.output << selectedStream.m2sPipe()
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **三个数据包与安全位宽 `scala.math.max(1, log2Up(radix))`（第 10～24 行）**：
   - `ComparatorCandidates` 是比较树入口包，装着 `radix`（默认 `8`）个队首元素 `items` 和 8 位有效掩码 `mask`。
   - `ComparatorWinner` 是出口包，除了送出胜出的最小元素 `element`，还带出赢家路号 `winnerIndex`（让外部知道该清空哪一格队首并补数）。
   - **为什么位宽写成 `scala.math.max(1, log2Up(radix)) bits` 而不是直接写 `log2Up(radix) bits`？** 当 `radix = 8` 时 `log2Up(8) = 3` 位（表示 `0..7`）；但万一有人把参数 `radix` 设成 `1`，`log2Up(1)` 会算出 `0`，造出 0 位信号容易引发边界报错。套一层 `scala.math.max(1, ...)` 兜底，保证至少有 `1` 位宽！
2. **编译期防呆检查 `isPow2(radix)`（第 37 行）**：
   - `isPow2(radix)` 是 SpinalHDL 内置的编译期检查函数，判断 `radix` 是不是 `2` 的整数次幂（`1, 2, 4, 8, 16...`），确保下面两两配对建二叉树时每一层都能整除不落单。
3. **胜出判定函数 `isSmaller`（第 45～56 行）**：
   - 复习：`===` 是硬件相等比较，`<` 是无符号小于比较，`&&` / `||` / `!` 是逻辑与/或/非。
   - 第 55 行 `(a.valid && !b.valid) || ((a.valid === b.valid) && keyLess)` 直接把第 1.3 节的两条规则翻成纯组合逻辑：只要 `a` 有效且 `b` 无效，直接判 `a` 胜出（空路永远判输）；两者都有效时按 `task -> row -> col -> index`（路号）依次比小，保证同列平局永远选编号更小的那一路。
4. **用 `while` + `.grouped(2)` 自动搭出 3 层 7 颗二选一比较器（第 59～76 行）**：
   - 第 59～65 行先准备好第 0 层（8 根叶子输入线 `currentLevel`），把每路的有效位、元素和路号 `i`（自动转为 3 位 `UInt`）捆成 `ComparatorCell`。
   - **重点看第 68～74 行**：
     - 这里的 `while (currentLevel.length > 1)` **不是芯片运行时循环**，而是在 Scala 生成 Verilog 时一层一层往上焊电路的连线器：`currentLevel` 长度依次从 `8 -> 4 -> 2 -> 1` 走 3 轮，自动生成 `4 + 2 + 1 = 7` 颗比较器！
     - **`.grouped(2)`**：Scala 集合内置的分组方法，把当前列表每相邻 2 个打包成一对 `pair`（比如 8 个元素切成 `(0,1), (2,3), (4,5), (6,7)` 共 4 对），返回的是一个迭代器，所以最后加 **`.toSeq`** 转回可重复索引的序列 `Seq` 赋给 `currentLevel`。
     - 第 71 行 `Mux(isSmaller(pair(1), pair(0)), pair(1), pair(0))`：如果右边 `pair(1)` 更小就选 `pair(1)` 晋级，否则选 `pair(0)` 晋级。
     - 循环结束后，列表里只剩唯一 1 个冠军，第 76 行用 **`.head`**（取序列第 1 个元素）把它拿出来就是 `winnerCell`。
5. **全空防死锁的 `ready` 与出口 1 拍锁存（第 77～85 行）**：
   - **重点看第 79～80 行**：
     - `selectedStream.valid := io.input.valid && winnerCell.valid`：万一外部误送进一个 `mask` 全 `0`（全空）的候选包，冠军 `winnerCell.valid` 为 `False`，此时绝不能向下游发出虚假的有效输出。
     - `io.input.ready := selectedStream.ready || !winnerCell.valid`：如果整批全是空路（`!winnerCell.valid` 为真），即使下游暂停接收（`selectedStream.ready == False`），入口也直接拉高 `ready` 把这个无效空包当场吞掉，防止整个流水线卡死！
   - 第 85 行 `io.output << selectedStream.m2sPipe()`：在 3 层纯组合比较器出口插 **1 拍 `.m2sPipe()` 寄存器**，切断长组合路径并隔离后面累加器的反压信号。

---

## 第 4 步：写出带 3 拍 BF16 加法器的 4 状态顺序累加器（手打 `Accumulator.scala`）

新建或打开 `src/main/scala/spada/ape/Accumulator.scala`，敲入以下 140 行代码并保存：

```scala
package spada.ape

import spinal.core._
import spinal.lib._
import spada.common.SparseElement
import spada.arithmetic.Bf16Add

// ============================================================================
// Accumulator：APE 顺序同列流式累加器（对应论文 §4.2 Figure 4 左上 Accumulator）
// 工作原理：
//   接收 ComparatorTree 吐出的全局严格非降序稀疏元素流（相同 col 必连续相邻）：
//   - EMPTY       ：等待本轮第 1 个有效元素到来（或直接 flush 空结束）；
//   - HOLD_CURRENT：手里握着当前 (row, col) 累加和，偷看下一元素：
//                   * key 相同 -> 送入 Bf16Add(3) 并进入 WAIT_ADD；
//                   * key 不同 -> 暂存新元素进 nextElemReg，并进入 EMIT_CURRENT 发走旧结果；
//                   * 收到 flush -> 给当前元素打上 last=True 并进入 EMIT_CURRENT；
//   - WAIT_ADD    ：等待 3 级流水 Bf16Add 算出部分和后回 HOLD_CURRENT；
//   - EMIT_CURRENT：向下游写回流输出已合并完毕的元素，若已暂存了 nextElemReg 则无缝切回 HOLD_CURRENT。
// ============================================================================
class Accumulator(
  indexBits: Int        = 32,
  taskBits: Int         = 16,
  val adderLatency: Int = 3
) extends Component {
  require(adderLatency >= 1, "Accumulator 加法器流水级数至少为 1")

  val io = new Bundle {
    val input  = slave(Stream(SparseElement(indexBits, taskBits)))
    val output = master(Stream(SparseElement(indexBits, taskBits)))
    val start  = in(Bool())
    val flush  = in(Bool())
    val done   = out(Bool())
    val idle   = out(Bool())
  }

  object AccState extends SpinalEnum {
    val EMPTY, HOLD_CURRENT, WAIT_ADD, EMIT_CURRENT = newElement()
  }

  val stateReg        = RegInit(AccState.EMPTY)
  val currentElemReg  = Reg(SparseElement(indexBits, taskBits))
  val nextElemReg     = Reg(SparseElement(indexBits, taskBits))
  val hasNextElemReg  = RegInit(False)
  val flushPendingReg = RegInit(False)
  val completedReg    = RegInit(False)

  val bfAdder = new Bf16Add(adderLatency)

  val isSameKey = (io.input.row === currentElemReg.row) &&
    (io.input.task === currentElemReg.task) &&
    (io.input.col === currentElemReg.col)

  def loadIntoCurrent(elem: SparseElement): Unit = {
    currentElemReg.row   := elem.row
    currentElemReg.task  := elem.task
    currentElemReg.col   := elem.col
    currentElemReg.value := elem.value
    currentElemReg.last  := False
  }

  io.input.ready          := False
  io.output.valid         := stateReg === AccState.EMIT_CURRENT
  io.output.payload       := currentElemReg
  bfAdder.io.input.valid  := False
  bfAdder.io.input.a      := currentElemReg.value
  bfAdder.io.input.b      := io.input.value
  bfAdder.io.output.ready := stateReg === AccState.WAIT_ADD
  io.done                 := completedReg
  io.idle                 := stateReg === AccState.EMPTY

  when(io.flush) {
    flushPendingReg := True
  }

  switch(stateReg) {
    is(AccState.EMPTY) {
      io.input.ready := !flushPendingReg && !io.flush && !completedReg
      when(io.input.fire) {
        loadIntoCurrent(io.input.payload)
        stateReg := AccState.HOLD_CURRENT
      }
      when(flushPendingReg || io.flush) {
        completedReg := True
      }
    }

    is(AccState.HOLD_CURRENT) {
      when(flushPendingReg || io.flush) {
        currentElemReg.last := True
        stateReg            := AccState.EMIT_CURRENT
      } otherwise {
        when(isSameKey) {
          bfAdder.io.input.valid := io.input.valid
          io.input.ready         := bfAdder.io.input.ready
          when(io.input.fire) {
            stateReg := AccState.WAIT_ADD
          }
        } otherwise {
          io.input.ready := True
          when(io.input.fire) {
            nextElemReg         := io.input.payload
            hasNextElemReg      := True
            currentElemReg.last := (io.input.row =/= currentElemReg.row) || (io.input.task =/= currentElemReg.task)
            stateReg            := AccState.EMIT_CURRENT
          }
        }
      }
    }

    is(AccState.WAIT_ADD) {
      when(bfAdder.io.output.fire) {
        currentElemReg.value := bfAdder.io.output.payload
        stateReg             := AccState.HOLD_CURRENT
      }
    }

    is(AccState.EMIT_CURRENT) {
      when(io.output.fire) {
        when(hasNextElemReg) {
          loadIntoCurrent(nextElemReg)
          hasNextElemReg := False
          stateReg       := AccState.HOLD_CURRENT
        } otherwise {
          stateReg := AccState.EMPTY
          when(flushPendingReg || io.flush) {
            completedReg := True
          }
        }
      }
    }
  }

  when(io.start) {
    assert(stateReg === AccState.EMPTY, "Accumulator 启动时必须处于 EMPTY 空闲状态")
    stateReg        := AccState.EMPTY
    hasNextElemReg  := False
    flushPendingReg := False
    completedReg    := False
  }
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **枚举状态机定义 `object AccState extends SpinalEnum`（第 36～38 行）**：
   - `SpinalEnum` 是 SpinalHDL 专门定义硬件有限状态机（FSM）状态的枚举基类；`val EMPTY, HOLD_CURRENT, WAIT_ADD, EMIT_CURRENT = newElement()` 一次性声明图 4 里的 4 个状态（分别对应：`① 空闲等待`、`② 握住当前数`、`③ 等待 3 拍加法`、`④ 吐出已完成结果`），工具会自动用 2 位寄存器编码这 4 个状态。
2. **5 组核心状态寄存器与 `Bf16Add(3)` 例化（第 40～59 行）**：
   - `currentElemReg`（当前握住的累加和）、`nextElemReg` + `hasNextElemReg`（第 2.3 节讲的“下一格暂存位”及是否存着新数的标志）、`flushPendingReg`（锁存抽干脉冲的标志，详见第 3 条）、`completedReg`（完成灯 `done` 寄存器）。
   - 第 47 行直接例化你在 `Lab 01` 写好的 `new Bf16Add(adderLatency)`（默认 3 拍）。
   - 第 53～59 行 `def loadIntoCurrent(elem: SparseElement): Unit`：返回值类型 **`Unit`** 表示这个函数不返回数值、只执行连线动作——用来把重复写的 5 行赋值（把新元素装进 `currentElemReg` 并把 `.last` 清零）抽成一个小助手，供 `EMPTY` 和 `EMIT_CURRENT` 两处复用。
3. **为什么要把 `io.flush` 锁存进 `flushPendingReg`（第 71～73 行）？**：
   - 上游发来的 `io.flush`（抽干信号）可能只在某一拍闪一下，而那一拍累加器可能正停在 `WAIT_ADD`（等 3 拍加法）或 `EMIT_CURRENT`（等下游接收旧数）里！如果不用 `when(io.flush) { flushPendingReg := True }` 把这个抽干请求先记在寄存器里，错过那一拍就再也收不了工了！记下来以后，等回到 `HOLD_CURRENT` 或 `EMPTY` 就能稳稳触发收尾。
4. **`switch / is` 4 状态核心跳转与 `=/=` 不等比较（第 75～131 行）**：
   - `switch(stateReg) { is(AccState.EMPTY) { ... } ... }` 是 SpinalHDL 的多路状态分支语法（相当于 Verilog 的 `case` 语句），配合 `when(...) { ... } otherwise { ... }`（条件真走前面、条件假走 `otherwise`）。
   - **看 `HOLD_CURRENT` 里的 3 条岔路（第 87～108 行）**：
     - 收到抽干（`flushPendingReg || io.flush`）：给手里最后一项标 `currentElemReg.last := True`，切去 `EMIT_CURRENT` 吐出；
     - 没抽干且 `isSameKey`（同任务、同行、同列）：把输入直接转接进 `bfAdder.io.input`，握手成交（`io.input.fire`）后切去 `WAIT_ADD` 静等 3 拍和；
     - 没抽干且换列/换行（`otherwise`）：先把新来的元素存入 `nextElemReg`、拉高 `hasNextElemReg := True`，同时看新来的元素是不是换了行或换了任务——`(io.input.row =/= currentElemReg.row) || (io.input.task =/= currentElemReg.task)`（**`=/=`** 是 SpinalHDL 的硬件“不等于”比较符），如果是跨行/跨任务，顺便给旧行最后一项打上 `last = True`，切去 `EMIT_CURRENT` 吐出旧结果！
   - **看 `EMIT_CURRENT` 里的无缝接班与收工（第 117～130 行）**：
     - 下游成功收走旧数（`io.output.fire`）后：如果 `hasNextElemReg` 为真，立刻调 `loadIntoCurrent(nextElemReg)` 把暂存新数扶正并跳回 `HOLD_CURRENT`；否则（没有暂存新数了）回到 `EMPTY`，并在有抽干请求时拉高 `completedReg := True` 点亮完成灯！
5. **为什么 `when(io.start)` 写在整个模块最末尾（第 133～139 行）？**：
   - 利用 SpinalHDL 的 **“后赋值胜出（Last Assignment Wins）”** 规则！把启动复位逻辑放在文件最底部，只要外部拉高 `io.start` 启动新一轮归并，就能无条件覆盖前面所有状态机赋值，把 `stateReg`、`hasNextElemReg`、`flushPendingReg`、`completedReg` 一键清零复位，并用 `assert(stateReg === AccState.EMPTY, ...)` 在仿真时守住“必须在空闲时启动”的纪律。

---

## 第 5 步：用 8 格队首寄存器与全员到齐闸门拼出完整 APE 单元（手打 `Ape.scala`）

新建或打开 `src/main/scala/spada/ape/Ape.scala`，敲入以下 98 行代码并保存：

```scala
package spada.ape

import spinal.core._
import spinal.lib._
import spada.common._

// ============================================================================
// Ape：8 路归并加法处理单元核心（Addition Processing Element，对应论文 Figure 4 左上）
// 核心保序同步机制：
//   1. 为 8 路部分和输入流各配 1 格头寄存器（headSlots）。
//   2. 严格执行全员到齐栅栏 allUnfinishedHaveHead = (headValidReg | streamEndedReg).andR：
//      只有每一条尚未结束的输入流都已拿到了队首元素，才允许启动 ComparatorTree 比大小，
//      彻底杜绝“某路缓存延迟慢了 2 拍，别的路的大列号趁机抢跑进 Accumulator”！
//   3. 每当 ComparatorTree 吐出一个胜出元素，立即按 winnerIndex 清空对应路的 headValid，
//      通知该路补入下一个元素，并同时把胜出元素交由 BF16 3 级流水 Accumulator 累加。
// ============================================================================
class Ape(
  val radix: Int = 8,
  indexBits: Int = 32,
  taskBits: Int  = 16
) extends Component {
  require(radix > 0 && isPow2(radix), "APE 归并路数 radix 必须是 2 的幂")

  val io = new Bundle {
    val inputs        = Vec(slave(Stream(SparseElement(indexBits, taskBits))), radix)
    val start         = in(Bool())
    val inputComplete = in(Bits(radix bits)) // 本就无数据或已达行尾的静态/动态完成掩码
    val output        = master(Stream(SparseElement(indexBits, taskBits)))
    val done          = out(Bool())
    val idle          = out(Bool())
  }

  val activeReg        = RegInit(False)
  val headSlots        = Vec.fill(radix)(Reg(SparseElement(indexBits, taskBits)))
  val headValidReg     = RegInit(B(0, radix bits))
  val streamEndedReg   = RegInit(B(0, radix bits))
  val winnerPendingReg = RegInit(False)

  val comparator  = new ComparatorTree(radix, indexBits, taskBits)
  val accumulator = new Accumulator(indexBits, taskBits, adderLatency = 3)

  // 安全比较铁律：所有未结束的路必须都已亮出队首（否则大列号可能越过迟到的小列号）
  val allUnfinishedHaveHead = (headValidReg | streamEndedReg).andR
  comparator.io.input.valid := activeReg && allUnfinishedHaveHead && headValidReg.orR && !winnerPendingReg
  comparator.io.input.mask  := headValidReg

  when(activeReg) {
    streamEndedReg := streamEndedReg | io.inputComplete
  }

  for (i <- 0 until radix) {
    comparator.io.input.items(i) := headSlots(i)
    io.inputs(i).ready           := activeReg && !headValidReg(i) && !streamEndedReg(i)

    when(io.inputs(i).fire) {
      headSlots(i)    := io.inputs(i).payload
      headValidReg(i) := True
      when(io.inputs(i).last) {
        streamEndedReg(i) := True
      }
    }

    when(comparator.io.output.fire && (comparator.io.output.winnerIndex === i)) {
      headValidReg(i) := False
    }
  }

  when(comparator.io.input.fire)  { winnerPendingReg := True }
  when(comparator.io.output.fire) { winnerPendingReg := False }

  accumulator.io.input.valid := comparator.io.output.valid
  accumulator.io.input.row   := comparator.io.output.element.row
  accumulator.io.input.task  := comparator.io.output.element.task
  accumulator.io.input.col   := comparator.io.output.element.col
  accumulator.io.input.value := comparator.io.output.element.value
  accumulator.io.input.last  := False
  comparator.io.output.ready := accumulator.io.input.ready

  val allStreamsDrained = activeReg && streamEndedReg.andR &&
    !headValidReg.orR && !winnerPendingReg && !comparator.io.output.valid

  accumulator.io.flush := allStreamsDrained
  accumulator.io.start := io.start && !activeReg && accumulator.io.idle
  io.output            << accumulator.io.output
  io.done              := activeReg && accumulator.io.done
  io.idle              := !activeReg && accumulator.io.idle

  when(io.done) {
    activeReg := False
  }
  when(io.start) {
    assert(io.idle, "APE 启动时必须处于完全空闲状态")
    activeReg        := True
    headValidReg     := 0
    streamEndedReg   := io.inputComplete
    winnerPendingReg := False
  }
}
```

### 逐段代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **8 格队首寄存器数组 `Vec.fill` 与位宽常量 `B(0, radix bits)`（第 33～37 行）**：
   - `Vec.fill(radix)(Reg(SparseElement(indexBits, taskBits)))`：**`Vec.fill(n)(构造表达式)`** 会把括号里的表达式执行 `n` 次，造出 `8` 个各自独立的硬件寄存器 `headSlots(0)`～`headSlots(7)`，每格存放对应输入流当前最排头的 1 个元素。
   - `RegInit(B(0, radix bits))`：用 **`B(0, 8 bits)`** 创建 8 位全 `0` 的 `Bits` 初始值，分别追踪“哪几格队首当前装了有效数据（`headValidReg`）”和“哪几条流已经结束/本就为空（`streamEndedReg`）”。
2. **全员到齐闸门与按位运算 `|`、`.andR`、`.orR`（第 43～45 行）**：
   - **`val allUnfinishedHaveHead = (headValidReg | streamEndedReg).andR`**：
     - **`|`** 是按位或（对 `0..7` 每一位分别做逻辑或）：只要第 `i` 路“队首有有效数据” **或者** “本路已经结束/为空”，第 `i` 位就是 `1`！
     - **`.andR`**（归约与，Reduction AND）：把这 8 个比特全部做逻辑与——**只有 8 位全都是 `1`（全员非到即完）时，`allUnfinishedHaveHead` 才为 `True`！** 哪怕只有 1 条慢路还没送到队首、也没报结束，整个闸门就稳稳关死！
   - **`headValidReg.orR`**（归约或，Reduction OR）：检查 8 格队首里**至少还有 1 格装着有效数据**，防止 8 格全空时白白启动比较树。
   - **`!winnerPendingReg`**：第 2.3 节拆解过的“**1 拍在途锁**”！第 68 行当比较树入口一成交就置 `True`，第 69 行等比较树出口把赢家交给累加器后才清 `False`，彻底杜绝同一个队首在 1 拍锁存空窗期里被重复送进比较树算两遍！
3. **只收空槽、识别末项 `last`、只清赢家那一格（第 47～66 行）**：
   - 第 47～49 行 `streamEndedReg := streamEndedReg | io.inputComplete`：支持**动态空路通知**（比如验证三里第 2 路在第 3 拍才拉高 `io.inputComplete(2)` 通知本路无数据，一旦置 `1` 就通过按位或永久记住直到下一轮 `start`）。
   - 第 53 行 `io.inputs(i).ready := activeReg && !headValidReg(i) && !streamEndedReg(i)`：只有 APE 正在运行、且第 `i` 格队首空着、且第 `i` 路还没结束时，才向第 `i` 路请求补入下一个元素。
   - 第 55～61 行：一旦第 `i` 路握手收到新元素，写进 `headSlots(i)` 并点亮 `headValidReg(i) := True`；如果这个元素带着 `io.inputs(i).last == True`，同步拉高 `streamEndedReg(i) := True`（告诉入口别再向第 `i` 路要数据了，但 `headValidReg(i)` 仍为 `True`，让这个最后元素正常参加比较！）。
   - 第 63～65 行：当比较树出口把赢家交接给累加器（`comparator.io.output.fire`）时，只把匹配 `winnerIndex === i` 的那一格 `headValidReg(i)` 清成 `False`！下一拍该路就会自动拉高 `inputs(i).ready` 补入下一项，其余 7 路稳坐不动！
4. **5 重排空判据 `allStreamsDrained` 与任务闭环重启（第 79～97 行）**：
   - 第 79～80 行 `allStreamsDrained` 把第 2.3 节的 5 个条件一个不落全写成逻辑与：`activeReg`（运行中）&& `streamEndedReg.andR`（8 路全结束）&& `!headValidReg.orR`（8 格队首全清空）&& `!winnerPendingReg`（比较树无在途）&& `!comparator.io.output.valid`（比较树出口已空）——全部成立后通过 `accumulator.io.flush` 触发累加器吐出最后一项并拉高 `io.done`！
   - 第 88～97 行：收到 `io.done` 时立刻熄灭 `activeReg := False` 让 APE 回到 `io.idle == True`；下一轮收到 `io.start` 时直接加载新一轮的 `io.inputComplete` 静态空路掩码并清零其余状态，实现零间隔连续复用。

---

## 第 6 步：用 Verilator 跑通比较树单体、慢路保序与 30 轮 8 路随机反压测试（手打 `ApeSim.scala`）

新建或打开 `src/main/scala/spada/sim/ApeSim.scala`，敲入以下 267 行仿真验证代码并保存：

```scala
package spada.sim

import java.nio.file.{Files, Paths}
import scala.collection.mutable
import scala.util.Random
import spinal.core._
import spinal.core.sim._
import spada.ape._

object ApeSim extends App {
  SimEnv.init()

  // 与 Lab 01 Bf16Add(latency = 3) 完全对齐的软件 BF16 FTZ + RNE 参考运算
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

  def bf16AddGolden(a16: Int, b16: Int): Int =
    doubleToBf16Ftz(bf16ToDoubleFtz(a16) + bf16ToDoubleFtz(b16))

  // 软件黄金归并模型：按 (task, row, col, streamIdx) 升序吐出并按序做 BF16 累加
  def goldenMerge(streams: Seq[Seq[(Long, Int)]]): Seq[(Long, Int, Boolean)] = {
    val tagged = streams.zipWithIndex.flatMap { case (seq, sid) =>
      seq.map { case (col, bf16) => (col, sid, bf16) }
    }.sortBy { case (col, sid, _) => (col, sid) }

    val merged = mutable.ArrayBuffer[(Long, Int)]()
    for ((col, _, bf16) <- tagged) {
      if (merged.nonEmpty && merged.last._1 == col) {
        val prev = merged.last._2
        merged(merged.length - 1) = (col, bf16AddGolden(prev, bf16))
      } else {
        merged += ((col, bf16))
      }
    }
    merged.zipWithIndex.map { case ((col, bf16), idx) =>
      (col, bf16, idx == merged.length - 1)
    }.toSeq
  }

  // 1. 生成三个 APE 核心单元的独立 Verilog 文件
  Files.createDirectories(Paths.get("generated_verilog"))
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new ComparatorTree())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new Accumulator())
  SpinalConfig(targetDirectory = "generated_verilog").generateVerilog(new Ape())
  println("[Verilog] 已生成 generated_verilog/ComparatorTree.v、Accumulator.v 与 Ape.v")

  // 2. 验证一：ComparatorTree 8 路单体测试（空路跳过、同列选小编号路、按 row 优先、全空防死锁）
  SimConfig.withVerilator.compile(new ComparatorTree(8, 32, 16)).doSim { dut =>
    dut.clockDomain.forkStimulus(10)
    dut.io.input.valid  #= false
    dut.io.output.ready #= true
    dut.clockDomain.waitSampling()

    // Case 1：仅 0, 2, 5, 7 路有效 (0xa5 = 1010_0101)，其中第 2 路与第 5 路同为最小 col=3，必须选出第 2 路
    dut.io.input.valid #= true
    dut.io.input.mask  #= 0xa5
    val cols1 = Seq(9, 0, 3, 0, 0, 3, 0, 6) // 无效路 1/3/4/6 故意放 col=0 检验空路判输
    for (i <- 0 until 8) {
      dut.io.input.items(i).task  #= 0
      dut.io.input.items(i).row   #= 0
      dut.io.input.items(i).col   #= cols1(i)
      dut.io.input.items(i).value #= 0x3f80 + i
      dut.io.input.items(i).last  #= false
    }
    dut.clockDomain.waitSampling()
    dut.io.input.valid #= false
    while (!dut.io.output.valid.toBoolean) dut.clockDomain.waitSampling()
    assert(dut.io.output.winnerIndex.toInt == 2, s"平局应选路 2，实得 ${dut.io.output.winnerIndex.toInt}")
    assert(dut.io.output.element.col.toLong == 3L, s"胜出列号应为 3，实得 ${dut.io.output.element.col.toLong}")
    dut.clockDomain.waitSampling()

    // Case 2：第 4 路 (row=0, col=9) 必须胜过第 0 路 (row=1, col=1)
    dut.io.input.valid #= true
    dut.io.input.mask  #= 0xff
    for (i <- 0 until 8) {
      dut.io.input.items(i).task  #= 0
      dut.io.input.items(i).row   #= (if (i == 4) 0 else 1)
      dut.io.input.items(i).col   #= (if (i == 4) 9 else 1)
      dut.io.input.items(i).value #= 0x4000
      dut.io.input.items(i).last  #= false
    }
    dut.clockDomain.waitSampling()
    dut.io.input.valid #= false
    while (!dut.io.output.valid.toBoolean) dut.clockDomain.waitSampling()
    assert(dut.io.output.winnerIndex.toInt == 4, s"row=0 应优先于 row=1，实得 ${dut.io.output.winnerIndex.toInt}")
    dut.clockDomain.waitSampling()

    // Case 3：全空输入 (mask = 0)，即使下游暂停 (ready = false) 也应直接吸收不产生假输出
    dut.io.output.ready #= false
    dut.io.input.valid  #= true
    dut.io.input.mask   #= 0x00
    sleep(1)
    assert(dut.io.input.ready.toBoolean, "全空候选时 input.ready 必须拉高防死锁")
    dut.clockDomain.waitSampling()
    dut.io.input.valid #= false
    dut.clockDomain.waitSampling()
    assert(!dut.io.output.valid.toBoolean, "全空候选绝不可产生虚假输出")
    println("[PASS] 验证一：ComparatorTree 空路跳过、平局选低路、行号优先与全空防死锁全部通过！")
  }

  // 3. 验证二 / 三 / 四：完整 Ape 单个核心单元仿真
  SimConfig.withVerilator.compile(new Ape(8, 32, 16)).doSim { dut =>
    dut.clockDomain.forkStimulus(10)
    val rng = new Random(20261122)

    // 通用单轮驱动助手：支持给每一路配置不同延迟间隔、动态空路通知以及下游随机反压
    def runApeRound(
      streams: Seq[Seq[(Long, Int)]],
      staticEmptyMask: Int,
      dynamicEmptyAtCycle: Map[Int, Int] = Map.empty,
      laneInterval: Seq[Int] = Seq.fill(8)(1),
      randomReadyProb: Int = 70,
      randomSendProb: Int = 100
    ): Seq[(Long, Int, Boolean)] = {
      dut.io.start         #= false
      dut.io.inputComplete #= staticEmptyMask
      dut.io.output.ready  #= true
      for (i <- 0 until 8) dut.io.inputs(i).valid #= false
      dut.clockDomain.waitSampling()
      assert(dut.io.idle.toBoolean, "启动新一轮归并前 APE 必须回到 idle 状态")

      dut.io.start #= true
      dut.clockDomain.waitSampling()
      dut.io.start #= false

      val ptrs      = Array.fill(8)(0)
      val cooldown  = Array.tabulate(8)(i => laneInterval(i) - 1)
      val outList   = mutable.ArrayBuffer[(Long, Int, Boolean)]()
      var dynMask   = staticEmptyMask
      var cycles    = 0

      while (!dut.io.done.toBoolean && cycles < 1500) {
        for ((lane, cyc) <- dynamicEmptyAtCycle if cycles >= cyc) {
          dynMask |= (1 << lane)
        }
        dut.io.inputComplete #= dynMask

        for (p <- 0 until 8) {
          val hasMore = ptrs(p) < streams(p).length
          val readyByDelay = cooldown(p) <= 0
          val sendNow = hasMore && readyByDelay && (randomSendProb >= 100 || rng.nextInt(100) < randomSendProb)
          if (sendNow) {
            val (col, bf16) = streams(p)(ptrs(p))
            val isLast      = ptrs(p) == streams(p).length - 1
            dut.io.inputs(p).valid #= true
            dut.io.inputs(p).row   #= 0
            dut.io.inputs(p).task  #= 0
            dut.io.inputs(p).col   #= col
            dut.io.inputs(p).value #= bf16
            dut.io.inputs(p).last  #= isLast
          } else {
            dut.io.inputs(p).valid #= false
          }
        }
        dut.io.output.ready #= (rng.nextInt(100) < randomReadyProb)
        sleep(1)

        for (p <- 0 until 8) {
          if (dut.io.inputs(p).valid.toBoolean && dut.io.inputs(p).ready.toBoolean) {
            ptrs(p) += 1
            cooldown(p) = laneInterval(p) - 1
          } else if (cooldown(p) > 0) {
            cooldown(p) -= 1
          }
        }
        if (dut.io.output.valid.toBoolean && dut.io.output.ready.toBoolean) {
          outList += ((dut.io.output.col.toLong, dut.io.output.value.toInt, dut.io.output.last.toBoolean))
        }
        dut.clockDomain.waitSampling()
        cycles += 1
      }
      assert(dut.io.done.toBoolean, s"APE 归并超时 (cycles=$cycles)")
      for (i <- 0 until 8) dut.io.inputs(i).valid #= false
      dut.io.output.ready #= true
      dut.clockDomain.waitSampling()
      outList.toSeq
    }

    // 验证二：3 路定向同列累加 + 随机反压（与教程第 2.2 节手算表 100% 对应）
    val directedStreams = Seq(
      Seq((2L, 0x3f80), (5L, 0x4040)),                 // 第 0 路: col=2(+1.0), col=5(+3.0)
      Seq((2L, 0x4000), (8L, 0x4080)),                 // 第 1 路: col=2(+2.0), col=8(+4.0)
      Seq((2L, 0x4090), (8L, 0xc000), (12L, 0x3fc0)),  // 第 2 路: col=2(+4.5), col=8(-2.0), col=12(+1.5)
      Seq.empty, Seq.empty, Seq.empty, Seq.empty, Seq.empty
    )
    val out2 = runApeRound(directedStreams, staticEmptyMask = 0xf8, randomReadyProb = 70)
    val exp2 = Seq(
      (2L, doubleToBf16Ftz(7.5), false),
      (5L, doubleToBf16Ftz(3.0), false),
      (8L, doubleToBf16Ftz(2.0), false),
      (12L, doubleToBf16Ftz(1.5), true)
    )
    assert(out2 == exp2, s"验证二输出不一致: got=$out2, exp=$exp2")
    println(s"[Ape][3路同列累加+反压] 输出 = ${out2.map(x => f"(c=${x._1},v=${bf16ToDoubleFtz(x._2)}%.1f,last=${x._3})").mkString(" ")}")
    println("[PASS] 验证二：3 路定向同列累加与随机反压测试通过！")

    // 验证三：极端快慢不均保序栅栏（第 0 路每 6 拍才出 1 项，第 1/3 路每拍瞬发，第 2 路第 3 拍动态报空）+ 全空复用
    val unevenStreams = Seq(
      Seq((1L, 0x3f80), (4L, 0x4000)), // 第 0 路慢路: col=1(+1.0), col=4(+2.0)
      Seq((1L, 0x4040), (7L, 0x4080)), // 第 1 路快路: col=1(+3.0), col=7(+4.0)
      Seq.empty,                       // 第 2 路延迟到第 3 拍才动态报空
      Seq((4L, 0x3fc0), (9L, 0xc000)), // 第 3 路快路: col=4(+1.5), col=9(-2.0)
      Seq.empty, Seq.empty, Seq.empty, Seq.empty
    )
    val out3 = runApeRound(
      unevenStreams,
      staticEmptyMask = 0xf0,
      dynamicEmptyAtCycle = Map(2 -> 3),
      laneInterval = Seq(6, 1, 1, 1, 1, 1, 1, 1),
      randomReadyProb = 80
    )
    val exp3 = goldenMerge(unevenStreams)
    assert(out3 == exp3, s"验证三慢路保序失败: got=$out3, exp=$exp3")
    println(s"[Ape][极端慢路保序+动态空路] 输出 = ${out3.map(x => f"(c=${x._1},v=${bf16ToDoubleFtz(x._2)}%.1f,last=${x._3})").mkString(" ")}")

    // 紧接着测试全 8 路皆空，验证无残留状态直接拉高 done
    val outEmpty = runApeRound(Seq.fill(8)(Seq.empty), staticEmptyMask = 0xff, randomReadyProb = 100)
    assert(outEmpty.isEmpty, s"全空输入应输出空序列，实得 $outEmpty")
    println("[PASS] 验证三：极端快慢不均保序栅栏与全空零输出复用测试通过！")

    // 验证四：30 轮 8 路随机多路归并 + 随机送入间隔 + 随机反压压力测试
    val valPool = Seq(0x3f80, 0x4000, 0xc000, 0x3fc0, 0xbf80, 0x4040, 0x4080, 0x4090)
    for (round <- 0 until 30) {
      var staticMask = 0
      val randStreams = (0 until 8).map { p =>
        val len = rng.nextInt(6) // 0..5 个元素
        if (len == 0) {
          staticMask |= (1 << p)
          Seq.empty[(Long, Int)]
        } else {
          val cols = mutable.SortedSet[Long]()
          while (cols.size < len) cols += rng.nextInt(16).toLong
          cols.toSeq.map(c => (c, valPool(rng.nextInt(valPool.length))))
        }
      }
      val got = runApeRound(randStreams, staticEmptyMask = staticMask, randomReadyProb = 70, randomSendProb = 60)
      val exp = goldenMerge(randStreams)
      assert(got == exp, s"随机第 $round 轮不一致:\n got=$got\n exp=$exp")
    }
    println("[PASS] 验证四：30 轮 8 路全开随机延迟与随机反压压力测试全部逐比特通过！")
  }
}
```

### 点击 `run` 后的实测终端输出

```text
[Verilog] 已生成 generated_verilog/ComparatorTree.v、Accumulator.v 与 Ape.v
...
[PASS] 验证一：ComparatorTree 空路跳过、平局选低路、行号优先与全空防死锁全部通过！
...
[Ape][3路同列累加+反压] 输出 = (c=2,v=7.5,last=false) (c=5,v=3.0,last=false) (c=8,v=2.0,last=false) (c=12,v=1.5,last=true)
[PASS] 验证二：3 路定向同列累加与随机反压测试通过！
[Ape][极端慢路保序+动态空路] 输出 = (c=1,v=4.0,last=false) (c=4,v=3.5,last=false) (c=7,v=4.0,last=false) (c=9,v=-2.0,last=true)
[PASS] 验证三：极端快慢不均保序栅栏与全空零输出复用测试通过！
[PASS] 验证四：30 轮 8 路全开随机延迟与随机反压压力测试全部逐比特通过！
[success] elapsed time: 15 s, cache 65%, 13 disk cache hits, 7 onsite tasks
```

### 本段仿真代码与新语法拆解（紧跟源码核对每一个陌生符号）

1. **软件参考归并模型 `goldenMerge` 中的 `.flatMap` 与 `mutable.ArrayBuffer`（第 46～63 行）**：
   - **`.flatMap`**：先像 `.map` 一样把 8 条输入流各自转成带路号 `(col, sid, bf16)` 的列表，再自动把 8 个小列表**拍扁合并成 1 条大列表**；紧接着 `.sortBy { case (col, sid, _) => (col, sid) }` 按 `(列号, 路号)` 升序排好——与硬件比较树选出的吐出顺序 100% 一致！
   - **`mutable.ArrayBuffer`**：Scala 的可变动态数组（类似 C++ 的 `std::vector` 或 Python 的 `list`），支持用 `+=` 往末尾追加新列，也支持在列号相同时用 `merged(merged.length - 1) = ...` 原地更新末尾累加和（严格按从左到右的 BF16 舍入顺序，与硬件逐比特对齐）。
2. **十六进制掩码 `0xa5`、`0xf8`、`0xf0`、`0xff` 怎么一眼看懂（第 79、215、234、245 行）？**：
   - 1 位十六进制 = 4 位二进制（低位对应第 0 路，高位对应第 7 路）：
     - `0xa5` = `1010_0101` → 第 `0, 2, 5, 7` 位为 `1`（开启这 4 路）；
     - `0xf8` = `1111_1000` → 第 `3..7` 位为 `1`（标记 `3..7` 路静态为空，只开 `0, 1, 2` 三路）；
     - `0xf0` = `1111_0000` → 第 `4..7` 位为 `1`（只开 `0..3` 四路）；
     - `0xff` = `1111_1111` → 全 8 位为 `1`（测试 8 路全空零输出直接收工）。
3. **通用单轮驱动函数 `runApeRound` 中的默认参数、`Array.tabulate` 与 `Map` 过滤循环（第 129～203 行）**：
   - **`dynamicEmptyAtCycle: Map[Int, Int] = Map.empty`**：`Map[Int, Int]` 是键值对查表结构（例如 `Map(2 -> 3)` 表示“第 `2` 路等到第 `3` 拍才动态报空”），默认给空表 `Map.empty`；下方 `for ((lane, cyc) <- dynamicEmptyAtCycle if cycles >= cyc)` 带 **`if` 守卫条件**，只有当前拍数达到约定节拍 `cyc` 时，才执行 `dynMask |= (1 << lane)` 把对应路在 `inputComplete` 里置 `1`。
   - **`Array.tabulate(8)(i => laneInterval(i) - 1)`**：创建长度为 `8` 的数组，并用下标 `i` 初始化每个元素的倒计时 `cooldown(i)`，用来在验证三里精确制造“第 0 路每 6 拍才出 1 个数、第 1/3 路每拍瞬发”的极端快慢不均场景。
   - **`sleep(1)`（第 184 行）**：在仿真里先推进 1 个最小仿真时间刻度，让刚写进去的 `valid`、`ready` 经过纯组合逻辑传稳，再去读 `inputs(p).ready.toBoolean` 和 `output.valid.toBoolean` 判断这一拍到底有没有握手成交。
4. **验证四里的有序去重集合 `mutable.SortedSet[Long]()`（第 256 行）**：
   - 每一条送进 APE 的输入流内部都必须严格按列号升序且列号不重复；`SortedSet` 会自动帮你**去重并从小到大排好序**，再随机配对 BF16 数值送进 8 路做 30 轮全随机压力测试。

---

## 课后思考与动手小问题（共 3 题）

| 题号 | 你产出什么 / 本题练透什么核心机制 | 在后续整芯哪一处直接派上用场 |
|---|---|---|
| **第 1 题** | 4 路含空路、同列平局与正负抵消的 APE 手算归并表 | 确认多路归并输出中“正负相加得 `0.0` 仍正常输出”以及平局保序规矩 |
| **第 2 题** | 顺序累加器 4 状态逐拍流转推演表（含 3 拍加法与换列暂存） | 彻底吃透带多周期浮点算术核的状态机握手与反压接班写法 |
| **第 3 题（收口动手题）** | 临时删掉 `Ape.scala` 里的 `!winnerPendingReg` 锁，观察 Verilator 抓出重复累加 Bug 并还原重跑 | 深刻记住“1 拍流水级联必须配在途锁”的硬件防重原则 |

1. **4 路含空路、同列平局与正负抵消的 APE 手算填表题（对应第 1.3、2.2 节）**
   - 设开启第 `0, 1, 2, 3` 四路（第 `4..7` 路静态为空，`task=0, row=0`）：
     - `路 0`：`c=4 (+2.0)`、`c=9 (+1.5, last)`
     - `路 1`：空路（一开始即标记结束）
     - `路 2`：`c=1 (+3.0)`、`c=4 (-2.0, last)`
     - `路 3`：`c=4 (+5.0)`、`c=9 (+2.5, last)`
   - 请填出 6 次比较树胜出顺序（`赢家路号, col, val`）以及最终 APE 输出序列（含 `last`）：

   | 比较轮次 | 第 1 轮 | 第 2 轮 | 第 3 轮 | 第 4 轮 | 第 5 轮 | 第 6 轮 |
   |---|---|---|---|---|---|---|
   | **比较树胜出 `(路号, col, val)`** | `?` | `?` | `?` | `?` | `?` | `?` |

   - *(自检核对：比较树严格按 `(col, 路号)` 升序吐出：**`(路2, c=1, +3.0)` → `(路0, c=4, +2.0)` → `(路2, c=4, -2.0)` → `(路3, c=4, +5.0)` → `(路0, c=9, +1.5)` → `(路3, c=9, +2.5)`**；累加器对 `c=4` 依次算 `(+2.0 + -2.0) = 0.0` 再 `+5.0 = +5.0`，最终输出为 **`[(c=1, +3.0, F), (c=4, +5.0, F), (c=9, +4.0, T)]`**！思考：如果路 3 没有 `c=4(+5.0)`，累加器会原样输出 `(c=4, 0.0, F)`，不会自行删零。)*

2. **顺序累加器 4 状态流转手算题（对应第 1.4、2.3 节与第 4 步）**
   - 假设比较树依次送来 3 个元素 `(c=3, +1.5)` → `(c=3, +2.5)` → `(c=7, +4.0)`，随后发来 `flush = True`（设下游始终 `ready = 1`）。请填出每阶段结束时累加器的 `(状态, currentElemReg, nextElemReg, 是否输出, done)`：

   | 触发事件 | 跳转后状态 | 当前格 `currentElemReg` | 暂存格 `nextElemReg`（`hasNext`） | 本拍是否向下游输出？ | `done` |
   |---|---|---|---|---|---|
   | 收到 `(c=3, +1.5)` | `?` | `?` | 无 (`F`) | 否 | `0` |
   | 收到 `(c=3, +2.5)` | `?` | 等待加法更新 | 无 (`F`) | 否 | `0` |
   | 3 拍后 `Bf16Add` 吐出 `+4.0` | `?` | `?` | 无 (`F`) | 否 | `0` |
   | 收到换列 `(c=7, +4.0)` | `?` | `?` | `?` | `?` | `0` |
   | 下游收走旧列 `c=3` | `?` | `?` | 无 (`F`) | 是：`(c=3, +4.0, F)` | `0` |
   | 收到 `flush = True` 并由下游收走 | `?` | — | 无 (`F`) | `?` | `?` |

   - *(自检核对：依次经历 **`EMPTY → HOLD_CURRENT (c=3,+1.5)` → `WAIT_ADD` → `HOLD_CURRENT (c=3,+4.0)` → 收到 `c=7` 存入 `nextElemReg=(c=7,+4.0), hasNext=T` 并进 `EMIT_CURRENT` → 下游收走 `(c=3,+4.0,F)` 后无缝接班回 `HOLD_CURRENT (c=7,+4.0)` → 收到 `flush` 标 `last=T` 进 `EMIT_CURRENT` 吐出 `(c=7,+4.0,T)` → 回 `EMPTY` 并拉高 `done = 1`**！)*

3. **动手实验（收口落点题）：把 `Ape.scala` 里的“1 拍在途锁 `!winnerPendingReg`”删掉会发生什么？**
   - 临时打开 `Ape.scala`，把第 44 行的 `&& !winnerPendingReg` 删掉（保留前面三个条件），点击运行 `ApeSim`。
   - 先预判：验证二里第 0 路的 `c=2 (+1.0)` 刚送进 1 拍锁存比较树、还没来得及被清空，下一拍又被放进比较树一次，会导致 `c=2` 的最终和比 `7.5` 多出什么？
   - 观察 Verilator 是否立刻在验证二断言报错（看到多加出来的错值）；看懂后按 `Ctrl + Z` 恢复 `&& !winnerPendingReg` 并重跑全部通过。

---

## 交付自检清单

敲完保存并跑通后，请逐项核对以下 4 条（正文中涉及的所有关键标识符与新语法均已紧跟解释完毕）：

1. ☐ `ComparatorTree.scala` 使用 `while + grouped(2)` 搭出 3 层 7 颗比较器，空路判输、平局选小编号路，且出口接了 1 拍 `.m2sPipe()` 寄存器
2. ☐ `Accumulator.scala` 完整实现 `EMPTY / HOLD_CURRENT / WAIT_ADD / EMIT_CURRENT` 4 状态机，复用了 `Lab 01` 的 `Bf16Add(3)`，具备 `nextElemReg` 换列暂存与 `flushPendingReg` 锁存
3. ☐ `Ape.scala` 完整实现 `allUnfinishedHaveHead` 全员到齐闸门、`winnerPendingReg` 在途锁与 `allStreamsDrained` 5 重排空触发抽干
4. ☐ 运行 `ApeSim` 后，在 `generated_verilog/` 下成功生成 `ComparatorTree.v`、`Accumulator.v` 与 `Ape.v`，终端完整打印验证一～验证四全部 `[PASS]` 并显示 `[success]`
