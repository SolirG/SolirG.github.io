# Lab09 · 第一个电路

从这一课开始，你写的 Scala 会变成真正的电路。

这课接着 `Scala_study` 的 Lab08。那里你学了隐式转换（`8 bits` 背后那个 `bits` 方法），这一课开始用它来造硬件。

## 这节课要学会什么

- 一个 Scala 类怎么变成一个硬件模块
- `in` 和 `out` 造出来的端口是什么
- `:=` 为什么不是 `=`
- 怎么把代码变成 Verilog，怎么读回来

## 怎么跑

代码文件：`src/main/scala/lab09/Lab09.scala`

| 对象 | 作用 |
|---|---|
| `Step1` | 造一个直通电路，生成 Verilog |
| `Step2` | 把生成的 Verilog 读出来看 |
| `Step3` | 一个输入驱动两个输出 |

```
D:\DevTools\sbt\sbt.cmd "runMain lab09.Step1"
```

## 第 1 步：一个类就是一个模块

**这一步做什么**：造一个最简单的电路——一个 1 位输入 `a`，一个 1 位输出 `y`，把输入原样接到输出。

**为什么要做这个**：这是你第一次用 Scala 描述硬件。目标很窄，只搞清三件事——「一个类怎么变成一个模块」「端口怎么声明」「连线怎么表示」。

先看 Verilog 怎么写这个电路：

```verilog
module PassThrough (
  input  wire  a,
  output wire  y
);
  assign y = a;
endmodule
```

**四件事要你操心**：模块名、端口方向、端口名、连接语句。

Scala 的写法：

```scala
class PassThrough extends Component {
  val a = in(Bool())
  val y = out(Bool())

  y := a
}
```

**同样四件事，每件只写一遍。**

### 逐行拆

**`class PassThrough extends Component`**

`PassThrough` 是类名，会变成 Verilog 的模块名。`extends Component` 告诉 SpinalHDL：「这是一个硬件模块」。

**`val a = in(Bool())`**

这一行四个词，每个都在做一件事。从最外面往里拆：

```scala
val a = in(Bool())
│   │   │  │
│   │   │  └─ ④ Bool()  ：要一个「什么样」的信号
│   │   └──── ③ in(...) ：把描述造成端口
│   └──────── ② a       ：这个信号叫什么
└─────────── ① val     ：绑死，不能再改
```

### ① `val`：为什么不是 `var`

```scala
val a = 3
a = 4          // ❌ 编译错误：val 不能重新赋值

var b = 3
b = 4          // ✅ var 可以
```

`val` 的意思是「`a` 从此指向这个东西，不再变」。

**硬件端口是电路上的一根实物**。端口一旦声明，它就长在那里了。如果允许 `a` 后来指向别的信号，那根线就丢了——所以必须用 `val`。

### ② `a`：这个名字会变成端口名

```scala
val a    = in(Bool())    →  input  wire a
val data = in(Bool())    →  input  wire data
```

**你在 Scala 里起什么名字，Verilog 里就是什么名字。**

### ③ `in(...)`：不是普通函数，是 `Component` 的方法

`in` 是从 `Component` 继承来的。它做四件事：

1. 在当前组件里创建一个信号
2. 把方向设成**输入**
3. **登记到组件的端口列表**（生成 Verilog 时才会出现在 `module (...)` 括号里）
4. 返回这个信号

**第 3 步最容易忽略**：你写 `val a = in(Bool())`，不只是"造了一个值"，而是"向组件申报了一个端口"。

**为什么必须在 `Component` 里面**：`in` 要知道往哪个组件注册。脱离组件调用会报错。

### ④ `Bool()`：为什么要那对括号

这是最容易卡住的地方。

```scala
Bool        // 类型本身
Bool()      // 调用 Bool.apply()，造出一个实例
```

**`in` 要的是实例，不是类型。**

用 Scala 类比：

```scala
def f(x: Int) = x + 1
f(Int)      // ❌ Int 是类型，不能当值传
f(3)        // ✅ 3 是 Int 的一个值
```

`Bool()` 就是"**一个说明『我要一位布尔』的值**"。

**为什么不能写 `in(Bool)`**：`Bool` 是类型，`in` 的参数要的是一个**类型描述**（SpinalHDL 里叫 `HardType`）。**类型和值不能混。**

### ⑤ 深入：`Bool()` 和 `in()` 到底是什么关系

前面说「`Bool()` 是描述，`in(...)` 把它变成信号」。这句话容易让人以为**两者是两种不同的东西**。

**不是的。** 实验证明它们的关系比这更简单，也更反直觉。

#### 实验一：两者是同一个类

```scala
class TypeProbe extends Component {
  val a = in(Bool())
  val y = out(Bool())
  y := a

  println("Bool()     的类: " + Bool().getClass.getName)
  println("in(Bool()) 的类: " + a.getClass.getName)
  println("是同一个类吗:    " + (Bool().getClass == a.getClass))
}
```

输出：

```text
Bool()     的类: spinal.core.Bool
in(Bool()) 的类: spinal.core.Bool
是同一个类吗:    true
```

**两者都是 `spinal.core.Bool`**——没有「描述类」和「信号类」之分。

#### 实验二：`in` 返回的就是传进去的那个对象

```scala
val raw = Bool()
val a = in(raw)

println("raw eq a (同一个对象)? " + (raw eq a))
println("raw hash: " + raw.hashCode)
println("a   hash: " + a.hashCode)
```

输出：

```text
raw eq a (同一个对象)? true
raw hash: 1962573417
a   hash: 1962573417
```

**`eq` 是 true，hash 完全一样。**

**`in(raw)` 没有造新对象，它返回的就是 `raw` 本身。**

#### 实验三：方向是内部状态，外部改不了

直接访问 `raw.dir` 会编译失败：

```text
variable dir in trait Data cannot be accessed as a member of spinal.core.Bool
```

**`dir` 是 `protected` 的**——方向属于内部状态，你不能手动改。

#### 实验四：不调 `in` 的信号根本进不了端口

```scala
class NoRegister extends Component {
  val raw = Bool()
  raw := True

  val y = out(Bool())
  y := raw
}
```

生成的 Verilog：

```verilog
module NoRegister (
  output wire          y
);
```

**只有 `y`，`raw` 完全不见**。

`raw` 确实被造出来了，也确实参与了运算，但它**不是端口**——因为你没调 `in`。

#### 结论：`in` 做的是「打标记 + 登记」

```
Bool()            →  一个 Bool 对象
                     此时它：没方向、没名字、不在端口表里
                     
  ├─ in(...)      →  标记方向=输入 + 登记到端口表 + 返回自己
  │                  →  出现在 module 的 input 里
  │
  └─ out(...)     →  标记方向=输出 + 登记到端口表 + 返回自己
                     →  出现在 module 的 output 里
```

**所以 `in` 不是「转换」，是「就地标记并登记」。**

一句话概括：

> **`val a = in(Bool())` 造了一个 `Bool` 对象，当场把它标记成输入端口、登记到组件里，然后把同一个对象交给 `a`。**

#### 为什么必须用 `in`

因为 `dir` 是 `protected`，**外部改不了方向，也登记不了端口**。

`in` / `out` 是 `Component` 提供的**唯一合法入口**——只有它们能在「当前组件」的上下文里完成标记和登记。

这解释了两件事：

1. **为什么 `in` 必须在 `Component` 里调用**——它得知道往哪个组件登记
2. **为什么 `in(Bool())` 拿到的对象能连 `:=`，而单独的 `Bool()` 不该这么用**——虽然语法上都行，但只有登记过的才真的是端口

### ⑥ 整个表达式返回什么

```scala
val a: Bool = in(Bool())
```

返回的信号**类型仍然是 `Bool`**，但它从「类型描述」变成了「实际端口」：

| | `Bool()` | `in(Bool())` 返回的 |
|---|---|---|
| 是什么 | 描述 | 信号 |
| 有方向吗 | 没有 | 有（input） |
| 有名字吗 | 没有 | 有（`a`） |
| 能 `:=` 连线吗 | 不能 | 能 |
| 会出现在 Verilog 端口里吗 | 不会 | 会 |

**`Bool()` 本身不是信号**——它没有方向、没有名字、不能连线。是 `in(...)` 把它变成了信号。

### ⑦ 整行对应的 Verilog

```verilog
input wire a
```

拆成三段看：

| Verilog 片段 | 来自哪一层 |
|---|---|
| `input` | `in(...)` 设的方向 |
| `wire` | `Bool()` 决定的类型（1 位，所以没有位宽区间） |
| `a` | `val a` 的名字 |

**注意没有 `[7:0]` 这种东西**——因为 `Bool()` 就是 1 位。换成 `UInt(8 bits)` 才会有：

```scala
val a = in(UInt(8 bits))    →  input wire [7:0] a
```

`out(Bool())` 同理，只是方向反过来。

### ⑧ 换成别的东西会怎样

| 写法 | 生成的端口 |
|---|---|
| `in(Bool())` | `input wire a` |
| `in(UInt(8 bits))` | `input wire [7:0] a` |
| `in(UInt(16 bits))` | `input wire [15:0] a` |
| `out(Bool())` | `output wire a` |

**这张表说明了一件事**：`in`/`out` 管**方向**，`Bool()`/`UInt(...)` 管**位宽**。两件事分开写。

**`y := a`**

```scala
y := a      // 连线：把 a 和 y 接起来
y = a       // 编译不过：y 是 val，不能重新赋值
```

**`:=` 是连线，不是赋值。** 它不改变 `y` 这个变量，而是在电路上拉一根线。

### 自动附赠的两个端口

`Component` 会自动给每个模块加 `clk` 和 `reset`。这个电路是纯组合逻辑，不用时钟，所以生成时被优化掉了——你在 Verilog 里看不到它们。

**什么时候会看到**：等 Lab12 讲 `Reg`（寄存器）时，`clk` 会出现在端口里。

## 第 2 步：看生成的 Verilog

**这一步做什么**：把第 1 步生成的 `PassThrough.v` 读一遍，逐行对上 Scala 的写法。

**为什么要做这个**：生成出来不看，等于没学。得知道 `in` / `out` / `:=` 各自变成了哪一行 Verilog，以后出了错才有得查。

```
D:\DevTools\sbt\sbt.cmd "runMain lab09.Step1"
```

输出：

```text
[Done] at 0.737
Lab09 Step1: 生成 output/rtl/Lab09/Step1/PassThrough.v
```

打开这个文件：

```verilog
module PassThrough (
  input  wire          a,
  output wire          y
);


  assign y = a;

endmodule
```

### 三行对照

| Scala | Verilog |
|---|---|
| `in(Bool())` + `val a` | `input wire a` |
| `out(Bool())` + `val y` | `output wire y` |
| `y := a` | `assign y = a;` |

**注意 `assign` 的意思**：不是「执行一次赋值」，而是「**y 永远等于 a**」。a 变，y 立刻跟着变。

### 为什么 `a` 后面有逗号，`y` 后面没有

```verilog
input  wire  a,
output wire  y      ← 没有逗号
```

Verilog 不允许最后一个端口带逗号。这个细节在生成多端口模块时很重要——等 Lab11 用 `Vec` 批量生成端口时会再遇到。

## 第 3 步：一个输入驱动两个输出

**这一步做什么**：一个输入，两个输出——`y` 原样输出 `a`，`z` 输出 `a` 的取反。

**为什么要做这个**：验证两件事：一根输入线可以同时喂给多个地方（不消耗资源）；`!` 作用在 `Bool` 上会生成一个非门。

```scala
class Inverter extends Component {
  val a = in(Bool())
  val y = out(Bool())
  val z = out(Bool())

  y := a
  z := !a
}
```

生成：

```verilog
module Inverter (
  input  wire          a,
  output wire          y,
  output wire          z
);

  assign y = a;
  assign z = (! a);

endmodule
```

### 两个新东西

**一、一个输入可以驱动多个输出**

`a` 被用了两次（一次给 `y`，一次给 `z`）。这在硬件里是完全正常的——一根线可以接到多个地方。

**二、`!a` 是取反**

`!` 是 Scala 的「非」运算符。作用在 `Bool` 上，生成 Verilog 的 `!`。

**Bool 上常用的运算符**：

| 写法 | 含义 | 生成的 Verilog |
|---|---|---|
| `a & b` | 与 | `a && b` |
| `!a` | 非 | `!a` |
| `a ^ b` | 异或 | `a ^ b` |
| `~(a ^ b)` | 同或 | `(! (a ^ b))` |
| `a === b` | 同或（另一种写法） | `a == b` |

**「或」单独说**：Scala 里 `a | b` 和 `a || b` **两种写法都行**，生成的 Verilog 完全一样。

**为什么单独拎出来**：竖线在 Markdown 表格里是列分隔符，塞进表格会把列撑破。所以这里不用表格。

**实测四种组合**（全是 `Bool`）：

- `a & b`   →  `assign y = (a && b);`
- `a && b`  →  `assign y = (a && b);`
- `a | b`   →  `assign y = (a || b);`
- `a || b`  →  `assign y = (a || b);`

**对 1 位的 `Bool`，单个符号和两个符号没有区别**——位宽只有 1，按位运算和逻辑运算结果相同，SpinalHDL 统一翻译成逻辑运算（`&&` / `||`）。

#### 但这个等价只对 `Bool` 成立

Lab10 会用到 8 位的 `UInt`，那时情况就不一样了：

- `a & b`（8 位）→ `assign y = (a & b);` —— **单个 `&`，按位与，8 个位分别与**
- `a && b`（8 位）→ **直接编译报错**：

```text
value && is not a member of spinal.core.UInt
did you mean &?
```

**`UInt` 上根本没有 `&&` 这个方法**。

**所以规则是**：

| 类型 | 单个符号 | 两个符号 |
|---|---|---|
| `Bool`（1 位） | 能用 | 能用，结果一样 |
| `UInt`（多位） | 能用（按位） | **不存在** |

**记法**：`Bool` 上随便写，`UInt` 上只能用单个符号。

## 作业

三道题，前两道改电路，第三道读生成的文件。

| 题 | 你做出的东西 | 练什么 |
|---|---|---|
| 1 | `AndGate` | 两个输入怎么组合 |
| 2 | `Majority` | 多个条件怎么拼 |
| 3 | 两行 Verilog | 真的打开生成的文件看 |

### 作业一 · 两个输入做与运算

**任务**：写一个模块，两个输入 `a`、`b`，输出 `y`，当且仅当 `a` 和 `b` 都是真时 `y` 为真。

```scala
class AndGate extends Component {
  val a = in(Bool())
  val b = in(Bool())
  val y = out(Bool())

  y := ???
}
```

**提示**：就是上一节表格里的第一行。

**怎么检查**：生成 Verilog，看 `assign y = ...` 那行是不是 `&&`。

### 作业二 · 三输入多数表决

**任务**：三个输入 `a`、`b`、`c`，输出 `y`。当**至少两个**输入为真时，`y` 为真。

| a | b | c | y |
|---|---|---|---|
| 0 | 0 | 0 | 0 |
| 1 | 0 | 0 | 0 |
| 1 | 1 | 0 | **1** |
| 1 | 1 | 1 | **1** |
| 0 | 1 | 1 | **1** |

```scala
class Majority extends Component {
  val a = in(Bool())
  val b = in(Bool())
  val c = in(Bool())
  val y = out(Bool())

  y := ???
}
```

**思路**：三种「至少两个为真」的情况——`a 和 b`、`a 和 c`、`b 和 c`。任意一种成立就行。

**怎么做**：把三种情况各自用 `&` 连起来，再用 `|` 把它们连起来。

**生成后检查**：`Majority.v` 里应该出现三个 `&&` 和两个 `||`。

### 作业三 · 从生成的 Verilog 里找两行

**任务**：

1. 跑一次 `Step3` 生成 `Inverter.v`
2. 打开这个文件
3. 把两行抄下来

```scala
val assignY: String = ???   // 抄 assign y 那一行
val assignZ: String = ???   // 抄 assign z 那一行
```

**为什么做这个**：生成成功不等于你看了。抄一遍才知道 Verilog 实际长什么样。

## 学完自问

1. `class PassThrough extends Component` 和 Verilog 的 `module PassThrough` 是什么关系？
2. `Bool()` 和 `in(Bool())` 差在哪？哪个有方向？
3. `y := a` 里的 `:=` 为什么不能用 `=`？
4. 生成的 Verilog 里没有 `clk`，为什么？
5. `!a` 生成的 Verilog 是什么样？
