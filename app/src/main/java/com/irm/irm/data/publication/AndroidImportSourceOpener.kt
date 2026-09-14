package com.irm.irm.data.publication

import android.content.Context
import android.net.Uri
import com.irm.domain.model.ImportSource
import java.io.IOException
import java.io.InputStream

/**
 * 把 domain 的不透明引用（[ImportSource.reference]）还原成 Android 的 SAF Uri 流。
 *
 * 这是 ADR-0002 里"data 层负责把真实 Uri 映射过来"的那一层：
 * domain 只见到字符串，Android 类型止步于此。
 */
class AndroidImportSourceOpener(
    private val context: Context,
) : ImportSourceOpener {

    override fun open(source: ImportSource): InputStream {
        val uri = Uri.parse(source.reference)
        return context.contentResolver.openInputStream(uri)
            ?: throw IOException("系统拒绝读取这个文件：${source.displayName}")
    }
}

/** 从 SAF Uri 组装 [ImportSource]：显示名优先用系统在 DocumentsContract 里给的名字。 */
fun importSourceOf(context: Context, uri: Uri): ImportSource {
    val displayName = runCatching { queryDisplayName(context, uri) }.getOrNull()
        ?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
        ?: "unknown.epub"
    return ImportSource(
        reference = uri.toString(),
        displayName = displayName,
        sizeBytes = runCatching { querySize(context, uri) }.getOrNull(),
    )
}

private fun queryDisplayName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }

private fun querySize(context: Context, uri: Uri): Long? =
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
        if (index >= 0 && cursor.moveToFirst()) cursor.getLong(index) else null
    }
