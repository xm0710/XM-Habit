package com.xm.habit.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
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
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.core.os.LocaleListCompat
import com.xm.habit.R
import com.xm.habit.data.ImportExport
import com.xm.habit.data.Repository

private const val SUB_HABITS = "manage_habits"
private const val SUB_THEMES = "themes"
private const val SUB_WEEKSTART = "week_start"
private const val SUB_LANGUAGE = "language"
private const val SUB_REMINDERS = "reminders"
private const val SUB_DATA = "data"
private const val SUB_WIDGETS = "widgets"
private const val SUB_ABOUT = "about"
private const val SUB_NOTES = "notes"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(repo: Repository, onEditHabit: (String?) -> Unit, onOpenNotes: () -> Unit) {
    val version by repo.version.collectAsState()
    var sub by remember { mutableStateOf<String?>(null) }

    val entries = listOf(
        SUB_HABITS to R.string.manage_habits,
        SUB_THEMES to R.string.themes,
        SUB_WEEKSTART to R.string.week_start,
        SUB_LANGUAGE to R.string.language,
        SUB_REMINDERS to R.string.reminders,
        SUB_DATA to R.string.data,
        SUB_WIDGETS to R.string.widgets,
        SUB_NOTES to R.string.notes,
        SUB_ABOUT to R.string.about
    )

    if (sub == SUB_NOTES) {
        onOpenNotes()
        sub = null
    }

    if (sub != null) {
        val titleRes = entries.firstOrNull { it.first == sub }?.second ?: R.string.settings
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text(stringResource(titleRes)) },
                    navigationIcon = { IconButton(onClick = { sub = null }) { Text("←") } }
                )
            }
        ) { padding ->
            Column(Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState())) {
                when (sub) {
                    SUB_HABITS -> ManageHabits(repo, onEditHabit)
                    SUB_THEMES -> Themes(repo)
                    SUB_WEEKSTART -> WeekStart()
                    SUB_LANGUAGE -> Language(repo)
                    SUB_REMINDERS -> Reminders(repo)
                    SUB_DATA -> DataPanel(repo)
                    SUB_WIDGETS -> Widgets(repo)
                    SUB_ABOUT -> About()
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        entries.forEach { (key, labelRes) ->
            Text(
                stringResource(labelRes),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { sub = key }
                    .padding(vertical = 14.dp),
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun RowLabel(text: String, modifier: Modifier = Modifier) = Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)

@Composable
private fun ManageHabits(repo: Repository, onEditHabit: (String?) -> Unit) {
    val version by repo.version.collectAsState()
    val habits = repo.habits(true)
    Spacer(Modifier.height(8.dp))
    Button(onClick = { onEditHabit(null) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_habit)) }
    habits.forEach { h ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${h.icon ?: ""} ${h.name}${if (h.archivedAt != null) "（${stringResource(R.string.archive)}）" else ""}", modifier = Modifier.weight(1f))
            TextButton(onClick = { onEditHabit(h.id) }) { Text(stringResource(R.string.edit_habit)) }
            TextButton(onClick = { repo.archiveHabit(h.id, h.archivedAt == null) }) {
                Text(stringResource(if (h.archivedAt == null) R.string.archive else R.string.restore))
            }
        }
    }
    Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun Themes(repo: Repository) {
    PALETTES.forEach { p ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { repo.prefs.theme = p.name; repo.changed() }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("■", color = p.primary)
            RowLabel(stringResource(p.labelRes), Modifier.weight(1f))
            if (repo.prefs.theme == p.name) Text("✓")
        }
    }
}

@Composable
private fun WeekStart() {
    Text(stringResource(R.string.week_start_fixed))
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RowLabel(stringResource(R.string.monday), Modifier.weight(1f))
        Text("✓")
    }
}

@Composable
private fun Language(repo: Repository) {
    listOf(
        "zh" to R.string.chinese,
        "system" to R.string.system,
        "en" to R.string.english,
        "de" to R.string.german
    ).forEach { (code, labelRes) ->
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    repo.prefs.language = code
                    AppCompatDelegate.setApplicationLocales(
                        if (code == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(code)
                    )
                    repo.changed()
                }
                .padding(12.dp)
        ) {
            RowLabel(stringResource(labelRes), Modifier.weight(1f))
            if (repo.prefs.language == code) Text("✓")
        }
    }
}

@Composable
private fun Reminders(repo: Repository) {
    val version by repo.version.collectAsState()
    var enabled by remember { mutableStateOf(repo.prefs.remindersEnabled) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        RowLabel(stringResource(R.string.daily_reminders), Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = { enabled = it })
    }
    var quietStart by remember { mutableStateOf(repo.prefs.quietStart) }
    var quietEnd by remember { mutableStateOf(repo.prefs.quietEnd) }
    OutlinedTextField(value = quietStart, onValueChange = { quietStart = it }, label = { Text(stringResource(R.string.quiet_from)) }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = quietEnd, onValueChange = { quietEnd = it }, label = { Text(stringResource(R.string.quiet_until)) }, modifier = Modifier.fillMaxWidth())
    Button(onClick = {
        repo.prefs.remindersEnabled = enabled
        repo.prefs.quietStart = quietStart
        repo.prefs.quietEnd = quietEnd
        repo.changed()
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }

    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.per_habit_reminders), style = MaterialTheme.typography.titleMedium)
    repo.habits(false).forEach { habit ->
        var time by remember(habit.id) { mutableStateOf(habit.reminderTime ?: "") }
        OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text(habit.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { repo.saveHabit(habit.copy(reminderTime = time.ifBlank { null })) }) { Text(stringResource(R.string.save) + " ${habit.name}") }
    }
    Text(stringResource(R.string.version_marker, version), style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun DataPanel(repo: Repository) {
    val context = LocalContext.current
    val jsonExported = stringResource(R.string.json_exported)
    val csvExported = stringResource(R.string.csv_exported)
    val importedMsg = stringResource(R.string.imported_habits)
    val importFailed = stringResource(R.string.import_failed)

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                ImportExport.exportJson(context, uri, repo.exportData())
                Toast.makeText(context, jsonExported, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, importFailed.format(e.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            try {
                ImportExport.exportCsvZip(context, uri, repo.exportData())
                Toast.makeText(context, csvExported, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, importFailed.format(e.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val name = uri.toString()
                val data = if (name.contains(".json", true)) ImportExport.importJson(context, uri) else ImportExport.importCsvZip(context, uri)
                repo.replaceAll(data)
                Toast.makeText(context, importedMsg.format(data.habits.size), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, importFailed.format(e.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }
    var confirmClear by remember { mutableStateOf(false) }

    Button(onClick = { exportJson.launch("xmhabit-export.json") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_json)) }
    Button(onClick = { exportCsv.launch("xmhabit-export.zip") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_csv_zip)) }
    Button(onClick = { importLauncher.launch(arrayOf("application/json", "application/zip", "text/csv", "*/*")) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_backup)) }
    TextButton(onClick = { confirmClear = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.delete_all_data)) }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.delete_everything)) },
            text = { Text(stringResource(R.string.delete_everything_desc)) },
            confirmButton = {
                TextButton(onClick = {
                    repo.replaceAll(com.xm.habit.data.BackupData())
                    confirmClear = false
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun Widgets(repo: Repository) {
    var showCount by remember { mutableStateOf(repo.prefs.showCountOnWidget) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        RowLabel(stringResource(R.string.show_count_widgets), Modifier.weight(1f))
        Switch(checked = showCount, onCheckedChange = { showCount = it })
    }
    Button(onClick = { repo.prefs.showCountOnWidget = showCount; repo.changed() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.widget_theme_hint), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun About() {
    Text(stringResource(R.string.about_desc), style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.about_local))
}
