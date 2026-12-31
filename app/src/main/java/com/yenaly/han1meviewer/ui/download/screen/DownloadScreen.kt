package com.yenaly.han1meviewer.ui.download.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.entity.download.DownloadGroupEntity
import com.yenaly.han1meviewer.logic.entity.download.HanimeDownloadEntity
import com.yenaly.han1meviewer.logic.entity.download.VideoWithCategories
import com.yenaly.han1meviewer.logic.model.DownloadItemNode
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.ui.component.appbar.HanimeScaffold
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.ui.component.preview.ComponentPreview
import com.yenaly.han1meviewer.ui.download.model.DownloadEvent
import com.yenaly.han1meviewer.ui.download.model.DownloadSort
import com.yenaly.han1meviewer.ui.download.model.DownloadUiState
import com.yenaly.han1meviewer.ui.download.model.downloadSortComparator
import com.yenaly.han1meviewer.util.text.toSimplified
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * 下载页面 Screen 层。
 *
 * 接收数据流和 [DownloadEvent] 回调，管理 Tab、分组展开等 UI 编排状态。
 * 本地 UI 事件（Tab 切换、分组折叠）由 Screen 处理；业务事件透传给 Route。
 * Content 组件仅接收 UiState + Event 回调。
 *
 * @param downloadingFlow 下载中任务流
 * @param downloadedFlow 已下载视频流
 * @param downloadedGroupsFlow 分组列表流
 * @param collapseDownloadedGroup 默认折叠分组
 * @param onBack 返回回调
 * @param onLoadDownloaded 初始加载已下载列表（一次性调用）
 * @param onEvent 业务事件回调（透传给 Route 层处理）
 */
@Composable
fun DownloadScreen(
    downloadingFlow: Flow<List<HanimeDownloadEntity>>,
    downloadedFlow: StateFlow<List<VideoWithCategories>>,
    downloadedGroupsFlow: StateFlow<List<DownloadGroupEntity>>,
    collapseDownloadedGroup: Boolean,
    onBack: () -> Unit,
    onLoadDownloaded: () -> Unit,
    onEvent: (DownloadEvent) -> Unit,
) {
    // 使用 null 区分“尚未收到数据库首帧”和“确实没有下载任务”，
    // 以便在首次进入时准确决定默认 Tab。
    val downloadingItemsState by remember(downloadingFlow) {
        downloadingFlow.map { it as List<HanimeDownloadEntity>? }
    }.collectAsStateWithLifecycle(initialValue = null)
    val downloadingItems = downloadingItemsState.orEmpty()
    val downloadedItems by downloadedFlow.collectAsStateWithLifecycle()
    val downloadedGroups by downloadedGroupsFlow.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(pageCount = { 2 })
    var defaultPageApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(downloadingItemsState) {
        val items = downloadingItemsState ?: return@LaunchedEffect
        if (!defaultPageApplied) {
            defaultPageApplied = true
            // 没有正在下载的任务时，默认展示“已下载”。
            val targetPage = if (items.isEmpty()) 1 else 0
            if (pagerState.currentPage != targetPage) {
                pagerState.scrollToPage(targetPage)
            }
        }
    }
    var downloadedGroupExpandedState by rememberSaveable(stateSaver = intBooleanMapSaver()) {
        mutableStateOf(emptyMap())
    }
    val downloadedGroupedState = rememberLazyGridState()
    val downloadedFlatState = rememberLazyGridState()
    val appSettings by AppDataStore.settings.state.collectAsStateWithLifecycle()
    val showGroupedDownloads = appSettings.download.downloadedViewGrouped
    val showDownloadGrid = appSettings.download.downloadedViewGrid
    val downloadAuthors = rememberDownloadedMetadata(downloadedItems)
        .mapNotNull { (id, metadata) -> metadata.author?.let { id to it } }
        .toMap()
    val scope = rememberCoroutineScope()
    var createGroupDialogVisible by remember { mutableStateOf(false) }
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedVideoIds by remember { mutableStateOf(setOf<Int>()) }
    var pendingBatchMove by remember { mutableStateOf(false) }
    var pendingBatchMoveConfirm by remember { mutableStateOf<Pair<List<VideoWithCategories>, Int>?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(DownloadSort.DATE_DESC) }
    var searchBarVisible by rememberSaveable { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val displayGroups = downloadedGroups.toDisplayGroups()

    val filteredDownloadedItems =
        remember(downloadedItems, searchQuery, sort, downloadAuthors) {
            val filtered = if (searchQuery.isBlank()) {
                downloadedItems
            } else {
                val normalizedQuery = searchQuery.toSimplified()
                downloadedItems.filter {
                    it.video.title.toSimplified().contains(normalizedQuery, ignoreCase = true) ||
                        it.video.videoCode.contains(searchQuery, ignoreCase = true) ||
                        downloadAuthors[it.video.id]?.toSimplified()
                            ?.contains(normalizedQuery, ignoreCase = true) == true
                }
            }
            filtered.sortedWith(downloadSortComparator(sort, downloadAuthors))
        }

    val displayGrouped = showGroupedDownloads && searchQuery.isBlank()
    val downloadedNodes = remember(
        filteredDownloadedItems, displayGroups, collapseDownloadedGroup,
        downloadedGroupExpandedState, displayGrouped,
    ) {
        if (displayGrouped) {
            val groupNames = displayGroups.associate { it.id to it.name }
            filteredDownloadedItems.toNodeList(groupNames, collapseDownloadedGroup).map { header ->
                header.copy(
                    isExpanded = downloadedGroupExpandedState[header.groupId] ?: header.isExpanded,
                )
            }.toFlatNodeList()
        } else {
            filteredDownloadedItems.map { DownloadItemNode(it, it.video.groupId) }
        }
    }
    val visibleVideoIds = remember(downloadedNodes) {
        downloadedNodes.filterIsInstance<DownloadItemNode>().map { it.data.video.id }.toSet()
    }
    LaunchedEffect(visibleVideoIds) {
        selectedVideoIds = selectedVideoIds.intersect(visibleVideoIds)
    }

    val uiState = DownloadUiState(
        downloadingItems = downloadingItems,
        downloadedNodes = downloadedNodes,
        displayGroups = displayGroups,
        currentPage = pagerState.currentPage,
        showCreateGroupDialog = createGroupDialogVisible,
        multiSelectMode = multiSelectMode,
        selectedVideoIds = selectedVideoIds,
    )

    val handleEvent: (DownloadEvent) -> Unit = { event ->
        when (event) {
            // 本地 UI 事件：Screen 自行处理
            is DownloadEvent.OnToggleGroup -> {
                val expanded = downloadedGroupExpandedState[event.groupId] ?: !collapseDownloadedGroup
                downloadedGroupExpandedState = downloadedGroupExpandedState + (event.groupId to !expanded)
            }
            is DownloadEvent.OnCreateGroupDialogChange -> createGroupDialogVisible = event.visible
            is DownloadEvent.OnPageChange -> {
                scope.launch { pagerState.animateScrollToPage(event.page) }
            }
            // 多选事件：Screen 自行处理
            is DownloadEvent.OnToggleMultiSelect -> {
                multiSelectMode = !multiSelectMode
                if (multiSelectMode) {
                    sortMenuExpanded = false
                } else {
                    selectedVideoIds = emptySet()
                }
            }
            is DownloadEvent.OnToggleVideoSelection -> {
                selectedVideoIds = if (event.videoId in selectedVideoIds) {
                    selectedVideoIds - event.videoId
                } else {
                    selectedVideoIds + event.videoId
                }
            }
            is DownloadEvent.OnSelectAllCurrentGroup -> {
                val groupVideos = downloadedNodes.filterIsInstance<DownloadItemNode>()
                    .filter { it.parentKey == event.groupId }
                selectedVideoIds = if (event.select) {
                    selectedVideoIds + groupVideos.map { it.data.video.id }.toSet()
                } else {
                    selectedVideoIds - groupVideos.map { it.data.video.id }.toSet()
                }
            }
            is DownloadEvent.OnBatchMoveRequest -> { pendingBatchMove = true }
            // 业务事件：透传给 Route
            else -> onEvent(event)
        }
    }

    LaunchedEffect(Unit) {
        onLoadDownloaded()
    }

    HanimeScaffold(
        title = stringResource(R.string.download),
        onBack = onBack,
        actions = {
            if (uiState.currentPage == 0) {
                FilledIconButton(
                    onClick = { handleEvent(DownloadEvent.OnResumeAll(uiState.downloadingItems)) },
                    enabled = uiState.downloadingItems.isNotEmpty()
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_play_arrow_24),
                        contentDescription = stringResource(R.string.start_all),
                    )
                }
                FilledIconButton(
                    onClick = { handleEvent(DownloadEvent.OnPauseAll(uiState.downloadingItems)) },
                    enabled = uiState.downloadingItems.isNotEmpty()
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_pause_24),
                        contentDescription = stringResource(R.string.pause_all),
                    )
                }
            } else {
                FilledIconButton(
                    onClick = { searchBarVisible = !searchBarVisible },
                    enabled = !uiState.multiSelectMode,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_search_24),
                        contentDescription = stringResource(R.string.search),
                    )
                }
                Box {
                    FilledIconButton(
                        onClick = { sortMenuExpanded = true },
                        enabled = !uiState.multiSelectMode,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.download_view_options),
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded && !uiState.multiSelectMode,
                        onDismissRequest = { sortMenuExpanded = false },
                    ) {
                        DownloadViewOption(R.string.download_view_grouped, showGroupedDownloads) {
                            setDownloadedViewGrouped(true)
                            sortMenuExpanded = false
                        }
                        DownloadViewOption(R.string.download_view_all, !showGroupedDownloads) {
                            setDownloadedViewGrouped(false)
                            sortMenuExpanded = false
                        }
                        HorizontalDivider()
                        DownloadViewOption(R.string.download_view_list, !showDownloadGrid) {
                            setDownloadedViewGrid(false)
                            sortMenuExpanded = false
                        }
                        DownloadViewOption(R.string.download_view_grid, showDownloadGrid) {
                            setDownloadedViewGrid(true)
                            sortMenuExpanded = false
                        }
                        HorizontalDivider()
                        DownloadSort.entries.forEach { option ->
                            DownloadViewOption(option.labelRes, sort == option) {
                                sort = option
                                sortMenuExpanded = false
                            }
                        }
                    }
                }
                AnimatedContent(
                    targetState = uiState.multiSelectMode,
                    transitionSpec = {
                        (fadeIn(tween(180)) +
                                scaleIn(
                                    initialScale = 0.9f,
                                    animationSpec = tween(180),
                                )) togetherWith
                                (fadeOut(tween(100)) +
                                        scaleOut(
                                            targetScale = 0.9f,
                                            animationSpec = tween(100),
                                        ))
                    },
                    label = "download_multi_select_toggle",
                ) { selecting ->
                    FilledIconButton(
                        onClick = { handleEvent(DownloadEvent.OnToggleMultiSelect) }
                    ) {
                        Icon(
                            painter = painterResource(
                                if (selecting) R.drawable.ic_baseline_close_24
                                else R.drawable.baseline_format_list_bulleted_24
                            ),
                            contentDescription = stringResource(
                                if (selecting) R.string.close else R.string.edit
                            ),
                        )
                    }
                }
                FilledIconButton(
                    onClick = { handleEvent(DownloadEvent.OnCreateGroupDialogChange(true)) },
                    enabled = !uiState.multiSelectMode,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.baseline_add_24),
                        contentDescription = stringResource(R.string.create_new_group),
                    )
                }
                FilledIconButton(
                    onClick = { handleEvent(DownloadEvent.OnImportDownloaded) },
                    enabled = !uiState.multiSelectMode,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_download_24),
                        contentDescription = stringResource(R.string.read_download_dir_title),
                    )
                }
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            PrimaryTabRow(selectedTabIndex = uiState.currentPage) {
                Tab(
                    selected = uiState.currentPage == 0,
                    onClick = { handleEvent(DownloadEvent.OnPageChange(0)) },
                    text = { Text(stringResource(R.string.downloading)) },
                )
                Tab(
                    selected = uiState.currentPage == 1,
                    onClick = { handleEvent(DownloadEvent.OnPageChange(1)) },
                    text = { Text(stringResource(R.string.downloaded)) },
                )
            }

            AnimatedVisibility(visible = searchBarVisible && uiState.currentPage == 1) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text(stringResource(R.string.search_downloaded_hint)) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_baseline_search_24),
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Filled.Clear,
                                    contentDescription = stringResource(R.string.close),
                                )
                            }
                        }
                    },
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                when (page) {
                    0 -> DownloadingScreen(
                        uiState = uiState,
                        onEvent = handleEvent,
                    )

                    else -> DownloadedScreen(
                        uiState = uiState,
                        gridState = if (displayGrouped) downloadedGroupedState else downloadedFlatState,
                        gridLayout = showDownloadGrid,
                        authors = downloadAuthors,
                        onEvent = handleEvent,
                    )
                }
            }
        }
    }

    if (pendingBatchMove) {
        val selectedVideos = downloadedNodes
            .filterIsInstance<DownloadItemNode>()
            .filter { it.data.video.id in selectedVideoIds }
            .map { it.data }
        if (selectedVideos.isNotEmpty()) {
            MoveGroupDialog(
                video = selectedVideos.first(),
                groups = displayGroups,
                onDismiss = { pendingBatchMove = false },
                onConfirm = { _, groupId ->
                    pendingBatchMoveConfirm = Pair(selectedVideos, groupId)
                    pendingBatchMove = false
                },
            )
        } else {
            pendingBatchMove = false
        }
    }

    pendingBatchMoveConfirm?.let { [videos, groupId] ->
        val groupName = displayGroups.find { it.id == groupId }?.name ?: "ID:$groupId"
        ConfirmDialog(
            visible = true,
            title = stringResource(R.string.move_group),
            message = pluralStringResource(R.plurals.confirm_move_videos, videos.size, videos.size, groupName),
            confirmText = stringResource(R.string.confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = {
                handleEvent(DownloadEvent.OnBatchMoveGroup(videos, groupId))
                pendingBatchMoveConfirm = null
                multiSelectMode = false
                selectedVideoIds = emptySet()
            },
            onDismiss = { pendingBatchMoveConfirm = null },
        )
    }
}

private fun setDownloadedViewGrouped(grouped: Boolean) {
    AppDataStore.settings.set { settings ->
        settings.copy(download = settings.download.copy(downloadedViewGrouped = grouped))
    }
}

private fun setDownloadedViewGrid(grid: Boolean) {
    AppDataStore.settings.set { settings ->
        settings.copy(download = settings.download.copy(downloadedViewGrid = grid))
    }
}

@Composable
private fun DownloadViewOption(labelRes: Int, selected: Boolean, onClick: () -> Unit) {
    DownloadViewOption(stringResource(labelRes), selected, onClick)
}

@Composable
private fun DownloadViewOption(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        trailingIcon = if (selected) {{ Icon(Icons.Filled.Check, contentDescription = null) }} else null,
        modifier = Modifier.semantics { this.selected = selected },
    )
}

@Preview(showBackground = true)
@Composable
private fun DownloadScreenPreview() {
    ComponentPreview {
        DownloadScreen(
            downloadingFlow = flowOf(emptyList()),
            downloadedFlow = MutableStateFlow(emptyList()),
            downloadedGroupsFlow = MutableStateFlow(emptyList()),
            collapseDownloadedGroup = false,
            onBack = {},
            onLoadDownloaded = {},
            onEvent = {},
        )
    }
}

private fun intBooleanMapSaver(): Saver<Map<Int, Boolean>, ArrayList<String>> {
    return Saver(
        save = { state -> ArrayList(state.map { (key, value) -> "$key=$value" }) },
        restore = { saved ->
            saved.mapNotNull { item ->
                val separatorIndex = item.lastIndexOf('=')
                if (separatorIndex <= 0) return@mapNotNull null
                val key = item.substring(0, separatorIndex).toIntOrNull()
                    ?: return@mapNotNull null
                val value = item.substring(separatorIndex + 1).toBooleanStrictOrNull()
                    ?: return@mapNotNull null
                key to value
            }.toMap()
        },
    )
}
