# Lab 03 · 参数：类型、默认值、命名

这一章讲怎么设计方法的输入，让调用的人不容易写错。

**每段代码都是完整的、能直接跑的。**

## 本章路线

这一章全在讲“怎么设计方法的输入”，站在调用者的角度考虑：

1. 默认参数 —— 常用的值不用每次写
2. 命名参数 —— 按名字传，顺序随便
3. 传反的坑 —— 为什么哪怕有命名参数，位置参数仍然危险
4. `copy` —— 从已有配置派生新配置，不动原对象
5. 可变参数 —— 参数的**个数**不固定时怎么办

前三步是“让调用更省事、更安全”，第四步解决“配置的复用”。第五步看着像换了个话题，其实还是同一件事：前四步管参数**传什么值、叫什么名字**，第五步管**能传几个**。五个合起来，就是“怎么设计一个不容易被用错的输入”。

## 怎么跑

文件：`src\main\scala\lab03\Lab03.scala`，五个步骤，对象叫 `Step1` 到 `Step5`。

```bash
cd /d "D:\Paper\Spada\Spada_hardware\Codex\Scala_study"
D:\DevTools\sbt\sbt.cmd "runMain lab03.Step1"
```

## 第一步：带默认值的 Config

先想一个实际问题：Config 有三个参数，但绝大多数时候你只关心其中一个，另外两个都想要常用值。

没有默认参数的话，每次创建都得把三个都写全：`Config(8, 16, false)`、`Config(16, 16, false)`、`Config(8, 64, false)`……你真正想改的只有那个数，其余两个是在凑数。而且哪天默认值要改，所有调用处都得跟着改。

默认参数就是解决这个的：**常用的给个默认值，调用时只写你关心的那个。**

```scala
object Step1 extends App {
  case class Config(
    width: Int = 8,
    depth: Int = 16,
    hasEnable: Boolean = false
  )

  println(Config())
  println(Config(32))
  println(Config(depth = 64))
  println(Config(16, 4, true))
}
```

输出：

```
Config(8,16,false)
Config(32,16,false)
Config(8,64,false)
Config(16,4,true)
```

逐行看：第一行全默认；第二行按位置给了 width；第三行按名字只改 depth；第四行按位置全给。

`Int = 8` 里的等号是默认值，不传就用它。

**第二行要特别注意**：`Config(32)` 是按位置传的，32 落在第一个参数 width 上。它不会聪明地猜"你只想改 width"，如果你以为它改的是 depth，就错了。

## 第二步：命名参数可以打乱顺序

有了默认值，新问题来了：`Config(depth = 64)` 为什么非要写 `depth =`？直接 `Config(64)` 不行吗？

不行。因为 `Config(64)` 是按位置传的，64 会落在第一个参数 width 上——你想改深度，结果改成了宽度，编译器一句话不说。

**命名参数就是在调用处把名字写出来，让编译器按名字对，而不是按位置对。**

```scala
object Step2 extends App {
  case class Config(width: Int = 8, depth: Int = 16, hasEnable: Boolean = false)

  println(Config(depth = 64))
  println(Config(hasEnable = true, width = 16))
  println(Config(16, hasEnable = true))
}
```

输出：

```
Config(8,64,false)
Config(16,16,true)
Config(16,16,true)
```

后两行结果一样，写法不同。命名参数的意思是：**顺序不重要，名字才重要。**

有个规矩要记：位置参数必须写在命名参数前面。`Config(width = 16, 64)` 是编译不过的。

## 第三步：传反了编译器不管

```scala
object Step3 extends App {
  case class Bad(width: Int, depth: Int)

  val a = Bad(8, 16)
  val b = Bad(width = 16, depth = 8)

  println(a)
  println(b)
  println(a == b)
}
```

输出：

```
Bad(8,16)
Bad(16,8)
false
```

`a` 想表达 width=8、depth=16，`b` 想表达 width=16、depth=8。编译器两个都收了，运行时也不崩。

因为编译器只看类型：第一个位置要 Int，给了 Int，过；第二个位置要 Int，给了 Int，过。它不知道你脑子里想的是哪个。

这在硬件里很要命——参数错了不报错，只会生成位宽不对的电路。

**防守办法：只要两个以上同类型参数，调用处一律写名字。**

```scala
Config(width = 16, depth = 8)
```

多打几个字，换掉一整类 bug。

## 第四步：copy 不改原对象

```scala
object Step4 extends App {
  case class Config(width: Int = 8, depth: Int = 16, hasEnable: Boolean = false)

  val base = Config()
  val wide = base.copy(width = 32)
  val deep = base.copy(depth = 128)
  val withEn = base.copy(hasEnable = true)

  println(base)
  println(wide)
  println(deep)
  println(withEn)
  println(base)
}
```

输出：

```
Config(8,16,false)
Config(32,16,false)
Config(8,128,false)
Config(8,16,true)
Config(8,16,false)
```

最后一行还是原样，说明 base 一直没被改。

`copy` 的意思是"照着 base 再做一个，没指定的字段沿用原值"。它不会动原来的对象。

这个性质在硬件描述里很重要：一份配置传给十个模块，如果它能被其中一个改掉，另外九个就全错了。

## 第五步：接收任意多个参数

### 先说清楚要解决什么问题

假设要写一个求和的函数。参数个数怎么定？

用固定参数的话，两个数一个版本、三个数又一个版本：

```scala
def sum2(a: Int, b: Int): Int = a + b
def sum3(a: Int, b: Int, c: Int): Int = a + b + c
```

写到十个数就没法维护了，而且每多一个数量就要多一个函数。

另一个办法是让它接收一串：

```scala
def sumList(xs: Seq[Int]): Int = ...
```

任意个都能接，但调用处得多包一层：

```scala
sumList(Seq(1, 2, 3))      // 多了个 Seq(...)
```

可变参数就是为了省掉这一层：

```scala
def sum(xs: Int*): Int = ...     // 参数写成 Int*

sum(1, 2, 3)                     // 调用处直接列出来
```

**所以 `Int*` 的目的只有一个：让调用处能像写固定参数一样，列举任意多个值。**

### 三种写法摆在一起看

| 写法 | 声明 | 调用 | 适合谁 |
|---|---|---|---|
| 固定参数 | `def sum(a: Int, b: Int)` | `sum(1, 2)` | 个数永远不变 |
| 集合参数 | `def sum(xs: Seq[Int])` | `sum(Seq(1,2,3))` | 调用方手上已经有一串 |
| 可变参数 | `def sum(xs: Int*)` | `sum(1,2,3)` | 调用方是现列出来的 |

### 完整可跑的版本

```scala
object Step5 extends App {
  def sum(xs: Int*): Int = {
    var total = 0
    for (x <- xs) {
      total = total + x
    }
    total
  }

  println(sum(1, 2, 3))
  println(sum())
  println(sum(10, 20))
}
```

输出：

```
6
0
30
```

三行分别对应：给三个数得 6、**一个都不给得 0**、给两个得 30。

第二行值得注意：`sum()` 传了零个参数，也能正常调用。因为 `Int*` 的“零个或多个”确实允许零个，此时 `xs` 是空的，循环一次都不执行，返回初始值 0。

### 什么时候该用，什么时候不该用

**该用**：调用处天然是“列几个出来”，个数在写这一行时就知道。

**不该用**：调用方手上已经是个 `Seq`，再展开反而添麻烦：

```scala
val nums = Seq(1, 2, 3)

sum(nums)          // 报错：类型不匹配
sum(nums: _*)      // 能跑，但多写了一层
```

`nums: _*` 是“把一串拆成多个参数”的写法。要写这个符号，就说明在这个场景里可变参数不如直接收 `Seq`。

所以判断标准是：**看调用方手上的东西是“几个值”还是“一串值”**。前者用可变参数，后者用集合参数。

### 真实代码里到处都是

| 你见过的写法 | 它其实就是可变参数 |
|---|---|
| `List(1, 2, 3)` | `List.apply(1, 2, 3)` |
| `Seq("clk", "din")` | `Seq.apply(...)` |
| `Map("a" -> 1, "b" -> 2)` | `Map.apply(...)` |

SpinalHDL 里最典型的是 `Cat`——把几根信号按顺序拼成一根更宽的：

```scala
Cat(addr, data, valid)     // 三根拼成一根
```

要拼几根，就在括号里列几根。这是可变参数最自然的用法。

### 方法体里的 xs 是什么

`Int*` 在方法体里就是一个 `Seq[Int]`。所以 `for (x <- xs)` 能直接遍历，你也能对它调 `length`、`sum`、`map` 这些集合方法。

**声明时写 `Int*`，用的时候当 `Seq[Int]`** ——记住这一点，很多疑惑就没了。

`for` 的完整用法 Lab 04 会讲，这里先看懂大意。

## 作业

五道题都在练同一件事：**怎么设计一个不容易被用错的接口**。

| 题   | 你产出的东西       | 练什么               |
| --- | ------------ | ----------------- |
| 1   | 四种创建方式       | 默认参数省事，但位置仍然要数清楚  |
| 2   | 两个内容相反的 Span | 命名参数让意图写在脸上       |
| 3   | `makePort`   | 位置参数的陷阱           |
| 4   | `UartConfig` | 一组默认值在真实项目里的形态    |
| 5   | `sum2`       | 可变参数 vs 集合参数，各适合谁 |

**第 3 题的结论最重要**：参数类型相同、又不用名字，编译器帮不了你。这个结论在 Lab 04 生成端口时会反复应验——那里的 `Port(name, dir, width)` 是 String 加两个 Int，传反了照样编译通过。

作业在文件末尾，注释状态。填空后取消注释，用 `runMain lab03.HW1` 跑。

### 作业一 · 四种方式造同一个配置

**这道题在练什么**：默认参数省了打字，但没省“数位置”这件事。

**准备**：用第一步那个 Config，再加一个名字字段：

```scala
case class Config(width: Int = 8, depth: Int = 16, hasEnable: Boolean = false, name: String = "unnamed")
```

**任务**：用四种方式各造一个，全部打印出来：

| 第几个 | 要求 | 写法提示 |
|---|---|---|
| 1 | 全默认 | `Config()` |
| 2 | 只改 name | 必须写 `name = "..."` |
| 3 | 只改 depth | 必须写 `depth = ...` |
| 4 | 四个全给，但顺序打乱 | 全部命名参数 |

**观察重点**：第 2、3 个为什么不写名字就不行？第 4 个顺序打乱为什么还能对？

### 作业二 · 两个内容相反的 Span

**这道题在练什么**：命名参数让“哪个是起点、哪个是终点”写在脸上。

**任务**：

```scala
case class Span(start: Int, end: Int)

val a = Span(10, 20)
val b = Span(start = 20, end = 10)
```

打印 `a`、`b`，再打印 `a == b`。

| 表达式 | 期望 |
|---|---|
| `a` | `Span(10,20)` |
| `b` | `Span(20,10)` |
| `a == b` | `false` |

**想一想**：如果写成 `Span(20, 10)`（不带名字）造 b，结果和现在一样吗？什么时候会不一样？

### 作业三 · 位置参数的陷阱

**这道题在练什么**：参数类型相同、又不写名字时，编译器帮不了你。**这是本章最重要的结论。**

**任务**：写

```scala
def makePort(name: String, width: Int, depth: Int): String =
  name + ":" + width + "/" + depth
```

然后调两次：

| 调用方式 | 写法 |
|---|---|
| 纯位置 | `makePort("ram", 8, 16)` |
| 命名参数（width 和 depth 换顺序写） | `makePort("ram", depth = 16, width = 8)` |

两次结果应该完全一样：`ram:8/16`。

**要回答的问题**：如果 `makePort` 的参数全是 Int（没有那个 String），并且调用时都不写名字，编译器能发现你传反了吗？

想清楚再往下读——答案是**不能**。因为 `Int` 和 `Int` 在类型上没区别。这就是 Lab 04 里 `Port(name, dir, width)` 传反了照样编译的原因。

### 作业四 · 一组默认值的实际形态

**这道题在练什么**：真实项目里，默认参数不是“一两个”，而是一整组。

**任务**：

```scala
case class UartConfig(baud: Int = 115200, dataBits: Int = 8, stopBits: Int = 1)
```

造三个：

| 第几个 | 要求 | 期望的完整值 |
|---|---|---|
| 1 | 全默认 | 115200 / 8 / 1 |
| 2 | 只改波特率为 9600 | 9600 / 8 / 1 |
| 3 | 波特率 9600 + 数据位 7 | 9600 / 7 / 1 |

**观察重点**：第 3 个只写了两个参数，`stopBits` 为什么还是 1？

### 作业五 · 同一个求和，换成收一串

**这道题在练什么**：亲手对比“可变参数”和“集合参数”。第五步给了判断标准，这题让你验证它。

**任务**：把第五步那个 `sum(xs: Int*)` 改写成接收一串整数的版本，方法名叫 `sum2`，参数类型写成 `Seq[Int]`。函数体几乎不用改，因为 `Int*` 在方法体里本来就是 `Seq[Int]`。

| 调用 | 期望 |
|---|---|
| `sum2(Seq(1, 2, 3))` | 6 |
| `sum2(Seq())` | 0 |
| `sum2(Seq(10, 20))` | 30 |

**关键的一步**：写完之后加一段对比，这是本题的重点。

```scala
val nums = Seq(1, 2, 3)

println(sum2(nums))        // 能跑：直接传
println(sum(nums))         // 报错
println(sum(nums: _*))     // 加上 : _* 才能跑
```

`sum` 就是第五步那个可变参数版本。看清楚这个对比：**手上已经是一串时，集合参数版本直接传，可变参数版本要先拆一次。**

**要回答的问题**：根据这个对比，什么情况下该用可变参数、什么情况下该用集合参数？

答案在第五步的“什么时候该用”那张表里，但**要用自己的话说一遍**。能讲清“看调用方手上是几个值还是一串值”，这题才算过。

## 学完自问

- `def f(x: Int = 3)` 里冒号和等号各表示什么？
- `Config(16)` 里的 16 落在哪个参数上？
- 命名参数能打乱顺序吗？位置参数能写在命名参数后面吗？
- 两个参数都是 Int，传反了编译器为什么不报错？怎么防？
- copy 会改原对象吗？这个性质为什么重要？
- `xs: Int*` 在方法体里是什么？

---

上一站：[Lab 02 · val / var / def](Lab02_val_var_def.md)
下一站：[Lab 04 · if 与 for](Lab04_if_for.md)
