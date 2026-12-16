plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val releaseSigningValues = listOf(
    providers.environmentVariable("ANDROID_SIGNING_KEYSTORE").orNull,
    providers.environmentVariable("ANDROID_SIGNING_STORE_PASSWORD").orNull,
    providers.environmentVariable("ANDROID_SIGNING_KEY_ALIAS").orNull,
    providers.environmentVariable("ANDROID_SIGNING_KEY_PASSWORD").orNull
)
val hasReleaseSigningValues = releaseSigningValues.any { !it.isNullOrBlank() }
if (hasReleaseSigningValues && releaseSigningValues.any { it.isNullOrBlank() }) {
    throw GradleException("All ANDROID_SIGNING_* environment variables are required for release signing.")
}

android {
    namespace = "com.tracolivre.automator"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tracolivre.automator"
        minSdk = 26
        targetSdk = 35
        versionCode = 44
        versionName = "1.0.3"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (hasReleaseSigningValues) {
            create("automatedRelease") {
                storeFile = file(releaseSigningValues[0]!!)
                storePassword = releaseSigningValues[1]
                keyAlias = releaseSigningValues[2]
                keyPassword = releaseSigningValues[3]
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName(
                if (hasReleaseSigningValues) "automatedRelease" else "debug"
            )
        }
    }

}

tasks.register("prepareReleaseApk", org.gradle.api.tasks.Sync::class) {
    dependsOn("assembleRelease")
    from(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
    into(layout.buildDirectory.dir("outputs/weelife"))
    rename { "WeeLife Line Art v${android.defaultConfig.versionName}.apk" }
    doLast {
        val weelifeDirectory = destinationDir
        val finalApk = weelifeDirectory.resolve("WeeLife Line Art v${android.defaultConfig.versionName}.apk")
        weelifeDirectory.listFiles()
            ?.filter { it.isFile && it.extension.equals("apk", ignoreCase = true) && it != finalApk }
            ?.forEach { it.delete() }
    }
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
}
