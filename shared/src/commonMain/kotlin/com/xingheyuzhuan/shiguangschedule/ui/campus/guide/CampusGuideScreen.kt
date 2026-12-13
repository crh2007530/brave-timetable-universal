package com.xingheyuzhuan.shiguangschedule.ui.campus.guide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.CampusGuideApi
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideCategory
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideDirectory
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideProfile
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideReview
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideShop
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideSort
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.filteredShops
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.promotedShops
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.BuildSchoolConfig
import com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list.SchoolImportUrl
import com.xingheyuzhuan.shiguangschedule.ui.theme.InsCard
import com.xingheyuzhuan.shiguangschedule.ui.theme.InsPillChip
import com.xingheyuzhuan.shiguangschedule.ui.theme.InsSectionHeader
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val GUIDE_TITLE = "西工吃喝玩乐"

internal class GuideSession(val key: String, val profile: GuideProfile)

@Composable
internal fun CampusGuideEntry() {
    var open by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<GuideSession?>(null) }
    val colors = MaterialTheme.colorScheme
    InsCard(
        onClick = { open = true },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = GUIDE_TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    text = "校内食堂 · 周边好店 · 团购比价与专属福利",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            InsPillChip(
                text = "逛逛 →",
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            )
        }
    }
    if (open) CampusGuideDialog(session, onSessionChanged = { session = it }, onDismiss = { open = false })
}

@Composable
private fun CampusGuideDialog(
    session: GuideSession?,
    onSessionChanged: (GuideSession?) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val client = remember {
        HttpClient(OkHttp) {
            followRedirects = false
            install(HttpTimeout) { requestTimeoutMillis = 10_000 }
        }
    }
    DisposableEffect(client) { onDispose { client.close() } }
    val api = remember(client) {
        val raw = BuildSchoolConfig.CAMPUS_GUIDE_URL
        val configured = SchoolImportUrl.parse(raw)?.takeIf { url ->
            '?' !in raw && '#' !in raw && (
                url.fullUrl.startsWith("https://") ||
                    (url.fullUrl.startsWith("http://") && url.host in setOf("127.0.0.1", "10.0.2.2"))
                )
        }
        configured?.let { CampusGuideApi(client, it.fullUrl) }
    }
    var directory by remember { mutableStateOf<GuideDirectory?>(null) }
    var directoryError by remember { mutableStateOf(false) }
    var directoryAttempt by remember { mutableIntStateOf(0) }
    var category by remember { mutableStateOf<GuideCategory?>(null) }
    var area by remember { mutableStateOf<String?>(null) }
    var gate by remember { mutableStateOf<String?>(null) }
    var maxWalk by remember { mutableStateOf<Int?>(null) }
    var maxPrice by remember { mutableStateOf<Int?>(null) }
    var sort by remember { mutableStateOf(GuideSort.DEFAULT) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<GuideShop?>(null) }
    var accountOpen by remember { mutableStateOf(false) }
    var coopOpen by remember { mutableStateOf(false) }
    var submitOpen by remember { mutableStateOf(false) }
    val impressedIds = remember { mutableSetOf<String>() }

    LaunchedEffect(api, directoryAttempt) {
        if (api != null) {
            directoryError = false
            try {
                directory = api.directory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                directoryError = true
            }
        }
    }

    val currentDirectory = directory
    val shop = selected
    val colors = MaterialTheme.colorScheme
    val closeOrBack = { if (selected != null) selected = null else onDismiss() }

    Dialog(
        onDismissRequest = closeOrBack,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 22.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        if (shop == null) {
                            Text(
                                text = "CAMPUS GUIDE",
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 1.1.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                            )
                        }
                        Text(
                            shop?.name ?: currentDirectory?.name ?: GUIDE_TITLE,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurface,
                        )
                    }
                    if (shop == null && api != null) {
                        TextButton(onClick = { submitOpen = true }) { Text("投稿好店") }
                    }
                    if (shop == null && (currentDirectory?.reviewsEnabled == true || session != null)) {
                        TextButton(onClick = { accountOpen = true }) { Text("评价账号") }
                    }
                    TextButton(onClick = closeOrBack) { Text(if (shop != null) "返回" else "关闭") }
                }
                when {
                    shop != null && api != null && currentDirectory != null -> ShopDetails(
                        api = api,
                        shop = shop,
                        directory = currentDirectory,
                        session = session,
                        onAccount = { accountOpen = true },
                        onChanged = { directoryAttempt++ },
                    )
                    api == null -> InsCard {
                        Text("本校店铺目录尚未发布。", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "部署好目录服务并在 school.json 配置 campusGuideUrl 后，同学即可直接逛周边好店。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    directoryError && currentDirectory == null ->
                        TextButton(onClick = { directoryAttempt++ }) { Text("店铺加载失败，点此重试") }
                    currentDirectory == null -> Text("正在加载店铺…", Modifier.padding(vertical = 12.dp))
                    currentDirectory.shops.isEmpty() -> Text("暂无已收录店铺。", Modifier.padding(vertical = 12.dp))
                    else -> {
                        val areas = currentDirectory.shops.map { it.area }.distinct().sorted()
                        val gates = currentDirectory.shops.map { it.walkFrom }.filter { it.isNotBlank() }.distinct().sorted()
                        val natural = currentDirectory.filteredShops(category, area, query, gate, maxWalk, maxPrice, sort)
                        val promoted = currentDirectory.promotedShops(category, area, query, gate, maxWalk, maxPrice)

                        // 无隐私轻量化曝光计数（单次会话每家店仅记一次）
                        LaunchedEffect(promoted, natural) {
                            (promoted + natural.take(12)).forEach { item ->
                                if (impressedIds.add(item.id)) {
                                    api?.recordEvent(item, "impression")
                                }
                            }
                        }

                        val openShop: (GuideShop) -> Unit = { item ->
                            selected = item
                            scope.launch { api?.recordEvent(item, "detail") }
                        }

                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it.take(80) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            placeholder = { Text("搜店名、分类、校门或福利…") },
                            singleLine = true,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            InsPillChip(
                                text = "全部分类",
                                selected = category == null,
                                onClick = { category = null },
                            )
                            GuideCategory.entries.forEach { entry ->
                                InsPillChip(
                                    text = entry.label,
                                    selected = category == entry,
                                    onClick = { category = entry },
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            GuideFilter("全部区域", area, areas, { it }) { area = it }
                            if (gates.isNotEmpty()) GuideFilter("全部校门", gate, gates, { it }) { gate = it }
                            GuideFilter("步行不限", maxWalk, listOf(5, 10, 15, 30), { "${it}分钟内" }) { maxWalk = it }
                            GuideFilter("人均不限", maxPrice, listOf(20, 50, 100), { "人均 ¥$it 内" }) { maxPrice = it }
                            GuideFilter(
                                "默认排序",
                                sort.takeIf { it != GuideSort.DEFAULT },
                                GuideSort.entries.filter { it != GuideSort.DEFAULT },
                                { it.label },
                            ) { sort = it ?: GuideSort.DEFAULT }
                        }
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                        ) {
                            if (directoryError) item {
                                TextButton(onClick = { directoryAttempt++ }) { Text("刷新失败，点击重试") }
                            }
                            if (promoted.isNotEmpty() && api != null) {
                                item {
                                    InsSectionHeader(
                                        title = if (category != null) "分类精选 · 商家推广" else "周边精选 · 商家推广",
                                    )
                                }
                                items(promoted, key = { "promoted-${it.id}" }) { item ->
                                    ShopCard(
                                        api = api,
                                        shop = item,
                                        showPromotion = true,
                                        onClick = { openShop(item) },
                                    )
                                }
                                item {
                                    Spacer(Modifier.height(2.dp))
                                    InsSectionHeader(title = "全部好店")
                                }
                            }
                            if (natural.isEmpty()) {
                                item {
                                    InsCard {
                                        Text("没有符合条件的店铺，试试换个筛选条件。", color = colors.onSurfaceVariant)
                                    }
                                }
                            } else if (api != null) {
                                items(natural, key = { it.id }) { item ->
                                    ShopCard(
                                        api = api,
                                        shop = item,
                                        showPromotion = false,
                                        onClick = { openShop(item) },
                                    )
                                }
                            }
                            // 底部商家招商 / 免费收录入口
                            item {
                                Spacer(Modifier.height(4.dp))
                                InsCard(
                                    containerColor = colors.surfaceContainerLow,
                                    onClick = { coopOpen = true },
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                "附近商家合作 / 免费收录",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.onSurface,
                                            )
                                            Text(
                                                "支持免费入驻、课表专属福利与推广展位合作",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            "联系 →",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (accountOpen && api != null) {
                GuideAccountDialog(
                    api = api,
                    session = session,
                    onDismiss = { accountOpen = false },
                    onSessionChanged = {
                        onSessionChanged(it)
                        directoryAttempt++
                    },
                )
            }
            if (coopOpen && currentDirectory != null) {
                MerchantCoopDialog(
                    contact = currentDirectory.merchantContact,
                    onDismiss = { coopOpen = false },
                )
            }
            if (submitOpen && api != null) {
                SubmitShopDialog(
                    api = api,
                    onDismiss = { submitOpen = false },
                )
            }
        }
    }
}

@Composable
private fun SubmitShopDialog(api: CampusGuideApi, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(GuideCategory.CANTEEN) }
    var area by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var avg by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("投稿食堂窗口 / 周边好店", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (done) {
                    Text(
                        "已收到你的投稿！审核通过后会立即上架，到时候大家就能在下面评价好不好吃啦。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        "支持投稿校内食堂档口或校门口好店，审核后全校同学可见并点评。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            GuideCategory.CANTEEN,
                            GuideCategory.FOOD,
                            GuideCategory.DRINKS,
                            GuideCategory.BILLIARDS,
                            GuideCategory.CHESS_CARDS,
                            GuideCategory.BEADS,
                            GuideCategory.HAIR,
                            GuideCategory.NAILS,
                            GuideCategory.OTHER,
                        ).forEach { cat ->
                            InsPillChip(
                                text = cat.label,
                                selected = category == cat,
                                onClick = { category = cat },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        label = { Text("店名 / 食堂窗口名 *") },
                        placeholder = { Text("如 一食堂二楼麻辣香锅") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = area,
                        onValueChange = { area = it.take(24) },
                        label = { Text("位置 / 食堂楼层 *") },
                        placeholder = { Text("如 未央一食堂二楼 / 东门") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = avg,
                        onValueChange = { avg = it.take(8) },
                        label = { Text("人均价格（元，选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(200) },
                        label = { Text("推荐菜 / 避雷理由（选填）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            if (done) {
                TextButton(onClick = onDismiss) { Text("好的") }
            } else {
                TextButton(
                    enabled = !busy && name.isNotBlank() && area.isNotBlank(),
                    onClick = {
                        busy = true
                        message = null
                        scope.launch {
                            try {
                                api.submitShop(
                                    name = name.trim(),
                                    category = category.id,
                                    area = area.trim(),
                                    address = address.trim(),
                                    averageYuan = avg.trim(),
                                    recommendNote = note.trim(),
                                )
                                done = true
                            } catch (_: Exception) {
                                message = "提交失败，请检查输入（不要包含手机号）或稍后再试。"
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text(if (busy) "提交中…" else "提交审核") }
            }
        },
        dismissButton = {
            if (!done) TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun MerchantCoopDialog(contact: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("商家合作与免费收录", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "面向校门口周边餐饮、奶茶、台球、棋牌、理发、美甲、拼豆、网吧等商家：",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "· 基础店铺信息免费收录\n· 可定制「出示课表立减」专属福利卡\n· 提供分类置顶 / 首页精选展位与月度曝光导航战报",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (contact.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = contact,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                        )
                    }
                    if (copied) {
                        Text("已复制联系方式", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    Text(
                        "请在服务端运营后台「合作配置」中填写你的微信号或联系方式。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        },
        confirmButton = {
            if (contact.isNotBlank()) {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(contact))
                    copied = true
                }) { Text("复制联系方式") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun <T> GuideFilter(
    defaultLabel: String,
    selection: T?,
    options: List<T>,
    label: (T) -> String,
    onSelected: (T?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        TextButton(onClick = { expanded = true }) {
            Text(
                selection?.let(label) ?: defaultLabel,
                fontSize = 12.5.sp,
                fontWeight = if (selection != null) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(defaultLabel) }, onClick = {
                onSelected(null)
                expanded = false
            })
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                    onSelected(option)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun ShopCard(
    api: CampusGuideApi,
    shop: GuideShop,
    showPromotion: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val thumbUrl = shop.coverUrl.ifBlank { shop.photos.firstOrNull().orEmpty() }
    InsCard(
        onClick = onClick,
        containerColor = if (showPromotion) colors.surface else colors.surface,
        contentPadding = PaddingValues(13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (thumbUrl.isNotBlank()) {
                GuidePhotoImage(
                    api = api,
                    url = thumbUrl,
                    shape = RoundedCornerShape(16.dp),
                    fallbackLabel = shop.categoryLabel,
                    modifier = Modifier.size(82.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = shop.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (showPromotion) {
                        Box(
                            modifier = Modifier
                                .background(colors.primaryContainer, CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "推广",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimaryContainer,
                            )
                        }
                    }
                }
                Text(
                    text = shop.overview(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (shop.perk.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = "课表福利 · ${shop.perk}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (!showPromotion) {
                    Text(
                        text = "${shop.reviewCount} 条评价" +
                            (shop.deals.takeIf { it.isNotEmpty() }?.let { " · ${it.size} 项团购比价" }.orEmpty()),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.outline,
                    )
                    shop.latestReview?.let {
                        Text(
                            listOf(it.nickname, it.summary()).filter(String::isNotBlank).joinToString(" · "),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

internal fun GuideShop.overview(): String = listOfNotNull(
    categoryLabel,
    area,
    walkMinutes?.let { "$walkFrom 步行 $it 分钟" },
    averageYuan.takeIf(String::isNotBlank)?.let { "人均 ¥$it" },
).joinToString(" · ")

internal fun GuideReview.summary(): String =
    if (paidYuan.isBlank()) text else "实付 ¥$paidYuan · $text"
