package com.irm.textprocessing.extraction

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-002 / iron-rules §二 纯度门禁镜像：扫描 core:text-processing 主源码，
 * 确认不引用 android.* / androidx.* / org.readium.* / com.irm.irm.* /
 * kotlinx.coroutines.android（ADR-0002 / ADR-0009 §3-A）。
 *
 * 这是"纯度靠测试固化"的硬保证——若有人把 Readium/Android 类型引进纯 Kotlin 内核，
 * 本测试会立即红，而不是等到真机才暴露。
 */
class TextProcessingPurityTest {

    private val forbiddenImportPrefixes = listOf(
        "android.",
        "androidx.",
        "org.readium.",
        "com.irm.irm.",
        "kotlinx.coroutines.android",
    )

    @Test
    fun `text-processing 源码不引用平台类型`() {
        val root = File("src/main/kotlin")
        assertTrue("找不到 text-processing 源码目录：${root.absolutePath}", root.isDirectory)

        val violations = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { index, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("import ")) return@mapIndexedNotNull null
                    val fq = trimmed.removePrefix("import ").removeSuffix(".*").trim()
                    val hit = forbiddenImportPrefixes.firstOrNull { fq.startsWith(it) }
                    hit?.let { "${file.path}:${index + 1} → import $fq" }
                }
            }
            .toList()

        assertTrue(
            "core:text-processing 不得依赖 Android/Readium：\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }
}
