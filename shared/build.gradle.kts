import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.jetbrains.compose)
}

val kaoriVersionName = rootProject.extra["kaoriVersionName"] as String
val kaoriVersionCode = rootProject.extra["kaoriVersionCode"] as Int

val generatedKaoriBuildInfoDir = layout.buildDirectory.dir("generated/kaoriBuildInfo/commonMain/kotlin")
val generatedKaoriBuildInfoFile = layout.buildDirectory.file("generated/kaoriBuildInfo/commonMain/kotlin/com/kaori/shared/core/model/KaoriBuildInfo.kt")
val generateKaoriBuildInfo = tasks.register("generateKaoriBuildInfo") {
    inputs.properties(
        mapOf(
            "versionName" to kaoriVersionName,
            "versionCode" to kaoriVersionCode,
        ),
    )
    outputs.file(generatedKaoriBuildInfoFile)
    outputs.cacheIf { true }
    doLast {
        val outputFile = generatedKaoriBuildInfoFile.get().asFile
        outputFile.parentFile.mkdirs()
        outputFile.writeText(
            "package com.kaori.shared.core.model\n\n" +
                "internal object KaoriBuildInfo {\n" +
                "    const val VERSION_NAME = \"$kaoriVersionName\"\n" +
                "    const val VERSION_CODE = $kaoriVersionCode\n" +
                "}\n",
        )
    }
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    dependsOn(generateKaoriBuildInfo)
}

kotlin {
    android {
        namespace = "com.kaori.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        buildToolsVersion = "37.0.0"
        minSdk = 29
        androidResources {
            enable = true
        }
        withHostTest {}
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
        }
    }

    applyDefaultHierarchyTemplate()

    jvm("desktop") {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generatedKaoriBuildInfoDir)
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.animation)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.graphics)
            implementation(libs.compose.material3)
            implementation(libs.compose.components.resources)
            implementation(libs.kyant.backdrop)
            implementation(libs.kyant.shapes)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.session)
            implementation(libs.kuromoji)
        }
        getByName("desktopMain") {
            dependencies {
                implementation(libs.ktor.client.cio)
                implementation(libs.jna.platform)
                implementation(libs.sqlite.jdbc)
                implementation(libs.kuromoji)
                val mediampMpv = libs.mediamp.mpv.asProvider().get()
                implementation("${mediampMpv.group}:${mediampMpv.name}:${mediampMpv.version}") {
                    exclude(group = "org.jetbrains.compose.material", module = "material-icons-extended")
                }
                val mediampMpvWin = libs.mediamp.mpv.runtime.windows.x64.get()
                runtimeOnly("${mediampMpvWin.group}:${mediampMpvWin.name}:${mediampMpvWin.version}") {
                    exclude(group = "org.jetbrains.compose.material", module = "material-icons-extended")
                }
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    packageOfResClass = "com.kaori.shared.resources"
}
