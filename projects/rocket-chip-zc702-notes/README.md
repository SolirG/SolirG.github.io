# RISC-V Rocket-Chip 源码解析与矢量架构图解

基于 `chipsalliance/rocket-chip`（commit `ece7b9a`）梳理的 Chisel 硬件生成器结构解析、Diplomacy 协商机制与 ZC702 FPGA 移植前置脉络，并附交互式矢量架构图解网页。

## 文件说明

- [Rocket Chip 仓库结构详解](./rocket-chip-repo-notes.md)：逐目录拆解 `src/main/scala/`、`bootrom/`、`vsrc/`/`csrc/` 仿真桥及构建生成流程
- [Rocket CPU 架构图 · 配套解读（交互网页版）](./arch-guide/rocket_arch_guide.html)（在线浏览：[点击查看](./arch-guide/rocket_arch_guide.html)）
- [Rocket CPU 架构图 · 配套解读（Markdown 版）](./arch-guide/EXPLANATION.md)
- `arch-guide/img/` 与 `flow8.svg`：RocketTile、Frontend、RocketCore、Diplomacy SmartConnect 矢量架构图与 8 步构建流程图
