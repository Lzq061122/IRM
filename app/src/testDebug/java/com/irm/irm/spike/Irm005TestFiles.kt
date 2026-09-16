package com.irm.irm.spike

import java.io.File
import java.security.MessageDigest

/**
 * 本机 unit test 读取真源的辅助。
 *
 * 为什么要一路向上找：Gradle 的 test worker 工作目录不保证是仓库根，
 * 写死相对路径会在不同触发方式下表现不一致；这里显式从 `user.dir` 逐层向上找，
 * 找不到就抛明确错误（而不是返回一个空字符串让断言"恰好通过"）。
 */
object Irm005TestFiles {

    const val CORPUS_BASELINE = "spikes/readium-word-interaction/corpus/expected-words.json"
    const val CORPUS_SYNTHETIC = "spikes/readium-word-interaction/corpus/synthetic/expected-words-synthetic.json"
    const val DEBUG_ASSET_COPY = "app/src/debug/assets/irm005/expected-words.json"

    /** V01 的独立正文 oracle（唯一落点是 debug assets；生成器在 corpus/build_oracle.py）。 */
    const val ORACLE_ASSET = "app/src/debug/assets/irm005/irm005-oracle.json"

    fun read(repoRelativePath: String): String {
        val file = locate(repoRelativePath)
        return file.readText(Charsets.UTF_8)
    }

    fun readOrNull(repoRelativePath: String): String? {
        val file = repoRootOrNull()?.let { File(it, repoRelativePath) }
        val stripped = repoRootOrNull()?.let { File(it, repoRelativePath.removePrefix("app/")) }
        return listOfNotNull(file, stripped).firstOrNull { it.isFile }?.readText(Charsets.UTF_8)
    }

    /**
     * Gradle 的 Test task 默认工作目录是**模块目录**（实测 `E:\IRM\app`），而不是仓库根。
     * 这里从 user.dir 逐层向上找，既能适应 `--project-dir` 变化，也不会因为写死 `../`
     * 而在一个恰好存在同名路径的地方取到假文件。
     */
    private fun locate(repoRelativePath: String): File {
        val root = repoRootOrNull()
            ?: error("从 ${File(".").absolutePath} 向上 6 层都找不到 $repoRelativePath，仓库结构被改了？")
        val file = File(root, repoRelativePath)
        check(file.isFile) { "找不到真源文件：${file.absolutePath}" }
        return file
    }

    private fun repoRootOrNull(): File? {
        var dir = File(System.getProperty("user.dir") ?: return null).absoluteFile
        repeat(6) {
            if (File(dir, CORPUS_BASELINE).isFile) return dir
            dir = dir.parentFile ?: return null
        }
        return null
    }

    fun sha256(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
