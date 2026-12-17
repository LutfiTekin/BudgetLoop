import java.util.Properties

plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlinSerialization) apply false
}

val versionPropsFile = file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.exists()) {
        versionPropsFile.inputStream().use { load(it) }
    }
}

val propVersionCode = versionProps.getProperty("APP", "1").trim().toInt()
val overrideVersionCode = findProperty("appVersionCode")?.toString()?.trim()?.toIntOrNull()
extra["appVersionCode"] = overrideVersionCode ?: propVersionCode
extra["appEpochSize"] = versionProps.getProperty("EPOCH_SIZE", "1000").trim().toInt()
extra["appVersionSuffix"] = versionProps.getProperty("VERSION_NAME_SUFFIX", "dev").trim()
