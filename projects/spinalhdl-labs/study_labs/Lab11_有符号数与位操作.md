# Lab11 · 有符号数与位操作

Lab10 用的全是 `UInt`（无符号）。这一课补上另一半：`SInt`（有符号），以及从一段位里切出几段、把几段拼回一段。

**这两样东西在 SPADA 里到处都是**——FP64 运算要用有符号数，CSR 稀疏格式解析要从一个 64 位的字里切出行号、列号、值。

## 这节课要学会什么

- `SInt` 是补码，`-1` 为什么是 `0xFF`
- `asUInt` / `asSInt` 是干什么的，为什么它们**不产生电路**
- 端口上明明一样，为什么还要分 `SInt` 和 `UInt`
- 位切片 `w(7 downto 4)` 怎么用
- 拼接 `Cat(hi, lo)` 怎么用，为什么结果要 `.asUInt`

## 怎么跑

代码文件：`src/main/scala/lab11/Lab11.scala`

| 对象 | 生成什么 | 这一课要看的 |
|---|---|---|
| `Step1` | `SIntDemo.v` | **五个输出，五种转换**，位到底变没变 |
| `Step2` | `SliceDemo.v` | 一个 8 位切成两个 4 位 |
| `Step3` | `CatDemo.v` | 两个 4 位拼回 8 位 |
| `Step4` | `ByteSwap.v` | 切片 + 拼接做字节交换 |

```
D:\DevTools\sbt\sbt.cmd "runMain lab11.Step1"
```

正文读完就能动手。文末有一个附录，收了三个容易踩的坑，卡住时再翻。

## 第 1 步：`SInt` 是补码

**这一步做什么**：造一个模块，**五个输出**，一次覆盖所有转换情况：

| 输出 | 做什么 |
|---|---|
| `passA` | `SInt` 进、`SInt` 出——**不转** |
| `aAsUnsigned` | `SInt` 进、`UInt` 出——**要转** |
| `sumAsSigned` | 有符号加法的和，`SInt` 出口 |
| `sumAsUnsigned` | **同一个和**，`UInt` 出口 |
| `aIsNegative` | 取符号位 |

**为什么要做这个**：一次看全所有转换方向，以后不会靠猜。**特别是第 3、4 组——同一个加法、两种出口**，这是最能说明「位一样、标签不同」的例子。

> **本节较长，分三段读**：
>
> 1. **补码和位宽**：从「补码：同样是 8 位，两种读法」到「为什么可以丢掉第 9 位」——讲清补码是什么、进位为什么能丢、什么时候丢会错、扩位补什么
> 2. **这个模块怎么写**：从「先用 Verilog 想一遍」到「生成的电路是什么」——代码、逐行拆、产物、电路图
> 3. **运算时的差别**：从「那 SInt 和 UInt 到底差在哪」到本节末尾——这是最容易出错的地方
>
> 赶时间可以只读第 2 段，遇到问题再回来看第 1、3 段。

### 补码：同样是 8 位，两种读法

`UInt(8 bits)` 表示 **0 到 255**，`SInt(8 bits)` 表示 **-128 到 127**。**同样的 256 种组合，只是读法不同**：

| 二进制 | 当 `UInt` 读 | 当 `SInt` 读 |
|---|---|---|
| `0000_0000` | 0 | 0 |
| `0000_0101` | 5 | 5 |
| `0111_1111` | 127 | 127 |
| `1000_0000` | 128 | **-128** |
| `1111_1111` | 255 | **-1** |

**记忆规则**：最高位是符号位。最高位为 1 时，`SInt` 的值 = `UInt 的值 - 256`。

```
1111_1111 = 255（当 UInt）→ 255 - 256 = -1
1000_0000 = 128（当 UInt）→ 128 - 256 = -128
```

**为什么这样设计**：让加法和减法用同一套电路。`5 + (-3)` 就是 `0000_0101 + 1111_1101 = 1_0000_0010`，丢掉第 9 位的进位，得到 `0000_0010 = 2`——正确。

### 为什么可以丢掉第 9 位

上面那个例子里，"丢掉第 9 位"这一步很可疑——**凭什么可以丢？**

这件事得从三个角度说清：物理上为什么被迫丢、数学上为什么丢了还对、什么时候丢了就错。

#### 一、物理上：8 位加法器没有第 9 根线

一个 8 位加法器有 8 个输出位。两个 8 位数相加，第 9 位确实产生了（那是**进位**），但**输出只有 8 根线，没地方放**。

**所以"丢"不是选择，是必然。**

这就是 Lab10 里 `a + b` 结果还是 8 位的原因——不是 SpinalHDL 偷懒，**电路本身就只能给 8 位**。

#### 二、数学上：补码就是「模 256」运算

丢掉第 9 位，等价于**对 256 取模**：

```
真实和：1_0000_0010 = 258
丢掉第 9 位：0000_0010 = 2
258 mod 256 = 2  ✓
```

**补码的定义就带着这个模**：

- `-3` 在 8 位里是 `1111_1101`，也就是 **253**
- `5 + 253 = 258`
- `258 mod 256 = 2`

**所以补码加法能成立，不是因为"什么都没丢"，而是因为"丢掉的正好是 256 的整数倍"。**

**这就是补码最巧妙的地方**：用模运算让加法和减法变成同一个电路——`a - b` 就是 `a + (256 - b)`。

#### 三、什么时候丢进位是对的

**答：结果落在表示范围内时。**

8 位有符号的范围是 **-128 ~ 127**。

```verilog
a = 5;   b = -3;    // 5 + (-3) = 2
```

实测：

```
5 + (-3):  8位=2   9位=2        ← 一致，丢进位没影响
```

**只要真实结果在 -128 ~ 127 之内，丢掉进位后结果就是对的。**

#### 四、什么时候丢进位是错的

**答：真实结果超出范围时。这叫溢出。**

```verilog
a = 100; b = 50;    // 100 + 50 = 150，超了 127
```

实测：

```
100 + 50:  8位=-106 (错)   9位=150 (对)
```

**为什么变成 -106**：`150 - 256 = -106`。丢进位后绕回来了。

**怎么判断有没有溢出**——有符号加法看**符号**：

| 情况 | 结果 | 判断 |
|---|---|---|
| 正 + 正 = 负 | 符号变了 | **溢出** |
| 负 + 负 = 正 | 符号变了 | **溢出** |
| 正 + 负 | 永远在范围内 | **不会溢出** |
| 正 + 正 = 正 | 符号没变 | 没溢出 |
| 负 + 负 = 负 | 符号没变 | 没溢出 |

**一句话**：**同号相加，如果结果的符号变了，就是溢出。**

**无符号加法**的规则不一样：

| 情况 | 判断 |
|---|---|
| 有进位（第 9 位 = 1） | **溢出** |
| 没有进位 | 没溢出 |

**8 位无符号范围 0~255**，`200 + 100 = 300`，超出 255，进位就是溢出的信号。

#### 五、什么时候需要扩位

**三个典型场景**：

| 场景 | 为什么必须扩 |
|---|---|
| **累加多个数** | 中间结果可能超范围，不扩会一路错下去 |
| **乘法** | `8×8` 的结果必然 16 位（Lab10 讲过，乘法自动扩） |
| **要精确保留完整结果** | 比如地址计算、精确求和 |

**什么时候可以不扩**：

- **已知结果一定在范围内**（比如两个小系数相乘后取低位）
- **只关心低 N 位**（比如取模、哈希、伪随机数）

**SpinalHDL 的默认行为是「不扩」**（Lab10 讲过：加法保持位宽）。**扩不扩由你决定**——这是硬件设计的自由，也是责任。

#### 六、扩位时补 0 还是补符号位

**这是最容易错的地方。**

同一段 `1111_1011`（当 `SInt` 读是 **-5**），扩到 16 位：

```verilog
wire [15:0] zeroExt = {8'd0, a};        // 高位补 0
wire [15:0] signExt = {{8{a[7]}}, a};   // 高位补符号位（复制 a[7]）
```

实测：

```
a = 8'hFB (当 SInt 是 -5)
  补 0 扩到 16 位:   251     ← 错！-5 变成 251 了
  补符号位扩 16 位:  -5      ← 对
```

**为什么补 0 会错**：

```
-5 的 8 位：   1111_1011
补 0 扩 16 位：0000_0000_1111_1011 = 251
```

**高位补 0 = 把符号位当成数据位**，负数直接变成一个大正数。

**补符号位为什么对**：

```
-5 的 8 位：   1111_1011
补符号扩 16 位：1111_1111_1111_1011 = -5
```

**高位全填成符号位的值，数值不变。**

**这就是 SpinalHDL 里 `SInt` 的 `resize` 补符号位、`UInt` 的 `resize` 补 0 的原因**：

| 类型 | `resize` 生成 | 含义 |
|---|---|---|
| `UInt` | `{1'd0, a}` | 高位补 0 |
| `SInt` | `{{8{a[7]}}, a}` | 高位复制符号位 |

**用错了会怎样**：给 `SInt` 用 `UInt` 的思路扩位，**负数全部变成大正数**。

#### 一张决策表

| 你想做什么 | 怎么做 |
|---|---|
| 结果一定在范围内，只要低 8 位 | `a + b`（8 位，自动丢进位） |
| 要保住完整结果 | `a.resize(9) + b.resize(9)`（`UInt` 补 0） |
| 有符号数要保住完整结果 | `a.resize(9) + b.resize(9)`（`SInt` 自动补符号位） |
| 想检测溢出 | 有符号看符号是否变化；无符号看进位 |

### 先用 Verilog 想一遍

目标电路有 2 个输入、5 个输出：

```verilog
module SIntDemo (
  input  wire [7:0]    a,
  input  wire [7:0]    b,

  output wire [7:0]    passA,
  output wire [7:0]    aAsUnsigned,
  output wire [7:0]    sumAsSigned,
  output wire [7:0]    sumAsUnsigned,
  output wire          aIsNegative
);

  assign passA         = a;
  assign aAsUnsigned   = a;
  assign sumAsSigned   = ($signed(a) + $signed(b));
  assign sumAsUnsigned = ($signed(a) + $signed(b));
  assign aIsNegative   = a[7];

endmodule
```

**看这五行**：

- **`passA` 和 `aAsUnsigned` 一模一样**——都是 `assign x = a`
- **`sumAsSigned` 和 `sumAsUnsigned` 也一模一样**——都是 `($signed(a) + $signed(b))`

**输出端口声明里没有任何 `signed` 标记**——五个都是朴素的 `wire [7:0]`。

**这就是关键**：在 Verilog 层面，「这个信号是有符号的」这件事**根本不存在于端口上**。

### Scala 怎么写

```scala
class SIntDemo extends Component {
  val a = in(SInt(8 bits))
  val b = in(SInt(8 bits))

  // 五个输出，覆盖所有转换情况
  val passA         = out(SInt(8 bits))    // ① SInt → SInt：不用转
  val aAsUnsigned   = out(UInt(8 bits))    // ② SInt → UInt：要转
  val sumAsSigned   = out(SInt(8 bits))    // ③ 有符号加法，SInt 出口
  val sumAsUnsigned = out(UInt(8 bits))    // ④ 同一个和，UInt 出口
  val aIsNegative   = out(Bool())          // ⑤ 取符号位

  passA         := a                       // 同类型，直接连
  aAsUnsigned   := a.asUInt                // SInt → UInt
  sumAsSigned   := a + b                   // 有符号加法，结果进 SInt
  sumAsUnsigned := (a + b).asUInt          // 同一个和，转成 UInt 出口
  aIsNegative   := a(7)                    // 最高位就是符号位
}
```

### 逐行拆

**① `passA := a`**

`a` 是 `SInt`，`passA` 也是 `SInt`。**同类型，直接连，不需要任何转换。**

**② `aAsUnsigned := a.asUInt`**

`a` 是 `SInt`，`aAsUnsigned` 是 `UInt`。**类型不匹配，必须转。**

```scala
aAsUnsigned := a           // ❌ 编译错误
aAsUnsigned := a.asUInt    // ✅
```

**③ `sumAsSigned := a + b`**

两个 `SInt` 相加，结果还是 `SInt`（加法保持位宽）。**出口也是 `SInt`，一行搞定，不用转。**

**④ `sumAsUnsigned := (a + b).asUInt`**

**同样的加法**，只是出口是 `UInt`，所以要转。

**注意括号**：`(a + b).asUInt` 是「先加，再转」。写成 `a + b.asUInt` 就变成「先转 `b`，再加」——两个 `SInt` 和一个 `UInt` 混合，类型会打架。

**⑤ `aIsNegative := a(7)`**

`a` 的第 7 位就是符号位。取出来是 `Bool`（只有 1 位）。

**这是第 2 步「切片」的预告**——位可以单独取。

### `asUInt` 是什么

```scala
a.asUInt      // SInt → UInt
b.asSInt      // UInt → SInt（反方向）
```

**它做的事：什么都不做。**

- 不生成任何电路
- 不改变任何一位
- 不插入任何延迟

它只是在**类型检查**这一步让编译器放心——告诉它「我知道这段位原来按有符号理解，现在我按无符号用」。

**同一串 `1111_1111`，读成 `-1` 还是 `255`，是读法问题，数据本身没变。**

**和 `resize` 的区别**（容易混）：

| 方法 | 做什么 | 产生电路吗 |
|---|---|---|
| `asUInt` | 换解释方式，位宽不变 | **不产生** |
| `resize(9)` | 改变位宽 | **产生**（补 0 或补符号位） |

### 生成的 Verilog

```
D:\DevTools\sbt\sbt.cmd "runMain lab11.Step1"
```

```verilog
module SIntDemo (
  input  wire [7:0]    a,
  input  wire [7:0]    b,

  output wire [7:0]    passA,
  output wire [7:0]    aAsUnsigned,
  output wire [7:0]    sumAsSigned,
  output wire [7:0]    sumAsUnsigned,
  output wire          aIsNegative
);

  assign _zz_sumAsUnsigned = ($signed(a) + $signed(b));
  assign passA         = a;
  assign aAsUnsigned   = a;
  assign sumAsSigned   = ($signed(a) + $signed(b));
  assign sumAsUnsigned = _zz_sumAsUnsigned;
  assign aIsNegative   = a[7];

endmodule
```

### 三个必须注意的地方

**一、五个输出端口，一个 `signed` 都没有**

```verilog
output wire [7:0]    passA,          ← 就是 wire [7:0]
output wire [7:0]    aAsUnsigned,    ← 一样
output wire [7:0]    sumAsSigned,    ← 也一样
```

**从端口声明上，你完全看不出哪个是有符号的。**

**二、`passA` 和 `aAsUnsigned` 生成的东西一模一样**

```verilog
assign passA       = a;
assign aAsUnsigned = a;
```

`asUInt` **没有留下任何痕迹**——因为它在生成硬件之前就"消失"了。

**三、`sumAsSigned` 和 `sumAsUnsigned` 的加法完全一样**

```verilog
assign sumAsSigned   = ($signed(a) + $signed(b));
assign sumAsUnsigned = _zz_sumAsUnsigned;
assign _zz_sumAsUnsigned = ($signed(a) + $signed(b));
```

**加法部分一字不差**，都是 `$signed(a) + $signed(b)`。唯一的区别是：`sumAsUnsigned` 多了一个中间信号 `_zz_sumAsUnsigned`——因为要先把和算出来，再转成 `UInt` 送出去。

**但位完全相同。**

### 生成的电路是什么

```
a[7:0] ──┬──────────────→ passA[7:0]
         │
         ├──────────────→ aAsUnsigned[7:0]
         │
         ├──[7]─────────→ aIsNegative
         │
         └──┐
            ├─[+]──┬────→ sumAsSigned[7:0]
b[7:0] ─────┘       │
                    └────→ sumAsUnsigned[7:0]
```

**两条直连线、一根抽头、一个加法器。** 加法器只有一个——`sumAsSigned` 和 `sumAsUnsigned` 共用同一个结果。

**`asUInt` 和「出口声明成 `SInt` 还是 `UInt`」都没有增加任何硬件。**

### 那 SInt 和 UInt 到底差在哪

---

**上面看的都是「位怎么流」**：直连、转换、取位——`asUInt` 一次都没留下痕迹。

**下面四节看「运算怎么算」**——这才是 `SInt` 和 `UInt` 真正的区别，也是用错类型会算出错数的地方。

---

同一批信号做三种运算，看生成的 Verilog：

| 运算 | `UInt` 生成 | `SInt` 生成 |
|---|---|---|
| 扩宽 `resize` | `{1'd0, a}` | `{{8{a[7]}}, a}` |
| 比较 `a > b` | `(b < a)` | `($signed(b) < $signed(a))` |
| 加法 `a + b` | `(a + b)` | `($signed(a) + $signed(b))` |

**注意到 `$signed()` 了吗**——它只出现在运算处，不出现在端口上。

### 用错了会算出什么

```scala
val a = in(UInt(8 bits))     // 想表示 -5
val b = in(UInt(8 bits))     // 想表示 3
y := a > b
```

`-5` 的补码是 `1111_1011` = `0xFB` = **251**（当 `UInt` 读）。

**当 `UInt` 比**：`251 > 3` → **true**（错，-5 应该小于 3）

**换成 `SInt`**：生成 `($signed(b) < $signed(a))`，得到 **false**（对）。

实测（`a = 0xFB`，`b = 0x03`）：

| 写法 | 结果 |
|---|---|
| `a > b`（都是 `UInt`） | **1** |
| `a > b`（都是 `SInt`） | **0** |

**如果坚持用 `UInt` 做有符号比较**，得自己处理符号位：

```scala
val aNeg = a(7)
val bNeg = b(7)

when(aNeg =/= bNeg) {
  y := aNeg                              // 负数一定小于正数
} otherwise {
  y := a(6 downto 0) > b(6 downto 0)     // 同号时比低 7 位
}
```

**五行，还容易写错**。用 `SInt` 只要一行。

### 一个具体的数：`-1 + -1`

```scala
sumAsSigned   := a + b        // a = -1, b = -1
sumAsUnsigned := (a + b).asUInt
```

```
a = -1  →  1111_1111
b = -1  →  1111_1111
            ─────────
相加       1_1111_1110
           ↑ 第 9 位进位丢弃
         = 1111_1110 = 0xFE
```

**两个输出里的位都是 `0xFE`**：

| 输出 | 端口类型 | 读出来是 |
|---|---|---|
| `sumAsSigned` | `SInt` | **-2** |
| `sumAsUnsigned` | `UInt` | **254** |

**位没错，-2 就存在这个字节里。** 只是当你把它声明成 `UInt`，读出来是 254。

### 为什么端口上没有 signed

回头看上面生成的 Verilog：五个输出全是 `wire [7:0]`，一个 `signed` 都没有。

**SpinalHDL 为什么不用 Verilog 的 `signed` 关键字？**

因为 **Verilog 的 `signed` 会静默失效**。它的规则是：

> **只要有一个操作数是 unsigned，整个表达式就按 unsigned 算。**

实测（`a = 0xFB` 即 -5，`b = 0x03` 即 3）：

```verilog
reg        [7:0] a  = 8'hFB;
reg        [7:0] b  = 8'h03;
reg signed [7:0] sa = -5;

a > b                   // 结果 1   无符号比：251 > 3
$signed(a) > $signed(b) // 结果 0   有符号比：-5 > 3
sa > b                  // 结果 1   ⚠️ 还是无符号！signed 被拉低
sa > $signed(b)         // 结果 0   两个都有符号才对
```

**第三行是关键**：`sa` 明明声明成 `signed`，只要和 `b`（无符号）放在一起比，**还是按无符号算**。而且编译器**不报错**。

**所以 SpinalHDL 选 `$signed()`**——每一次运算都显式转换，**不会失效**：

```verilog
assign y = ($signed(b) < $signed(a));
```

**两边都包**，不是啰嗦——**少包一个就退回无符号**。

**那符号信息存在哪**：存在 **Scala 层的类型**里：

```
Scala 的类型 (SInt)
   ↓ 生成时
Verilog 的运算 ($signed(a) + $signed(b))
   ↓
综合工具的电路 (按补码算的加法器)
```

**类型信息在端口上消失了，但没丢——它变成了运算处的 `$signed()`。**

## 第 2 步：从一段位里切出几段

**这一步做什么**：一个 8 位输入，切成两半——高 4 位一个输出，低 4 位另一个输出。

**为什么要做这个**：SPADA 里经常要从一个 64 位的字里切出「行号」「列号」「值」几段。这是最小的切片练习。

### 先用 Verilog 想一遍

```verilog
module SliceDemo (
  input  wire [7:0]    w,
  output wire [3:0]    hi,
  output wire [3:0]    lo
);

  assign hi = w[7 : 4];      ← 取第 7~4 位
  assign lo = w[3 : 0];      ← 取第 3~0 位

endmodule
```

### Scala 怎么写

```scala
class SliceDemo extends Component {
  val w  = in(UInt(8 bits))
  val hi = out(UInt(4 bits))
  val lo = out(UInt(4 bits))

  hi := w(7 downto 4)
  lo := w(3 downto 0)
}
```

### 逐行拆

**`hi := w(7 downto 4)`**

`downto` 是第一次出现的关键字。

```scala
w(7 downto 4)     // 从第 7 位到第 4 位
```

- **读法**：「`w` 从 7 落到 4」
- **包含两端**：第 7、6、5、4 位
- **一共几位**：`7 - 4 + 1 = 4` 位

**为什么用 `downto` 而不是 `to`**：硬件里位序习惯**从高到低**写，和 Verilog 的 `[7:4]` 一致。`to` 也能用（`w(4 to 7)`），但方向相反，容易看错。

### 几种取法

```scala
w(7 downto 4)     // 高 4 位 → UInt(4 bits)
w(3 downto 0)     // 低 4 位 → UInt(4 bits)
w(7)              // 最高位 → Bool（只有 1 位）
w(0)              // 最低位 → Bool
```

**第 1 步的 `aIsNegative := a(7)` 用的就是这个语法**——取最高位当符号位。

**`w(7)` 是 `Bool`**，因为只有一位；`w(7 downto 7)` 则是 `UInt(1 bit)`。

### 生成的 Verilog

```verilog
module SliceDemo (
  input  wire [7:0]    w,
  output wire [3:0]    hi,
  output wire [3:0]    lo
);

  assign hi = w[7 : 4];
  assign lo = w[3 : 0];

endmodule
```

**`downto` 变成了 `[7:4]`**——Verilog 的部分选择语法。

### 生成的电路是什么

**没有逻辑门，就是「抽头」**：

```
        ┌── w[7] ──┐
        ├── w[6] ──┤
        ├── w[5] ──┤
        ├── w[4] ──┤
w[7:0] ─┤          └──→ hi[3:0]
        │
        ├── w[3] ──┐
        ├── w[2] ──┤
        ├── w[1] ──┤
        └── w[0] ──┘──→ lo[3:0]
```

**8 根线原封不动，只是分别接到不同的输出端口。零成本。**

### 越界会报错

```scala
w(8 downto 5)     // ❌ w 只有 0~7 位
```

SpinalHDL 直接报错，**比 Verilog 严格**（Verilog 读越界通常只给警告然后返回 `x`）。

## 第 3 步：把几段拼回一段

**这一步做什么**：反过来——两个 4 位输入，拼成一个 8 位输出。

**为什么要做这个**：和第 2 步配对。切出来的段要能拼回去，数据搬运和格式转换都要靠它。

### 先用 Verilog 想一遍

```verilog
module CatDemo (
  input  wire [3:0]    hi,
  input  wire [3:0]    lo,
  output wire [7:0]    w
);

  assign w = {hi,lo};      ← 拼接：hi 在高位，lo 在低位

endmodule
```

### Scala 怎么写

```scala
class CatDemo extends Component {
  val hi = in(UInt(4 bits))
  val lo = in(UInt(4 bits))
  val w  = out(UInt(8 bits))

  w := Cat(hi, lo).asUInt    // Cat：拼接；asUInt：把 Bits 转回 UInt（下面讲）
}
```

### 逐行拆

**`Cat(hi, lo)`**

`Cat` 是 **concatenate（拼接）** 的缩写。

**参数顺序决定位置**：

```scala
Cat(hi, lo)     // [hi][lo]，共 8 位
Cat(lo, hi)     // [lo][hi]，顺序反了，结果完全不同
```

**`.asUInt` 为什么必须有**

`Cat` 返回的**不是 `UInt`，是 `Bits`**。

`Bits` 是「一串位，不关心怎么解释」。要赋给 `UInt` 类型的输出，必须显式转换：

```scala
w := Cat(hi, lo)          // ❌ 编译错误
w := Cat(hi, lo).asUInt   // ✅
```

不转报的是：

```text
overloaded method := ... cannot be applied to (spinal.core.Bits)
```

**为什么 `Cat` 返回 `Bits`**：拼出来的东西可能是任意位宽、任意含义。SpinalHDL 不替你决定「该当无符号还是有符号」，让你自己选。

**和第 1 步的 `asUInt` 是同一个方法**，只是这次从 `Bits` 转到 `UInt`：

```scala
a.asUInt                // SInt → UInt   （第 1 步）
Cat(hi, lo).asUInt      // Bits → UInt   （第 3 步）
```

**另一种写法 `##`**

```scala
hi ## lo          // 中缀写法，等价于 Cat(hi, lo)
```

**结果也是 `Bits`**，同样要 `.asUInt`。两种写法生成的电路完全一样。

### 生成的 Verilog

```verilog
module CatDemo (
  input  wire [3:0]    hi,
  input  wire [3:0]    lo,
  output wire [7:0]    w
);

  assign w = {hi,lo};

endmodule
```

### 生成的电路是什么

**纯布线**——把两组线肩并肩接在一起：

```
hi[3:0]  ──┬──┬──┬──┐
           │  │  │  │
lo[3:0]  ──┼──┼──┼──┼──┬──┬──┬──┐
           │  │  │  │  │  │  │  │
           ↓  ↓  ↓  ↓  ↓  ↓  ↓  ↓
w[7:0]  = [hi3 hi2 hi1 hi0 lo3 lo2 lo1 lo0]
                              ↑
                     hi 占高 4 位，lo 占低 4 位
```

**零逻辑门**，就是重新编号。

### 切片和拼接是互逆的

```scala
Cat(w(7 downto 4), w(3 downto 0))    // 切完再拼，等于 w 本身
```

## 第 4 步：切片 + 拼接做字节交换

**这一步做什么**：一个 16 位输入，把高字节和低字节对调。

**为什么要做这个**：把前两步组合起来解决一个真实问题。这类操作在数据搬运里非常常见——大小端转换、字内字节重排，都是它。

### 先用 Verilog 想一遍

```verilog
module ByteSwap (
  input  wire [15:0]   w,
  output wire [15:0]   s
);

  assign s = {w[7:0], w[15:8]};     ← 低 8 位放前面，高 8 位放后面

endmodule
```

**注意顺序**：先 `w[7:0]`（原来的低字节）放在高位，再 `w[15:8]`（原来的高字节）放在低位——**这就完成了一次交换**。

### Scala 怎么写

```scala
class ByteSwap extends Component {
  val w = in(UInt(16 bits))
  val s = out(UInt(16 bits))

  s := Cat(w(7 downto 0), w(15 downto 8)).asUInt
}
```

### 逐行拆

**没有新语法**，全是前两步的组合：

```scala
w(7 downto 0)          // 第 2 步的切片：取低 8 位
w(15 downto 8)         // 第 2 步的切片：取高 8 位
Cat(..., ...)          // 第 3 步的拼接
.asUInt                // 第 1 步和第 3 步都讲过的类型转换
```

**唯一要注意的是顺序**：`Cat(A, B)` 是 A 在高位。想交换，就把原来低位的放到第一个参数。

### 生成的 Verilog

```verilog
module ByteSwap (
  input  wire [15:0]   w,
  output wire [15:0]   s
);

  assign s = {w[7 : 0],w[15 : 8]};

endmodule
```

### 生成的电路是什么

**纯布线，零逻辑**——16 根线重新分配：

```
w[15] ────────────────→ s[7]
w[14] ────────────────→ s[6]
...
w[8]  ────────────────→ s[0]

w[7]  ────────────────→ s[15]
w[6]  ────────────────→ s[14]
...
w[0]  ────────────────→ s[8]
```

### 输入输出对照

| 输入 `w` | 输出 `s` |
|---|---|
| `0x1234` | `0x3412` |
| `0xABCD` | `0xCDAB` |
| `0x00FF` | `0xFF00` |
| `0xFF00` | `0x00FF` |

**最后两行**：`0x00FF` 和 `0xFF00` 交换后还是彼此——**交换两次回到原值**。

## 作业

三道题，从切片拼接练到有符号判断。

| 题 | 你做出的东西 | 练什么 |
|---|---|---|
| 1 | `NibbleSwap` | 切片 + 拼接的最小组合 |
| 2 | `AbsValue` | `SInt` 的符号位判断 + `asUInt` |
| 3 | `ByteSplit` | 一个 32 位拆成四段 |

### 作业一 · 高低半字节交换

**任务**：8 位数，高 4 位和低 4 位对调。

| 输入 | 输出 |
|---|---|
| `0xAB` | `0xBA` |
| `0x12` | `0x21` |
| `0xF0` | `0x0F` |

```scala
class NibbleSwap extends Component {
  val w = in(UInt(8 bits))
  val s = out(UInt(8 bits))

  s := ???
}
```

**提示**：和 Step4 的字节交换同一个套路，只是宽度从 8 位变成 4 位。

**要回答的问题**：切片用 `(7 downto 4)` 和 `(3 downto 0)`，拼接时哪个放第一个参数？

### 作业二 · 有符号数求绝对值

**任务**：输入 8 位有符号数，输出它的绝对值（8 位无符号）。

| 输入 `a` | 输出 `y` |
|---|---|
| `5` | `5` |
| `-5` | `5` |
| `0` | `0` |
| `-128` | `128`（8 位无符号装得下） |

```scala
class AbsValue extends Component {
  val a = in(SInt(8 bits))
  val y = out(UInt(8 bits))

  when(???) {
    y := ???
  } otherwise {
    y := ???
  }
}
```

**提示**：

1. 怎么判断负数？——看最高位（符号位）。`a(7)` 取出来是 `Bool`（第 1 步的 `aIsNegative` 就是这么写的，第 2 步讲了 `downto`）
2. 负数怎么变正？——补码里取反加一，直接写 `-a` 就行
3. `a` 是 `SInt`，`y` 是 `UInt`，**最后要 `asUInt`**

**要回答的问题**：`-128` 取绝对值是 `128`。如果输出只有 8 位无符号，装得下吗？如果声明成 `SInt(8 bits)` 呢？

### 作业三 · 把一个 32 位数拆成 4 个字节

**任务**：输入 32 位，拆成 4 个 8 位输出。

| 输入 `w` | b3 | b2 | b1 | b0 |
|---|---|---|---|---|
| `0x12345678` | `0x12` | `0x34` | `0x56` | `0x78` |
| `0xDEADBEEF` | `0xDE` | `0xAD` | `0xBE` | `0xEF` |

```scala
class ByteSplit extends Component {
  val w  = in(UInt(32 bits))
  val b3 = out(UInt(8 bits))
  val b2 = out(UInt(8 bits))
  val b1 = out(UInt(8 bits))
  val b0 = out(UInt(8 bits))

  b3 := ???
  b2 := ???
  b1 := ???
  b0 := ???
}
```

**提示**：32 位是 0~31，每 8 位一段。

```
b3: 31 downto 24
b2: 23 downto 16
b1: 15 downto 8
b0: 7  downto 0
```

**和 SPADA 的关系**：CSR 格式里，一个 64 位的字经常被拆成「行号 + 列号 + 值」几段，用的就是这个操作。

---

# 附录：三个容易踩的坑

这三个错误编译都不一定报，但结果一定是错的。

## 坑一：把转换放在 `:=` 左边

```scala
c.asSInt := a + b          // ❌
```

报错：

```text
NO DRIVER ON (toplevel/c : out UInt[8 bits])
```

**`c` 没有被驱动。**

因为 `c.asSInt` 返回的**不是 `c` 本身**，而是 `c` 的一个 `SInt` 视角对象。给视角赋值**不会写回 `c`**。

**正确写法**：

```scala
c := (a + b).asUInt        // ✅ 转换在右边
```

| 写法 | 对不对 | 原因 |
|---|---|---|
| `u := a.asUInt` | ✅ | 转换在右边（读 `a`） |
| `c := (a + b).asUInt` | ✅ | 同上 |
| `c.asUInt := a + b` | ❌ | 转换在左边（写不到 `c` 上） |

**`:=` 左边必须是「信号本身」**——端口、寄存器、内部信号都行，不能是任何转换或运算的结果。

## 坑二：出口用 `UInt`，下游做了有符号比较

```scala
val c  = out(UInt(8 bits))
c  := (a + b).asUInt
ng := c < 0                // 想判断 c 是不是负数
```

生成的 Verilog：

```verilog
assign ng = (c < 8'h0);    ← 无符号比较
```

**`c < 0` 永远返回 false**——无符号数不可能小于 0。**而且编译、综合、仿真全都不报错。**

**对比**：如果 `c` 声明成 `SInt`：

```verilog
assign ng = ($signed(c) < $signed(8'h0));    ← 有符号比较，能正确判断
```

**选型规则**：

| 下游要做什么 | 出口声明成 |
|---|---|
| 做比较、扩宽、再参与算术 | **`SInt`** |
| 只是原样搬运（存内存、走总线） | `UInt` 也行 |

**补充**：`fuxian` 的实际风格是 **34 个源文件里 `SInt` 端口 0 处**，`asUInt` 出现 48 次、`asSInt` 9 次——**数据通路全用 `UInt` 存，只在需要按有符号算的那一刻临时 `asSInt`**。两种风格都对，工程风格转换点更少、好审查。

## 坑三：8 位有符号加法溢出

```scala
val c = out(UInt(8 bits))
c := (a + b).asUInt        // a、b 都是 SInt(8)
```

`a + b` 是 8 位（加法保持位宽），**`-128 + (-128) = -256` 装不下**，回绕成 `0`。

要保住，先扩宽：

```scala
val c = out(UInt(9 bits))
c := (a.resize(9) + b.resize(9)).asUInt
```

**`SInt` 的 `resize` 补的是符号位**（不是 0），所以 `-128` 扩到 9 位还是 `-128`，加完得到 `-256`，装得下。

## 学完自问

1. `SInt(8 bits)` 的范围是多少？`-1` 的二进制是什么？
2. 第 1 步的五个输出里，哪两个生成的 Verilog **完全一样**？为什么？
3. `a.asUInt` 和 `a.resize(8)` 有什么区别？哪个产生电路？
4. `w(7 downto 4)` 取的是哪几位？为什么是 4 位而不是 5 位？
5. `Cat(hi, lo)` 返回什么类型？为什么不直接赋给 `UInt`？
6. 如果出口声明成 `UInt`，下游写 `c < 0` 会发生什么？为什么危险？
