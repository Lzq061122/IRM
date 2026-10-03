package com.irm.irm.reader.readium.navigator

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/**
 * 打开 EPUB 并**持有** Readium [Publication]（IRM-007）。
 *
 * 与 IRM-006 的 [com.irm.irm.reader.readium.importer.ReadiumPublicationInspector] 刻意分开：
 * 检视只要元数据，检完就把 Publication 丢了；阅读必须让它活着交给 navigator。
 * 两条路径的打开参数保持一致（同一个 httpClient / assetRetriever / parser 组合），
 * 否则会出现"能导入却打不开"这种自相矛盾的状态。
 */
class ReadiumPublicationOpener(private val context: Context) {

    /** 必须在 IO 线程：解容器与解析 OPF 都是文件读。 */
    suspend fun open(file: File): OpenedPublication = withContext(Dispatchers.IO) {
        if (!file.exists()) {
            return@withContext OpenedPublication.Failed("书籍文件不存在：${file.name}")
        }

        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(context.contentResolver, httpClient)

        val asset = assetRetriever.retrieve(file).getOrNull()
            ?: return@withContext OpenedPublication.Failed("无法识别为 EPUB：${file.name}")

        val parser = DefaultPublicationParser(context, httpClient, assetRetriever, null)
        val publication = PublicationOpener(parser).open(asset, null, false).getOrNull()
            ?: return@withContext OpenedPublication.Failed("EPUB 打开失败：${file.name}")

        OpenedPublication.Ok(publication)
    }
}

sealed interface OpenedPublication {
    data class Ok(val publication: Publication) : OpenedPublication
    data class Failed(val message: String) : OpenedPublication
}
