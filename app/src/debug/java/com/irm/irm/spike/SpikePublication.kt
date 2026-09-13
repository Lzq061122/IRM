package com.irm.irm.spike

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
 * IRM-005 R1：按 Readium **3.0.0** 的现行 API 打开出版物。
 *
 * 刻意避开的废弃 API（用了会直接编译失败，level=ERROR）：
 * - `org.readium.r2.streamer.Streamer`
 * - `org.readium.r2.shared.publication.asset.FileAsset`
 *
 * 现行链路：AssetRetriever -> DefaultPublicationParser -> PublicationOpener.open()。
 * PDF 不碰，所以 pdfFactory 传 null。
 */
object SpikePublication {

    suspend fun open(context: Context, epubFile: File): Result<Publication> =
        withContext(Dispatchers.IO) {
            val httpClient = DefaultHttpClient()
            val assetRetriever = AssetRetriever(context.contentResolver, httpClient)

            val assetResult = assetRetriever.retrieve(epubFile)
            val asset = assetResult.getOrNull()
                ?: return@withContext Result.failure(
                    IllegalStateException("AssetRetriever.retrieve 失败: ${assetResult.failureOrNull()}"),
                )

            val parser = DefaultPublicationParser(context, httpClient, assetRetriever, null)
            val opener = PublicationOpener(parser)

            val openResult = opener.open(asset, null, false)
            val publication = openResult.getOrNull()
                ?: return@withContext Result.failure(
                    IllegalStateException("PublicationOpener.open 失败: ${openResult.failureOrNull()}"),
                )

            Result.success(publication)
        }
}
