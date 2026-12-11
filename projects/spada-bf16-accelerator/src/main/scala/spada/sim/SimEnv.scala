// VS Code 一键点击 run 时的本地便携工具链与无空格工作区自动注入器（已预置，无需手打）
package spada.sim

import java.nio.file.{Files, Paths, StandardCopyOption}
import com.sun.jna.Native
import com.sun.jna.win32.{StdCallLibrary, W32APIOptions}

object SimEnv {
  private trait WinKernel32 extends StdCallLibrary {
    def GetEnvironmentVariable(lpName: String, lpBuffer: Array[Char], nSize: Int): Int
    def SetEnvironmentVariable(lpName: String, lpValue: String): Boolean
  }

  @volatile private var initialized = false

  def init(): Unit = synchronized {
    if (initialized) return
    initialized = true

    val isWin = System.getProperty("os.name", "").toLowerCase.contains("win")
    if (!isWin) return

    try {
      Files.createDirectories(Paths.get("D:/DevEnvironments/spada/tmp"))
      Files.createDirectories(Paths.get("D:/DevEnvironments/spada/simWorkspace"))

      val k32 = Native.load("kernel32", classOf[WinKernel32], W32APIOptions.UNICODE_OPTIONS)

      def getWinEnv(name: String): String = {
        val buf = new Array[Char](32768)
        val len = k32.GetEnvironmentVariable(name, buf, buf.length)
        if (len > 0 && len < buf.length) new String(buf, 0, len) else ""
      }

      def setIfMissing(name: String, value: String): Unit = {
        if (getWinEnv(name).isEmpty) {
          k32.SetEnvironmentVariable(name, value)
        }
      }

      val requiredBins = Seq(
        "D:\\DevTools\\java\\jdk-17.0.20.1+1\\bin",
        "D:\\DevTools\\sbt",
        "D:\\DevTools\\msys64\\mingw64\\bin",
        "D:\\DevTools\\msys64\\usr\\bin",
        "C:\\iverilog\\gtkwave\\bin"
      )
      val curPath = getWinEnv("PATH")
      val curLower = curPath.toLowerCase
      val missingBins = requiredBins.filterNot(b => curLower.contains(b.toLowerCase))
      if (missingBins.nonEmpty) {
        val merged = (missingBins.mkString(";") + ";" + curPath).stripSuffix(";")
        k32.SetEnvironmentVariable("PATH", merged)
      }

      setIfMissing("JAVA_HOME", "D:\\DevTools\\java\\jdk-17.0.20.1+1")
      setIfMissing("SPADA_ENV_ROOT", "D:\\DevEnvironments\\spada")
      setIfMissing("MSYS2_ROOT", "D:\\DevTools\\msys64")
      setIfMissing("MSYSTEM", "MINGW64")
      setIfMissing("VERILATOR_ROOT", "D:\\DevTools\\msys64\\mingw64\\share\\verilator")
      setIfMissing("SPINAL_MAKE_CMD", "D:/DevTools/msys64/usr/bin/bash.exe D:/DevTools/sbt/make-limited.sh")
      setIfMissing("SPINAL_VERILATOR_FLAGS", "-CFLAGS -std=c++17")
      k32.SetEnvironmentVariable("SPINALSIM_WORKSPACE", "D:/DevEnvironments/spada/simWorkspace")
      k32.SetEnvironmentVariable("TMP", "D:\\DevEnvironments\\spada\\tmp")
      k32.SetEnvironmentVariable("TEMP", "D:\\DevEnvironments\\spada\\tmp")
    } catch {
      case _: Throwable =>
    }
  }

  /** 将 Verilator 录制的原始波形复制到项目根目录 waveforms/<outName>.vcd */
  def exportWave(moduleDir: String, outName: String = ""): Unit = {
    val targetBase = if (outName.nonEmpty) outName else moduleDir
    val waveDir = Paths.get("waveforms")
    Files.createDirectories(waveDir)
    val srcVcd = Paths.get("D:/DevEnvironments/spada/simWorkspace", moduleDir, "wave", "wave.vcd")
    if (Files.exists(srcVcd)) {
      val dst = waveDir.resolve(s"$targetBase.vcd")
      Files.copy(srcVcd, dst, StandardCopyOption.REPLACE_EXISTING)
      println(s"[波形已导出] ${dst.toAbsolutePath}")
    } else {
      println(s"[警告] 未找到原始波形文件: $srcVcd")
    }
  }
}
