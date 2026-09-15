package com.irm.irm.data.vocabulary

import com.irm.domain.model.VocabularyImportSource
import java.io.InputStream

/**
 * 打开词表来源流（IRM-012）。
 *
 * 刻意只返回 `java.io.InputStream`、不含任何 Android 类型，
 * 因此 [VocabularyListImporter] 的编排逻辑能在 `app/src/test` 用假实现跑通——
 * 与 `ImportSourceOpener`（IRM-006）同一条边界规矩。
 * 返回流由调用方用 `use {}` 关闭。
 */
fun interface VocabularySourceOpener {
    fun open(source: VocabularyImportSource): InputStream
}
