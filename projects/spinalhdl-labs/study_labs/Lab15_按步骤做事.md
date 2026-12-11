# Lab15 · 按步骤做事

前面的电路只有两种模式：**立刻算完**（组合逻辑）和**每个时钟做同一件事**（计数器）。

真实硬件经常要「先做 A，等几步，再做 B」。这就需要**状态机**：用一个寄存器记住「现在第几步」。

这一课把状态机讲完。下一课 Lab16 学 Stream 握手；学完 Lab16，Lab17 会把 Lab09–Lab16 重新组合成 8 道综合题，再往后才进 `fuxian` 源码。

## 这节课要学会什么

- 状态机 = 寄存器 + 组合逻辑，怎么拆成这两半
- `switch` / `is` 怎么写
- 一个 `switch` 在 Verilog 里变成几个 `always`
- `busy` / `done` 这类信号怎么产生
- 内部信号为什么仿真读不到，`simPublic()` 解决什么
- 状态机里怎么放计数器，怎么处理「等 0 拍」
- 多拍数据通路怎么拆：以移位相加为例
- 请求/应答、超时、错误保持和优先级

## 怎么跑

代码文件：`src/main/scala/lab15/Lab15.scala`

| 对象      | 作用                | 需要工具链 |
| ------- | ----------------- | ----- |
| `Step1` | 生成状态机 Verilog     | 否     |
| `Step2` | 打印产物，数 `always` 块 | 否     |
| `Step3` | 仿真，看状态怎么走         | **是** |
| `Step4` | 状态机里放计数器，等 N 拍    | 否     |
| `Step5` | 移位相加的一拍（数据通路）     | 否     |
| `Step6` | 等待应答、超时、错误保持      | 否     |

```
D:\DevTools\sbt\sbt.cmd "runMain lab15.Step1"
```

## 第 1 步：把「第几步」存进寄存器

**这一步做什么**：造一个三状态的状态机——`idle(0)` → `work(1)` → `done(2)` → `idle`，用 `busy` 和 `done` 两个输出反映当前处在哪个阶段。

**为什么要做这个**：前面的电路只有两种模式——组合逻辑（立刻算完）和计数器（每拍做同一件事）。真实硬件经常要「先做 A，等几步，再做 B」，这必须靠一个寄存器记住「现在第几步」。

三个状态，做一件「启动 → 工作 → 完成」的事：

| 状态   | 编码  | 含义      |
| ---- | --- | ------- |
| idle | 0   | 等 start |
| work | 1   | 正在干活    |
| done | 2   | 干完了，报一下 |

```scala
class SimpleFsm extends Component {
  val start = in(Bool())
  val busy  = out(Bool())
  val done  = out(Bool())

  // 2 位状态：0=空闲，1=工作，2=完成
  val state = Reg(UInt(2 bits)) init (0)
  state.simPublic()      // 内部信号默认读不到，仿真要看就标一下

  // 先给默认值，避免生成锁存器（Lab11 讲过）
  busy := False
  done := False

  switch(state) {          // switch：按 state 的值选分支（下面详讲）
    is(0) {                // is：等于某个值（相当于 case）
      when(start) {
        state := 1
      }
    }
    is(1) {
      busy := True
      state := 2
    }
    is(2) {
      state := 0
      done := True
    }
    default {
      state := 0
    }
  }
}
```

### 四个部分

**一、状态存在寄存器里**

```scala
val state = Reg(UInt(2 bits)) init (0)
```

**这是整个状态机的记忆**。没有它，电路不知道自己在第几步。

**二、先给默认值**

```scala
busy := False
done := False
```

这两行在 `switch` **之前**。它们的作用是：**任何情况下 `busy` 和 `done` 都有值**。

如果不写会怎样？Lab11 讲过——`switch` 里某些分支没给 `busy` 赋值，就会生成**锁存器**，SpinalHDL 直接报错。

**三、`switch` / `is`**

```scala
switch(state) {
  is(0) { ... }
  is(1) { ... }
  is(2) { ... }
  default { ... }
}
```

这是 SpinalHDL 的多路分支语法，比 `when/elsewhen` 链更清楚。

**`default` 必须写**——它是「其他所有值」的兜底。2 位状态有 4 种编码，你只用了 0、1、2，3 没定义，落到 `default`。

**四、状态转移是 `state := ...`**

```scala
is(1) {
  busy := True
  state := 2      // 下一个时钟沿，状态变成 2
}
```

**不是立刻变**，是「等下一个时钟沿」。

## 第 2 步：一个 switch 变成了三个 always

**这一步做什么**：把生成的 Verilog 打出来，数一数里面有几个 `always` 块。

**为什么要做这个**：你只写了一个 `switch`，但硬件上被拆成了 **3 个 `always`**——两个组合逻辑（`busy`、`done`）加一个时序逻辑（`state`）。弄清这个拆分规则，以后读别人写的状态机才不会懵。

```
D:\DevTools\sbt\sbt.cmd "runMain lab15.Step2"
```

统计结果：

```text
always 块数量: 3
case 数量:     6
```

打开 `SimpleFsm.v`：

```verilog
module SimpleFsm (
  input  wire          start,
  output reg           busy,
  output reg           done,
  input  wire          clk,
  input  wire          reset
);

  reg        [1:0]    state;

  // ① busy 的组合逻辑
  always @(*) begin
    busy = 1'b0;
    case(state)
      2'b00 : begin
      end
      2'b01 : begin
        busy = 1'b1;
      end
      2'b10 : begin
      end
      default : begin
      end
    endcase
  end

  // ② done 的组合逻辑
  always @(*) begin
    done = 1'b0;
    case(state)
      2'b00 : begin
      end
      2'b01 : begin
      end
      2'b10 : begin
        done = 1'b1;
      end
      default : begin
      end
    endcase
  end

  // ③ 状态转移的时序逻辑
  always @(posedge clk or posedge reset) begin
    if(reset) begin
      state <= 2'b00;
    end else begin
      case(state)
        2'b00 : begin
          if(start) begin
            state <= 2'b01;
          end
        end
        2'b01 : begin
          state <= 2'b10;
        end
        2'b10 : begin
          state <= 2'b00;
        end
        default : begin
          state <= 2'b00;
        end
      endcase
    end
  end

endmodule
```

### 为什么是三个而不是一个

你写的是一个 `switch`，但硬件上必须拆开——因为**三种赋值的时间语义不同**：

| 块        | 敏感列表             | 赋值符  | 含义      |
| -------- | ---------------- | ---- | ------- |
| ①`busy`  | `@(*)`           | `=`  | 状态一变立刻算 |
| ②`done`  | `@(*)`           | `=`  | 同上      |
| ③`state` | `@(posedge clk)` | `<=` | 只在时钟沿变  |

**`busy` 和 `done` 是组合输出**：它们的值只取决于当前状态，不需要记住。
**`state` 是寄存器**：下一个状态要等时钟沿才生效。

**SpinalHDL 自动帮你拆了**：你只写一个 `switch`，它按「谁被赋值、赋值给寄存器还是组合信号」分成三块。

### 注意 ①② 开头的默认值

```verilog
always @(*) begin
  busy = 1'b0;        ← 就是 Scala 里那句 busy := False
  case(state)
    ...
```

**这行很重要**：它保证了任何分支下 `busy` 都有值，不会生成锁存器。

你写的默认值，到了 Verilog 里就是 `always` 块的第一行。

### 输出为什么是 `reg`

```verilog
output reg  busy,
output reg  done,
```

因为它们在 `always` 块里被过程赋值。**`wire` 只能被 `assign` 驱动**。

## 第 3 步：仿真看状态走一圈

**这一步做什么**：仿真跑一遍，每个时钟打印当前状态和两个输出。

**为什么要做这个**：状态转移是时序行为，只有真的跑起来才能确认「0 → 1 → 2 → 0」这一圈走对了，以及 `busy` / `done` 是不是各高一个周期、不同时高。

工程的 `build.sbt` 已注入 Verilator / GCC / Make 环境，直接运行即可：

```text
D:\DevTools\sbt\sbt.cmd "runMain lab15.Step3"
```

如果 CodeLens 的 `run` 仍报 `CreateProcess error=2`，它走的是 Bloop；改用上面的命令或 VS Code Task `SPADA: Lab15 Step3 仿真`。

```scala
val sim = SimConfig
  .withVerilator
  .withVcdWave
  .workspacePath("output/sim/Lab15/Step3")
  .workspaceName("SimpleFsm")
  .noOptimisation

val compiled = sim.compile(new SimpleFsm)

compiled.doSim("Step3") { dut =>
  dut.clockDomain.forkStimulus(10)
  dut.start #= false

  def show(tag: String): Unit =
    println(f"$tag%-8s state=${dut.state.toInt} busy=${dut.busy.toBoolean} done=${dut.done.toBoolean}")

  dut.clockDomain.waitSampling()
  show("idle")

  dut.start #= true
  for (_ <- 0 until 4) {
    dut.clockDomain.waitSampling()
    show("cycle")
  }
}
```

### 跑出来是这样

```text
[Progress] Start SimpleFsm Step3 simulation with seed 386039702
cycle    state=0 busy=false done=false
cycle    state=1 busy=true  done=false
cycle    state=2 busy=false done=true
cycle    state=0 busy=false done=false
[Done] Simulation done in 26.179 ms
```

**状态走了一圈**：

```
state:  0 ──→ 1 ──→ 2 ──→ 0
busy:   0 ──→ 1 ──→ 0 ──→ 0
done:   0 ──→ 0 ──→ 1 ──→ 0
```

注意 `busy` 和 `done` 各高一个周期，而且**不同时高**——这正是状态机的作用：让不同阶段产生不同的输出。

### `simPublic()` 是干什么的

如果去掉 `state.simPublic()`，仿真会报：

```text
UNACCESSIBLE SIGNAL : (toplevel/state : UInt[2 bits]) isn't accessible during the simulation.
- To fix it, call simPublic() on it during the elaboration.
```

**原因**：`state` 是**内部信号**，不是端口。仿真器只保证端口可以访问，内部信号默认被优化掉（连名字都可能不保留）。

`simPublic()` 是给仿真器的一个标记：「**这个信号我要读，别优化掉，保留名字**」。

**它不影响生成的硬件**——只是让仿真能看见。

**什么时候需要**：

| 要读的信号               | 需要 `simPublic()` 吗                |
| ------------------- | --------------------------------- |
| 端口（`in` / `out`）    | 不需要                               |
| 内部 `Reg` / `val` 信号 | **需要**                            |
| `val` 只是表达式（没存成信号）  | 需要先 `val x = ... ; x.simPublic()` |

## 第 4 步：状态机里放一个计数器

> 从这一步开始，每个 Step 都按作业题的格式描述：**端口 → 内部信号 → 行为 → 一个具体时序例子 → 生成电路**。先看清电路在做什么，再看代码。

**这一步做什么**：做一个 `FsmCounter`：`start` 之后在 RUN 状态里等 `waitCycles` 拍，然后给 1 拍 `done`。

**为什么要做这个**：第 1 步只会「一个状态走一拍」，不会「在一个状态里停 N 拍」。真实状态机几乎都要等：等内存返回、等握手、等 8 拍乘法算完。这个「等」就是状态机 + 计数器。

### 端口

| 端口           | 方向/类型              | 含义                 |
| ------------ | ------------------ | ------------------ |
| `start`      | in `Bool`          | 启动一次等待；只在 IDLE 有效  |
| `waitCycles` | in `UInt(4 bits)`  | 要等待的拍数，0~15        |
| `busy`       | out `Bool`         | 正在 RUN 状态等待        |
| `done`       | out `Bool`         | 等待结束，只保持 1 拍       |
| `count`      | out `UInt(4 bits)` | 当前等到第几拍，直接输出 `cnt` |

### 内部信号

| 信号      | 类型                          | 作用                  |
| ------- | --------------------------- | ------------------- |
| `state` | `Reg(UInt(2 bits)) init(0)` | 0=IDLE，1=RUN，2=DONE |
| `limit` | `Reg(UInt(4 bits)) init(0)` | 启动时锁存的 `waitCycles` |
| `cnt`   | `Reg(UInt(4 bits)) init(0)` | RUN 里已经等了几拍         |

`state` 和 `cnt` 都调用了 `simPublic()`，仿真时可以直接打印；它们不是端口，不影响生成的硬件。

```scala
class FsmCounter extends Component {
  val start      = in(Bool())
  val waitCycles = in(UInt(4 bits))
  val busy       = out(Bool())
  val done       = out(Bool())
  val count      = out(UInt(4 bits))

  val state = Reg(UInt(2 bits)) init(0)
  val limit = Reg(UInt(4 bits)) init(0)
  val cnt   = Reg(UInt(4 bits)) init(0)

  state.simPublic()
  cnt.simPublic()

  busy  := False
  done  := False
  count := cnt

  switch(state) {
    is(0) {
      when(start) {
        limit := waitCycles
        cnt   := 0
        when(waitCycles === 0) {
          state := 2
        } otherwise {
          state := 1
        }
      }
    }
    is(1) {
      busy := True
      when(cnt === limit - 1) {
        state := 2
      } otherwise {
        cnt := cnt + 1
      }
    }
    is(2) {
      done  := True
      state := 0
    }
    default {
      state := 0
    }
  }
}
```

### 行为

1. **IDLE（state=0）**：`busy=0`、`done=0`；刚复位时 `count=0`，之后 `count` 保持上一次的 `cnt`。  
   如果 `start=1`，把 `waitCycles` 锁进 `limit`、`cnt` 清 0；  
   `waitCycles=0` 直接进 DONE，否则进 RUN。  
   `start=0` 时什么都不变。
2. **RUN（state=1）**：`busy=1`，`count` 输出当前 `cnt`。  
   如果 `cnt === limit-1`，说明已经等够，进 DONE；  
   否则 `cnt` 加 1，继续等。
3. **DONE（state=2）**：`busy=0`、`done=1`，只保持 1 拍，然后回 IDLE。  
   `count` 保持最后一拍的 `cnt`。
4. **default**：如果状态跑到 3（未定义编码），回 IDLE。这是 3 个状态用 2 位编码时必须写的兜底。

### 一个具体例子（waitCycles=3）

| 时刻           | state | cnt | busy | done | count |
| ------------ | ----- | --- | ---- | ---- | ----- |
| 刚复位          | 0     | 0   | 0    | 0    | 0     |
| start 后第 1 拍 | 1     | 0   | 1    | 0    | 0     |
| 第 2 拍        | 1     | 1   | 1    | 0    | 1     |
| 第 3 拍        | 1     | 2   | 1    | 0    | 2     |
| 第 4 拍        | 2     | 2   | 0    | 1    | 2     |
| 第 5 拍        | 0     | 2   | 0    | 0    | 2     |

`busy` 高 3 拍，`done` 高 1 拍。`waitCycles=0` 时从 IDLE 直接进 DONE，`busy` 一拍都不高，`done` 仍然 1 拍。

### 三个新东西

**一、`limit` 把输入锁存下来**

`waitCycles` 是外部输入，可能在 RUN 期间变化。先用 `limit` 把它存住，后面只跟 `limit` 比较，行为才稳定。

**二、`cnt` 不是「输出计数器」，是状态的一部分**

`cnt` 和 `state` 一样是 `Reg`。`state` 记住「在第几阶段」，`cnt` 记住「这个阶段里第几拍」。两者都必须初始化。

**三、`waitCycles=0` 要单独处理**

如果直接进 RUN，再判断 `cnt === limit - 1`，`limit=0` 时 `limit-1` 会回绕成 15，状态机就会等 16 拍。正确做法是在 IDLE 里先判断 0：0 拍直接进 DONE。

### 生成的电路

- 三个寄存器：`state`、`limit`、`cnt`。
- `busy`、`done`、`count` 是组合输出（`count` 直接接 `cnt`）。
- `switch` 仍然会被拆成「组合输出块 + 时序状态块」，和第 2 步的规则一样。

### 和作业的关系

- **HW1 `BurstScheduler`**：把 `done` 换成 `we`，把 `cnt` 换成地址计数，再加 `curAddr`。
- **HW2 `ReqAckTimeout`**：把 `start` 换成 `req/ack`，把 `cnt` 换成 `waitCount`，再加一个 ERROR 状态。
- **HW4 `CmdSequencer`**：把固定的 `waitCycles` 换成按 `cmd` 选择的 `lastPhase`。

## 第 5 步：移位相加的一拍

**这一步做什么**：做一个「只会算一拍」的乘法数据通路 `ShiftAddStage`。

它自己不会启动，也不会数拍，只接受两个控制信号：

- 先给一拍 `load`：把 `a` 装进 `mcand`、把 `b` 装进 `mplier`、把 `accReg` 清 0；
- 之后每给一拍 `step`：处理 `b` 的一个二进制位——
  - 这一位是 1：把当前 `mcand` 加到 `accReg`；
  - 这一位是 0：不加；
  - 然后 `mcand` 左移 1 位、`mplier` 右移 1 位，准备看下一位。

连续给 8 拍 `step`，`acc` 就是 `a × b`。这个模块只负责「每一拍怎么变」，不负责「什么时候开始、什么时候停」。

**什么叫「数据通路」**：真正存数据、做加法、做移位的那部分电路。这个模块里只有：

- 3 个寄存器：`mcand`、`mplier`、`accReg`；
- 1 个 16 位加法器：`accReg + mcand`；
- 2 个移位器：`mcand` 左移、`mplier` 右移。

没有状态机。状态机是 `HW3 SeqMul8` 才加的：它负责先给 1 拍 `load`，再连续给 8 拍 `step`，最后给 `done`。

**为什么不直接写 `a * b`**：`a * b` 会生成一个大的组合乘法器，一个周期就出结果。这里故意把它拆成 8 拍，反复使用同一个 16 位加法器，用「多花几拍」换「少用一些电路」。这也是后面 SPADA 里常见的面积/时序权衡。

### 先把 `13 × 11` 拆开看

`11` 的二进制是 `1011`：

```text
11 = 8 + 2 + 1 = 1011₂
```

所以：

```text
13 × 11
= 13 × 8  +  13 × 2  +  13 × 1
= 104     +  26      +  13
= 143
```

硬件不需要提前算 `8、2、1` 这些权重。它只做两件事：

- 每处理完一位，就把 `mcand` 左移 1 位——相当于自动乘 2；
- 把 `mplier` 右移 1 位——下一位就来到最低位。

| 第几拍 | `mplier` 最低位 | 这一位代表        | 这一拍加什么 | 加完的 `acc` |
| --- | ------------ | ------------ | ------ | --------- |
| 1   | 1            | 1            | 13     | 13        |
| 2   | 1            | 2            | 26     | 39        |
| 3   | 0            | 4            | 0      | 39        |
| 4   | 1            | 8            | 104    | 143       |
| 5~8 | 0            | 16、32、64、128 | 0      | 143       |

`b` 只有 4 位有效（`1011`），但硬件仍然走满 8 拍，因为简单的控制器不会提前判断「高位全是 0」。多走的 4 拍不加任何东西，结果不变。

### 端口

| 端口     | 方向/类型               | 含义                        |
| ------ | ------------------- | ------------------------- |
| `load` | in `Bool`           | 装载 `a`、`b`，并把累加器清 0；优先级最高 |
| `step` | in `Bool`           | 执行一拍移位相加；`load=0` 时才有效    |
| `a`    | in `UInt(8 bits)`   | 被乘数                       |
| `b`    | in `UInt(8 bits)`   | 乘数                        |
| `acc`  | out `UInt(16 bits)` | 当前累加结果，直接输出 `accReg`      |

### 内部信号

| 信号       | 类型                           | 作用           |
| -------- | ---------------------------- | ------------ |
| `mcand`  | `Reg(UInt(16 bits)) init(0)` | 被乘数，每拍左移 1 位 |
| `mplier` | `Reg(UInt(8 bits)) init(0)`  | 乘数，每拍右移 1 位  |
| `accReg` | `Reg(UInt(16 bits)) init(0)` | 累加寄存器        |

```scala
class ShiftAddStage extends Component {
  val load  = in(Bool())
  val step  = in(Bool())
  val a     = in(UInt(8 bits))
  val b     = in(UInt(8 bits))
  val acc   = out(UInt(16 bits))

  val mcand  = Reg(UInt(16 bits)) init(0)
  val mplier = Reg(UInt(8 bits)) init(0)
  val accReg = Reg(UInt(16 bits)) init(0)

  when(load) {
    mcand  := a.resize(16)
    mplier := b
    accReg := 0
  } otherwise {
    when(step) {
      when(mplier(0)) {
        accReg := accReg + mcand
      }
      mcand  := (mcand << 1).resize(16)
      mplier := (mplier >> 1).resize(8)
    }
  }

  acc := accReg
}
```

### 行为

1. **`load=1`**：不管 `step` 是什么，都执行装载：
   - `mcand` 取 `a` 的零扩展 16 位值；
   - `mplier` 取 `b`；
   - `accReg` 清 0。
2. **`load=0` 且 `step=1`**：执行一拍移位相加：
   - 看 `mplier(0)`：为 1 就把 `mcand` 加到 `accReg`，为 0 就保持；
   - `mcand` 左移 1 位；
   - `mplier` 右移 1 位。
3. **`load=0` 且 `step=0`**：三个寄存器全部保持。
4. `acc` 任何时候都等于 `accReg`。

### 一个具体例子（a=13，b=11）

装载后：`mcand=13`，`mplier=11`（二进制 `1011`），`accReg=0`。

| step | mplier 最低位 | accReg | mcand | mplier      |
| ---- | ---------- | ------ | ----- | ----------- |
| 装载   | -          | 0      | 13    | 11 (`1011`) |
| 1    | 1          | 13     | 26    | 5 (`0101`)  |
| 2    | 1          | 39     | 52    | 2 (`0010`)  |
| 3    | 0          | 39     | 104   | 1 (`0001`)  |
| 4    | 1          | 143    | 208   | 0 (`0000`)  |
| 5~8  | 0          | 143    | 继续左移  | 0           |

8 拍后 `acc=143`，正好是 `13×11`。后面 4 拍不再加，只把 `mcand` 移空。

### 为什么左移、右移后面要 `resize`

`mcand` 是 16 位，左移 1 位会变成 **17 位**；`mplier` 是 8 位，右移 1 位会变成 **7 位**。直接赋回原寄存器会报 `WIDTH MISMATCH`。

- `mcand` 左移后 `.resize(16)`：保留低 16 位，最高位丢掉（本题 255×255 不会用到第 17 位）。
- `mplier` 右移后 `.resize(8)`：高位补 0，再放回 8 位寄存器。

### 生成的电路

- 一个 16 位加法器：`accReg + mcand`。
- 两个移位器：`mcand << 1`、`mplier >> 1`。
- 三个寄存器：`mcand`、`mplier`、`accReg`。
- 没有状态机；`load` / `step` 只是外部控制信号。

### 和作业的关系

`HW3 SeqMul8` 就是在它外面包一层状态机：

- IDLE：收到 `start`，给一拍 `load`；
- CALC：连续给 8 拍 `step`，同时用 `count` 数拍；
- DONE：把 `accReg` 输出成 `product`，给 1 拍 `done`。

数据通路已经在这里了，作业只需要补状态和计数。

## 第 6 步：等待应答，超时就报错

**这一步做什么**：做一个「发请求 → 等应答 → 超时报错」的控制器。

- `start` 拉高一拍：控制器进入 WAIT，把 `req` 拉高，意思是「我有请求，你处理一下」；
- 对方处理完，把 `ack` 拉高一拍：控制器进 DONE，给一拍 `done`，表示成功；
- 如果等了 `limit` 拍还没有 `ack`：控制器进 ERROR，把 `error` 拉高；
- `error` 不会只闪一拍，而是一直保持，直到下一次 `start` 才清掉并重新发请求。

**先把三个词说清楚**：

- **多状态**：不是「等 / 不等」两种，而是 IDLE（没发）、WAIT（等应答）、DONE（成功）、ERROR（超时）四种。每种状态输出不同的 `req` / `busy` / `done` / `error`。
- **优先级**：`ack` 和超时可能在同一拍发生。这时必须让 `ack` 赢，否则一次成功应答会被误判成超时。
- **粘住标志**：`error` 不能只高 1 拍。软件可能几拍后才来读，如果只闪一下，就漏掉了；所以 ERROR 状态要一直保持 `error=1`，直到下一次 `start`。

**为什么不能只用一个计数器**：计数器只能回答「等了几拍」，回答不了「现在是成功还是失败」。`done` 和 `error` 是两种完全不同的结局，必须用状态区分；ERROR 还要负责把 `error` 保持住。

| 状态    | 含义           | `req` | `busy` | `done` | `error` |
| ----- | ------------ | ----- | ------ | ------ | ------- |
| IDLE  | 还没发请求        | 0     | 0      | 0      | 0       |
| WAIT  | 已发请求，等 `ack` | 1     | 1      | 0      | 0       |
| DONE  | 收到 `ack`，成功  | 0     | 0      | 1（1 拍） | 0       |
| ERROR | 等超时，失败保持     | 0     | 0      | 0      | 1（保持）   |

**为什么要做这个**：SPADA 里等内存返回、等下游接收，都是这个形状。它同时复习 `when` / `elsewhen` 的优先级、计数器做超时判断、以及一个状态输出要一直保持。

### 端口

| 端口      | 方向/类型             | 含义                    |
| ------- | ----------------- | --------------------- |
| `start` | in `Bool`         | 发起请求；ERROR 状态下也用它重新发起 |
| `ack`   | in `Bool`         | 对方应答                  |
| `limit` | in `UInt(4 bits)` | 最多等几拍；本步假设 `limit>0`  |
| `req`   | out `Bool`        | 请求信号，只在 WAIT 状态为 1    |
| `busy`  | out `Bool`        | 正在等待                  |
| `done`  | out `Bool`        | 成功，只保持 1 拍            |
| `error` | out `Bool`        | 超时；在 ERROR 状态一直保持     |

### 内部信号

| 信号      | 类型                          | 作用                           |
| ------- | --------------------------- | ---------------------------- |
| `state` | `Reg(UInt(2 bits)) init(0)` | 0=IDLE，1=WAIT，2=DONE，3=ERROR |
| `cnt`   | `Reg(UInt(4 bits)) init(0)` | WAIT 里已经等了几拍                 |

```scala
class AckWaitDemo extends Component {
  val start = in(Bool())
  val ack   = in(Bool())
  val limit = in(UInt(4 bits))
  val req   = out(Bool())
  val busy  = out(Bool())
  val done  = out(Bool())
  val error = out(Bool())

  val state = Reg(UInt(2 bits)) init(0)  // 0=IDLE, 1=WAIT, 2=DONE, 3=ERROR
  val cnt   = Reg(UInt(4 bits)) init(0)

  state.simPublic()
  cnt.simPublic()

  req   := False
  busy  := False
  done  := False
  error := False

  switch(state) {
    is(0) {
      when(start) {
        cnt   := 0
        state := 1
      }
    }
    is(1) {
      req  := True
      busy := True
      when(ack) {
        state := 2
      } elsewhen(cnt === limit - 1) {
        state := 3
      } otherwise {
        cnt := cnt + 1
      }
    }
    is(2) {
      done  := True
      state := 0
    }
    is(3) {
      error := True
      when(start) {
        cnt   := 0
        state := 1
      }
    }
    // 2 位正好有 4 种编码，0~3 已经全部列出，所以这里不需要 default；
    // 如果只用了 0~2，就必须写 default 处理剩下的编码。
  }
}
```

### 行为

1. **IDLE（0）**：`req=0`、`busy=0`、`done=0`、`error=0`。  
   `start=1` 时 `cnt` 清 0，进 WAIT。
2. **WAIT（1）**：`req=1`、`busy=1`。  
   - `ack=1`：进 DONE（应答优先）；
   - `ack=0` 且 `cnt === limit-1`：进 ERROR；
   - 否则 `cnt` 加 1。
3. **DONE（2）**：`done=1`，只保持 1 拍，然后回 IDLE。
4. **ERROR（3）**：`error=1`，一直保持；`start=1` 时清 `cnt`，回 WAIT 重新请求。
5. 四个状态刚好用完 2 位的 0~3 编码，所以没有 `default`。

### 一个具体例子（limit=4，始终不 ack）

| 时刻           | state | cnt | req | busy | done | error |
| ------------ | ----- | --- | --- | ---- | ---- | ----- |
| 刚复位          | 0     | 0   | 0   | 0    | 0    | 0     |
| start 后第 1 拍 | 1     | 0   | 1   | 1    | 0    | 0     |
| 第 2 拍        | 1     | 1   | 1   | 1    | 0    | 0     |
| 第 3 拍        | 1     | 2   | 1   | 1    | 0    | 0     |
| 第 4 拍        | 1     | 3   | 1   | 1    | 0    | 0     |
| 第 5 拍        | 3     | 3   | 0   | 0    | 0    | 1     |

第 4 拍 `cnt === limit-1` 成立，下一拍进 ERROR。若第 4 拍同时 `ack=1`，则 `ack` 分支先命中，进 DONE，不会报错。

### 三个考点

**一、`ack` 与超时同拍：`ack` 优先**

`when(ack)` 写在 `elsewhen(cnt === limit - 1)` 前面。同一拍两者都成立时，先命中 `ack`，进 DONE。如果反过来，超时会抢走一次成功应答。

**二、ERROR 是粘住的**

`is(3)` 里每拍都 `error := True`，所以它不会只闪 1 拍。要清掉它，只能在 `is(3)` 里等 `start`，或者让 `start` 把状态拉回 WAIT。

**三、四个状态用 2 位，编码刚好用完**

0、1、2、3 已经覆盖 2 位的全部四种编码，所以 `switch` 不需要 `default`。如果只用 0~2，就必须写 `default` 处理 3。

### 生成的电路

- 两个寄存器：`state`、`cnt`。
- 一个比较器：`cnt === limit - 1`。
- 一个计数器自增：`cnt + 1`。
- 四个组合输出：`req`、`busy`、`done`、`error`，由当前 `state` 决定。
- `ack` 与超时比较进入同一个优先级选择：`ack` 分支在前，超时分支在后。
- `switch` 被拆成「组合输出块 + 时序状态块」，和 Step2 的规则一样。

### 和作业的关系

`HW2 ReqAckTimeout` 会再加两件事：

- `limit=0` 表示永不超时；
- 明确在 ERROR 状态下用 `start` 清 `error` 并重新发起请求。

这里先假设 `limit > 0`，把「优先级 + 粘住标志」跑通。

## 作业

四道题，全部由你手写。这里只给**规格**：模块名、端口、必须出现的内部信号名、行为、验收用例；不给赋值语句，也不给完整实现。

做题方式：

1. 一次只做一题，把 `Lab15.scala` 里对应题目的 `/* ... */` 规格取消注释。
2. 自己补 `class`、`object HWn extends App` 和 `SpinalConfig`，生成到 `output/rtl/Lab15/HWn/`。
3. 先让 `sbt compile` 通过，再生成 Verilog，最后按“验收”逐条对。

**通用约束**：所有输出在所有状态下都要有确定值；暂时用不到就填 0，不要留下“某些状态下没赋值”的路径，否则会生成 latch。

| 题   | 模块               | 你做出的东西         | 主要练什么          |
| --- | ---------------- | -------------- | -------------- |
| 1   | `BurstScheduler` | 可控长度的突发写地址     | 状态机 + 计数器 + 边界 |
| 2   | `ReqAckTimeout`  | 带超时和错误保持的请求/应答 | 多状态 + 优先级      |
| 3   | `SeqMul8`        | 8 拍移位相加乘法器     | 状态机 + 数据通路     |
| 4   | `CmdSequencer`   | 可变拍数的命令序列器     | 状态机 + 参数化拍数    |

### 作业一 · `BurstScheduler`

**目标**：`start` 之后连续产生 `len` 个写脉冲，地址从 `base` 开始，每个脉冲加 1。

| 端口      | 方向/类型               | 含义         |
| ------- | ------------------- | ---------- |
| `start` | in `Bool`           | 启动一次突发     |
| `len`   | in `UInt(4 bits)`   | 脉冲个数，0~15  |
| `base`  | in `UInt(12 bits)`  | 起始地址       |
| `addr`  | out `UInt(12 bits)` | 当前写地址      |
| `we`    | out `Bool`          | 写使能脉冲      |
| `busy`  | out `Bool`          | 正在发突发      |
| `done`  | out `Bool`          | 完成，只保持 1 拍 |

**内部必须出现**：

- `state`：`Reg(UInt(2 bits)) init(0)`，编码 0=IDLE、1=RUN、2=DONE。
- `lenReg`：`Reg(UInt(4 bits)) init(0)`，启动时锁存 `len`。
- `count`：`Reg(UInt(4 bits)) init(0)`，已经发了几个。
- `curAddr`：`Reg(UInt(12 bits)) init(0)`，当前地址。

**行为**：

1. IDLE：`we=0`、`busy=0`、`done=0`。`start=1` 时锁存 `len` 和 `base`，`count` 清 0；`len=0` 直接进 DONE，否则进 RUN。
2. RUN：`busy=1`、`we=1`，`addr` 等于 `curAddr`。每拍 `curAddr` 加 1、`count` 加 1；发完第 `len` 个脉冲后进 DONE。
3. DONE：`we=0`、`busy=0`、`done=1` 只保持 1 拍，然后回 IDLE。
4. RUN 或 DONE 期间再来 `start`，忽略。
5. `addr` 始终等于 `curAddr`，包括 IDLE 和 DONE；`we` 在非 RUN 状态必须为 0。

**验收**：

| 输入                   | 期望                                              |
| -------------------- | ----------------------------------------------- |
| `len=3, base=0x100`  | `we` 连续 3 拍，`addr=0x100,0x101,0x102`，`done` 1 拍 |
| `len=0`              | 没有 `we`，`done` 仍然 1 拍                           |
| `len=15, base=0x200` | 最后一个 `addr=0x20E`，共 15 个脉冲                      |

**自问**：

1. `len=0` 时，如果用 `count == lenReg-1` 判断结束，会发生什么？
2. 为什么要把 `base` 和 `len` 锁存，而不是在 RUN 里直接看输入？
3. `count` 用 4 位，`len=15` 时够不够？如果 `len` 加到 16 呢？

### 作业二 · `ReqAckTimeout`

**目标**：发起请求后等待 `ack`；等太久就报错，错误要保持到下一次启动。

| 端口             | 方向/类型             | 含义             |
| -------------- | ----------------- | -------------- |
| `start`        | in `Bool`         | 发起请求           |
| `ack`          | in `Bool`         | 对方应答           |
| `timeoutLimit` | in `UInt(8 bits)` | 最多等几拍；0 表示永不超时 |
| `req`          | out `Bool`        | 请求信号           |
| `busy`         | out `Bool`        | 正在等            |
| `done`         | out `Bool`        | 成功，1 拍         |
| `error`        | out `Bool`        | 超时，保持到下次启动     |

**内部必须出现**：

- `state`：`Reg(UInt(2 bits)) init(0)`，0=IDLE、1=WAIT、2=DONE、3=ERROR。
- `waitCount`：`Reg(UInt(8 bits)) init(0)`，已经等了几拍。

**行为**：

1. IDLE：`req=0`、`busy=0`、`done=0`、`error=0`。`start=1` 时 `waitCount` 清 0，进 WAIT。
2. WAIT：`req=1`、`busy=1`。
   - `ack=1`：进 DONE，`req` 拉低。
   - `ack=0`，`timeoutLimit` 不为 0，且已经等满 `timeoutLimit` 拍：进 ERROR，`req` 拉低。
   - 其他：`waitCount` 加 1，继续等。
3. DONE：`done=1` 只保持 1 拍，回 IDLE。
4. ERROR：`req=0`、`error=1`，一直保持到下一次 `start`。ERROR 状态下 `start` 仍然有效：清 `error`，重新发起请求。
5. `ack` 与超时同一拍：`ack` 优先，必须进 DONE。

**验收**：

| 输入                             | 期望                       |
| ------------------------------ | ------------------------ |
| `timeoutLimit=10`，等 3 拍后 `ack` | `done` 1 拍，`error=0`     |
| `timeoutLimit=4`，始终不 `ack`     | 等 4 拍后 `error=1`、`req=0` |
| `timeoutLimit=4`，第 4 拍同时 `ack` | 必须 `done`，不能 `error`     |
| `timeoutLimit=0`，20 拍不 `ack`   | `req` 一直为 1，不报错          |

**自问**：

1. 为什么超时判断是“等满 `timeoutLimit` 拍”，而不是第 `timeoutLimit` 拍立刻报错？
2. 为什么 `error` 要一直保持，而不是只报 1 拍？
3. 如果超时优先于 `ack`，会漏掉什么情况？

### 作业三 · `SeqMul8`

**目标**：不用 `*`，用 8 拍移位相加算 8 位无符号乘法。

> 这道题就是 **Step4 的「状态机 + 计数器」** 和 **Step5 的「移位相加数据通路」** 合起来。讲义里没有单独的 Step7，因为「把两者接起来」正是这道作业要练的东西；先把 Step4、Step5 分别跑通，再套状态机。

| 端口        | 方向/类型               | 含义     |
| --------- | ------------------- | ------ |
| `start`   | in `Bool`           | 开始计算   |
| `a`       | in `UInt(8 bits)`   | 被乘数    |
| `b`       | in `UInt(8 bits)`   | 乘数     |
| `product` | out `UInt(16 bits)` | 积      |
| `busy`    | out `Bool`          | 正在算    |
| `done`    | out `Bool`          | 算完，1 拍 |

**内部必须出现**：

- `state`：`Reg(UInt(2 bits)) init(0)`，0=IDLE、1=CALC、2=DONE。
- `mcand`：`Reg(UInt(16 bits)) init(0)`，被乘数，每拍左移。
- `mplier`：`Reg(UInt(8 bits)) init(0)`，乘数，每拍右移。
- `acc`：`Reg(UInt(16 bits)) init(0)`，累加结果。
- `count`：`Reg(UInt(3 bits)) init(0)`，已算几拍。

**行为**：

1. IDLE：`product=0`、`busy=0`、`done=0`。`start=1` 时锁存 `a` 的零扩展 16 位值到 `mcand`、`b` 到 `mplier`，`acc` 和 `count` 清 0，进 CALC。

2. CALC：`busy=1`，一共 8 拍。每拍看 `mplier` 最低位：

   - 为 1：`acc` 加当前 `mcand`；
   - 为 0：`acc` 不变。

   然后 `mcand` 左移 1 位、`mplier` 右移 1 位、`count` 加 1。`count` 到 7 的那一拍做完后进 DONE。

3. DONE：`product=acc`、`done=1` 只保持 1 拍，回 IDLE。

4. `product` 任何时候都等于 `acc`；DONE 之后保持最终积。

5. 只有 IDLE 接受 `start`。

**验收**：

| 输入             | 期望                          |
| -------------- | --------------------------- |
| `a=13, b=11`   | 8 拍后 `product=143`          |
| `a=255, b=255` | `product=65025`             |
| `a=0, b=255`   | `product=0`，仍然走完 8 拍        |
| 任意             | `busy` 正好 8 拍，`done` 正好 1 拍 |

**自问**：

1. `mcand` 为什么必须是 16 位，而不是 8 位？
2. 为什么 `mcand` 左移、`mplier` 右移，而不是反过来？
3. `count` 用 3 位为什么刚好够？改成 2 位会怎样？
4. 如果 `acc` 用 8 位，`255×255` 会得到什么？

### 作业四 · `CmdSequencer`

**目标**：不同的命令需要不同拍数，做一个可复用的命令序列器。

| 端口      | 方向/类型              | 含义           |
| ------- | ------------------ | ------------ |
| `start` | in `Bool`          | 启动命令         |
| `cmd`   | in `UInt(2 bits)`  | 命令号 0~3      |
| `busy`  | out `Bool`         | 正在执行         |
| `done`  | out `Bool`         | 执行完，1 拍      |
| `phase` | out `UInt(3 bits)` | 当前第几拍，从 0 开始 |

**内部必须出现**：

- `state`：`Reg(UInt(2 bits)) init(0)`，0=IDLE、1=RUN、2=DONE。
- `cmdReg`：`Reg(UInt(2 bits)) init(0)`，启动时锁存命令。
- `phaseCount`：`Reg(UInt(3 bits)) init(0)`，当前拍号。
- `lastPhase`：`Reg(UInt(3 bits)) init(0)`，最后一拍的编号。

**行为**：

1. IDLE：`busy=0`、`done=0`、`phase=0`。`start=1` 时锁存 `cmd`，按命令决定总拍数：

   | `cmd` | 总拍数 | `lastPhase` |
   | ----- | --- | ----------- |
   | 0     | 1   | 0           |
   | 1     | 3   | 2           |
   | 2     | 5   | 4           |
   | 3     | 8   | 7           |

   `phaseCount` 清 0，进 RUN。

2. RUN：`busy=1`，`phase` 等于 `phaseCount`。如果 `phaseCount` 已经等于 `lastPhase`，进 DONE；否则 `phaseCount` 加 1。

3. DONE：`done=1` 只保持 1 拍，`phase` 回 0，进 IDLE。

4. `busy` 的高电平拍数必须恰好等于该命令的总拍数。

5. RUN/DONE 期间 `start` 无效。

**验收**：

| `cmd`   | 期望                       |
| ------- | ------------------------ |
| 0       | `busy` 1 拍，`phase` 只出现 0 |
| 1       | `busy` 3 拍，`phase=0,1,2` |
| 2       | `busy` 5 拍，`phase=0..4`  |
| 3       | `busy` 8 拍，`phase=0..7`  |
| 先 3 再 0 | 第二次不被第一次的 `done` 误触发     |

**自问**：

1. 为什么 `cmd` 要锁存？RUN 期间 `cmd` 变了会怎样？
2. `lastPhase` 为什么用 3 位，而不是 2 位？
3. 这个模块和 SPADA 里“一条任务需要固定拍数”的控制器有什么相似处？

## 学完自问

1. 状态机为什么必须有一个寄存器？
2. `busy := False` 写在 `switch` 前面，起什么作用？
3. 一个 `switch` 为什么变成了三个 `always`？
4. `output reg` 和 `output wire` 的区别是什么？
5. `simPublic()` 会影响生成的硬件吗？
6. 状态机里的计数器为什么也必须 `init`？
7. `waitCycles=0` 时，为什么不能直接进 RUN 再判断结束？
8. 移位相加时 `mcand` 为什么必须是 16 位，左移后为什么还要 `resize`？

## 状态机这一课结束

到这里，你已经学过：

| 能力        | 用在哪一课      |
| --------- | ---------- |
| 定义模块和端口   | Lab09      |
| 处理位宽      | Lab10      |
| 有符号数与位操作  | Lab11      |
| 做条件选择     | Lab12      |
| 存住状态      | Lab13      |
| 打包端口、批量信号 | Lab14      |
| 分步骤执行     | Lab15      |
| 流式握手与反压   | Lab16（下一课） |

**下一课 Lab16** 学 `Stream` 的 `valid` / `ready` / `payload` 和反压。学完 Lab16 后是 **Lab17 综合训练**：不学新语法，只把 Lab09–Lab16 重新组合成 8 个模块。做完 Lab17 再进 SPADA，`fuxian` 里的每一个模块都会变成这些基本结构的组合：

- `Mpe.scala` 里是一堆 `Bundle`（Lab14）和 `Reg`（Lab13）
- `FlexibleReductionTree.scala` 是加法树（Lab14）
- `PsumTracker.scala` 是状态机（Lab15）
- `MultiplyLane.scala` 是乘法器和位宽处理（Lab10、Lab11）
- 模块之间传数据靠 `Stream`（Lab16）

**读源码时遇到陌生写法，先回来对照这八课。**
