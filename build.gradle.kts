import java.util.Properties
import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.multiplatform.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.jetbrains.compose) apply false
}

val kaoriVersionPropertiesFile = rootProject.file("version.properties")
if (!kaoriVersionPropertiesFile.isFile) {
    throw GradleException("Invalid Kaori version properties")
}
val kaoriVersionProperties = Properties()
try {
    kaoriVersionPropertiesFile.inputStream().use { kaoriVersionProperties.load(it) }
} catch (exception: Exception) {
    throw GradleException("Invalid Kaori version properties")
}
val kaoriVersionDigits = Regex("""^\d+$""")
fun readKaoriVersionPart(key: String): Int {
    val rawValue = kaoriVersionProperties.getProperty(key)
    if (rawValue == null || !kaoriVersionDigits.matches(rawValue)) {
        throw GradleException("Invalid Kaori version properties")
    }
    return rawValue.toIntOrNull() ?: throw GradleException("Invalid Kaori version properties")
}
val kaoriVersionMajor = readKaoriVersionPart("version.major")
val kaoriVersionMinor = readKaoriVersionPart("version.minor")
val kaoriVersionPatch = readKaoriVersionPart("version.patch")
val kaoriDefaultVersionName = "$kaoriVersionMajor.$kaoriVersionMinor.$kaoriVersionPatch"
val kaoriVersionNameProperty = providers.gradleProperty("kaori.versionName").orNull
val kaoriVersionName = kaoriVersionNameProperty ?: kaoriDefaultVersionName
if (!Regex("""^\d+\.\d+\.\d+(-dev\.\d+)?$""").matches(kaoriVersionName)) {
    throw GradleException("Invalid Kaori version name")
}
val kaoriVersionCodeProperty = providers.gradleProperty("kaori.versionCode").orNull
val kaoriVersionCode = if (kaoriVersionCodeProperty == null) {
    1
} else {
    if (!kaoriVersionDigits.matches(kaoriVersionCodeProperty)) {
        throw GradleException("Invalid Kaori build number")
    }
    val parsedVersionCode = kaoriVersionCodeProperty.toLongOrNull()
    if (parsedVersionCode == null || parsedVersionCode < 1L || parsedVersionCode > 2_100_000_000L) {
        throw GradleException("Invalid Kaori build number")
    }
    parsedVersionCode.toInt()
}
val kaoriPackageVersion = kaoriVersionName.substringBefore("-")
extra["kaoriVersionName"] = kaoriVersionName
extra["kaoriVersionCode"] = kaoriVersionCode
extra["kaoriPackageVersion"] = kaoriPackageVersion
