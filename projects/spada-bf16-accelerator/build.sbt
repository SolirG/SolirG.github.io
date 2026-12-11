// Portable SpinalHDL build configuration
ThisBuild / scalaVersion := "2.13.18"
ThisBuild / organization := "io.github.solirg"
ThisBuild / version      := "1.0.0"

name := "spada-bf16-accelerator"

val spinalVersion = "1.15.0"

libraryDependencies ++= Seq(
  "com.github.spinalhdl" %% "spinalhdl-core" % spinalVersion,
  "com.github.spinalhdl" %% "spinalhdl-lib"  % spinalVersion,
  "com.github.spinalhdl" %% "spinalhdl-sim"  % spinalVersion,
  compilerPlugin("com.github.spinalhdl" %% "spinalhdl-idsl-plugin" % spinalVersion)
)

Compile / scalacOptions ++= Seq("-deprecation", "-feature", "-unchecked")
Compile / run / fork := true
Test / fork := true
Test / parallelExecution := false

javaOptions ++= Seq("-Dfile.encoding=UTF-8")
Compile / run / javaOptions ++= Seq("-Dfile.encoding=UTF-8")
Test / javaOptions ++= Seq("-Dfile.encoding=UTF-8")
