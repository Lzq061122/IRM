package com.irm.irm.feature.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.irm.irm.R

/**
 * 阅读器外壳的 Compose 层（IRM-007）。
 *
 * 它是一层**浮在 navigator Fragment 之上的覆盖层**，不是承载 Fragment 的容器：
 * - 阅读态只在顶部/底部画两条 bar，中间刻意不放任何 composable，
 *   触摸事件才会落到下层的 WebView（这是"能翻页"的前提）；
 * - 加载/错误/空白三态才铺满整屏，此时下面没有东西需要被点到。
 *
 * **目录抽屉不用 `ModalNavigationDrawer`**：它的 scrim 在 closed 态仍然是铺满整屏且
 * 参与 Compose 命中测试的节点，会把翻页手势吃掉（IRM-007 实测缺陷，
 * 见 `docs/qa/IRM-007/IRM-007-缺陷诊断-Compose覆盖层吞触摸.md`）。
 * 这里改成「`TocOverlay` 按需叠一层」：抽屉关着时它不在组合树里，
 * 中间区域就是真空的，触摸才能穿透。
 */
@Composable
fun ReaderScreen(
    state: ReaderState,
    lookup: ReaderLookupPanelState? = null,
    onDismissLookup: () -> Unit = {},
    onBack: () -> Unit,
    onSelectTocItem: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tocOpen by remember { mutableStateOf(false) }
    val ready = state as? ReaderState.Ready

    // 抽屉开着时，返回键先关抽屉而不是退出阅读器。
    BackHandler(enabled = tocOpen) { tocOpen = false }

    // 裸 Box 不消费触摸（Compose 只有声明了 pointerInput 的节点才参与命中测试），
    // 所以它铺满是安全的 —— 会吞触摸的是带 scrim 的 ModalNavigationDrawer。
    Box(modifier.fillMaxSize()) {
        when (state) {
            ReaderState.Loading -> FullScreenMessage {
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.reader_state_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            ReaderState.Empty -> FullScreenMessage {
                Text(
                    text = stringResource(R.string.reader_state_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }

            is ReaderState.Error -> FullScreenMessage {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }

            is ReaderState.Ready -> {
                ReaderTopBar(
                    bookTitle = state.bookTitle,
                    chapterTitle = state.chapterTitle,
                    onBack = onBack,
                    onOpenToc = { tocOpen = true },
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                ReaderBottomBar(
                    canGoPrevious = state.canGoPrevious,
                    canGoNext = state.canGoNext,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
                if (lookup != null) {
                    ReaderLookupPanel(
                        lookup = lookup,
                        onDismiss = onDismissLookup,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp),
                    )
                }
            }
        }

        // 只有开着时才进入组合树；关着时上面那层就是空的。
        AnimatedVisibility(
            visible = tocOpen && ready != null,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { -it }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { -it }),
        ) {
            if (ready != null) {
                TocOverlay(
                    items = ready.toc,
                    currentHref = ready.currentHref,
                    onDismiss = { tocOpen = false },
                    onSelect = { href ->
                        onSelectTocItem(href)
                        tocOpen = false
                    },
                )
            }
        }
    }
}

data class ReaderLookupPanelState(
    val surface: String,
    val context: String,
    val meaning: String?,
    val saving: Boolean = false,
    val saved: Boolean = false,
)

@Composable
private fun ReaderLookupPanel(
    lookup: ReaderLookupPanelState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(lookup.surface, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.reader_lookup_close)) }
            }
            Text(lookup.context, style = MaterialTheme.typography.bodySmall)
            Text(
                lookup.meaning ?: stringResource(R.string.reader_lookup_no_result),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (!lookup.saving && !lookup.saved) {
                Text(
                    stringResource(R.string.reader_lookup_not_saved),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/**
 * 目录抽屉覆盖层：铺满的 scrim + 左侧抽屉面板。
 *
 * 它只在抽屉打开时存在 —— 这是它和 `ModalNavigationDrawer` 的关键区别，
 * 后者即使 closed 也会留下一个铺满的 scrim 节点。
 */
@Composable
private fun TocOverlay(
    items: List<TocItem>,
    currentHref: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
            .clickable(onClick = onDismiss),
    ) {
        ModalDrawerSheet(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .widthIn(max = 360.dp),
        ) {
            TocDrawerContent(items = items, currentHref = currentHref, onSelect = onSelect)
        }
    }
}

@Composable
private fun ReaderTopBar(
    bookTitle: String,
    chapterTitle: String?,
    onBack: () -> Unit,
    onOpenToc: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars),
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarIconButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.reader_content_desc_back, onBack)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            ) {
                Text(
                    text = chapterTitle ?: bookTitle,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chapterTitle != null) {
                    Text(
                        text = bookTitle,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            BarIconButton(Icons.AutoMirrored.Filled.List, R.string.reader_action_toc, onOpenToc)
        }
    }
}

@Composable
private fun ReaderBottomBar(
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars),
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BarIconButton(
                imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                contentDescRes = R.string.reader_action_previous,
                enabled = canGoPrevious,
                onClick = onPrevious,
            )
            BarIconButton(
                imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                contentDescRes = R.string.reader_action_next,
                enabled = canGoNext,
                onClick = onNext,
            )
        }
    }
}

@Composable
private fun BarIconButton(
    imageVector: ImageVector,
    contentDescRes: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            imageVector = imageVector,
            contentDescription = stringResource(contentDescRes),
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}

@Composable
private fun TocDrawerContent(
    items: List<TocItem>,
    currentHref: String?,
    onSelect: (String) -> Unit,
) {
    Text(
        text = stringResource(R.string.reader_toc_title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(16.dp),
    )
    if (items.isEmpty()) {
        Text(
            text = stringResource(R.string.reader_toc_empty),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        items(items, key = { "${it.depth}#${it.href}" }) { item ->
            NavigationDrawerItem(
                label = {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                selected = item.href == currentHref,
                onClick = { onSelect(item.href) },
                modifier = Modifier.padding(start = indentOf(item.depth), end = 12.dp),
            )
        }
    }
}

@Composable
private fun FullScreenMessage(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) { content() }
    }
}

private fun indentOf(depth: Int): Dp = (12 + depth * 16).dp
