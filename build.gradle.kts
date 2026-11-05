// Root build file: only declares plugins shared by modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

/**
 * Collect every module's build output under `<project root>/Build/<module>` (instead of the
 * scattered per-module `build/` folders) so APKs, reports and test results are in one predictable
 * place that is easy to find and clean.
 *
 * Gradle/AGP on Windows also mis-handles build outputs under a non-ASCII project path (unit-test
 * workers fail with ClassNotFoundException). If the project path ever contains non-ASCII
 * characters again, fall back to an ASCII path on the same drive: AGP rejects build dirs on
 * another drive, so a junction or extra setup is not an option.
 */
val projectPathIsAscii = rootDir.absolutePath.all { it.code < 128 }
val buildRoot = if (projectPathIsAscii) {
    File(rootDir, "Build")
} else {
    File(rootDir.toPath().root.toFile(), "PodFlowBuild")
}
logger.lifecycle("Build outputs go to $buildRoot")
layout.buildDirectory.set(buildRoot)
subprojects {
    layout.buildDirectory.set(File(buildRoot, name))
}