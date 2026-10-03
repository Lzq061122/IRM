package com.irm.irm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.irm.irm.feature.reader.ReaderActivity
import com.irm.irm.ui.IrmApp
import com.irm.irm.ui.theme.IrmTheme

/**
 * IRM 入口。
 *
 * IRM-006 之后这里多了两件事：从 Application 取依赖容器，接住"打开某本书"。
 * IRM-007：打开书改为真正进入阅读器（不再只是 Toast 说明"阅读器未实现"）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = (application as IrmApplication).container.publicationRepository
        val vocabularyRepository = (application as IrmApplication).container.vocabularyRepository

        setContent {
            IrmTheme {
                IrmApp(
                    repository = repository,
                    vocabularyRepository = vocabularyRepository,
                    onOpenBook = { book ->
                        startActivity(ReaderActivity.createIntent(this@MainActivity, book.id))
                    },
                )
            }
        }
    }
}
