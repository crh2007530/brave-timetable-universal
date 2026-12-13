import com.android.build.api.variant.FilterConfiguration
import groovy.json.JsonSlurper
import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
}

abstract class VerifyStoreSubmissionTask : DefaultTask() {
    @get:Input
    abstract val missingInputs: ListProperty<String>

    @TaskAction
    fun verify() {
        val problems = missingInputs.get()
        check(problems.isEmpty()) { "Store submission is missing: ${problems.joinToString()}" }
    }
}

kotlin {
    jvmToolchain(21)
}

// 从根目录 school.json 读取本校定制配置（仅改这一个文件即可定制专属包名、桌面图标名与默认学校）
val schoolJsonText = providers.fileContents(rootProject.layout.projectDirectory.file("school.json")).asText.orNull
@Suppress("UNCHECKED_CAST")
val schoolConfigMap: Map<String, Any?> = try {
    if (!schoolJsonText.isNullOrBlank()) JsonSlurper().parseText(schoolJsonText) as? Map<String, Any?> ?: emptyMap()
    else emptyMap()
} catch (_: Exception) {
    emptyMap()
}
val rawSchoolId = (schoolConfigMap["id"] as? String).orEmpty().trim().lowercase()
    .replace(Regex("[^a-z0-9]"), "")
val safeSchoolId = when {
    rawSchoolId.isEmpty() -> "universal"
    !rawSchoolId.first().isLetter() -> "s$rawSchoolId".take(24)
    else -> rawSchoolId.take(24)
}
val configuredAppName = (schoolConfigMap["appName"] as? String).orEmpty().trim()
    .ifEmpty { "brave课表通用版" }

// 固定发布签名支持：优先读取环境变量，其次本地 keystore.properties（不入库）
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}
val releaseStorePath = System.getenv("ANDROID_KEYSTORE_PATH")
    ?: keystoreProps.getProperty("storeFile")
val releaseStorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
    ?: keystoreProps.getProperty("storePassword")
val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
    ?: keystoreProps.getProperty("keyAlias")
val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
    ?: keystoreProps.getProperty("keyPassword")
val hasReleaseSigning = !releaseStorePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()
val enableDebugUsageStats = providers.gradleProperty("enableDebugUsageStats").orNull == "true"
val storeDistribution = providers.gradleProperty("storeDistribution").orNull == "true"

android {
    namespace = "com.xingheyuzhuan.shiguangschedule"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.brave.timetable.$safeSchoolId"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 67
        versionName = "0.8.10-$safeSchoolId"

        val configuredUsagePingUrl = (schoolConfigMap["usagePingUrl"] as? String).orEmpty().trim()
            .replace("\\", "\\\\").replace("\"", "\\\"")
        resValue("string", "app_name", configuredAppName)
        buildConfigField("boolean", "USAGE_STATS_ENABLED", "false")
        buildConfigField("String", "USAGE_PING_URL", "\"$configuredUsagePingUrl\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (storeDistribution) ndk.abiFilters.addAll(listOf("arm64-v8a", "armeabi-v7a", "x86_64"))
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        // debug 包加 .dev 后缀：和正式签名版共存，不动现场数据
        debug {
            applicationIdSuffix = ".dev"
            buildConfigField("boolean", "USAGE_STATS_ENABLED", enableDebugUsageStats.toString())
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    splits {
        abi {
            isEnable = !storeDistribution
            exclude("mips", "mips64", "armeabi", "riscv64", "x86")
            isUniversalApk = false
            include("armeabi-v7a", "arm64-v8a", "x86_64")
        }
    }

    if (storeDistribution) sourceSets.getByName("release").manifest.srcFile("src/store/AndroidManifest.xml")

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("zh", "zh-rCN", "zh-rTW", "en")
    }
}

val storeSubmissionProblems = buildList {
    val privacyUrl = runCatching { URI((schoolConfigMap["privacyPolicyUrl"] as? String).orEmpty().trim()) }.getOrNull()
    val filingNumber = (schoolConfigMap["appFilingNumber"] as? String).orEmpty().trim()
    val guideUrl = (schoolConfigMap["campusGuideUrl"] as? String).orEmpty().trim()
    val guideUri = runCatching { URI(guideUrl) }.getOrNull()
    if (!storeDistribution) add("-PstoreDistribution=true")
    if (!hasReleaseSigning || !rootProject.file(releaseStorePath!!).isFile) add("release signing keystore")
    if (privacyUrl?.scheme != "https" || privacyUrl.host.isNullOrBlank() || privacyUrl.userInfo != null) {
        add("HTTPS privacyPolicyUrl in school.json")
    }
    if (filingNumber.isBlank()) add("appFilingNumber in school.json for mainland China stores")
    if (guideUrl.isNotBlank() && (
            guideUri?.scheme != "https" || guideUri.host.isNullOrBlank() ||
                guideUri.userInfo != null || guideUri.query != null || guideUri.fragment != null
            )) {
        add("HTTPS campusGuideUrl without credentials, query or fragment")
    }
}

val verifyStoreSubmission = tasks.register<VerifyStoreSubmissionTask>("verifyStoreSubmission") {
    group = "verification"
    description = "Checks the inputs for the Android store package."
    missingInputs.set(storeSubmissionProblems)
}

tasks.register("assembleStorePackage") {
    group = "build"
    description = "Verifies mainland China store inputs and builds signed release APKs."
    dependsOn(verifyStoreSubmission, "assembleRelease")
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    if (providers.gradleProperty("guidePreviewUrl").isPresent) {
        doFirst { error("guidePreviewUrl is for debug APKs only") }
    }
    if (gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "assembleStorePackage" }) {
        dependsOn(verifyStoreSubmission)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.core.remoteviews)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.animation)
    implementation(libs.androidx.datastore.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.datetime)
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.core)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.workmanager)
    implementation(libs.koin.compose)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.koin.annotations)
    debugImplementation(libs.compose.ui.tooling)
}

androidComponents {
    onVariants { variant ->
        val buildType = variant.buildType ?: ""
        val versionName = android.defaultConfig.versionName ?: ""

        variant.outputs.forEach { output ->
            val abiFilter = output.filters.find {
                it.filterType == FilterConfiguration.FilterType.ABI
            }?.identifier ?: "universal"

            output.outputFileName.set("brave-timetable-${safeSchoolId}-v${versionName}-${abiFilter}-${buildType}.apk")
        }
    }
}
