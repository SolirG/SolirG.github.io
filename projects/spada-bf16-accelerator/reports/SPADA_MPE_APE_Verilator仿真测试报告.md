# SPADA MPE / APE 硬件模块 Verilator 功能仿真测试报告

> **报告用途**：SpinalHDL RTL 阶段性功能验证与仿真测试归档  
> **测试对象**：SPADA 稀疏矩阵乘法加速器核心计算单元 —— MPE（Multiplication Processing Element，7 个核心模块 + 1 个公共基础队列）与 APE（Addition Processing Element，3 个核心模块）  
> **工程路径**：`./`（`projects/spada-bf16-accelerator`）  
> **仿真工具链**：SpinalHDL（Scala RTL）+ Verilator C++ 周期精确仿真  
> **测试执行时间**：2026-11-23 13:33:49（UTC+8）  
> **总体结论**：**5/5 套 Verilator 仿真台全部通过（退出码均为 0），10/10 份核心模块 Verilog 全部当次重新生成且功能、时序握手与 BF16 数值逐比特 100% 对齐，零错误、零失败。**

---

## 一、测试总览与通过率看板

### 1.1 核心验证指标汇总

| 指标项 | 实测结果 | 说明 |
| :--- | :--- | :--- |
| 仿真测试台通过数 / 总数 | **5 / 5（100%）** | 全部返回 `exit_code = 0`，无任何报错或告警失败项 |
| 覆盖硬件核心模块数 | **10 / 10（100%）** | 7 个 MPE 核心模块 + 3 个 APE 核心模块（另含基础构件 `DualPeekFifo`） |
| 核心 Verilog 生成与刷新率 | **10 / 10（100%）** | 全部 10 份核心 `.v` 文件均在本次仿真流程中重新生成并存在 |
| 10 份核心 RTL 总规模 | **36,708 行 / 2,753,931 字节（约 2.63 MB）** | 涵盖纯组合、单拍流水、多级弹性流水与状态机模块 |
| 全套仿真总耗时 | **103.91 s** | 含 SpinalHDL RTL 综合、Verilator C++ 编译与全量周期精确仿真 |
| 显式仿真断言点总数 | **50 处**（外加 3 处 RTL 内部纪律断言） | 单次回归动态执行 **> 2,200 次** 周期级/批次级/任务级黄金比对 |
| 实测错误 / 失败数 | **0** | `all_sims_passed = true`，`missing_verilog = []` |

### 1.2 系统数据流与测试台覆盖边界

```mermaid
flowchart LR
  subgraph MPE_F["MPE 前端 (BFetcherSim / PairMultiplySim)"]
    BF["BFetcher (含 DualPeekFifo)"] --> PSA["PairSortArray (相邻双通道 4 选 2)"]
    PSA --> ML["MultiplyLane (3 级 Bf16Mul)"]
  end

  subgraph MPE_M["MPE 中端 (PQueueThresholdSim)"]
    PQ["PQueue (8 槽环形队列)"] <--> GT["GroupThreshold (4 档阈值门控)"]
  end

  subgraph MPE_B["MPE 后端 (SortReduceSim)"]
    BN["BitonicNetwork (4 级 80 比较器)"] --> FRT["FlexibleReductionTree (4 层 15 核 Bf16Add)"]
  end

  subgraph APE_U["APE 归并单元 (ApeSim)"]
    CT["ComparatorTree (8 路 3 层比较树)"] --> ACC["Accumulator (4 状态 BF16 累加器)"]
  end

  ML --> PQ
  PQ --> BN
  FRT -. "多路有序部分和流" .-> CT
```

### 1.3 10 个 MPE / APE 硬件模块全覆盖映射表

| 序号 | 模块名 | 所属子系统 | 核心功能与架构定位 | 所属仿真台 | 验证覆盖形态 | 测试状态 |
| :---: | :--- | :--- | :--- | :--- | :--- | :---: |
| 1 | `BFetcher` | MPE 前端 | 稀疏矩阵 B 单行保序读取器（64-bit 单字解包、3 状态一问一答、内嵌 `DualPeekFifo`） | `BFetcherSim`、`PairMultiplySim` | 单体全功能 + `TwoLaneFrontEnd` 闭环联调 | **PASS** |
| 2 | `PairSortArray` | MPE 前端 | 相邻双通道共享比较选择器（支持全局 4 选 2 算力借用与跨组退回独立 2×2 选 1） | `PairMultiplySim` | 5 组定向/反压单体 + `TwoLaneFrontEnd` 联调 | **PASS** |
| 3 | `MultiplyLane` | MPE 前端 | 弹性同步 BF16 乘法流水线（3 级 `Bf16Mul` + 等长元数据陪跑 + Fork/Join 互锁） | `PairMultiplySim` | 300 组随机反压单体 + `TwoLaneFrontEnd` 联调 | **PASS** |
| 4 | `GroupThreshold` | MPE 中端 | Algorithm 2 分组安全阈值计算器（纯组合，支持 $\alpha\times\beta=8$ 四档窗口 min 归约） | `PQueueThresholdSim` | 4 档分组/隔离单体 + `TwoPQueueGroupTop` 联调 | **PASS** |
| 5 | `PQueue` | MPE 中端 | 8 槽环形指针安全阈值门控队列（33 位含 $+\infty$ 边界、严格小于弹出、反压锁存） | `PQueueThresholdSim` | 环形回绕反压单体 + `TwoPQueueGroupTop` 联调 | **PASS** |
| 6 | `BitonicNetwork` | MPE 后端 | 可重构 4 级双调排序网络（80 颗比较器，按 $\beta\in\{1,2,4,8\}$ 抽头，空槽右沉） | `SortReduceSim` | 4 档抽头排序单体 + `SortReduceTop` 联调 | **PASS** |
| 7 | `FlexibleReductionTree` | MPE 后端 | 4 层 15 核 BF16 可重构归约树（跨空洞寻址、组边界防火墙、`last` 出口重标） | `SortReduceSim` | `SortReduceTop` 定向极值 + 200 组随机反压联调 | **PASS** |
| 8 | `ComparatorTree` | APE 单元 | 8 路 3 层二叉锦标赛比较树（7 颗比较器，空路跳过、行号优先、平局选低路、防死锁） | `ApeSim` | 3 组边界单体 + `Ape` 顶层全量联调 | **PASS** |
| 9 | `Accumulator` | APE 单元 | 4 状态 BF16 顺序同列流式累加器（`Bf16Add(3)` + 换列零气泡接班 + 锁存抽干） | `ApeSim` | `Ape` 顶层定向/极端慢路/全空/30 轮压力全闭环 | **PASS** |
| 10 | `Ape` | APE 单元 | 8 路归并加法处理单元顶层（队首暂存、全员到齐保序栅栏、在途锁、5 重排空判据） | `ApeSim` | 定向 3 路 + 慢 6 拍栅栏/动态空路/全空复用 + 30 轮 8 路压测 | **PASS** |

> **说明**：公共基础构件 `DualPeekFifo`（奇偶双 Bank 双窥视队列）既是 `BFetcher` 的内部子模块，也在 `BFetcherSim` 中执行了独立的 5 拍手算序列与 500 拍随机满载反压验证，并同步生成了独立参考文件 `generated_verilog/DualPeekFifo.v`。

### 1.4 5 套 Verilator 测试台运行统计表

| 序号 | 仿真台名称 | 执行命令 | 退出码 | 耗时 (s) | 覆盖核心模块 | 固定随机种子 | 显式断言点 | 核心激励与压测规模 | 结果 |
| :---: | :--- | :--- | :---: | :---: | :--- | :--- | :---: | :--- | :---: |
| 1 | `BFetcherSim` | `sbt "runMain spada.sim.BFetcherSim"` | `0` | `38.83` | `DualPeekFifo`、`BFetcher` | `20261104L`、`42L` | 13 处 | 5 拍手算 + 500 拍随机反压；4 组 B 行任务（含空行、25 拍起始停顿、错误注入） | **PASS** |
| 2 | `PairMultiplySim` | `sbt "runMain spada.sim.PairMultiplySim"` | `0` | `9.99` | `PairSortArray`、`MultiplyLane`、`TwoLaneFrontEnd` | `20261117L`、`99L` | 11 处 | 5 组选择规则/反压；300 组 BF16 随机反压；4+1 奇数收尾双通道联调（22 拍） | **PASS** |
| 3 | `PQueueThresholdSim` | `sbt "runMain spada.sim.PQueueThresholdSim"` | `0` | `9.16` | `GroupThreshold`、`PQueue`、`TwoPQueueGroupTop` | 确定性定向 | 9 处 | 4 档 $\beta$ + 组间隔离；12 项越界回绕 + 第 7 拍反压；Algorithm 2 同列齐发 4 阶段 | **PASS** |
| 4 | `SortReduceSim` | `sbt "runMain spada.sim.SortReduceSim"` | `0` | `35.69` | `BitonicNetwork`、`FlexibleReductionTree`、`SortReduceTop` | `20261117` | 6 处 | 4 档 $\beta$ 抽头排序；2 组定向极值/防火墙 + 200 组随机 $\beta$/反压压力测试 | **PASS** |
| 5 | `ApeSim` | `sbt "runMain spada.sim.ApeSim"` | `0` | `10.07` | `ComparatorTree`、`Accumulator`、`Ape` | `20261122` | 11 处 | 3 组比较树边界；3 路定向、慢 6 拍+动态空路+全空复用、30 轮 8 路全开随机压测 | **PASS** |
| — | **合计** | 5 套独立 Verilator 仿真台 | **全 0** | **103.91** *(含调度开销 0.17 s)* | **10 个核心模块全覆盖** | 100% 可复现 | **50 处** | **> 2,200 次动态黄金比对断言** | **100% PASS** |

### 1.5 生成 RTL 清单与接口规模统计表

下表全部数据直接取自本次回归实测记录 `verilator_results.json`，所有 10 个核心模块均已于 `2026-11-23 13:32:26` 至 `13:33:47` 之间在 `generated_verilog/` 目录下重新综合生成：

| 序号 | Verilog 文件名 | 代码行数 | 文件大小 (Bytes) | 时钟 / 复位 | 输入端口 | 输出端口 | 总端口数 | 例化子模块清单（数量） | 重生成时间戳 | 当次重生成 |
| :---: | :--- | ---: | ---: | :---: | ---: | ---: | ---: | :--- | :---: | :---: |
| 1 | `BFetcher.v` | 597 | 27,196 | 是 / 是 | 15 | 29 | 44 | `DualPeekFifo`、`StreamFifo` (2) | `13:32:26` | 是 |
| 2 | `PairSortArray.v` | 461 | 25,090 | 是 / 是 | 26 | 16 | 42 | 无 (0) | `13:32:52` | 是 |
| 3 | `MultiplyLane.v` | 486 | 32,468 | 是 / 是 | 10 | 8 | 18 | `Bf16Mul` (1) | `13:32:52` | 是 |
| 4 | `GroupThreshold.v` | 275 | 10,630 | **否 / 否** | 10 | 10 | 20 | 无 (0) | `13:33:01` | 是 |
| 5 | `PQueue.v` | 698 | 21,577 | 是 / 是 | 13 | 18 | 31 | 无 (0) | `13:33:02` | 是 |
| 6 | `BitonicNetwork.v` | 5,705 | 420,032 | 是 / 是 | 86 | 100 | 186 | 无 (0) | `13:33:11` | 是 |
| 7 | `FlexibleReductionTree.v` | 25,917 | 2,030,416 | 是 / 是 | 102 | 101 | 203 | `Bf16Add` (1 类型，例化 15 核) | `13:33:12` | 是 |
| 8 | `ComparatorTree.v` | 382 | 28,792 | 是 / 是 | 45 | 8 | 53 | 无 (0) | `13:33:47` | 是 |
| 9 | `Accumulator.v` | 683 | 53,509 | 是 / 是 | 11 | 9 | 20 | `Bf16Add` (1) | `13:33:47` | 是 |
| 10 | `Ape.v` | 1,504 | 104,221 | 是 / 是 | 53 | 16 | 69 | `Accumulator`、`ComparatorTree`、`Bf16Add` (3) | `13:33:47` | 是 |
| — | **总计（10 份核心 RTL）** | **36,708** | **2,753,931** | 9 时序 / 1 组合 | **371** | **315** | **686** | 全部无 `inout` 双向端口 | `2026-11-23` | **10/10** |

> **附注**：除上表 10 个核心模块外，`BFetcherSim` 同步生成了独立基础模块 `generated_verilog/DualPeekFifo.v`；`FlexibleReductionTree.v` 体积较大（约 1.94 MB）是因为其在 RTL 展平了 4 层共 15 颗 3 级流水 `Bf16Add` 与 4 级 16 槽完整 `ReductionStep` 陪跑寄存器链，这也是 `SortReduceSim` 的 Verilator 编译耗时达 35.69 s 的主要原因。

---

## 二、逐模块验证方案与实测结果剖析

### 2.1 MPE 前端验证（`BFetcherSim`、`PairMultiplySim`）

MPE 前端承担稀疏矩阵 $B$ 非零元保序预取、相邻双通道动态算力借用以及标量 $a_{ij}$ 与 $B$ 行元素的 BF16 弹性流水乘法。本阶段通过 2 套仿真台完成了 4 个硬件单元（含 `DualPeekFifo`）的单体测试与 `TwoLaneFrontEnd` 双通道全闭环联调。

#### 1. `DualPeekFifo` 与 `BFetcher`（`BFetcherSim.scala`）
* **关键设计机制**：
  * `DualPeekFifo(depth = 4)` 采用奇偶双 Bank（2 颗 `StreamFifo(depth = 2, withAsyncRead = true, withBypass = false, useVec = true)`）加 1-bit 入队/出队奇偶指针寄存器（`pushToBank1Reg` / `popFromBank1Reg`），单拍最多入队 1 项、同时向后级展示最老 2 项并支持 0/1/2 项灵活弹出。
  * `BFetcher(depth = 4)` 采用单 64-bit 字打包格式（`[63:32]=col`、`[15:0]=bf16Value`）和三状态一问一答状态机（`IDLE -> READ_CMD -> READ_RSP`），仅在内部队列有空位时发读请求，天然避免多响应乱序；回包执行三道校验（`!error`、`tag === expectedTagReg`、`!colOverflow`）。
* **验证激励与边界设计**：
  1. **`DualPeekFifo` 单体测试**：先执行 5 拍确定性手算入/出序列 `((push=1,10,pop=0), (1,20,0), (1,30,1), (1,40,0), (0,0,2))`，逐拍打印并核对 `occupancy`、`mask` 与队首 2 项；随后执行 `flush = true` 断言立即清零；最后以随机种子 `20261104L` 连续运行 **500 拍** 随机入队（70% 概率）与随机 0/1/2 项弹出，每拍校验 `occupancy`、`mask`、队首前两项载荷及满载边界 `push.ready == (refQueue.size < 4)`。
  2. **`BFetcher` 四组全场景测试**（种子 `42L`，`cmd.ready` 随机 80% 概率，访存响应延迟 1~4 拍随机抖动，下游按 0/1/2 项随机消费）：
     * **Task 11（常规稀疏行）**：行长 5 个非零元（`col = 1, 2, 5, 8, 13`），校验逐项 `row/col/value/task/last` 及 `scalarA` 透传；
     * **Task 12（空行边界）**：`bLength = 0`，校验接单当拍直接拉高 `done` 脉冲且置位 `completed`，不发无效访存请求；
     * **Task 13（满载反压长行）**：行长 12 个非零元，且前 **25 拍** 强制下游暂停消费（`stallCyclesAtStart = 25`），验证内部 `DualPeekFifo` 填满后准确停止发 `cmd`、解除反压后完整输出且仅末项 `last = true`；
     * **Task 99（访存错误拦截）**：向合法 `tag` 的回包注入 `rsp.error = true`，断言硬件立即拉高 `failed` 且 `occupancy == 0`，杜绝脏数据污染内部队列。
* **实测结果**：
  * `DualPeekFifo` 5 拍手算输出与预期完全吻合（`occ: 1->2->2->3->1`，`c0/c1` 依序演进），500 拍随机反压测试全部通过；
  * `BFetcher` Task 11 耗时 **24 拍** 消费 5 项、Task 12 耗时 **1 拍** 完成空行脉冲、Task 13 在 25 拍起始停顿下耗时 **69 拍** 完整消费 12 项、Task 99 错误注入成功拦截，全部断言通过。

#### 2. `PairSortArray`（`PairMultiplySim.scala` 验证一）
* **关键设计机制**：接收相邻两颗 `BFetcher` 的共 4 个候选槽（左路槽 0,1；右路槽 2,3）；当 `allowSharing = true` 且全部有效候选属于同一 `(row, task)` 时，启用全局 4 选 2 共享模式，按 `col` 升序挑选最小两项（严格小于 `<` 比较以保证同列平局保留低编号槽位）；跨行/跨任务或关闭共享时自动退回独立 2×2 选 1；出口经 `m2sPipe()` 打 1 拍切断反压组合路径。
* **验证激励与边界设计**：构造 **5 组定向与反压用例**：
  1. `共享4选2`：同组 `(row=3, task=7)` 列号 `(1,2,5,8)`，断言 `shared=true` 且选中 `src=(0,1)`、`col=(1,2)`；
  2. `同列平局`：槽 0 与槽 2 同为 `col=4`，断言按低槽优先选中 `src=(0,2)`；
  3. `共享单有效项`（回归测试）：仅槽 2 有效（`col=5`），断言 `shared=true`、`mask=1`、`src(0)=2`，确保第 1 路输出 `mask(1)` 严格为 `False` 无幽灵元素；
  4. `跨行退回独立`：左路 `row=3`、右路 `row=4`，即便 `allowSharing=true` 也必须退回独立模式 `shared=false`、`src=(0,2)`；
  5. `反压锁存稳定性`：拉低 `output.ready = false` 同时篡改上游输入为 `col=99` 维持 **3 拍**，断言出口 `valid` 保持拉高且锁存载荷 `(col=1, src(1)=2)` 纹丝不动。
* **实测结果**：全部 5 组定向与反压保持断言 100% 通过。

#### 3. `MultiplyLane`（`PairMultiplySim.scala` 验证二）
* **关键设计机制**：例化 3 级流水 `Bf16Mul(latency = 3)` 与等长 3 级 `m2sPipe()` 元数据陪跑管道，通过入口原子 Fork（两侧同 `ready` 才收拍）与出口原子 Join（两侧同 `valid` 才发射）确保反压下乘积与元数据绝不错位，并由 `inFlightReg` 维护在途状态 `busy`。
* **验证激励与边界设计**：种子 `20261117L`，总计 **300 组** 激励 = **5 组定向极端浮点向量**（`0x4000 × 0xbfc0` 正负常规、`0x0000 × 0x7f80` 零乘无穷产 NaN、`0x8000 × 0x4060` 负零乘正数、`0x7f7f × 0x4000` 上溢饱和至 Inf、`0x0080 × 0x3f00` 最小正规数减半下溢 FTZ 为 0）+ **295 组 16-bit 全空间随机向量**；下游施加随机反压（`output.ready` 概率 75%），每拍与软件 BF16 FTZ+RNE 黄金参考模型逐比特核对 `row/col/task/last/value`，排空后核验 `!busy`。
* **实测结果**：全部 **300 组** 随机反压测试 100% 逐比特对齐，排空后 `busy` 准确归零。

#### 4. `TwoLaneFrontEnd` 双通道协同前端联调（`PairMultiplySim.scala` 验证三）
* **联调架构**：串联 `2 × BFetcher + 1 × PairSortArray + 2 × MultiplyLane`，根据 `PairSortArray` 返回的 `source(j)` 动态路由 `scalarA`（`< 2` 取左路、`>= 2` 取右路）并计算回馈给两颗 `BFetcher` 的 `consumeCount`（0/1/2）。
* **验证场景**：种子 `99L`，构造长短行 **4 + 1 奇数收尾** 协同借用场景：左行 4 项（`scalarA = +2.0 / 0x4000`，`col = 1, 2, 3, 9`），右行 1 项（`scalarA = -1.5 / 0xbfc0`，`col = 6`），总计 5 项；同时叠加随机 `cmd.ready`（85%）、随机访存延迟（1~3 拍）及随机 `results.ready`（75%）。
* **实测结果**：总耗时 **22 拍** 完整跑通，断言确认右侧空余乘法通道实际借用到左路元素（`outLog(1).length >= 2`）、两条通道各自输出列号严格升序、5 项总乘积与 `scalarA` 配对 100% 精确一致。

---

### 2.2 MPE 中端验证（`PQueueThresholdSim`）

MPE 中端实现论文 §4.1 **Algorithm 2** 的动态分组阈值门控缓冲机制，是保障多通道乘积流跨拍严格保序且同列元素同拍汇聚至后端归约树的关键枢纽。

#### 1. `GroupThreshold`（`PQueueThresholdSim.scala` 验证一）
* **关键设计机制**：纯组合逻辑（无时钟、无复位，默认清零杜绝 Latch），支持 8 通道按 $\alpha \times \beta = 8$ 划分为 $\beta \in \{1, 2, 4, 8\}$ 四档合并组；仅当组内全部通道 `laneKnown` 为 1 时拉高该组 `thresholdKnown`，并将组内 33 位 `laneBound` 最小值广播回本组各通道。
* **验证激励与结果**：输入 8 通道边界 `bounds = (9, 8, 15, 12, 20, 5, 7, 11)`，依次验证 5 种配置：
  * $\beta = 1$（`knownMask = 0xFF`）：`th = (9, 8, 15, 12, 20, 5, 7, 11)`；
  * $\beta = 2$（`knownMask = 0xFF`）：`th = (8, 8, 12, 12, 5, 5, 7, 7)`；
  * $\beta = 4$（`knownMask = 0xFF`）：`th = (8, 8, 8, 8, 5, 5, 5, 5)`；
  * $\beta = 8$（`knownMask = 0xFF`）：`th = (5, 5, 5, 5, 5, 5, 5, 5)`；
  * **组间隔离门控测试**（$\beta = 2$，`knownMask = 0xFD`，即仅 Lane 1 未知）：输出 `thresholdKnown = 0xFC`，准确仅封锁第 0 组（Lane 0/1），其余 3 个合并组（Lane 2..7）不受任何阻塞，阈值维持 `(12, 12, 5, 5, 7, 7)`。全部断言通过。

#### 2. `PQueue` 单体环形回绕与反压锁存（`PQueueThresholdSim.scala` 验证二）
* **关键设计机制**：`depth = 8` 环形寄存器阵列，3-bit `rdPtrReg`/`wrPtrReg` 自动模 8 回绕，避免全队移位；支持 5 种边界处境（空未完未知、存量 1~2 取队尾、存量 $\ge 3$ 取 `slot2.col`、完工取 $+\infty = 2^{32}$、反压锁单弹收紧至 `slot1.col`）；`push.ready` 仅依赖本地寄存器彻底隔离组合反压；仅弹 1 项时清零 `items(1)` 防 X 态扩散。
* **验证激励与结果**：连续推入 **12 项**（`col = 2, 4, ..., 24`，超过 `depth = 8` 强制触发指针越过 7 回绕至 `0..3`），并在第 7 拍主动拉低 `pop.ready = false` 施加下游反压检验 `heldReg` 锁存稳定性；随后拉高 `producerComplete` 与 `threshold = 2^32` 放行队尾不足 3 项的残留数据。实测完整收回全部 12 项且顺序一字不差，最终 `occupancy = 0`。

#### 3. `TwoPQueueGroupTop` Algorithm 2 跨拍保序与同列汇聚（`PQueueThresholdSim.scala` 验证三）
* **联调架构**：将 2 颗 `PQueue(8)` 与 `GroupThreshold(8)` 组成 $\beta = 2$ 同组门控子系统（Lane 2..7 固定 `bound = +Inf`）。
* **四阶段协议实测验证**：
  1. **门控停等防抢跑**：Lane 0 先推入 `[1, 5, 9]`，Lane 1 尚无数据；实测 `thresholdKnown = false`、`pop(0).valid = false`，Lane 0 绝不抢跑；
  2. **门槛 = 3 拦截同列**：Lane 1 到达 `col = 3`，此时 `bound = (9, 3)`、`threshold = 3`；按严格小于 `<` 判据仅 Lane 0 弹出 `col = 1`，`col = 5` 被准确截留；
  3. **门槛 = 5 齐步等待**：Lane 1 到达 `col = 5`，此时 `bound = (9, 5)`、`threshold = 5`；仅 Lane 1 弹出 `col = 3`，而双路 `col = 5` 因 `5 < 5` 为假同期被截留；
  4. **同列同拍汇聚**：双路 `producerComplete = 3` 将 `threshold` 提升至 $+\infty$（$2^{32}$），实测同一拍内 Lane 0 弹出 `[5, 9]`、Lane 1 弹出 `[5]`，双路 `col = 5` 严格实现同拍齐发汇聚入下游排序归约树。

---

### 2.3 MPE 后端验证（`SortReduceSim`）

MPE 后端由可重构双调排序网络 `BitonicNetwork` 与 4 层 15 核 BF16 可重构归约树 `FlexibleReductionTree` 级联构成，完成同组 16 槽的局部排序、跨空洞同列累加与最终 `last` 锚定。

#### 1. `BitonicNetwork`（`SortReduceSim.scala` 验证一）
* **关键设计机制**：1 套 4 级组合双调比较网络共 **80 颗** 比较器（Level 0..3 分别为 8、16、24、32 颗），按 $\beta \in \{1, 2, 4, 8\}$ 分别从组宽 2、4、8、16 处抽头，经 1 拍 `m2sPipe()` 输出；排序优先级为：有效槽恒先于空槽（空槽右沉），同有效性按 `(task, row, col, source)` 四级字典序稳定升序。
* **验证激励与结果**：构造 16 槽含重复列号（如 `col = 8, 2, 1`）并故意挖空 `bit10`、`bit12`（`mask = 0xEBFF`，共 14 个有效项）的测试批次，依次遍历 $\beta = 1, 2, 4, 8$ 四档抽头。实测全部 15 个动态分组（8+4+2+1）的空槽右沉断言与 `(col, source)` 稳定保序断言 100% 通过。

#### 2. `FlexibleReductionTree` 与 `SortReduceTop` 级联验证（`SortReduceSim.scala` 验证二/三）
* **关键设计机制**：4 层二叉树（`spanWidth = 2, 4, 8, 16`，节点数 `8, 4, 2, 1`，共 15 颗 3 级 `Bf16Add`）；每节点正向/逆向扫描左右半区定位跨空洞代表槽 `leftRep`/`rightRep`，仅在左右有效、满足组宽防火墙 `beta >= spanWidth / 2` 且 `(row, task, col)` 全等时触发合并（和写回 `rightRep`、清零 `leftRep` 并或合并 `last`）；每层内以多路 Fork/Join 互锁保证 3 级陪跑线与加法器严格同步；最终出口按动态 $\beta$ 分组将 `last` 重锚定至每组同行最右幸存槽。
* **验证激励与结果**：
  1. **定向 Case A（跨空洞 3 项累加 + 组间防火墙，$\beta = 2$）**：组 0 内 3 个 `col = 5`（`+1.5, +2.0, +4.5`）夹杂 `col = 2 (+10.0)`，同时组 1 内也含 `col = 5 (+3.0)` 与 `col = 9 (+6.0)`。实测输出 `G0: [(r=0,c=2,v=10.0,last=false), (r=0,c=5,v=8.0,last=true)]`、`G1: [(r=1,c=5,v=3.0,last=false), (r=1,c=9,v=6.0,last=true)]`、`G2: []`、`G3: []`，完美验证跨空洞归约与跨组绝对隔离；
  2. **定向 Case B（$\beta = 8$ 全局 4 层 8 路极值归约）**：16 槽中置入 8 个同键 `(row=2, col=11, task=3, val=+1.0)`（仅第 0 项带 `last=true`）及 1 个 `(row=2, col=15, val=+2.5)`。实测 4 层树一次性将 8 项归约为 `(r=2,c=11,v=8.0,last=false)`，且 `last=true` 被出口重标准确锚定至最右幸存槽 `(r=2,c=15,v=2.5,last=true)`；
  3. **200 组随机压力与反压测试**（种子 `20261117`）：随机抽取 $\beta \in \{1, 2, 4, 8\}$、70% 槽位有效率、随机 `(row, col, value, last)`、70% 上游发送概率与 70% 下游 `output.ready` 概率，与按相同二叉树结合顺序编写的软件 BF16 FTZ+RNE 黄金模型逐比特比对。实测 **200 / 200 批** 100% 匹配，排空后 `idle = true`。

---

### 2.4 APE 单元验证（`ApeSim`）

APE（Addition Processing Element）负责对最多 8 路来自缓存/部分和的有序稀疏流执行全局多路归并、同列流式 BF16 累加与行尾重建。

#### 1. `ComparatorTree` 单体测试（`ApeSim.scala` 验证一）
* **关键设计机制**：8 路 3 层二叉锦标赛树（共 7 颗二选一比较器）+ 1 拍 `m2sPipe()` 出口寄存器；比较优先级为有效恒赢空路，随后按 `(task, row, col, index)` 升序；全空输入时 `io.input.ready` 仍放行以防死锁且不产生有效输出。
* **3 组定向边界实测结果**：
  * **Case 1（空路跳过 + 平局选低路）**：`mask = 0xA5`（仅 0, 2, 5, 7 路有效），空路故意写入最小列号 `col = 0`，路 2 与路 5 同为最小有效 `col = 3`；实测 `winnerIndex = 2`、`col = 3`；
  * **Case 2（行号优先于列号）**：全 8 路有效，仅路 4 为 `(row = 0, col = 9)`、其余 7 路为 `(row = 1, col = 1)`；实测 `winnerIndex = 4` 胜出；
  * **Case 3（全空输入防死锁）**：下游反压 `output.ready = false` 且灌入 `mask = 0x00`；实测 `input.ready = true` 吸收空包不死锁，且后续出口 `output.valid = false` 无虚假输出。

#### 2. `Accumulator` 与 `Ape` 顶层全场景验证（`ApeSim.scala` 验证二、三、四）
* **关键设计机制**：
  * `Accumulator` 采用 4 状态机（`EMPTY` / `HOLD_CURRENT` / `WAIT_ADD` / `EMIT_CURRENT`）配合 3 级 `Bf16Add`，同列送加法器并切入 `WAIT_ADD`，换列时将新元素签收入 `nextElemReg` 实现吐旧后零气泡接班，并通过 `flushPendingReg` 锁存抽干脉冲防止忙态漏接。
  * `Ape` 顶层配备 8 格 `headSlots` 队首暂存、全员到齐保序栅栏 `allUnfinishedHaveHead = (headValidReg | streamEndedReg).andR`、1 拍在途锁 `winnerPendingReg`（防止比较树出口锁存空窗期内重复发射同一批队首）以及 5 重排空判据（运行中、8 路全结束、队首全空、无在途、树出口空）。
* **三阶段递进实测结果**（种子 `20261122`）：
  1. **验证二（3 路定向同列累加 + 70% 随机反压）**：`staticEmptyMask = 0xF8`（3..7 路静态为空），0/1/2 路分别输入 `[(2,+1.0),(5,+3.0)]`、`[(2,+2.0),(8,+4.0)]`、`[(2,+4.5),(8,-2.0),(12,+1.5)]`。实测输出 `(c=2,v=7.5,last=false) (c=5,v=3.0,last=false) (c=8,v=2.0,last=false) (c=12,v=1.5,last=true)`，精确验证三路同列连加、正负抵消及末项重标；
  2. **验证三（极端快慢不均保序栅栏 + 动态报空 + 全空复用）**：
     * 慢路保序测试：第 0 路设置 `laneInterval = 6`（每 **6 拍** 才吐 1 项），第 1/3 路每拍瞬发，第 2 路初始未报空而延迟至 **第 3 拍动态拉高** `inputComplete(2)`（`dynamicEmptyAtCycle = Map(2 -> 3)`），第 4..7 路静态空（`0xF0`），下游 80% 随机反压。实测输出 `(c=1,v=4.0,last=false) (c=4,v=3.5,last=false) (c=7,v=4.0,last=false) (c=9,v=-2.0,last=true)`，证明快路绝不越过慢路抢跑且动态报空生效无死锁；
     * 全空重启复用测试：紧接上一轮直接注入全 8 路皆空（`staticEmptyMask = 0xFF`），实测 APE 无残留状态、零输出且立即拉高 `done` 并安全回到 `idle`；
  3. **验证四（30 轮 8 路全开随机压力测试）**：连续运行 **30 轮**，每轮 8 路各自随机长度 0..5（列号在 0..15 内去重升序，长度 0 自动标静态空）、上游 60% 随机发送概率叠加下游 70% 随机 `output.ready` 反压。全部 30 轮与软件黄金归并模型 `goldenMerge` **100% 逐比特一致**，验证了长序列背靠背多轮复用的可靠性。

---

## 三、关键实测输出摘录

以下日志 **100% 忠实摘录** 自本次 Verilator 实测结果文件 `verilator_results.json` 中的 `key_lines`，未经任何删改或修饰：

### 3.1 `BFetcherSim`（耗时 38.83 s，退出码 0）
```text
[Verilog] 已生成 generated_verilog/DualPeekFifo.v 与 generated_verilog/BFetcher.v
[DualPeekFifo][step=0] occ=1 mask=1 c0=10 c1=-1
[DualPeekFifo][step=1] occ=2 mask=3 c0=10 c1=20
[DualPeekFifo][step=2] occ=2 mask=3 c0=20 c1=30
[DualPeekFifo][step=3] occ=3 mask=3 c0=20 c1=30
[DualPeekFifo][step=4] occ=1 mask=1 c0=40 c1=-1
[DualPeekFifo] 通过手算序列核对与 500 拍随机满载反压 + 0/1/2 弹出验证
[BFetcher][task=11] 成功读取并按 0/1/2 消费  5 个非零元（耗时 24 拍）
[BFetcher][task=12] 成功读取并按 0/1/2 消费  0 个非零元（耗时  1 拍）
[BFetcher][task=13] 成功读取并按 0/1/2 消费 12 个非零元（耗时 69 拍）
[BFetcher] 通过全部 4 组稀疏行读取、空行脉冲、满载反压与错误拦截验证
```

### 3.2 `PairMultiplySim`（耗时 9.99 s，退出码 0）
```text
[Verilog] 已生成 generated_verilog/PairSortArray.v 与 generated_verilog/MultiplyLane.v
[PairSortArray][共享4选2] shared=true  mask=3 src=(0,1) col=(1,2)
[PairSortArray][同列平局] shared=true  mask=3 src=(0,2) col=(4,4)
[PairSortArray][共享单有效项] shared=true  mask=1 src=(2,0) col=(5,99)
[PairSortArray][跨行退回独立] shared=false mask=3 src=(0,2) col=(1,5)
[PairSortArray] 全部 5 组定向规则与反压保持断言通过
[MultiplyLane] 通过 300 组随机反压测试，乘积编码与元数据 100% 对齐
[TwoLaneFrontEnd] 通过长短行 4+1 奇数收尾协同借用联调（共耗时 22 拍，乘积与 scalarA 100% 正确）
```

### 3.3 `PQueueThresholdSim`（耗时 9.16 s，退出码 0）
```text
[Verilog] 已生成 generated_verilog/GroupThreshold.v 与 generated_verilog/PQueue.v
[GroupThreshold][beta=1] knownMask=0xFF -> thKnow=0xFF th=(9,8,15,12,20,5,7,11)
[GroupThreshold][beta=2] knownMask=0xFF -> thKnow=0xFF th=(8,8,12,12,5,5,7,7)
[GroupThreshold][beta=4] knownMask=0xFF -> thKnow=0xFF th=(8,8,8,8,5,5,5,5)
[GroupThreshold][beta=8] knownMask=0xFF -> thKnow=0xFF th=(5,5,5,5,5,5,5,5)
[GroupThreshold][beta=2] knownMask=0xFD -> thKnow=0xFC th=(0,0,12,12,5,5,7,7)
[PASS] 验证一：GroupThreshold 全部 4 种窗口分组与组间隔离门控断言通过！
[PQueue][环形指针回绕] 顺序入队并反压回绕共 12 项: 2,4,6,8,10,12,14,16,18,20,22,24 (occupancy=0)
[PASS] 验证二：PQueue 环形读写指针回绕与反压锁存稳定性断言通过！
[PASS] 验证三：Algorithm 2 跨拍保序与同列同拍汇聚断言全部通过！
```

### 3.4 `SortReduceSim`（耗时 35.69 s，退出码 0）
```text
[Verilog] 已生成 generated_verilog/BitonicNetwork.v 与 generated_verilog/FlexibleReductionTree.v
[BitonicNetwork][beta=1] 抽头排序与空槽右沉校验通过 (有效项=14)
[BitonicNetwork][beta=2] 抽头排序与空槽右沉校验通过 (有效项=14)
[BitonicNetwork][beta=4] 抽头排序与空槽右沉校验通过 (有效项=14)
[BitonicNetwork][beta=8] 抽头排序与空槽右沉校验通过 (有效项=14)
[PASS] 验证一：BitonicNetwork 四种分组抽头与平局 source 保序断言全部通过！
[SortReduce][跨空洞3项累加+组间col=5防火墙][beta=2] G0:[(r=0,c=2,v=10.0,last=false),(r=0,c=5,v=8.0,last=true)] G1:[(r=1,c=5,v=3.0,last=false),(r=1,c=9,v=6.0,last=true)] G2:[] G3:[]
[SortReduce][beta=8全局4层8路极值归约][beta=8] G0:[(r=2,c=11,v=8.0,last=false),(r=2,c=15,v=2.5,last=true)]
[PASS] 验证二/三：BitonicNetwork + FlexibleReductionTree 通过全部定向与 200 组随机反压测试！
```

### 3.5 `ApeSim`（耗时 10.07 s，退出码 0）
```text
[Verilog] 已生成 generated_verilog/ComparatorTree.v、Accumulator.v 与 Ape.v
[PASS] 验证一：ComparatorTree 空路跳过、平局选低路、行号优先与全空防死锁全部通过！
[Ape][3路同列累加+反压] 输出 = (c=2,v=7.5,last=false) (c=5,v=3.0,last=false) (c=8,v=2.0,last=false) (c=12,v=1.5,last=true)
[PASS] 验证二：3 路定向同列累加与随机反压测试通过！
[Ape][极端慢路保序+动态空路] 输出 = (c=1,v=4.0,last=false) (c=4,v=3.5,last=false) (c=7,v=4.0,last=false) (c=9,v=-2.0,last=true)
[PASS] 验证三：极端快慢不均保序栅栏与全空零输出复用测试通过！
[PASS] 验证四：30 轮 8 路全开随机延迟与随机反压压力测试全部逐比特通过！
```

---

## 四、验证完备性评估与后续集成建议

### 4.1 当前验证完备性客观评估

1. **已达成的高置信度验证里程碑**：
   * **架构核心不变量 100% 落地验证**：从 `DualPeekFifo` 的 0/1/2 弹出、`PairSortArray` 跨通道借用、`PQueue + GroupThreshold` 的 Algorithm 2 严格小于门控汇聚、`BitonicNetwork + FlexibleReductionTree` 四档动态重构与组间防火墙，到 `Ape` 的全员到齐保序栅栏与 5 重排空判据，论文 SPADA §4.1–§4.2 中的全部核心微架构机制均已在周期精确的 Verilator RTL 级仿真中得到证实。
   * **数值与协议双达标**：BF16 乘加（FTZ + RNE）与软件黄金模型逐比特一致；所有 `Stream` 握手接口均在随机反压与极端停顿（如 25 拍起始停顿、慢 6 拍流、持续反压锁存）下验证了零数据丢失、零重复与零死锁。
   * **可综合 RTL 完整交付**：全部 10 份核心 Verilog 均无 `inout` 端口，组合模块默认赋值消除了隐式 Latch 风险，可直接作为后续顶层集成与逻辑综合的基线。

2. **可进一步补齐的负向与细粒度边界用例（非阻塞项）**：
   * **错误校验分支全覆盖**：`BFetcher` 已验证 `rsp.error = true` 拦截，后续可补充 `tag` 不匹配及 `indexBits < 32` 时的 `colOverflow` 越界定向负向测试；
   * **非法配置拦截测试**：`GroupThreshold`、`BitonicNetwork`、`FlexibleReductionTree` 均实现了 `beta ∈ {1, 2, 4, 8}` 合法性闸门，建议补充非法 `beta`（如 `0/3/5`）输入下的静默拦截断言；
   * **多行/多任务切换测试**：当前 `ApeSim` 验证均在单 `row=0, task=0` 内完成，而 `Accumulator.scala` 中已内置跨 `row`/`task` 自动标注旧项 `last = true` 的逻辑，后续联调时建议补充跨行背靠背流测试以覆盖该分支。

### 4.2 下一步 MPE 8 通道顶层与全局调度器集成衔接建议

为平稳推进到整芯片/整核 SpGEMM 级验证，建议按以下四个衔接点依次开展工作：

1. **搭建 8 通道 `MpeTop` 端到端闭环联调台**：
   * 将当前已通过单体/双路验证的 `8 × BFetcher`、`4 × PairSortArray`、`8 × MultiplyLane`、`8 × PQueue`、`1 × GroupThreshold`、`1 × BitonicNetwork` 与 `1 × FlexibleReductionTree` 集成为完整 8 通道 `MpeTop`；
   * 重点验证顶层控制信号与 $\beta \in \{1, 2, 4, 8\}$ 的协同联动：包括 `allowSharing := (beta >= 2)` 开关切换、8 路 `PQueue` 到 16 槽 `BitonicInput` 的组内同步齐发控制（防止同一合并组内某 `PQueue` 提前跨批弹出导致不同拍混批）、以及跨窗口切换时各级流水线 `idle`/`done` 同步排空协议。
2. **打通 MPE → 部分和缓存 → APE 全链路 SpGEMM 黄金校验**：
   * 将 `MpeTop` 的多组输出流经片上部分和存储/FIFO 路由接入多路 `Ape`，以真实稀疏矩阵（CSR × CSR，覆盖极稀疏行、全空行、长尾密行及幂律分布矩阵）作为端到端激励，与高精度软件 CSR 稀疏矩阵乘法参考模型逐元素比对。
3. **与动态窗口调度器（Window Scheduler）及缓存子系统衔接**：
   * 在集成真实自适应窗口调度器（动态决策每行窗口形状 $\alpha \times \beta$）后，引入多 Bank 缓存冲突与长尾 DRAM 延迟模型，重点检查在多通道并发 `BFetcher` 访存请求、部分和回写与 `Ape` 回读共享带宽时是否存在循环依赖反压死锁（Credit/Buffer sizing 验证）。
4. **开展综合前时序与面积瓶颈评估（重点关注后端两模块）**：
   * 从本次生成的 RTL 规模可见，`FlexibleReductionTree.v`（25,917 行，15 颗 3 级 `Bf16Add` + 4 级 16 槽宽位宽 `ReductionStep` 陪跑链）与 `BitonicNetwork.v`（5,705 行，10 轮纯组合比较交换网络）占据了 10 个核心模块总代码量的 **86.1%**；
   * 建议在进入 Vivado / Design Compiler 综合前，重点评估 `BitonicNetwork` 单拍 10 轮比较器串联的组合关键路径延迟，若目标频率下建立时间（Setup）受限，可在 Level 1 与 Level 2 之间插入 1~2 级带反压流水寄存器（保持抽头逻辑简洁），同时评估 `ReductionStep` 中非合并槽的位宽复用以优化寄存器面积。
