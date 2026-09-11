package com.irm.irm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.irm.irm.ui.IrmApp
import com.irm.irm.ui.theme.IrmTheme

/**
 * IRM-001 空壳入口。
 *
 * 后续派单（IRM-006 起）会在此挂载真实导航图与依赖注入；
 * 本文件只负责把 Compose 树接到 Activity 上。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            IrmTheme {
                IrmApp()
            }
        }
    }
}
