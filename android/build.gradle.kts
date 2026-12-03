import java.io.File

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}

// Keep intermediate AAPT2 / R8 build outputs on a pure-ASCII path so Chinese workspace paths work 100% reliably on Windows
val asciiBuildRoot = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("java.io.tmpdir"), "LanMediaBrowserBuild")
allprojects {
    layout.buildDirectory.set(File(asciiBuildRoot, project.name))
}
