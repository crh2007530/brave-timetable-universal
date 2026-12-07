package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list

import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfile
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.PresetSchools
import school_index.Adapter
import school_index.AdapterCategory
import school_index.School

internal data class SchoolImportMatch(val schoolName: String, val adapter: Adapter, val destination: Destination.WebView)

internal fun schoolImportDestination(adapter: Adapter, resourceFolder: String): Destination.WebView {
    val file = adapter.asset_js_path.ifBlank { "${adapter.adapter_id}.js" }
    val assetPath = "$resourceFolder/$file"
    val url = adapter.import_url.orEmpty().ifBlank { "about:blank" }
    return Destination.WebView(initialUrl = url, assetJsPath = assetPath)
}

internal data class SchoolImportUrl(val host: String, val path: String, val fullUrl: String = "https://$host$path") {
    companion object {
        private val urlPattern = Regex(
            """^https?://([a-z0-9](?:[a-z0-9.-]*[a-z0-9])?)(?::(\d{1,5}))?(/[^?#\s\\]*)?(?:\?[^#\s\\]*)?(?:#[^\s\\]*)?$""",
            RegexOption.IGNORE_CASE
        )

        fun parse(input: String): SchoolImportUrl? {
            val raw = input.trim()
            val url = when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("http://", ignoreCase = true) ||
                    raw.startsWith("https://", ignoreCase = true) ->
                    raw.substringBefore("://").lowercase() + "://" + raw.substringAfter("://")
                else -> "https://$raw"
            }
            val match = urlPattern.matchEntire(url) ?: return null
            val host = match.groupValues[1].lowercase()
            if (host.length > 253 || !host.contains('.') ||
                host.split('.').any { it.isEmpty() || it.length > 63 || it.first() == '-' || it.last() == '-' }
            ) return null
            val port = match.groupValues[2]
            if (port.isNotEmpty() && port.toInt() !in 1..65535) return null
            val path = match.groupValues[3].trimEnd('/').lowercase()
            return SchoolImportUrl(host, path, url)
        }
    }
}

internal fun SchoolImportUrl.asCampusProfile(
    current: CampusSchoolProfile,
    matchedSchoolName: String? = null,
): CampusSchoolProfile {
    val exact = (listOf(current) + PresetSchools.ALL).firstOrNull {
        SchoolImportUrl.parse(it.jwxtUrl)?.fullUrl?.trimEnd('/') == fullUrl.trimEnd('/')
    }
    if (exact != null) return exact
    val related = (listOf(current) + PresetSchools.ALL).firstOrNull {
        SchoolImportUrl.parse(it.jwxtUrl)?.host == host &&
            (matchedSchoolName == null || it.name == matchedSchoolName)
    }
    return if (related != null) {
        related.copy(jwxtUrl = fullUrl, isCustom = true)
    } else {
        CampusSchoolProfile(
            id = "custom",
            name = matchedSchoolName ?: host,
            jwxtUrl = fullUrl,
            isCustom = true,
        )
    }
}

internal fun findSchoolImports(input: SchoolImportUrl, schools: List<School>): List<SchoolImportMatch> {
    val candidates = schools.flatMap { school ->
        school.adapters.filter { adapter ->
            adapter.category == AdapterCategory.BACHELOR_AND_ASSOCIATE ||
                adapter.category == AdapterCategory.POSTGRADUATE
        }.mapNotNull { adapter ->
            val destination = schoolImportDestination(adapter, school.resource_folder)
            val urls = listOfNotNull(adapter.import_url, destination.initialUrl)
            val matches = urls.mapNotNull(SchoolImportUrl::parse).filter { it.host == input.host }
            if (matches.isEmpty()) return@mapNotNull null
            val score = matches.maxOf { candidate ->
                when {
                    candidate.path.isEmpty() -> 0
                    input.path == candidate.path -> candidate.path.length + 1
                    input.path.startsWith(candidate.path + "/") -> candidate.path.length
                    else -> 0
                }
            }
            score to SchoolImportMatch(school.name, adapter, destination)
        }
    }
    val bestScore = candidates.maxOfOrNull { it.first }
    if (bestScore != null) {
        return candidates.filter { it.first == bestScore }.map { it.second }
    }

    // 通用教务引擎兜底：即使学校未单独收录（例如江西中医药大学 /jwglxt），也自动匹配对应通用适配器
    val fallbackFolder = when {
        "/jwglxt" in input.path || "jwglxt" in input.host -> "zhengfang_jiaowu"
        "chaoxing" in input.host || "/jsxsd" in input.path -> "chaoxing_jiaowu"
        "qingguo" in input.host || "/jwweb" in input.path -> "qingguo_jiaowu"
        "/urp" in input.path || "urp" in input.host -> "urp_jiaowu"
        else -> null
    }
    val generalSchools = schools.filter { school ->
        school.adapters.any { it.category == AdapterCategory.GENERAL_TOOL }
    }
    val preferred = if (fallbackFolder != null) {
        generalSchools.filter { it.resource_folder.equals(fallbackFolder, ignoreCase = true) }
            .ifEmpty { generalSchools }
    } else {
        generalSchools
    }
    return preferred.flatMap { school ->
        school.adapters.filter { it.category == AdapterCategory.GENERAL_TOOL }.map { adapter ->
            val file = adapter.asset_js_path.ifBlank { "${adapter.adapter_id}.js" }
            val assetPath = "${school.resource_folder}/$file"
            SchoolImportMatch(
                schoolName = "${school.name}（通用适配）",
                adapter = adapter,
                destination = Destination.WebView(initialUrl = input.fullUrl, assetJsPath = assetPath),
            )
        }
    }
}
