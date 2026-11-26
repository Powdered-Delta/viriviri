package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectableGroup
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSelectionTab
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle

private val visibleSearchCategories = SearchCategory.entries - setOf(SearchCategory.LIVE, SearchCategory.ARTICLE)

@Composable
internal fun SearchCategoryTabs(app: ViriViriAppState, selected: SearchCategory, style: WorkbenchPanelStyle) {
  val results by app.categoryResults.collectAsState()
  val tokens = LocalWorkbenchTheme.current
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
      .padding(horizontal = tokens.cardDetailSpacing),
      horizontalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing)) {
    visibleSearchCategories.forEach { category ->
      val count = results.counts[category]?.let { if (it > 99) "99+" else it.toString() }
      WorkbenchSelectionTab(
          label = listOfNotNull(stringResource(category.labelRes), count).joinToString(" "),
          selected = category == selected,
          onClick = { if (category != selected) app.selectSearchCategory(category) },
          style = style,
      )
    }
  }
}

@Composable
internal fun SearchCategoryFilters(
    app: ViriViriAppState, category: SearchCategory, expanded: Boolean,
    onToggleMore: () -> Unit, style: WorkbenchPanelStyle, modifier: Modifier = Modifier,
) {
  val filter = app.categoryFilter(category)
  Column(modifier.padding(4.dp)) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      category.orderLabels.forEachIndexed { index, labelRes ->
        FilterButton(stringResource(labelRes), filter.order == index, true, style) {
          if (filter.order != index) app.selectSearchCategory(category, filter.copy(order = index))
        }
      }
      if (category.subtypeLabels.isNotEmpty()) {
        FilterButton(stringResource(R.string.list_filter_more), expanded || filter.subtype != 0, true, style, onToggleMore)
      }
    }
    if (expanded && category.subtypeLabels.isNotEmpty()) {
      Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        category.subtypeLabels.forEachIndexed { index, labelRes ->
          FilterButton(stringResource(labelRes), filter.subtype == index, true, style) {
            if (filter.subtype != index) app.selectSearchCategory(category, filter.copy(subtype = index))
          }
        }
      }
    }
  }
}

@Composable
internal fun CategorySearchResults(app: ViriViriAppState, style: WorkbenchPanelStyle, modifier: Modifier = Modifier) {
  val results by app.categoryResults.collectAsState()
  val category = app.state.collectAsState().value.searchWorkspace.category
  key(category, app.categoryFilter(category)) {
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
      items(results.items, key = { it.stableKey }) { item ->
        CategorySearchRow(app, item, style)
      }
      item {
        when {
          results.loading -> Text(stringResource(R.string.list_searching), color = style.text)
          results.error -> TextButton(onClick = app::loadMoreCategoryResults) { Text(stringResource(R.string.search_category_retry), color = style.text) }
          results.nextPage != null -> TextButton(onClick = app::loadMoreCategoryResults) { Text(stringResource(R.string.list_loading_more), color = style.text) }
          results.items.isEmpty() -> Text(stringResource(R.string.search_category_no_results), color = style.text)
        }
      }
    }
  }
}

@Composable
internal fun CombinedSearchSuggestions(app: ViriViriAppState, style: WorkbenchPanelStyle) {
  val results by app.categoryResults.collectAsState()
  if (results.items.isEmpty()) return
  Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    results.items.filter { it.category in visibleSearchCategories }.forEach { item ->
      FilterButton(stringResource(item.category.labelRes) + " · " + item.title.take(12), false, true, style) {
        app.selectSearchCategory(item.category)
      }
    }
  }
}

@Composable
private fun CategorySearchRow(app: ViriViriAppState, item: CategorySearchItem, style: WorkbenchPanelStyle) {
  val context = LocalContext.current
  var linkError by remember(item) { mutableStateOf(false) }
  val thumbnails by app.thumbnailStates.collectAsState()
  val image = thumbnails[normalizedThumbnailUrl(item.cover)]
  Surface(color = style.surface, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().clickable {
    val uid = item.creatorUid
    val link = item.link
    if (uid != null) {
      val identity = CreatorIdentity("bilibili", uid.toString())
      app.openUserProfile(identity, CreatorProfile(identity, name = item.title, avatarUrl = item.cover, biography = item.detail))
    } else if (link != null) {
      try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      } catch (_: ActivityNotFoundException) {
        linkError = true
      } catch (_: SecurityException) {
        linkError = true
      }
    }
  }) {
    val tokens = LocalWorkbenchTheme.current
    Row(Modifier.padding(tokens.cardInset).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(tokens.cardSpacing)) {
      if (image is ThumbnailState.Ready) {
        Image(image.bitmap.asImageBitmap(), null, Modifier.size(92.dp, 56.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Crop)
      }
      Column(Modifier.weight(1f)) {
        Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = style.text)
        item.detail?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, color = style.secondaryText) }
        if (linkError) Text(stringResource(R.string.search_category_link_failed), color = style.secondaryText)
      }
    }
  }
}
