package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xingheyuzhuan.shiguangschedule.Destination
import com.xingheyuzhuan.shiguangschedule.data.campus.device.rememberCampusCredentialStore
import com.xingheyuzhuan.shiguangschedule.data.di.TargetPlatform
import com.xingheyuzhuan.shiguangschedule.data.di.isPlatformSupported
import com.xingheyuzhuan.shiguangschedule.data.model.SchoolHistoryModel
import com.xingheyuzhuan.shiguangschedule.ui.campus.deadline.DeadlineWebScrapeDialog
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.CampusSchoolProfileStore
import com.xingheyuzhuan.shiguangschedule.ui.campus.freeroom.PresetSchools
import com.xingheyuzhuan.shiguangschedule.ui.components.AlphabetIndexerList
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.viewmodel.koinViewModel
import school_index.AdapterCategory
import school_index.School
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_back
import shiguangschedule.shared.generated.resources.a11y_clear_search
import shiguangschedule.shared.generated.resources.a11y_delete
import shiguangschedule.shared.generated.resources.a11y_school_icon
import shiguangschedule.shared.generated.resources.a11y_search
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.category_bachelor_associate
import shiguangschedule.shared.generated.resources.category_general_tool
import shiguangschedule.shared.generated.resources.category_other
import shiguangschedule.shared.generated.resources.category_postgraduate
import shiguangschedule.shared.generated.resources.close_24px
import shiguangschedule.shared.generated.resources.label_recent_visit
import shiguangschedule.shared.generated.resources.school_24px
import shiguangschedule.shared.generated.resources.search_24px
import shiguangschedule.shared.generated.resources.search_hint_school
import shiguangschedule.shared.generated.resources.text_no_adapter_for_category
import shiguangschedule.shared.generated.resources.text_no_school_found
import shiguangschedule.shared.generated.resources.title_select_school
import shiguangschedule.shared.generated.resources.title_update_repo_screen
import shiguangschedule.shared.generated.resources.update_24px
import shiguangschedule.shared.generated.resources.action_cancel
import shiguangschedule.shared.generated.resources.school_import_by_url
import shiguangschedule.shared.generated.resources.school_import_url_hint
import shiguangschedule.shared.generated.resources.school_import_find_adapter
import shiguangschedule.shared.generated.resources.school_import_invalid_url
import shiguangschedule.shared.generated.resources.school_import_no_match
import shiguangschedule.shared.generated.resources.school_import_choose_match

/**
 * 学校选择主界面，包含搜索栏、分类 Tab 页签与学校索引列表。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchoolSelectionListScreen(
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
    viewModel: SchoolSelectionViewModel = koinViewModel()
) {
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val filteredSchools by viewModel.filteredSchools.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val schoolHistory by viewModel.schoolHistory.collectAsState()

    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var expanded by rememberSaveable { mutableStateOf(false) }
    val textFieldState = rememberTextFieldState(initialText = searchQuery)
    var showUrlImport by rememberSaveable { mutableStateOf(false) }
    var webImportUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var showPasteImport by rememberSaveable { mutableStateOf(false) }
    var importDiagnostic by remember { mutableStateOf<WebImportDiagnostic?>(null) }
    var lastScrapeUrl by remember { mutableStateOf("") }
    var lastScrapeErrorCode by remember { mutableStateOf<Int?>(null) }
    var lastScrapeDesktopMode by remember { mutableStateOf(false) }
    var diagnosticCopied by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<UniversalCoursePreview?>(null) }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val campusStore = rememberCampusCredentialStore()
    val schoolRevision = CampusSchoolProfileStore.revision.intValue
    val school = remember(schoolRevision) { CampusSchoolProfileStore.load(campusStore) }
    val supportsWebImport = isPlatformSupported(TargetPlatform.ANDROID)

    if (showUrlImport) {
        SchoolImportUrlDialog(
            initialUrl = school.jwxtUrl.takeUnless { school == PresetSchools.JXUTCM }.orEmpty(),
            findMatches = viewModel::findSchoolImports,
            onDismiss = { showUrlImport = false },
            onOpenWeb = if (supportsWebImport) {
                { entered ->
                    CampusSchoolProfileStore.save(campusStore, entered.asCampusProfile(school))
                    showUrlImport = false
                    webImportUrl = entered.fullUrl
                }
            } else null,
            onSelected = { entered, match ->
                val name = match.schoolName.takeUnless { match.adapter.category == AdapterCategory.GENERAL_TOOL }
                CampusSchoolProfileStore.save(campusStore, entered.asCampusProfile(school, name))
                showUrlImport = false
                onNavigate(match.destination)
            }
        )
    }
    webImportUrl?.let { url ->
        DeadlineWebScrapeDialog(
            url = url,
            onDismiss = { webImportUrl = null },
            extractionScript = UniversalCourseImport.webScript,
            instruction = "登录本校教务并打开课表页（网格/明细都支持），再点抓取本页。",
            onScrapeContext = { pageUrl, errorCode, desktopMode ->
                lastScrapeUrl = pageUrl
                lastScrapeErrorCode = errorCode
                lastScrapeDesktopMode = desktopMode
            },
            onScraped = { result ->
                val (parsed, diagnostic) = UniversalCourseImport.diagnoseWebImport(
                    result = result,
                    pageUrl = lastScrapeUrl.ifBlank { url },
                    pageErrorCode = lastScrapeErrorCode,
                    desktopMode = lastScrapeDesktopMode,
                )
                if (parsed.courses.isEmpty()) {
                    diagnosticCopied = false
                    importDiagnostic = diagnostic
                } else {
                    preview = parsed
                }
            },
        )
    }
    importDiagnostic?.let { diag ->
        AlertDialog(
            onDismissRequest = { importDiagnostic = null },
            title = { Text("导入未完成：${diag.stage.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(diag.stage.guidance, style = MaterialTheme.typography.bodyMedium)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "诊断摘要（仅含域名、失败步骤和错误码，不含账号隐私）：",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                diag.toSafeSummary(),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(diag.toSafeSummary()))
                            diagnosticCopied = true
                        }
                    ) {
                        Text(if (diagnosticCopied) "已复制诊断摘要" else "复制诊断摘要")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    importDiagnostic = null
                    webImportUrl = lastScrapeUrl.ifBlank { school.jwxtUrl }
                }) { Text("返回教务网页") }
            },
            dismissButton = {
                TextButton(onClick = {
                    importDiagnostic = null
                    showPasteImport = true
                }) { Text("粘贴表格 / JSON") }
            },
        )
    }
    if (showPasteImport) {
        PasteCourseTableDialog(
            onDismiss = { showPasteImport = false },
            onPreview = {
                showPasteImport = false
                preview = it
            },
        )
    }
    preview?.let {
        UniversalCoursePreviewDialog(
            preview = it,
            initialName = if (school == PresetSchools.JXUTCM) "导入的课表" else "${school.name}课表",
            onDismiss = { preview = null },
            onImported = {
                preview = null
                onBack()
            },
        )
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text }.collect { text ->
            viewModel.updateSearchQuery(text.toString())
        }
    }

    val titleText = stringResource(Res.string.title_select_school)
    val placeholderText = stringResource(Res.string.search_hint_school)

    Scaffold(
        modifier = Modifier.semantics { isTraversalGroup = true },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchBar(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                        .semantics { traversalIndex = 0f },
                    inputField = {
                        SearchBarDefaults.InputField(
                            query = textFieldState.text.toString(),
                            onQueryChange = { newText ->
                                textFieldState.clearText()
                                textFieldState.edit { append(newText) }
                            },
                            onSearch = { expanded = false },
                            expanded = expanded,
                            onExpandedChange = { expanded = it },
                            placeholder = {
                                Text(if (expanded) placeholderText else titleText)
                            },
                            leadingIcon = {
                                IconButton(onClick = {
                                    if (expanded) {
                                        expanded = false
                                        textFieldState.clearText()
                                    } else {
                                        onBack()
                                    }
                                }) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.arrow_back_24px),
                                        contentDescription = stringResource(Res.string.a11y_back)
                                    )
                                }
                            },
                            trailingIcon = {
                                if (!expanded) {
                                    IconButton(onClick = { expanded = true }) {
                                        Icon(
                                            imageVector = vectorResource(Res.drawable.search_24px),
                                            contentDescription = stringResource(Res.string.a11y_search)
                                        )
                                    }
                                } else if (textFieldState.text.isNotEmpty()) {
                                    IconButton(onClick = { textFieldState.clearText() }) {
                                        Icon(
                                            imageVector = vectorResource(Res.drawable.close_24px),
                                            contentDescription = stringResource(Res.string.a11y_clear_search)
                                        )
                                    }
                                }
                            }
                        )
                    },
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                ) {
                    if (filteredSchools.isEmpty() && textFieldState.text.isNotBlank()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(Res.string.text_no_school_found),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(filteredSchools) { school ->
                                SchoolItem(school = school) { selectedSchool ->
                                    viewModel.saveLastSchool(selectedSchool)
                                    onNavigate(
                                        Destination.AdapterSelection(
                                            schoolId = selectedSchool.id,
                                            schoolName = selectedSchool.name,
                                            categoryNumber = selectedCategory.value,
                                            resourceFolder = selectedSchool.resource_folder
                                        )
                                    )
                                    expanded = false
                                    textFieldState.clearText()
                                }
                            }
                        }
                    }
                }

                if (!expanded) {
                    IconButton(
                        onClick = { onNavigate(Destination.UpdateRepo) },
                        modifier = Modifier.padding(start = 4.dp)
                    ) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.update_24px),
                            contentDescription = stringResource(Res.string.title_update_repo_screen)
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        if (!expanded) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                CategoryTabs(
                    selectedCategory = selectedCategory,
                    onCategorySelected = { category ->
                        viewModel.updateSelectedCategory(category)
                        coroutineScope.launch { lazyListState.scrollToItem(0) }
                    },
                    displayCategories = viewModel.displayCategories
                )

                Row(Modifier.padding(horizontal = 12.dp)) {
                    TextButton(onClick = { showUrlImport = true }) {
                        Text(stringResource(Res.string.school_import_by_url))
                    }
                    TextButton(onClick = { showPasteImport = true }) { Text("表格 / JSON 导入") }
                }

                SchoolContent(
                    isLoading = isLoading,
                    filteredSchools = filteredSchools,
                    lazyListState = lazyListState,
                    selectedCategory = selectedCategory,
                    schoolHistory = schoolHistory,
                    onClearHistory = { viewModel.clearHistory(it) },
                    onSchoolSelected = { school, category ->
                        viewModel.saveLastSchool(school)
                        onNavigate(
                            Destination.AdapterSelection(
                                schoolId = school.id,
                                schoolName = school.name,
                                categoryNumber = category.value,
                                resourceFolder = school.resource_folder
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SchoolImportUrlDialog(
    initialUrl: String,
    findMatches: suspend (SchoolImportUrl) -> List<SchoolImportMatch>,
    onDismiss: () -> Unit,
    onOpenWeb: ((SchoolImportUrl) -> Unit)?,
    onSelected: (SchoolImportUrl, SchoolImportMatch) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf(initialUrl) }
    var matches by remember { mutableStateOf<List<SchoolImportMatch>?>(null) }
    var invalid by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var searchFailed by remember { mutableStateOf(false) }
    fun validate(): SchoolImportUrl? = SchoolImportUrl.parse(input).also { invalid = it == null }
    fun search() {
        val entered = validate() ?: return
        searching = true
        searchFailed = false
        scope.launch {
            try {
                val results = findMatches(entered)
                matches = if (onOpenWeb == null) results else results.filter {
                    it.adapter.category != AdapterCategory.GENERAL_TOOL
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                searchFailed = true
                matches = null
            } finally {
                searching = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.school_import_by_url)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        matches = null
                        invalid = false
                        searchFailed = false
                    },
                    enabled = !searching,
                    label = { Text(stringResource(Res.string.school_import_url_hint)) },
                    singleLine = true,
                    isError = invalid,
                    modifier = Modifier.fillMaxWidth()
                )
                if (invalid) Text(stringResource(Res.string.school_import_invalid_url))
                if (onOpenWeb != null) {
                    Text("填学校官方教务入口。打开后可手动登录并导入课表明细，考试与校园服务会沿用这个学校。")
                    TextButton(enabled = input.isNotBlank() && !searching, onClick = ::search) {
                        Text(stringResource(Res.string.school_import_find_adapter))
                    }
                }
                if (searchFailed) Text("学校列表暂不可用，请直接打开教务网页或稍后重试。")
                matches?.let { results ->
                    Text(
                        if (results.isEmpty() && onOpenWeb != null) {
                            "没有找到本校专用适配，可以直接打开网页。"
                        } else stringResource(
                            if (results.isEmpty()) Res.string.school_import_no_match
                            else Res.string.school_import_choose_match
                        )
                    )
                    if (results.isNotEmpty()) {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 210.dp)) {
                            items(results) { result ->
                                val adapterName = result.adapter.adapter_name
                                TextButton(onClick = { validate()?.let { onSelected(it, result) } }) {
                                    Text(if (adapterName.isBlank()) result.schoolName else "${result.schoolName} · $adapterName")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = input.isNotBlank() && !searching, onClick = {
                if (onOpenWeb != null) validate()?.let(onOpenWeb) else search()
            }) {
                Text(if (onOpenWeb != null) "打开网页" else stringResource(Res.string.school_import_find_adapter))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        }
    )
}

/**
 * 展示学校列表面板（含加载指示器、空状态提示与最近访问历史）。
 */
@Composable
private fun SchoolContent(
    isLoading: Boolean,
    filteredSchools: List<School>,
    lazyListState: LazyListState,
    selectedCategory: AdapterCategory,
    schoolHistory: SchoolHistoryModel,
    onClearHistory: (AdapterCategory) -> Unit,
    onSchoolSelected: (School, AdapterCategory) -> Unit
) {
    val recentRecord = when (selectedCategory) {
        AdapterCategory.BACHELOR_AND_ASSOCIATE -> schoolHistory.bachelor
        AdapterCategory.POSTGRADUATE -> schoolHistory.postgraduate
        AdapterCategory.GENERAL_TOOL -> schoolHistory.general
        else -> null
    }

    when {
        isLoading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        filteredSchools.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(Res.string.text_no_adapter_for_category),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }
        else -> {
            AlphabetIndexerList(
                data = filteredSchools,
                getInitial = { it.initial },
                lazyListState = lazyListState,
                headerContent = {
                    if (recentRecord != null && !recentRecord.isEmpty) {
                        Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                            Text(
                                text = stringResource(Res.string.label_recent_visit),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp)
                            )
                            Box(modifier = Modifier.fillMaxWidth()) {
                                SchoolItem(
                                    school = recentRecord.toSchool(),
                                    onClick = { onSchoolSelected(it, selectedCategory) }
                                )
                                IconButton(
                                    onClick = { onClearHistory(selectedCategory) },
                                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.close_24px),
                                        contentDescription = stringResource(Res.string.a11y_delete),
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(top = 12.dp, start = 8.dp, end = 8.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            ) { school ->
                Box(modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)) {
                    SchoolItem(
                        school = school,
                        onClick = { onSchoolSelected(it, selectedCategory) }
                    )
                }
            }
        }
    }
}

/**
 * 类型分类切换 Tab 页签。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryTabs(
    selectedCategory: AdapterCategory,
    onCategorySelected: (AdapterCategory) -> Unit,
    displayCategories: List<AdapterCategory>
) {
    @Composable
    fun getDisplayName(category: AdapterCategory): String {
        return when (category) {
            AdapterCategory.BACHELOR_AND_ASSOCIATE -> stringResource(Res.string.category_bachelor_associate)
            AdapterCategory.POSTGRADUATE -> stringResource(Res.string.category_postgraduate)
            AdapterCategory.GENERAL_TOOL -> stringResource(Res.string.category_general_tool)
            else -> stringResource(Res.string.category_other)
        }
    }

    val selectedIndex = displayCategories.indexOf(selectedCategory).coerceAtLeast(0)

    PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        modifier = Modifier.fillMaxWidth(),
        indicator = {
            TabRowDefaults.PrimaryIndicator(
                modifier = Modifier.tabIndicatorOffset(selectedIndex),
                width = 24.dp,
            )
        }
    ) {
        displayCategories.forEachIndexed { index, category ->
            Tab(
                selected = index == selectedIndex,
                onClick = { onCategorySelected(category) },
                text = {
                    Text(
                        text = getDisplayName(category),
                        fontWeight = if (index == selectedIndex) FontWeight.Bold else FontWeight.Normal
                    )
                }
            )
        }
    }
}

/**
 * 单个学校卡片项。
 */
@Composable
fun SchoolItem(school: School, onClick: (School) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable { onClick(school) },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.school_24px),
                contentDescription = stringResource(Res.string.a11y_school_icon),
                modifier = Modifier
                    .size(24.dp)
                    .padding(end = 8.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = school.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
