# Lab13 · 让它记住

前面所有电路都是「输入一变，输出立刻跟着变」——这叫**组合逻辑**。

这一课引入另一种东西：**输出不会立刻跟输入变，而是等时钟**。电路开始有了「记住上一个状态」的能力。

## 这节课要学会什么

- 组合逻辑和时序逻辑的区别
- `Reg(...)` 怎么造一个寄存器
- 时钟沿是什么，`always @(posedge clk)` 在做什么
- `init(0)` 为什么会让复位变成「异步」
- 怎么写一个计数器

## 怎么跑

代码文件：`src/main/scala/lab13/Lab13.scala`

| 对象 | 作用 | 需要工具链 |
|---|---|---|
| `Step1` | 一个最简寄存器 | 否 |
| `Step2` | 加复位的寄存器 | 否 |
| `Step3` | 8 位计数器 | 否 |
| `Step4` | 仿真，看计数器真的在加 | **是** |

```
D:\DevTools\sbt\sbt.cmd "runMain lab13.Step1"
```

`Step4` 需要 Verilator + GCC + Make。工程的 `build.sbt` 已经把工具链路径注入 `sbt runMain` 拉起的 JVM，**直接运行即可，不需要先执行 `activate.ps1`**。

```text
D:\DevTools\sbt\sbt.cmd "runMain lab13.Step4"
```

如果点击 CodeLens 的 `run` 仍报 `CreateProcess error=2`，说明它走的是 Bloop 进程，没有继承这个环境；改用上面的命令，或 VS Code 的 `Tasks: Run Task` → `SPADA: Lab13 Step4 仿真`。

## 第 1 步：一个寄存器

**这一步做什么**：造一个 8 位寄存器——每个时钟上升沿把输入 `d` 的值装进去，输出 `q` 一直保持上次装进去的值。

**为什么要做这个**：前面所有电路都是「输入一变，输出立刻变」。要「记住」一个值，必须引入寄存器——这是从组合逻辑跨到时序逻辑的第一步。这一步还能看到 `clk` 和 `reset` 是从哪冒出来的。

先看一个对照：

```scala
// 组合逻辑：y 永远等于 a
class PassThrough extends Component {
  val a = in(UInt(8 bits))
  val y = out(UInt(8 bits))
  y := a
}
```

这个电路里，`a` 变了，`y` 在**同一瞬间**变（信号传播延迟忽略不计）。

现在换成寄存器：

```scala
class SimpleReg extends Component {
  val d = in(UInt(8 bits))
  val q = out(UInt(8 bits))

  val reg = Reg(UInt(8 bits))      // Reg：造一个 8 位寄存器（下面详讲）
  reg := d

  q := reg
}
```

生成的 Verilog：

```verilog
module SimpleReg (
  input  wire [7:0]    d,
  output wire [7:0]    q,
  input  wire          clk,
  input  wire          reset
);

  reg        [7:0]    reg_1;

  always @(posedge clk) begin
    reg_1 <= d;
  end

  assign q = reg_1;

endmodule
```

### 三个关键点

**一、`clk` 出现在端口里了**

Lab09 的时候我说过：「`Component` 会自动加 `clk` 和 `reset`，但纯组合逻辑用不上，所以被优化掉」。

**现在用上了 `Reg`，所以它们出现了。**

**二、`always @(posedge clk)`**

`posedge clk` 的意思是「`clk` 从 0 变 1 的那一瞬间」。

`reg_1 <= d` 不是「立刻把 d 装进去」，而是「**等到下一个上升沿，把当时 d 的值装进去**」。

**这就是「记住」**：两个时钟沿之间，`reg_1` 一直保持旧值，不管 `d` 怎么变。

**三、`<=` 不是 `=`**

```verilog
reg_1 <= d;       // 非阻塞赋值：时钟沿到来时统一更新
reg_1 = d;        // 阻塞赋值：立刻生效，通常用在组合逻辑
```

**时序逻辑必须用 `<=`**。用 `=` 会引入仿真和综合不一致的问题。

### 时序图

```
clk    ─┐  ┌──┐  ┌──┐  ┌──
        └──┘  └──┘  └──┘
d      ──1───2───3───4──
              ↑     ↑
q      ───────1─────2──     ← q 比 d 晚一个时钟周期
```

**`q` 永远是「上一个时钟沿时的 d」**。

## 第 2 步：加复位

**这一步做什么**：给寄存器加一个复位——`reset` 为真时把寄存器清零。

**为什么要做这个**：上电时寄存器里到底是什么值，硬件不保证。必须有一个「归零」的入口，否则电路从一个未知状态开始跑。

上面的 `SimpleReg` 有个问题：**上电时 `reg_1` 是什么值？**

答案是「不知道」。仿真里是 `x`，实际芯片里可能是随机的。

所以要给它一个确定的起点：

```scala
class ResetReg extends Component {
  val d = in(UInt(8 bits))
  val q = out(UInt(8 bits))

  val reg = Reg(UInt(8 bits)) init (0)
  reg := d

  q := reg
}
```

生成的 Verilog：

```verilog
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      reg_1 <= 8'h0;
    end else begin
      reg_1 <= d;
    end
  end
```

### `init(0)` 改变了三件事

| | 没有 `init` | 有 `init(0)` |
|---|---|---|
| 敏感列表 | `@(posedge clk)` | `@(posedge clk or posedge reset)` |
| 复位分支 | 无 | `if(reset) reg_1 <= 0;` |
| 复位类型 | — | **异步复位** |

**「异步」的意思是**：`reset` 一变高，立刻清零，**不用等时钟沿**。

因为敏感列表里多了 `or posedge reset`——`reset` 的上升沿也会触发这个块。

### 异步 vs 同步复位

| | 异步复位 | 同步复位 |
|---|---|---|
| 触发时机 | reset 一变就生效 | 等下一个时钟沿 |
| 敏感列表 | `posedge clk or posedge reset` | `posedge clk` |
| 优点 | 上电立刻进入确定状态 | 时序分析简单 |
| 缺点 | 释放时有亚稳态风险 | 需要时钟在跑 |

SpinalHDL 的 `init(...)` 默认生成**异步复位**。要同步复位得用别的方式（后面的课会遇到）。

## 第 3 步：计数器

**这一步做什么**：用寄存器搭一个 8 位计数器——`en` 为真时每个时钟加 1。

**为什么要做这个**：这是「状态」的第一个真实用途。寄存器加反馈（自己的输出参与运算再存回自己）就构成了累加，后面状态机、流水线、任务计数都靠这个套路。

有了寄存器，就能做「记住并累加」：

```scala
class Counter extends Component {
  val en = in(Bool())
  val cnt = out(UInt(8 bits))

  val reg = Reg(UInt(8 bits)) init (0)

  when(en) {
    reg := reg + 1
  }

  cnt := reg
}
```

生成的 Verilog：

```verilog
module Counter (
  input  wire          en,
  output wire [7:0]    cnt,
  input  wire          clk,
  input  wire          reset
);

  reg        [7:0]    reg_1;

  assign cnt = reg_1;

  always @(posedge clk or posedge reset) begin
    if(reset) begin
      reg_1 <= 8'h0;
    end else begin
      if(en) begin
        reg_1 <= (reg_1 + 8'h01);
      end
    end
  end

endmodule
```

### `reg := reg + 1` 是什么意思

注意这行**不是**「`reg` 加 1 存回自己」那么简单。展开看：

1. 每个时钟沿到来时
2. 如果 `en` 为真
3. 取**当前** `reg` 的值，加 1
4. 结果留下，等**下一个**时钟沿才写回去

**所以 `reg` 的值是「到上一个时钟沿为止，累加了多少次」**。

### `en` 为假时会发生什么

`reg` 保持不变——这正好对应 Lab11 讲的「有条件没覆盖」问题。

**但这里不会生成锁存器**，因为 `reg` 是**寄存器**，它本来就会保持旧值。锁存器的检查只针对组合逻辑。

## 第 4 步：仿真（需要工具链）

**这一步做什么**：跑一遍仿真，在每个时钟沿打印 `cnt` 的值。

**为什么要做这个**：生成 Verilog 只能证明「翻译对了」，看不到行为。时序电路必须真的跑起来才能确认——这也是你第一次用仿真验证电路。

生成 Verilog 只能证明「翻译对了」，看不到计数器真的在加。仿真才能。

```scala
val sim = SimConfig
  .withVerilator
  .withVcdWave
  .workspacePath("output/sim/Lab13/Step4")
  .workspaceName("Counter")
  .noOptimisation

val compiled = sim.compile(new Counter)

compiled.doSim("Step4") { dut =>
  dut.clockDomain.forkStimulus(10)
  dut.en #= true

  for (i <- 0 until 6) {
    dut.clockDomain.waitSampling()
    println("cycle " + i + ": cnt = " + dut.cnt.toInt)
  }
}
```

### 这段代码在做什么（不用背，看懂就行）

| 写法 | 作用 |
|---|---|
| `forkStimulus(10)` | 自动产生时钟：每 10 个时间单位一个周期 |
| `#=` | 给输入灌值（和 `:=` 不同，`#=` 是测试代码用的） |
| `waitSampling()` | 等一个时钟沿 |
| `.toInt` | 把硬件信号转成 Scala 的 Int 来打印 |

**四句话说完**：造时钟 → 打开使能 → 每个时钟看一次输出。

### 跑出来的结果

```
[Progress] Verilator compilation done in 42285.346 ms
[Progress] Start Counter Step4 simulation with seed 1043781168
cycle 0: cnt = 0
cycle 1: cnt = 1
cycle 2: cnt = 2
cycle 3: cnt = 3
cycle 4: cnt = 4
cycle 5: cnt = 5
[Done] Simulation done in 22.733 ms
```

**每个周期加 1，完全符合预期。**

第一次跑要编译 C++（Verilator 把 Verilog 变成 C++ 再编译），这台机器大约十几秒；之后复用缓存，几秒就能跑完。

### 波形文件

`output/sim/Lab13/Step4/Counter/wave.vcd` 可以用 GTKWave 打开。

**看波形时注意**：`cnt` 的变化都发生在 `clk` 的上升沿，**不是**输入一变就变。

## 作业

三道题，从改位宽到加控制信号。

| 题 | 你做出的东西 | 练什么 |
|---|---|---|
| 1 | `Counter4` | 换位宽后计数器行为变不变 |
| 2 | `LoadReg` | 增加一个控制输入 |
| 3 | 一行 Verilog | 认出时钟沿 |

### 作业一 · 4 位计数器

**任务**：把 8 位计数器改成 4 位。

```scala
class Counter4 extends Component {
  val en = in(Bool())
  val cnt = out(UInt(4 bits))

  val reg = Reg(UInt(??? bits)) init (0)
  when(en) {
    reg := ???
  }
  cnt := reg
}
```

**要回答的问题**：4 位计数器数到几会回绕到 0？回绕之后会怎样？

**生成后检查**：`Counter4.v` 里应该是 `reg [3:0]`，以及 `8'h01` 变成 `4'h1`。

### 作业二 · 带加载端的寄存器

**任务**：一个 8 位寄存器，三个控制：

- `load` 为真时，把 `d` 装进来
- `load` 为假时，保持原值
- `reset` 为真时清零（由 `init` 自动提供）

```scala
class LoadReg extends Component {
  val d    = in(UInt(8 bits))
  val load = in(Bool())
  val q    = out(UInt(8 bits))

  val reg = Reg(UInt(8 bits)) init (0)

  when(load) {
    reg := ???
  }

  q := reg
}
```

**提示**：`load` 为假时不用写任何东西——寄存器会自动保持旧值。这正是寄存器和组合逻辑的区别。

**要回答的问题**：如果 `load` 为假时你写 `reg := reg`，结果会不一样吗？

### 作业三 · 认出时钟沿

**任务**：跑完 `Step3`，打开 `Counter.v`，抄两行。

```scala
val alwaysLine: String = ???   // 抄含 always 的那一行
val assignLine: String = ???   // 抄 reg_1 <= 的那一行（含 + 号的）
```

**要回答的问题**：

1. 敏感列表里有几个信号？分别是什么沿？
2. 为什么是 `<=` 而不是 `=`？

## 学完自问

1. 组合逻辑和时序逻辑最根本的区别是什么？
2. `always @(posedge clk)` 里的 `posedge` 是什么意思？
3. 为什么用了 `Reg` 之后，`clk` 和 `reset` 会出现在端口里？
4. `init(0)` 生成的是同步复位还是异步复位？怎么看出来的？
5. `reg := reg + 1` 是在同一个时钟沿完成「读、加、写」吗？
