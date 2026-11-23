package com.m0e_n00b.viriviri

import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ImmersiveWorkbenchStateTest {
  @Test
  fun playbackReturnTargetRestoresTheOriginatingCenterRoute() {
    assertEquals(SearchWorkspaceRoute.RECOMMENDATIONS, playbackReturnRoute(WorkbenchReturnTarget.VIDEO_LIST))
    assertEquals(SearchWorkspaceRoute.SEARCH_RESULTS, playbackReturnRoute(WorkbenchReturnTarget.SEARCH_RESULTS))
  }

  @Test
  fun pancakeHostRestoresOnlyTheImmersiveEmptyRoute() {
    val emptyWorkspace = SearchWorkspaceState(
        route = SearchWorkspaceRoute.WORKBENCH_EMPTY,
        editor = TextFieldValue("山水"),
        scrollPosition = ListScrollPosition(4, 80),
    )
    assertEquals(
        emptyWorkspace.copy(route = SearchWorkspaceRoute.RECOMMENDATIONS),
        emptyWorkspace.forPancakeHost(),
    )
    val fromSearch = emptyWorkspace.copy(workbenchReturnTarget = WorkbenchReturnTarget.SEARCH_RESULTS)
    assertEquals(fromSearch.copy(route = SearchWorkspaceRoute.RECOMMENDATIONS), fromSearch.forPancakeHost())

    for (route in SearchWorkspaceRoute.entries - SearchWorkspaceRoute.WORKBENCH_EMPTY) {
      val workspace = fromSearch.copy(route = route)
      assertSame(workspace, workspace.forPancakeHost())
    }
  }

  @Test
  fun normalPlaybackShowsTheExistingAngledLeftPanelAndEmptyCenterHeader() {
    val playback =
        ImmersiveWorkbenchReducer.reduce(
            ImmersiveWorkbenchState(),
            WorkbenchEvent.RevealTransport,
        )

    assertEquals(WorkbenchContent.WORKBENCH_EMPTY, playback.content)
    assertEquals(
        setOf(
            WorkbenchModule.NAVIGATION,
            WorkbenchModule.TRANSPORT,
            WorkbenchModule.DETAIL_RAIL,
            WorkbenchModule.CENTER_CONTENT,
            WorkbenchModule.VIDEO_CONTEXT,
        ),
        ImmersiveWorkbenchReducer.modules(playback),
    )
  }

  @Test
  fun dataSourcePanelsStayHiddenUntilASelectedVideoExists() {
    val modules =
        setOf(
            WorkbenchModule.NAVIGATION,
            WorkbenchModule.TRANSPORT,
            WorkbenchModule.DETAIL_RAIL,
            WorkbenchModule.VIDEO_CONTEXT,
        )

    assertEquals(false, shouldShowWorkbenchModule(WorkbenchModule.DETAIL_RAIL, modules, false))
    assertEquals(false, shouldShowWorkbenchModule(WorkbenchModule.VIDEO_CONTEXT, modules, false))
    assertEquals(true, shouldShowWorkbenchModule(WorkbenchModule.NAVIGATION, modules, false))
    assertEquals(true, shouldShowWorkbenchModule(WorkbenchModule.DETAIL_RAIL, modules, true))
  }

  @Test
  fun configOverlaysTheCurrentWorkbenchContent() {
    val browse = ImmersiveWorkbenchReducer.reduce(ImmersiveWorkbenchState(), WorkbenchEvent.OpenBrowse)
    val configured = ImmersiveWorkbenchReducer.reduce(browse, WorkbenchEvent.OpenPlaybackConfig)

    assertEquals(WorkbenchContent.BROWSE, configured.content)
    assertEquals(
        setOf(
            WorkbenchModule.NAVIGATION,
            WorkbenchModule.TRANSPORT,
            WorkbenchModule.DETAIL_RAIL,
            WorkbenchModule.CENTER_CONTENT,
            WorkbenchModule.VIDEO_CONTEXT,
            WorkbenchModule.PLAYBACK_CONFIG,
        ),
        ImmersiveWorkbenchReducer.modules(configured),
    )
  }

  @Test
  fun shortsControlsKeepNavigationAtTheTopAndUseShortsActions() {
    val shorts =
        ImmersiveWorkbenchReducer.reduce(ImmersiveWorkbenchState(), WorkbenchEvent.OpenShortsControls)

    assertEquals(WorkbenchPresentation.SHORTS, shorts.presentation)
    assertEquals(
        setOf(WorkbenchModule.NAVIGATION, WorkbenchModule.SHORTS_ACTIONS),
        ImmersiveWorkbenchReducer.modules(shorts),
    )
  }

  @Test
  fun dismissClearsTheEntireWorkbenchWithoutChangingPlayerState() {
    val visible =
        ImmersiveWorkbenchReducer.reduce(
            ImmersiveWorkbenchState(content = WorkbenchContent.VIDEO_CONTEXT, visible = true),
            WorkbenchEvent.Dismiss,
        )

    assertEquals(ImmersiveWorkbenchState(), visible)
    assertEquals(emptySet<WorkbenchModule>(), ImmersiveWorkbenchReducer.modules(visible))
  }
}
