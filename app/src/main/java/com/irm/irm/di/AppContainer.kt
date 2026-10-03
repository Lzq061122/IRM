package com.irm.irm.di

import android.content.Context
import com.irm.domain.model.Clock
import com.irm.domain.model.IrmInstant
import com.irm.domain.ports.PublicationRepository
import com.irm.irm.data.local.db.IrmDatabase
import com.irm.irm.data.local.db.IrmDatabaseFactory
import com.irm.irm.data.publication.AndroidImportSourceOpener
import com.irm.irm.data.publication.BookFileStorage
import com.irm.irm.data.publication.BookFileStorageImpl
import com.irm.irm.data.publication.BookImporter
import com.irm.irm.data.publication.BookLocalSource
import com.irm.irm.data.publication.ImportSourceOpener
import com.irm.irm.data.publication.PublicationInspector
import com.irm.irm.data.publication.PublicationRepositoryImpl
import com.irm.irm.data.publication.RoomBookLocalSource
import com.irm.irm.data.vocabulary.AndroidVocabularySourceOpener
import com.irm.irm.data.vocabulary.RoomVocabularyLocalSource
import com.irm.irm.data.vocabulary.VocabularyListImporter
import com.irm.irm.data.vocabulary.VocabularyLocalSource
import com.irm.irm.data.vocabulary.VocabularySourceOpener
import com.irm.irm.reader.readium.importer.ReadiumPublicationInspector
import com.irm.irm.reader.readium.navigator.ReadiumPublicationOpener

/**
 * 手写依赖装配（IRM-006）。
 *
 * 按规格 I2，DI 框架要等"多个实现/测试装配出现痛点"后再引入；
 * 现在只有一条实现链，一个构造参数的容器比半个 Hilt 更省事也更好追踪。
 * 全部 `by lazy`：导入 Readium 与打开数据库都不该在 App 冷启动路径上。
 */
class AppContainer(applicationContext: Context) {

    private val context = applicationContext.applicationContext

    /** 墙钟只在这里取一次——domain 侧一切时间都靠注入的 [Clock]。 */
    val clock: Clock = Clock { IrmInstant(System.currentTimeMillis()) }

    val database: IrmDatabase by lazy { IrmDatabaseFactory.create(context) }

    val bookFileStorage: BookFileStorage by lazy { BookFileStorageImpl(context) }

    val publicationInspector: PublicationInspector by lazy { ReadiumPublicationInspector(context) }

    val importSourceOpener: ImportSourceOpener by lazy { AndroidImportSourceOpener(context) }

    val bookLocalSource: BookLocalSource by lazy { RoomBookLocalSource(database) }

    val bookImporter: BookImporter by lazy {
        BookImporter(
            sourceOpener = importSourceOpener,
            storage = bookFileStorage,
            inspector = publicationInspector,
            books = bookLocalSource,
            clock = clock,
        )
    }

    // ---- IRM-007：阅读器打开通道（持有 Readium Publication，供 navigator 使用） ----

    val publicationOpener: ReadiumPublicationOpener by lazy { ReadiumPublicationOpener(context) }

    val publicationRepository: PublicationRepository by lazy {
        PublicationRepositoryImpl(
            importer = bookImporter,
            books = bookLocalSource,
            storage = bookFileStorage,
            clock = clock,
        )
    }

    // ---- IRM-012：词表导入与版本管理 ----

    val vocabularySourceOpener: VocabularySourceOpener by lazy { AndroidVocabularySourceOpener(context) }

    val vocabularyLocalSource: VocabularyLocalSource by lazy { RoomVocabularyLocalSource(database) }

    val vocabularyRepository: VocabularyListImporter by lazy {
        VocabularyListImporter(
            opener = vocabularySourceOpener,
            local = vocabularyLocalSource,
            clock = clock,
        )
    }
}
