package com.irm.irm.reader.readium.importer

import android.content.Context
import com.irm.domain.model.DrmStatus
import com.irm.domain.model.ImportErrorCode
import com.irm.domain.model.ImportRejection
import com.irm.domain.model.LayoutType
import com.irm.irm.data.publication.ChapterDraft
import com.irm.irm.data.publication.CoverDraft
import com.irm.irm.data.publication.InspectionOutcome
import com.irm.irm.data.publication.PublicationInspection
import com.irm.irm.data.publication.PublicationInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.presentation.presentation
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File
import java.util.zip.ZipFile

/**
 * 用 Readium 3.0.0 校验 EPUB 并抽取元数据（IRM-006）。
 *
 * 与 IRM-005 [com.irm.irm.spike.SpikePublication] 的共用约束：
 * - 只用现行 API，`Streamer` / `FileAsset` 在 3.0.0 是 `@Deprecated(level = ERROR)`；
 * - 全程不申请 INTERNET：资源经 WebViewAssetLoader 走虚拟源。
 *
 * 错误码分工（"损坏书给具体错误"是验收项，不能一律 UNKNOWN）：
 * - `CONTAINER`：连压缩包都认不出来（mimetype 不对 / 不是 zip）；
 * - `PACKAGE`：能解压，但 OPF/容器元数据解析失败；
 * - `RESOURCE`：spine 引用的资源在容器里不存在；
 * - `DRM`：检出 DRM 标记（先于 Readium 打开，好给出更具体的原因）。
 */
class ReadiumPublicationInspector(
    private val context: Context,
) : PublicationInspector {

    override suspend fun inspect(file: File): InspectionOutcome = withContext(Dispatchers.IO) {
        val drm = detectDrm(file)
        if (drm == DrmStatus.DETECTED) {
            return@withContext InspectionOutcome.Failed(
                ImportRejection(ImportErrorCode.DRM, "这本书受 DRM 保护，IRM 无法打开"),
            )
        }

        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(context.contentResolver, httpClient)

        val asset = assetRetriever.retrieve(file).getOrNull()
            ?: return@withContext InspectionOutcome.Failed(
                ImportRejection(ImportErrorCode.CONTAINER, "无法识别为 EPUB 压缩包（mimetype 或结构不正确）"),
            )

        val parser = DefaultPublicationParser(context, httpClient, assetRetriever, null)
        val publication = PublicationOpener(parser).open(asset, null, false).getOrNull()
            ?: return@withContext InspectionOutcome.Failed(
                ImportRejection(ImportErrorCode.PACKAGE, "EPUB 包内元数据（OPF）解析失败"),
            )

        val chapters = try {
            readSpine(publication)
        } catch (t: Throwable) {
            return@withContext InspectionOutcome.Failed(
                ImportRejection(ImportErrorCode.RESOURCE, "读取章节列表失败：${t.message ?: t.javaClass.simpleName}"),
            )
        }
        if (chapters.isEmpty()) {
            return@withContext InspectionOutcome.Failed(
                ImportRejection(ImportErrorCode.SPINE, "这本书的 spine 为空，没有可阅读的章节"),
            )
        }
        val missing = findMissingResource(publication, chapters)
        if (missing != null) {
            return@withContext InspectionOutcome.Failed(
                ImportRejection(
                    ImportErrorCode.RESOURCE,
                    "spine 中引用的资源缺失：${missing.resourceHref}",
                ),
            )
        }

        InspectionOutcome.Ok(
            PublicationInspection(
                title = publication.metadata.title.orEmpty(),
                authors = publication.metadata.authors.mapNotNull { it.name?.takeIf(String::isNotBlank) },
                language = normalizeLanguage(publication.metadata.languages.firstOrNull()),
                layout = layoutOf(publication),
                drm = drm,
                chapters = chapters,
                cover = readCover(publication),
            ),
        )
    }

    /**
     * 逐条检查 spine 引用的资源是否真的在容器里，返回第一个缺失的章节。
     *
     * 不能省：Readium 解析 OPF 时只记链接，不校验文件是否存在，
     * 少了这一步 "spine 引用了不存在的 chapter2.xhtml" 的书会被判成合法书。
     */
    private suspend fun findMissingResource(
        publication: Publication,
        chapters: List<ChapterDraft>,
    ): ChapterDraft? {
        for (chapter in chapters) {
            val link = publication.readingOrder.getOrNull(chapter.spineIndex) ?: return chapter
            if (!resourceExists(publication, link)) return chapter
        }
        return null
    }

    private suspend fun resourceExists(publication: Publication, link: Link): Boolean {
        val resource = publication.get(link) ?: return false
        return try {
            resource.read().getOrNull() != null
        } finally {
            runCatching { resource.close() }
        }
    }

    private fun readSpine(publication: Publication): List<ChapterDraft> =
        publication.readingOrder.mapIndexedNotNull { index, link ->
            val href = link.href.toString().takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            ChapterDraft(
                spineIndex = index,
                resourceHref = href,
                title = link.title,
                mediaType = link.mediaType?.toString() ?: DEFAULT_SPINE_MEDIA_TYPE,
            )
        }

    /**
     * 封面缺失只影响展示，任何异常都吞掉返回 null，不让一本书因为封面导不进来。
     *
     * 必须自己读原始字节，不能用 `Publication.cover()`：3.0.0 里只有 **PDF 解析器**
     * 注册了 `InMemoryCoverService`（见 r2-streamer 源码 `parser/pdf/PdfParser.kt`），
     * EPUB 走 `cover()` 恒为 null——封面会永远拿不到。
     *
     * 取链接用 `linkWithRel("cover")` 而不是 `coverLink`：后者在 3.0.0 已废弃到
     * `DeprecationLevel.ERROR`，但前者的语义完全一样且未废弃。
     */
    private suspend fun readCover(publication: Publication): CoverDraft? {
        val link = publication.linkWithRel("cover") ?: return null
        val bytes = readBytes(publication, link) ?: return null
        if (bytes.isEmpty() || bytes.size > MAX_COVER_BYTES) return null
        return CoverDraft(bytes = bytes, extension = extensionOf(link.mediaType))
    }

    private suspend fun readBytes(publication: Publication, link: Link): ByteArray? {
        val resource = publication.get(link) ?: return null
        return try {
            resource.read().getOrNull()
        } finally {
            runCatching { resource.close() }
        }
    }

    /** `MediaType.fileExtension` 在 3.0.0 已废弃（推荐 sniff Format），这里只用到一小撮图片类型。 */
    private fun extensionOf(mediaType: org.readium.r2.shared.util.mediatype.MediaType?): String =
        when (mediaType?.toString()) {
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            else -> "jpg"
        }

    /**
     * 版式判定：EPUB 未声明 `rendition:layout` 时按规范默认重排。
     *
     * 不能让"未声明"落到 UNKNOWN——那会把所有 EPUB2（本来就没有这个 meta）
     * 全挡在门外。
     */
    private fun layoutOf(publication: Publication): LayoutType =
        when (publication.metadata.presentation.layout) {
            null -> LayoutType.REFLOWABLE
            else -> when (publication.metadata.presentation.layout!!.value) {
                "fixed", "pre-paginated" -> LayoutType.FIXED
                "reflowable" -> LayoutType.REFLOWABLE
                else -> LayoutType.UNKNOWN
            }
        }

    /**
     * DRM 标记扫描。刻意先于 Readium 打开：
     * LCP 保护的书在 Readium 侧只会报一个笼统的解析失败，先扫能给出具体原因。
     *
     * 只把 `META-INF/rights.xml`（LCP）判为 DETECTED；
     * `encryption.xml` 也用于字体混淆，单独出现不足以定罪，只标 UNKNOWN。
     */
    private fun detectDrm(file: File): DrmStatus = runCatching {
        ZipFile(file).use { zip ->
            when {
                zip.getEntry("META-INF/rights.xml") != null -> DrmStatus.DETECTED
                zip.getEntry("META-INF/encryption.xml") != null -> DrmStatus.UNKNOWN
                else -> DrmStatus.NONE
            }
        }
    }.getOrDefault(DrmStatus.UNKNOWN)

    private fun normalizeLanguage(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return UNDETERMINED
        // LanguageCode 只接受 `xx` 或 `xx-YY` 这样的 BCP 47 标签；
        // 非法值一律降级为 und，而不是硬塞 en 伪造语种。
        return if (BCP47.matches(value)) value else UNDETERMINED
    }

    private companion object {
        const val DEFAULT_SPINE_MEDIA_TYPE = "application/xhtml+xml"
        const val MAX_COVER_BYTES = 8 * 1024 * 1024
        const val UNDETERMINED = "und"
        val BCP47 = Regex("^[a-zA-Z]{2,3}(-[a-zA-Z0-9]{2,8})*$")
    }
}
