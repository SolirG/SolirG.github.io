# SPADA BF16 稀疏矩阵乘法加速器 RTL

ASPLOS '23 论文 *Spada* 官方仅开源了软件模拟器（`spada-sim`），并未公开硬件 RTL。本项目基于论文架构独立复现其核心计算单元（MPE 与 APE）的 SpinalHDL 硬件实现，并将原 FP64 算术通路改写为 BF16，附 Verilator 测试台、生成的可综合 Verilog 以及 Synopsys DC 45nm 综合脚本。

## 目录结构

- `src/main/scala/spada/`
  - `arithmetic/`：`Bf16Add`、`Bf16Mul`（3 级流水 BF16 算术单元）
  - `common/`：`DualPeekFifo`、`SpadaTypes`
  - `mpe/`：`BFetcher`、`PairSortArray`、`MultiplyLane`、`PQueue`、`GroupThreshold`、`BitonicNetwork`、`FlexibleReductionTree`
  - `ape/`：`ComparatorTree`、`Accumulator`、`Ape`
  - `sim/`：`Bf16ArithmeticSim`、`BFetcherSim`、`PairMultiplySim`、`PQueueThresholdSim`、`SortReduceSim`、`ApeSim`
- `generated_verilog/`：导出的 13 份可综合 Verilog
- `scripts/`：`synth_single.tcl`（FreePDK45 综合脚本）与 `parse_dc_reports.py`

## 仿真与综合摘要

- Verilator 仿真：5 套测试台（`BFetcherSim` / `PairMultiplySim` / `PQueueThresholdSim` / `SortReduceSim` / `ApeSim`）及 BF16 算术单测全部通过。
- OSU FreePDK45（45nm）DC 综合：单 MPE（7 模块）实测面积 `1.045 mm²`（按面积平方律折算 28nm 约 `0.405 mm²`），单 APE 实测面积 `0.0335 mm²`（28nm 折算约 `0.0130 mm²`）；`BFetcher`/`MultiplyLane`/`PQueue` 达 ~1 GHz，组合瓶颈位于 10 层 `BitonicNetwork`（210.3 MHz）与 `GroupThreshold`（385.6 MHz）。

## 运行仿真

```bash
sbt "runMain spada.sim.Bf16ArithmeticSim"
sbt "runMain spada.sim.BFetcherSim"
sbt "runMain spada.sim.PairMultiplySim"
sbt "runMain spada.sim.PQueueThresholdSim"
sbt "runMain spada.sim.SortReduceSim"
sbt "runMain spada.sim.ApeSim"
```
