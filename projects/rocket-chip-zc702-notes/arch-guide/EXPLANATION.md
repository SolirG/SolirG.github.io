# Rocket CPU 架构图 · 配套解读

> 配套文件：`img/rocket_arch.svg`（矢量图）、`img/rocket_arch.png`（位图）
> 仓库：`chipsalliance/rocket-chip`，commit `ece7b9a`
> 说明：图中的文字只保留**模块名 / 信号名 / 文件名**，本文负责把"图里为什么这么画"讲清楚。

---

## 0. 先建立地图：图上一共有几层"盒子"

图里盒子的**嵌套关系**就是代码里的**嵌套关系**，读图顺序建议由外向内：

```
例化时的层级                              对应代码
─────────────────────────────────────────────────────────────
RocketTile（最外层大框）            tile/RocketTile.scala
 ├─ Frontend（取指前端）            rocket/Frontend.scala
 ├─ RocketCore（流水线主干）         rocket/RocketCore.scala
 ├─ FPU                            tile/FPU.scala
 ├─ RoCC                           rocket/LazyRoCC.scala
 ├─ CSR                            rocket/CSR.scala
 ├─ MMU：ITLB / DTLB / PTW         rocket/TLB.scala、PTW.scala
 ├─ L1 D$（NBDcache）               rocket/DCache.scala
 └─ Debug                         rocket/DebugROB.scala 等
```

**关键理解**：`RocketTile` 才是"一个完整的 CPU 核 + 它的 L1 缓存 + MMU + 中断/调试接口"。
`RocketCore` 只是其中的**执行部分**，它本身不包含缓存，通过 `imem` / `dmem` 两个端口对外要指令和数据。

```scala
// rocket/RocketCore.scala L142-143
val imem = new FrontendIO      // 取指口，接到 Frontend
val dmem = new HellaCacheIO    // 访存口，接到 L1 D$（经 Arbiter）
```

所以图上 **Frontend 和 L1 D$ 是画在 RocketCore 外面的**——这是有意的，不是画错。

---

## 1. 前端 Frontend：3 级取指

**代码位置**：`rocket/Frontend.scala`

Rocket 的取指是**独立的三级小流水线**（s0 / s1 / s2），和主流水线（ID/EX/MEM/WB）分开。图上从左上角一路向右的三连框就是它：

| 阶段 | 图上标注 | 实际做什么 |
|---|---|---|
| **s0** | PC 生成 | 由 PC 选择逻辑算出下一个取指地址。有分支预测时来自 BTB/RAS，否则 PC+4 |
| **s1** | ICache 访问 | 拿 s0 算出的地址去访问 ICache（虚拟地址 → 需要 ITLB 翻译） |
| **s2** | 对齐 · 展开 | 取出的一行里做对齐（一条指令可能跨 cacheline），把压缩指令（RVC，16-bit）展开成 32-bit |

为什么单独列出来？因为**取指和执行的解耦**非常关键：s2 之后进入 `fq`（见下），fq 有 5 条指令的缓冲，主流水线因为 cache miss、结构冒险而停顿的时候，前端可以继续预取。这就是图上把 `fq` 画成独立盒子的原因。

**几个容易忽略的模块**：

- **`fq` ShiftQueue（5 深度取指队列）**
  代码里是一个 `ShiftQueue`，深度 5。它是前端和执行之间的**弹性缓冲**。图上标注"5 深度取指队列"。
  位置：`Frontend.scala` L91 附近。

- **IBuf（指令缓冲）**
  负责 **RVC 展开**和指令重定向。Frontend.scala 里叫 `ibuf`，内部又是一个小队列。图上是 fq 右侧的 `IBuf`。

- **BTB / RAS（分支预测）**
  BTB = 分支目标缓冲，RAS = 返回地址栈。s0 用它们预测下一条 PC。图上有虚线箭头回指 s0，因为它是"反馈"到 PC 生成的。
  代码：`Frontend.scala` 里的 `btb`、`ras` 实例。

- **ICache（L1 指令缓存）**
  图上前端框底部用**虚线大框**画的 `ICache`，虚线表示它是"L1 缓存"，在 Tile 内与 D$ 并列（不是 RocketCore 的内部部件）。文件是 `rocket/ICache.scala`。
  图中还标了 `ITIM`——如果配置了 instruction tightly-integrated memory，这一段可以换成紧耦合指令存储器。

**图上的 `ITLB`**：地址翻译在 s1 阶段发生（要拿物理地址去查 ICache）。图上前端的 ITLB 与左下角 MMU 里的 ITLB 是**同一个东西的两种视图**：画在前端是"用在哪"，画在 MMU 是"属于谁"。

---

## 2. 主流水线 RocketCore：经典的 5 级顺序单发射

**代码位置**：`rocket/RocketCore.scala`

图右侧纵向排列的四个大框（ID / EX / MEM / WB）就是主流水线。注意图上实际是 **5 级**，但第一级 IF 已经由 Frontend 承担，所以 RocketCore 内部只画 4 个：

```
Frontend(s0 s1 s2) ──Inst──▶ ID ─▶ EX ─▶ MEM ─▶ WB
                                         │
                                         └──dmem──▶ L1 D$
```

**每一级的职责与代码里的信号名**（图上每级框内第二行就是这些信号）：

| 级 | 图上描述 | 关键信号 | 说明 |
|---|---|---|---|
| **ID** | 译码 · 寄存器读 · 冒险检测 | `id_ctrl` `id_reg_valid` | 译码出控制信号；读寄存器堆；检测 RAW 冒险（`hazard`）；CSR 读也在这级发起 |
| **EX** | ALU · 分支解析 · 地址生成 | `ex_ctrl` `ex_reg_valid` | 执行 ALU 运算；**分支真正在这里解析**（和前端 BTB 的预测做对比，错了就 redirect）；算出访存地址 |
| **MEM** | 访存请求 · 非对齐处理 | `mem_ctrl` `mem_reg_valid` | 向 L1 D$ 发 load/store 请求；处理非对齐访问；异常/中断在这里被"抓住" |
| **WB** | 写回寄存器堆 · 异常提交 | `wb_ctrl` `wb_reg_valid` | 结果写回 RegFile；`wb_reg_valid` 拉高时指令正式退休（retire），此时才提交异常 |

**为什么要画出 `xx_reg_valid` 这些信号？**
因为它们是理解 Rocket 流水线的钥匙：
- `*_reg_valid` 表示"这一级当前有效指令"
- `*_ctrl` 是打包好的控制信号束（`IDCtrl`/`EXCtrl`/`MemCtrl`）
- 一旦发生 flush（分支预测错、异常、中断），这些 valid 会被清掉，整条流水线气泡

**MEM 与 D$ 之间的那条横向粗箭头**就是 `dmem` 端口，图上标了 `dmem`。

---

## 3. 寄存器堆 RegFile

**代码位置**：`RocketCore.scala` 里的 `regfile`（`new RegisterFile(...)`）

- **32 × 64-bit**：因为 RV64，通用寄存器是 64 位；`x0` 恒为 0（代码里靠写 x0 时屏蔽实现）
- **2 读 1 写端口**：ID 级同时读 rs1、rs2；WB 级写 rd
- 图右下角写的"**旁路网络**"，指的是读出的数据不一定是 RegFile 的真实值，可能被旁路替换

---

## 4. 旁路（Bypass / Forwarding）—— 图最右侧那一列

**为什么要单独画一列？**
因为旁路是**跨级连线**，画进流水线框里会非常乱。所以图上把它抽成右侧独立的一列，四条短线虚线横穿回各级，代表四条旁路通路：

| 图上标注 | 含义 | 解决的冒险 |
|---|---|---|
| `EX→EX` | EX 级结果直接给下一条的 EX 级 | ALU 结果紧跟使用 |
| `MEM→EX` | MEM 级结果（load 数据/ALU 结果）给 EX | load 后紧跟使用 |
| `MEM→MEM` | MEM 级结果给下一条的 MEM 级 | store 数据依赖 |
| `WB→ID` | 已在 WB 的结果提前送回 ID 读口 | 最经典的一条 |

**代码里的实现**：`RocketCore.scala` 中 ID 级读口前的 `bypass_src` / `ex_reg_rs_bypass` 等 mux 逻辑。旁路的存在让大部分 RAW 冒险**不需要真的插气泡**，只有 load-use 这种真正来不及的情况才 stall 一拍。

---

## 5. CSR：控制状态寄存器组

**代码位置**：`rocket/CSR.scala`

图上左下粉色框列出了代表寄存器。分组理解：

| 组 | 寄存器 | 用途 |
|---|---|---|
| 机器模式基础 | `mstatus` `misa` `mie` `mip` | 全局状态、ISA 支持位、中断使能/挂起 |
| 陷入（trap） | `mepc` `mcause` `mtval` `mtvec` | 异常发生时的 PC / 原因 / 附加信息 / 入口地址 |
| 地址翻译 | `satp` | 页表基址（写它= 开启分页） |
| 浮点 | `fcsr` `frm` `fflags` | 浮点舍入模式与异常标志 |
| 计数器 | `cycle` `instret` | 周期数 / 已退休指令数（性能分析靠它） |
| 自定义 | `CustomCSRs` | RoCC 加速器可以插自己的 CSR |

**CSR 怎么和流水线连？** 图上没有画斜穿全图的线（会很乱），而是用了一个小色块 + 文字标注：
> `CSR 读写来自 ID / WB 阶段`

含义：CSR 的**读**在 ID 级发起（译码时就知道要不要读 CSR），**写**在 WB 级提交（和异常一起，保证精确异常）。

---

## 6. MMU：地址翻译

**代码位置**：`rocket/TLB.scala`（ITLB/DTLB）、`rocket/PTW.scala`（页表遍历器）

左下绿色框。三个部分：

1. **ITLB（指令侧 TLB）** —— 前端的 s1 用它做指令地址翻译。图上有虚线箭头连到左下 MMU 的 PTW（miss 时去问 PTW）。

2. **DTLB（数据侧 TLB）** —— **注意：DTLB 实际物理位置在 L1 D$ 内部**，不在 MMU 这个框里。所以图上在 L1 D$ 框里写了一行小字 `DTLB 位于 DCache 内`。画在 MMU 框里只是为了概念归属清晰。

3. **PTW（Page Table Walker）** —— 硬件页表遍历器。
   - 输入：TLB miss 时的虚拟地址
   - 工作：按 Sv39 或 Sv48 格式**逐级读页表**（3 级或 4 级）
   - 内含 **L2TLB**：PTW 内部还有一层更大的 TLB，避免每次都真去读内存
   - `pte_cache`：缓存**非叶节点**的 PTE（页表的中间层条目，复用率高）
   - `PMP / PMA`：物理内存保护与物理内存属性检查

   图上 `PTE 请求` 那条横箭头表示：PTW 自己也要**访存**去读页表，它通过 `HellaCacheArbiter` 借用 L1 D$ 的端口（因为 PTW 不是主流水线，不能独占 D$）。

**TLB 的结构特点**（如果想深入看代码）：set-associative、sectored（一个 entry 覆盖多个页）、PLRU 替换。

---

## 7. L1 D$（NBDcache）—— 图中间下方那块

**代码位置**：`rocket/DCache.scala`（类名 `NBDcache` = Non-Blocking DCache）

**非阻塞**是重点：普通 cache miss 会阻塞整个流水线，而 NBDcache 用 **MSHR**（Miss Status Holding Register）记录多笔正在进行的 miss，miss 期间其他命中请求可以继续服务。

图上框内三块：

- **MSHR** —— "多笔并发 miss 处理"。下面那行 `TLB port · errors · clock_enabled` 是它对外暴露的几个接口。
- **HellaCacheArbiter** —— **多主设备共享 D$** 的仲裁器。图上标了四个主设备：`core / PTW / RoCC / ITIM`。
  - `core`：主流水线的 MEM 级
  - `PTW`：页表遍历器（上面第 6 节提到的 PTE 请求走这里）
  - `RoCC`：自定义加速器的 mem 接口
  - `ITIM`：指令紧耦合存储（若启用）
  
  代码里对应 `tile/RocketTile.scala` 中的 `dcacheArb = LazyModule(new HellaCacheArbiter(1))`。
- **`DCache → TileLink → 出 Tile`** —— D$ 是 Tile 内最后一个处理访存的部件，miss 之后要把请求发到芯片级总线，走 **TileLink** 协议出去。

---

## 8. FPU 与 RoCC —— 右侧两个粉色框

### FPU（`tile/FPU.scala`）
Rocket 的浮点单元，基于 **berkeley-hardfloat** 库（不是自己实现的浮点算法，而是调用成熟库）。图上列了：
- `FMA` 乘加融合
- `F2I / I2F` 整数↔浮点类型转换
- `Div / Sqrt` 除法与开方
- `cp_req / cp_resp` —— 这就是 **RoCC 风格的协处理器接口**！

**重要理解**：FPU 在 Rocket 里**就是一个 RoCC 协处理器**。它不占主流水线的功能单元，而是通过 `cp_req`/`cp_resp` 与主流水线握手。所以图上有一条虚线从 FPU 垂直下落，标注 `cp_req/resp`，落到流水线（准确说是落到 EX/MEM 附近的协处理器端口）。

### RoCC（`rocket/LazyRoCC.scala`）
Rocket Custom Coprocessor，让你**挂自定义加速器**的官方接口。图上列了五个接口：
- `cmd` / `resp` —— 主流水线向加速器发指令、收结果
- `mem` —— 加速器可以自己访存（→ 经 HellaCacheArbiter 借 D$）
- `busy` / `interrupt` —— 状态与中断
- `fpu_req` / `fpu_resp` —— 如果加速器想复用 FPU
- `RoccCommandRouter` —— 多个 RoCC 时的指令路由

**为什么 FPU 和 RoCC 画在一起？** 因为它们**共享同一条通往流水线的路径**（`RoccCommandRouter`），这也是图上有两条并排虚线的原因。

---

## 9. Debug：调试支持

**代码位置**：`rocket/DebugROB.scala`、`rocket/Breakpoint.scala`

右下紫色框：
- **DebugROB** —— 调试指令退休缓冲。调试模式下，指令的退休信息会被记录下来（正常模式直接丢弃），这样调试器才能"看到"历史。
- **Breakpoint** —— 硬件断点，也就是触发器（trigger）单元。
- `hartIsInReset` / `debugUnavail` —— 状态信号：hart 是否在复位、调试是否不可用。

**和上板直接相关**：`ExportDebug` 默认导出 `Set(DMI)`，改成 `WithJtagDTM` 后变成 `Set(JTAG)`。**DMI / JTAG / APB 三者互斥**（`devices/debug/Periphery.scala` L127-134 有 `require` 断言），这是画图时容易忽略但上板必踩的坑。

---

## 10. Tile 边界：最底下两个灰框

这一块回答"**Rocket 核怎么和外部世界连**"，也是上板最关心的部分。

### 左框：TileLink 主端口（masterNode）
- **`TLClientNode`** —— Tile 作为 TileLink 的 **client（发起方）**。CPU 发起访存，所以它是 master/client 角色。
- **5 通道 A B C D E** —— TileLink 的五个通道：
  - A：请求（Put/Get 等）
  - B：探测（Probe，用于缓存一致性）
  - C：探测响应
  - D：数据响应
  - E：确认（Grant Ack）
- **→ 连接到 MBUS / SBUS** —— Tile 出去后先进总线交叉开关。
- **经 `TLToAXI4` 变为 AXI4 出 SoC** —— **这是上板的关键一环**：TileLink 是 Rocket 内部协议，要出芯片给 PS 用必须转成 AXI4（ARM 标准总线）。

### 右框：其他 Tile 内部接口
- `intInNode` —— 中断输入（来自 CLINT / PLIC / 外部引脚）
- `hartIdNode` —— hart ID 与 reset vector（复位后从哪开始执行）
- `clockNode` / `resetNode` —— 时钟与复位域

**这些名字不是随便编的**，是 Diplomacy 框架里的 **node**（节点），在 `RocketTile.scala` 里能看到它们作为 LazyModule 的成员实例化。

---

## 11. 怎么把这张图和"上板"串起来

一句话路径：

```
RocketTile（图上整个大框）
   │ DMEM/IMEM 访存
   ▼
TileLink（图上左下角 masterNode）
   │ TLToAXI4()   ← 协议转换
   ▼
AXI4  (mem_axi4 / mmio_port_axi4 / l2_frontend_bus_axi4)
   │            ← subsystem/Ports.scala 定义
   ▼
Zynq PS-PL 互联（AXI SmartConnect）
   ├─ S_AXI_HP0  → 让 Rocket 访问 DDR
   ├─ M_AXI_GP0  ← 让 PS 配置 Rocket
   └─ 中断 / 时钟 / 复位
```

对应到图上的元素：
- 图的**左框（TileLink masterNode）**→ 就是上面第二步
- **`TLToAXI4`** 写在图的左框最后一行
- 出 AXI4 之后就是 `subsystem/Ports.scala` 里那三个端口的事（那是另一张 `fig_ports` 图的内容）

---

## 12. 读图速查：图上哪些标注对应哪个文件

| 图上标注 | 文件 |
|---|---|
| RocketTile | `tile/RocketTile.scala` |
| Frontend / s0 s1 s2 | `rocket/Frontend.scala` |
| RocketCore / ID EX MEM WB | `rocket/RocketCore.scala` |
| ICache | `rocket/ICache.scala` |
| L1 D$ / NBDcache / MSHR | `rocket/DCache.scala` |
| CSR | `rocket/CSR.scala` |
| ITLB / DTLB | `rocket/TLB.scala` |
| PTW / pte_cache | `rocket/PTW.scala` |
| FPU | `tile/FPU.scala` |
| RoCC | `rocket/LazyRoCC.scala` |
| Debug | `rocket/DebugROB.scala`、`rocket/Breakpoint.scala` |
| HellaCacheArbiter | `tile/RocketTile.scala`（`dcacheArb`） |
| intInNode / hartIdNode | `tile/RocketTile.scala` |

---

## 13. 一句话总结每个模块

| 模块 | 一句话 |
|---|---|
| Frontend | 三级取指（s0 算 PC / s1 查 I$ / s2 对齐展开），带 BTB/RAS 预测，fq 缓冲解耦 |
| RocketCore | 顺序、单发射 5 级流水线，ID 译码 / EX 执行 / MEM 访存 / WB 写回 |
| RegFile | 32×64b，2 读 1 写，靠旁路避免大部分停顿 |
| 旁路网络 | 四条跨级通路（EX→EX / MEM→EX / MEM→MEM / WB→ID） |
| CSR | 特权状态与陷入处理，ID 读 / WB 写，保证精确异常 |
| MMU | ITLB+DTLB+PTW 三级翻译，Sv39/48，含 L2TLB 和 pte_cache |
| L1 D$ | 非阻塞缓存，MSHR 支持并发 miss，Arbiter 让 core/PTW/RoCC 共享 |
| FPU | 基于 berkeley-hardfloat 的浮点单元，以 RoCC 协处理器形式接入 |
| RoCC | 自定义加速器接口（cmd/resp/mem/busy/interrupt） |
| Debug | DebugROB + 硬件断点，默认 DMI，可切 JTAG（与 DMI/APB 互斥） |
| TileLink | Tile 对外主端口，5 通道，出 SoC 前经 TLToAXI4 转 AXI4 |

---

## 14. 端口全景：6 个 trait 与它们的取舍

`subsystem/Ports.scala`（245 行）里定义了一组**可选端口 trait**。端口不是硬编码的，
而是"**贴哪个 trait，就生成哪个端口**"。

### 14.1 完整名单

| 行号 | trait | 协议 | 用途 | 产出端口 |
|---|---|---|---|---|
| L54 | `CanHaveMasterAXI4MemPort` | AXI4 | 内存 | `mem_axi4` |
| L124 | `CanHaveMasterAXI4MMIOPort` | AXI4 | 外设 | `mmio_axi4` |
| L157 | `CanHaveSlaveAXI4Port` | AXI4 | 从口 | `l2_frontend_bus_axi4` |
| L188 | `CanHaveMasterTLMMIOPort` | TileLink | 外设 | `mmio_tl` |
| L224 | `CanHaveSlaveTLPort` | TileLink | 从口 | `l2_frontend_bus_tl` |
| — | （无 TL 版 MemPort） | — | — | — |

规律：**外设 / 从口各有 AXI4 版与 TL 版；内存口只有 AXI4 版。**

### 14.2 trait 是什么

Scala 的 `trait` ≈ Java 的 interface + 可带实现的 mixin。但这里的 trait
**不只是声明，而是"会造硬件"**：

```scala
trait CanHaveMasterAXI4MemPort { this: BaseSubsystem =>
  //                          ↑ 自类型声明：谁贴我，谁必须是 BaseSubsystem
  ...
  val mem_axi4 = InModuleBody { memAXI4Node.makeIOs() }
  //                                     ↑ 把内部节点提升成芯片引脚
}
```

`makeIOs()` 是 Diplomacy 的动作 —— **把内部总线节点变成顶层模块对外的 IO**。
所以 trait 更像"**硬件功能模块的安装包**"，贴上就把端口连同背后的电路一起造出来。

### 14.3 port 对应 Verilog 里的什么

**对应顶层模块的 `input` / `output` 引脚**，一个 AXI 端口会展开成几十根扁平信号：

| Scala 侧 | Verilog 侧 |
|---|---|
| `val mem_axi4 = ...makeIOs()` | 一组 `mem_axi4_0_*` 引脚（AW/W/B/AR/R 五通道各若干根） |
| 一个"概念端口" | 物理上是几十根线 |

验证方法（跑完 `make verilog` 后）：

```bash
grep -n "mem_axi4_0_aw_valid" build/generated_src/*.sv
```

### 14.4 为什么不用 TL 版

| 外部接的设备 | 接口 | 该贴的 trait |
|---|---|---|
| Xilinx DDR 控制器（MIG） | AXI4 | `...AXI4MemPort` |
| Xilinx AXI UART / GPIO | AXI4 | `...AXI4MMIOPort` |
| Zynq PS 的 `M_AXI_GP0` | AXI4 | `CanHaveSlaveAXI4Port` |
| 另一个纯 TL 系统（Litex / chipyard） | TileLink | `...TLMMIOPort` / `CanHaveSlaveTLPort` |

**FPGA 上的可用资源全是 AXI4 接口**，贴 TL 版会生成接不上的引脚。
反面证据：对比两个 trait 的连接链 —— AXI4 版里有 `TLToAXI4()` 和
`AXI4UserYanker()` / `AXI4IdIndexer()` 等一堆转换器（L141-149），
而 TL 版**一个转换器都没有**（L206-211），是"裸的"。

**为什么没有 TL 版内存口？** 因为"端口"的存在理由是**跨越芯片边界**。
凡是需要开端口的内存，必然在芯片外，而外部内存只认 AXI4。
TL 内存（如 `devices/tilelink/TestRAM.scala`）天生就在内部，直接挂 MBUS，
不需要经过 `Ports.scala`。

---

## 15. 芯片边界：为什么内部 TL、外部 AXI4

### 15.1 一条访存请求的完整路径

```
① Core 执行 load，算出地址
        │ dmem 端口（TileLink）
② L1 D$ 查缓存
        ├─ hit  ──▶ 直接返回【结束】
        └─ miss
              │ TileLink
③ MBUS（TLXbar 交叉开关，排队仲裁）
              │ TileLink
④ TLToAXI4()   ← 唯一的协议转换点（同时管去和回）
              │ AXI4
⑤ mem_axi4 引脚 → DDR / BRAM，读出 64B cacheline
              │
⑥ AXI4 的 R 通道返回 → 经【同一个】TLToAXI4 转回 TileLink
              │
⑦ 数据回到 D$：先填入 cacheline（下次相邻访问可命中），再给 Core
```

**两个易错点**：

- 数据**不是直接给 Core**，而是**先填进 D$ 的缓存行**。因为 DDR 一次返回整条
  cacheline（64B），Core 只要其中 8B，剩下 56B 存下来供后续相邻访问命中。
- **去和回共用同一个 `TLToAXI4`**，不需要两个模块。因为 AXI4 本身读写分离
  （`AR` 送读地址、`R` 送回读数据），一个模块内部同时处理两个方向。

### 15.2 转换器方向对照

| 模块 | 用在哪 | 主方向 |
|---|---|---|
| `TLToAXI4()` | `mem_axi4`、`mmio_axi4` | **Rocket 出去**访问外部 |
| `AXI4ToTL()` | `l2_frontend_bus_axi4` | **外部进来**访问 Rocket |

判断标准是**"谁发起请求"**，不是"数据往哪个方向流"。

### 15.3 哪些设备不用转换

Rocket 自带的外设**直接挂 TL 总线，完全绕过 `TLToAXI4()`**：

| 设备 | 接口 | 是否转换 |
|---|---|---|
| `TestRAM`（TL 内存） | TileLink | **不转**，直挂 MBUS |
| CLINT / PLIC | TileLink | **不转** |
| Xilinx DDR 控制器 | AXI4 | 转 |
| AXI UART / GPIO | AXI4 | 转 |

**结论**：TileLink 是 Rocket 的"母语"，AXI4 是出门说的"外语"。
翻译只在芯片边界发生，屋里自带设备连翻译都免了。

---

## 16. AXI SmartConnect 与地址映射

### 16.1 SmartConnect 是什么

Xilinx 提供的 **AXI 交换中心**（功能等同网络交换机）。解决的问题：
若把 N 个设备点对点互连，最多需要 N² 条通路，FPGA 上布线不可行。
SmartConnect 让所有设备**各连一次**，由它内部集中转发。

它位于 Vivado Block Design 里，是一个方块 IP：

```
        S00 ─┐                      ┌─ M00
        S01 ─┤   [ SmartConnect ]   ├─ M01
        S02 ─┘                      └─ M02
        ↑                            ↑
   S 侧：发起请求              M 侧：被访问
```

### 16.2 内部四个功能

| 功能 | 说明 |
|---|---|
| 地址译码 | 查路由表决定转发给谁 ← **就是 Address Editor 配的东西** |
| 仲裁 | 多个主设备请求同一从设备时排队 |
| 位宽转换 | 64b ↔ 32b 自动拆包拼包 |
| 协议适配 | AXI4 ↔ AXI4-Lite ↔ AXI3 |

### 16.3 端口归属（最易错的地方）

| SmartConnect 端口 | 接谁 | 原因 |
|---|---|---|
| S00 | PS 的 `M_AXI_GP0` | PS 发起请求 |
| S01 | Rocket `mem_axi4` | Rocket 发起访存 |
| S02 | Rocket `mmio_axi4` | Rocket 发起外设访问 |
| M00 | DDR 控制器 | 被访问 |
| M01 | AXI UART | 被访问 |
| M02 | Rocket `l2_frontend_bus_axi4` | **被 PS 访问** |

**关键**：Rocket 的三个端口**分居两侧**。`mem_axi4` / `mmio_axi4` 在 S 侧，
`l2_frontend_bus_axi4` 在 M 侧。判断依据只有一条 ——
**谁发起请求，谁就在 S 侧**。

### 16.4 地址映射：三方必须一致

| 环节 | 配在哪 | 内容 | 能否改 |
|---|---|---|---|
| ① Rocket 地址 | `subsystem/Configs.scala` | `base = 0x8000_0000` / `size = 0x1000_0000` | **否**，编译进 RTL 成常量 |
| ② 互连路由 | Vivado **Address Editor** | `0x8000_0000` 区域转给谁 | 是（灵活） |
| ③ PS 访问地址 | 设备树 / 驱动代码 | PS 往哪个地址写 | 是（灵活） |

Rocket 默认地址（`Configs.scala`）：

| 端口 | base | size | 用途 |
|---|---|---|---|
| `ExtMem`（L268-274） | `0x8000_0000` | `0x1000_0000` = 256 MB | 内存 |
| `ExtBus`（L289-295） | `0x6000_0000` | `0x2000_0000` = 512 MB | 外设 |

**改地址的官方入口**（`Configs.scala`）：

- `WithCustomMemPort(base_addr, base_size, data_width, id_bits, maxXferBytes)` — L276
- `WithCustomMMIOPort(base_addr, base_size, data_width, id_bits, maxXferBytes)` — L297

### 16.5 为什么这是最容易翻车的地方

**① 是硬的，② 和 ③ 是软的 —— 必须以 ① 为基准对齐另外两个。**

翻车场景：假设 Vivado 里把 `mem_axi4` 映射到 `0x4000_0000`，
而 Rocket 代码里认 `0x8000_0000`：

- Rocket 复位后去 `0x8000_0000` 取第一条指令
- 该地址在所有路由表里都找不到
- SmartConnect 返回 **SLVERR**
- **CPU 当场卡死，没有任何输出**

**最坑的是编译期完全看不出来**：综合、布线、生成 bitstream 全部成功，
只有上板测试才发现，而且没有报错信息可查。

**对策**：Block Design 连完线后**第一时间打开 Address Editor**，
把每个 AXI 从设备的地址和 Rocket `Configs.scala` 里的 `base` / `size` 逐字对齐。

