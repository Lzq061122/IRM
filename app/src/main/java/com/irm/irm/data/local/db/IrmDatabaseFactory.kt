package com.irm.irm.data.local.db

import android.content.Context
import androidx.room.Room

/** Application construction point; Android Studio Database Inspector can attach to this debug DB. */
object IrmDatabaseFactory {
    fun create(context: Context): IrmDatabase = Room.databaseBuilder(
        context.applicationContext,
        IrmDatabase::class.java,
        IrmDatabase.NAME,
    ).build()
}
