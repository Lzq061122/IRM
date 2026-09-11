package com.irm.irm.ui

import androidx.annotation.StringRes
import com.irm.irm.R

/**
 * IRM-001 的一级入口占位。
 *
 * 真实导航图由 IRM-006/007/021/022 各自接入；此处固定顺序与文案，
 * 便于 Compose smoke test 断言"空壳 app 真机启动"这一验收项。
 */
enum class IrmDestination(
    val route: String,
    @StringRes val labelRes: Int,
) {
    LIBRARY("library", R.string.nav_library),
    READER("reader", R.string.nav_reader),
    VOCABULARY("vocabulary", R.string.nav_vocabulary),
    ANALYTICS("analytics", R.string.nav_analytics),
    SETTINGS("settings", R.string.nav_settings),
    ;

    companion object {
        val DEFAULT = LIBRARY

        fun fromRoute(route: String?): IrmDestination? =
            entries.firstOrNull { it.route == route }
    }
}
