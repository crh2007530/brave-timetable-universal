package com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom

import android.annotation.SuppressLint
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.attachUniversalPopupChromeClient
import com.xingheyuzhuan.shiguangschedule.ui.campus.certificateErrorHost
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web.WebCertificateErrorDialog
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val BROWSER_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/**
 * 通用多校空闲教室查询（Android）：
 *   1. 支持切换预置高校或填写本校教务网址
 *   2. 登录后自动识别教务内核（新正方 /jwglxt、树维 /eams、强智 /jsxsd）并动态拉取本校校区/教学楼
 *   3. 对魔改或未知教务系统提供「网页模式 + 记住空教室页 + 一键表格提取」万能兜底
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun FreeRoomScreen(modifier: Modifier) {
    val store = rememberCampusCredentialStore()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var school by remember { mutableStateOf(CampusSchoolProfileStore.load(store)) }
    var showSchoolPicker by remember { mutableStateOf(false) }

    var detectedEngine by remember { mutableStateOf(detectAcademicEngine(school.effectiveEntryUrl, school.engine)) }
    var currentUrl by remember { mutableStateOf(school.effectiveEntryUrl) }
    var showWebView by remember { mutableStateOf(true) }
    var userForcedWebMode by remember { mutableStateOf(false) }
    var metaLoaded by remember { mutableStateOf(false) }
    var querying by remember { mutableStateOf(false) }

    var cards by remember { mutableStateOf<List<FreeRoomCard>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    // 教务动态探测到的元数据
    var zfXnm by remember { mutableStateOf("") }
    var zfXqm by remember { mutableStateOf("") }
    var zfGnmkdm by remember { mutableStateOf("N2155") }
    var zfPageUrl by remember { mutableStateOf("") }
    var campuses by remember { mutableStateOf<List<UniversalFreeRoomApi.OptionItem>>(emptyList()) }
    var buildings by remember { mutableStateOf<List<UniversalFreeRoomApi.OptionItem>>(emptyList()) }
    var roomTypes by remember { mutableStateOf<List<UniversalFreeRoomApi.OptionItem>>(emptyList()) }

    // 查询条件
    var dayOffset by remember { mutableStateOf(0) }
    var weekNumber by remember { mutableStateOf(1) }
    var sectionIndex by remember { mutableStateOf(0) }
    var selectedCampusId by remember { mutableStateOf("") }
    var selectedBuildingId by remember { mutableStateOf("") }
    var selectedTypeId by remember { mutableStateOf("") }
    var quickBuildingFilter by remember { mutableStateOf("") }

    var showCampusPicker by remember { mutableStateOf(false) }
    var showBuildingPicker by remember { mutableStateOf(false) }
    var showTypePicker by remember { mutableStateOf(false) }
    var certificateError by remember { mutableStateOf<String?>(null) }
    var lastQueryAt by remember { mutableStateOf(0L) }

    val today = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    val targetLocalDate = remember(dayOffset, today) { today.plus(dayOffset, DateTimeUnit.DAY) }
    val targetDate = targetLocalDate.toString()
    val targetDow = targetLocalDate.dayOfWeek.isoDayNumber // 1=周一 .. 7=周日
    val activeSection = UniversalFreeRoomApi.SECTION_PRESETS.getOrElse(sectionIndex) {
        UniversalFreeRoomApi.SECTION_PRESETS.first()
    }

    fun runQuery() {
        val wv = webView ?: return
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        if (now - lastQueryAt < 1800) {
            message = "慢一点，避免教务系统拦截频繁查询"
            return
        }
        lastQueryAt = now
        querying = true
        message = null
        quickBuildingFilter = ""

        val script = when (detectedEngine) {
            AcademicEngine.ZFSOFT -> UniversalFreeRoomApi.zfQueryScript(
                xnm = zfXnm,
                xqm = zfXqm,
                gnmkdm = zfGnmkdm,
                week = weekNumber,
                dayOfWeek = targetDow,
                jcdMask = activeSection.zfBitmask,
                campusId = selectedCampusId,
                buildingId = selectedBuildingId,
                typeId = selectedTypeId,
            )

            AcademicEngine.EAMS -> UniversalFreeRoomApi.eamsQueryScript(
                date = targetDate,
                campusId = selectedCampusId,
                buildingId = selectedBuildingId,
                typeId = selectedTypeId,
            )

            AcademicEngine.QZ -> UniversalFreeRoomApi.qzQueryScript(
                week = weekNumber,
                dayOfWeek = targetDow,
                startNode = activeSection.startNode,
                endNode = activeSection.endNode,
                campusId = selectedCampusId,
                buildingId = selectedBuildingId,
            )

            else -> UniversalFreeRoomApi.webExtractTableScript()
        }
        wv.evaluateJavascript(script, null)
    }

    fun parseOptions(arr: JsonArray?): List<UniversalFreeRoomApi.OptionItem> =
        arr?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.content?.trim().orEmpty()
            val name = (obj["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
            if (id.isNotEmpty() && name.isNotEmpty()) UniversalFreeRoomApi.OptionItem(id, name) else null
        }.orEmpty()

    fun switchSchool(next: CampusSchoolProfile) {
        CampusSchoolProfileStore.save(store, next)
        school = next
        detectedEngine = detectAcademicEngine(next.effectiveEntryUrl, next.engine)
        currentUrl = next.effectiveEntryUrl
        metaLoaded = false
        userForcedWebMode = false
        showWebView = true
        cards = emptyList()
        campuses = emptyList()
        buildings = emptyList()
        roomTypes = emptyList()
        selectedCampusId = ""
        selectedBuildingId = ""
        selectedTypeId = ""
        quickBuildingFilter = ""
        zfXnm = ""
        zfXqm = ""
        zfPageUrl = ""
        message = null
        webView?.loadUrl(next.effectiveEntryUrl)
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            // 顶部统一导航栏（右侧留出空间避免与外层弹窗「关闭」冲突）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 64.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("空闲教室", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${school.name} · ${detectedEngine.label}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    modifier = Modifier.heightIn(min = 40.dp),
                    onClick = { showSchoolPicker = true }
                ) { Text("切学校", fontSize = 14.sp) }

                TextButton(
                    modifier = Modifier.heightIn(min = 40.dp),
                    onClick = {
                        if (showWebView) {
                            userForcedWebMode = false
                            showWebView = false
                            if (!metaLoaded && detectedEngine != AcademicEngine.WEB_ONLY) {
                                webView?.evaluateJavascript(UniversalFreeRoomApi.discoverScript(detectedEngine), null)
                            }
                        } else {
                            userForcedWebMode = true
                            showWebView = true
                            val targetPage = zfPageUrl.ifBlank {
                                school.resolvedFreeRoomPageUrl(extractOrigin(currentUrl))
                            }
                            if (targetPage.isNotBlank() && !isAcademicLoginUrl(currentUrl) && currentUrl != targetPage) {
                                webView?.loadUrl(targetPage)
                            }
                        }
                    }
                ) { Text(if (showWebView) "原生界面" else "网页模式", fontSize = 14.sp) }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = if (showWebView) Modifier.fillMaxSize() else Modifier.size(1.dp),
                    factory = { context ->
                        WebView(context).apply {
                            clearSslPreferences()
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.userAgentString = BROWSER_UA
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            runCatching {
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            }
                            runCatching { androidx.webkit.WebViewCompat.setProfile(this, "UniversalAcademic") }
                            attachUniversalPopupChromeClient()

                            addJavascriptInterface(TableBridge { json ->
                                mainHandler.post {
                                    val root = runCatching { Json.parseToJsonElement(json) }
                                        .getOrNull() as? JsonObject ?: return@post
                                    val tag = (root["tag"] as? JsonPrimitive)?.content.orEmpty()
                                    when (tag) {
                                        "meta" -> {
                                            metaLoaded = true
                                            val eng = AcademicEngine.fromId((root["engine"] as? JsonPrimitive)?.content)
                                            if (eng != AcademicEngine.AUTO) detectedEngine = eng
                                            zfXnm = (root["xnm"] as? JsonPrimitive)?.content.orEmpty()
                                            zfXqm = (root["xqm"] as? JsonPrimitive)?.content.orEmpty()
                                            val gn = (root["gnmkdm"] as? JsonPrimitive)?.content.orEmpty()
                                            if (gn.isNotBlank()) zfGnmkdm = gn
                                            zfPageUrl = (root["pageUrl"] as? JsonPrimitive)?.content.orEmpty()
                                            val cw = (root["currentWeek"] as? JsonPrimitive)?.intOrNull
                                            if (cw != null && cw in 1..25) weekNumber = cw

                                            campuses = parseOptions(root["campuses"] as? JsonArray)
                                            buildings = parseOptions(root["buildings"] as? JsonArray)
                                            roomTypes = parseOptions(root["types"] as? JsonArray)

                                            if (!userForcedWebMode) {
                                                showWebView = false
                                                runQuery()
                                            }
                                        }

                                        "meta_fallback" -> {
                                            message = (root["message"] as? JsonPrimitive)?.content
                                                ?: "未自动读取到教务选项，可直接在网页模式查询"
                                            showWebView = true
                                        }

                                        "table" -> {
                                            val rows = (root["rows"] as? JsonArray)?.mapNotNull { r ->
                                                (r as? JsonArray)?.mapNotNull { cell ->
                                                    runCatching { cell.jsonPrimitive.content }.getOrNull()
                                                }
                                            }.orEmpty()
                                            cards = rows.mapNotNull { cells -> FreeRoomCard.from(cells) }
                                            querying = false
                                            showWebView = false
                                            message = if (cards.isEmpty()) "该时段暂无空闲教室（可换楼栋或周次再查）" else null
                                        }

                                        "error" -> {
                                            querying = false
                                            message = (root["message"] as? JsonPrimitive)?.content ?: "查询失败"
                                        }
                                    }
                                }
                            }, "BraveBridge")

                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    val u = url.orEmpty()
                                    currentUrl = u
                                    if (isAcademicLoginUrl(u)) {
                                        showWebView = true
                                        return
                                    }
                                    val eng = detectAcademicEngine(u, school.engine)
                                    detectedEngine = eng
                                    if (eng != AcademicEngine.WEB_ONLY && !metaLoaded && !userForcedWebMode) {
                                        view?.evaluateJavascript(UniversalFreeRoomApi.discoverScript(eng), null)
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    error: android.webkit.WebResourceError?,
                                ) {
                                    if (request?.isForMainFrame != true) return
                                    message = "教务打不开（${error?.errorCode}），请检查是否需要校园网/VPN，或点击「切学校」确认网址"
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: SslError?,
                                ) {
                                    handler?.cancel()
                                    certificateError = certificateErrorHost(view, error?.url)
                                    querying = false
                                }
                            }
                            loadUrl(school.effectiveEntryUrl)
                            webView = this
                        }
                    },
                    onReset = null,
                    onRelease = { view ->
                        if (webView === view) webView = null
                        view.stopLoading()
                        view.destroy()
                    },
                )

                if (!showWebView) {
                    Column(Modifier.fillMaxSize()) {
                        // 日期切换 + 查询
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(0 to "今天", 1 to "明天", 2 to "后天").forEach { (offset, label) ->
                                TextButton(
                                    modifier = Modifier.heightIn(min = 42.dp),
                                    onClick = { dayOffset = offset }
                                ) {
                                    Text(
                                        label,
                                        fontSize = 15.sp,
                                        fontWeight = if (dayOffset == offset) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (dayOffset == offset) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Button(
                                modifier = Modifier.heightIn(min = 42.dp),
                                enabled = !querying,
                                onClick = { runQuery() }
                            ) { Text(if (querying) "查询中…" else "查询", fontSize = 15.sp) }
                        }

                        // 新正方 / 强智 支持教学周 + 节次选择
                        if (detectedEngine == AcademicEngine.ZFSOFT || detectedEngine == AcademicEngine.QZ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TextButton(
                                    onClick = { if (weekNumber > 1) weekNumber-- },
                                    modifier = Modifier.heightIn(min = 38.dp)
                                ) { Text("−", fontSize = 18.sp) }
                                Text(
                                    "第 $weekNumber 周",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                TextButton(
                                    onClick = { if (weekNumber < 25) weekNumber++ },
                                    modifier = Modifier.heightIn(min = 38.dp)
                                ) { Text("＋", fontSize = 18.sp) }

                                LazyRow(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(UniversalFreeRoomApi.SECTION_PRESETS.size) { idx ->
                                        val sec = UniversalFreeRoomApi.SECTION_PRESETS[idx]
                                        val selected = idx == sectionIndex
                                        Surface(
                                            onClick = { sectionIndex = idx },
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh
                                        ) {
                                            Text(
                                                sec.label,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 动态筛选条：校区 / 教学楼 / 类型（全部从本校教务页读取）
                        if (campuses.isNotEmpty() || buildings.isNotEmpty() || roomTypes.isNotEmpty()) {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (campuses.size > 1) {
                                    item {
                                        TextButton(onClick = { showCampusPicker = true }) {
                                            Text(
                                                "校区：" + (campuses.firstOrNull { it.id == selectedCampusId }?.name ?: "全部"),
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                }
                                if (buildings.isNotEmpty()) {
                                    item {
                                        TextButton(onClick = { showBuildingPicker = true }) {
                                            Text(
                                                "楼栋：" + (buildings.firstOrNull { it.id == selectedBuildingId }?.name ?: "全部"),
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                }
                                if (roomTypes.isNotEmpty()) {
                                    item {
                                        TextButton(onClick = { showTypePicker = true }) {
                                            Text(
                                                "类型：" + (roomTypes.firstOrNull { it.id == selectedTypeId }?.name ?: "全部"),
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val summary = buildString {
                            append(targetDate)
                            if (detectedEngine == AcademicEngine.ZFSOFT || detectedEngine == AcademicEngine.QZ) {
                                append(" · 第").append(weekNumber).append("周 · ").append(activeSection.label)
                            } else {
                                append(" · 全天")
                            }
                            if (cards.isNotEmpty()) append(" · 共 ${cards.size} 间")
                        }
                        Text(
                            summary,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )

                        // 错误或提示条（带一键切网页模式兜底）
                        message?.let { msg ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        msg,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        userForcedWebMode = true
                                        showWebView = true
                                        val url = zfPageUrl.ifBlank {
                                            school.resolvedFreeRoomPageUrl(extractOrigin(currentUrl))
                                        }
                                        if (url.isNotBlank()) webView?.loadUrl(url)
                                    }) { Text("网页看", fontSize = 13.sp) }
                                }
                            }
                        }

                        // 按结果中的教学楼快速二次过滤
                        val resultBuildings = remember(cards) {
                            cards.map { it.building }.filter { it.isNotBlank() }.distinct()
                        }
                        if (resultBuildings.size > 1) {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(resultBuildings.size) { i ->
                                    val b = resultBuildings[i]
                                    val active = b == quickBuildingFilter
                                    TextButton(
                                        modifier = Modifier.heightIn(min = 38.dp),
                                        onClick = { quickBuildingFilter = if (active) "" else b }
                                    ) {
                                        Text(
                                            b,
                                            fontSize = 14.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (active) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        val shown = if (quickBuildingFilter.isBlank()) cards
                        else cards.filter { it.building == quickBuildingFilter }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            items(shown.size) { i ->
                                val room = shown[i]
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp)
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(room.name, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                                            val meta = listOfNotNull(
                                                room.building.ifBlank { null },
                                                room.campus.ifBlank { null },
                                                room.device.ifBlank { null },
                                                if (room.capacity.isNotBlank()) "容量 ${room.capacity}" else null
                                            ).joinToString(" · ")
                                            if (meta.isNotBlank()) {
                                                Text(
                                                    meta,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Text("空闲", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // 网页登录 / 万能网页兜底底部操作条
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 8.dp
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                if (isAcademicLoginUrl(currentUrl)) {
                                    "请登录 ${school.name} 教务系统，登录后自动识别空教室接口"
                                } else {
                                    "已登录 · 可直接操作网页，或一键提取当前页教室"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            message?.let { msg ->
                                Text(
                                    msg,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                item {
                                    TextButton(
                                        modifier = Modifier.heightIn(min = 40.dp),
                                        onClick = {
                                            userForcedWebMode = false
                                            val eng = detectAcademicEngine(currentUrl, school.engine)
                                            detectedEngine = eng
                                            if (eng != AcademicEngine.WEB_ONLY) {
                                                webView?.evaluateJavascript(UniversalFreeRoomApi.discoverScript(eng), null)
                                            } else {
                                                webView?.evaluateJavascript(UniversalFreeRoomApi.webExtractTableScript(), null)
                                            }
                                        }
                                    ) { Text("已登录，自动查询", fontSize = 13.sp) }
                                }
                                item {
                                    TextButton(
                                        modifier = Modifier.heightIn(min = 40.dp),
                                        onClick = {
                                            val target = zfPageUrl.ifBlank {
                                                school.resolvedFreeRoomPageUrl(extractOrigin(currentUrl))
                                            }
                                            if (target.isNotBlank()) webView?.loadUrl(target)
                                        }
                                    ) { Text("去空教室页", fontSize = 13.sp) }
                                }
                                item {
                                    TextButton(
                                        modifier = Modifier.heightIn(min = 40.dp),
                                        onClick = {
                                            webView?.evaluateJavascript(UniversalFreeRoomApi.webExtractTableScript(), null)
                                        }
                                    ) { Text("🔍 提取本页教室", fontSize = 13.sp) }
                                }
                                item {
                                    TextButton(
                                        modifier = Modifier.heightIn(min = 40.dp),
                                        onClick = {
                                            if (currentUrl.isNotBlank() && !isAcademicLoginUrl(currentUrl)) {
                                                CampusSchoolProfileStore.saveRememberedFreeRoomUrl(store, currentUrl)
                                                school = school.copy(freeRoomUrl = currentUrl)
                                                message = "已记住当前页面为 ${school.name} 的空教室入口"
                                            } else {
                                                message = "请先登录后进入空教室查询页再点收藏"
                                            }
                                        }
                                    ) { Text("📌 设为本校空教室页", fontSize = 13.sp) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSchoolPicker) {
        SchoolProfilePickerDialog(
            current = school,
            onSelect = { selected ->
                showSchoolPicker = false
                switchSchool(selected)
            },
            onDismiss = { showSchoolPicker = false }
        )
    }

    if (showCampusPicker) {
        OptionPickerDialog(
            title = "选择校区",
            allLabel = "全部校区",
            options = campuses,
            selectedId = selectedCampusId,
            onSelect = { id ->
                selectedCampusId = id
                showCampusPicker = false
                runQuery()
            },
            onDismiss = { showCampusPicker = false }
        )
    }

    if (showBuildingPicker) {
        OptionPickerDialog(
            title = "选择教学楼",
            allLabel = "全部楼栋",
            options = buildings,
            selectedId = selectedBuildingId,
            onSelect = { id ->
                selectedBuildingId = id
                showBuildingPicker = false
                runQuery()
            },
            onDismiss = { showBuildingPicker = false }
        )
    }

    if (showTypePicker) {
        OptionPickerDialog(
            title = "选择教室类型",
            allLabel = "全部类型",
            options = roomTypes,
            selectedId = selectedTypeId,
            onSelect = { id ->
                selectedTypeId = id
                showTypePicker = false
                runQuery()
            },
            onDismiss = { showTypePicker = false }
        )
    }

    WebCertificateErrorDialog(certificateError) { certificateError = null }
}

@Composable
private fun OptionPickerDialog(
    title: String,
    allLabel: String,
    options: List<UniversalFreeRoomApi.OptionItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                item {
                    TextButton(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        onClick = { onSelect("") }
                    ) { Text(allLabel, fontSize = 16.sp, modifier = Modifier.fillMaxWidth()) }
                }
                items(options.size) { idx ->
                    val item = options[idx]
                    TextButton(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        onClick = { onSelect(item.id) }
                    ) {
                        Text(
                            item.name,
                            fontSize = 16.sp,
                            modifier = Modifier.fillMaxWidth(),
                            color = if (item.id == selectedId) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

/** 一间教室。 */
internal data class FreeRoomCard(
    val name: String,
    val building: String,
    val campus: String,
    val device: String,
    val capacity: String,
) {
    companion object {
        /** 标准列：序号 | 名称 | 教学楼 | 校区 | 类型/配置 | 容量 */
        fun from(cells: List<String>): FreeRoomCard? {
            if (cells.size < 2) return null
            val name = cells[1].trim()
            if (name.isEmpty()) return null
            return FreeRoomCard(
                name = name,
                building = cells.getOrNull(2)?.trim().orEmpty(),
                campus = cells.getOrNull(3)?.trim().orEmpty(),
                device = cells.getOrNull(4)?.trim().orEmpty(),
                capacity = cells.getOrNull(5)?.trim().orEmpty(),
            )
        }
    }
}

private class TableBridge(val onData: (String) -> Unit) {
    @JavascriptInterface
    fun post(json: String) {
        onData(json)
    }
}
