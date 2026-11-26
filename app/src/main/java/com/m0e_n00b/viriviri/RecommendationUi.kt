package com.m0e_n00b.viriviri

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.m0e_n00b.spatialworkbench.compose.LocalTransparentWorkbenchPage
import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.draw.clip
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchMediaBadge
import com.m0e_n00b.spatialworkbench.compose.WorkbenchMediaCard
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPage
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSecondaryText

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.Button
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Refresh
import androidx.media3.common.Player
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.ContentAccessBadge
import com.m0e_n00b.spatialworkbench.compose.MediaThumbnailFrame
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.compose.composeColor
import com.m0e_n00b.spatialworkbench.core.CinemaColorRole
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import com.m0e_n00b.spatialworkbench.core.ContentAccess
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class TextureViewScale(val x: Float, val y: Float)

internal fun calculateTextureViewScale(
    containerWidth: Int,
    containerHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    pixelWidthHeightRatio: Float = 1f,
): TextureViewScale {
  if (
      containerWidth <= 0 ||
          containerHeight <= 0 ||
          videoWidth <= 0 ||
          videoHeight <= 0 ||
          !pixelWidthHeightRatio.isFinite() ||
          pixelWidthHeightRatio <= 0f
  ) {
    return TextureViewScale(0f, 0f)
  }
  val containerAspectRatio = containerWidth.toFloat() / containerHeight
  val videoAspectRatio = videoWidth.toFloat() * pixelWidthHeightRatio / videoHeight
  return if (videoAspectRatio > containerAspectRatio) {
    TextureViewScale(1f, containerAspectRatio / videoAspectRatio)
  } else {
    TextureViewScale(videoAspectRatio / containerAspectRatio, 1f)
  }
}

@Composable
fun RecommendationContent(
    state: ViriViriUiState,
    appState: ViriViriAppState,
    showPlayer: Boolean,
    palette: CinemaPalette = LocalWorkbenchTheme.current.palette,
    showViewerContent: Boolean = true,
    onVideoSelected: (() -> Unit)? = null,
    onDismissWorkbench: (() -> Unit)? = null,
    pancakeViewer: (@Composable () -> Unit)? = null,
    profileActions: (@Composable () -> Unit)? = null,
    onOpenHistory: (() -> Unit)? = null,
    listActions: (@Composable () -> Unit)? = null,
) {
  Box(modifier = Modifier.fillMaxSize()) {
    // Native 2D renders comments in its detail rail.
    val commentsHere = state.engagementOpen && showViewerContent && pancakeViewer == null
    // Retain the 2D decoder output while account or profile UI covers it.
    val immersive = onDismissWorkbench != null
    val covered = state.accountOpen || state.profileOpen || state.guestProfileOpen || state.settingsOpen
    val savedBrowse = rememberSaveableStateHolder()
    if (!(immersive && covered) &&
        ((!state.accountOpen && !commentsHere) || (showPlayer && showViewerContent && state.destination == ViriViriDestination.VIEWER))) {
      savedBrowse.SaveableStateProvider("browse") {
        when (state.destination) {
          ViriViriDestination.RECOMMENDATIONS ->
              CenterContentWorkspace(
                  state = state,
                  appState = appState,
                  palette = palette,
                  onVideoSelected = onVideoSelected,
                  onDismissWorkbench = onDismissWorkbench,
                  listActions = listActions,
              )
          ViriViriDestination.VIEWER -> {
            if (showViewerContent) {
              if (showPlayer && pancakeViewer != null) pancakeViewer() else Viewer(state, appState)
            } else {
              CenterContentWorkspace(
                  state = state,
                  appState = appState,
                  palette = palette,
                  onVideoSelected = onVideoSelected,
                  onDismissWorkbench = onDismissWorkbench,
              )
            }
          }
        }
      }
    }
    if (commentsHere) {
      EngagementScreen(appState, palette)
    }
    if (state.guestProfileOpen && !state.settingsOpen && !state.accountOpen) {
      GuestProfileScreen(appState, onOpenHistory)
    }
    if (state.profileOpen && !state.settingsOpen && !state.accountOpen) {
      Box(Modifier.fillMaxSize().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}) {
        UserProfileScreen(appState, palette, onVideoSelected, profileActions, onOpenHistory)
      }
    }
    if (state.settingsOpen && !state.accountOpen) {
      Box(Modifier.fillMaxSize().clickable(indication = null,
          interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}) {
        PlaybackSettingsScreen(appState, state)
      }
    }
    if (state.accountOpen) {
      Box(Modifier.fillMaxSize().clickable { }) {
        AccountScreen(appState, palette, appState::backFromAccountWorkspace, profileActions, onOpenHistory)
      }
    }
  }
}

@Composable
fun RecommendationPanel(
    // Required, not defaulted: see ImmersiveCenterContentPanel.
    appState: ViriViriAppState,
    palette: CinemaPalette = LocalWorkbenchTheme.current.palette,
    showViewerContent: Boolean = true,
    onVideoSelected: (() -> Unit)? = null,
    onDismissWorkbench: (() -> Unit)? = null,
    onOpenHistory: (() -> Unit)? = null,
) {
  val state by appState.state.collectAsState()
  // UX: Browse and Detail share one semantic palette while occupying the same angled panel.
  Box(modifier = Modifier.fillMaxSize()) {
    RecommendationContent(
        state = state,
        appState = appState,
        showPlayer = false,
        palette = palette,
        showViewerContent = showViewerContent,
        onVideoSelected = onVideoSelected,
        onDismissWorkbench = onDismissWorkbench,
        onOpenHistory = onOpenHistory,
    )
  }
}

@Composable
private fun CenterContentWorkspace(
    state: ViriViriUiState,
    appState: ViriViriAppState,
    palette: CinemaPalette,
    onVideoSelected: (() -> Unit)?,
    onDismissWorkbench: (() -> Unit)?,
    listActions: (@Composable () -> Unit)? = null,
) {
  val savedScrollPosition =
      if (state.isShowingSearchResults) state.searchScrollPosition else state.recommendationScrollPosition
  val listState =
      rememberLazyListState(
          initialFirstVisibleItemIndex = savedScrollPosition.firstVisibleItemIndex,
          initialFirstVisibleItemScrollOffset = savedScrollPosition.firstVisibleItemScrollOffset,
      )
  val gridState =
      rememberLazyGridState(
          initialFirstVisibleItemIndex = savedScrollPosition.firstVisibleItemIndex,
          initialFirstVisibleItemScrollOffset = savedScrollPosition.firstVisibleItemScrollOffset,
      )
  val thumbnailStates by appState.thumbnailStates.collectAsState()
  val route = state.searchWorkspace.route
  var isGridView by rememberSaveable { mutableStateOf(true) }
  var recommendationFilter by rememberSaveable { mutableStateOf(VideoListFilterState()) }
  val filterState = if (state.isShowingSearchResults) state.searchOptions else recommendationFilter
  val searchCategory = state.searchWorkspace.category
  val showCategoryTabs = route == SearchWorkspaceRoute.SEARCH_RESULTS && appState.supportsSearchCategories
  var moreFiltersExpanded by rememberSaveable(searchCategory) { mutableStateOf(false) }
  val coroutineScope = rememberCoroutineScope()
  fun applyFilter(next: VideoListFilterState) {
    if (state.isShowingSearchResults) appState.submitSearch(next) else recommendationFilter = next
  }

  val tokens = LocalWorkbenchTheme.current
  val panelStyle = tokens.panelFor(palette)
  val selectRecommendation: (Recommendation) -> Unit = { recommendation ->
    val position =
        if (isGridView) {
          ListScrollPosition(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
        } else {
          ListScrollPosition(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
    if (appState.selectRecommendation(recommendation, position)) onVideoSelected?.invoke()
  }
  // Fresh searches save a zero offset. Returning to existing results uses their saved offset.
  LaunchedEffect(route, searchCategory, filterState) {
    if (route == SearchWorkspaceRoute.SEARCH_RESULTS && searchCategory.hasVideoFilters) {
      val itemCount = snapshotFlow { if (isGridView) gridState.layoutInfo.totalItemsCount else listState.layoutInfo.totalItemsCount }
          .first { it > 0 }
      val index = savedScrollPosition.firstVisibleItemIndex.coerceAtMost(itemCount - 1)
      val offset = savedScrollPosition.firstVisibleItemScrollOffset
      if (isGridView) gridState.scrollToItem(index, offset) else listState.scrollToItem(index, offset)
    }
  }
  // UX: only the active center route owns the list body; Search empty replaces it with discovery content.
  // UX: only the empty video-list state is dismissible from blank centre-panel space. In a
  // content route (list / search / detail) a stray blank click must not close the Workbench;
  // there the Workbench is only dismissible from outside it, via `WorkbenchOuterDismiss`.
  val isBlankSpaceDismissable =
      onDismissWorkbench != null && route == SearchWorkspaceRoute.WORKBENCH_EMPTY
  WorkbenchPage(
      modifier = Modifier.clickable(enabled = isBlankSpaceDismissable) { onDismissWorkbench?.invoke() },
      style = panelStyle,
  ) {
    // Page headers own Back and the query. Host-wide actions stay at the trailing edge.
    if (route == SearchWorkspaceRoute.SEARCH_EMPTY || route == SearchWorkspaceRoute.SEARCH_RESULTS) {
      Surface(color = panelStyle.surface, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        CenterWorkspaceHeader(
            nativeActions = listActions,
            state = state,
            route = route,
            appState = appState,
            style = panelStyle,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    } else if (route == SearchWorkspaceRoute.RECOMMENDATIONS && listActions != null) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { listActions() }
    }
    when (route) {
      SearchWorkspaceRoute.WORKBENCH_EMPTY ->
          Surface(
              color = panelStyle.surface,
              shape = MaterialTheme.shapes.medium,
              // UX: the [视频列表]/[搜索结果] return chip sizes to its label and is
              // centered in the workspace instead of stretching the full width.
              modifier = Modifier.align(Alignment.CenterHorizontally),
          ) {
            TextButton(
                onClick = appState::openPlaybackReturnRoute,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            ) {
              Text(
                  text = if (state.profilePlaybackReturn) stringResource(R.string.viewer_back_profile) else
                      when (state.searchWorkspace.workbenchReturnTarget) {
                        WorkbenchReturnTarget.VIDEO_LIST -> stringResource(R.string.nav_video_list)
                        WorkbenchReturnTarget.SEARCH_RESULTS -> stringResource(R.string.search_results)
                      },
                  color = panelStyle.text,
              )
            }
          }
      SearchWorkspaceRoute.RECOMMENDATIONS,
      SearchWorkspaceRoute.SEARCH_RESULTS ->
          Surface(
              color = panelStyle.surface,
              shape = MaterialTheme.shapes.medium,
              modifier = Modifier.fillMaxWidth(),
          ) {
            Column {
              if (showCategoryTabs) SearchCategoryTabs(appState, searchCategory, panelStyle)
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (route == SearchWorkspaceRoute.SEARCH_RESULTS && !searchCategory.hasVideoFilters) {
                  SearchCategoryFilters(appState, searchCategory, moreFiltersExpanded,
                      { moreFiltersExpanded = !moreFiltersExpanded }, panelStyle, Modifier.weight(1f))
                } else VideoListFilterBar(
                    state = filterState,
                    isGridView = isGridView,
                    moreExpanded = moreFiltersExpanded,
                    style = panelStyle,
                    onSortChanged = { applyFilter(filterState.copy(sort = it)) },
                    onDateChanged = { applyFilter(filterState.copy(date = it, fromDay = null, throughDay = null)) },
                    searchResults = showCategoryTabs,
                    onDateRange = if (showCategoryTabs) { from, through ->
                      applyFilter(filterState.copy(date = VideoListDateFilter.ANY, fromDay = from, throughDay = through))
                    } else null,
                    onDurationChanged = { applyFilter(filterState.copy(duration = it)) },
                    onToggleMore = { moreFiltersExpanded = !moreFiltersExpanded },
                    onToggleLayout = { isGridView = !isGridView },
                    isAtTop = if (isGridView) gridState.firstVisibleItemIndex == 0 else listState.firstVisibleItemIndex == 0,
                    onTopOrRefresh = {
                      if (if (isGridView) gridState.firstVisibleItemIndex == 0 else listState.firstVisibleItemIndex == 0) {
                        if (route == SearchWorkspaceRoute.SEARCH_RESULTS) {
                          appState.submitSearch(filterState)
                        } else {
                          appState.refreshRecommendations()
                        }
                      } else if (isGridView) {
                        coroutineScope.launch { gridState.animateScrollToItem(0) }
                      } else {
                        coroutineScope.launch { listState.animateScrollToItem(0) }
                      }
                    },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
              if (showCategoryTabs && searchCategory == SearchCategory.ALL) CombinedSearchSuggestions(appState, panelStyle)
            }
          }
      SearchWorkspaceRoute.SEARCH_EMPTY -> Unit
    }
    when (route) {
      SearchWorkspaceRoute.WORKBENCH_EMPTY -> Unit
      SearchWorkspaceRoute.RECOMMENDATIONS,
      SearchWorkspaceRoute.SEARCH_RESULTS ->
          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (showCategoryTabs && !searchCategory.hasVideoFilters) {
              CategorySearchResults(appState, panelStyle, Modifier.fillMaxSize())
            } else VideoListPanel(
                state = state,
                thumbnailStates = thumbnailStates,
                isGridView = isGridView,
                listState = listState,
                gridState = gridState,
                style = panelStyle,
                palette = palette,
                onSelect = selectRecommendation,
                onToggleLayout = { isGridView = !isGridView },
                onLoadNextPage = { appState.loadNextPage() },
                onRetryPagination = {
                  if (state.nextCursor != null) appState.loadNextPage(retryFailed = true)
                  else if (state.isShowingSearchResults) appState.submitSearch(filterState)
                  else appState.refreshRecommendations()
                },
                localFilter = if (route == SearchWorkspaceRoute.RECOMMENDATIONS) filterState else null,
                modifier = Modifier.fillMaxSize(),
            )
          }
      SearchWorkspaceRoute.SEARCH_EMPTY ->
          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Surface(
                color = panelStyle.surface.copy(alpha = 0.92f),
                shape = MaterialTheme.shapes.medium,
                modifier = if (LocalTransparentWorkbenchPage.current) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            ) {
              SearchDiscoveryContent(
                  workspace = state.searchWorkspace,
                  showSuggestions = appState.supports(PlatformFeature.HOT_SEARCH),
                  style = panelStyle,
                  onSelectHistory = appState::selectSearchHistory,
                  onRemoveHistory = appState::removeSearchHistory,
                  onClearHistory = appState::clearSearchHistory,
                  onToggleHistory = appState::toggleSearchHistoryExpanded,
                  onSelectSuggestion = appState::selectSearchSuggestion,
                  onRefreshSuggestions = appState::refreshSearchSuggestions,
                  modifier = Modifier.padding(12.dp),
              )
            }
          }
    }
  }
}

@Composable
private fun CenterWorkspaceHeader(
    nativeActions: (@Composable () -> Unit)?,
    state: ViriViriUiState,
    route: SearchWorkspaceRoute,
    appState: ViriViriAppState,
    style: WorkbenchPanelStyle,
    modifier: Modifier = Modifier,
) {
  Row(
      modifier = modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    when (route) {
      SearchWorkspaceRoute.WORKBENCH_EMPTY,
      SearchWorkspaceRoute.RECOMMENDATIONS -> Unit
      SearchWorkspaceRoute.SEARCH_EMPTY,
      SearchWorkspaceRoute.SEARCH_RESULTS -> {
        if (!appState.supports(PlatformFeature.SEARCH)) {
          Text(stringResource(R.string.search_platform_unavailable), color = style.secondaryText)
          return@Row
        }
        val inputHandle = remember { InputFieldHandle() }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var resumed by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
        DisposableEffect(lifecycle) {
          val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
          }
          lifecycle.addObserver(observer)
          onDispose { lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(state.searchWorkspace.inputRequestId, resumed) {
          if (resumed) {
            // The field's DisposableEffect and focus target must exist before page-entry focus.
            withFrameNanos { }
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
              inputHandle.initializeInternal {
                appState.claimSearchInputRequest(state.searchWorkspace.inputRequestId)
              }
            }
          }
        }
        val back = if (route == SearchWorkspaceRoute.SEARCH_RESULTS) appState::returnToSearchEmpty else appState::closeSearchWorkspace
        PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back), style,
            onClick = back)
        Surface(
            color = style.surface,
            shape = MaterialTheme.shapes.small,
            modifier =
                Modifier.weight(1f)
                    .height(40.dp)
                    .border(1.dp, style.border, MaterialTheme.shapes.small),
        ) {
          Row(
              modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
          ) {
            AppInputField(
                id = "search",
                value = state.searchWorkspace.editor,
                onValueChange = appState::updateSearchEditorValue,
                controller = appState.inputController,
                handle = inputHandle,
                imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                readoutLabel = stringResource(R.string.nav_search),
                textStyle = androidx.compose.ui.text.TextStyle(color = style.text),
                cursorColor = style.text,
                onEditorAction = appState::performSearchFromEditor,
                admitted = { appState.supports(PlatformFeature.SEARCH) && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                    !appState.state.value.accountOpen && !appState.state.value.profileOpen &&
                    appState.state.value.searchWorkspace.route in setOf(
                        SearchWorkspaceRoute.SEARCH_EMPTY, SearchWorkspaceRoute.SEARCH_RESULTS) },
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { field ->
                  Box {
                    if (state.searchWorkspace.editor.text.isEmpty()) Text(stringResource(R.string.nav_search), color = style.secondaryText)
                    field()
                  }
                },
            )
          }
        }
        TextButton(onClick = inputHandle::switchKeyboard) {
          Text(stringResource(inputHandle.alternateKeyboardLabelRes), color = style.secondaryText)
        }
        nativeActions?.invoke()
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchDiscoveryContent(
    workspace: SearchWorkspaceState,
    showSuggestions: Boolean,
    style: WorkbenchPanelStyle,
    onSelectHistory: (String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onToggleHistory: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onRefreshSuggestions: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val tokens = LocalWorkbenchTheme.current
  val canExpand = workspace.history.size > MAX_VISIBLE_SEARCH_HISTORY
  val visibleHistory =
      if (workspace.isHistoryExpanded) workspace.history else workspace.history.take(MAX_VISIBLE_SEARCH_HISTORY)
  Column(
      modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(tokens.pageSpacing),
  ) {
    SearchDiscoverySectionHeader(title = stringResource(R.string.search_history), style = style) {
      if (visibleHistory.isNotEmpty() && (!canExpand || workspace.isHistoryExpanded)) {
        TextButton(onClick = onClearHistory) {
          Text(stringResource(R.string.search_clear_history), color = style.text)
        }
      }
      if (canExpand) {
        TextButton(onClick = onToggleHistory) {
          val label = if (workspace.isHistoryExpanded) R.string.search_collapse else R.string.search_unfold
          Text(stringResource(label), color = style.secondaryText)
        }
      }
    }
    if (visibleHistory.isEmpty()) {
      Text(stringResource(R.string.search_history_empty), color = style.secondaryText)
    } else {
      FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing),
          verticalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing),
      ) {
        visibleHistory.forEach { query ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onSelectHistory(query) }, modifier = Modifier.weight(1f, fill = false)) {
              Text(query, color = style.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            com.m0e_n00b.spatialworkbench.compose.WorkbenchIconButton(Icons.Default.Close,
                stringResource(R.string.search_remove_history), { onRemoveHistory(query) },
                style = style, size = 28.dp, tint = style.secondaryText, focusable = false)
          }
        }
      }
    }
    if (!showSuggestions) return@Column
    SearchDiscoverySectionHeader(title = stringResource(R.string.search_recommendations), style = style) {
      TextButton(onClick = onRefreshSuggestions) {
        Text(stringResource(R.string.search_refresh), color = style.secondaryText)
      }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing),
        verticalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing),
    ) {
      workspace.suggestedQueries.forEach { query ->
        TextButton(onClick = { onSelectSuggestion(query) }) {
          Text(query, color = style.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}

@Composable
private fun SearchDiscoverySectionHeader(
    title: String,
    style: WorkbenchPanelStyle,
    actions: @Composable RowScope.() -> Unit,
) {
  Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(title, color = style.text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    actions()
  }
}

@Composable
internal fun VideoListPanel(
    state: ViriViriUiState,
    thumbnailStates: Map<String, ThumbnailState>,
    isGridView: Boolean,
    listState: LazyListState,
    gridState: LazyGridState,
    style: WorkbenchPanelStyle,
    palette: CinemaPalette,
    onSelect: (Recommendation) -> Unit,
    onToggleLayout: () -> Unit,
    onLoadNextPage: () -> Unit,
    onRetryPagination: () -> Unit = {},
    localFilter: VideoListFilterState? = null,
    modifier: Modifier = Modifier,
) {
  val recommendations = remember(localFilter, state.recommendations) {
    localFilter?.filterRecommendations(state.recommendations) ?: state.recommendations
  }
  val canLoadNext = state.canRequestNextVideoPage()
  val loadNext by rememberUpdatedState(onLoadNextPage)
  LaunchedEffect(listState, gridState, isGridView, recommendations.size, state.nextCursor, canLoadNext) {
    if (!canLoadNext || recommendations.isEmpty()) return@LaunchedEffect
    snapshotFlow {
      val lastVisible = if (isGridView) gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
          else listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index
      lastVisible != null && lastVisible >= recommendations.lastIndex - PAGINATION_PREFETCH_DISTANCE
    }.first { it }
    loadNext()
  }
  when {
    state.isLoading ->
        Text(
            if (state.isShowingSearchResults) stringResource(R.string.list_searching) else stringResource(R.string.list_loading_recommendations),
            color = style.text,
            modifier = modifier,
        )
    recommendations.isEmpty() && state.error != null ->
        Column(modifier = modifier) {
          Text(state.error, color = palette.composeColor(CinemaColorRole.DANGER))
          if (state.paginationError != null || state.paginationPaused) PaginationStatus(state, palette, onRetryPagination)
        }
    recommendations.isEmpty() ->
        Column(modifier = modifier) {
          Text(
              if (state.isShowingSearchResults) stringResource(R.string.list_no_results) else stringResource(R.string.list_no_recommendations),
              color = style.text,
          )
          if (state.isLoadingNextPage || state.paginationPaused || state.paginationError != null) {
            PaginationStatus(state, palette, onRetryPagination)
          } else if (canLoadNext) {
            TextButton(onClick = onLoadNextPage) { Text(stringResource(R.string.list_continue_loading), color = style.text) }
          }
        }
    isGridView ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(CENTER_VIDEO_GRID_COLUMNS),
            state = gridState,
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(recommendations, key = { it.identity.stableKey }) { recommendation ->
            RecommendationCard(
                recommendation = recommendation,
                thumbnailState = thumbnailStates[normalizedThumbnailUrl(recommendation.coverUrl)],
                palette = palette,
                onClick = { onSelect(recommendation) },
            )
          }
          item(key = "pagination-status", span = { GridItemSpan(maxLineSpan) }) {
            PaginationStatus(state, palette, onRetryPagination)
          }
        }
    else ->
        LazyColumn(
            state = listState,
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(recommendations, key = { it.identity.stableKey }) { recommendation ->
            RecommendationRow(
                recommendation = recommendation,
                thumbnailState = thumbnailStates[normalizedThumbnailUrl(recommendation.coverUrl)],
                palette = palette,
                onClick = { onSelect(recommendation) },
            )
          }
          item(key = "pagination-status") { PaginationStatus(state, palette, onRetryPagination) }
        }
  }
}

@Composable
private fun PaginationStatus(state: ViriViriUiState, palette: CinemaPalette, onRetryPagination: () -> Unit) {
  when {
    state.isLoadingNextPage ->
        Text(
            stringResource(R.string.list_loading_more),
            color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT),
            modifier = Modifier.padding(8.dp),
        )
    state.paginationError != null || state.paginationPaused ->
        Column(modifier = Modifier.padding(8.dp)) {
          Text(
              state.paginationError ?: stringResource(R.string.list_pagination_paused),
              color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT),
          )
          TextButton(onClick = onRetryPagination) {
            Text(if (state.paginationPaused) stringResource(R.string.list_continue_loading) else stringResource(R.string.retry),
                color = palette.composeColor(CinemaColorRole.NORMAL_TEXT))
          }
        }
    state.error != null ->
        Text(
            state.error,
            color = palette.composeColor(CinemaColorRole.DANGER),
            modifier = Modifier.padding(8.dp),
        )
    !state.canLoadMore ->
        Text(
            stringResource(R.string.list_no_more),
            color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT),
            modifier = Modifier.padding(8.dp),
        )
  }
}

@Composable
private fun RecommendationCard(
    recommendation: Recommendation,
    thumbnailState: ThumbnailState?,
    palette: CinemaPalette,
    onClick: () -> Unit,
) {
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .clip(MaterialTheme.shapes.medium)
              .background(palette.composeColor(CinemaColorRole.SURFACE))
              .clickable(onClick = onClick)
              .padding(LocalWorkbenchTheme.current.cardInset),
      verticalArrangement = Arrangement.spacedBy(LocalWorkbenchTheme.current.cardDetailSpacing),
  ) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.small)
                .background(palette.composeColor(CinemaColorRole.SECONDARY_BUTTON)),
        contentAlignment = Alignment.Center,
    ) {
      RecommendationThumbnailContent(thumbnailState, palette)
      // UX: access marker stays top-left while duration remains legible at the thumbnail's bottom-right.
      ContentAccessBadge(
          access = recommendation.access,
          palette = palette,
          modifier = Modifier.align(Alignment.TopStart),
      )
      recommendation.durationSeconds?.let { durationSeconds ->
        WorkbenchMediaBadge(formatTransportTimecode(durationSeconds * 1_000L))
      }
    }
    Text(
        text = recommendation.title,
        color = palette.composeColor(CinemaColorRole.NORMAL_TEXT),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        fontWeight = FontWeight.Medium,
    )
    Text(
        text = recommendation.authorName,
        color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
          stringResource(R.string.detail_views, formatMetric(recommendation.viewCount)),
          color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT),
      )
      recommendation.likeCount?.let { likeCount ->
        Icon(
            imageVector = Icons.Default.Favorite,
            contentDescription = stringResource(R.string.list_likes_description),
            tint = palette.composeColor(CinemaColorRole.SECONDARY_TEXT),
            modifier = Modifier.size(14.dp),
        )
        Text(
            stringResource(R.string.list_likes_count, formatMetric(likeCount)),
            color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT),
        )
      }
    }
  }
}

@Composable
internal fun formatMetric(value: Long?): String {
  if (value == null) return "--"
  val locale = LocalConfiguration.current.locales[0]
  return remember(value, locale) {
    android.icu.text.CompactDecimalFormat.getInstance(locale, android.icu.text.CompactDecimalFormat.CompactStyle.SHORT)
        .format(value)
  }
}

@Composable
private fun RecommendationThumbnailContent(state: ThumbnailState?, palette: CinemaPalette) {
  when (state) {
    is ThumbnailState.Ready -> Image(
        bitmap = state.bitmap.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    ThumbnailState.Loading ->
        Text(stringResource(R.string.list_loading), color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT))
    ThumbnailState.Failed, null ->
        Text(stringResource(R.string.list_no_image), color = palette.composeColor(CinemaColorRole.SECONDARY_TEXT))
  }
}

@Composable
private fun RecommendationRow(
    recommendation: Recommendation,
    thumbnailState: ThumbnailState?,
    palette: CinemaPalette,
    onClick: () -> Unit,
) {
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  WorkbenchMediaCard(128.dp, 72.dp, onClick, style = style, thumbnail = {
    RecommendationThumbnailContent(thumbnailState, palette)
    ContentAccessBadge(recommendation.access, palette, Modifier.align(Alignment.TopStart))
    recommendation.durationSeconds?.let { WorkbenchMediaBadge(formatTransportTimecode(it * 1_000L)) }
  }) {
    Text(recommendation.title, color = style.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    WorkbenchSecondaryText(recommendation.authorName, style, maxLines = 1)
  }
}

@Composable
private fun Viewer(state: ViriViriUiState, appState: ViriViriAppState) {
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    androidx.activity.compose.BackHandler(enabled = !state.accountOpen && !state.profileOpen && !state.engagementOpen, onBack = appState::returnToRecommendations)
    Button(onClick = appState::returnToRecommendations) { Text(if (state.profilePlaybackReturn) stringResource(R.string.viewer_back_profile) else stringResource(R.string.viewer_back_recommendations)) }
    CreatorProfileEntry(appState)
    EngagementEntry(appState, LocalWorkbenchTheme.current.palette)
    Text(state.selected?.title ?: stringResource(R.string.viewer_selected_video), color = LocalWorkbenchTheme.current.panel.text)
    state.error?.let { Text(it, color = LocalWorkbenchTheme.current.danger) }
    VideoMetadata(appState, LocalWorkbenchTheme.current.palette)
    VideoDescription(appState, LocalWorkbenchTheme.current.palette)
  }
}

@Composable
internal fun PlayerOutput(
    session: PlayerSession,
    modifier: Modifier = Modifier,
    displayRatio: PlaybackDisplayRatio = PlaybackDisplayRatio.AUTO,
    onTextureChanged: ((TextureView?) -> Unit)? = null,
    onTextureFrame: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val textureView = remember { mutableStateOf<AspectRatioTextureView?>(null) }
  DisposableEffect(session) {
    val listener =
        object : Player.Listener {
          override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
            textureView.value?.setVideoSize(
                videoSize.width,
                videoSize.height,
                videoSize.pixelWidthHeightRatio,
            )
          }
        }
    session.player.addListener(listener)
    onDispose { session.player.removeListener(listener) }
  }
  Box(modifier = modifier.background(LocalWorkbenchTheme.current.mediaBackground)) {
    AndroidView(
        factory = {
          AspectRatioTextureView(context).apply {
            val output = this
            textureView.value = this
            setVideoSize(
                session.player.videoSize.width,
                session.player.videoSize.height,
                session.player.videoSize.pixelWidthHeightRatio,
            )
            var renderSurface: android.view.Surface? = null
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
              override fun onSurfaceTextureAvailable(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {
                output.refreshVideoOutput()
                renderSurface = android.view.Surface(texture).also(session::attach2dSurface)
                onTextureChanged?.invoke(output)
              }
              override fun onSurfaceTextureSizeChanged(texture: android.graphics.SurfaceTexture, width: Int, height: Int) = Unit
              override fun onSurfaceTextureDestroyed(texture: android.graphics.SurfaceTexture): Boolean {
                onTextureChanged?.invoke(null)
                renderSurface?.let { surface ->
                  session.detachSurface(surface)
                  surface.release()
                }
                renderSurface = null
                return true
              }
              override fun onSurfaceTextureUpdated(texture: android.graphics.SurfaceTexture) {
                onTextureFrame?.invoke()
              }
            }
          }
        },
        modifier = Modifier.fillMaxSize(),
        update = { it.setDisplayRatio(displayRatio.displayAspectRatio) },
    )
  }
}

private const val PAGINATION_PREFETCH_DISTANCE = 4
private const val MAX_VISIBLE_SEARCH_HISTORY = 5
internal const val CENTER_VIDEO_GRID_COLUMNS = 3

private class AspectRatioTextureView(context: android.content.Context) : TextureView(context) {
  private var videoWidth = 0
  private var videoHeight = 0
  private var pixelWidthHeightRatio = 1f
  private var displayRatio: Float? = null

  fun setDisplayRatio(ratio: Float?) {
    if (displayRatio == ratio) return
    displayRatio = ratio
    updateTransform()
  }

  fun setVideoSize(width: Int, height: Int, pixelWidthHeightRatio: Float) {
    videoWidth = width
    videoHeight = height
    this.pixelWidthHeightRatio = pixelWidthHeightRatio
    updateTransform()
  }

  fun refreshVideoOutput() = updateTransform()

  override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
    super.onSizeChanged(width, height, oldWidth, oldHeight)
    updateTransform()
  }

  private fun updateTransform() {
    if (videoWidth > 0 && videoHeight > 0) surfaceTexture?.setDefaultBufferSize(videoWidth, videoHeight)
    val scale =
        calculateTextureViewScale(
            width, height, videoWidth, videoHeight,
            displayRatio?.takeIf { videoWidth > 0 }?.let { it * videoHeight / videoWidth }
                ?: pixelWidthHeightRatio,
        )
    setTransform(Matrix().apply { setScale(scale.x, scale.y, width / 2f, height / 2f) })
  }
}
