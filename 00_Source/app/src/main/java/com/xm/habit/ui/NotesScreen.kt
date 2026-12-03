package com.xm.habit.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.DayNote
import com.xm.habit.data.Repository

/** 笔记列表：按日期倒序列出所有「习惯+日期」笔记，可进入编辑。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(repo: Repository, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) } // habitId to date

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.notes)) },
                navigationIcon = { IconButton(onClick = onBack) { Text("←") } }
            )
        }
    ) { padding ->
        val notes: List<DayNote> = repo.notes().sortedByDescending { it.date }
        Column(Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState())) {
            if (notes.isEmpty()) {
                Text(stringResource(R.string.notes_empty), style = MaterialTheme.typography.bodyMedium)
            }
            notes.forEach { n ->
                val habitName = repo.habit(n.habitId)?.name ?: n.habitId
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { editing = n.habitId to n.date }
                        .padding(vertical = 10.dp)
                ) {
                    Text("${n.date} · $habitName", style = MaterialTheme.typography.labelMedium)
                    // 笔记是最典型的「大量文字」场景：用户会写多段、列点、加粗重点。
                    // 统一走 Markdown 渲染，纯文本内容表现与原来的 Text 一致（就是一段正文），
                    // 写了语法则自动排版，不写也不会有多余符号漏出来。
                    MarkdownText(
                        n.note,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }

    editing?.let { (habitId, date) ->
        var text by remember(habitId, date) { mutableStateOf(repo.note(habitId, date) ?: "") }
        val habitName = repo.habit(habitId)?.name ?: habitId
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("$habitName · $date") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.note)) },
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.saveNote(habitId, date, text)
                    editing = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
