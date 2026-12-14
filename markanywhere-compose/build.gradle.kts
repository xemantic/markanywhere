/*
 * Copyright 2026 Kazimierz Pogoda / Xemantic
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.plugin.compose)
    // unpacks the Skiko runtime (skiko.mjs / skiko.wasm) the js and wasmJs
    // test bundles import; the dependencies are declared directly below,
    // not through the plugin's deprecated `compose.*` accessors
    alias(libs.plugins.compose.multiplatform)
    id("markanywhere.convention")
}

val devBuild = extra["devBuild"] as Boolean

// Compose Multiplatform depends on Jetpack artifacts (lifecycle, savedstate,
// collection, …) published only to Google's Maven repository.
repositories {
    google {
        content {
            includeGroupByRegex("androidx\\..*")
        }
    }
}

// Compose UI tests on the desktop JVM need the Skiko native runtime of the
// host: the artifact the deprecated `compose.desktop.currentOs` accessor
// resolves, picked here by hand.
val desktopRuntime: String = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = when (System.getProperty("os.arch").lowercase()) {
        "aarch64", "arm64" -> "arm64"
        else -> "x64"
    }
    val platform = when {
        os.startsWith("mac") -> "macos"
        os.startsWith("windows") -> "windows"
        else -> "linux"
    }
    "org.jetbrains.compose.desktop:desktop-jvm-$platform-$arch:${libs.versions.compose.get()}"
}

kotlin {

    explicitApi()

    // Compose Multiplatform 1.13 publishes its UI artifacts (foundation,
    // material3, ui-test) only for the desktop JVM, js, wasmJs, iosArm64,
    // iosSimulatorArm64 and macosArm64 — no Linux / Windows / Android native,
    // watchOS, tvOS or wasmWasi, and no Apple x86_64 since 1.11 — so instead
    // of allTargets() the full build declares that set, minus macosArm64,
    // which the Compose Gradle plugin rejects as experimental (macOS apps
    // use the desktop JVM target).
    if (devBuild) {
        jvm()
    } else {
        jvm()
        // an executable binary besides the library one: only an executable
        // test bundle is linked with webpack, which loads the Skiko runtime
        // Compose UI needs (CMP-4906, enforced by the Compose Gradle plugin)
        js {
            browser()
            binaries.library()
            binaries.executable()
        }
        @OptIn(ExperimentalWasmDsl::class)
        wasmJs {
            browser()
            binaries.library()
            binaries.executable()
        }
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {

        commonMain {
            dependencies {
                api(project(":markanywhere-api"))
                api(libs.compose.runtime)
                api(libs.compose.ui)
                api(libs.compose.foundation)
                api(libs.compose.material3)
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        commonTest {
            dependencies {
                implementation(project(":markanywhere-test"))
                implementation(project(":markanywhere-parse"))
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.kotlin.test)
                implementation(libs.xemantic.kotlin.test)
            }
        }

        jvmTest {
            dependencies {
                implementation(libs.compose.ui.test)
                implementation(desktopRuntime)
            }
        }

    }

}

tasks.withType<Test>().configureEach {
    // Skiko loads its native library through System.load
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
