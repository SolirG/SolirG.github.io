# Lab 07 · Option 与 match

这两样东西解决的是同一个问题的两面：

- **Option** 表达「可能没有值」——一次查询可能查不到
- **match** 表达「按形状分情况」——拿到一个东西，看它是哪一种

它们天然配套：Option 只有两种形状，用 match 处理最整齐。

## 本章路线

八步分三段：**先建立「可能没有」的意识 → 再学「按形状分情况」的语法 → 最后两者合起来做成硬件能用的工具。**

### 第一段：Option（第 1-4 步）

#### 第 1 步：只有两种取值

**解决什么**：别的语言用 `null` 表示「没有」，但 `null` 和「有值」在类型上长得一样，出错的代码和出错的根源往往隔得很远。

**产出**：`Some(8)` 和 `None`——把「可能没有」**写进类型**。

**关键**：看到 `Option[Int]`，你就知道「用之前必须先想清楚没值怎么办」。

#### 第 2 步：它最常见的来源是 `Map.get`

**解决什么**：Option 不是凭空造出来的，日常里最常从 Map 查询冒出来。

**产出**：`params.get("key")` 返回 `Some(值)` 或 `None`。

**和第 1 步的关系**：第 1 步认识 Option，这一步知道它在真实代码里从哪来。

#### 第 3 步：有值才处理

**解决什么**：拿到 Option 后想「有就干点什么」，但不想写一堆 `if`。

**产出**：`map`（变换值）、`foreach`（执行副作用）、`getOrElse`（给兜底值）。

**关键**：这三种写法**都不需要 if**——「有没有」这件事被封装进方法里了。

#### 第 4 步：别用 `get`

**解决什么**：Option 提供 `get` 能直接把值拽出来，但遇到 `None` 会抛异常——等于把前面建立的保护拆了。

**产出**：亲眼看到 `NoSuchElementException: None.get`，以后不碰它。

**为什么放这段最后**：先学会三种安全写法，再看不安全写法的后果，才知道为什么要选前者。

### 第二段：match（第 5-6 步）

#### 第 5 步：按值分情况

**解决什么**：一个值有好几种情况，要分别处理（比如 0 返回 zero、1 返回 one、其他返回 many）。

**产出**：`n match { case 0 => ... case _ => ... }`。

**和第 1-4 步的关系**：换话题了。前面讲「有没有值」，这里讲「是哪种值」。

#### 第 6 步：拆开对象 + 守卫

**解决什么**：不仅要按类型分，还要把对象里的字段拆出来用，再加额外条件。

**产出**：`case Port(n, d, w) if w == 1`——解构（拆字段）加守卫（加条件）。

**关键**：match **从上往下试，第一条命中的就结束**，所以 case 的顺序决定结果。宽泛的条件必须写在后面。

### 第三段：合起来（第 7-8 步）

#### 第 7 步：match 处理 Option

**解决什么**：Option 只有 `Some` / `None` 两种形状，用 match 处理最整齐——两边都能写清楚。

**产出**：`case Some(x) => ... case None => ...`。

**为什么放这里**：它同时用到前两段的东西——Option 的两种形状 + match 的语法。前两段任何一处没懂，这一步就写不出来。

#### 第 8 步：可选端口（主线）

**解决什么**：硬件里有些端口「可能有，也可能没有」（比如复位信号 rst_n，有的设计要，有的不要）。

**产出**：`resetName.map(...).toSeq` + `++`——有就加一根线，没有就什么都不加，全程不用 `if`。

**这是全章的落点**，也是 SpinalHDL 处理可选信号的通用套路。

### 一句话总结

> **前四步解决「怎么表达没有」，中间两步解决「怎么按形状分情况」，最后两步合成一个能直接用在硬件上的模式。**

**如果只记一步，记第八步**——`Option.map(...).toSeq` 这一招，SpinalHDL 里到处都在用。

## 怎么跑

文件：`src\main\scala\lab07\Lab07.scala`，对象 `Step1` 到 `Step8`。

```
D:\DevTools\sbt\sbt.cmd "runMain lab07.Step1"
```

第四步会故意抛异常，那是设计好的，不是环境坏了。

---

## 第一步：只有两种取值

### 先说它解决什么问题

别的语言里，「查不到」通常返回 `null`。`null` 的问题是：**它和「有值」长得一样**。

```java
int width = params.get("width");   // 查不到时返回 null
int result = width * 2;            // 崩了，但你从这行看不出来会崩
```

出错的地方和真正的原因隔得很远，这是 `null` 最讨厌的地方。

Scala 的解法是把「可能没有」写进类型里：

```scala
val a: Option[Int] = Some(8)    // 有值，值是 8
val b: Option[Int] = None       // 没有
```

看到 `Option[Int]`，你就知道「这里面可能什么都没有」，用得小心点。

### 代码

```scala
object Step1 extends App {
  val a: Option[Int] = Some(8)
  val b: Option[Int] = None

  println(a)
  println(b)
  println(a.getOrElse(0))
  println(b.getOrElse(0))
}
```

输出：

```
Some(8)
None
8
0
```

### 怎么取出来

`Option` 不是一个普通的 Int，不能直接参与运算。要取出来，最常用的是 `getOrElse`：

> 有值就用那个值，没有就用括号里这个默认值。

`a.getOrElse(0)` 得 8，因为 a 里有值；`b.getOrElse(0)` 得 0，因为 b 是空的。

**这一个方法就解决了 `null` 问题的一半**：你永远有一个兜底值可用。

---

## 第二步：它最常见的来源是 Map.get

`Option` 不是凭空造的，日常里最常见的来源是 `Map.get`。

> **前置知识**：`Map` 在 **Lab 05 第三步「Map 是键值表」** 讲过——`Map("width" -> 8)` 的建法、三种取值方式（下标 / `get` / `getOrElse`）、`for ((k, v) <- m)` 解构。
>
> 这里只用到它的 `get`，不重复讲。忘了就回去翻那三步。
>
> 一句话回顾：`Map("width" -> 8)` 里那串 `"width" -> 8` 是二元组，`Map` 把第一个当键、第二个当值。

### 代码

```scala
object Step2 extends App {
  val params = Map("width" -> 8, "depth" -> 16)

  println(params.get("width"))
  println(params.get("height"))
  println(params.get("height").getOrElse(-1))
}
```

输出：

```
Some(8)
None
-1
```

### 两种取值方式的区别

`Map` 有两种取法：

| 写法 | 查不到时 | 什么时候用 |
|---|---|---|
| `params("height")` | 直接抛异常 | 你确信这个键一定在 |
| `params.get("height")` | 返回 `None` | 键可能不在 |

`get` 返回 `Option`，把「可能查不到」这件事摆到明面上，逼你处理。

---

## 第三步：有值才处理

拿到 `Option` 后，最常见的需求是「有就干点什么，没有就算了」。这一节给出三种写法。

### 代码

```scala
object Step3 extends App {
  val a: Option[Int] = Some(8)
  val b: Option[Int] = None

  println(a.map(_ * 2))
  println(b.map(_ * 2))

  a.foreach(x => println("有值：" + x))
  b.foreach(x => println("有值：" + x))
}
```

输出：

```
Some(16)
None
有值：8
```

注意最后只有一行——`b.foreach(...)` 什么都没打印，因为 b 是空的。

### 代码里出现了几样没学过的东西

先逐个说清，再看整体。这段里陌生的是：`map`、`foreach`、`x`、`=>`、`_`。

#### 一、`x => ...` 是一个匿名函数

```scala
x => println("有值：" + x)
```

读作：**「给我一个 x，我就执行后面这件事」**。

```
 x    =>    println("有值：" + x)
 ↑                    ↑
参数              函数体（拿参数做事）
```

**`x` 是参数名，你自己起的**，叫什么都行：

```scala
a.foreach(x => println("有值：" + x))
a.foreach(v => println("有值：" + v))     // 完全等价
a.foreach(n => println("有值：" + n))     // 也等价
```

`foreach` 会把 Option 里的值**传进这个函数**，你把它叫什么，右边就用什么。

**`=>` 注意别和 `case` 搞混**：

| 场景 | 写法 | 含义 |
|---|---|---|
| match 分支（第 5 步学） | `case 0 => "zero"` | 如果等于 0，返回 zero |
| 匿名函数（这里） | `x => x * 2` | 给一个 x，返回 x*2 |

长得一样，但一个在**匹配**，一个在**定义函数**。

#### 二、`_` 是 `x => x` 的简写

```scala
a.map(_ * 2)          // 简写
a.map(x => x * 2)     // 完整写法，完全等价
```

`_` 就是「这个参数我懒得起名字」。

**但只能出现一次**：

```scala
a.map(_ * _)          // ❌ 两个 _ 会被当成两个参数，而 map 只传一个
a.map(x => x * x)     // ✅ 参数要用两次，就必须起名字
```

#### 三、`map`：有值就变换，结果包回 `Some`

```scala
a.map(_ * 2)
```

| 项目 | 是什么 |
|---|---|
| **作用** | 如果 `a` 里有值，把值喂给函数算一下，**结果重新包回 `Some`**；如果是 `None`，直接返回 `None` |
| **参数** | 一个函数：接收「里面的值」，返回「新值」 |
| **返回** | `Option[新类型]`——进去是 `Option[Int]`，出来还是 `Option[Int]` |
| **名字来源** | map 是「映射」：把一个值映射成另一个值 |

所以：

```scala
Some(8).map(_ * 2)     →  Some(16)
None.map(_ * 2)        →  None
```

**它作用在 `a` 这个 Option 上，不是作用在 8 上。** 由 Option 自己判断「有没有值」，再决定要不要调你给的函数。所以你可以不写 `if`。

#### 四、`foreach`：有值就执行，结果丢掉

```scala
a.foreach(x => println("有值：" + x))
```

| 项目 | 是什么 |
|---|---|
| **作用** | 如果 `a` 里有值，把值喂给函数**执行**；如果是 `None`，什么都不做 |
| **参数** | 一个函数：接收「里面的值」，**不返回东西**（返回 Unit） |
| **返回** | `Unit`——没有返回值，只是“执行了一下” |
| **用途** | 产生副作用：打印、赋值、写文件 |

所以：

```scala
Some(8).foreach(x => println(x))     →  打印出 8
None.foreach(x => println(x))        →  什么都不打印
```

#### `map` 和 `foreach` 的关键区别

| | `map` | `foreach` |
|---|---|---|
| 函数要返回什么 | **新值** | 什么都不要（Unit） |
| 结果去哪了 | 包回 `Some`，交给你 | **丢掉**，不保留 |
| 用来干什么 | 变换数据 | 执行动作（副作用） |

一句记法：**`map` 要结果，`foreach` 不要结果。**

### 三个方法放一起看

前面分别讲了 `map` 和 `foreach`，`getOrElse` 在第一步讲过。这里三者并列，重点看**返回类型**那一列：

| 方法 | 有值时 | 没有时 | 返回类型 | 什么时候用 |
|---|---|---|---|---|
| `map(f)` | 对值用 f，结果包回 `Some` | 直接返回 `None` | `Option[Int]` | 想变换那个值 |
| `foreach(f)` | 对值执行 f | 什么都不做 | `Unit` | 想产生副作用（打印、赋值） |
| `getOrElse(d)` | 返回那个值 | 返回 `d` | `Int` | 想把 Option 变回普通值 |

**最要紧的是最后一列的类型**：

- `map` 出来还是 `Option` —— 盒子的概念还在
- `foreach` 出来是 `Unit` —— 什么都不剩
- `getOrElse` 出来是 `Int` —— 盒子被拆掉了，变成普通值

三种选择取决于「处理完之后你还需不需要那个盒子」。

### 为什么 `map` 要包回 `Some`

因为「有值才变换」之后，**结果仍然可能没有**。

```scala
val a: Option[Int] = Some(8)
val r = a.map(_ * 2)        // Some(16)

val b: Option[Int] = None
val s = b.map(_ * 2)        // None —— 没东西可变换，还是空
```

如果 `map` 直接返回 `16` 或「什么都没有」，类型就没法统一了。所以统一包成 `Option`：有值就是 `Some(新值)`，没值还是 `None`。

**这就是 `map` 和 `getOrElse` 的根本区别**：

- `getOrElse` 要「一个能用的值」，所以拆盒子、给兜底
- `map` 要「变换之后继续保持『可能没有』的状态」，所以不拆盒子

---

## 第四步：别用 get

`Option` 有个 `get` 方法，作用是把值取出来。但它有个问题。

### 代码

```scala
object Step4 extends App {
  val b: Option[Int] = None
  println(b.get)
}
```

输出：

```
Exception in thread "main" java.util.NoSuchElementException: None.get
```

程序直接崩了。

### 为什么它还存在

因为极少数情况下你**已经确定**里面有值（比如刚判断过），这时用 `get` 省一次判断。

但绝大多数时候，你应该用 `getOrElse`、`map`、`foreach`，或者第八步要学的 `match`。

**用了 Option 就是为了不崩，再用 `get` 就等于把保护拆了。** 这是初学者最常犯的错。

---

## 第五步：match 是按值分情况

前四步讲完了 Option。现在换个话题：拿到一个东西，怎么按「它是哪一种」分别处理。

### 代码

```scala
object Step5 extends App {
  def name(n: Int): String = n match {
    case 0 => "zero"
    case 1 => "one"
    case _ => "many"
  }

  println(name(0))
  println(name(1))
  println(name(99))
}
```

输出：

```
zero
one
many
```

### 怎么读

```
n match {
  case 0 => "zero"
  case 1 => "one"
  case _ => "many"
}
```

读作：**拿 n 去跟下面每个 case 比，对上哪个就执行箭头后面的东西。**

- `case` 后面写「长什么样」
- `=>` 后面写「匹配上了做什么」
- `case _` 是兜底，匹配一切

`match` 本身也是个表达式，它的值就是命中那一行的值。所以整个 `n match { ... }` 能直接当函数返回值。

---

## 第六步：拆开对象 + 守卫

`match` 真正厉害的地方是能拆结构，还能加条件。

### 代码

```scala
object Step6 extends App {
  case class Port(name: String, dir: String, width: Int)

  val ports = Seq(
    Port("clk", "input", 1),
    Port("din", "input", 8),
    Port("dout", "output", 32)
  )

  for (p <- ports) {
    val desc = p match {
      case Port(n, d, w) if w == 1 => "单比特 " + d + " 信号 " + n
      case Port(n, d, w)           => d + " 总线 " + n + "，宽 " + w
    }
    println(desc)
  }
}
```

输出：

```
单比特 input 信号 clk
input 总线 din，宽 8
output 总线 dout，宽 32
```

### 两个新东西

**解构**：`case Port(n, d, w)` 直接把 Port 的三个字段拆成三个变量。不用写 `p.name`、`p.dir`、`p.width`。

**守卫**：`if w == 1` 是额外条件。意思是「形状对上 Port，**并且**宽度等于 1」才算命中。

### 顺序很重要

两条 case 的顺序不能反。

如果把 `case Port(n, d, w)` 放前面，它会匹配所有 Port，后面那条 `if w == 1` 永远轮不到——因为第一行已经把全部情况吃掉了。

**match 从上往下试，第一条命中的就结束。**

---

## 第七步：match 处理 Option

现在把两部分合起来。Option 只有 `Some` 和 `None` 两种形状，用 match 处理最整齐。

### 代码

```scala
object Step7 extends App {
  def show(o: Option[Int]): String = o match {
    case Some(x) => "有值：" + x
    case None    => "没有"
  }

  println(show(Some(8)))
  println(show(None))
}
```

输出：

```
有值：8
没有
```

### 为什么这比 map 好

`map` 只能处理「有值」那一边，另一边你没法插手。`match` 让你**两边都写清楚**：

- `case Some(x)`：有值时怎么办，并且顺手把值拆出来叫 x
- `case None`：没有时怎么办

#### 同一个需求，两种写法

比如「查一个配置项，有值就显示，没有就说没配置」：

```scala
val params = Map("width" -> 8, "depth" -> 16)

// 写法一：match
def describeMatch(key: String): String =
  params.get(key) match {
    case Some(x) => key + " = " + x
    case None    => key + " 没有配置"
  }

// 写法二：map + getOrElse
def describeMap(key: String): String =
  params.get(key).map(x => key + " = " + x).getOrElse(key + " 没有配置")
```

两种调用的输出完全一样：

```
width = 8
height 没有配置
```

**区别在代码结构**：

| | match 版 | map 版 |
|---|---|---|
| 有值的处理 | `case Some(x)` 分支 | `map(...)` 里面 |
| 没值的处理 | `case None` 分支 | `getOrElse(...)` 里面 |
| 两个分支的位置 | **并排**，一眼看全 | **一前一后**，串成一条链 |

`map` 版必须额外挂一个 `.getOrElse(...)`——因为 `map` 只负责「有值」那一半，「没有」那半没人管。

#### 什么时候 match 真的必要

上面那个例子，两种写法都还能接受。**真正体现 match 价值的是「两边要做不同的事」**：

```scala
var total = 0
var missing = 0

for (key <- Seq("width", "depth", "height")) {
  params.get(key) match {
    case Some(v) => total = total + v      // 有值：累加
    case None    => missing = missing + 1  // 没有：记一笔
  }
}
```

这里两个分支做的是**完全不同的动作**（一个做加法、一个做计数）。用 `map` + `getOrElse` 表达不了——它们只能返回一个值，不能分别执行两套动作。

#### 一句话

> **`map` 适合「有值就变一下，没有就算了」；`match` 适合「有和没有，各干各的」。**

处理 Option 时，这两种写法各有场合：

| 写法 | 适合 |
|---|---|
| `getOrElse` / `map` / `foreach` | 另一边不用管，给个默认值或跳过就行 |
| `match` | 两边都要做不同的事 |

---

## 第八步：可选端口（主线）

这是本章的落点：**用 Option 表示「这个端口可能有，也可能没有」。**

### 代码

```scala
object Step8 extends App {
  def ports(resetName: Option[String]): Seq[String] = {
    val base = Seq("  input wire clk", "  input wire [7:0] din")
    val withReset = resetName.map(n => "  input wire " + n)
    base ++ withReset.toSeq
  }

  println("--- 没有复位 ---")
  for (p <- ports(None)) println(p)

  println("--- 有复位 ---")
  for (p <- ports(Some("rst_n"))) println(p)
}
```

输出：

```
--- 没有复位 ---
  input wire clk
  input wire [7:0] din
--- 有复位 ---
  input wire clk
  input wire [7:0] din
  input wire rst_n
```

### 关键那一行

```scala
val withReset = resetName.map(n => "  input wire " + n)
base ++ withReset.toSeq
```

拆开看：

- `resetName.map(...)`：有名字就生成一行文本，没有就是 `None`
- `.toSeq`：把 `Some(一行文本)` 变成「含一个元素的序列」，把 `None` 变成「空序列」
- `base ++ 空序列` = `base`，什么都没加

**所以「有就加一个端口，没有就不加」这件事，一行代码就完成了，不需要 if。**

### 这个模式在 SpinalHDL 里的样子

SpinalHDL 里所有「可选信号」都是这个思路：

```scala
val reset = resetName.map(n => in Bool() setName(n))
```

有配置就造一根信号，没有就是 None。上层用 `++` 拼起来，拼出来什么就是什么。整个设计里一个 `if` 都没有。

---

## 作业

| 题 | 你产出的东西 | 练什么 / 后面在哪用 |
|---|---|---|
| 1 | `lookup` | 返回 Option 的函数，最标准的形态 |
| 2 | `lookupOr` | `getOrElse` 的用法 |
| 3 | `maybePort` | **Option 转序列——可选端口的实现核心** |
| 4 | `decl` | match 解构 + 条件 |
| 5 | `portLine` | match 按方向分类，**Lab 08 会用到** |

**作业三是这半章的核心**：`toSeq` 那一招就是可选端口的实现方式。
**作业五是落点**：把 Option 和 match 合起来，做出 Lab 08 要用的 `portLine`。

文件末尾是注释状态的空壳，填空后取消注释，用 `runMain lab07.HW1` 跑。

### 作业一 · 返回 Option 的函数

**这道题在练什么**：把「可能查不到」写进返回类型，让编译器帮你盯着。

**任务**：写 `def lookup(table: Map[String, Int], key: String): Option[Int]`。

| 调用 | 期望 |
|---|---|
| `lookup(Map("a" -> 1, "b" -> 2), "a")` | `Some(1)` |
| `lookup(Map("a" -> 1, "b" -> 2), "b")` | `Some(2)` |
| `lookup(Map("a" -> 1, "b" -> 2), "c")` | `None` |

**提示**：`table.get(key)` 返回的就是这个类型，一行就能写完。

**观察重点**：函数签名写了 `Option[Int]`，调用方拿到结果后必须处理「没有」的情况。

### 作业二 · 给个默认值

**这道题在练什么**：`getOrElse` 把 Option 变回普通值。

**任务**：写 `def lookupOr(table: Map[String, Int], key: String, default: Int): Int`，查不到就返回 default。

| 调用 | 期望 |
|---|---|
| `lookupOr(Map("a" -> 1), "a", -1)` | `1` |
| `lookupOr(Map("a" -> 1), "c", -1)` | `-1` |

**要求**：不许用 if。提示：`table.get(key).getOrElse(default)`。

### 作业三 · 有就加一个端口

**这道题在练什么**：Option 转序列。**这是可选端口的实现核心。**

**任务**：写 `def maybePort(name: Option[String]): Seq[String]`，有名字返回只含一个元素的序列，没有返回空序列。

| 调用 | 期望 |
|---|---|
| `maybePort(Some("en"))` | `List(  input wire en)` |
| `maybePort(None)` | `List()` |

**要求**：不许用 if。

**提示**：`Some("x").toSeq` 得到只含一个元素的序列，`None.toSeq` 得到空序列。

### 作业四 · 拆开对象再判断

**这道题在练什么**：解构 + 守卫。不写 `sig.name`，直接拆。

**准备**：

```scala
case class Signal(name: String, width: Int, signed: Boolean)
```

**任务**：写 `def decl(sig: Signal): String`，输出一行声明。

| 调用 | 期望 |
|---|---|
| `decl(Signal("a", 8, true))` | `signed [7:0] a` |
| `decl(Signal("b", 4, false))` | `[3:0] b` |

**要求**：用 `case Signal(n, w, s)` 解构。

**提示**：位宽是 `[w-1:0]`，所以 8 位是 `[7:0]`。

### 作业五 · 按方向分类处理

**这道题在练什么**：本章所有东西合起来——解构、守卫、字符串插值。**这是 Lab 08 的 `portLine` 前身。**

**准备**：

```scala
case class Port(name: String, dir: String, width: Int)
```

**任务**：写 `def portLine(p: Port): String`，用 `match` 按 `dir` 分情况。

| dir | 输出 |
|---|---|
| `input` | `  input wire [w-1:0] name` |
| `output` | `  output wire [w-1:0] name` |
| `inout` | `  inout wire [w-1:0] name` |
| 其他 | `  // unknown dir: xxx` |

宽度为 1 时不写位宽（跟 Lab 05 作业四一样的规则）。

**观察重点**：三个正常方向的处理逻辑几乎一样。能不能合成一个分支？如果能，`case` 里要怎么绑名字？

---

## 学完自问

- `Option` 和 `null` 的本质区别是什么？
- `map` 和 `foreach` 在处理 Option 时有什么不同？
- `Some("x").toSeq` 得到什么？`None.toSeq` 呢？
- 为什么 `case Port(n, d, w)` 必须写在 `case Port(n, d, w) if w == 1` 后面？
- 第八步为什么一个 `if` 都没有？

---

上一站：[Lab 06 · 字符串插值](Lab06_字符串插值.md)
下一站：[Lab 08 · 隐式转换与综合练习](Lab08_隐式与综合.md)
