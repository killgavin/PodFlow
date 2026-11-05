// Root build file: only declares plugins shared by modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}

/**
 * Gradle/AGP on Windows mis-handles build outputs that live under a non-ASCII project path
 * (unit-test workers fail with ClassNotFoundException). When the project path contains non-ASCII
 * characters, move all module build directories to an ASCII path on the same drive so
 * `gradlew testDebugUnitTest` and `assembleDebug` work without a junction or extra setup.
 */
val projectPathIsAscii = rootDir.absolutePath.all { it.code < 128 }
if (!projectPathIsAscii) {
    // Must stay on the same drive as the project: AGP rejects build dirs on another root.
    // Group outputs per project so several projects can share <drive>:\PodFlowBuild, and sanitize
    // the folder name so the resulting path stays ASCII even if the project folder is renamed.
    val projectFolder = rootDir.name.map { c ->
        if (c.code < 128 && (c.isLetterOrDigit() || c == '-' || c == '_')) c else '_'
    }.joinToString("")
    val asciiBuildRoot = File(rootDir.toPath().root.toFile(), "PodFlowBuild/$projectFolder")
    logger.lifecycle("Non-ASCII project path detected; build outputs go to $asciiBuildRoot")
    subprojects {
        layout.buildDirectory.set(File(asciiBuildRoot, name))
    }
}