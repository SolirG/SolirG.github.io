// 仿真环境路径与波文件导出辅助工具
package spada.sim

import java.nio.file.{Files, Paths, StandardCopyOption}

object SimEnv {
  def init(): Unit = {
    val ws = sys.env.getOrElse("SPINALSIM_WORKSPACE", "simWorkspace")
    Files.createDirectories(Paths.get(ws))
  }

  /** 将 Verilator 录制的原始波形复制到项目根目录 waveforms/<outName>.vcd */
  def exportWave(moduleDir: String, outName: String = ""): Unit = {
    val targetBase = if (outName.nonEmpty) outName else moduleDir
    val waveDir = Paths.get("waveforms")
    Files.createDirectories(waveDir)
    val ws = sys.env.getOrElse("SPINALSIM_WORKSPACE", "simWorkspace")
    val srcVcd = Paths.get(ws, moduleDir, "wave", "wave.vcd")
    if (Files.exists(srcVcd)) {
      val dst = waveDir.resolve(s"$targetBase.vcd")
      Files.copy(srcVcd, dst, StandardCopyOption.REPLACE_EXISTING)
      println(s"[波形已导出] ${dst.toAbsolutePath}")
    } else {
      println(s"[警告] 未找到原始波形文件: $srcVcd")
    }
  }
}
