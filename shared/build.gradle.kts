@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

plugins { kotlin("multiplatform"); kotlin("plugin.serialization") }
kotlin {
    jvm(); wasmJs { browser() }
    sourceSets.commonMain.dependencies { implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0") }
}
