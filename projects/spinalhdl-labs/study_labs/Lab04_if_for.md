# Lab 04 · if 表达式与 for 循环

这一章讲两件事：怎么让程序按条件走不同的路，怎么让同一段代码重复执行多遍。第二件事有个升级版，能直接生成一组结果，那是硬件生成器的命根子。

**每段代码都是完整的、能直接跑的。**

## 本章路线

两条线，最后合流：**先学「按条件选一个值」，再学「对一串东西逐个操作」，最后合成一个能生成端口的函数。**

### 第 1 步：`if` 是表达式

**解决什么**：很多语言里 `if` 只是语句（只能执行，不能产出值），Scala 里它能直接算出一个值。

**产出**：`val x = if (c) 1 else 2`——不用先声明变量再赋值。

**这是整章的地基**：后面 `yield`、`match` 能当值用，都是同一个思想。

### 第 2 步：多个条件用 `else if`

**解决什么**：一个条件不够，要分好几档（比如按位宽分 byte / word / wide）。

**产出**：`if / else if / else` 链。**关键：`else if` 是连写的两个词**，写成 `else (条件)` 会报错。

**和第 1 步的关系**：第 1 步讲一个条件，这一步讲多个条件怎么串起来。

### 第 3 步：不写 `else` 的后果

**解决什么**：`if (c) 1` 看着没问题，但类型会被拉高成 `AnyVal`，之后什么都不能干。

**产出**：亲眼看到 `required: String` 这种莫名其妙的报错，理解背后是「编译器替你补了个 Unit」。

**为什么放这里**：先把正确写法学会，再看错误写法的后果，才知道该防什么。

### 第 4 步：`for` 的三种区间

**解决什么**：要区分「跑几次」和「跑到几」。

**产出**：`to`（含终点）、`until`（不含）、`by`（步长）。

**转折点**：从这一步开始，话题从「选值」切到「遍历」。

### 第 5 步：嵌套和筛选

**解决什么**：二维遍历（行列）、按条件挑元素。

**产出**：`for (i <- ...; j <- ...)` 和 `for (i <- ... if 条件)`。

**关键**：`if` 写在 `for` 的括号里是**守卫**（过滤输入），写在循环体里是**判断**（改产出）。两者不一样。

### 第 6 步：`yield`（全章分水岭）

**解决什么**：前五步的 `for` 只能「执行一遍」，不能「收集结果」。

**产出**：`for (...) yield 表达式`——每次循环产出一个值，最后收集成一个序列。

**为什么是分水岭**：有了 `yield`，`for` 才能用来「**生成一堆东西**」，而不只是「重复做事」。Lab 06、07、08 全靠它。

### 第 7 步：生成一组端口

**解决什么**：把本章所有东西合起来，做点真能用上的。

**产出**：`ramPorts(depth, width)` 返回一串端口声明文本。

**这是本册主线的第一次落地**——第一次把「配置 → 结构 → 文本」这条链走通。

### 一句话总结

> **前三步解决「按条件选值」，中间两步解决「怎么遍历」，第六步让遍历能产出结果，第七步把产出的结果变成硬件描述。**

**如果只记一步，记第六步**——`yield` 是这一章唯一的新思想，前面都是铺垫，后面全靠它。

## 怎么跑

文件：`src\main\scala\lab04\Lab04.scala`，六个步骤，对象叫 `Step1` 到 `Step6`。

```bash
cd /d "D:\Paper\Spada\Spada_hardware\Codex\Scala_study"
D:\DevTools\sbt\sbt.cmd "runMain lab04.Step1"
```

## 先分清：表达式和语句

这两个词后面要反复用。

**表达式**是能算出一个值的东西。`1 + 1` 是表达式，值是 2。`double(5)` 是表达式，值是 10。

**语句**是只做事、不产出值的。比如打印一行字，做完了就完了，没有结果可以拿。

很多语言里 `if` 是语句，只负责决定走哪段代码，自己不产生值。Scala 把它做成了**表达式**，本身就有值。这是下面所有内容的基础。

## 第一步：if 是有值的

先解释一下 Scala 为什么要把 if 做成表达式。

在多数语言里，`if` 只负责"决定走哪段代码"，自己要算出一个结果的话，得在两个分支里各写一次赋值：

```
if 条件:
    结果 = 1
else:
    结果 = 2
```

这段代码里 `结果 =` 出现了两次，重复了。分支一多，重复得更厉害。

Scala 的做法是让 `if` 自己成为值，于是可以写成一行：

```scala
val x = if (depth > 1) 2 else 1
```

**这不是语法糖，是设计选择**：把"选择"和"赋值"合成一件事，就不用重复写赋值目标。

```scala
object Step1 extends App {
  val depth = 16

  val banks = if (depth > 8) 2 else 1
  println(banks)

  val mode = if (depth > 100) "large" else "small"
  println(mode)
}
```

输出：

```
2
small
```

`if (条件) A else B` 的规则：条件成立，整个表达式的值就是 A；不成立就是 B。

因为它有值，所以能直接赋给 `val`，也能当函数的整个函数体：

```scala
def addrBits(depth: Int): Int = if (depth <= 1) 1 else clog2(depth)
```

一个 if 就是完整的方法，不用花括号，不用 return。

## 第二步：不写 else 会出事

```scala
object Step2 extends App {
  val a = if (true) 1
  val b = if (false) 1

  println(a)
  println(b)

  // println(a + 1)      // 取消注释会报错，报错原文见下面
}
```

输出：

```
1
()
```

`b` 打印出 `()`，因为条件为假又没有 else，那条路的值就是空。

**这才是关键**：因为 `if` 必须有值，没有 else 时「不成立」那条路的值是 `()`（读作 Unit，意思是「什么都没有」）。

### 两个变量的类型都是 AnyVal

一边是 Int，一边是 Unit，编译器只能往上找共同父类：

```
  Int ─┐
       ├→ AnyVal
 Unit ─┘
```

所以 `a` 和 `b` 的类型**都是 `AnyVal`**，不是 `Int`。

注意 `a` 也一样——虽然条件是 `true`，但**类型是编译期定的**，编译器不管运行时走哪条路。它只知道「这个 if 可能产出一个 Int，也可能产出一个 Unit」，于是取共同父类。

运行时 `a` 的值确实是 1（所以打印出 1），但静态类型是 `AnyVal`。**这是两回事。**

### 取消注释会看到什么

```
type mismatch;
 found   : Int(1)
 required: String
  println(a + 1)
```

看着很奇怪：为什么加个 1，反而要求 1 是字符串？

因为 Scala 的 `Predef` 里藏着一个隐式转换：

```scala
implicit class any2stringadd[A](val self: A) extends AnyVal {
  def +(other: String): String = String.valueOf(self) + other
}
```

它给**任何类型**都附加了一个 `+(String)`，专门用于字符串拼接。所以 `"x" + 1` 能跑，`1 + "x"` 也能跑。

于是编译器解析 `a + 1` 的步骤是：

1. `a` 是 `AnyVal`，自己**没有** `+` 方法
2. 找到一个隐式转换 `any2stringadd`，它提供了 `+`
3. 但它只接受 `String`，而 `1` 是 `Int`
4. 类型对不上，报错

**这条报错的意思是「我能给你找个 `+`，但它只吃 String」**，不是「a 不是 Int」。第一次看到 `required: String` 会觉得莫名其妙，知道有这个隐式转换就通了。

### 规矩

> 只要 `if` 的结果要被人用，就必须写 `else`。只为了做事（比如打印）的时候可以不写。

写法上就两条：

- **需要值** → 写全 `if / else`，两边类型最好一致
- **不需要值** → 只用来执行动作，别赋值给变量

## 补充：多个条件怎么连

第二步讲的是一个条件。真实代码里经常要分好几档，比如按位宽起名字：

- 宽度 ≤ 8 → `byte`
- 宽度 ≤ 32 → `word`
- 其他 → `wide`

### 写法：else if

```scala
def busName(width: Int): String = {
  if (width <= 8) {
    "byte"
  } else if (width <= 32) {
    "word"
  } else {
    "wide"
  }
}
```

关键在中间那个 **`else if`——两个词连写**。

写成 `else (width <= 32) { ... }` 会怎样？完整的错误版本长这样：

```scala
def busName(width: Int): String = {
  if (width <= 8) {
    "byte"
  }
  else (width <= 32) {      // ← 这里少了 if
    "word"
  }
  else {
    "wide"
  }
}
```

报错是：

```
';' expected but 'else' found.
    else {
    ^
```

**注意：报错指向最后那个 `else`，不是出错的那一行。** 这是最容易懵的地方——你盯着 `else (width <= 32)` 看半天，编译器却在说后面那个 `else` 有问题。

### 编译器怎么理解这段

按顺序解析：

1. `if (width <= 8) { "byte" }` —— 完整，没问题
2. `else (width <= 32)` —— `else` 后面跟了一个表达式（`width <= 32`，是个 Boolean），**编译器认为这个 else 分支就是这个布尔值**，到此结束
3. `{ "word" }` —— 一块独立代码，跟前面的 if-else 已经没关系了
4. `else { "wide" }` —— 前面没有 `if` 跟它配对，报错

### 结论

`else` 后面**只接受一个表达式**，它不会“等你再补一个块”。想表达「否则如果」，必须写成 `else if (条件)`——`if` 是那个关键字的一部分，不能省。

```scala
else (width <= 32) { ... }      // 错：else 直接跟括号
else if (width <= 32) { ... }   // 对：else if 是一个整体
```

### 更紧凑的写法

每个分支只有一行时，可以省掉花括号：

```scala
def busName(width: Int): String =
  if (width <= 8) "byte"
  else if (width <= 32) "word"
  else "wide"
```

这是 Scala 里更常见的形态。`if` 本身是表达式，所以整个链条能直接当函数体，连外层的 `{ }` 都不要。

### 顺序决定结果

```scala
if (width <= 8) "byte"
else if (width <= 32) "word"
else "wide"
```

`busName(8)` 得到 `"byte"`，不是 `"word"`——**第一个条件先命中，后面的就不看了**。

把顺序反过来：

```scala
if (width <= 32) "word"
else if (width <= 8) "byte"
else "wide"
```

`busName(8)` 就变成 `"word"` 了，因为 `8 <= 32` 先成立，第二个分支永远轮不到。

**所以多档 if 的条件要么从窄到宽、要么从宽到窄，不能乱。** 这条在硬件里分档（按位宽选加法器类型、按深度选存储结构）时同样成立。

### 一条规矩

> `else if` 是连写的两个词。写成 `else (条件)` 一定报错。

## 第三步：三种区间：to、until、by

### 先把 for 本身介绍清楚

前两步讲的是 `if`，这一步换到 `for`——「重复做某件事」的语法。

最基本的形态：

```scala
for (i <- 0 until 3) {
  println(i)
}
```

输出：

```
0
1
2
```

逐块拆开：

| 部分 | 含义 |
|---|---|
| `for (...)` | 接下来要重复 |
| `i` | 你起的名字，每一轮换一个值 |
| `<-` | 读作「取自」，左边接名字，右边接一串值 |
| `0 until 3` | 那一串值：0、1、2 |
| `{ ... }` | 每一轮要做的事 |

所以 `i <- 0 until 3` 整句的意思是：**i 依次等于 0、1、2**。

花括号里写 `i`，就能拿到当前这一轮的值。

### `0 until 3` 本身是个值

它不是语法糖，而是一个实实在在的对象，类型叫 `Range`。直接打印能看见：

```scala
println(0 until 3)     // Range(0, 1, 2)
println(0 to 3)        // Range(0, 1, 2, 3)
```

两行的差别就在最后那个 3 上——`until` 不含终点，`to` 含。这正是下面要讲的。

### 为什么要有 to 和 until 两个

为什么要有 `to` 和 `until` 两个，不能只留一个？

因为"跑 N 次"和"跑到 N"是两种真实需求，而且它们差一位。写 `for (i <- 0 to 3)` 想跑 3 次，实际跑了 4 次——这是最常见的差一错误。

Scala 把两种意图分开命名，你写的时候就明确表达了"我要不要包含终点"，比记 `i < n` 还是 `i <= n` 清楚。

```scala
object Step3 extends App {
  for (i <- 0 until 4) print(i)
  println()

  for (i <- 0 to 4) print(i)
  println()

  for (i <- 0 until 10 by 2) print(i)
  println()

  for (i <- 10 to 1 by -2) print(i)
  println()
}
```

输出：

```
0123
01234
02468
108642
```

记法：`to` 是"到"，包含终点；`until` 是"直到"，到它之前就停。`by` 是步长，不写就是 1，也可以是负数（这时起点要大于终点）。

`print` 和 `println` 差一个换行，所以每段后面用 `println()` 手动换行。

`to` 和 `until` 差一位，是最常见的 bug 之一，两种都亲手试一遍。

## 第四步：嵌套和筛选

```scala
object Step4 extends App {
  for (i <- 0 until 2; j <- 0 until 3) {
    print("(" + i + "," + j + ") ")
  }
  println()

  for (i <- 0 until 10 if i % 3 == 0) {
    print(i + " ")
  }
  println()
}
```

输出：

```
(0,0) (0,1) (0,2) (1,0) (1,1) (1,2) 
0 3 6 9 
```

分号隔开的两个区间是嵌套：i 每取一个值，j 都把三个值走一遍。

`for (i <- 0 until 10 if i % 3 == 0)` 里的 if 是**过滤器**，不是分支。不满足就跳过，不是二选一。`%` 是求余数。

## 第五步：yield 生成集合

### 两种 for，做的事完全不同

先看一段**没有** yield 的：

```scala
for (i <- 0 until 3) {
  println("处理第 " + i + " 个")
}
```

它跑三遍，每遍打印一行。跑完就完了，**什么也没留下**。

这种 for 的值是 `Unit`（空）。你没法把它赋给变量，也不能拿它继续算——它只是“执行过”的痕迹。

### 加 yield，行为就变了

```scala
object Step5 extends App {
  val squares = for (i <- 0 until 5) yield i * i
  println(squares)

  val evens = for (i <- 0 until 10 if i % 2 == 0) yield i
  println(evens)

  val pairs = for (i <- 0 until 2; j <- 0 until 2) yield i + "-" + j
  println(pairs)
}
```

输出：

```
Vector(0, 1, 4, 9, 16)
Vector(0, 2, 4, 6, 8)
Vector(0-0, 0-1, 1-0, 1-1)
```

多了 `yield` 之后：

- 还是遍历 0 到 4
- 但每次算出的 `i * i` 不丢掉，**收进一个新的序列**
- 全部走完，这个序列就是整个 for 的值

一句话：**不加 yield 是“做一遍”，加 yield 是“每个位置算一个值，收集起来”**。

### 三个例子分别在做什么

第一个：0 到 4，每个平方，收成 5 个值。

第二个：0 到 9，先用 `if` 把奇数筛掉，剩下的原样收进来，所以只有 5 个。

第三个：两层循环，i 和 j 各取 0、1，组合出 4 种，每种拼一个字符串。

`Vector` 是 Scala 的一种“有顺序的一串”，Lab 05 细讲，现在当它是“一排东西”就行。

### 一个能直接看到区别的实验

把这段加到 Lab04.scala 末尾，跑 `runMain lab04.TryYield`：

```scala
object TryYield extends App {
  val a = for (i <- 0 until 3) { println(i) }
  println("a 的值: " + a)

  val b = for (i <- 0 until 3) yield i
  println("b 的值: " + b)
}
```

输出：

```
0
1
2
a 的值: ()
b 的值: Vector(0, 1, 2)
```

`()` 就是 Unit 打印出来的样子——**第一个 for 什么也没产出**。第二个把三个值收成了序列。

### 想在 yield 里「跳过」某些元素？做不到

常见想法是这样写：

```scala
val a = for (i <- 0 to 20) yield {
  if (i % 2 == 0 && i % 3 == 0) i
  else ()
}
```

结果：

```
Vector(0, (), (), (), (), (), 6, (), (), (), (), (), 12, (), (), (), (), (), 18, (), ())
```

**21 个元素，一个不少**——只是不需要的那些变成了 `()`。

原因：`yield` 的语义是「每个元素产出一个结果」，**元素总数不变**。它只能改变「产出什么」，不能改变「产出几个」。

`else` 后面的块值就是 `()`，所以它老老实实把 `()` 收进了结果里。写成 `else { }`、`else ()` 都一样，都是 Unit。

### 正确做法：在生成阶段就过滤掉

```scala
val a = for (i <- 0 to 20 if i % 2 == 0 && i % 3 == 0) yield i
```

结果：

```
Vector(0, 6, 12, 18)
```

这次只有 4 个元素。

区别在于 **`if` 写在哪**：

| 位置 | 作用 | 元素数量 |
|---|---|---|
| `for (i <- xs if 条件)` | 守卫：过滤输入 | **变少** |
| `yield { if (条件) a else b }` | 变换：改产出什么 | 不变 |

**要跳过元素，用守卫；要改变元素的样子，用 yield 里的表达式。**

这也是为什么作业里要求用 `for ... if ... yield`——它不是三个东西拼在一起，而是「过滤 + 变换」两件事各归各位。

### 为什么这是硬件生成器的命根子

硬件的结构天生是“重复”的。

一个深度 16 的存储器，地址线有 4 根，长得一模一样，只有编号 0 到 3 不同。

```scala
val addrPorts = for (i <- 0 until 4) yield "  input wire addr_" + i
```

四行字符串，一条语句生成。

要 32 根？把 4 改成 32。

**这是“用代码描述结构”的最小样本**：你写的不是四行，是一条规则。改一个数字，结构跟着变。

SpinalHDL 里满屏都是这个形状：

```scala
val lanes = for (i <- 0 until 8) yield new Multiplier
```

意思是“造 8 个乘法器”。规模由那个 8 决定。

没有 yield，你只能一个个手写，参数化就无从谈起。

## 第六步：生成端口（主线）

```scala
object Step6 extends App {
  def clog2(n: Int): Int = {
    var w = 0
    var v = 1
    while (v < n) {
      v = v * 2
      w = w + 1
    }
    w
  }

  def addrBits(depth: Int): Int = if (depth <= 1) 1 else clog2(depth)

  def addrPorts(depth: Int): Seq[String] = {
    val bits = addrBits(depth)
    for (i <- 0 until bits) yield "  input wire addr_" + i
  }

  for (p <- addrPorts(16)) println(p)

  println("--- depth = 4 ---")
  for (p <- addrPorts(4)) println(p)
}
```

输出：

```
  input wire addr_0
  input wire addr_1
  input wire addr_2
  input wire addr_3
--- depth = 4 ---
  input wire addr_0
  input wire addr_1
```

给个深度，吐出对应数量的地址线声明。这已经是个能用的东西了。

先解释一下输出里那串 `input wire addr_0` 是什么——这是 **Verilog 的端口声明语法**，也就是将来 SpinalHDL 要生成的东西。拆开看：

- `input` 表示这个端口是**输入**
- `wire` 表示它是一根**连线**（不存值，只负责传）
- `addr_0` 是这根线的**名字**

现在只出现 `input wire`。后面会陆续见到 `output wire`（输出端口）和 `[7:0]`（位宽，表示这根线其实是 8 根并排）。Lab 06 会把这个格式讲全，这里先认得三个部分就行。

两个新东西说明一下。

`"  input wire addr_" + i` 里的加号是把前面那段文字和 i 的值接起来。i 是 0 就得到 `  input wire addr_0`。字符串拼接 Lab 06 细讲。

`Seq[String]` 的意思是“一串字符串”。方括号里写的是“这一串装的是什么类型”——这里装 String，别的地方可能是 `Seq[Int]`，那就是一串整数。

Lab 05 会细讲 Seq，这里先知道“它是一串东西”就够了。

## 作业

五道题：前两题练 `if`，后三题练 `for`。

| 题 | 你产出的东西 | 后面在哪用 |
|---|---|---|
| 1 | `busName` | 练 if/else 链 |
| 2 | `bitNames` | 练 `for ... yield` 生成字符串序列 |
| 3 | 3×4 的坐标表 | 练嵌套循环 |
| 4 | 2 和 3 的倍数 | 练 for + if + yield 三件套 |
| 5 | `ramPorts` | **Lab 06 和 Lab 08 会用到它的思路** |

**作业五是这一章的重点**，它第一次把“配置 → 结构 → 文本”这条链走通。做完之后，Lab 08 会把它改写成完整的 Verilog 模块。

文件末尾是注释状态的空壳，填空后取消注释，用 `runMain lab04.HW1` 跑。

### 作业一 · 按位宽起名字

**这道题在练什么**：if/else 链。多个条件时，**顺序决定结果**。

**任务**：写 `def busName(width: Int): String`：

- 宽度 ≤ 8 返回 `"byte"`
- 宽度 ≤ 32 返回 `"word"`
- 其他返回 `"wide"`

| 调用 | 期望 |
|---|---|
| `busName(4)` | `byte` |
| `busName(8)` | `byte` |
| `busName(32)` | `word` |
| `busName(64)` | `wide` |

要求：用一条 if/else 链，不许用 return。

**观察重点**：`busName(8)` 为什么是 byte 不是 word？

### 作业二 · 生成一组位名

**这道题在练什么**：用 `for ... yield` 生成字符串序列。这是“从数字生成一组名字”的基本手法。

**任务**：写 `def bitNames(width: Int): Seq[String]`，返回从 `"bit0"` 到 `"bit{width-1}"` 的一组名字。

| 调用 | 期望 |
|---|---|
| `bitNames(1)` | `Vector(bit0)` |
| `bitNames(4)` | `Vector(bit0, bit1, bit2, bit3)` |

提示：`"bit" + i` 或 `s"bit$i"`。

### 作业三 · 打印一个坐标表

**这道题在练什么**：嵌套循环。内层跑完一整轮，外层才走下一格。

**任务**：用嵌套 for 打印 3 行 4 列的坐标，每行结束换行。

期望输出：

```
(0,0) (0,1) (0,2) (0,3)
(1,0) (1,1) (1,2) (1,3)
(2,0) (2,1) (2,2) (2,3)
```

**观察重点**：外层每走一格，内层是从头开始还是接着上一轮？

### 作业四 · 一条语句挑出倍数

**这道题在练什么**：`for` + `if` + `yield` 三件套。缺 `yield` 就收集不到结果。

**任务**：用一条 `for ... if ... yield`，从 0 到 20（含 20）挑出同时是 2 和 3 的倍数。

| 表达式 | 期望 |
|---|---|
| 整个 for 的值 | `Vector(0, 6, 12, 18)` |

**想一想**：0 也算进去了，为什么？

### 作业五 · 生成一组存储器端口

**这道题在练什么**：把本章所有东西合起来——`for yield` 造结构、`++` 拼接、跨章复用 `addrBits`。

**任务**：写 `def ramPorts(depth: Int, width: Int): Seq[String]`，生成这些端口：

| 端口 | 数量 | 每一行长什么样 |
|---|---|---|
| clk | 1 | `  input wire clk` |
| 地址线 | `addrBits(depth)` 根 | `  input wire addr_0`、`addr_1`…… |
| din | 1 | `  input wire [w-1:0] din` |
| dout | 1 | `  output wire [w-1:0] dout` |

`ramPorts(16, 8)` 应该是 **7 行**：1 + 4 + 1 + 1（16 需要 4 根地址线）。

```
  input wire clk
  input wire addr_0
  input wire addr_1
  input wire addr_2
  input wire addr_3
  input wire [7:0] din
  output wire [7:0] dout
```

提示：

- 地址位宽直接抄 **Lab 02 作业六** 的 `addrBits`（`depth <= 1` 返回 1，否则 `clog2`）
- 用 `Seq("  input wire clk") ++ (for ... yield ...) ++ Seq(...)` 拼

**这个函数的产出 Lab 08 会用到**——那里要把它变成完整的 Verilog 模块。

## 学完自问

- 表达式和语句的区别是什么？
- if 和多数语言里的 if 最大不同在哪？
- `val x = if (false) 1` 里 x 是什么类型？值是什么？
- `0 until 4` 跑几次？`0 to 4` 呢？
- for 括号里的 if 和花括号里的 if 有什么区别？
- 加 yield 和不加 yield 的 for 分别得到什么？
- 为什么硬件生成器大量使用 `for ... yield`？

---

上一站：[Lab 03 · 参数](Lab03_参数.md)
下一站：[Lab 05 · 集合](Lab05_集合.md)
