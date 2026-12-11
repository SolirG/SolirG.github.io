# Rocket Chip 仓库结构详解

> 基于 chipsalliance/rocket-chip 实际代码（commit `ece7b9a`）逐目录梳理，所有结论均标注了代码出处。
> 阅读顺序建议：先看「0. 一句话总览」，再按 3.1 → 3.6 看 RTL 主链路，最后看第 6 节（构建与运行）。

---

## 0. 一句话总览

Rocket Chip 不是「一个 CPU 的 RTL」，而是**一个用 Chisel 写的、能生成 SoC 的硬件生成器（generator）**。
它的输入是「一份 Scala 配置（Config）」，输出是一份**完整的、带总线和外设的 SoC Verilog**。CPU 核（Rocket）只是其中一个可插拔组件。

```
Config (Scala)  ──►  硬件生成器 (Elaborator)  ──►  Verilog (.v)  ──►  Vivado/Verilator
     │                       │                         │
  参数：几个核？          用 Diplomacy 把            可在仿真器跑，
  几级流水？              所有模块的「连接关系」       或综合到 FPGA
  有无 FPU？              和「地址空间」协商好
  地址映射？
```

关键认知：**仓库里没有 `.v` 的 SoC 成品**。`src/main/resources/vsrc/` 里只有少量手写 Verilog 黑盒（如 `AsyncResetReg.v`、`plusarg_reader.v`、仿真用的 `SimJTAG.v`），真正的 SoC 是**在构建时现生成的**。这解释了为什么「部署到 FPGA」的第一步必然是「先跑一次生成，拿到 Verilog」。

---

## 1. 顶层目录一览

| 路径 | 作用 | 说明 |
|---|---|---|
| `src/main/scala/` | **核心**：全部 Chisel/Scala RTL 与配置代码 | 见第 3 节逐包拆解 |
| `src/main/resources/vsrc/` | 手写 Verilog 黑盒 | `AsyncResetReg.v`（异步复位同步器）、`ClockDivider2/3.v`、`EICG_wrapper.v`（时钟门控）、`plusarg_reader.v`（仿真 plusarg）、`SimDTM.v`/`SimJTAG.v`（仿真调试桥）、`TestDriver.v`（仿真激励驱动）、`RoccBlackBox.v`、`debug_rob.v`、`TraceSinkMonitor.v` |
| `src/main/resources/csrc/` | Verilator 仿真用 C++ 代码 | `emulator.cc`（仿真主程序，含 `+loadmem`/`+jtag_rbb_enable` 等 plusarg）、`remote_bitbang.cc`（OpenOCD 远程 bit-bang 协议）、`SimDTM.cc`、`SimJTAG.cc`、`float_fix.cc`、`comlog.cc` |
| `bootrom/` | 第一级引导程序（ROM 里烧的机器码） | `bootrom.S` + `linker.ld` + 编译好的 `bootrom.img`；`bootrom.S` 会把程序跳到 0x8000_0000（或通过 `maskrom` 定制的地址） |
| `docs/` | Diplomacy 教程 | `docs/src/diplomacy/adder_tutorial.md`、`select_tutorial.md`——理解 Diplomacy 的最佳入口 |
| `regression/` | CI/夜间回归测试 | `Makefile`、`run-test-bucket` |
| `scripts/` | 工具脚本 | `debug_rom/`（生成调试 ROM 内容）、`vlsi_mem_gen`、`vlsi_rom_gen`、`RocketSim.py` 系列、`tracegen.py` 等 |
| `build.sc` / `common.sc` | **构建系统（mill）** | 定义 `rocketchip` 模块、Chisel 版本、生成器 main class |
| `Makefile` | 顶层便捷构建入口 | `make verilog` → 调用 mill 生成 Verilog |
| `flake.nix` / `overlay.nix` | Nix 开发环境 | 提供可复现的 JDK/Scala/mill 环境 |
| `dependencies/` | git submodule（构建依赖） | `chisel`、`cde`（参数库）、`diplomacy`、`hardfloat`（浮点单元） |
| `README.md` | 官方文档 | **必读**，第 2 节含各 package 的官方定位描述 |
| `RocketChip_Technical_Charter_8-23-2024.pdf` | 项目技术章程 | 治理/路线图，工程管理参考 |
| `CHANGELOG.md` | 变更日志 | 追版本差异用 |

---

## 2. 仓库的三种「东西」——先分清再读代码

初学者读 rocket-chip 最容易混淆的地方，是把三类完全不同层次的东西混在一起看。建议按这个顺序建立心智模型：

**第一类：RTL 生成代码（硬件本体）** — `rocket/`、`tile/`、`tilelink/`、`amba/`、`devices/`、`jtag/`、`interrupts/`、`prci/`、`regmapper/`、`trace/`
这些是**真的会变成电路**的 Chisel 代码。

**第二类：基础设施 / 元编程（不是硬件）** — `diplomacy/`、`util/`、`resources/`、`aop/`
`diplomacy/` 是 Chisel 之上的**两阶段 elaboration 框架**，用来在生成期协商参数和连接；`util/` 是通用 Scala/Chisel 工具函数；`resources/` 处理 device tree / 地址区间等「资源描述」。

**第三类：测试与验证（不是产品）** — `groundtest/`、`unittest/`、`formal/`、`system/TestHarness.scala`、`system/RocketTestSuite.scala`
`groundtest/` 生成的是**综合化的压力测试器**（随机内存访问流），用来压测 uncore；`system/` 里的 `ExampleRocketSystem` 才是真正给综合用的顶层。

⚠️ 常见误区：把 `ExampleRocketSystem` 直接拿去上板。它**没有板级外设**（没有 UART、没有 DDR 控制器），只是一个「裸 SoC + 若干 AXI 端口」。这正是本次思考题要补的部分。

---

## 3. `src/main/scala/` 逐包详解

### 3.1 `rocket/` — Rocket 处理器核本体（33 个文件）

这是「CPU 微架构」所在，也是体系结构课最该细读的地方。

| 文件 | 内容 | 体系结构看点 |
|---|---|---|
| `RocketCore.scala` | **核的主 datapath** | 顺序（in-order, single-issue）五级流水：IF → ID → EX → MEM → WB；旁路网络、冲突停顿、`take_pc`/`pc_redirect` 的优先级仲裁 |
| `IDecode.scala` / `Decode.scala` | 指令译码表 | 用 Scala 表驱动生成译码逻辑，`Instructions.scala` 是 RISC-V 编码常量表 |
| `Instructions.scala` / `Instructions32.scala` / `CustomInstructions.scala` | 指令编码常量 | RV64G / RV32 / 自定义扩展 |
| `ALU.scala` / `AMOALU.scala` / `Multiplier.scala` | 执行单元 | 整数 ALU、原子操作 ALU、流水化乘法器（可配 `mulDiv` 参数） |
| `Frontend.scala` / `IBuf.scala` / `BTB.scala` | 取指前端 | BTB 分支预测、分支历史、取指缓冲；Rocket 用最简单的静态/简单动态预测 |
| `ICache.scala` / `DCache.scala` / `NBDcache.scala` / `HellaCache.scala` | **L1 I$/D$** | Rocket 的 L1 是**非阻塞**的（NBDcache = Non-Blocking D-Cache）：MSHR（miss status holding register）支持多笔并发 miss；`HellaCache.scala` 定义了 D$ 的通用接口与 `HellaCacheReq/Resp` |
| `HellaCacheArbiter.scala` / `SimpleHellaCacheIF.scala` | 多个主设备共享 D$ | 例如取指前端/PTW/RoCC 加速器争用 D$ 时的仲裁 |
| `TLB.scala` / `PTW.scala` / `TLBPermissions.scala` | **MMU** | 两级页表（Sv39/Sv48）、TLB 结构与 refill、硬件 page-table walker；`PMP.scala`/`PMA.scala` 是物理内存保护/属性 |
| `CSR.scala` | **控制状态寄存器** | 机器/用户/监督模式 CSR 全集（`mstatus`/`mepc`/`mcause`/`satp`…），是理解特权态与中断的入口 |
| `Breakpoint.scala` / `DebugROB.scala` | 调试断点 | 硬件断点、调试指令退休缓冲 |
| `VectorUnit.scala` | 向量扩展（V） | 可选的 RVV 实现，与 hardfloat 协作 |
| `RVC.scala` | 压缩指令（C） | 16 位指令展开 |
| `ScratchpadSlavePort.scala` | 紧耦合内存端口 | 给加速器用的 scratchpad 访问路径 |
| `Events.scala` / `Consts.scala` / `package.scala` | 性能事件、常量、包对象 | `Consts.scala` 里有 `CacheBlockBytes=64` 等全局常量 |
| `Configs.scala` | **核参数配置** | `WithNBigCores`/`WithNMedCores`/`WithNSmallCores`/`WithRV32`/`WithHypervisor` 等 trait，直接决定核的规模 |

**读代码建议**：从 `RocketCore.scala` 的 `class Rocket` IO 定义入手，看 `io.imem`（取指）和 `io.dmem`（访存）两个接口，再顺着 `stall`/`kill` 信号理清流水线控制。

### 3.2 `tile/` — Tile 封装层（11 个文件）

Tile = **核 + 它私有的外围**（L1、FPU、RoCC 加速器、中断、时钟域），是层次化设计的一层。

- `BaseTile.scala`：定义 tile 的抽象接口，负责把核挂到系统总线上（`masterNode`）并接中断（`intInNode`）。
- `RocketTile.scala`：**Rocket 的具体 tile**，把 `Rocket` 核、`NBDcache`、`FPU`、`PTW`、`TLB`、RoCC 组合在一起。
- `FPU.scala`：把 `hardfloat` 的 FMA 等运算单元包成流水线；`FPU` 的 `fpuOpt` 是可选参数。
- `Halt.scala` / `Interrupts.scala` / `BusErrorUnit.scala` / `CustomCSRs.scala`。
- `tile/Rocc.scala`：**RoCC（Rocket Custom Coprocessor）** 接口——这是把用户自定义加速器挂进 Rocket 流水的官方路径，对「上板后做加速器」非常关键。

### 3.3 `tilelink/` — 片内总线协议 TileLink（44 个文件）

Rocket Chip 的**原生总线协议**是 TileLink，不是 AXI。理解这点对思考题至关重要。

- `Bundles.scala` / `Parameters.scala`：TL 的通道定义与参数。TL 有 5 个通道：**A**（请求）、**B**（探测）、**C**（探测响应）、**D**（数据）、**E**（应答）。
- `Xbar.scala`：交叉开关（crossbar），按地址路由。
- `Nodes.scala`：`TLManagerNode` / `TLClientNode` / `TLAdapterNode` 等 Diplomacy 节点。
- `Fragmenter.scala`：把大传输切成总线位宽允许的小块（`TLFragmenter`）。
- `WidthWidget.scala`：位宽转换（`TLWidthWidget`）。
- `Buffer.scala`：插入流水寄存器/时钟域跨越缓冲。
- `ToAXI4.scala` / `ToAHB.scala` / `ToAPB.scala`：**TL → 其他协议的转换**。
- `FIFOFixer.scala` / `SourceShrinker.scala` / `Filter.scala` / `RegionReplicator.scala`：各种约束适配器。
- `ClockCrossing.scala` / `AsyncCrossing.scala`：同步/异步时钟域跨界。

> 📌 **思考题关键**：`subsystem/Ports.scala` 里外露的 AXI 端口，正是「`TLToAXI4()` + `AXI4IdIndexer` + `AXI4UserYanker` + `AXI4Fragmenter`/`AXI4Buffer`」这条转换链的产物。也就是说 **Rocket 内部跑 TL，出片才变成 AXI**。

### 3.4 `amba/` — AMBA 协议实现（51 个文件，仓库中文件最多的 RTL 包）

按协议分子目录，结构对称：

- `amba/axi4/`：AXI4 全套。关键文件是 `ToTL.scala`（**AXI4 → TL**，`AXI4ToTL`）和 `Nodes.scala`（`AXI4MasterNode`/`AXI4SlaveNode`）。还有 `Fragmenter.scala`、`UserYanker.scala`（剥离 user 信号）、`IdIndexer.scala`（AXI ID 重映射）、`Deinterleaver.scala`、`Xbar.scala`、`Buffer.scala`、`AsyncCrossing.scala`、`Credited.scala`、`Filter.scala`、`Monitor.scala`（协议检查器）、`SRAM.scala`。
- `amba/ahb/`：AHB-Lite 实现 + `ToTL.scala`。
- `amba/apb/`：APB 实现 + `ToTL.scala`；`RegisterRouter.scala` 是「APB 寄存器文件」生成器。
- `amba/axis/`：AXI-Stream 实现（无地址，纯流式）。

**为什么有 51 个文件这么多？** 因为 AMBA 是外部世界的通用语言：FPGA 的 PS 侧、DDR 控制器（MIG）、UART/DMA 硬核 IP 全都说 AXI/APB。Rocket 想接上它们，就必须自带这套「翻译+适配」层。

### 3.5 `devices/` — 外设实现

**`devices/debug/`（调试子系统的核心）**

| 文件 | 作用 |
|---|---|
| `Debug.scala` | **RISC-V Debug Module（DM）**——实现 RISC-V External Debug Support 规范：hart 控制、抽象命令执行 |
| `DebugTransport.scala` | **DTM（Debug Transport Module）**，把 JTAG 时序翻译成 **DMI**（Debug Module Interface）事务 |
| `DMI.scala` | DMI 总线 bundle 定义（`DMIIO`、`ClockedDMIIO`） |
| `APB.scala` | APB 形式的调试访问路径 |
| `DebugRomContents.scala` | 调试 ROM 的指令序列（`debug_rom`，hart 进入调试模式后从这里取指执行） |
| `SBA.scala` | **System Bus Access**——让调试器直接读写系统内存（配合 `WithDebugSBA`） |
| `dm_registers.scala` / `abstract_commands.scala` | DM 寄存器映射与抽象命令（读写 GPR、执行程序等） |
| `Custom.scala` / `Periphery.scala` | 定制调试逻辑、片级接线 |

> 📌 **关键文件是 `devices/debug/Periphery.scala`**，它定义了 `DebugIO`、`HasPeripheryDebug`、以及 `ExportDebug` 的三种协议选择：**DMI / JTAG / APB**（`case object DMI/JTAG/CJTAG/APB`）。第 162–184 行的 `instantiateJtagDTM` 就是把 `SystemJTAGIO`（TCK/TMS/TDI/TDO）接到 DTM 上的地方。**上板时 JTAG 引脚就从这里引出。**

**`devices/tilelink/`（TL 从设备/内置外设）**

| 文件 | 作用 |
|---|---|
| `BootROM.scala` | 启动 ROM（内容来自 `bootrom/bootrom.img`），Rocket 上电第一条指令的所在地 |
| `MaskROM.scala` | 掩膜 ROM |
| `CLINT.scala` | **Core-Local Interruptor**：`mtime`/`mtimecmp` 定时器 + 软件中断（RISC-V 标准） |
| `Plic.scala` | **Platform-Level Interrupt Controller**：外部中断汇聚与优先级 |
| `TestRAM.scala` | 一个简单的片上 TL RAM（**可在 FPGA 上用 BRAM 替代 DDR**） |
| `Error.scala` / `DevNull.scala` / `Zero.scala` | 错误设备（访问未映射地址返回错误）、写丢弃、读恒零 |
| `BusBlocker.scala` / `BusBypass.scala` / `ClockBlocker.scala` / `Deadlock.scala` | 总线隔离/旁路/时钟封锁/死锁诊断 |
| `MasterMux.scala` | 主设备多路选择 |
| `CanHaveBuiltInDevices.scala` | 「内置设备」的挂载 trait |

**`devices/tilelink/TestRAM.scala` 与 `WithScratchpadsOnly` 是「不要求 DDR」这个条件的关键**——完全可以把程序放在片上 SRAM。

### 3.6 `subsystem/` — 系统集成层（21 个文件）★思考题主战场

这一层负责把核、总线、外设**组装成一个 SoC**，并决定**对外引出哪些端口**。

**总线层次（Rocket Chip 的经典 5 总线拓扑）**

| 总线 | 文件 | 定位 | 默认频率 |
|---|---|---|---|
| **SBUS** (System Bus) | `SystemBus.scala` | 系统总线，连接各 tile 与内存通路 | 跟核同域 |
| **MBUS** (Memory Bus) | `MemoryBus.scala` | 内存总线，通往 DDR 控制器 | — |
| **PBUS** (Periphery Bus) | `PeripheryBus.scala` | 外设总线（UART 等挂在上面） | 100 MHz |
| **FBUS** (Frontend Bus) | `FrontBus.scala` | 前端总线，连 MMIO | — |
| **CBUS** (Control Bus) | `Configs.scala` 中 `ControlBusKey` | 控制总线（BootROM、调试、CLINT/PLIC 挂这里） | 100 MHz |

- `BaseSubsystem.scala`：子系统基类，定义 `location`、参数视图等。
- `RocketSubsystem.scala`：**Rocket 版子系统**，用 `with CanHavePeripheryCLINT with CanHavePeripheryPLIC with HasPeripheryDebug` 把 CLINT/PLIC/调试挂上（文件第 44–55 行）。
- `Ports.scala`：**★★★ 最重要的文件**，定义所有对外 AXI/TL 端口，详见第 4 节。
- `Configs.scala`：`BaseSubsystemConfig`（默认地址映射、总线位宽、频率）+ 大量 `With*` 配置 trait。
- `HasTiles.scala` / `HierarchicalElement.scala` / `Cluster.scala`：层次化元素与多核簇（cluster）支持。
- `CrossingWrapper.scala`：时钟/复位域跨越封装。
- `BusTopology.scala`：总线拓扑定义。
- `RTC.scala`：实时时钟。
- `InterruptBus.scala`：中断总线。
- `Litex.scala`：**与 LiteX 框架集成的配置**，定义了 `WithLitexMemPort`（0x8000_0000、2 GB）、`WithLitexMMIOPort`（0x1000_0000、1.75 GB）、`WithLitexSlavePort`——**做 SoC 上板时非常值得参考的现成模板**。

**默认地址映射（来自 `BaseSubsystemConfig`，`subsystem/Configs.scala`）**

| 区域 | 基地址 | 大小 | 端口 |
|---|---|---|---|
| 外部内存 ExtMem | `0x8000_0000` | 256 MB（默认） | AXI4 Mem Port |
| 外部 MMIO ExtBus | `0x6000_0000` | 512 MB | AXI4 MMIO Port |
| 错误设备 | `0x3000` | 4 KB | 内置 |
| BootROM | 由 `BootROMLocated` 决定 | — | CBUS |

### 3.7 `diplomacy/` — 二次规划框架（7 个文件，但概念分量最重）

- `AddressSet` / `RegionType` / `TransferSizes` / `IdRange` / `BufferParams`（在 `package.scala` 与参数文件中）：**地址集合、传输尺寸、ID 范围**的代数运算。
- `Nodes.scala` 相关：`SourceNode` / `SinkNode` / `NexusNode` / `AdapterNode` / `IdentityNode` / `MixedAdapterNode`。
- `LazyModule`：模块在 elaboration 的第一阶段只做「协商」，第二阶段才生成电路——这就是 `InModuleBody` / `LazyModuleImp` 的由来。

**核心思想**：一个模块不硬编码「我接谁」，而是声明「我需要什么、我提供什么」，由框架在生成期把 `TLToAXI4`、`AXI4IdIndexer` 等适配器**自动插入**到合适的边上。所以 `Ports.scala` 里那些 `:=` 串起来的链是「协商出的最优路径」，不是手写死的连线。

### 3.8 其余包

| 包 | 文件数 | 作用 |
|---|---|---|
| `util/` | 54 | 通用工具：`AsyncResetReg`、`ShiftReg`、`ClockDivider`、`PlusArg`、`ElaborationArtefacts`（生成附件）、`BundleField`、`ReorderQueue`、`HellaQueue` 等。**`util/` 是读其他包的润滑剂** |
| `interrupts/` | 10 | 中断汇聚/同步/交叉（`IntXbar`、`IntSyncCrossing`） |
| `prci/` | 15 | **Power/Reset/Clock/Interrupt 域管理**：`ClockSinkNode`、`ClockSourceNode`、`ResetCrossingType`、各种 clock divider —— 上板时时钟树的布置靠它 |
| `regmapper/` | 8 | 由寄存器描述自动生成**总线从设备**（`RegMapper`），是写自定义外设的利器 |
| `resources/` | 7 | Device Tree 生成（`DTSModel`）、地址区间资源描述（`MemoryDevice`、`SimpleBus`） |
| `trace/` | 7 | 指令 trace 输出（`TraceEncoder`），用于性能分析/调试 |
| `groundtest/` | 8 | 综合化内存压力测试器（**不是产品**） |
| `unittest/` | 5 | 单模块可综合测试框架（`UnitTestSuite`） |
| `jtag/` | 6 | JTAG TAP 状态机与移位链（见第 5 节） |
| `system/` | 6 | 顶层：`ExampleRocketSystem`、`TestHarness`、`SimAXIMem`、`Configs`（所有 `*Config` 集中于此） |
| `formal/` `examples/` `aop/` | 各 1 | 形式化验证示例、示例代码、AOP 切面 |

---

## 4. ★ 端口定义详解（`subsystem/Ports.scala`）

这是思考题的直接技术依据。该文件定义了 **6 种**可选端口，通过给 `BaseSubsystem` 混入（mix in）对应 trait 来开启：

| trait | 字段 | 方向 | 用途 | IO 名 |
|---|---|---|---|---|
| `CanHaveMasterAXI4MemPort` | `ExtMem` | **主机**（Rocket→外） | 访问外部 DRAM | `mem_axi4` |
| `CanHaveMasterAXI4MMIOPort` | `ExtBus` | **主机** | 访问外部 MMIO 设备 | `mmio_port_axi4` |
| `CanHaveSlaveAXI4Port` | `ExtIn` | **从机**（外→Rocket） | 让外部（如 PS）访问内部存储 | `l2_frontend_bus_axi4` |
| `CanHaveMasterTLMMIOPort` | `ExtBus` | 主机 | TL 版本的 MMIO | `mmio_port_tl` |
| `CanHaveSlaveTLPort` | `ExtIn` | 从机 | TL 版本从端口 | `l2_frontend_bus_tl` |
| （内置设备） | — | — | BootROM/CLINT/PLIC/Debug/TestRAM | 挂在 CBUS/PBUS 内部 |

**`mem_axi4`（第 54–121 行）**：`CanHaveMasterAXI4MemPort` 把 `mbus`（内存总线）接到 AXI4 从节点，中间插了这条适配链：

```scala
mbus.coupleTo("memory_controller_port_named_axi4") {
  (memAXI4Node := AXI4UserYanker()      // 剥离 TL 的 user bits
               := AXI4IdIndexer(idBits) // 重映射 AXI ID（默认 4 bit）
               := TLToAXI4()            // ★ TL → AXI4 协议转换
               := TLWidthWidget(mbus.beatBytes)  // 位宽对齐
               := mem_bypass_xbar := _)
}
```

**`l2_frontend_bus_axi4`（第 157–185 行）**：从端口是反方向的——外部 AXI 主设备（**比如 Zynq 的 PS**）通过它来访问 Rocket 的 L2/内存：

```scala
fbus.coupleFrom("slave_port_axi4") {
  (_ := TLBuffer() := TLFIFOFixer() := TLWidthWidget(beatBytes)
     := AXI4ToTL()                            // ★ AXI4 → TL
     := AXI4UserYanker(...) := AXI4Fragmenter() := AXI4IdIndexer(1)
     := l2FrontendAXI4Node)
}
val l2_frontend_bus_axi4 = InModuleBody { l2FrontendAXI4Node.makeIOs() }
```

> 💡 `makeIOs()` 是 Diplomacy 的魔法：它把 Chisel 内部 bundle **拉成模块的顶层端口**，生成 Verilog 后就是 `io_mem_axi4_0_aw_valid`、`io_l2_frontend_bus_axi4_0_ar_ready` 这类信号名。这就是「把 CPU 变成 IP」的机制。

**`mmio_port_axi4`（第 124–154 行）**：与 mem 类似，但地址区域是 `ExtBus`（默认 `0x6000_0000`，512 MB），且链上多了 `AXI4Buffer` 和 `AXI4Deinterleaver`——因为 MMIO 设备响应慢、且可能乱序，需要额外缓冲和反交织。

---

## 5. JTAG 与调试链路

理解「上板后怎么下载/调试程序」，必须走通这条链：

```
PC(OpenOCD/GDB)
   │  USB
   ▼
JTAG 电缆 (FT2232)
   │  TCK/TMS/TDI/TDO
   ▼
[jtag/JtagTap.scala]      ← JtagTapController：TAP 状态机（16 态 IEEE 1149.1）
   │                        实现 ShiftIR / ShiftDR / CaptureDR / UpdateDR
   ▼
[devices/debug/DebugTransport.scala]  DebugTransportModuleJTAG：JTAG → DMI 事务
   │  DMI (addr/data/op, 32 bit)
   ▼
[devices/debug/Debug.scala]  Debug Module（DM）：hart 控制、抽象命令、SBA
   │  TL / APB
   ▼
Rocket 核（通过 hart debug 状态 & debug_rom）
```

- `jtag/JtagStateMachine.scala`：IEEE 1149.1 标准 16 态状态机。
- `jtag/JtagTap.scala`：`JtagTapController`（IR/DR 移位、TDO 在 TCK 下降沿翻转，见第 88–93 行）、`JtagTapGenerator`（把多条 data register chain 按 IR 指令选择，第 147–261 行）。
- `jtag/JtagShifter.scala`：`CaptureUpdateChain`、`CaptureChain`、`JtagBypassChain`。
- `devices/debug/DebugTransport.scala` 中的 `DebugTransportModuleJTAG` 由 `Periphery.scala:162` 的 `instantiateJtagDTM` 实例化。

**两条选择（`case object` 在 `devices/debug/Periphery.scala:23-27`）**：
- `ExportDebug` 的 `protocols` 设为 `Set(JTAG)` → 引出 `SystemJTAGIO`（TCK/TMS/TDI/TDO + reset + mfr_id…），由芯片内部自带 DTM。**FPGA 上板和真实芯片都用这条。**
- 设为 `Set(DMI)` → 直接引出 32 位 DMI，由外部 DTM 驱动（仿真 `SimDTM` 用这条）。
- 设为 `Set(APB)` → 通过 APB 寄存器访问 DM（`WithDebugAPB`）。

`ExportDebug.protocols` 的默认值是 `Set(DMI)`；`WithJtagDTM`（`subsystem/Configs.scala:222`）把它改成 `Set(JTAG)`。**注意 `Periphery.scala:127-134` 有三条 `require` 互斥断言**：DMI/JTAG/APB 三者不能共存。

---

## 6. 构建系统与运行方式

### 6.1 工具链

- **mill**（`build.sc`）是唯一的构建工具；`Makefile` 只是薄包装。
- Scala **2.13.12**，Chisel **6.7.0**（`build.sc:12-18`），可切换到「从源码构建 Chisel」的 `"source"` 交叉版本。
- 依赖 submodule：`dependencies/{chisel,cde,diplomacy,hardfloat}`。
- `flake.nix` 提供可复现环境（README 的 IDE 章节要求用 `nix develop -c mill ...` 生成 BSP 配置）。

### 6.2 生成 Verilog

```bash
# 顶层 Makefile（Makefile:9-10）
make verilog
# 实际执行：
mill emulator[freechips.rocketchip.system.TestHarness,freechips.rocketchip.system.DefaultConfig].mfccompiler.compile

# 指定配置（README）
make verilog CONFIG=freechips.rocketchip.system.DefaultSmallConfig
```

注意 `Makefile` 里 `MODEL ?= TestHarness` —— **默认目标是 `TestHarness`（带测试激励的仿真外壳），不是 `ExampleRocketSystem`**。上板要生成的是 `ExampleRocketSystem`（或自研顶层）。

### 6.3 仿真（Verilator）

`src/main/resources/csrc/emulator.cc` 里定义了 plusarg：
- `+loadmem=<file>`：把二进制预加载进内存
- `+jtag_rbb_enable=1`：开启 remote bit-bang（**让 OpenOCD 连上仿真里的 CPU**）
- `+max-cycles=`、`+verbose`

### 6.4 已内置的 Config（`system/Configs.scala`）

| Config | 说明 |
|---|---|
| `DefaultConfig` | 1 个大核 + 相干总线 + `BaseConfig` |
| `DefaultSmallConfig` | 1 个小核（面积小，**FPGA 友好**） |
| `DefaultRV32Config` | RV32 |
| `DefaultBufferlessConfig` | 无 buffer 的 broadcast hub |
| `DualCoreConfig` / `DualBankConfig` / `DualChannelConfig` … | 多核/多 bank/多内存通道 |
| `TinyConfig` | 最小核，**无内存端口、无 cache bank** |
| `MemPortOnlyConfig` / `MMIOPortOnlyConfig` | 只留某类端口 |
| `BaseFPGAConfig` | `BaseConfig + WithCoherentBusTopology` |
| **`DefaultFPGAConfig`** | **`WithNSmallCores(1) + BaseFPGAConfig` ← FPGA 上板起点** |
| `CloneTileConfig` | 复制 tile（多核同构） |

---

## 7. 与「上板」直接相关的事实清单（速查）

1. **协议边界在 AXI4**：Rocket 内部是 TileLink，出模块即 AXI4（`Ports.scala`）。
2. **三类可选外部端口**：`mem_axi4`（主）、`mmio_port_axi4`（主）、`l2_frontend_bus_axi4`（从）。
3. **默认地址映射**：内存 `0x8000_0000` / MMIO `0x6000_0000`，可用 `WithCustom*Port` 改。
4. **没有板级外设**：`ExampleRocketSystem` 不含 UART、不含 DDR 控制器、不含以太网——必须自己补。
5. **可在没有 DDR 的情况下跑**：用 `TestRAM`（BRAM）或 `WithScratchpadsOnly`。
6. **调试入口是 JTAG**：`WithJtagDTM` + `ExportDebug.protocols=Set(JTAG)`，DTM 在 `devices/debug/Periphery.scala`。
7. **时钟/复位域靠 `prci/`**：`RocketCrossingParams` 的 `crossingType`（`SynchronousCrossing`/`AsynchronousCrossing`/`RationalCrossing`）决定核时钟与总线时钟关系。
8. **`WithLitex*Port` 是现成模板**：`subsystem/Litex.scala` 给出了把 Rocket 接到一个外部 SoC 框架的地址/位宽参数范例。
9. **参考实现在仓库外**：`ucb-bar/fpga-zynq`（Zynq 板）、`sifive/freedom`（Arty/VC707 板）展示了完整上板流程，rocket-chip 本体只提供 RTL 生成。
10. **生成产物位置**：mill 的输出在 `out/`（`Makefile:clean` 里 `rm -rf out/`）；`verilog` 任务的产物是 SoC + 若干 `.v` 文件 + `.d` 文件，供 Vivado 直接添加为设计源。

---

## 8. 阅读路线建议（给查漏补缺用）

| 目标 | 建议路径 |
|---|---|
| 搞懂 CPU 微架构 | `rocket/RocketCore.scala` → `IDecode.scala` → `DCache.scala`/`NBDcache.scala` → `PTW.scala`/`TLB.scala` → `CSR.scala` |
| 搞懂 SoC 集成 | `subsystem/Ports.scala` → `subsystem/BaseSubsystem.scala` → `system/ExampleRocketSystem.scala` |
| 搞懂总线协议 | `tilelink/Bundles.scala` → `tilelink/Xbar.scala` → `tilelink/ToAXI4.scala` → `amba/axi4/Bundles.scala` |
| 搞懂 Diplomacy | `docs/src/diplomacy/adder_tutorial.md` → `diplomacy/` → `tilelink/Nodes.scala` |
| 搞懂调试 | `jtag/JtagTap.scala` → `devices/debug/DebugTransport.scala` → `devices/debug/Debug.scala` → `devices/debug/Periphery.scala` |
| 搞懂配置系统 | `system/Configs.scala` → `subsystem/Configs.scala` → `rocket/Configs.scala` |

---

*本文档基于本地仓库 commit `ece7b9a`（"Merge pull request #3824"）实际代码编写，全部文件路径与行号均可在仓库中核对。*
