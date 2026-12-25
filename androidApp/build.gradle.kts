plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val kaoriVersionName = rootProject.extra["kaoriVersionName"] as String
val kaoriVersionCode = rootProject.extra["kaoriVersionCode"] as Int

val kaoriKeystorePath = System.getenv("KAORI_KEYSTORE_PATH")
val kaoriKeystorePassword = System.getenv("KAORI_KEYSTORE_PASSWORD")
val kaoriKeyAlias = System.getenv("KAORI_KEY_ALIAS")
val kaoriKeyPassword = System.getenv("KAORI_KEY_PASSWORD")
val kaoriSigningValues = listOf(kaoriKeystorePath, kaoriKeystorePassword, kaoriKeyAlias, kaoriKeyPassword)
val kaoriPresentSigningValueCount = kaoriSigningValues.count { !it.isNullOrBlank() }
val kaoriHasCompleteSigning = kaoriPresentSigningValueCount == kaoriSigningValues.size
if (kaoriPresentSigningValueCount in 1 until kaoriSigningValues.size) {
    throw GradleException("Incomplete Android signing configuration")
}

android {
    namespace = "com.kaori.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    signingConfigs {
        if (kaoriHasCompleteSigning) {
            create("release") {
                storeFile = file(kaoriKeystorePath!!)
                storePassword = kaoriKeystorePassword
                keyAlias = kaoriKeyAlias
                keyPassword = kaoriKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "com.kaori.app"
        minSdk = 29
        targetSdk = 37
        versionCode = kaoriVersionCode
        versionName = kaoriVersionName
    }

    buildTypes {
        release {
            if (kaoriHasCompleteSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += arrayOf(
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
                "kotlin/**",
                "META-INF/*.version",
                "META-INF/**/LICENSE.txt",
            )
            excludes += listOf(
                "META-INF/CONTRIBUTORS.md",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE.md",
            )
        }
    }

    lint {
        checkReleaseBuilds = false
    }
}

val kaoriReleasePackagingTaskNames = setOf(
    "assembleRelease",
    "packageRelease",
    "packageReleaseUniversalApk",
    "validateSigningRelease",
    "bundleRelease",
    "packageReleaseBundle",
    "signReleaseBundle",
    "assembleReleaseBundle",
)
val kaoriAndroidProjectPath = project.path
gradle.taskGraph.whenReady {
    val kaoriReleaseTasks = allTasks.filter { it.path.startsWith("$kaoriAndroidProjectPath:") }
    if (kaoriReleaseTasks.any { it.name.contains("Release", ignoreCase = true) && it.name.contains("bundle", ignoreCase = true) }) {
        throw GradleException("Android App Bundles are not distributed")
    }
    if (!kaoriHasCompleteSigning && kaoriReleaseTasks.any { it.name in kaoriReleasePackagingTaskNames }) {
        throw GradleException("Android release signing is required")
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
}
