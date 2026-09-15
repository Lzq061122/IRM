package com.irm.irm.feature.vocabulary_import

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.irm.domain.model.ImportPreview
import com.irm.domain.model.VocabularyImportSource
import com.irm.domain.model.VocabularyList
import com.irm.irm.R
import com.irm.irm.data.vocabulary.VocabularyListImporter

@Composable
fun VocabularyImportRoute(
    repository: VocabularyListImporter,
    modifier: Modifier = Modifier,
) {
    val application = LocalContext.current.applicationContext as android.app.Application
    val factory = remember(application, repository) { vocabularyViewModelFactory(application, repository) }
    val viewModel: VocabularyImportViewModel = viewModel(factory = factory)

    val context = LocalContext.current
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.preview(sourceFromUri(uri))
    }

    VocabularyImportScreen(
        viewModel = viewModel,
        onPickFile = { pickFile.launch(arrayOf("text/csv", "text/tab-separated-values", "text/plain", "*/*")) },
        modifier = modifier,
    )
}

private fun sourceFromUri(uri: Uri): VocabularyImportSource {
    val name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "vocab.csv"
    val delimiter = when {
        name.endsWith(".tsv", ignoreCase = true) -> '\t'
        name.endsWith(".csv", ignoreCase = true) -> ','
        else -> null
    }
    return VocabularyImportSource(reference = uri.toString(), displayName = name, detectedDelimiter = delimiter)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabularyImportScreen(
    viewModel: VocabularyImportViewModel,
    onPickFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview by viewModel.preview.collectAsState()
    val lists by viewModel.lists.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val message by viewModel.message.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        val current = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(current.text)
        viewModel.consumeMessage()
    }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.vocab_title)) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 帮助
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.vocab_help_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.vocab_help_body),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            // 操作
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPickFile, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.vocab_action_pick))
                }
                OutlinedButton(onClick = viewModel::loadTemplate, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.vocab_action_template))
                }
            }

            // 预览
            preview?.let { PreviewCard(it, busy, viewModel) }

            // 已导入列表
            Text(stringResource(R.string.vocab_lists_title), style = MaterialTheme.typography.titleSmall)
            if (lists.isEmpty()) {
                Text(stringResource(R.string.vocab_no_lists), style = MaterialTheme.typography.bodySmall)
            } else {
                lists.forEach { list -> ListCard(list, viewModel) }
            }
        }

        if (busy) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun PreviewCard(preview: ImportPreview, busy: Boolean, viewModel: VocabularyImportViewModel) {
    var name by remember(preview.previewId) { mutableStateOf("") }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.vocab_preview_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.vocab_total_lines, preview.totalLines))
            Text(stringResource(R.string.vocab_valid_count, preview.validCount))
            Text(stringResource(R.string.vocab_dup_count, preview.duplicateCount))
            Text(stringResource(R.string.vocab_rejected_count, preview.rejected.size))

            if (preview.hasBom) {
                Text(stringResource(R.string.vocab_bom_warning), color = MaterialTheme.colorScheme.tertiary)
            }
            if (!preview.encodingOk) {
                Text(stringResource(R.string.vocab_encoding_error), color = MaterialTheme.colorScheme.error)
            }

            if (preview.rejected.isNotEmpty()) {
                Text(stringResource(R.string.vocab_rejected_title), style = MaterialTheme.typography.labelMedium)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(preview.rejected, key = { "${it.lineNumber}:${it.reason}" }) { row ->
                        Text(
                            "L${row.lineNumber} · ${row.reason}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.vocab_name_hint)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
            )
            Button(
                onClick = { viewModel.commit(name) },
                enabled = !busy && preview.encodingOk && preview.validCount > 0,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.vocab_commit))
            }
        }
    }
}

@Composable
private fun ListCard(list: VocabularyList, viewModel: VocabularyImportViewModel) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(list.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (list.enabled) stringResource(R.string.vocab_enabled) else stringResource(R.string.vocab_disabled),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = list.enabled, onCheckedChange = { viewModel.toggleEnabled(list) })
            TextButton(onClick = { viewModel.deleteList(list) }) {
                Text(stringResource(R.string.vocab_delete))
            }
        }
    }
}

private fun vocabularyViewModelFactory(
    application: android.app.Application,
    repository: VocabularyListImporter,
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == VocabularyImportViewModel::class.java) { "未知的 ViewModel: $modelClass" }
        return VocabularyImportViewModel(application, repository) as T
    }
}
