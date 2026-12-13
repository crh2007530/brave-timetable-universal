package com.xingheyuzhuan.shiguangschedule.ui.campus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xingheyuzhuan.shiguangschedule.ui.campus.device.UniversalCampusHome
import com.xingheyuzhuan.shiguangschedule.ui.components.LocalScaffoldPadding
import com.xingheyuzhuan.shiguangschedule.ui.grades.GradesScreen
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import shiguangschedule.shared.generated.resources.*

private data class CampusService(
    val title: StringResource,
    val detail: StringResource,
    val packages: List<String> = emptyList(),
    val webUrl: String? = null,
)

private val studyServices = listOf(
    CampusService(
        Res.string.campus_chaoxing, Res.string.campus_chaoxing_detail,
        listOf("com.chaoxing.mobile"), "https://app.chaoxing.com"
    ),
    CampusService(
        Res.string.campus_ucampus, Res.string.campus_ucampus_detail,
        listOf("cn.unipus.cloud", "cn.unipus.ucampus.student"), "https://uai.unipus.cn/official/download"
    ),
    CampusService(
        Res.string.campus_zhidao, Res.string.campus_zhidao_detail,
        listOf("com.able.wisdomtree"), "https://app.mi.com/details?id=com.able.wisdomtree"
    ),
    CampusService(
        Res.string.campus_pointhouse, Res.string.campus_pointhouse_detail,
        listOf("com.pointhouse.chiguan"), "https://www.pointhouse.cn/"
    ),
    CampusService(
        Res.string.campus_fif, Res.string.campus_fif_detail,
        listOf("com.fifedu.fifiplat"), "https://www.fifedu.com/iplat/html/index.html"
    )
)

@Composable
internal expect fun rememberCampusAppLauncher(): (List<String>) -> Boolean

@Composable
internal fun CampusLifeScreen(onOpenDeadlines: () -> Unit) {
    val bottomPadding = LocalScaffoldPadding.current.calculateBottomPadding()
    val launchApp = rememberCampusAppLauncher()
    val uriHandler = LocalUriHandler.current
    var showGrades by remember { mutableStateOf(false) }
    var showExpenseChat by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val openService: (CampusService, String) -> Unit = { service, unavailable ->
        val opened = launchApp(service.packages) || service.webUrl?.let { url ->
            runCatching { uriHandler.openUri(url) }.isSuccess
        } == true
        if (!opened) scope.launch { snackbar.showSnackbar(unavailable) }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(Res.string.campus_title)) }) },
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomPadding)) }
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(insets),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding + 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UniversalCampusHome()
                    }
                }
            }

            // 记账本：聊天式记账（说一句就记，奶龙回话）
            item {
                Box(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    com.xingheyuzhuan.shiguangschedule.ui.campus.expense.ExpenseEntryCard(
                        onOpen = { showExpenseChat = true }
                    )
                }
            }

            item {
                CampusSectionTitle(Res.string.campus_study)
                CampusServiceRow(
                    CampusService(Res.string.campus_deadlines, Res.string.campus_deadlines_description)
                ) { onOpenDeadlines() }
            }
            item {
                Surface(
                    onClick = { showGrades = true },
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    ListItem(
                        headlineContent = { Text("成绩") },
                        supportingContent = { Text("加权均分、GPA、逐门成绩") },
                        trailingContent = {
                            Icon(vectorResource(Res.drawable.arrow_forward_24px), contentDescription = null)
                        },
                        colors = ListItemDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )
                }
            }
            items(studyServices) { service ->
                CampusServiceRow(service) { openService(service, it) }
            }
        }

        if (showGrades) {
            Dialog(
                onDismissRequest = { showGrades = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(Modifier.fillMaxWidth(0.96f).padding(vertical = 24.dp)) {
                    GradesScreen()
                }
            }
        }
    }

    if (showExpenseChat) {
        com.xingheyuzhuan.shiguangschedule.ui.campus.expense.ExpenseChatScreen(
            onClose = { showExpenseChat = false }
        )
    }
}

@Composable
private fun CampusSectionTitle(title: StringResource) {
    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(top = 8.dp)) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        HorizontalDivider()
    }
}

@Composable
private fun CampusServiceRow(service: CampusService, onOpen: (String) -> Unit) {
    val title = stringResource(service.title)
    val unavailable = stringResource(Res.string.campus_open_failed)
    Surface(
        onClick = { onOpen(unavailable) },
        modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(stringResource(service.detail)) },
            trailingContent = {
                Icon(vectorResource(Res.drawable.arrow_forward_24px), contentDescription = null)
            },
            colors = ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        )
    }
}
