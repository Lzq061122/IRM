package com.irm.fixtures

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * IRM-004 固定语料完整性校验。
 *
 * 读取 MANIFEST.json（由 tools/ 生成），对其中每个 fixture 做：
 *  1. 文件存在；
 *  2. SHA-256 与清单一致（回归保护：内容改动必须重新生成清单）；
 *  3. 按 category 做结构校验：合法 EPUB 的 mimetype 合规、损坏样本确实损坏、
 *     fixed-layout 确实带预分页标记。
 *
 * 测试运行时通过系统属性 irm.fixtures.root 拿到 test-fixtures 根目录
 * （见本模块 build.gradle.kts）。
 */
class FixtureIntegrityTest {

    private val root: File = run {
        val p = System.getProperty("irm.fixtures.root")
        File(if (p.isNullOrBlank()) "." else p)
    }

    private val manifest: JsonObject = Json.parseToJsonElement(
        File(root, "MANIFEST.json").readText(Charsets.UTF_8),
    ).jsonObject

    private val fixtures: List<JsonObject> =
        (manifest["fixtures"] as JsonArray).map { it.jsonObject }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buf = ByteArray(8192)
            var n: Int
            while (fis.read(buf).also { n = it } != -1) md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun manifestNotEmpty() {
        assertTrue("MANIFEST.json 应至少列出一个 fixture", fixtures.isNotEmpty())
    }

    @Test
    fun everyFixtureExistsAndHashMatches() {
        for (f in fixtures) {
            val rel = f["path"]!!.jsonPrimitive.content
            val file = File(root, rel)
            assertTrue("fixture 缺失: $rel", file.exists())
            assertTrue("fixture 不是文件: $rel", file.isFile)
            val expected = f["sha256"]!!.jsonPrimitive.content
            assertEquals("SHA-256 不匹配，需重新运行 tools 生成: $rel", expected, sha256(file))
        }
    }

    @Test
    fun structuralChecksByCategory() {
        for (f in fixtures) {
            val cat = f["category"]!!.jsonPrimitive.content
            val rel = f["path"]!!.jsonPrimitive.content
            val file = File(root, rel)
            when (cat) {
                "epub3", "epub2" -> checkValidEpub(file, expectFixedLayout = false)
                "fixed-layout" -> checkFixedLayout(file)
                "corrupt-mimetype-wrong" -> {
                    val z = ZipFile(file)
                    val mt = z.readEntryText("mimetype")
                    assertTrue(
                        "corrupt-mimetype-wrong 的 mimetype 应为非 epub 内容，实际=$mt",
                        mt != "application/epub+zip",
                    )
                }
                "corrupt-mimetype-not-first" -> {
                    val z = ZipFile(file)
                    val first = z.entries().nextElement().name
                    assertTrue(
                        "corrupt-mimetype-not-first 的首个条目不应是 mimetype，实际=$first",
                        first != "mimetype",
                    )
                }
                "corrupt-missing-container" -> {
                    val z = ZipFile(file)
                    assertFalse(
                        "corrupt-missing-container 不应含 META-INF/container.xml",
                        z.hasEntry("META-INF/container.xml"),
                    )
                }
                "corrupt-opf-broken" -> {
                    val z = ZipFile(file)
                    val opfPath = containerRootfile(z)
                    val opfBytes = z.readEntryBytes(opfPath)
                    // 解析应失败：OPF 不是合法 XML
                    try {
                        parseXml(opfBytes)
                        fail("corrupt-opf-broken 的 OPF 应无法解析为合法 XML")
                    } catch (_: Exception) {
                        // 期望抛异常
                    }
                }
                "corrupt-spine-missing" -> {
                    val z = ZipFile(file)
                    val opfPath = containerRootfile(z)
                    val doc = parseXml(z.readEntryBytes(opfPath))
                    val manifestItems = findElements(doc, "item")
                    val hrefs = manifestItems.mapNotNull { attr(it, "href") }.toSet()
                    val idrefs = findElements(doc, "itemref").mapNotNull { attr(it, "idref") }
                    val ids = manifestItems.mapNotNull { attr(it, "id") }.toSet()
                    // spine 的 idref 都要能在 manifest 找到
                    for (idref in idrefs) {
                        assertTrue("spine 的 idref=$idref 不在 manifest 中", idref in ids)
                    }
                    // manifest 声明了资源，但应至少有一个是悬空的（zip 中不存在）
                    val missing = hrefs.map { resolveHref(opfPath, it) }.filter { !z.hasEntry(it) }
                    assertTrue(
                        "corrupt-spine-missing 应存在悬空资源，但 manifest 全部资源均在 zip 中（fixture 退化）",
                        missing.isNotEmpty(),
                    )
                }
                "nlp-golden" -> {
                    // 内容一致性由 NlpGoldenConsistencyTest 覆盖，此处仅确认存在（上一测试已做）
                }
                else -> fail("未识别的 category: $cat")
            }
        }
    }

    // ---- 合法 EPUB 校验 ----

    private fun checkValidEpub(file: File, expectFixedLayout: Boolean) {
        val z = ZipFile(file)
        val names = z.entries().toList().map { it.name }
        assertEquals("mimetype 必须是压缩包首个条目", "mimetype", names.first())
        val mtEntry = z.getEntry("mimetype")
        assertNotNull("缺少 mimetype 条目", mtEntry)
        assertEquals("mimetype 必须不压缩 (STORED)", ZipEntry.STORED, mtEntry.method)
        assertEquals(
            "mimetype 内容应为 application/epub+zip",
            "application/epub+zip",
            z.readEntryText("mimetype"),
        )
        assertTrue("缺少 META-INF/container.xml", z.hasEntry("META-INF/container.xml"))

        val opfPath = containerRootfile(z)
        val doc = parseXml(z.readEntryBytes(opfPath))

        // spine 的 idref 都要能在 manifest 解析到
        val manifestItems = findElements(doc, "item")
        val ids = manifestItems.mapNotNull { attr(it, "id") }.toSet()
        val idrefs = findElements(doc, "itemref").mapNotNull { attr(it, "idref") }
        for (idref in idrefs) {
            assertTrue("spine 的 idref=$idref 未在 manifest 中声明", idref in ids)
        }
        // manifest 声明的每个资源都应在 zip 中存在
        for (item in manifestItems) {
            val href = attr(item, "href") ?: continue
            val resolved = resolveHref(opfPath, href)
            assertTrue("manifest 资源缺失: $resolved", z.hasEntry(resolved))
        }

        if (expectFixedLayout) {
            val opfText = z.readEntryText(opfPath)
            assertTrue(
                "fixed-layout 应带 rendition:layout=pre-paginated 标记",
                opfText.contains("rendition:layout") && opfText.contains("pre-paginated"),
            )
        }
    }

    private fun checkFixedLayout(file: File) {
        // fixed-layout 本身应是结构合法的 EPUB，只是带预分页标记；读者应据该标记拒绝。
        checkValidEpub(file, expectFixedLayout = true)
    }

    // ---- zip / xml 辅助 ----

    private fun ZipFile.hasEntry(name: String): Boolean = getEntry(name) != null

    private fun ZipFile.readEntryText(name: String): String =
        getInputStream(getEntry(name)).bufferedReader(Charsets.UTF_8).readText()

    private fun ZipFile.readEntryBytes(name: String): ByteArray =
        getInputStream(getEntry(name)).readBytes()

    private fun containerRootfile(z: ZipFile): String {
        val doc = parseXml(z.readEntryBytes("META-INF/container.xml"))
        for (el in findElements(doc, "rootfile")) {
            val fp = attr(el, "full-path")
            if (fp != null) return fp
        }
        throw AssertionError("container.xml 中找不到 rootfile/full-path")
    }

    private fun resolveHref(opfPath: String, href: String): String {
        val parent = File(opfPath).parent ?: ""
        return if (parent.isBlank()) href else "$parent/$href"
    }

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        val builder = factory.newDocumentBuilder()
        return builder.parse(ByteArrayInputStream(bytes))
    }

    private fun findElements(node: org.w3c.dom.Node, localName: String): List<org.w3c.dom.Element> {
        val out = mutableListOf<org.w3c.dom.Element>()
        fun walk(n: org.w3c.dom.Node) {
            if (n is org.w3c.dom.Element && n.localName == localName) out.add(n)
            val kids = n.childNodes
            for (i in 0 until kids.length) walk(kids.item(i))
        }
        walk(node)
        return out
    }

    private fun attr(el: org.w3c.dom.Element, name: String): String? = el.getAttribute(name).takeIf { it.isNotEmpty() }
}
