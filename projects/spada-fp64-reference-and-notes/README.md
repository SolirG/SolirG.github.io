# SPADA FP64 顶层 RTL 探索与 ASPLOS '23 论文精读注释

本目录包含两两部分内容：

1. **SPADA FP64 全系统顶层 SpinalHDL RTL 探索（`src/main/scala/spada/`）**
   - 涵盖顶层集成 `SpadaTop`、全局缓存 `GlobalCache`、互联交叉开关 `SwizzleCrossbar` / `TaggedPortMux`、调度模块 `TaskManager` / `WindowAdapter` / `CsrWindowReader` / `PsumTracker`、访存写回 `FiberReader` / `CsrFinalizer` 及 `MpeCore` / `ApeCore`。
   - `workloads/` 包含小型稀疏矩阵验证算例（`.mtx`）。
2. **ASPLOS '23 原论文全文中文精读与逐段注释（`notes/`）**
   - [Spada: 用自适应数据流加速稀疏矩阵乘法（全文精读中文翻译与注释）](./notes/Spada_全文精读_中文翻译与注释.md)
   - 论文原著：Zhiyao Li et al., *Spada: Accelerating Sparse Matrix Multiplication with Adaptive Dataflow*, ASPLOS '23 (CC-BY-4.0), DOI: `10.1145/3575693.3575706`。
