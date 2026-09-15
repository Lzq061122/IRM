package com.irm.irm

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.irm.irm.ui.IrmApp
import com.irm.irm.ui.theme.IrmTheme

/**
 * IRM 入口。
 *
 * IRM-006 之后这里多了两件事：从 Application 取依赖容器，接住"打开某本书"。
 * 真正的阅读界面是 IRM-007；现在只如实告诉用户这本书已经可以打开。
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
                        Toast.makeText(
                            this@MainActivity,
                            getString(R.string.library_msg_reader_pending, book.title),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            }
        }
    }
}
