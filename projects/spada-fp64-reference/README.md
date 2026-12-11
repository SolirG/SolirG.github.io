# SPADA FP64 顶层框架 RTL

针对官方未开源硬件 RTL 的 *Spada*（ASPLOS '23）架构，使用 SpinalHDL 搭建的全系统顶层硬件复现探索代码，涵盖 `SpadaTop`、`GlobalCache`、`SwizzleCrossbar`、`TaggedPortMux`、`TaskManager`、`WindowAdapter`、`CsrWindowReader`、`PsumTracker`、`FiberReader`、`CsrFinalizer`、`MpeCore` 与 `ApeCore`。

- `src/main/scala/spada/`：RTL 源码
- `workloads/`：`.mtx` 稀疏矩阵测试输入与参考输出
