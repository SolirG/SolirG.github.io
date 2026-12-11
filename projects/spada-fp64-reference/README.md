# SPADA FP64 顶层框架 RTL

基于 SpinalHDL 的 Spada 顶层架构与控制流实现代码，涵盖 `SpadaTop`、`GlobalCache`、`SwizzleCrossbar`、`TaggedPortMux`、`TaskManager`、`WindowAdapter`、`CsrWindowReader`、`PsumTracker`、`FiberReader`、`CsrFinalizer`、`MpeCore` 与 `ApeCore`。

- `src/main/scala/spada/`：RTL 源码
- `workloads/`：`.mtx` 稀疏矩阵测试输入与参考输出
