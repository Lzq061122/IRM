package com.irm.irm.data.chapter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication

/**
 * [ChapterResourceReader] 的 Readium 实现（IRM-009 的 reader 适配层）。
 *
 * 这是**唯一**允许出现 `org.readium.*` 的地方：把 Readium 的 `Publication` 翻译成
 * [ChapterResourceReader] 的字节读取，[DefaultChapterTextExtractor] 因此保持可纯 JVM 单测。
 *
 * 与 [com.irm.irm.reader.readium.importer.ReadiumPublicationInspector] 共用同一套约束：
 * 只用 3.0.0 现行 API（`Streamer` / `FileAsset` 是 ERROR 级废弃），不申请 INTERNET。
 */
class ReadiumChapterResourceReader(
    private val publication: Publication,
) : ChapterResourceReader {

    override suspend fun read(spineIndex: Int, resourceHref: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val link = resolveLink(spineIndex, resourceHref) ?: return@withContext null
            val resource = publication.get(link) ?: return@withContext null
            try {
                resource.read().getOrNull()
            } finally {
                // 不关会漏掉容器里的 fd / 解压流，长书逐章抽取时能吃掉几百个句柄。
                runCatching { resource.close() }
            }
        }

    /**
     * 定位 spine 条目：**只认 href，绝不用 spineIndex 兜底**。
     *
     * 为什么不做 index 兜底（2026-09-15 插桩实测抓到）：href 失配时用 index 也能取到一个"能读的"资源，
     * 于是"这一章读不到"被伪装成 OK，读到的其实是**另一章的文本**——
     * 静默读错资源比直接失败危险得多，会把词证据挂到错误的章节上。
     *
     * href 是稳定身份（ADR-0003），且导入时存的 `resourceHref` 就来自同一个 `link.href`，
     * 因此精确匹配是主路径；带 `/` 边界的后缀匹配只用来吸收绝对/相对两种写法。
     */
    private fun resolveLink(spineIndex: Int, resourceHref: String): org.readium.r2.shared.publication.Link? {
        val order = publication.readingOrder
        order.firstOrNull { it.href.toString() == resourceHref }?.let { return it }
        val suffix = if (resourceHref.startsWith("/")) resourceHref else "/$resourceHref"
        order.firstOrNull { it.href.toString().endsWith(suffix) }?.let { return it }
        return order.firstOrNull { it.href.toString() == resourceHref.trimStart('/') }
    }
}
