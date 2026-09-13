package com.irm.irm.spike

import java.security.MessageDigest

/**
 * 真值表副本的**钉子**：把 `spikes/.../corpus` 下真源 sha256 固化在这里。
 *
 * 为什么需要它：设备上的 Activity 只能读 `app/src/debug/assets/irm005/` 下的副本
 * （这是上一轮已确认、编排层已接受现状的妥协）。副本和真源一旦漂移，设备上跑出来的
 * 准确率就是拿错真值表算的 —— 会得到一个"看起来正常"的数字。
 *
 * 防线是双向的：
 * - **设备上**：[verify] 在 SpikeActivity 启动时算实际加载内容的 sha256，不匹配就
 *   [TruthPinMismatchException]，由调用方硬失败并打明确日志，绝不静默继续。
 * - **本机**：`Irm005AccountingTest` 断言这两个钉子等于 corpus 真源的当前 sha256，
 *   真源一改，单测立刻红，逼着重新钉。
 *
 * 本文件**纯 JVM**（不引用 android.*），否则本机单测无法复核。
 */
object Irm005TruthPins {

    /** `spikes/readium-word-interaction/corpus/expected-words.json`（64 条，三本书）。 */
    const val BASELINE_SHA256 = "3ea6c7abeb96fa70f1b399f7084be2044bf716ea12aff9e1c466aa37045a0c5a"
    const val BASELINE_WORD_COUNT = 64

    /** `spikes/readium-word-interaction/corpus/synthetic/expected-words-synthetic.json`（36 条）。 */
    const val SYNTHETIC_SHA256 = "60d2fb1189441e47535ce910efe09248c5a6eba02bdedbf5576d32a48cc3b846"
    const val SYNTHETIC_WORD_COUNT = 36

    /** assets 里 baseline 副本的路径；synthetic 是 srcDir 直挂，不存在副本问题。 */
    const val BASELINE_ASSET = "irm005/expected-words.json"

    const val SYNTHETIC_ASSET = "expected-words-synthetic.json"

    class TruthPinMismatchException(message: String) : IllegalStateException(message)

    /**
     * 校验实际加载到的真值表内容。
     *
     * @param which 用于日志的名字（"baseline" / "synthetic"）
     * @param content 设备上实际读到的文本
     * @throws TruthPinMismatchException sha256 与钉子不一致
     */
    fun verify(which: String, content: String) {
        val actual = sha256(content)
        val expected = expectedSha256(which)
        val expectedCount = expectedWordCount(which)
        val parsed = runCatching { ExpectedWordsParser.parse(content) }.getOrNull()
        val problems = ArrayList<String>()
        if (actual != expected) {
            problems += "sha256 不一致(实际=$actual 钉子=$expected)"
        }
        if (parsed == null) {
            problems += "解析失败"
        } else if (parsed.totalCount != expectedCount) {
            problems += "条数不一致(实际=${parsed.totalCount} 钉子=$expectedCount)"
        }
        if (problems.isNotEmpty()) {
            throw TruthPinMismatchException(
                "真值表[$which]与钉子不符：${problems.joinToString("；")}。" +
                    "设备用的是 app/src/debug/assets 下的副本，副本与 spikes/.../corpus 真源已漂移，" +
                    "继续跑只会得到一个看似正常的准确率 —— 已硬失败。" +
                    "修复：重新同步副本并更新 Irm005TruthPins。",
            )
        }
    }

    fun sha256(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun expectedSha256(which: String): String = when (which) {
        "baseline" -> BASELINE_SHA256
        "synthetic" -> SYNTHETIC_SHA256
        else -> throw TruthPinMismatchException("未知真值表标识：$which")
    }

    private fun expectedWordCount(which: String): Int = when (which) {
        "baseline" -> BASELINE_WORD_COUNT
        "synthetic" -> SYNTHETIC_WORD_COUNT
        else -> throw TruthPinMismatchException("未知真值表标识：$which")
    }
}
