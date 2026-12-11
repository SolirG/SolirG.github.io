# Lab16 · Stream 握手

前面所有模块都是「输入进来，输出出去」——没有「对方准备好了吗」这个概念。

这一课补上它。**SPADA 里 34 个源文件有 27 个用 `Stream`**，模块之间传数据全靠它。

## 这节课要学会什么

- `Stream` 到底是哪三根线
- 什么时候才算「真的传成功了一次」
- 两个模块怎么接起来
- **反压**是什么，上游为什么要等
- 怎么用寄存器存住一个数据（缓冲）
- 怎么按条件放行、怎么合并两路、怎么把两个字节拼成一个字

## 先约定：上游、下游、valid、ready 到底是谁

后面会反复说“上游必须保持”“下游不 ready”，先把关系钉死。

```text
上游 / producer / sender                下游 / consumer / receiver
        │                                      │
        │  valid ───────────────────────────▶  │
        │  payload ─────────────────────────▶  │
        │  ◀─────────────────────────── ready  │
        │                                      │
```

- **上游**：数据的发送方。它负责把 `valid` 拉高，并给出 `payload`。
- **下游**：数据的接收方。它负责给出 `ready`，表示“我这一拍能收”。
- `valid` 的方向是 **上游 → 下游**。
- `ready` 的方向是 **下游 → 上游**，和 `valid` 相反。
- `payload` 跟 `valid` 同方向，和它一起走。

所以：

```text
valid=1, ready=0  -> 上游有数据，但下游没收，上游必须等
valid=0, ready=1  -> 下游空等，没有数据
valid=1, ready=1  -> 这一拍真的传成功（fire）
```

### 端口上的“上游/下游”

在模块边界上：

```scala
val i = slave(Stream(UInt(8 bits)))    // i 面向上游
val o = master(Stream(UInt(8 bits)))   // o 面向下游
```

- `i` 是 `slave`：数据从外面进来，所以 `i` 这一侧的上游是**模块外面**；
- `o` 是 `master`：数据往外面送，所以 `o` 这一侧的下游是**模块外面**；
- 对 `i` 来说，`i.valid` 是输入（上游给），`i.ready` 是输出（本模块给上游）；
- 对 `o` 来说，`o.valid` 是输出（本模块给下游），`o.ready` 是输入（下游给）。

### 一条链上的“上游/下游”是相对的

```text
source ──▶ Connector ──▶ SlowConsumer ──▶ sink
```

- 对 `Connector` 的 `i` 来说，`source` 是上游；
- 对 `Connector` 的 `o` 来说，`SlowConsumer` 是下游；
- 对 `SlowConsumer` 来说，`Connector` 又是它的上游。

**同一个模块，对前一级是下游，对后一级是上游。** “上游/下游”永远相对于某个接口/某条边，不是绝对位置。

### 反压是谁对谁

反压的方向是 **下游 → 上游**：

```text
下游 ready=0
   -> 上游这一拍不能 fire
   -> 上游必须保持 valid 和 payload 不变
   -> 直到下游 ready=1
```

**不是上游“主动等”，是下游用 `ready=0` 把上游卡住。** 这就是 backpressure。

## 怎么跑

代码文件：`src/main/scala/lab16/Lab16.scala`

**注意**：这个文件比前面多一行 `import spinal.lib._`——`Stream` 不在 `spinal.core` 里。

| 对象 | 做什么 | 需要工具链 |
|---|---|---|
| `Step1` | `Stream` 端口长什么样 | 否 |
| `Step2` | `fire` 判定 + 计数 | 否 |
| `Step3` | 慢下游 + 反压仿真 | **是** |
| `Step4` | 用寄存器存住一个数据（缓冲） | 否 |
| `Step5` | 条件放行（过滤器） | 否 |
| `Step6` | 两路选一路（固定优先级） | 否 |
| `Step7` | 两个 8 位拼成 16 位 | 否 |

```
D:\DevTools\sbt\sbt.cmd "runMain lab16.Step1"
```

## 第 1 步：Stream 是三根线

**这一步做什么**：声明一个最简的流式模块——输入一个 `Stream`，原样转发到输出，看它在 Verilog 里变成几个端口。

**为什么要做这个**：`Stream` 是你第一次接触「带握手的数据通道」。先看清它展开成哪三根线，以及为什么 `valid` 和 `ready` 的方向是**反的**。

```scala
class StreamDemo extends Component {
  val i = slave(Stream(UInt(8 bits)))     // slave：数据从外面进来的流
  val o = master(Stream(UInt(8 bits)))    // master：数据往外面送的流

  o << i                                   // <<：把右边的流灌给左边（下面详讲）
}
```

`slave(...)` 表示「数据从外面进来」，`master(...)` 表示「数据往外送」。

### 生成的 Verilog

```verilog
module StreamDemo (
  input  wire          i_valid,
  output wire          i_ready,
  input  wire [7:0]    i_payload,
  output wire          o_valid,
  input  wire          o_ready,
  output wire [7:0]    o_payload
);

  assign o_valid   = i_valid;
  assign i_ready   = o_ready;
  assign o_payload = i_payload;

endmodule
```

**一个 `Stream` 变成三个端口**：

| 端口 | 方向 | 谁说话 |
|---|---|---|
| `valid` | 输出 | 发送方：「我有数据」 |
| `ready` | 输入 | 接收方：「我能收」 |
| `payload` | 输出 | 数据本身 |

### 最反直觉的一点：方向是交叉的

看 `i` 这一侧：

```verilog
input  wire          i_valid,      ← 输入方向
output wire          i_ready,      ← 输出方向
input  wire [7:0]    i_payload,    ← 输入方向
```

**`i_valid` 是输入，`i_ready` 是输出。**

因为 `i` 是「进来」的数据流：

- 外面的模块告诉本模块「我有数据」→ `i_valid` 是输入
- 本模块告诉外面「我能收」→ `i_ready` 是输出

**`valid` 和 `ready` 永远方向相反**——这就是握手的物理形态。

### 为什么不能只连一根线

假设只有 `payload`，没有 `valid`/`ready`：

```
上游 → [payload] → 下游
```

**上游不知道下游能不能收**。下游忙的时候，数据就被丢了。

**加 `valid`**：上游说「这条数据是有效的」——下游至少不会把垃圾当数据。

**再加 `ready`**：下游说「我这次能收」——上游才敢往前走一步。

**三根线凑齐，才能保证「一个数据都不丢、一个都不重复」**。

## 第 2 步：什么时候算「真的传成功了一次」

**这一步做什么**：用 `fire` 判断「这一拍真的收到了一个数据」，并用它驱动一个计数器。

**为什么要做这个**：`valid` 和 `ready` **同时为 1** 才算一次传输——这是握手的核心规则。不懂这条，写出来的流式模块一定会丢数据或者重复计数。

关键的一刻：

```scala
when(i.fire) {
  // 这一拍真的收到一个数据
}
```

**`fire` 就是 `valid && ready`**。

生成的 Verilog：

```verilog
assign i_fire = (i_valid && i_ready);
```

### 两种情况都不算传输

| valid | ready | 发生什么 |
|---|---|---|
| 1 | 0 | 上游有数据，下游没准备好 → **等** |
| 0 | 1 | 下游空闲，上游没数据 → **空等** |
| 0 | 0 | 两边都没动 |
| **1** | **1** | **这一拍传了一个数据** |

**只有 `valid` 和 `ready` 同时为 1，才算一次传输。**

### 完整例子

```scala
class FireDemo extends Component {
  val i     = slave(Stream(UInt(8 bits)))
  val count = out(UInt(8 bits))

  val reg = Reg(UInt(8 bits)) init (0)

  when(i.fire) {
    reg := reg + 1
  }

  count := reg

  i.ready := True
}
```

这里 `i.ready := True` 表示「我永远能收」。所以 `fire` 就等于 `i_valid`——上游给一个收一个。

**计数只在 `fire` 时加**，不是每个时钟都加。

## 第 3 步：反压与仿真（需要工具链）

**这一步做什么**：造一个「每 4 拍才收一个」的下游，强制产生反压。

**为什么要做这个**：反压是流控的**正常机制**，不是错误。这一步能看到上游被卡住时会发生什么，以及为什么它必须一直保持 `valid` 不动。

### 端口

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `i` | slave `Stream(UInt(8 bits))` | 输入流 |
| `o` | master `Stream(UInt(8 bits))` | 输出流 |

### 内部信号

| 信号 | 类型 | 作用 |
|---|---|---|
| `cnt` | `Reg(UInt(2 bits)) init(0)` | 0~3 循环，用来控制每 4 拍收一次 |
| `accept` | 组合 `Bool` | `cnt === 2`，本拍允许输入握手 |

现在做一个「每 4 拍才收一个」的下游：

```scala
class SlowConsumer extends Component {
  val i = slave(Stream(UInt(8 bits)))
  val o = master(Stream(UInt(8 bits)))

  val cnt = Reg(UInt(2 bits)) init (0)
  cnt := cnt + 1

  val accept = cnt === 2

  // 只有真正接收的这一拍，才把输入交给下游；本演示假定 o.ready 恒为 1。
  o.valid   := i.valid && accept
  o.payload := i.payload
  i.ready   := accept
}
```

### 行为

1. `cnt` 每个时钟加 1，在 0~3 之间循环。
2. `accept` 是组合信号，只在 `cnt === 2` 时为 1，所以每 4 拍才有一次接收机会。
3. `o.valid := i.valid && accept`：只有“上游有数据”且“本拍接收”时，才把数据交给下游；`o.payload` 直接跟随 `i.payload`。本模块不存数据。
4. `i.ready := accept`。`accept=0` 时上游不能握手，数据必须保持，这就是反压。

### 注意：`ready=0` 不是“物理锁存”

你的疑问是对的：**`accept=0` 只是把 `i.ready` 拉低，它并不能强行冻结上游的 `i_valid` / `i_payload`。**

```text
本模块能做的：i.ready = 0
本模块不能做的：阻止上游改 i_valid / i_payload
```

Stream 协议要求 **上游自己遵守**：

> 只要 `i.valid=1`、`i.ready=0`，上游就必须保持 `i.valid` 和 `i.payload` 不变，直到 `i.ready=1`。

如果上游不遵守，直接换掉 `i_payload`，这个模块没有寄存器，输出的 `o_payload` 也会跟着变——数据就错了。**协议是双方约定，不是本模块能单方面强制的。**

这个 `SlowConsumer` 还是教学简化版：

- 它没有缓存 payload；
- 它忽略了 `o.ready`，默认下游 sink 永远 ready；
- 它只演示“输入侧每 4 拍收一个”。

所以它适合用来观察 `i.ready` 的反压，**不适合直接当通用 Stream consumer**。通用版本要么缓存 payload，要么在 `o.ready=0` 时用 `hold` 保持 `o.valid`，并且 `i.ready` 也要受 `o.ready` 约束。

### 生成的 Verilog

```verilog
assign accept    = (cnt == 2'b10);
assign o_valid   = i_valid && accept;
assign o_payload = i_payload;
assign i_ready   = accept;
```

### 反压是什么

当 `i_ready` 为 0 时：

- 上游想发，但发不出去
- **上游必须保持 `valid` 和数据不变**，一直等到 `ready` 变 1

**这个「等」就是反压**。

**反压不是错误**，是正常的流控机制。没有它，快上游会把慢下游冲垮。

**规则只有一条**：

> **`valid` 一旦拉高，就必须保持到 `fire` 为止，中间不能撤销、不能换数据。**

### 仿真看握手（需要工具链）

**这一步做什么**：仿真跑 12 拍，每拍打印 `i.valid` / `i.ready` / `o.valid` / `o.ready` / `fire` 和累计传输数量。

**为什么要做这个**：握手是纯时序行为，只有逐拍打印（或看波形）才能看清「哪一拍传了、哪几拍在等」，以及反压对吞吐的影响有多大。

工程的 `build.sbt` 已注入 Verilator / GCC / Make 环境，直接运行即可：

```
D:\DevTools\sbt\sbt.cmd "runMain lab16.Step3"
```

如果 CodeLens 的 `run` 仍报 `CreateProcess error=2`，它走的是 Bloop；改用上面的命令或 VS Code Task。

**实际跑出来的结果**：

```text
cycle  0  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=0
cycle  1  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=0
cycle  2  i.valid=true  i.ready=true   o.valid=true   o.ready=true  fire=true   sent=1
cycle  3  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=1
cycle  4  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=1
cycle  5  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=1
cycle  6  i.valid=true  i.ready=true   o.valid=true   o.ready=true  fire=true   sent=2
cycle  7  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=2
cycle  8  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=2
cycle  9  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=2
cycle 10  i.valid=true  i.ready=true   o.valid=true   o.ready=true  fire=true   sent=3
cycle 11  i.valid=true  i.ready=false  o.valid=false  o.ready=true  fire=false  sent=3
```

### 这个 `valid` 到底是哪一个

看测试代码：

```scala
val iv = dut.i.valid.toBoolean
val ir = dut.i.ready.toBoolean
val ov = dut.o.valid.toBoolean
val or = dut.o.ready.toBoolean
val fire = iv && ir
```

所以输出里的 `i.valid` 是**上游输入**的 `valid`，`i.ready` 是本模块给上游的 `ready`，`o.valid` 是本模块给下游的 `valid`，`o.ready` 是下游给本模块的 `ready`。

这次测试里：

- `i.valid` 一直是 `true`：测试代码固定把上游 valid 拉高；
- `i.ready` 每 4 拍才 `true`：`accept` 生效；
- `o.valid` 只在 `i.valid && accept` 时为 `true`；
- `o.ready` 一直是 `true`：测试把下游 sink 设成永远能收；
- `fire` 是 **i 侧**的 `i.valid && i.ready`，不是 `o.valid && o.ready`。

`sent` 统计的是上游真正 handshake 的次数，所以 12 拍里是 3 次。

### 三件值得注意的事

**一、`i.valid` 从头到尾都是 true**

上游一直有数据要发。它不会因为 `i.ready` 是 0 就放弃。

**二、`i.ready` 每 4 拍才出现一次**

第 2、6、10 拍。中间三拍都是 0。对应地，`o.valid` 也只在这三拍为 1。

**三、`sent` 只在那三拍加**

12 拍里只传了 3 个数据。**吞吐量只有 1/4**。

**这就是反压的代价**：下游慢，整个链路的吞吐就跟着慢。

### 为什么上游能一直保持 valid

因为这一课的上游是测试代码直接灌的：

```scala
dut.i.valid #= true
```

真实的上游模块要做到这一点，**必须把数据存在寄存器里**，等到 `fire` 才换下一个。

**这就是为什么流式模块几乎都有一个 `Reg` 存 `payload`**。

## 第 4 步：用寄存器存住一个数据

> 从这一步开始，每个 Step 都按作业题的格式描述：**端口 → 内部信号 → 行为 → 一个具体时序例子 → 生成电路**。

**这一步做什么**：做一个单条目缓冲，解决「下游忙的时候，上游的数据往哪放」。

先看一个具体场景：上游每拍可能送一个新字节，下游有时 ready、有时不 ready。

- 没有缓冲时：下游不 ready，上游的 `valid` 还在，但本模块没有地方存数据；下一拍上游一换数据，上一个字节就丢了。
- 有缓冲时：收到一个字节先存进 `data`，用 `full=1` 记住「里面有一个数据」；下游不 ready 就保持 `data` 不变，等下游 ready 再交出去。

所以这个模块只有两件事：

1. `full` 记录“有没有数据”；
2. `data` 保存“那个数据”。

`i.ready` 和 `o.valid` 都是围绕这两个寄存器生成的：空的时候告诉上游“可以进”，满的时候告诉下游“有数据”；下游没 ready 就不让上游覆盖。

**为什么要做这个**：第 1 步的 `StreamDemo` 只是把线接起来。上游 `valid` 一撤，数据就没了；下游不 ready 时也没有地方存。真实流式模块几乎都有寄存器，这就是最小版本。

### 端口

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `i` | slave `Stream(UInt(8 bits))` | 输入流 |
| `o` | master `Stream(UInt(8 bits))` | 输出流 |

### 内部信号

| 信号 | 类型 | 作用 |
|---|---|---|
| `full` | `Reg(Bool()) init(False)` | 缓冲里有没有数据 |
| `data` | `Reg(UInt(8 bits)) init(0)` | 缓冲里的数据 |

```scala
class StreamBuffer extends Component {
  val i = slave(Stream(UInt(8 bits)))
  val o = master(Stream(UInt(8 bits)))

  val full = Reg(Bool()) init(False)
  val data = Reg(UInt(8 bits)) init(0)

  full.simPublic()

  o.valid   := full
  o.payload := data
  i.ready   := !full

  when(full) {
    when(o.ready) {
      full := False
    }
  } otherwise {
    when(i.valid) {
      data := i.payload
      full := True
    }
  }
}
```

### 行为

1. **缓冲为空（`full=0`）**：`o.valid=0`、`i.ready=1`。  
   如果 `i.valid=1`，在时钟沿把 `i.payload` 写入 `data`，`full` 置 1；否则保持空。
2. **缓冲满（`full=1`）且 `o.ready=0`**：`o.valid=1`、`o.payload=data`，`i.ready=0`。  
   `data` 是寄存器，已经存住；即使上游改 `i.payload`，`o.payload` 也不会变。但 `i.ready=0` 表示这一拍**没有接收**，Stream 协议仍要求上游保持 `valid/payload` 不变；否则上游原本要发的那个数据就被它自己撤掉了，等 `i.ready` 变 1 时可能换成另一个值。
3. **缓冲满且 `o.ready=1`**：当前数据在本拍握手成功，时钟沿把 `full` 清 0。  
   这一版 `i.ready` 仍然为 0，所以**不能同拍收新数据**；这是保守版。
4. 清空后的下一拍，`i.ready` 才变 1，可以接收下一个数据。

### 一个具体例子（o.ready 先 0 后 1）

| 时刻 | i.valid/payload | full | o.valid/payload | i.ready | o.ready |
|---|---|---|---|---|---|
| 初始 | 0 / - | 0 | 0 / 0 | 1 | 0 |
| 第 1 拍 | 1 / 0x11 | 0 | 0 / 0 | 1 | 0 |
| 第 2 拍 | 1 / 0x22 | 1 | 1 / 0x11 | 0 | 0 |
| 第 3 拍 | 1 / 0x22 | 1 | 1 / 0x11 | 0 | 1 |
| 第 4 拍 | 1 / 0x22 | 0 | 0 / 0x11 | 1 | 1 |
| 第 5 拍 | 0 / - | 1 | 1 / 0x22 | 0 | 1 |

第 2 拍 `0x11` 已经进缓冲，`0x22` 被挡在门外；第 3 拍 `0x11` 握手成功，第 4 拍才收 `0x22`，所以中间有 1 拍空泡。`HW1` 要做的同拍替换就是把这个空泡去掉。

### 三个关键点

**一、`o.valid` 来自 `full`，不是来自 `i.valid`**

数据已经存住了，所以输出有效性与当前输入无关。上游撤掉 `valid`，输出仍然可以保持。

**二、`i.ready := !full` 是保守做法**

缓冲满时，哪怕下游这一拍 ready，也不收新数据。这会损失一拍吞吐，但绝对不会覆盖旧数据。

**三、`full` 和 `data` 都是寄存器**

`full=1` 且 `o.ready=1` 时，下一拍 `full` 清 0；`full=0` 且 `i.valid=1` 时，下一拍装入 `data` 并把 `full` 置 1。

### 生成的电路

- `full`、`data` 两个寄存器；
- `o.valid = full`、`o.payload = data`；
- `i.ready = !full`；
- 一个简单的次态逻辑：满且下游取走就清空，空且上游有数据就装入。

### 和作业的关系

`HW1 StreamSkidBuffer` 会把这个保守版本再推一步：缓冲满、下游 ready、上游也有数据时，**同一拍**把旧数据交出去、把新数据装进来，`i.ready` 可以写成 `!full || o.ready`。先把这一版跑通，再想同拍替换。

## 第 5 步：条件放行

**这一步做什么**：只让 `payload` 等于 `key` 的数据通过；不等于 `key` 的直接丢掉；匹配的数据如果下游没准备好，就先存住。

先看一个具体场景：`key=2`，输入流是 `1、2、3、2、2`。

- `1` 和 `3` 不匹配：不需要保留，可以在输入侧直接丢掉；
- 第一个 `2` 匹配：如果下游 ready，就送出去；如果下游不 ready，就必须存进 `holdData`，等下游 ready；
- 存着匹配项时，上游不能把新数据硬塞进来，否则 `holdData` 会被覆盖，原来的 `2` 就丢了。

所以过滤器和缓冲的区别是：**缓冲每个数据都留，过滤器只留匹配的**。`holdValid` 就是“当前手里有没有一个匹配项”，`holdData` 是“那个匹配项的值”。

**为什么要做这个**：SPADA 里很多模块要按条件筛选（例如只处理某个范围的索引）。过滤不是「把线接上」那么简单：不匹配的可以丢，匹配的绝不能丢。

### 端口

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `key` | in `UInt(8 bits)` | 要放行的值 |
| `i` | slave `Stream(UInt(8 bits))` | 输入流 |
| `o` | master `Stream(UInt(8 bits))` | 输出流 |

### 内部信号

| 信号 | 类型 | 作用 |
|---|---|---|
| `holdValid` | `Reg(Bool()) init(False)` | 是否正握着一个匹配项 |
| `holdData` | `Reg(UInt(8 bits)) init(0)` | 握着的匹配项 |

```scala
class StreamFilterDemo extends Component {
  val key = in(UInt(8 bits))
  val i   = slave(Stream(UInt(8 bits)))
  val o   = master(Stream(UInt(8 bits)))

  val holdValid = Reg(Bool()) init(False)
  val holdData  = Reg(UInt(8 bits)) init(0)

  holdValid.simPublic()

  o.valid   := holdValid
  o.payload := holdData
  i.ready   := !holdValid

  when(holdValid) {
    when(o.ready) {
      holdValid := False
    }
  } otherwise {
    when(i.valid && i.payload === key) {
      holdData  := i.payload
      holdValid := True
    }
  }
}
```

### 行为

1. **没有握着匹配项（`holdValid=0`）**：`o.valid=0`、`i.ready=1`。  
   - `i.payload === key`：把 `payload` 存入 `holdData`，`holdValid` 置 1；  
   - 不等于 `key`：本拍丢弃，`holdValid` 保持 0。
2. **握着匹配项且 `o.ready=0`**：`o.valid=1`、`o.payload=holdData`，`i.ready=0`。  
   上游必须停住，匹配项不能被覆盖。
3. **握着匹配项且 `o.ready=1`**：当前匹配项握手成功，时钟沿清 `holdValid`。  
   这一版 `i.ready` 仍为 0，**不能同拍收新输入**；这是保守版。
4. 清空后的下一拍，`i.ready` 才变 1，继续筛选后面的数据。

### 一个具体例子（key=2，输入 1、2、3）

| 时刻 | i.payload | holdValid | o.valid/payload | i.ready | o.ready |
|---|---|---|---|---|---|
| 初始 | - | 0 | 0 / 0 | 1 | 1 |
| 第 1 拍 | 1 | 0 | 0 / 0 | 1 | 1 |
| 第 2 拍 | 2 | 0 | 0 / 0 | 1 | 1 |
| 第 3 拍 | 3 | 1 | 1 / 2 | 0 | 1 |
| 第 4 拍 | 3 | 0 | 0 / 2 | 1 | 1 |

第 1 拍的 `1` 不匹配，直接丢；第 2 拍的 `2` 被存住；第 3 拍才输出 `2`，同时 `3` 被挡在门外；第 4 拍 `3` 才被收下并丢弃。`HW2` 要做的同拍替换，就是让第 3 拍输出 `2` 的同时也收下 `3`。

### 为什么不能只写 `o.valid := i.valid && i.payload === key`

因为下游可能不 ready。那一拍 `i.valid` 仍然是 1，但 `o.ready=0`，数据没有真的传出去；如果下一拍上游换了一个数据，原来匹配的值就丢了。

所以匹配时必须先存进 `holdData`，用 `holdValid` 保持到 `o.ready=1`。

### 不匹配的数据去哪了

`holdValid=0` 时 `i.ready=1`，上游可以送数据。如果 `payload` 不等于 `key`，这一拍不置 `holdValid`，数据就被丢掉了。**这是有意的丢**，不是 bug。

### 生成的电路

- `holdValid`、`holdData` 两个寄存器；
- `o.valid=holdValid`、`o.payload=holdData`；
- `i.ready=!holdValid`；
- 一个比较器：`i.payload === key`。

### 和作业的关系

`HW2 StreamFilter` 会利用「`holdValid=1` 且 `o.ready=1`」的那一拍：旧匹配项交出去的同时，可以收一个新输入；如果新输入也匹配，就替换 `holdData`，否则清 `holdValid`。这一版先保证「不丢」，作业再提高吞吐。

## 第 6 步：两路选一路

**这一步做什么**：两个输入流 `i0`、`i1` 合并成一个输出流 `o`。`i0` 有数据就选 `i0`，否则选 `i1`。

**为什么要做这个**：SPADA 里多个 PE、多个任务可能同时产生结果，最后要汇到一条总线。仲裁器要保证：只让被选中的那一路 `ready`，另一路不能动。

### 端口

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `i0` | slave `Stream(UInt(8 bits))` | 第 0 路输入 |
| `i1` | slave `Stream(UInt(8 bits))` | 第 1 路输入 |
| `o` | master `Stream(UInt(8 bits))` | 合并后的输出 |

### 内部信号

| 信号 | 类型 | 作用 |
|---|---|---|
| `sel1` | 组合 `Bool` | 本拍选中 `i1` 时为真；没有寄存器 |

```scala
class StreamArbiterDemo extends Component {
  val i0 = slave(Stream(UInt(8 bits)))
  val i1 = slave(Stream(UInt(8 bits)))
  val o  = master(Stream(UInt(8 bits)))

  // i0 优先：只有 i0 没数据、i1 有数据时才选 i1
  val sel1 = i1.valid && !i0.valid

  o.valid := i0.valid || i1.valid
  when(sel1) {
    o.payload := i1.payload
  } otherwise {
    o.payload := i0.payload
  }

  i0.ready := i0.valid && !sel1 && o.ready
  i1.ready := sel1 && o.ready
}
```

### 行为

1. **两路都没数据**：`o.valid=0`，两路 `ready` 都为 0。
2. **只有 `i0` 有数据**：`sel1=0`，`o.valid=1`，`o.payload=i0.payload`；`i0.ready=o.ready`，`i1.ready=0`。
3. **只有 `i1` 有数据**：`sel1=1`，`o.valid=1`，`o.payload=i1.payload`；`i1.ready=o.ready`，`i0.ready=0`。
4. **两路都有数据**：固定优先级，`sel1=0`，选 `i0`；`i0.ready=o.ready`，`i1.ready=0`。`i1` 的数据必须保持到下一次被选中。

### 选择表

| `i0.valid` | `i1.valid` | `sel1` | 选中 | `i0.ready` | `i1.ready` |
|---|---|---|---|---|---|
| 0 | 0 | 0 | 无 | 0 | 0 |
| 1 | 0 | 0 | i0 | `o.ready` | 0 |
| 0 | 1 | 1 | i1 | 0 | `o.ready` |
| 1 | 1 | 0 | i0（固定优先） | `o.ready` | 0 |

`o.valid` 始终等于 `i0.valid || i1.valid`；`o.payload` 由 `sel1` 选择。

### 一个具体例子（两路都持续有数据）

| 时刻 | i0.valid/payload | i1.valid/payload | sel1 | o.valid/payload | i0.ready | i1.ready |
|---|---|---|---|---|---|---|
| 第 1 拍 | 1 / 0xA0 | 1 / 0xB0 | 0 | 1 / 0xA0 | 1 | 0 |
| 第 2 拍 | 1 / 0xA1 | 1 / 0xB0 | 0 | 1 / 0xA1 | 1 | 0 |
| 第 3 拍 | 0 / - | 1 / 0xB0 | 1 | 1 / 0xB0 | 0 | 1 |

前两拍 `i0` 一直有数据，固定优先级就一直选 `i0`，`i1` 的数据 `0xB0` 一直被压住。第 3 拍 `i0` 空了，`i1` 才被服务。**这就是 HW3 要加 `lastServed` 做轮流的原因**：否则 `i1` 可能永远排不上。

### 为什么 `i0.ready` 里要有 `!sel1`

如果两路都 valid，`sel1=false`，本拍选 `i0`。这时 `i1.ready` 必须是 0，否则 `i1` 会在没被输出的情况下丢掉数据。

### 为什么 `i0.ready` 里要有 `i0.valid`

`ready` 只对「有数据」的那一路有意义。加上 `i0.valid` 可以避免无数据时给出误导性的 ready。

### 生成的电路

- 一个 2 选 1 的 payload mux；
- 一个 `sel1` 组合判断；
- 两个 `ready` 组合输出，分别受 `sel1` 和 `o.ready` 控制；
- 没有寄存器，纯组合。

### 和作业的关系

`HW3 StreamArbiter2` 要求两路都 valid 时**轮流**服务，而不是永远 `i0` 优先。做法是加一个 `lastServed` 寄存器，只在 `o.fire` 时更新；`sel1` 不再只看 `i0.valid`，还要看上一次服务的是谁。这一版先把「选择 + ready 门控」跑通。

## 第 7 步：两个 8 位拼成 16 位

**这一步做什么**：把两个 8 位输入拼成一个 16 位输出。第一个字节放低 8 位，第二个字节放高 8 位；先 0x11 后 0x22，输出 0x2211。

**为什么要做这个**：SPADA 里数据位宽经常要转换（例如字节流变成字）。位宽转换不能只看 `i.valid`：只来了一个字节时不能输出，两个字节都到了才能拼。

### 端口

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `i` | slave `Stream(UInt(8 bits))` | 8 位输入流 |
| `o` | master `Stream(UInt(16 bits))` | 16 位输出流 |

### 内部信号

| 信号 | 类型 | 作用 |
|---|---|---|
| `haveLow` | `Reg(Bool()) init(False)` | 是否已经存了一个低字节 |
| `lowReg` | `Reg(UInt(8 bits)) init(0)` | 暂存的低字节 |

```scala
class StreamPack extends Component {
  val i = slave(Stream(UInt(8 bits)))
  val o = master(Stream(UInt(16 bits)))

  val haveLow = Reg(Bool()) init(False)
  val lowReg  = Reg(UInt(8 bits)) init(0)

  haveLow.simPublic()

  o.valid   := False
  o.payload := 0
  i.ready   := False

  when(haveLow) {
    when(i.valid) {
      o.valid   := True
      o.payload := Cat(i.payload, lowReg).asUInt
      i.ready   := o.ready
      when(o.ready) {
        haveLow := False
      }
    }
  } otherwise {
    i.ready := True
    when(i.valid) {
      lowReg  := i.payload
      haveLow := True
    }
  }
}
```

### 行为

1. **没有低字节（`haveLow=0`）**：`o.valid=0`、`o.payload=0`、`i.ready=1`。  
   如果 `i.valid=1`，把 `i.payload` 存入 `lowReg`，`haveLow` 置 1。
2. **有低字节、但还没有第二个字节（`haveLow=1`、`i.valid=0`）**：  
   `o.valid=0`、`i.ready=0`，等待第二个字节。
3. **有低字节、第二个字节到了（`haveLow=1`、`i.valid=1`）**：  
   `o.valid=1`，`o.payload = Cat(i.payload, lowReg)`；  
   `i.ready = o.ready`，只有下游能收时才让当前字节握手；  
   握手成功的时钟沿把 `haveLow` 清 0。
4. **下游不 ready**：`o.valid=1`、`o.payload` 保持，`i.ready=0`，不能吞掉当前字节。
5. **默认值**：`o.valid` 先写 `False`、`o.payload` 先写 0，保证所有分支都有确定值，不生成 latch。

### 一个具体例子（先 0x11，再 0x22）

| 时刻 | i.valid/payload | haveLow | lowReg | o.valid/payload | i.ready | o.ready |
|---|---|---|---|---|---|---|
| 初始 | 0 / - | 0 | 0 | 0 / 0 | 1 | 1 |
| 第 1 拍 | 1 / 0x11 | 0 | 0 | 0 / 0 | 1 | 1 |
| 第 2 拍 | 1 / 0x22 | 1 | 0x11 | 1 / 0x2211 | 1 | 1 |
| 第 3 拍 | 0 / - | 0 | 0x11 | 0 / 0 | 1 | 1 |

第 2 拍 `o.payload` 是 `0x2211`：当前字节 `0x22` 在高 8 位，暂存的 `0x11` 在低 8 位。握手成功后 `haveLow` 清 0，准备接收下一对。

### `Cat` 的顺序

`Cat(high, low)`：左边是高字节，右边是低字节。这里第一个字节是低字节，所以 `Cat(i.payload, lowReg)` 把**当前字节放高、暂存字节放低**。

`Cat` 返回的是 `Bits`，赋值给 `UInt` 端口要加 `.asUInt`。

### 为什么 `o.payload` 要先赋 0

`o.payload` 是组合输出。`o.valid=0` 时也必须有一个确定值，否则会生成 latch。先写 `o.payload := 0` 是默认值，后面的 `when` 再覆盖。

### 生成的电路

- `haveLow`、`lowReg` 两个寄存器；
- 一个 16 位拼接：`{i.payload, lowReg}`；
- `o.valid` 只在 `haveLow=1` 且 `i.valid=1` 时为 1；
- `i.ready` 在空的时候为 1，有低字节且下游 ready 时为 1。

### 和作业的关系

`HW4 StreamWidthConverter` 会增加 `flush`：只剩一个字节时，把它作为低字节、高字节补 0 输出。还要处理 `flush` 与 `i.valid` 同拍、下游反压等情况。这一版先保证「成对拼接」正确。

## 作业

四道题，全部由你手写。这里只给**规格**：模块名、端口、必须出现的内部信号名、行为、验收用例；不给赋值语句，也不给完整实现。

做题方式：

1. 一次只做一题，把 `Lab16.scala` 里对应题目的 `/* ... */` 规格取消注释。
2. 自己补 `class`、`object HWn extends App` 和 `SpinalConfig`，生成到 `output/rtl/Lab16/HWn/`。
3. 先让 `sbt compile` 通过，再生成 Verilog；有条件就用仿真按验收表跑。

**通用约束**：所有输出在所有状态下都要有确定值；暂时用不到就填 0，不要留下“某些状态下没赋值”的路径，否则会生成 latch。

| 题 | 模块 | 你做出的东西 | 主要练什么 |
|---|---|---|---|
| 1 | `StreamSkidBuffer` | 单条目弹性缓冲 | 保持数据、反压 |
| 2 | `StreamFilter` | 带反压的正确过滤器 | 条件放行、丢弃 |
| 3 | `StreamArbiter2` | 两路公平仲裁 | 选择、公平性 |
| 4 | `StreamWidthConverter` | 8 位转 16 位 | 拼接、尾部 flush |

### 作业一 · `StreamSkidBuffer`

**目标**：做一个能存一个数据的缓冲。下游不 ready 时，已经收下的数据不能丢，也不能被新数据覆盖。

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `i` | slave `Stream(UInt(8 bits))` | 输入流 |
| `o` | master `Stream(UInt(8 bits))` | 输出流 |

**内部必须出现**：

- `validReg`：`Reg(Bool()) init(False)`，缓冲里有没有数据。
- `dataReg`：`Reg(UInt(8 bits)) init(0)`，缓冲里的数据。

**行为**：

1. `o.valid` 只由 `validReg` 驱动，`o.payload` 只由 `dataReg` 驱动。数据先进入缓冲，下一拍才可能出现在 `o` 上；不要求同拍透传。
2. 缓冲为空：`i.ready=1`，可以接收一个数据；收到后 `validReg` 变 1，`dataReg` 保存 `payload`。
3. 缓冲满且 `o.ready=0`：`i.ready` 必须为 0，`dataReg` 和 `o.payload` 必须保持不变。
4. 缓冲满且 `o.ready=1`：当前数据在本拍输出并握手成功；如果同一拍 `i.valid=1`，可以接收新数据替换 `dataReg`，`validReg` 保持 1；如果 `i.valid=0`，`validReg` 清 0。
5. 任何情况下不能丢数据、不能重复输出同一个数据。

**验收**：

| 场景 | 期望 |
|---|---|
| `o.ready=0`，送 0x11、0x22 | 0x11 被收下，`i.ready` 变 0，`o.valid=1`、`o.payload=0x11`；0x22 被上游保持 |
| 然后 `o.ready=1` 一拍 | 0x11 输出，同时可收 0x22；下一拍输出 0x22 |
| 随机 `o.ready` | 输入个数等于输出个数，顺序不变 |

**自问**：

1. 为什么 `i.ready` 在“缓冲满但下游 ready”时可以为 1？
2. 如果 `validReg=1`、`o.ready=1`、`i.valid=1`，先清 `validReg` 再装新数据会怎样？
3. 这个缓冲和直接写 `o << i` 相比，多用了什么，换来了什么？

### 作业二 · `StreamFilter`

**目标**：只放行 `payload` 等于 `key` 的数据；其他数据丢弃。下游反压时，已经匹配的数据不能丢。

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `key` | in `UInt(8 bits)` | 要放行的值 |
| `i` | slave `Stream(UInt(8 bits))` | 输入流 |
| `o` | master `Stream(UInt(8 bits))` | 输出流 |

**内部必须出现**：

- `holdValid`：`Reg(Bool()) init(False)`，是否正握着一个匹配项。
- `holdData`：`Reg(UInt(8 bits)) init(0)`，握着的匹配项。

**行为**：

1. 只放行 `payload` 等于 `key` 的数据；不等于 `key` 的直接丢弃。
2. `o.valid` 只由 `holdValid` 驱动，`o.payload` 只由 `holdData` 驱动。允许每个匹配项有一拍装入延迟；不要求同拍透传。
3. `holdValid=0`：可以接收输入（`i.ready=1`）。输入匹配就把 `payload` 存入 `holdData`、`holdValid` 置 1；不匹配就本拍丢弃。
4. `holdValid=1` 且 `o.ready=0`：`o.valid=1`、`o.payload` 保持；`i.ready` 必须为 0，不能收新数据。
5. `holdValid=1` 且 `o.ready=1`：当前匹配项输出并握手成功。同一拍如果 `i.valid=1`，可以接收新输入：匹配就替换 `holdData`、`holdValid` 保持 1；不匹配就丢弃并清 `holdValid`。
6. 关键约束：下游不 ready 时，已经匹配的数据绝不能丢；不匹配的数据可以在 `i.ready=1` 时直接丢弃。

**验收**：

| 场景 | 期望 |
|---|---|
| `key=2`，输入 1、2、3、2、2，`o.ready=1` | 输出恰好 2、2、2，顺序不变 |
| `key=2`，输入 2 后 `o.ready=0` 三拍 | `o.valid=1`、`o.payload=2`、`i.ready=0` |
| 下游随机反压 | 输出等于输入中所有 `key`，不多不少 |

**自问**：

1. 为什么这里不能像旧版作业那样让 `i.ready` 恒为 1？
2. 如果 `holdValid=1`、`o.ready=0`，但上游还有一个不匹配的数据，为什么也不能收？
3. 允许一拍装入延迟，对吞吐有什么影响？如果要求同拍透传，电路要多什么？

### 作业三 · `StreamArbiter2`

**目标**：两路输入合并成一路输出，两路都有效时必须轮流服务，不能饿死任何一路。

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `i0` | slave `Stream(UInt(8 bits))` | 第 0 路输入 |
| `i1` | slave `Stream(UInt(8 bits))` | 第 1 路输入 |
| `o` | master `Stream(UInt(8 bits))` | 合并后的输出 |

**内部必须出现**：

- `lastServed`：`Reg(Bool()) init(False)`。`False` 表示上一次服务的是 `i0`，`True` 表示 `i1`。
- `sel1`：组合信号，本拍选中 `i1` 时为真，选中 `i0` 时为假。

**行为**：

1. `o.valid` 等于 `i0.valid` 或 `i1.valid`；没有输入时 `o.valid=0`。
2. 只有一路有效时，选那一路；`o.payload` 等于被选中那一路的 `payload`。
3. 两路都有效时轮流：
   
   | `lastServed` | 本拍选 |
   |---|---|
   | `False`（上次 i0） | `i1` |
   | `True`（上次 i1） | `i0` |
4. 被选中那一路的 `i.ready` 才可能为 1，而且必须等 `o.ready=1`；未选中的那一路 `i.ready` 必须为 0。
5. `lastServed` 只在 `o.fire`（`o.valid` 且 `o.ready`）时更新，更新为“本拍实际服务的是谁”。`o.ready=0` 时不能改。
6. 不能丢数据，也不能让某一路永远排不上。

**验收**：

| 场景 | 期望 |
|---|---|
| 两路都持续 valid，`o.ready=1` | 输出严格交替 i0、i1、i0、i1…… |
| 只有 i1 valid | 连续输出 i1，`i0.ready=0` |
| i0 断开 5 拍再恢复 | i1 继续工作，i0 恢复后不被饿死 |
| `o.ready=0` | 两路 `i.ready=0`，`lastServed` 不变 |

**自问**：

1. 为什么 `lastServed` 只能在 `o.fire` 时更新？每拍都更新会怎样？
2. 两路都 valid 且 `o.ready=0` 时，选择信号能不能随便变？
3. 扩展到 4 路时，`lastServed` 需要几位？公平性怎么定义？

### 作业四 · `StreamWidthConverter`

**目标**：把两个 8 位输入拼成一个 16 位输出；最后如果只剩一个字节，用 `flush` 补 0 输出。

| 端口 | 方向/类型 | 含义 |
|---|---|---|
| `i` | slave `Stream(UInt(8 bits))` | 8 位输入流 |
| `o` | master `Stream(UInt(16 bits))` | 16 位输出流 |
| `flush` | in `Bool` | 请求吐出残留的低字节 |

**内部必须出现**：

- `lowReg`：`Reg(UInt(8 bits)) init(0)`，暂存的低字节。
- `haveLow`：`Reg(Bool()) init(False)`，是否已经存了一个低字节。

**行为**：

1. 两个字节拼成一个 16 位输出，低字节在前：第一个字节放低 8 位，第二个字节放高 8 位。先 0x11 后 0x22，输出 0x2211。
2. `haveLow=0`：`o.valid=0`、`i.ready=1`；收到一个字节后存入 `lowReg`，`haveLow` 置 1。
3. `haveLow=1`、`i.valid=1`、`flush=0`：`o.valid=1`，`o.payload` 由 `lowReg` 和当前 `i.payload` 拼接；`i.ready` 只在 `o.ready=1` 时为 1。输出握手成功的那一拍，`haveLow` 清 0。
4. `flush=1` 且 `haveLow=1`：把 `lowReg` 作为低字节、高字节补 0 输出；`o.valid=1`、`i.ready=0`。输出握手成功后 `haveLow` 清 0。
5. `flush=1` 与 `i.valid=1` 同时发生：`flush` 优先，`i.ready=0`；上游按 Stream 规则保持该字节，直到 `i.ready` 变 1。
6. `flush=1` 但 `haveLow=0`：没有残留字节，不产生输出，`haveLow` 保持 0。
7. 下游 `o.ready=0` 时：`o.valid` 和 `o.payload` 必须保持稳定，`i.ready` 必须为 0。

**验收**：

| 场景 | 期望 |
|---|---|
| 输入 0x11、0x22 | 输出 0x2211 |
| 输入 0x11、0x22、0x33，再 flush | 先 0x2211，再 0x0033 |
| 输入 0x11 后不 flush、`o.ready=0` 三拍 | `o.valid=0`、`i.ready=0`、`lowReg=0x11` |
| 输入 0x11 后 flush=1、`o.ready=0` 三拍 | `o.valid=1`、`o.payload=0x0011`、`i.ready=0` |
| `haveLow=0` 时 flush | 没有输出，下一拍仍能正常接收 |

**自问**：

1. 为什么需要 `haveLow`？只用一个 16 位寄存器不行吗？
2. `flush` 时为什么必须把 `i.ready` 拉低？
3. 如果先来的字节放高 8 位，输出会变成什么？和 SPADA 里的数据打包有什么关系？

## 学完自问

1. `Stream` 的三根线分别叫什么？方向是正的还是交叉的？
2. `fire` 等于什么？
3. `valid=1, ready=0` 时上游该做什么？
4. `o << i` 会连几根线？其中哪一根方向是反的？
5. 为什么流式模块通常要用寄存器存 `payload`？
6. 缓冲满、下游 ready、上游也有数据时，为什么可以同拍替换？
7. 过滤器为什么不能简单地让 `i.ready` 恒为 1？
8. 两路仲裁为什么要记住「上一次服务的是谁」？
9. `Cat(high, low)` 里哪个是高字节？`haveLow` 为什么必要？

## 下一课

到这里，Lab09–Lab16 的基础语法已经走完。**Lab17 是综合训练**：不引入新语法，只把前面八课的内容重新组合成 8 道题，其中最后几道会直接对应 SPADA 里的 MAC、部分和累加和流式 PE。做完 Lab17 再进 `fuxian` 源码。
