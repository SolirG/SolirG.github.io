# Lab12 · 做选择

前两课的电路都是「输入进去，固定公式算出来」。这一课让电路**根据条件选不同的结果**。

## 这节课要学会什么

- 为什么硬件里不能直接用 `if`
- `when` / `elsewhen` / `otherwise` 怎么写
- `===` 和 `==` 有什么区别
- 少写 `otherwise` 会出什么事

## 怎么跑

代码文件：`src/main/scala/lab12/Lab12.scala`

| 对象 | 生成什么 |
|---|---|
| `Step1` | `Mux2.v` —— 二选一 |
| `Step2` | `Mux3.v` —— 三选一 |
| `Step3` | 把两个 Verilog 的关键行打印出来 |
| `Step4` | 注释状态，取消后能看到报错 |

```
D:\DevTools\sbt\sbt.cmd "runMain lab12.Step1"
```

## 第 1 步：二选一

**这一步做什么**：造一个二选一的选择器——`sel` 为真时输出 `a`，为假时输出 `b`。

**为什么要做这个**：硬件里没有 `if`（那是软件的控制流），所有「按条件选一个」都得做成电路。这一步是最小的选择器。

先想一件事：**Scala 的 `if` 和硬件的选择器不是一回事**。

```scala
val y = if (sel) a else b
```

这行在 Scala 里执行时，`sel` 已经是一个确定的值（`true` 或 `false`），`if` 决定的是「走哪条分支」。**这是编译期或运行时的控制流。**

硬件里没有「控制流」——所有门电路同时存在，`sel` 是一根**会变的线**。所以要用另一个词来描述「按 sel 的值选一个」这件事：

```scala
class Mux2 extends Component {
  val sel = in(Bool())
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val y = out(UInt(8 bits))

  when(sel) {        // when：sel 为真时执行花括号里的连接
    y := a
  } otherwise {      // otherwise：否则
    y := b
  }
}
```

**`when` 不是一个「如果」，是一个「选择器」**：`sel` 为真时输出 `a`，否则输出 `b`。

### 生成的 Verilog 和你想的可能不一样

```verilog
module Mux2 (
  input  wire          sel,
  input  wire [7:0]    a,
  input  wire [7:0]    b,
  output reg  [7:0]    y        ← 注意是 reg
);

  always @(*) begin
    if(sel) begin
      y = a;
    end else begin
      y = b;
    end
  end

endmodule
```

两个变化：

**一、`y` 从 `wire` 变成了 `reg`**

- `wire` 是「一根线」，只能用 `assign` 连
- `reg` 是「一个可以由过程块赋值的变量」

`when` 生成的是过程块（`always`），所以左边必须声明成 `reg`。

**二、多了 `always @(*)`**

`@(*)` 的意思是「任何输入变了都重新算一遍」。这正好对应组合逻辑的行为。

**前面两课的加法、乘法生成的是 `assign`**，因为这俩是纯表达式。`when` 是过程式的写法，所以走 `always`。

## 第 2 步：三选一

**这一步做什么**：把二选一扩展成三选一——`sel` 是 2 位，按它的值从 `a`/`b`/`c` 三个输入里挑一个输出。

**为什么要做这个**：真实电路经常要处理多种情况，`elsewhen` 就是串接多个条件的写法。这一步还能看到 `===` 这个新符号。

三种情况用 `elsewhen` 串：

```scala
class Mux3 extends Component {
  val sel = in(UInt(2 bits))
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val c = in(UInt(8 bits))
  val y = out(UInt(8 bits))

  when(sel === 0) {
    y := a
  } elsewhen(sel === 1) {
    y := b
  } otherwise {
    y := c
  }
}
```

### `===` 不是 `==`

```scala
sel === 0      // ✅ 硬件相等
sel == 0       // ❌ 这是 Scala 的引用比较
```

**`==` 在 Scala 里比较的是「两个对象是不是同一个」**。`sel` 是一个硬件信号对象，`0` 是一个整数，用 `==` 永远返回 `false`，而且编译器不会拦你——**这是很隐蔽的 bug**。

`===` 才是「生成一个比较电路」。

**什么时候用哪个**：

| 场景 | 写法 |
|---|---|
| 比较硬件信号的值 | `===` |
| 比较 Scala 的普通值（比如配置参数） | `==` |

### 生成的 Verilog

```verilog
module Mux3 (
  input  wire [1:0]    sel,
  input  wire [7:0]    a,
  input  wire [7:0]    b,
  input  wire [7:0]    c,
  output reg  [7:0]    y
);

  wire                when_Lab12_l41;
  wire                when_Lab12_l43;

  assign when_Lab12_l41 = (sel == 2'b00);
  always @(*) begin
    if(when_Lab12_l41) begin
      y = a;
    end else begin
      if(when_Lab12_l43) begin
        y = b;
      end else begin
        y = c;
      end
    end
  end

  assign when_Lab12_l43 = (sel == 2'b01);

endmodule
```

### 三个细节

**一、`when_Lab12_l41` 是什么**

这是 SpinalHDL **自动生成**的中间信号，名字里的 `l41` 表示「源码第 41 行」。

你写 `sel === 0`，它先算出这个比较结果存到一个线上，再用这条线做 `if` 的条件。

**不是 bug**，是它帮你把条件拆出来了。

**二、`sel === 0` 变成了 `sel == 2'b00`**

`2'b00` 是 Verilog 的字面量写法：2 位二进制，值是 00。因为 `sel` 是 2 位，所以比较的对象也补成 2 位。

**三、`if/else` 是嵌套的**

三个分支被翻译成了「if (...) {...} else { if (...) {...} else {...} }」，而不是平铺的 `else if`。**逻辑一样**，只是生成器的写法。

## 第 3 步：把两个放一起看

**这一步做什么**：把前两步生成的 Verilog 关键行打印出来，对照着看。

**为什么要做这个**：`when` 生成的**不是** `assign`，而是 `always` 块；输出端口也从 `wire` 变成了 `reg`。这一步让你亲眼确认这两件事。

```
D:\DevTools\sbt\sbt.cmd "runMain lab12.Step3"
```

输出：

```text
===== output/rtl/Lab12/Step1/Mux2.v =====
  output reg  [7:0]    y
  always @(*) begin
    if(sel) begin
    end else begin

===== output/rtl/Lab12/Step2/Mux3.v =====
  output reg  [7:0]    y
  always @(*) begin
    if(when_Lab12_l41) begin
    end else begin
      if(when_Lab12_l43) begin
      end else begin
```

**两个模块的 `y` 都是 `reg`，都用 `always @(*)`**——这跟前面两课的 `assign` 完全不同。

## 第 4 步：少写 `otherwise` 会出什么事

**这一步做什么**：故意删掉 `otherwise`，看看 SpinalHDL 怎么处理。

**为什么要做这个**：条件没覆盖全，硬件会「记住上一次的值」——这叫锁存器（latch），是时序 bug 的常见来源。SpinalHDL 有专门的检查阶段会直接拦下来。

代码文件里 `Step4` 是注释掉的。取消注释再跑，会看到：

```text
Error detected in phase PhaseCheck_noLatchNoOverride
```

### 为什么

```scala
when(sel) {
  y := a
}
// 没有 otherwise
```

`sel` 为假时，`y` **没有任何赋值**。硬件会怎么办？

答案是：**记住上一次的值**。这就形成了一个**锁存器（latch）**——一种「电平敏感」的存储元件。

### 为什么 SpinalHDL 直接拒绝

锁存器是数字设计里最常见的 bug 来源之一：

- 它不在时钟控制下，时序分析很难做
- 综合工具对它的处理各厂商不一致
- 上板后行为可能和仿真不同

**SpinalHDL 有一个专门的检查阶段 `PhaseCheck_noLatchNoOverride`**，发现「有条件没覆盖」就直接报错，不让你生成。

### 正确做法

**所有条件分支都必须覆盖完整**：

```scala
when(sel) {
  y := a
} otherwise {
  y := b        // 必须补上
}
```

或者给个默认值打底：

```scala
y := b          // 先无条件赋值
when(sel) {
  y := a        // 条件成立时覆盖
}
```

**第二种写法很常用**：先给默认值，再在特定条件下改。这样任何分支下 `y` 都有确定值，不会生成锁存器。

## 作业

三道题，从「多一个分支」到「用选择器做运算」。

| 题 | 你做出的东西 | 练什么 |
|---|---|---|
| 1 | `Mux4` | `elsewhen` 能不能串多个 |
| 2 | `Max8` | 用 `when` 做比较和选择 |
| 3 | 一行 Verilog | 认出 `always` 块 |

### 作业一 · 四选一

**任务**：`sel` 是 2 位，能表示 0~3 四种情况。根据 `sel` 的值，从 `a`、`b`、`c`、`d` 里选一个输出。

```scala
class Mux4 extends Component {
  val sel = in(UInt(2 bits))
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val c = in(UInt(8 bits))
  val d = in(UInt(8 bits))
  val y = out(UInt(8 bits))

  when(sel === 0) {
    y := ???
  } elsewhen(sel === ???) {
    y := ???
  }
  // ... 还需要几个分支？
}
```

**要回答的问题**：2 位能表示几种情况？`elsewhen` 需要写几次？`otherwise` 覆盖的是哪种情况？

**生成后检查**：`Mux4.v` 里应该有 **3 个 `if`**（一个是 `otherwise` 对应的最外层 else）。

### 作业二 · 取两个数里较大的

**任务**：输入 `a`、`b`，输出较大的那个。相等时任选一个。

```scala
class Max8 extends Component {
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val y = out(UInt(8 bits))

  when(???) {
    y := ???
  } otherwise {
    y := ???
  }
}
```

**提示**：`UInt` 支持 `>`、`<`、`>=`、`<=` 这些比较，和 Scala 一样。

**生成后检查**：`Max8.v` 里应该出现一行 `assign when_xxx = (...)`，那是比较结果。

**一个意外**：你可能发现 `a > b` 被翻译成了 `b < a`。这是 SpinalHDL 的翻译习惯，逻辑完全一样。

### 作业三 · 认出 `always` 块

**任务**：跑完 `Step1`，打开 `Mux2.v`，回答三个问题：

```scala
val alwaysLine: String = ???   // 抄含 always 的那一行
val portLine:   String = ???   // 抄 output y 那一行（注意 wire 还是 reg）
```

**要回答的问题**：

1. `y` 声明成 `reg` 还是 `wire`？
2. 为什么是 `always @(*)` 而不是 `always @(posedge clk)`？
3. `@(*)` 里的 `*` 指什么？

## 学完自问

1. 硬件里为什么不能直接用 `if`？
2. `when` 生成的 Verilog 用了 `assign` 还是 `always`？
3. `sel === 0` 和 `sel == 0` 有什么区别？
4. 少写 `otherwise` 会生成什么？SpinalHDL 为什么不让？
5. 想让「任何情况下 y 都有值」，除了补 `otherwise` 还能怎么写？
