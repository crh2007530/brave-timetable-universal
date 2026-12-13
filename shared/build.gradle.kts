import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.koin.compiler)
    alias(libs.plugins.androidx.room3)
    alias(libs.plugins.wire)
    alias(libs.plugins.aboutLibraries)
}

abstract class GenerateSchoolConfigTask : DefaultTask() {
    @get:InputFile
    @get:Optional
    abstract val schoolJsonFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Input
    abstract val guidePreviewUrl: Property<String>

    @get:Input
    abstract val storeDistribution: Property<Boolean>

    private fun escapeKt(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$").replace("\n", "").replace("\r", "")

    @TaskAction
    fun generate() {
        val file = schoolJsonFile.orNull?.asFile
        @Suppress("UNCHECKED_CAST")
        val map: Map<String, Any?> = try {
            if (file != null && file.exists()) {
                JsonSlurper().parseText(file.readText(Charsets.UTF_8)) as? Map<String, Any?> ?: emptyMap()
            } else {
                emptyMap()
            }
        } catch (_: Exception) {
            emptyMap()
        }
        val id = (map["id"] as? String).orEmpty().trim().lowercase()
            .replace(Regex("[^a-z0-9]"), "").ifEmpty { "universal" }
        val appName = (map["appName"] as? String).orEmpty().trim().ifEmpty { "brave课表通用版" }
        val schoolName = (map["schoolName"] as? String).orEmpty().trim()
        val jwxtUrl = (map["jwxtUrl"] as? String).orEmpty().trim()
        val freeRoomUrl = (map["freeRoomUrl"] as? String).orEmpty().trim()
        val portalUrl = (map["portalUrl"] as? String).orEmpty().trim()
        val libraryUrl = (map["libraryUrl"] as? String).orEmpty().trim()
        val engine = (map["engine"] as? String).orEmpty().trim().lowercase().ifEmpty { "auto" }
        val forStore = storeDistribution.get()
        val updateUrl = if (forStore) "" else (map["updateUrl"] as? String).orEmpty().trim()
        val feedbackUrl = (map["feedbackUrl"] as? String).orEmpty().trim()
        val campusGuideUrl = guidePreviewUrl.get().ifBlank { (map["campusGuideUrl"] as? String).orEmpty().trim() }
        val announcementUrl = (map["announcementUrl"] as? String).orEmpty().trim()
        val usagePingUrl = (map["usagePingUrl"] as? String).orEmpty().trim()
        val privacyPolicyUrl = (map["privacyPolicyUrl"] as? String).orEmpty().trim()
        val appFilingNumber = (map["appFilingNumber"] as? String).orEmpty().trim()
        val servicesJson = (map["services"] as? List<*>)
            ?.takeIf { it.isNotEmpty() }
            ?.let { JsonOutput.toJson(it) }
            .orEmpty()
        val hiddenServices = (map["hiddenServiceIds"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.lowercase()?.takeIf { s -> s.isNotEmpty() } }
            ?.joinToString(",")
            .orEmpty()

        val target = outputDir.get().file("com/xingheyuzhuan/shiguangschedule/ui/campus/freeroom/BuildSchoolConfig.kt").asFile
        target.parentFile.mkdirs()
        target.writeText(
            """
            package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

            /** 由根目录 school.json 自动生成，无需手动编辑。 */
            internal object BuildSchoolConfig {
                const val ID: String = "${escapeKt(id)}"
                const val APP_NAME: String = "${escapeKt(appName)}"
                const val SCHOOL_NAME: String = "${escapeKt(schoolName)}"
                const val JWXT_URL: String = "${escapeKt(jwxtUrl)}"
                const val FREE_ROOM_URL: String = "${escapeKt(freeRoomUrl)}"
                const val PORTAL_URL: String = "${escapeKt(portalUrl)}"
                const val LIBRARY_URL: String = "${escapeKt(libraryUrl)}"
                const val ENGINE: String = "${escapeKt(engine)}"
                const val UPDATE_URL: String = "${escapeKt(updateUrl)}"
                const val STORE_DISTRIBUTION: Boolean = $forStore
                const val FEEDBACK_URL: String = "${escapeKt(feedbackUrl)}"
                const val CAMPUS_GUIDE_URL: String = "${escapeKt(campusGuideUrl)}"
                const val ANNOUNCEMENT_URL: String = "${escapeKt(announcementUrl)}"
                const val USAGE_PING_URL: String = "${escapeKt(usagePingUrl)}"
                const val PRIVACY_POLICY_URL: String = "${escapeKt(privacyPolicyUrl)}"
                const val APP_FILING_NUMBER: String = "${escapeKt(appFilingNumber)}"
                const val SERVICES_JSON: String = "${escapeKt(servicesJson)}"
                const val HIDDEN_SERVICES: String = "${escapeKt(hiddenServices)}"
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
    }
}

val generateSchoolConfig = tasks.register<GenerateSchoolConfigTask>("generateSchoolConfig") {
    group = "build"
    description = "从根目录 school.json 生成本校默认配置类 BuildSchoolConfig.kt。"
    val cfgFile = rootProject.layout.projectDirectory.file("school.json")
    if (cfgFile.asFile.exists()) {
        schoolJsonFile.set(cfgFile)
    }
    outputDir.set(layout.buildDirectory.dir("generated/schoolConfig"))
    guidePreviewUrl.set(providers.gradleProperty("guidePreviewUrl").map { url ->
        require(url.matches(Regex("http://(127\\.0\\.0\\.1|10\\.0\\.2\\.2):[0-9]{1,5}"))) {
            "guidePreviewUrl only accepts an explicit loopback test service"
        }
        url
    }.orElse(""))
    storeDistribution.set(providers.gradleProperty("storeDistribution").map { it == "true" }.orElse(false))
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    jvm()

    android {
        namespace = "com.xingheyuzhuan.shiguangschedule.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_21
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateSchoolConfig.map { it.outputDir })
            dependencies {
                // Compose Multiplatform 核心 UI 库
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.material3)
                implementation(libs.compose.material3.adaptive)
                implementation(libs.compose.material3.adaptive.navigation.suite)
                implementation(libs.compose.ui)
                implementation(libs.compose.animation)
                implementation(libs.compose.components.resources)
                implementation(libs.compose.ui.tooling.preview)

                // material颜色库
                implementation(libs.material.kolor.material3)

                // Lifecycle & Navigation3 导航体系
                implementation(libs.androidx.lifecycle.viewmodel.compose)
                implementation(libs.androidx.lifecycle.runtime.compose)
                implementation(libs.androidx.navigation3.ui)
                implementation(libs.androidx.lifecycle.viewmodel.navigation3)

                // UI 补充库 (Coil & 开源许可)
                implementation(libs.coil.compose)
                implementation(libs.aboutlibraries.compose.m3)

                // Koin 依赖注入
                implementation(project.dependencies.platform(libs.koin.bom))
                implementation(libs.koin.core)
                implementation(libs.koin.compose)
                implementation(libs.koin.compose.viewmodel)

                // Serialization & 工具库
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.serialization.cbor)
                implementation(libs.kotlinx.datetime)
                implementation(libs.kgit)
                implementation(libs.okio)

                // Ktor 核心网络库
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.logging)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.ktor.client.auth)
                implementation(libs.koin.annotations)

                // Room 3.0 & DataStore 存储
                implementation(libs.androidx.room3.runtime)
                implementation(libs.androidx.datastore.preferences)
                implementation(libs.androidx.datastore.core)

                // Wire Protobuf 运行时
                implementation(libs.wire.runtime)
            }
        }

        androidMain.dependencies {
            implementation("com.google.zxing:core:3.5.3")
            implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
            implementation("com.google.mlkit:barcode-scanning:17.3.0")
            implementation("androidx.camera:camera-core:1.4.0")
            implementation("androidx.camera:camera-camera2:1.4.0")
            implementation("androidx.camera:camera-lifecycle:1.4.0")
            implementation("androidx.camera:camera-view:1.4.0")
            implementation(libs.androidx.sqlite.framework)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.webkit)
            implementation("androidx.core:core-ktx:1.13.1")
        }

        jvmMain.dependencies {
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.nucleus.core.runtime)
            implementation(libs.nucleus.darkmode.detector)
            implementation(libs.commons.lang3)
            implementation(libs.filekit.dialogs.compose)
        }

        iosMain.dependencies {
            implementation(libs.androidx.sqlite.framework)
            implementation(libs.ktor.client.darwin)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.ktor.client.mock)
        }

        jvmTest.dependencies {
            implementation("org.jetbrains.compose.ui:ui-test:1.12.2")
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.resources {
    publicResClass = true
}

dependencies {
    androidRuntimeClasspath(libs.compose.ui.tooling)
    add("kspAndroid", libs.androidx.room3.compiler)
    add("kspJvm", libs.androidx.room3.compiler)
    add("kspIosArm64", libs.androidx.room3.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room3.compiler)
}

// 导出第三方依赖许可信息
aboutLibraries {
    export {
        outputPath = file("src/commonMain/composeResources/files/aboutlibraries.json")
        prettyPrint = true
    }
    library {
        duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
    }
}

// Room 3.0 插件配置 schema 导出路径
room3 {
    schemaDirectory("$projectDir/schemas")
}

// Wire 编译配置
wire {
    sourcePath {
        srcDir("src/commonMain/proto")
    }

    kotlin {
        escapeKotlinKeywords = true
        enumMode = "enum_class"
        rpcRole = "none"
    }
}

// 打包离线资源 Task
val packSchoolsZip = tasks.register<Zip>("packSchoolsZip") {
    group = "build"
    description = "将离线适配资源打包为 composeResources ZIP 资源文件。"

    from(layout.projectDirectory.dir("assets/offline_repo"))
    destinationDirectory.set(layout.projectDirectory.dir("src/commonMain/composeResources/files"))
    archiveFileName.set("offline_schools.zip")
}

// 绑定生成 Task 至 Compose Resources 编译生命周期
val exportLibraryDefinitions = tasks.named("exportLibraryDefinitions")

tasks.matching {
    it.name.startsWith("generateComposeResClass") ||
            it.name.startsWith("copyNonXmlValueResources") ||
            it.name.startsWith("prepareComposeResources")
}.configureEach {
    dependsOn(packSchoolsZip)
    dependsOn(exportLibraryDefinitions)
}
