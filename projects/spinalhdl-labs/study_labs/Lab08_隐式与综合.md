# Lab 08 · 隐式转换与综合练习

这一章分两半：前半讲一个新语法，后半把前面七章全部用上。

**前半回答一个问题**：SpinalHDL 里 `3 bits` 这种写法是怎么来的？`bits` 明明不是 Int 自带的方法。

**后半是收口**：写四个方法，把「配置 → 端口列表 → 文本」这条链走通。走完你就有了一个能生成 Verilog 的小工具。

## 本章路线

两半：**前半解决一个具体疑问（`3 bits` 到底怎么来的），后半把前面七章全部用上。**

### 第一部分：隐式转换（第 1-3 步）

#### 第 1 步：给 Int 加方法

**解决什么**：`Int` 是 Scala 内置类型，源码不在你手上，可你很想让它有 `.bits` 这种方法——把 `8` 变成 `[7:0]`。

**产出**：`implicit class` 包装类。编译器发现 `8.bits` 找不到方法时，会自动把 `8` 包一层再调。

**关键**：`extends AnyVal` 让这层包装在运行时消失，不产生额外对象，没有性能开销。

#### 第 2 步：不 import 会怎样

**解决什么**：隐式转换**不是自动生效的**，必须先导入。

**产出**：亲眼看到 `value bits is not a member of Int`，理解「为什么要写 `import WidthOps._`」。

**和第 1 步的关系**：第 1 步教会怎么写，这一步告诉你「不 import 就白写」。

#### 第 3 步：中缀写法

**解决什么**：SpinalHDL 里 `3 bits` 看着像语法，其实 `bits` 就是个方法，只是写成了中缀形式。

**产出**：知道 `8 bits` 完全等价于 `8.bits`，而且需要 `import scala.language.postfixOps` 才不报警告。

**这一步是全章的高潮**——它解开了「`3 bits` 到底怎么回事」这个从第一次看 SpinalHDL 就悬着的疑问。

### 第二部分：综合练习

**解决什么**：前七章学的都是零件，得有个地方把它们装成一台机器。

**产出**：四个方法——`clog2` / `addrBits` / `portLine` / `genModule`，从配置一路生成到完整的 Verilog 模块。

**为什么放最后**：它同时用到循环（Lab 04）、集合（Lab 05）、字符串插值（Lab 06）、Option 和 match（Lab 07）。前面任何一章跳过，这里都会卡住。

**怎么用**：文件里给了骨架，四个方法是 `???`。填一个跑一个 Check，四关全过就通关。

### 一句话总结

> **前半段解开一个具体疑问（`3 bits` 的来历），后半段把七章的零件装成一台机器。**

练习部分**没有新语法**，只有「你能不能把学过的东西组合起来」。

## 怎么跑

文件：`src\main\scala\lab08\Lab08.scala`。

```
D:\DevTools\sbt\sbt.cmd "runMain lab08.Step1"
```

综合练习填完一个方法跑一个检查：

```
D:\DevTools\sbt\sbt.cmd "runMain lab08.Check1"
```

---

# 第一部分：隐式转换

## 第一步：给 Int 加方法

### 它解决什么问题

`Int` 是 Scala 内置的类型，源码不在你手上，没法加方法。

但有些方法你很想让 Int 有。比如「把一个数字转成 Verilog 的位宽描述」：

```scala
8  →  "[7:0]"
16 →  "[15:0]"
```

不能改 Int，怎么办？

Scala 的解法叫**隐式转换**：写一个「包装类」，编译器发现 `8.bits` 里的 `bits` 不是 Int 的方法时，自动把 `8` 包成 `new IntOps(8)`，再调 `.bits`。

### 代码

```scala
object WidthOps {
  implicit class IntOps(val x: Int) extends AnyVal {
    def bits: String = "[" + (x - 1) + ":0]"
    def mask: Int = (1 << x) - 1
  }
}

object Step1 extends App {
  import WidthOps._

  println(8.bits)
  println(1.bits)
  println(4.mask)
}
```

输出：

```
[7:0]
[0:0]
15
```

### 逐句拆

**`implicit class IntOps(val x: Int)`**

声明一个「隐式包装类」。它接收一个 Int，存进字段 `x`。

`implicit` 这个词告诉编译器：**当有人对一个 Int 调用它没有的方法时，可以试着用这个类包一下。**

**`extends AnyVal`**

两件事：

- `extends` 是「继承」，Lab 01 的 `object Step1 extends App` 就见过
- `AnyVal` 是 Scala 里所有值类型（Int、Boolean、Double）的公共父类

合起来的效果：**这个包装在运行时不存在**。编译器只把它当语法便利，编完就抹掉，不产生额外对象，没有性能开销。

**`def bits: String = "[" + (x - 1) + ":0]"`**

真正的方法。`x` 就是被包装的那个整数。所以 `8.bits` 里 `x` 是 8，算出来 `[7:0]`。

**`import WidthOps._`**

不导入，这套包装就不生效。下一节专门讲。

### 为什么 8 位是 `[7:0]`

Verilog 的位宽写法是「高位下标:低位下标」，而位宽从 0 开始数：

- 1 位：[0:0]
- 8 位：[7:0]
- 16 位：[15:0]

所以是 `w - 1`，不是 `w`。**这个 `-1` 是 Verilog 的规定，不是数学推导**，记住就行。

---

## 第二步：不 import 会怎样

这一步没有代码要跑，只有一个实验。

文件里有个注释掉的 object：

```scala
// object Step2 extends App {
//   println(8.bits)
// }
```

把注释取消，编译会失败：

```
value bits is not a member of Int
```

翻译：**「bits」不是 Int 的成员**。

### 这个报错说明了什么

它证明隐式转换不是自动生效的——**必须先 import**。

编译器的逻辑是：

1. 看到 `8.bits`
2. 查 Int 有没有 `bits` 方法 → 没有
3. 查当前作用域里有没有能包装 Int 的隐式类 → 有 `WidthOps._`，于是包一下再调
4. 如果没 import，第 3 步就找不到，报错

### 为什么要有这个限制

因为隐式转换能「凭空增加方法」，太自由了。如果全局生效，你引入两个库，各自给 Int 加了个叫 `size` 的方法，编译器就不知道该用哪个。

**要求显式 import，是为了让你知道「这个方法是从哪来的」。**

看完记得把注释改回去，否则整个文件编译不过。

---

## 第三步：中缀写法，`3 bits` 的来历

### 代码

```scala
object Step3 extends App {
  import scala.language.postfixOps
  import WidthOps._

  println(8 bits)
  println(8.bits)
}
```

输出：

```
[7:0]
[7:0]
```

### 两种写法完全一样

`8 bits` 和 `8.bits` 是同一个调用。

Scala 允许把「只有一个参数的方法」写成中缀形式：

| 常规写法 | 中缀写法 |
|---|---|
| `8.bits` | `8 bits` |
| `8.max(3)` | `8 max 3` |

所以 `3 bits` 里的 `bits` **不是关键字，也不是语法**，就是一个方法。只是写成了中缀形式。

### `postfixOps` 是什么

`8 bits` 这种「无参数方法用中缀写」的形式，需要导入 `scala.language.postfixOps` 才能用，否则编译器会警告。

这个 import 是在说：「我知道这种写法有歧义风险，但我确定要用。」

### 为什么 SpinalHDL 爱这么写

先说清楚：下面两行是 **SpinalHDL 的写法**。`Bits` 和 `UInt` 是**硬件类型**，属于接下来才学的内容——**这里不用管它们干什么，只看语法形状**。

```scala
val data = Bits(8 bits)          // 一个 8 位宽的硬件信号
val addr = UInt(4 bits)          // 一个 4 位宽的无符号数
```

拆开看这两行：

| 部分 | 是什么 |
|---|---|
| `Bits` / `UInt` | SpinalHDL 的硬件类型（**还没学**） |
| `(8 bits)` | 本节讲的隐式转换 |
| 整体读作 | 「8 位宽的 Bits」 |

比写成 `Bits(8.bits)` 顺眼得多——这也是 `bits` 这个隐式方法存在的唯一理由：**让代码读起来像自然语言**。

**现在你知道了：那个 `bits` 背后是一个隐式包装类，最终调用 `"[" + (8-1) + ":0]"`。**

等开始写 SpinalHDL 时，`8 bits`、`cfg.width.bits` 这类写法会天天见到，到那时你已经知道它的底层是怎么回事了。

---

# 第二部分：综合练习

## 目标

写四个方法，从配置一路生成到 Verilog 文本：

```
ModuleConfig
   ↓ clog2 / addrBits      算位宽
   ↓ portLine              每个端口转一行
   ↓ genModule             拼成完整模块
Verilog 文本
```

文件里已经给了骨架，四个方法都是 `???`。

`???` 是 Scala 内置的占位符，**能编译**，但运行到那一行会抛 `NotImplementedError`。填好代码后把它删掉。

## 四个方法

### 1. `clog2(n: Int): Int`

存 n 个东西要几根地址线。直接抄 **Lab 02 作业六** 的写法。

| 输入 | 输出 |
|---|---|
| 1 | 0 |
| 2 | 1 |
| 4 | 2 |
| 16 | 4 |
| 17 | 5 |

### 2. `addrBits(depth: Int): Int`

深度转地址位宽，但 `depth <= 1` 时返回 **1**（不是 0）。

| 输入 | 输出 |
|---|---|
| 1 | 1 |
| 2 | 1 |
| 16 | 4 |
| 17 | 5 |

**为什么 1 要特殊处理**：`clog2(1)` 是 0，但 Verilog 不允许零位宽端口，所以至少给 1 位。这个判断 Lab 02 作业六讲过。

### 3. `portLine(p: Port): String`

一个 `Port` 转一行文本，**不带逗号**。

| Port | 输出 |
|---|---|
| `Port("clk", "input", 1)` | `  input wire clk` |
| `Port("din", "input", 8)` | `  input wire [7:0] din` |
| `Port("dout", "output", 16)` | `  output wire [15:0] dout` |

规则：
- 两个空格缩进
- `dir` 原样用（input / output / inout）
- `wire` 固定
- 宽度为 1 时不写位宽
- 宽度大于 1 时写 `[w-1:0]`，后面空一格再接名字

**提示**：`match` 按 dir 分情况（Lab 07 作业六），或者用字符串插值直接拼（Lab 06）。

### 4. `genModule(cfg: ModuleConfig): String`

拼出完整模块。这是最终目标。

`ModuleConfig` 有五个字段：

| 字段 | 默认值 | 作用 |
|---|---|---|
| `name` | `"top"` | 模块名 |
| `width` | 8 | 数据位宽 |
| `depth` | 16 | 深度（决定地址线根数） |
| `hasEnable` | false | 是否加一个 en 端口 |
| `resetName` | `None` | 可选复位端口名 |

生成的模块应该包含：

```
module <name> (
  <clk>
  <地址线若干根>
  <din>
  <dout>
  <可选：en>
  <可选：reset>
);
endmodule
```

**端口之间要有逗号，最后一个不能有。**

**提示**：
- 地址线用 `for ... yield` 生成（Lab 04）
- 可选端口用 Option 转序列（Lab 07 第八步）
- 拼接用 `++`（Lab 05）
- 逗号用 `mkString(",\n")`（Lab 06）

## 四个检查

每填好一个方法，跑对应的 Check：

| 检查 | 验证什么 | 跑法 |
|---|---|---|
| Check1 | `clog2` | `runMain lab08.Check1` |
| Check2 | `addrBits` | `runMain lab08.Check2` |
| Check3 | `portLine` | `runMain lab08.Check3` |
| Check4 | `genModule` | `runMain lab08.Check4` |

**顺序不能乱**，因为后面的依赖前面的。

Check4 会打印四个模块：

| 配置 | 看点 |
|---|---|
| `name="fifo", width=16, depth=64` | 64 深需要 6 根地址线 |
| 全默认 | 16 深需要 4 根，没有 en、没有 reset |
| `name="reg8", width=8, depth=1, hasEnable=true` | 深度 1 也要 1 根地址线；多了 en |
| `name="ram", width=32, depth=256, resetName=Some("rst_n")` | 256 深需要 8 根；多了 rst_n |

四个都能打印出结构正确的文本，这一章就过了。

---

## 学完自问

- `implicit class` 为什么必须 import 才生效？
- `extends AnyVal` 有什么用？
- `3 bits` 里的 `bits` 是什么？为什么能这么写？
- `genModule` 里如果不用 `mkString`，自己用 `for` 加逗号，会遇到什么问题？
- 从 `ModuleConfig` 到最终文本，经过了哪几步？

---

上一站：[Lab 07 · Option 与 match](Lab07_Option_match.md)

到这里语法部分就完了。下一步是 SpinalHDL——用同样的思路（配置 → 结构 → 文本），但把字符串换成真实的硬件对象。
