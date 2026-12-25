import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.compose)
}

val kaoriPackageVersion = rootProject.extra["kaoriPackageVersion"] as String

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
}

compose.desktop {
    application {
        mainClass = "com.kaori.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            modules("java.net.http", "java.sql")
            packageName = "Kaori"
            packageVersion = kaoriPackageVersion
            windows {
                iconFile.set(project.file("src/main/resources/kaori_icon.ico"))
                perUserInstall = true
                menu = true
                shortcut = true
                upgradeUuid = "21777f5d-71ea-48c2-94c3-5d45fd497e40"
            }
        }
    }
}
