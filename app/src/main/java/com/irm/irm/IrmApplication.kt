package com.irm.irm

import android.app.Application
import com.irm.irm.di.AppContainer

/**
 * IRM-006：依赖容器的宿主。
 *
 * 放在 Application 而不是 Activity，是为了让容器跨 Activity 重建存活——
 * 旋转屏幕时重新打开一次数据库/Readium 是纯粹的浪费。
 */
class IrmApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
