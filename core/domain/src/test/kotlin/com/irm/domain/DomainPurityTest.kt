package com.irm.domain

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IRM-002 验收项："依赖检查证明 domain 可 JVM 单测"。
 *
 * domain 若混入 Android/Compose/Room/Readium 类型，
 * 就会把 ADR-0002 的分层约束变成一句空话，因此用测试把约束固化。
 */
class DomainPurityTest {

    private val forbiddenImportPrefixes = listOf(
        "android.",
        "androidx.",
        "org.readium.",
        "com.irm.irm.",
        "kotlinx.coroutines.android",
    )

    private val forbiddenBuildTokens = listOf(
        "com.android.application",
        "com.android.library",
        "libs.androidx",
        "libs.readium",
        "libs.room",
        "libs.compose",
    )

    @Test
    fun `domain 源码不引用平台类型`() {
        val root = File("src/main/kotlin")
        assertTrue("找不到 domain 源码目录：${root.absolutePath}", root.isDirectory)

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
            "domain 不得依赖 Android/Compose/Room/Readium：\n${violations.joinToString("\n")}",
            violations.isEmpty(),
        )
    }

    @Test
    fun `domain 构建脚本不引入平台插件与依赖`() {
        val buildFile = File("build.gradle.kts")
        assertTrue("找不到 domain 构建脚本：${buildFile.absolutePath}", buildFile.isFile)

        val text = buildFile.readText()
        val hits = forbiddenBuildTokens.filter { text.contains(it) }
        assertTrue(
            "domain 构建脚本不得包含：${hits.joinToString()}",
            hits.isEmpty(),
        )
    }
}
