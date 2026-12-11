# Lab 01 · class / object / case class

这个 lab 只解决一件事：怎么把一组相关的参数打包成一个东西。

**从这一版起，讲解里的每段代码都是完整的、能直接跑的。** 不用从碎片里拼，敲进去按运行就出结果。

## 本章路线

六步是一条链，每一步都为下一步铺路：

1. 先用手写的方式造个类，看看能干什么
2. 去掉一个 `val`，发现字段就读不到了——这是 `val` 的必要性
3. 换成 `case class`，编译器把这堆样板代码全包了
4. 用一个实验确认 case 到底替你改了什么（相等判断）
5. 讲另一种东西 `object`——全局只要一份的那种
6. 把 class 和 object 配成一对，就是伴生对象

前两步是“最笨的写法”，第三步开始省事，第四步验证省了哪些，第五、六步换到另一个维度：不是造很多个，而是只要一个。

走完第六步，Spada 代码里 `case class Lab04Config(...)` 那种写法就没有黑盒了。

## 怎么跑

只有一个文件：`src\main\scala\lab01\Lab01.scala`。

里面按步骤放了六个小程序，对象名是 `Step1` 到 `Step6`，**每段都自带 `object`，可以单独跑**。

```bash
cd /d "D:\Paper\Spada\Spada_hardware\Codex\Scala_study"
D:\DevTools\sbt\sbt.cmd "runMain lab01.Step1"
```

改数字就是跑第二步：`runMain lab01.Step2`。六个步骤可以同时留在文件里，互不影响。

## 先看一个具体的问题

假设你要写一个生成硬件的程序，需要往下传三个参数：位宽 8、深度 16、有没有使能。

最直接的办法是定三个分开的值：

```scala
val width = 8
val depth = 16
val hasEnable = true
```

然后在一个方法里一个个传。这样能跑，但有两个麻烦。

第一，参数一多就记不住顺序。`build(8, 16, true)` 里那个 16 到底是深度还是别的？编译器也不知道，因为 `Int` 和 `Int` 长得一样，你把 8 和 16 传反了它照样收。

第二，以后想加参数，所有调用处都得改。

要解决这两个麻烦，就得把几个值捆成一个有名字的整体。这就是这一章要讲的类。

## 第一步：最简单的类，能读字段

```scala
object Step1 extends App {
  class Config(val width: Int, val depth: Int)

  val c = new Config(8, 16)
  println(c.width)
  println(c.depth)
}
```

跑出来是两行：

```
8
16
```

逐句看。

`class Config(val width: Int, val depth: Int)` 定义了一个新类型叫 `Config`。括号里是构造参数，规定了"造一个 Config 的时候要给什么"。

两个 `val` 很关键，它让参数变成**字段**，造出对象之后还能读。去掉 val 就读不到了，第二步验证这件事。

`new Config(8, 16)` 是"照模板造一个出来"。`new` 就是"造"的意思，造出来的东西叫**对象**或**实例**。

`val c = ...` 给这个对象起名叫 `c`。

`c.width` 里的**点号**表示"从 c 里面取 width"。是点号 `.`，不是冒号。

> 上面那个 `class` 写在 `object Step1` 里面。实际项目里它通常写在文件最外层，效果一样。放里面是为了让六个步骤能共存、各自独立跑。

## 第二步：去掉 val，看会怎样

这一步**故意跑不了**，目的是让你亲眼看一次报错。

```scala
// object Step2 extends App {
//   class Config(width: Int, val depth: Int)
//
//   val c = new Config(8, 16)
//   println(c.depth)      // 这行没问题
//   println(c.width)      // 这行编译不过
// }
```

把注释去掉，运行 `runMain lab01.Step2`，会看到：

```
value width is not a member of lab01.Step2.Config
```

翻译过来是"Config 里没有 width 这个东西"。

原因：不加 `val` 的构造参数，性质跟方法参数一样，构造完就丢了，对象里什么都没留。加了 `val` 才成为字段。

**记住这条报错**：看到 `is not a member of`，第一反应就是"这个字段没写 val"。

看完把注释改回去，不然后面编译不过。

## 第三步：换成 case class

```scala
object Step3 extends App {
  case class Config(width: Int, depth: Int)

  val c = Config(8, 16)
  println(c)
  println(c.width)
}
```

输出：

```
Config(8,16)
8
```

两个变化：`Config(8, 16)` 前面**没有 new** 了；`println(c)` 直接打出内容，不是一串地址。

第二点值得多说一句。`println(一个对象)` 时，Scala 会自动调用这个对象的 **`toString`** 方法，把它转成文字。普通 class 默认的 `toString` 只能给出“类名@一串编号”，看不出里面装了什么；case class 让编译器重写了它，所以能打出 `Config(8,16)`。

这两个变化都是 `case` 带来的。它让编译器自动写了一批代码，下面是完整清单。

## case 白送的六样东西

```scala
case class Config(width: Int, depth: Int)
```

这一行，编译器自动生成了：

| 生成的东西 | 有什么用 | 没有它会怎样 |
|---|---|---|
| 每个参数自动加 `val` | `c.width` 能读 | 得自己写 val |
| 伴生对象 + `apply` | `Config(8,16)` 省 new | 必须写 new |
| `equals` / `hashCode` | `c1 == c2` 比内容 | 比地址，永远 false |
| `toString` | 打印成 `Config(8,16)` | 打印成一串哈希 |
| `copy` | 复制一份改几个字段 | 得自己重新 new |
| `unapply` | 支持 `case Config(w, d)` 拆开 | 不能解构（Lab 07 用） |

前四项下面马上验证，`copy` 在 Lab 03，`unapply` 在 Lab 07。

## 第四步：== 到底比什么

```scala
object Step4 extends App {
  class Plain(val width: Int)
  case class Data(width: Int)

  val p1 = new Plain(8)
  val p2 = new Plain(8)
  println("普通 class: " + (p1 == p2))

  val d1 = Data(8)
  val d2 = Data(8)
  println("case class: " + (d1 == d2))
}
```

输出：

```
普通 class: false
case class: true
```

p1 和 p2 里装的都是 8，但 `==` 给 false。因为普通 class 的 `==` 比的是"是不是同一个对象"，两个 new 出来的是两个对象。

Data 那边是 true，因为 case class 把 `==` 改成了比字段内容。

## 第五步：object 是什么，什么时候该用它

前面造的 Config 是模板，能造无数个，每个装不同的值。

但有些东西**全局只需要一个**：一堆常量、一组工具函数、程序的入口。这类东西如果也用 class，你就得自己保证"别不小心造了第二个"，而且每用一次都得多写一个 new。

Scala 用 object 解决这件事。

```scala
object Step5 extends App {
  object Widths {
    val MaxWidth = 64
    def mask(w: Int): Int = (1 << w) - 1
  }

  println(Widths.MaxWidth)
  println(Widths.mask(4))
  println(Widths.mask(8))
}
```

输出：

```
64
15
255
```

**object 定义的就是"那一个对象"本身，不是模板。** 你写下来的时候它就已经存在了，不需要 new，也造不出第二个。

和 class 对比：

| | class | object |
|---|---|---|
| 是什么 | 模板 | 就是那一个 |
| 要 new 吗 | 要 | 不要 |
| 能有几个 | 无数个 | 只有一个 |

所以 `Widths.MaxWidth` 能直接用——Widths 已经是个具体对象了。

**三个典型用途**，你以后天天见：

放常量。像 `MaxWidth = 64` 这种全局配置值。

放工具函数。`mask(w)` 这种不依赖任何对象数据的计算，塞进 object 当"工具箱"。

当程序入口。你现在每个文件开头的 `object Step1 extends App` 就是——`extends App` 告诉 Scala"从这个对象开始执行"。

SpinalHDL 里到处都是 object：`SpinalConfig`、`Utils`、`SpinalVerilog`，都是这个套路。

`mask(4)` 为什么是 15？`1 << 4` 是把 1 左移四位得 16，减一是 15，二进制正好四个 1。

## 第六步：伴生对象——为什么需要它

先看问题。

`new Config(8)` 写起来啰嗦。而且如果你想给 Config 这个类型配一些"跟类型绑定、但不属于任何具体对象"的东西——比如一个现成的默认配置、一个按参数造对象的工厂方法——放哪儿？

放全局变量里？能work，但组织散乱，用的人不知道去哪找。

放 class 里面？class 里放的是"每个实例各有一份"的东西，全局唯一的东西塞不进去。

Scala 的解法：**允许 class 和 object 同名，并且写在同一个文件里。它们会成为一对搭档，共享同一个名字空间。**

```scala
object Step6 extends App {
  class Config(val width: Int)

  object Config {
    val Default: Config = new Config(8)
    def apply(width: Int): Config = new Config(width)
  }

  val a = new Config(16)
  val b = Config(32)
  val c = Config.Default

  println(a.width)
  println(b.width)
  println(c.width)
}
```

输出：

```
16
32
8
```

**先看这三行怎么来的。**

`val a = new Config(16)` 是老写法，正常 new 一个。

`val c = Config.Default` 读的是伴生对象里那个现成的默认配置，不用自己造。

`val b = Config(32)` 最特别：没写 new，但能过。因为 Scala 看到"名字(参数)"这种形式，会去那个 object 里找叫 `apply` 的方法，找到就调用。

**所以伴生对象里那两行各干什么**：

`val Default: Config = new Config(8)` 提供一个现成的默认值。谁要默认配置就写 `Config.Default`，不用每次 `new Config(8)`。

`def apply(width: Int): Config = new Config(width)` 是工厂方法。有了它，`Config(32)` 就等于 `new Config(32)`，少打四个字符。

**为什么叫"伴生"**：class 和 object 同名、同文件，编译器把它们看成一起出生的一对。这不只是名字关系——伴生对象**能访问 class 的 private 成员**，反过来也一样。这是"伴生"的实际意义，你现在用不到，知道有这回事就行。

**和 case class 的关系**：第三步 `case class Config(width, depth)` 之所以能省掉 new，就是因为编译器自动生成了这个伴生对象和 apply。你手写一遍第六步，等于亲眼看了 case 替你写的东西长什么样。

**实际项目里这个模式用得极多**。SpinalHDL 的配置类通常长这样：

```scala
case class SpadaConfig(width: Int, depth: Int)

object SpadaConfig {
  def apply(width: Int, depth: Int) = new SpadaConfig(width, depth)  // case 自动生成
  val Default = SpadaConfig(8, 16)                                    // 手写的便捷默认值
}
```

你以后读作者代码，看到 `object XxxConfig` 就知道它是那个配置类的伴生对象，里面放的是默认值和工厂方法。

三种写法完全等价：

```scala
new Config(8)          // 直接 new
Config.apply(8)        // 显式调 apply
Config(8)              // 简写，Scala 自动调 apply
```

## 三个东西怎么选

写数据类用 `case class`，绝大多数情况都是它。

有复杂行为、要自己控制相等判断的，用普通 `class`，这种在 Scala 里少见。

全局只要一份的（常量、工具函数、程序入口），用 `object`。

## 作业

| 题 | 你产出的东西 | 练什么 |
|---|---|---|
| 1 | 一个配置对象 | 最小可用：造出来、读字段、打印 |
| 2 | 一次编译错误 | 亲手确认 `val` 的必要性 |
| 3 | `copy` + `eq`/`==` 对比 | 不可变数据怎么“修改” |
| 4 | `isLegal` | 把 `object` 当工具箱用 |
| 5 | 手写的伴生对象 | 把 `case` 替你做的事亲手做一遍 |

**作业五是这章的收口**：前面都是“case 帮你做了什么”，这一题让你自己写 `toString`、自己写 `apply`，写完就知道 `case` 到底省了多少。

作业也给你能跑的空壳。在同一个文件末尾加这些 object，填空后按编号运行。

### 作业一 · 造一个配置，读它的字段

**这道题在练什么**：最小可用的 case class——造出来、读字段、打印。

```scala
object HW1 extends App {
  case class Config(width: Int, depth: Int)
  // 1. 造一个 width=8、depth=16 的配置
  // 2. 打印整个对象
  // 3. 单独打印 depth
}
```

| 输出 | 期望 |
|---|---|
| 第 1 行 | `Config(8,16)` |
| 第 2 行 | `16` |

**观察重点**：第一行为什么是 `Config(8,16)` 而不是一串地址？这是 `toString` 在起作用。

### 作业二 · 只给一个字段加 val

**这道题在练什么**：亲手确认 `val` 决定的是「外部能不能读」，不是「有没有这个字段」。

```scala
object HW2 extends App {
  class Config(width: Int, val depth: Int)   // 注意：只有 depth 有 val
  val c = new Config(8, 16)
  println(c.depth)                            // 能跑
  // println(c.width)                         // 取消这行，会编译失败
}
```

分两步做：

| 步骤 | 做什么 | 结果 |
|---|---|---|
| 1 | 按原样跑 | 打印 `16` |
| 2 | 取消最后一行注释 | 编译失败 |

**要回答的问题**：把报错原文抄下来。然后想一层：`width` 在**类内部**还能不能读到？

（提示：如果类里有个方法用了它，编译器会为它生成一个 private 字段——所以“读不到”只对外部成立。）

**注意**：别给两个参数都加 `val`。那样两行都能跑通，这题就失去意义了。

### 作业三 · 用 copy 派生新配置

**这道题在练什么**：不可变数据怎么“修改”——造一个新的，旧的永远不动。

```scala
object HW3 extends App {
  case class Config(width: Int, depth: Int)
  val base = Config(8, 16)
  // 用 copy 造一个新对象，只把 depth 改成 32，叫 wide
  // 打印 base 和 wide
  // 打印 base eq wide
  // 打印 base == wide
}
```

| 输出 | 期望 |
|---|---|
| `base` | `Config(8,16)` |
| `wide` | `Config(8,32)` |
| `base eq wide` | `false` |
| `base == wide` | `false` |

**观察重点**：`base` 打印出来还是 `8,16`，说明 copy 没动它。

`eq` 和 `==` 都是 false，但原因不同：`eq` 说“不是同一个对象”，`==` 说“内容也不一样”。

**再进一步**：加一句 `base.copy()`，看它的 `eq` 和 `==` 分别是什么。那个结果才能区分这两者的含义。

### 作业四 · 用 object 当工具箱

**这道题在练什么**：`object` 里放常量 + 工具函数，这是它最常见的用途。

```scala
object HW4 extends App {
  object Widths {
    val MaxWidth = 64
    val MinWidth = 1
    // 写一个 isLegal(w: Int): Boolean，判断 w 在不在这个范围内
  }
  // 测 0、8、64、65
}
```

| 调用 | 期望 |
|---|---|
| `Widths.isLegal(0)` | `false` |
| `Widths.isLegal(8)` | `true` |
| `Widths.isLegal(64)` | `true` |
| `Widths.isLegal(65)` | `false` |

**提示**：`w >= MinWidth && w <= MaxWidth`，`&&` 读作“并且”。

**观察重点**：64 返回 true、65 返回 false，说明用的是 `<=` 而不是 `<`。边界写错一位，这类函数就废了。

### 作业五 · 手写一遍 case 替你做的事

**这道题在练什么**：把 `case class` 自动生成的东西亲手写出来。写完就不会觉得它是魔法了。

**任务**：不用 case class，只用普通 class + 伴生对象，让下面这段能跑：

```scala
object HW5 extends App {
  // 你需要在这里定义 class Config 和 object Config
  val c = Config(8)
  println(c.width)      // 8
  println(c)            // 要打出 Config(width=8)
}
```

| 输出 | 期望 |
|---|---|
| 第 1 行 | `8` |
| 第 2 行 | `Config(width=8)` |

**你需要自己凑齐三样**：

| 要写什么 | 不写会怎样 |
|---|---|
| `class Config(val width: Int)` | 少了 `val`，`c.width` 读不到 |
| `object Config { def apply(...) }` | 少了 apply，`Config(8)` 编译不过 |
| `override def toString` | 不重写，打印出的是 `Config@1b6d3586` |

**提示**：`override` 的意思是覆盖父类已有的同名方法。每个类都自带一个 `toString`，默认那个只会打“类名@编号”。

**收口**：写完数一下这题一共写了几行。然后回头看第三步的 `case class`——它只用一行，就换来了上面全部。差的那部分，就是 `case` 替你干的活。

## 学完自问

- `class Config(width: Int)` 和 `class Config(val width: Int)`，差别在哪？
- `Config(8)` 能省 new，靠的是什么机制？
- 伴生对象要满足哪两个条件？
- case class 自动生成了六样东西，各用一句话说清。
- 两个内容相同的普通 class 对象，`==` 是 true 还是 false？为什么？
- `c.width` 里那个点号是什么意思？
- 为什么 `val c = new Config(8,16)` 不能直接写在文件最外层？

---

上一站：[Lab 00 · 预备知识](Lab00_预备知识.md)
下一站：[Lab 02 · val / var / def](Lab02_val_var_def.md)
