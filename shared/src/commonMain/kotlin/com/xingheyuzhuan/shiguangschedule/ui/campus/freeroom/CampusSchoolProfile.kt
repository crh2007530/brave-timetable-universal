package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import com.xingheyuzhuan.shiguangschedule.data.campus.device.CampusCredentialStore
import androidx.compose.runtime.mutableIntStateOf
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.SchoolImportUrl

/**
 * 教务系统内核类型：决定空教室查询使用哪套接口协议。
 *
 * 支持新正方、树维和强智。无法识别时使用网页模式。
 */
internal enum class AcademicEngine(val id: String, val label: String) {
    AUTO("auto", "自动识别"),
    ZFSOFT("zfsoft", "新正方教务 (/jwglxt)"),
    EAMS("eams", "树维教务 (/eams)"),
    QZ("qz", "强智教务 (/jsxsd)"),
    WEB_ONLY("web", "通用网页模式");

    companion object {
        fun fromId(raw: String?): AcademicEngine =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

/** 一所高校的通用配置（用于空教室查询、常用服务与成绩入口）。 */
internal data class CampusSchoolProfile(
    val id: String,
    val name: String,
    val jwxtUrl: String,
    val freeRoomUrl: String = "",
    val portalUrl: String = "",
    val libraryUrl: String = "",
    val engine: AcademicEngine = AcademicEngine.AUTO,
    val isCustom: Boolean = false,
) {
    /** 实际生效的空教室起始地址：优先用显式配置的空教室页，其次教务入口。 */
    val effectiveEntryUrl: String
        get() = jwxtUrl.ifBlank { freeRoomUrl }

    /** 登录后建议跳转的空教室页面（网页模式 / 兜底直达）。 */
    fun resolvedFreeRoomPageUrl(currentOrigin: String = ""): String {
        if (freeRoomUrl.isNotBlank()) return freeRoomUrl
        val origin = currentOrigin.ifBlank { extractOrigin(jwxtUrl) }
        if (origin.isBlank()) return jwxtUrl
        return when (detectAcademicEngine(jwxtUrl, engine)) {
            AcademicEngine.ZFSOFT -> "$origin/jwglxt/cdjy/cdjy_cxKxcdlb.html"
            AcademicEngine.EAMS -> "$origin/eams/classroom/apply/free.action"
            AcademicEngine.QZ -> "$origin/jsxsd/kbxx/kxjs_query"
            else -> jwxtUrl
        }
    }
}

internal object PresetSchools {
    val JXUTCM = CampusSchoolProfile(
        id = "jxutcm",
        name = "江西中医药大学",
        jwxtUrl = "https://jiaowu.jxutcm.edu.cn/",
        portalUrl = "http://portal.jxutcm.edu.cn",
        libraryUrl = "https://lib.jxutcm.edu.cn",
        engine = AcademicEngine.AUTO,
    )

    val CTGU = CampusSchoolProfile(
        id = "ctgu",
        name = "三峡大学",
        jwxtUrl = "http://jwxt.ctgu.edu.cn/",
        portalUrl = "https://portal.ctgu.edu.cn/",
        libraryUrl = "https://lib.ctgu.edu.cn/",
        engine = AcademicEngine.AUTO,
    )

    val BUILD_CUSTOM: CampusSchoolProfile? =
        if (BuildSchoolConfig.ID != "universal" && BuildSchoolConfig.JWXT_URL.isNotBlank()) {
            val cleanJwxt = normalizeSchoolUrl(BuildSchoolConfig.JWXT_URL)
            if (cleanJwxt.isNotBlank()) {
                val basePreset = listOf(JXUTCM, CTGU).firstOrNull { it.id == BuildSchoolConfig.ID }
                CampusSchoolProfile(
                    id = BuildSchoolConfig.ID,
                    name = BuildSchoolConfig.SCHOOL_NAME.ifBlank { basePreset?.name ?: BuildSchoolConfig.APP_NAME },
                    jwxtUrl = cleanJwxt,
                    freeRoomUrl = normalizeSchoolUrl(BuildSchoolConfig.FREE_ROOM_URL).ifBlank { basePreset?.freeRoomUrl.orEmpty() },
                    portalUrl = normalizeSchoolUrl(BuildSchoolConfig.PORTAL_URL).ifBlank { basePreset?.portalUrl.orEmpty() },
                    libraryUrl = normalizeSchoolUrl(BuildSchoolConfig.LIBRARY_URL).ifBlank { basePreset?.libraryUrl.orEmpty() },
                    engine = AcademicEngine.fromId(BuildSchoolConfig.ENGINE),
                    isCustom = false,
                )
            } else null
        } else null

    val ALL: List<CampusSchoolProfile> = buildList {
        BUILD_CUSTOM?.let { add(it) }
        listOf(JXUTCM, CTGU).forEach { preset ->
            if (none { it.id == preset.id }) add(preset)
        }
    }

    val DEFAULT: CampusSchoolProfile = BUILD_CUSTOM ?: JXUTCM

    fun byId(id: String?): CampusSchoolProfile? =
        ALL.firstOrNull { it.id == id }
}

/** 从完整 URL 提取 scheme://host[:port]。 */
internal fun extractOrigin(url: String): String {
    val trimmed = url.trim()
    val schemeIdx = trimmed.indexOf("://")
    if (schemeIdx < 0) return ""
    val end = trimmed.indexOfAny(charArrayOf('/', '?', '#'), schemeIdx + 3)
    return if (end < 0) trimmed else trimmed.substring(0, end)
}

/** 规范化用户输入的网址，缺少协议时默认补 https://。 */
internal fun normalizeSchoolUrl(raw: String): String = SchoolImportUrl.parse(raw)?.fullUrl.orEmpty()

/**
 * 按 URL 特征与配置识别教务引擎。
 * 实时 URL 明确落入 /jwglxt、/eams、/jsxsd 时优先按真实路径识别。
 */
internal fun detectAcademicEngine(
    url: String,
    configured: AcademicEngine = AcademicEngine.AUTO,
): AcademicEngine {
    val lower = url.lowercase()
    return when {
        "/jwglxt" in lower -> AcademicEngine.ZFSOFT
        "/eams" in lower -> AcademicEngine.EAMS
        "/jsxsd" in lower -> AcademicEngine.QZ
        configured != AcademicEngine.AUTO -> configured
        else -> AcademicEngine.WEB_ONLY
    }
}

/**
 * 判断当前 WebView URL 是否仍处于统一身份认证 / 教务登录页。
 */
internal fun isAcademicLoginUrl(url: String): Boolean {
    val lower = url.lowercase()
    if (lower.isBlank() || lower == "about:blank") return true
    val loginSignals = listOf(
        "authserver",
        "/cas/login",
        "/sso/login",
        "login_slogin",
        "/eams/login",
        "/jsxsd/xk/loginto",
        "/jsxsd/login",
        "ids.jxutcm",
        "unifiedlogin",
        "oauth/authorize",
    )
    return loginSignals.any { it in lower }
}

/** 本地持久化当前选中的学校配置。 */
internal object CampusSchoolProfileStore {
    private const val PROVIDER = "universal_school"
    val revision = mutableIntStateOf(0)

    fun load(store: CampusCredentialStore): CampusSchoolProfile {
        val saved = store.read(PROVIDER)
        val id = saved["id"].orEmpty()
        if (id.isBlank()) {
            // 定制包默认直接使用 school.json 注入的本校配置；通用包默认江西中医药大学，随时可切换
            return PresetSchools.DEFAULT
        }
        val preset = PresetSchools.byId(id)
        if (preset != null && saved["isCustom"] != "true") {
            val savedFreeRoomUrl = saved["freeRoomUrl"]?.takeIf {
                it.isNotBlank() &&
                    !(id == "jxutcm" &&
                        it == "https://jwxt.jxutcm.edu.cn/jwglxt/cdjy/cdjy_cxKxcdlb.html")
            }
            return preset.copy(
                freeRoomUrl = savedFreeRoomUrl ?: preset.freeRoomUrl,
            )
        }
        val name = saved["name"].orEmpty().ifBlank { "自定义学校" }
        val jwxtUrl = saved["jwxtUrl"].orEmpty()
        val freeRoomUrl = saved["freeRoomUrl"].orEmpty()
        val portalUrl = saved["portalUrl"].orEmpty()
        val libraryUrl = saved["libraryUrl"].orEmpty()
        val engine = AcademicEngine.fromId(saved["engine"])
        return CampusSchoolProfile(
            id = id,
            name = name,
            jwxtUrl = jwxtUrl,
            freeRoomUrl = freeRoomUrl,
            portalUrl = portalUrl,
            libraryUrl = libraryUrl,
            engine = engine,
            isCustom = true,
        )
    }

    fun save(store: CampusCredentialStore, profile: CampusSchoolProfile) {
        store.write(
            PROVIDER,
            mapOf(
                "id" to profile.id,
                "name" to profile.name,
                "jwxtUrl" to normalizeSchoolUrl(profile.jwxtUrl),
                "freeRoomUrl" to normalizeSchoolUrl(profile.freeRoomUrl),
                "portalUrl" to normalizeSchoolUrl(profile.portalUrl),
                "libraryUrl" to normalizeSchoolUrl(profile.libraryUrl),
                "engine" to profile.engine.id,
                "isCustom" to profile.isCustom.toString(),
            )
        )
        revision.intValue++
    }

    /** 在网页模式中点击「设为本校空教室页」后记住该地址。 */
    fun saveRememberedFreeRoomUrl(store: CampusCredentialStore, url: String) {
        val clean = normalizeSchoolUrl(url)
        if (clean.isBlank()) return
        store.write(PROVIDER, mapOf("freeRoomUrl" to clean))
    }
}
