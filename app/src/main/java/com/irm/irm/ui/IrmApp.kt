package com.irm.irm.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.irm.domain.model.IrmVersions

private val DESTINATION_ICONS: Map<IrmDestination, ImageVector> = mapOf(
    IrmDestination.LIBRARY to Icons.Filled.LibraryBooks,
    IrmDestination.READER to Icons.Filled.AutoStories,
    IrmDestination.VOCABULARY to Icons.Filled.List,
    IrmDestination.ANALYTICS to Icons.Filled.Insights,
    IrmDestination.SETTINGS to Icons.Filled.Settings,
)

/**
 * IRM-001 空壳 App：底部五个一级入口 + 占位页。
 *
 * 说明：此处故意不引入 Navigation 库与 DI 框架，
 * 依赖注入按规格 I2 在"多个实现/测试装配出现痛点后"再引入。
 */
@Composable
fun IrmApp() {
    var current: IrmDestination by remember { mutableStateOf(IrmDestination.DEFAULT) }

    Surface(color = MaterialTheme.colorScheme.background) {
        Scaffold(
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
            PlaceholderScreen(
                title = stringResource(current.labelRes),
                modifier = Modifier.padding(innerPadding),
                domainContract = IrmVersions.DOMAIN_CONTRACT,
            )
        }
    }
}
