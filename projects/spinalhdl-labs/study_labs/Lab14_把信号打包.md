# Lab14 · 把信号打包

前面每课只有两三个端口，一根根写还行。真实的硬件模块动辄十几个端口，一个一个声明会失控。

这一课学两个打包工具：**Bundle**（一组不同的信号）和 **Vec**（一组相同的信号）。

## 这节课要学会什么

- `Bundle` 怎么定义、怎么当端口用
- Bundle 在 Verilog 里变成什么样
- `Vec` 怎么定义、怎么按索引取
- 为什么 `reduce` 会生成一棵加法树

## 怎么跑

代码文件：`src/main/scala/lab14/Lab14.scala`

| 对象 | 生成什么 |
|---|---|
| `Step1` | `BundleDemo.v` —— 用 Bundle 做端口 |
| `Step2` | `VecPort.v` —— Vec 加索引 |
| `Step3` | `VecSum.v` —— Vec 求和 |
| `Step4` | 三个文件的关键行一起打印 |

```
D:\DevTools\sbt\sbt.cmd "runMain lab14.Step1"
```

## 第 1 步：把一组信号绑在一起

**这一步做什么**：把三个总是一起出现的信号（`data` / `valid` / `ready`）打成一个 `Bundle`，然后用一行 `o := i` 整组连接。

**为什么要做这个**：端口一多，一根根声明容易接错（比如把 `i_data` 接到 `o_valid` 上）。Bundle 让「一组信号」变成一个整体，连接时按**字段名**对齐，接不错。

先看问题。一个带握手的数据通道，三个信号总是一起出现：

```scala
val i_data  = in(UInt(8 bits))
val i_valid = in(Bool())
val i_ready = in(Bool())
```

**它们本来是一件事**（「送一个 8 位数据，附一个有效标志和就绪标志」），但代码里是三行互不相关的声明。端口一多，很容易把 `i_data` 接到 `o_valid` 上去。

Bundle 把它们打成一个包：

```scala
case class PortBundle(width: Int) extends Bundle {    // Bundle：一组信号的模板
  val data  = UInt(width bits)
  val valid = Bool()
  val ready = Bool()
}
```

用的时候：

```scala
class BundleDemo extends Component {
  val i = in(PortBundle(8))
  val o = out(PortBundle(8))

  o := i          // 一行搞定三个字段的对接（下面看它生成了什么）
}
```

**`o := i` 一行，三个字段全部接好**，不会错位。

### 生成的 Verilog：Bundle 被摊平了

```verilog
module BundleDemo (
  input  wire [7:0]    i_data,
  input  wire          i_valid,
  input  wire          i_ready,
  output wire [7:0]    o_data,
  output wire          o_valid,
  output wire          o_ready
);

  assign o_data  = i_data;
  assign o_valid = i_valid;
  assign o_ready = i_ready;

endmodule
```

**Verilog 里没有「Bundle」这个东西**。SpinalHDL 把每个字段拆成独立端口，用 `_` 把 Bundle 名字和字段名连起来：`i` + `data` → `i_data`。

**这样接线的顺序就不会错了**：`o := i` 是按字段名对上的，不是按位置。

### 三个要点

**一、`case class ... extends Bundle`**

- `case class` 让你能带参数（`width`）
- `extends Bundle` 告诉 SpinalHDL「这是一组信号」

**二、`in(...)` / `out(...)` 决定整组的方向**

```scala
val i = in(PortBundle(8))     // 三个字段全是输入
val o = out(PortBundle(8))    // 三个字段全是输出
```

**Bundle 内部的字段不单独声明方向**，整组一起定。

**三、字段的位宽由参数决定**

```scala
PortBundle(8)      // data 是 [7:0]
PortBundle(16)     // data 是 [15:0]
```

**这就是参数化**：同一个 Bundle 定义，换个参数就是另一个宽度的模块。

## 第 2 步：一组同类型的信号

**这一步做什么**：用 `Vec` 声明一组**同类型**的信号（4 个 8 位输入），并按下标取出其中一个。

**为什么要做这个**：PE 阵列里有多路完全相同的数据口，一个个声明会失控。`Vec` 让「一组」变成一个可索引的整体，`din(2)` 就取第 3 路。

Bundle 打包的是**不同**的信号。如果是一组**相同**的信号（比如 4 个数据口），用 `Vec`：

```scala
class VecPort extends Component {
  val din  = in(Vec(UInt(8 bits), 4))
  val dout = out(UInt(8 bits))

  dout := din(2)
}
```

`Vec(UInt(8 bits), 4)` 读作「4 个 8 位无符号数」。

取其中一个用 `din(2)`——**下标从 0 开始，所以这是第 3 个**。

### 生成的 Verilog

```verilog
module VecPort (
  input  wire [7:0]    din_0,
  input  wire [7:0]    din_1,
  input  wire [7:0]    din_2,
  input  wire [7:0]    din_3,
  output wire [7:0]    dout
);

  assign dout = din_2;

endmodule
```

**Vec 也被摊平**：`din_0` 到 `din_3`，用 `_` 加下标。

**注意**：只有 `din_2` 被用到了，但 `din_0`、`din_1`、`din_3` **仍然在端口里**——因为 `Vec` 整体被声明成了端口，SpinalHDL 不会因为「没用」就删掉端口。

### Vec 和 Bundle 的区别

| | Bundle | Vec |
|---|---|---|
| 装什么 | **不同**类型的信号 | **相同**类型的信号 |
| 怎么取 | `i.data`（按名字） | `din(2)`（按下标） |
| 生成的名字 | `i_data` | `din_2` |
| 适合 | 一个接口（data/valid/ready） | 一组同类通道（4 个乘法器输入） |

## 第 3 步：把一组数加起来

**这一步做什么**：把 `Vec` 里的 4 个数求和，然后看生成的电路长什么样。

**为什么要做这个**：`reduce(_ + _)` 生成的是**加法树**，不是从左到右的链。4 个数用链要 3 层延迟，用树只要 2 层；数量越多差距越大。这就是 SPADA 里 `FlexibleReductionTree` 干的活。

```scala
class VecSum extends Component {
  val din = in(Vec(UInt(8 bits), 4))
  val sum = out(UInt(10 bits))

  sum := din.map(_.resize(10)).reduce(_ + _)
}
```

### 先看位宽

4 个 8 位数相加，最大是 `255 × 4 = 1020`，需要 **10 位**（`2^10 = 1024`）。

Lab10 讲过：**加法不自动扩宽**。直接写 `din(0) + din(1) + ...` 结果还是 8 位，赋给 10 位就报 `WIDTH MISMATCH`。

所以要先 `map(_.resize(10))` 把每个元素都扩到 10 位。

### 再拆这一行

```scala
din.map(_.resize(10)).reduce(_ + _)
```

**`map(_.resize(10))`**：把 4 个元素都变成 10 位。

**`reduce(_ + _)`**：把 4 个元素两两相加，压成一个。

`reduce` 不加起始值，所以是 `a1 + a2 + a3 + a4`——**但它加的顺序不是从左到右**。

### 生成的 Verilog：一棵加法树

```verilog
module VecSum (
  input  wire [7:0]    din_0,
  input  wire [7:0]    din_1,
  input  wire [7:0]    din_2,
  input  wire [7:0]    din_3,
  output wire [9:0]    sum
);

  wire       [9:0]    _zz_sum;
  wire       [9:0]    _zz_sum_1;
  wire       [9:0]    _zz_sum_2;
  wire       [9:0]    _zz_sum_3;
  wire       [9:0]    _zz_sum_4;
  wire       [9:0]    _zz_sum_5;

  assign _zz_sum   = (_zz_sum_1 + _zz_sum_4);
  assign _zz_sum_1 = (_zz_sum_2 + _zz_sum_3);
  assign _zz_sum_2 = {2'd0, din_0};
  assign _zz_sum_3 = {2'd0, din_1};
  assign _zz_sum_4 = {2'd0, din_2};
  assign _zz_sum_5 = {2'd0, din_3};
  assign sum = (_zz_sum + _zz_sum_5);

endmodule
```

### 关键：这是一棵树，不是一条链

把赋值关系理出来：

```
sum = _zz_sum + _zz_sum_5
      │          │
      │          └── din_3
      └── _zz_sum_1 + _zz_sum_4
           │          │
           │          └── din_2
           └── din_0 + din_1
```

**结构是**：

```
   din_0  din_1        din_2  din_3
      └──┬──┘             └──┬──┘
        [+]                  [+]
         └────────┬───────────┘
                 [+]
                  │
                 sum
```

**两层**：先两两相加，再把两个结果相加。

### 为什么是树而不是链

如果写成链：

```
(((din_0 + din_1) + din_2) + din_3)
```

**第 3 次加法要等前两次都算完**，延迟是 3 级。

树形：

```
(din_0 + din_1) 和 (din_2 + din_3) 可以同时算
```

**延迟只有 2 级**。

**元素越多，差距越大**：8 个数用链要 7 级，用树只要 3 级。

**这就是「加法树」在硬件里的价值**：用更多面积换更短的关键路径。

### SPADA 里的加法树

`fuxian` 的 `mpe/FlexibleReductionTree.scala` 就是干这个的——把一批乘积加起来。你在这一课写的 `reduce(_ + _)`，就是它最小的版本。

## 第 4 步：三个放一起看

**这一步做什么**：把前三个模块的端口和赋值语句一起打印出来。

**为什么要做这个**：Bundle 和 Vec 在 Verilog 里**都会消失**，只剩 `i_data`、`din_0` 这种拼出来的名字。这一步让你确认它们到底变成了什么，以及加法树的层级结构。

```
D:\DevTools\sbt\sbt.cmd "runMain lab14.Step4"
```

输出：

```text
===== Step1/BundleDemo.v =====
  input  wire [7:0]    i_data,
  input  wire          i_valid,
  output wire [7:0]    o_data,
  output wire          o_valid
  assign o_data = i_data;
  assign o_valid = i_valid;

===== Step2/VecPort.v =====
  input  wire [7:0]    din_0,
  ...
  output wire [7:0]    dout
  assign dout = din_2;

===== Step3/VecSum.v =====
  ...
  assign _zz_sum   = (_zz_sum_1 + _zz_sum_4);
  assign _zz_sum_1 = (_zz_sum_2 + _zz_sum_3);
```

**三种打包，全是「摊平」**：Bundle 摊成 `i_data`，Vec 摊成 `din_0`，加法树摊成 `_zz_sum_1`。

## 作业

三道题，从加字段到搭更长的加法树。

| 题 | 你做出的东西 | 练什么 |
|---|---|---|
| 1 | `Handshake` | Bundle 加字段 |
| 2 | `Sum8` | 8 个数求和，位宽怎么定 |
| 3 | 一行 Verilog | 认出树的层级 |

### 作业一 · 给 Bundle 加一个字段

**任务**：把 `PortBundle` 扩展成三个字段，并做直通。

```scala
case class Handshake(width: Int) extends Bundle {
  val data  = UInt(width bits)
  val valid = Bool()
  val ready = ???      // 再要一个「就绪」信号
}

class PassHandshake extends Component {
  val i = in(Handshake(8))
  val o = out(Handshake(8))

  o := ???
}
```

**要回答的问题**：生成的 Verilog 里，三个端口分别叫什么名字？`ready` 是输入还是输出？

### 作业二 · 8 个 8 位数求和

**任务**：`Vec(UInt(8 bits), 8)`，求和输出。

```scala
class Sum8 extends Component {
  val din = in(Vec(UInt(8 bits), 8))
  val sum = out(UInt(??? bits))

  sum := ???
}
```

**要回答的问题**：

1. 8 个 255 相加最大是多少？
2. 需要几位才装得下？
3. 树有几层？（提示：8 → 4 → 2 → 1）

**生成后检查**：数一下 `assign` 行里有多少个 `+`。8 个数求和应该是 **7 个加法**。

### 作业三 · 认出树的层级

**任务**：跑完 `Step3`，打开 `VecSum.v`，抄两行。

```scala
val firstLevel: String = ???   // 抄含 _zz_sum_1 的那一行（最接近 din 的加法）
val topLevel:   String = ???   // 抄含 sum = 的那一行（最上层的加法）
```

**要回答的问题**：`_zz_sum_1` 是哪两个数相加？`sum` 是哪两个结果相加？

（提示：`_zz_sum_1` 对应 `din_0 + din_1`，`_zz_sum` 对应 `_zz_sum_1 + _zz_sum_4`。）

## 学完自问

1. Bundle 和 Vec 分别适合装什么？
2. Bundle 在 Verilog 里变成什么样？名字怎么拼的？
3. `o := i` 是按位置连接还是按名字？
4. 4 个 8 位数求和，为什么结果要 10 位？
5. `reduce(_ + _)` 生成的是链还是树？为什么？
