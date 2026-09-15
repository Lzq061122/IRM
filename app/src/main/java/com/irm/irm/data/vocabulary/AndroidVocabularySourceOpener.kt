package com.irm.irm.data.vocabulary

import android.content.Context
import android.net.Uri
import com.irm.domain.model.VocabularyImportSource
import java.io.IOException
import java.io.InputStream

/**
 * [VocabularySourceOpener] 的 Android 实现（IRM-012）。
 *
 * 来源是 SAF 选中的文档（[android.net.Uri]）——domain 不引用 Android，故用不透明引用字符串。
 * 额外支持 `asset:` 前缀：从应用 assets 读取（"使用示例模板"按钮借此把内置模板当来源导入，
 * 满足 DoD 的"提供示例模板"）。
 */
class AndroidVocabularySourceOpener(private val context: Context) : VocabularySourceOpener {

    override fun open(source: VocabularyImportSource): InputStream {
        val ref = source.reference
        if (ref.startsWith("asset:")) {
            return context.assets.open(ref.removePrefix("asset:"))
        }
        val uri = Uri.parse(ref)
        return context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开词表来源：$ref")
    }
}
