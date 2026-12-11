# SPADA BF16 稀疏矩阵乘法加速器 RTL 与 45nm PPA 评估

基于 ASPLOS '23 论文 *Spada: Accelerating Sparse Matrix Multiplication with Adaptive Dataflow*，使用 **SpinalHDL (Scala)** 实现核心计算单元 **MPE（Multiplication Processing Element）** 与 **APE（Addition Processing Element）** 的 BF16 硬件数据通路重构，并完成 **Verilator 周期精确仿真**与 **45nm Synopsys Design Compiler 综合评估**。

## 目录结构

- `src/main/scala/spada/`：完整 SpinalHDL RTL 源码（`arithmetic`、`common`、`mpe`、`ape`）及 Verilator 测试台（`sim/`）
- `generated_verilog/`：由 SpinalHDL 导出的 13 份可综合 Verilog RTL（`Bf16Add.v`、`Bf16Mul.v`、`BFetcher.v`、`BitonicNetwork.v`、`FlexibleReductionTree.v`、`Ape.v` 等）
- `reports/`：
  - [SPADA MPE/APE Verilator 功能仿真测试报告](./reports/SPADA_MPE_APE_Verilator仿真测试报告.md)（5/5 测试台通过，>2,200 次周期/任务级比对零错误）
  - [SPADA MPE/APE 45nm Synopsys DC 综合与原论文定量对比报告](./reports/SPADA_MPE_APE_45nm_DC综合与论文对比报告.md)（OSU FreePDK45 `500 MHz` / `1000 MHz` 综合数据与瓶颈定位）
  - `reports/assets/`：MPE/APE 硬件微架构框图与 45nm PPA 对比图表
- `labs/`：BF16 算术单元、FIFO/BFetcher、双调排序与归约树、APE 归并单元分步设计讲义（Markdown）
- `build.sbt`：SpinalHDL 1.15.0 / Scala 2.13.18 可移植构建配置

## 快速运行（需安装 JDK 17、sbt 与 Verilator）

```bash
sbt "runMain spada.sim.Bf16ArithmeticSim"
sbt "runMain spada.sim.BFetcherSim"
sbt "runMain spada.sim.PairMultiplySim"
sbt "runMain spada.sim.PQueueThresholdSim"
sbt "runMain spada.sim.SortReduceSim"
sbt "runMain spada.sim.ApeSim"
```
