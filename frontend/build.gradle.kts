@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

plugins { kotlin("multiplatform"); kotlin("plugin.serialization"); id("org.jetbrains.compose"); id("org.jetbrains.kotlin.plugin.compose") }
kotlin {
    wasmJs { browser { commonWebpackConfig { outputFileName = "techbuild-v7.js" } }; binaries.executable() }
    sourceSets.wasmJsMain.dependencies {
        implementation(project(":shared"))
        implementation(compose.runtime); implementation(compose.foundation); implementation(compose.material3); implementation(compose.ui)
        implementation("io.ktor:ktor-client-core:3.3.1"); implementation("io.ktor:ktor-client-js:3.3.1")
        implementation("io.ktor:ktor-client-content-negotiation:3.3.1"); implementation("io.ktor:ktor-serialization-kotlinx-json:3.3.1")
        implementation("io.coil-kt.coil3:coil-compose:3.3.0"); implementation("io.coil-kt.coil3:coil-network-ktor3:3.3.0")
    }
}
