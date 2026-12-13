package com.xingheyuzhuan.shiguangschedule.ui.campus.guide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.CampusGuideApi
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GUIDE_ACCESS_CODE
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GUIDE_PRICE
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideApiException
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideDeal
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideDirectory
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideReview
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideReviewPage
import com.xingheyuzhuan.shiguangschedule.data.campus.guide.GuideShop
import com.xingheyuzhuan.shiguangschedule.ui.theme.InsCard
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

@Composable
internal fun ShopDetails(
    api: CampusGuideApi,
    shop: GuideShop,
    directory: GuideDirectory,
    session: GuideSession?,
    onAccount: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var page by remember(shop.id) { mutableStateOf<GuideReviewPage?>(null) }
    var own by remember(shop.id, session) { mutableStateOf<GuideReview?>(null) }
    var ownLoaded by remember(shop.id, session) { mutableStateOf(false) }
    var ownError by remember(shop.id, session) { mutableStateOf<String?>(null) }
    var listError by remember(shop.id) { mutableStateOf(false) }
    var loadingMore by remember(shop.id) { mutableStateOf(false) }
    var refresh by remember(shop.id) { mutableIntStateOf(0) }
    var notice by remember(shop.id) { mutableStateOf("") }
    var editorOpen by remember(shop.id) { mutableStateOf(false) }
    var deleteOpen by remember(shop.id) { mutableStateOf(false) }
    var correctionOpen by remember(shop.id) { mutableStateOf(false) }
    var reported by remember(shop.id) { mutableStateOf<GuideReview?>(null) }

    LaunchedEffect(api, shop.id, refresh) {
        listError = false
        try {
            page = api.reviews(shop)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            listError = true
        }
    }
    LaunchedEffect(api, shop.id, session, refresh) {
        if (session != null) {
            ownError = null
            ownLoaded = false
            try {
                own = api.myReview(shop, session.key)
                ownLoaded = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ownError = guideError(error)
            }
        }
    }

    var perkPassOpen by remember(shop.id) { mutableStateOf(false) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 10.dp),
    ) {
        if (shop.allImages.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    shop.allImages.forEach { imageUrl ->
                        GuidePhotoImage(
                            api = api,
                            url = imageUrl,
                            shape = RoundedCornerShape(20.dp),
                            fallbackLabel = shop.categoryLabel,
                            modifier = Modifier.width(240.dp).height(152.dp),
                        )
                    }
                }
            }
        }
        item {
            InsCard {
                Text(shop.overview(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (shop.address.isNotBlank()) Text(shop.address, style = MaterialTheme.typography.bodyMedium)
                Text(
                    shop.hours.takeIf(String::isNotBlank)?.let { "营业时间 $it" } ?: "营业时间待补充",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (shop.address.isNotBlank()) {
                        TextButton(onClick = {
                            scope.launch { api.recordEvent(shop, "map") }
                            val url = URLBuilder("https://uri.amap.com").apply {
                                appendPathSegments("search")
                                parameters.append("keyword", "${shop.name} ${shop.address}")
                                parameters.append("src", "BraveTimetable")
                                parameters.append("callnative", "1")
                            }.buildString()
                            runCatching { uriHandler.openUri(url) }.onFailure { notice = "无法打开地图应用。" }
                        }) { Text("高德导航") }
                    }
                    if (directory.reportsEnabled) {
                        TextButton(onClick = { correctionOpen = true }) { Text("信息有误") }
                    }
                }
            }
        }
        if (shop.perk.isNotBlank()) {
            item {
                InsCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "课表专属到店福利",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = shop.perk,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Button(
                            onClick = {
                                perkPassOpen = true
                                scope.launch { api.recordEvent(shop, "perk") }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text("亮屏出示", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
        if (shop.deals.isNotEmpty()) {
            item { Text("团购对照", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(shop.deals) { deal ->
                DealCard(deal, onOpen = { url ->
                    scope.launch { api.recordEvent(shop, "deal") }
                    runCatching { uriHandler.openUri(url) }.onFailure { notice = "无法打开团购渠道。" }
                })
            }
        }
        item {
            if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("学生评价", style = MaterialTheme.typography.titleMedium)
        }
        if (session == null && directory.reviewsEnabled) {
            item { TextButton(onClick = onAccount) { Text("核验账号后写评价") } }
        }
        if (session != null) {
            item {
                val personalReview = own
                val failure = ownError
                when {
                    failure != null -> {
                        Text(failure, color = MaterialTheme.colorScheme.error)
                        Row {
                            TextButton(onClick = { refresh++ }) { Text("重试") }
                            TextButton(onClick = onAccount) { Text("评价账号") }
                        }
                    }
                    !ownLoaded -> Text("正在加载你的评价…")
                    personalReview != null -> Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            val status = when (personalReview.status) {
                                "pending" -> "待审核"
                                "public" -> "已公开"
                                "rejected" -> "未通过审核"
                                else -> "状态未知"
                            }
                            Text("我的评价 · $status", style = MaterialTheme.typography.titleSmall)
                            Text(personalReview.summary())
                            Row {
                                if (directory.reviewsEnabled) {
                                    TextButton(onClick = { editorOpen = true }) { Text("编辑") }
                                }
                                TextButton(onClick = { deleteOpen = true }) { Text("删除") }
                            }
                        }
                    }
                    directory.reviewsEnabled -> TextButton(onClick = { editorOpen = true }) { Text("写评价") }
                }
            }
        }
        val public = page
        when {
            listError -> item { TextButton(onClick = { refresh++ }) { Text("评价加载失败，点此重试") } }
            public == null -> item { Text("正在加载评价…") }
            public.reviews.isEmpty() -> item { Text("暂无公开评价。") }
            else -> {
                val visible = public.reviews.filter { it.id.isBlank() || it.id != own?.id }
                items(visible, key = { it.id }) { review ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            listOf(review.nickname, review.postedOn).filter(String::isNotBlank).joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(review.summary())
                        if (directory.reportsEnabled && review.id.isNotBlank()) {
                            TextButton(onClick = { reported = review }) { Text("举报") }
                        }
                        HorizontalDivider(Modifier.padding(top = 4.dp))
                    }
                }
                public.nextCursor?.let { cursor ->
                    item {
                        TextButton(enabled = !loadingMore, onClick = {
                            loadingMore = true
                            scope.launch {
                                try {
                                    val next = api.reviews(shop, cursor)
                                    if (page === public) {
                                        page = next.copy(reviews = (public.reviews + next.reviews).distinctBy { it.id })
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    notice = guideError(error)
                                } finally {
                                    loadingMore = false
                                }
                            }
                        }) { Text(if (loadingMore) "加载中…" else "加载更多评价") }
                    }
                }
            }
        }
    }

    val reviewChanged: () -> Unit = {
        refresh++
        onChanged()
    }
    if (session != null && editorOpen) {
        ReviewEditor(
            previous = own,
            onDismiss = { editorOpen = false },
            onSave = { text, price -> api.publish(shop, session.key, text, price) },
            onSaved = {
                editorOpen = false
                notice = "评价已提交，审核通过后公开。"
                reviewChanged()
            },
        )
    }
    if (session != null && deleteOpen) {
        GuideActionDialog(
            title = "删除我的评价",
            action = "删除",
            onDismiss = { deleteOpen = false },
            submit = { api.deleteReview(shop, session.key) },
            onSuccess = {
                deleteOpen = false
                notice = "评价已删除。"
                reviewChanged()
            },
        ) { Text("删除后，店铺页将移除你的评价。") }
    }
    if (correctionOpen) {
        ReportEditor(
            review = false,
            onDismiss = { correctionOpen = false },
            onSubmit = { _, details -> api.correct(shop, details) },
            onSent = {
                correctionOpen = false
                notice = "店铺纠错已收到。"
            },
        )
    }
    if (perkPassOpen) {
        PerkVerifyPassDialog(shop = shop, onDismiss = { perkPassOpen = false })
    }
    reported?.let { review ->
        ReportEditor(
            review = true,
            onDismiss = { reported = null },
            onSubmit = { reason, details -> api.report(review, reason, details) },
            onSent = {
                reported = null
                notice = "举报已收到。"
            },
        )
    }
}

@Composable
private fun PerkVerifyPassDialog(shop: GuideShop, onDismiss: () -> Unit) {
    val zone = remember { TimeZone.of("Asia/Shanghai") }
    val liveClock by produceState("", zone) {
        while (true) {
            val now = Clock.System.now().toLocalDateTime(zone)
            val h = now.hour.toString().padStart(2, '0')
            val m = now.minute.toString().padStart(2, '0')
            val s = now.second.toString().padStart(2, '0')
            value = "${now.date}  $h:$m:$s"
            delay(1000L)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Brave 课表到店核验卡", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(shop.name, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = shop.perk,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Box(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surface, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "动态核验时间：$liveClock",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Text(
                    "请向店员直接出示此动态界面即可享课表专属福利（时间实时跳动防截图）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )
}

@Composable
private fun DealCard(deal: GuideDeal, onOpen: (String) -> Unit) {
    val today = Clock.System.now().toLocalDateTime(TimeZone.of("Asia/Shanghai")).date
    val cheapest = deal.lowestComparablePrice(today)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(deal.title, style = MaterialTheme.typography.titleSmall)
            Text(deal.terms, style = MaterialTheme.typography.bodySmall)
            deal.offers.forEach { offer ->
                val link = offer.link()
                val amount = offer.validPrice(today)
                if (link != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(offer.platformName, style = MaterialTheme.typography.labelLarge)
                            Text(when {
                                amount == null && offer.priceYuan.isNotBlank() -> "报价已过期，打开平台查看"
                                amount == null -> "打开平台查看价格"
                                amount == cheapest -> "¥${offer.priceYuan} · 已核对渠道中较低"
                                else -> "¥${offer.priceYuan}"
                            })
                            if (amount != null) {
                                Text("${offer.checkedOn} 核对 · 至 ${offer.validUntil}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        TextButton(onClick = { onOpen(link) }) { Text("查看") }
                    }
                }
            }
            Text("成交价以对应平台结算页为准。", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ReviewEditor(
    previous: GuideReview?,
    onDismiss: () -> Unit,
    onSave: suspend (String, String) -> Unit,
    onSaved: () -> Unit,
) {
    var text by remember { mutableStateOf(previous?.text.orEmpty()) }
    var price by remember { mutableStateOf(previous?.paidYuan.orEmpty()) }
    val validPrice = price.isBlank() || GUIDE_PRICE.matches(price.trim())
    GuideActionDialog(
        title = if (previous == null) "写评价" else "编辑评价",
        action = "提交审核",
        valid = text.isNotBlank() && validPrice,
        onDismiss = onDismiss,
        submit = { onSave(text.trim(), price.trim()) },
        onSuccess = onSaved,
    ) {
        Text("评价通过后与昵称一起公开。请勿填写手机号、学号或其他个人信息。")
        if (previous?.status == "public") Text("修改后，原评价将暂时下架，等待重新审核。")
        OutlinedTextField(text, { text = it.take(400) }, label = { Text("分享实际体验") }, minLines = 2)
        OutlinedTextField(
            price, { price = it.take(8) }, label = { Text("实付金额（选填）") },
            singleLine = true, isError = !validPrice,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
}

@Composable
private fun ReportEditor(
    review: Boolean,
    onDismiss: () -> Unit,
    onSubmit: suspend (String, String) -> Unit,
    onSent: () -> Unit,
) {
    val reasons = listOf("隐私泄露", "虚假评价", "辱骂骚扰", "广告或其他")
    var reason by remember { mutableStateOf(reasons.first()) }
    var details by remember { mutableStateOf("") }
    GuideActionDialog(
        title = if (review) "举报评价" else "纠正店铺信息",
        action = "提交",
        valid = review || details.isNotBlank(),
        onDismiss = onDismiss,
        submit = { onSubmit(reason, details.trim()) },
        onSuccess = onSent,
    ) {
        if (review) reasons.forEach { candidate ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = reason == candidate, onClick = { reason = candidate })
                Text(candidate)
            }
        }
        OutlinedTextField(
            details, { details = it.take(240) },
            label = { Text(if (review) "补充说明（选填）" else "哪条店铺信息有误？") },
            minLines = 2,
        )
        Text("仅运营人员可见，请勿附带个人联系方式。", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun GuideAccountDialog(
    api: CampusGuideApi,
    session: GuideSession?,
    onDismiss: () -> Unit,
    onSessionChanged: (GuideSession?) -> Unit,
) {
    var input by remember(session) {
        mutableStateOf(session?.profile?.let { it.pendingNickname.ifBlank { it.nickname } }.orEmpty())
    }
    var delete by remember(session) { mutableStateOf(false) }
    GuideActionDialog(
        title = when {
            delete -> "注销评价账号"
            session == null -> "登录评价账号"
            else -> "评价账号"
        },
        action = when {
            delete -> "确认注销"
            session == null -> "登录"
            else -> "保存昵称"
        },
        valid = delete || if (session == null) GUIDE_ACCESS_CODE.matches(input.trim()) else input.trim().length in 2..12,
        onDismiss = { if (delete) delete = false else onDismiss() },
        submit = {
            val newSession = when {
                delete && session != null -> {
                    api.deleteAccount(session.key)
                    null
                }
                session == null -> {
                    val key = input.trim()
                    GuideSession(key, api.profile(key))
                }
                else -> GuideSession(session.key, api.updateNickname(session.key, input.trim()))
            }
            onSessionChanged(newSession)
        },
        onSuccess = onDismiss,
    ) {
        when {
            delete -> Text("注销会删除此账号及其所有评价。账号访问码也将失效。")
            session == null -> {
                Text("输入完成身份核验后由运营方发放的访问码。")
                OutlinedTextField(
                    input, { input = it.take(64) }, label = { Text("评价访问码") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                )
            }
            else -> {
                OutlinedTextField(
                    input, { input = it.take(12) }, label = { Text("公开昵称") }, singleLine = true,
                )
                    Text("新昵称经审核后，会显示在你的公开评价中。", style = MaterialTheme.typography.bodySmall)
                if (session.profile.pendingNickname.isNotBlank()) {
                    Text("新昵称待审核，目前公开显示 ${session.profile.nickname}。")
                }
                Row {
                    TextButton(onClick = { onSessionChanged(null); onDismiss() }) { Text("退出") }
                    TextButton(onClick = { delete = true }) { Text("注销账号") }
                }
            }
        }
    }
}

@Composable
private fun GuideActionDialog(
    title: String,
    action: String,
    valid: Boolean = true,
    onDismiss: () -> Unit,
    submit: suspend () -> Unit,
    onSuccess: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember(title) { mutableStateOf(false) }
    var error by remember(title) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = valid && !busy, onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        submit()
                        onSuccess()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        error = guideError(failure)
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "正在处理…" else action) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") } },
    )
}

private fun guideError(error: Exception): String = when ((error as? GuideApiException)?.code) {
    400 -> "输入有误，请检查长度、金额格式，并去掉联系方式。"
    401 -> "访问码无效或已失效，请重新登录评价账号。"
    403 -> "评价暂未开放。"
    404 -> "这条内容已不存在，请刷新。"
    429 -> "提交次数过多，请稍后再试。"
    else -> "操作失败，请稍后重试。"
}
