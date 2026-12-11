# Lab 05 · Seq / List / Map

前面几章已经用了不少"一串东西"，但没正经讲过。这一章补齐。

**每段代码都是完整的、能直接跑的。**

## 本章路线

五步一条链：**先学会处理一串数据 → 再学会把它拼成文本 → 然后认识另一种集合 → 最后给数据加上结构，走通「数据 → 文本」的转换。**

### 第 1 步：一串东西的基本操作

**解决什么**：手上有一串数据，要变换、筛选、拼接、求和。

**产出**：`map` / `filter` / `sum` / `reverse` / `++` 这些方法。

**关键**：这些操作**都返回新的，不改原来的**。

### 第 2 步：`mkString` 拼字符串

**解决什么**：把一串元素拼成一段文本，中间还要加分隔符。

**产出**：`mkString(", ")` 和 `mkString("(", ", ", ")")` 两种版本。

**为什么重要**：生成 Verilog 时，整个模块就是几十行文本拼起来，全靠它。

### 第 3 步：`Map` 键值表

**解决什么**：有些数据不是「一串」，而是「名字 → 值」的对应关系（比如配置项）。

**产出**：`Map("width" -> 8)` 的建法，以及三种取值方式。

**关键**：`getOrElse` 最常用——大部分时候你只想要「一个能用的值」，不想处理 Option。

### 第 4 步：用 `case class` 描述一条端口

**解决什么**：端口有三个属性（名字、方向、位宽），用三个平行数组容易错位。

**产出**：`case class Port(name, dir, width)`，把三个属性捆成一个对象。

**转折点**：从这一步开始，数据从「散装的字符串」变成「有结构的对象」。

### 第 5 步：造一个端口列表（落点）

**解决什么**：真实模块有很多端口，要按规则批量生成，而不是一个个手写。

**产出**：`ramPorts(depth, width)` 返回一串 `Port`。

**关键**：这一步**只造数据，不转文本**。转文本是 Lab 06 的事。

**为什么这么分**：数据和表现形式分开，将来换输出格式（加逗号、位宽对齐）才不用重写逻辑。

### 一句话总结

> **前三步学「怎么处理一串数据」，第四步给数据加上结构，第五步按规则批量造出结构化的数据。**

**如果只记一步，记第五步**——它第一次走通「配置 → 结构」这段路，Lab 06 接着把它变成文本。

## 怎么跑

文件：`src\main\scala\lab05\Lab05.scala`，五个步骤，对象叫 `Step1` 到 `Step5`。

```bash
cd /d "D:\Paper\Spada\Spada_hardware\Codex\Scala_study"
D:\DevTools\sbt\sbt.cmd "runMain lab05.Step1"
```

## 为什么需要"一串"

一个 val 只能装一个值：

```scala
val port1 = "clk"
val port2 = "rst_n"
val port3 = "din"
```

三个还行，三十个就没法看了。而且你想"把所有端口都打印一遍"，写不出循环，因为循环需要一个整体。

所以需要一种类型，能装任意多个同类型的东西，还能整体遍历、整体变换。这就是集合。

## 第一步：一串东西的基本操作

```scala
object Step1 extends App {
  val xs = Seq(1, 2, 3, 4, 5)

  println(xs.map(_ * 2))
  println(xs.filter(_ % 2 == 1))
  println(xs.length)
  println(xs.head)
  println(xs.tail)
  println(xs ++ Seq(6, 7))
  println(xs.sum)
}
```

输出：

```
List(2, 4, 6, 8, 10)
List(1, 3, 5)
5
1
List(2, 3, 4, 5)
List(1, 2, 3, 4, 5, 6, 7)
15
```

`Seq` 读作 sequence，意思是"有顺序的一串"。上面这行造了一串整数。

`map(_ * 2)` 是每个元素都乘 2，`_` 代表当前元素。`filter(_ % 2 == 1)` 是只留奇数。

另外五个方法一句话说清：

| 方法 | 作用 | 例子 |
|---|---|---|
| `length` | 有几个元素 | `Seq(1,2,3).length` → `3` |
| `head` | 第一个元素 | `Seq(1,2,3).head` → `1` |
| `tail` | 除第一个外的其余 | `Seq(1,2,3).tail` → `List(2, 3)` |
| `sum` | 全部加起来（只对数字有效） | `Seq(1,2,3).sum` → `6` |
| `++` | 两个序列首尾相接 | `Seq(1,2) ++ Seq(3)` → `List(1, 2, 3)` |

**注意**：`head` 和 `tail` 在空序列上会抛异常，所以只在确定非空时用。

这些操作**都返回新的，不改原来的**。

打印出来是 `List(...)` 不是 `Seq(...)`，因为底层实现是 List。`Seq` 是"有顺序的一串"这个概念，`List` 和 `Vector` 是两种具体实现，日常用起来差别很小，所以类型标注写 `Seq` 就行。

## 第二步：mkString 拼字符串

为什么单独给它一节？因为"把一串东西拼成一段文本"是这个项目后面最常做的事。

没有 mkString，你就得自己写循环：遍历每个元素，拼上去，还要判断"是不是最后一个"来决定加不加分隔符。这个判断最容易出错——多一个逗号或少一个逗号，生成的 Verilog 就是语法错误。

mkString 把这件事封装了：你只给分隔符，它保证只在元素**之间**插，最后不加。

```scala
object Step2 extends App {
  val ports = Seq("clk", "rst_n", "din")

  println(ports.mkString(", "))
  println(ports.mkString(" | "))
  println(ports.mkString("(", ", ", ")"))
  println(ports.mkString("\n"))
}
```

输出：

```
clk, rst_n, din
clk | rst_n | din
(clk, rst_n, din)
clk
rst_n
din
```

### 两种重载：一个参数 vs 三个参数

上面四行代码里，`mkString` 其实用了**两个不同的版本**：

| 写法 | 参数含义 | 结果 |
|---|---|---|
| `mkString(", ")` | 只有分隔符 | 元素之间插分隔符 |
| `mkString("(", ", ", ")")` | 开头、分隔符、结尾 | 开头 + 元素用分隔符连接 + 结尾 |

### 三个参数的版本，本质是外面包一层

```
"("  +  "clk, rst_n, din"  +  ")"
 ↑                            ↑
开头                          结尾
       ↑ 中间这段 = mkString(", ") 的结果
```

所以 `(clk, rst_n, din)` 是三步拼出来的：

1. 先用 `", "` 把三个元素连成 `clk, rst_n, din`
2. 前面加 `(`
3. 后面加 `)`

**三个参数的版本 = 一个参数的版本 + 开头 + 结尾。** 它做的事只是替你省掉 `"(" + ... + ")"` 这两次手写拼接。

### 什么时候用三个参数

需要「外面包一层」的场合：

| 想生成 | 写法 | 结果 |
|---|---|---|
| 圆括号列表 | `mkString("(", ", ", ")")` | `(a, b, c)` |
| 方括号列表 | `mkString("[", ", ", "]")` | `[a, b, c]` |
| JSON 数组 | `mkString("[", ", ", "]")` | 同上 |
| 函数调用 | `mkString("f(", ", ", ")")` | `f(a, b, c)` |

生成 Verilog 时，模块的端口列表就是「`module foo (` … `);`」这个形状，这套写法会直接用上。

### 为什么要有两个版本

只有一个参数时更短，而大部分拼接只需要分隔符（比如 `", "`、`"\n"`）。开头结尾用不上的场合，没必要写全。

Scala 能这么设计，是因为**分隔符永远必须有，开头结尾是可选的**——所以小的版本先定义，大的版本在它基础上加。

### 最有用的是 `"\n"` 版本

`\n` 是一个**转义字符**：反斜杠加 n 两个字符，合起来表示「换行」。写在字符串里，打印时就会另起一行。

常见的转义：

| 写法 | 含义 |
|---|---|
| `\n` | 换行 |
| `\t` | 制表符（一个 tab） |
| `\\` | 一个反斜杠本身 |
| `\"` | 一个双引号本身 |

拿换行符当分隔符，能把一串行拼成一整段文本：

```scala
println(ports.mkString("\n"))
```

生成 Verilog 时，整个模块就是几十行拼起来，全靠这一句。

## 第三步：Map 是键值表

```scala
object Step3 extends App {
  val params = Map("width" -> 8, "depth" -> 16, "name" -> "ram")

  println(params("width"))
  println(params.get("depth"))
  println(params.get("height"))
  println(params.getOrElse("height", -1))

  for ((k, v) <- params) {
    println(k + " = " + v)
  }
}
```

输出：

```
8
Some(16)
None
-1
width = 8
depth = 16
name = ram
```

### 先说 `->` 是什么

```scala
val params = Map("width" -> 8, "depth" -> 16, "name" -> "ram")
```

`"width" -> 8` 读作「width 对应 8」。但 `->` 不是 Map 专用语法，它只是个方法，**造出一个二元组**：

```scala
"width" -> 8        // 等价于 ("width", 8)
```

二元组就是「把两个值捆在一起」。`("width", 8)` 是一个 String 加一个 Int 捆成的对。

`Map(...)` 接收的就是一串这样的二元组，把它们变成「键 → 值」的对应表。

可以自己验证一下：

```scala
println("width" -> 8)     // (width,8)
```

### 三种取值方式

| 写法 | 键存在 | 键不存在 | 什么时候用 |
|---|---|---|---|
| `params("width")` | `8` | **抛异常** | 你确信键一定在 |
| `params.get("depth")` | `Some(16)` | `None` | 要把「可能没有」交给下游处理 |
| `params.getOrElse("height", -1)` | 那个值 | `-1` | 键可能不在，但你能给兜底值 |

前两种上面已经见过，重点说第三种：

```scala
params.getOrElse("height", -1)
```

读作：**去取 `"height"`，取到就用它，取不到就用 `-1`。**

两个参数各管一件事：

| 参数 | 含义 |
|---|---|
| 第一个 | 要查的键 |
| 第二个 | 查不到时返回什么 |

因为 `params` 里没有 `"height"`，所以输出 `-1`。

**这是三种里最常用的一种**——大多数时候你只想要「一个能用的值」，不想把 Option 再往下传。

### `Some` 和 `None` 是什么

`params.get("depth")` 返回 `Some(16)`，`params.get("height")` 返回 `None`。

`Some` / `None` 是 **Option** 的两种形态：「有值」和「没有」。Lab 07 会专门讲。

现在只需要记住：

| 情况 | 返回 |
|---|---|
| 查到了 | `Some(值)` |
| 没查到 | `None` |

而 `getOrElse` 做的事，就是把这两种情况**压平成一个普通值**。

### 遍历：把每一对拆开

```scala
for ((k, v) <- params) {
  println(k + " = " + v)
}
```

`params` 迭代出来的是一串二元组：`("width", 8)`、`("depth", 16)`……

`(k, v)` 是**解构**——形状对上，就能拆开：第一个给 `k`，第二个给 `v`。

所以循环体里能直接用 `k` 和 `v`，不用写 `pair._1`、`pair._2` 那种下标访问。

**「解构」这个词记住**，Lab 07 讲 `match` 时会大量用到同样的写法。

## 第四步：用 case class 描述一条端口

```scala
object Step4 extends App {
  case class Port(name: String, dir: String, width: Int)

  val ports = Seq(
    Port("clk", "input", 1),
    Port("din", "input", 8),
    Port("dout", "output", 8)
  )

  for (p <- ports) {
    println("  " + p.dir + " wire [" + (p.width - 1) + ":0] " + p.name)
  }
}
```

输出：

```
  input wire [0:0] clk
  input wire [7:0] din
  output wire [7:0] dout
```

前面几章端口都是纯字符串，因为简单。但真实端口有名字、方向、位宽三样，用字符串拼就容易错——你得记住第几段是什么。

用 case class 描述一条记录，字段有名字，读的时候写 `p.width`，不会记错顺序。

`clk` 那行的 `[0:0]` 有点丑，真实场景里宽度为 1 的端口不写位宽。这个留给作业改。

## 第五步：从集合到文本

```scala
object Step5 extends App {
  case class Port(name: String, dir: String, width: Int)

  val ports = Seq(
    Port("clk", "input", 1),
    Port("din", "input", 8)
  )

  val lines = for (p <- ports) yield "  " + p.dir + " wire " + p.name
  println(lines.mkString("\n"))
}
```

输出：

```
  input wire clk
  input wire din
```

`for ... yield` 生成每行文本，`mkString("\n")` 拼成一整段。

这是"集合转文本"的标准套路，后面会写很多遍。

**这个套路值得记住**：数据用 case class 描述，文本放到最后一步生成。中间所有逻辑都在操作结构化数据，不碰字符串，出错了也容易查。

## 作业

| 题 | 你产出的东西 | 后面在哪用 |
|---|---|---|
| 1 | 四种集合操作 | 练 map / filter / sum / reverse |
| 2 | 两种拼接形式 | `mkString` 是生成文本的主力 |
| 3 | 端口列表处理 | **这是 Lab 08 生成模块的前身** |
| 4 | 处理特殊宽度 | 位宽为 1 时不写 `[0:0]`，Lab 08 要用 |
| 5 | `ramPorts` | Lab 08 的 `genModule` 会用到这个结构 |

**作业四是这章最有价值的**：“特殊情况单独处理”这个思路，在生成硬件时到处都是——单比特信号、深度为 1、没有复位，全都是“常规情况 + 一个特例”。

文件末尾是注释状态的空壳，填空后取消注释，用 `runMain lab05.HW1` 跑。

### 作业一 · 四种集合操作

**这道题在练什么**：`map`、`filter`、`sum`、`reverse`。四个都是一行搞定，重点不是写出来，是分清哪个是“变换”、哪个是“筛选”。

**任务**：用 `Seq(3, 1, 4, 1, 5, 9, 2, 6)` 做四件事。

| 要做的事 | 期望结果 |
|---|---|
| 每个元素乘 3 | `List(9, 3, 12, 3, 15, 27, 6, 18)` |
| 只留偶数 | `List(4, 2, 6)` |
| 求和 | `31` |
| **反转**（顺序整个倒过来，不排序） | `List(6, 2, 9, 5, 1, 4, 1, 3)` |

**注意**：第二项是**在原序列上筛偶数**，不是先乘 3 再筛。四个操作各自独立，互不影响原序列。

**「反转」和「降序」是两件事**，别搞混：

| 操作 | 写法 | 结果 |
|---|---|---|
| 反转（倒过来） | `xs.reverse` | `List(6, 2, 9, 5, 1, 4, 1, 3)` |
| 升序 | `xs.sorted` | `List(1, 1, 2, 3, 4, 5, 6, 9)` |
| 降序 | `xs.sorted.reverse` | `List(9, 6, 5, 4, 3, 2, 1, 1)` |

题目要的是第一种：**直接 `reverse`，一步搞定，不涉及排序**。

如果你写出来是 `List(9, 6, 5, 4, 3, 2, 1, 1)`，说明你做了「排序再反转」，多了一步。

### 作业二 · 三种拼接形式

**这道题在练什么**：`mkString` 的三个参数（开头、分隔符、结尾）。

**任务**：用 `Seq("clk", "rst_n", "din")` 打印三种形式。

| 写法 | 期望输出 |
|---|---|
| `mkString(", ")` | `clk, rst_n, din` |
| `mkString(" \| ")` | `clk \| rst_n \| din` |
| `mkString("(", ", ", ")")` | `(clk, rst_n, din)` |

**观察重点**：第三种写了三个参数，分别对应什么？把第三个参数改成 `"]"` 试试，输出会变成什么？

### 作业三 · 处理一组端口

**这道题在练什么**：把 `map`、`filter`、`mkString` 用在真实数据上——这是生成模块的前身。

**准备**：

```scala
case class Port(name: String, dir: String, width: Int)

val ports = Seq(
  Port("clk",  "input",  1),
  Port("din",  "input",  8),
  Port("dout", "output", 8),
  Port("en",   "input",  1)
)
```

**任务**：做三件事。

**第一件**：遍历打印，格式是 `  dir wire [w-1:0] name`。

```
  input wire [0:0] clk
  input wire [7:0] din
  output wire [7:0] dout
  input wire [0:0] en
```

**第二件**：只打印 `dir` 是 `input` 的那些（用 `filter`）。应该是 clk、din、en 三行。

**第三件**：把所有名字用逗号连起来（用 `map` 取名字 + `mkString`）。

```
clk, din, dout, en
```

### 作业四 · 宽 1 的端口不写位宽

**这道题在练什么**：**“常规情况 + 一个特例”** 的处理方式。这是生成硬件时最常见的模式。

**任务**：在作业三基础上改，宽度为 1 时不写 `[0:0]`。

```
  input wire clk
  input wire [7:0] din
  output wire [7:0] dout
  input wire en
```

**提示**：先算出一个“位宽那一段”的字符串，宽 1 时给空串，其余给 `[w-1:0] `。这可以用一个 `if` 表达式做到，不需要在 `for` 里写复杂的判断。

**观察重点**：`clk` 那行的 `wire` 后面直接跟名字，中间只有一个空格——说明那一段真的变成了空串，而不是变成了 `[0:0]`。

### 作业五 · 造一个端口列表（只造数据，不转文本）

**这道题在练什么**：把「数据」和「文本」分开。这一题**只造数据**，转文本留到 Lab 06。

**任务**：写 `def ramPorts(depth: Int, width: Int): Seq[Port]`，返回一串 `Port` 对象。

注意返回类型是 `Seq[Port]`，**不是 `Seq[String]`**——这一步不要拼任何字符串。

`ramPorts(16, 8)` 应该返回 **7 个 Port**：

| 第几个 | name | dir | width | 说明 |
|---|---|---|---|---|
| 1 | `clk` | `input` | 1 | 时钟 |
| 2 | `addr_0` | `input` | 4 | 地址线第 0 根 |
| 3 | `addr_1` | `input` | 4 | 地址线第 1 根 |
| 4 | `addr_2` | `input` | 4 | 地址线第 2 根 |
| 5 | `addr_3` | `input` | 4 | 地址线第 3 根 |
| 6 | `din` | `input` | 8 | 数据输入 |
| 7 | `dout` | `output` | 8 | 数据输出 |

**为什么是 7 个**：1 根 clk + 4 根地址线 + 1 根 din + 1 根 dout。

`addrBits(16)` 算出 4，所以地址线有 4 根，名字从 `addr_0` 编到 `addr_3`（编号从 0 开始，不是从 1）。

**怎么验证**：

```scala
for (p <- ramPorts(16, 8)) println(p)
```

应该打印 7 行：

```
Port(clk,input,1)
Port(addr_0,input,4)
Port(addr_1,input,4)
Port(addr_2,input,4)
Port(addr_3,input,4)
Port(din,input,8)
Port(dout,output,8)
```

**注意**：打印出来是 `Port(clk,input,1)` 这种样子，**不是 `  input wire clk`**。因为这一步只是造数据，还没有「转成 Verilog 文本」的动作。

### 为什么返回 `Seq[Port]` 而不是 `Seq[String]`

因为**端口是数据，文本只是它的一种表现形式**：

| | 是什么 |
|---|---|
| `Port("clk", "input", 1)` | 数据：这里有一根叫 clk 的输入线，宽 1 位 |
| `"  input wire clk"` | 同一份数据在「Verilog 风格」下的样子 |

如果这题直接把字符串拼好，将来想换格式（加逗号、位宽对齐、改成 SystemVerilog 语法）就得**重写整个函数**。

分开之后，Lab 06 只需要新写一个 `Port → 文本` 的函数，`ramPorts` 一个字都不用改。

### 提示

- `addrBits` 用 **Lab 02 作业六** 那个（`depth <= 1` 返回 1）
- 地址线用 `for ... yield` 生成（Lab 04 学过）：`for (i <- 0 until addrCount) yield Port("addr_" + i, "input", addrBits(depth))`
- 最后用 `++` 把几段拼起来，跟 Lab 04 作业五的思路一样

## 学完自问

- Seq 和 List 是什么关系？
- 为什么函数返回类型建议写 Seq 而不是 List？
- map 和 foreach 的区别是什么？
- mkString 给三个参数时分别是什么？
- Map 的 get 和下标取值有什么区别？
- 为什么建议"先用 case class 描述数据，最后再转文本"？

---

上一站：[Lab 04 · if 与 for](Lab04_if_for.md)
下一站：[Lab 06 · 字符串插值](Lab06_字符串插值.md)
