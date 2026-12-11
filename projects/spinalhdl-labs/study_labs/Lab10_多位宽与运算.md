# Lab10 · 多位宽与运算

上一课的 `Bool` 只能表示真和假。要存数字，得用多位宽。

这一课解决一个问题：**多位宽的数做运算，结果到底几位。**

## 这节课要学会什么

- `UInt(8 bits)` 能表示多大的范围
- 加、减、乘的结果各是几位
- 为什么硬件里的加法会丢进位
- `resize` 怎么扩宽、怎么截断

## 怎么跑

代码文件：`src/main/scala/lab10/Lab10.scala`

| 对象 | 生成什么 |
|---|---|
| `Step1` | `Add8.v` —— 8 位加法 |
| `Step2` | `Add8Carry.v` —— 9 位加法 |
| `Step3` | `Mul8.v` —— 8×8 乘法 |
| `Step4` | 把上面三个的端口和赋值一起打印 |

```
D:\DevTools\sbt\sbt.cmd "runMain lab10.Step1"
```

`Step4` 要等前三步跑完，它会读那三个 `.v` 文件。

## 第 1 步：8 位加法

**这一步做什么**：两个 8 位输入相加，输出也声明成 8 位，看会发生什么。

**为什么要做这个**：先撞一次墙——`200 + 100 = 300`，8 位装不下。SpinalHDL 的加法**不会自动扩宽**，第 9 位的进位直接被丢掉。这是整节课要解决的核心问题。

`UInt(8 bits)` 是 8 位无符号数，能表示 **0 到 255**。

问题来了：`200 + 100 = 300`，300 装不进 8 位。

```scala
class Add8 extends Component {
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val s = out(UInt(8 bits))

  s := a + b
}
```

生成的 Verilog：

```verilog
module Add8 (
  input  wire [7:0]    a,
  input  wire [7:0]    b,
  output wire [7:0]    s
);

  assign s = (a + b);

endmodule
```

### 关键：`a + b` 还是 8 位

SpinalHDL 的 `+` **不自动扩宽**。两个 8 位数相加，结果仍然是 8 位——**第 9 位的进位被直接丢掉**。

`200 + 100` 在这块电路里算出来是 `300 - 256 = 44`。

**这不是 bug，是设计选择**：硬件位宽必须精确可控，自动扩宽会让每个加法器都多一根线。要不要进位，由你决定。

### 如果声明成 9 位会怎样

```scala
val s = out(UInt(9 bits))
s := a + b          // ❌
```

编译不过：

```text
WIDTH MISMATCH (9 bits <- 8 bits) on (toplevel/s : out UInt[9 bits]) := (UInt + UInt)[8 bits]
```

**说的是**：左边要 9 位，右边只给你 8 位。

## 第 2 步：扩到 9 位，把进位保住

**这一步做什么**：把两个操作数都扩到 9 位再相加，输出改成 9 位。

**为什么要做这个**：解决第 1 步的溢出。顺便看清 `resize` 在 Verilog 里到底生成了什么——高位补 0。

要保住进位，得先让两个操作数变成 9 位，再相加：

```scala
class Add8Carry extends Component {
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val s = out(UInt(9 bits))

  s := a.resize(9) + b.resize(9)
}
```

生成的 Verilog：

```verilog
module Add8Carry (
  input  wire [7:0]    a,
  input  wire [7:0]    b,
  output wire [8:0]    s
);

  assign _zz_s = {1'd0, a};
  assign _zz_s_1 = {1'd0, b};
  assign s = (_zz_s + _zz_s_1);

endmodule
```

### `resize(9)` 变成了 `{1'd0, a}`

```verilog
assign _zz_s = {1'd0, a};
```

`{1'd0, a}` 是 Verilog 的**拼接**语法：把一个 1 位的 0 拼在 `a` 前面，凑成 9 位。

**这就是「扩宽」在硬件里的样子**：高位补 0。

`resize` 有两个方向：

| 写法 | 效果 | 举例 |
|---|---|---|
| `a.resize(9)` | **扩宽**，高位补 0 | 8 位 → 9 位 |
| `a.resize(4)` | **截断**，只留低 4 位 | 8 位 → 4 位 |

**截断会把高位扔掉**，用之前要清楚会丢什么。

## 第 3 步：乘法自动扩宽

**这一步做什么**：做 8×8 乘法，输出声明成 16 位。

**为什么要做这个**：乘法和加法的位宽规则**不一样**——乘法自动扩宽，加法不扩。搞清这个差异，以后写运算电路才不会算错位宽。

乘法不一样——它**会自动扩宽**：

```scala
class Mul8 extends Component {
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val p = out(UInt(16 bits))

  p := a * b
}
```

生成的：

```verilog
module Mul8 (
  input  wire [7:0]    a,
  input  wire [7:0]    b,
  output wire [15:0]   p
);

  assign p = (a * b);

endmodule
```

**为什么乘法扩、加法不扩**：

- 8×8 的结果**必然**是 16 位（最大 `255 × 255 = 65025`），不扩就没意义
- 8+8 的结果**可能是** 8 位也可能是 9 位，取决于你要不要进位——所以交给你决定

### 三种运算的位宽规则

| 运算 | 输入 | 结果位宽 | 进位 |
|---|---|---|---|
| `a + b` | 8 + 8 | **8** | 丢弃 |
| `a - b` | 8 - 8 | **8** | 借位丢弃 |
| `a * b` | 8 × 8 | **16** | 自动扩宽 |

**口诀**：加减保持，乘法扩宽。

## 第 4 步：三个结果放一起看

**这一步做什么**：把前三个模块的端口和赋值语句一起打印出来，三条位宽规则并排对照。

**为什么要做这个**：加法 8 位、扩宽后 9 位、乘法 16 位——三个数字放在一起对比，规则才记得住。

```
D:\DevTools\sbt\sbt.cmd "runMain lab10.Step4"
```

输出：

```text
===== output/rtl/Lab10/Step1/Add8.v =====
  output wire [7:0]    s
  assign s = (a + b);

===== output/rtl/Lab10/Step2/Add8Carry.v =====
  output wire [8:0]    s
  assign _zz_s = {1'd0, a};
  assign _zz_s_1 = {1'd0, b};
  assign s = (_zz_s + _zz_s_1);

===== output/rtl/Lab10/Step3/Mul8.v =====
  output wire [15:0]   p
  assign p = (a * b);
```

三行对比，位宽规则一目了然。

## 作业

三道题，从改位宽到自己判断该不该扩。

| 题 | 你做出的东西 | 练什么 |
|---|---|---|
| 1 | `Add4` | 换位宽后规则还成立吗 |
| 2 | `Mac17` | **自己判断哪里要扩** |
| 3 | 一行 Verilog | 认出扩宽的样子 |

### 作业一 · 4 位加法器

**任务**：两个 4 位输入，一个输出。**输出声明成几位，由你决定**，但要能说清理由。

```scala
class Add4 extends Component {
  val a = in(UInt(4 bits))
  val b = in(UInt(4 bits))
  val s = out(UInt(??? bits))

  s := ???
}
```

**要回答的问题**：

1. 4 位无符号数最大是多少？
2. 两个最大数相加是多少？
3. 要保住进位，输出至少几位？

**验证**：生成 `Add4.v`，看 `output wire [?:0] s` 和 `assign` 那行跟你预期是否一致。

### 作业二 · 保住进位的乘加

**任务**：算 `a × b + c`，**结果要装得下所有可能的进位**。

```scala
class Mac17 extends Component {
  val a = in(UInt(8 bits))
  val b = in(UInt(8 bits))
  val c = in(UInt(16 bits))
  val p = out(UInt(17 bits))

  p := ???
}
```

**先说清楚为什么是 17 位**：

- `a × b` 最大 `255 × 255 = 65025`（16 位）
- 加上 `c` 最大 `65535`，总和最大 `130560`
- `2^17 = 131072`，所以要 17 位

**如果你直接写**：

```scala
p := a * b + c
```

**会报 `WIDTH MISMATCH`**——因为 `a * b + c` 算出来是 16 位，`p` 要 17 位。

**提示**：两个操作数都要先扩到 17 位，再相加。`a * b` 的结果也要扩。

**生成后检查**：`Mac17.v` 里应该出现**两处** `{1'd0, ...}`（两次扩宽）。

### 作业三 · 认出一行扩宽

**任务**：跑完 `Step2` 后打开 `Add8Carry.v`，把扩宽那行抄下来。

```scala
val resizeLine: String = ???   // 抄含 {1'd0 的那一行
```

**要回答的问题**：`{1'd0, a}` 里的 `1'd0` 是什么？为什么不写成 `0`？

（提示：Verilog 的拼接要求每一段都写清位宽。）

## 学完自问

1. `UInt(8 bits)` 能表示的最大值是多少？
2. `a + b`（都是 8 位）结果是几位？第 9 位去哪了？
3. `a * b`（都是 8 位）结果是几位？为什么和加法不一样？
4. `resize(9)` 在 Verilog 里变成了什么？
5. `resize(4)` 作用在 8 位信号上，会发生什么？
