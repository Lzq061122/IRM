package com.irm.irm.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.irm.domain.model.Book
import com.irm.domain.ports.PublicationRepository
import com.irm.irm.data.publication.importSourceOf
import com.irm.irm.data.vocabulary.VocabularyListImporter
import com.irm.irm.feature.library.LibraryScreen
import com.irm.irm.feature.library.LibraryViewModel
import com.irm.irm.feature.vocabulary_import.VocabularyImportRoute

private val DESTINATION_ICONS: Map<IrmDestination, ImageVector> = mapOf(
    IrmDestination.LIBRARY to Icons.Filled.LibraryBooks,
    IrmDestination.READER to Icons.Filled.AutoStories,
    IrmDestination.VOCABULARY to Icons.Filled.List,
    IrmDestination.ANALYTICS to Icons.Filled.Insights,
    IrmDestination.SETTINGS to Icons.Filled.Settings,
)

/**
 * IRM 主界面。
 *
 * 说明：此处仍未引入 Navigation 库——一级入口只有五个，底部导航切换就够了。
 * 书架（IRM-006）是第一个接进来的真实页面，其余四个继续占位。
 * 依赖注入按规格 I2 在"多个实现/测试装配出现痛点后"再引入。
 */
@Composable
fun IrmApp(
    repository: PublicationRepository,
    vocabularyRepository: VocabularyListImporter,
    onOpenBook: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    var current: IrmDestination by remember { mutableStateOf(IrmDestination.DEFAULT) }

    Surface(color = MaterialTheme.colorScheme.background) {
        Scaffold(
            modifier = modifier,
            bottomBar = {
                NavigationBar {
                    IrmDestination.entries.forEach { destination ->
                        val label = stringResource(destination.labelRes)
                        NavigationBarItem(
                            selected = current == destination,
                            onClick = { current = destination },
                            icon = {
                                Icon(
                                    imageVector = DESTINATION_ICONS.getValue(destination),
                                    contentDescription = label,
                                )
                            },
                            label = { Text(label) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            when (current) {
                IrmDestination.LIBRARY -> LibraryRoute(
                    repository = repository,
                    onOpenBook = onOpenBook,
                    modifier = Modifier.padding(innerPadding),
                )
                IrmDestination.VOCABULARY -> VocabularyImportRoute(
                    repository = vocabularyRepository,
                    modifier = Modifier.padding(innerPadding),
                )
                else -> PlaceholderScreen(
                    title = stringResource(current.labelRes),
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }
}

@Composable
private fun LibraryRoute(
    repository: PublicationRepository,
    onOpenBook: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 手写 ViewModel 工厂：没有 DI 框架时，这是把仓库传进 ViewModel 的最小代价。
    val application = LocalContext.current.applicationContext as android.app.Application
    val factory = remember(application, repository) { libraryViewModelFactory(application, repository) }
    val viewModel: LibraryViewModel = viewModel(factory = factory)

    val context = LocalContext.current
    // 用 SAF 而不是 READ_EXTERNAL_STORAGE：不申请任何运行时权限（规格 I）。
    // MIME 故意放宽到 */* —— 各家文件管理器给 .epub 报的类型并不统一，
    // 只筛 application/epub+zip 会让用户在自己机器上选不到书。
    // 选错文件的代价由导入管线承担，它会给出具体错误（CONTAINER/PACKAGE…）。
    val pickEpub = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.import(importSourceOf(context, uri))
    }

    LibraryScreen(
        viewModel = viewModel,
        onPickFile = { pickEpub.launch(arrayOf("*/*")) },
        onOpenBook = onOpenBook,
        modifier = modifier,
    )
}

private fun libraryViewModelFactory(
    application: android.app.Application,
    repository: PublicationRepository,
): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass == LibraryViewModel::class.java) { "未知的 ViewModel: $modelClass" }
            return LibraryViewModel(application, repository) as T
        }
    }
