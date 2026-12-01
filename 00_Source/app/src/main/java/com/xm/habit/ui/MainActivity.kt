package com.xm.habit.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import com.xm.habit.R
import com.xm.habit.data.ImportExport
import com.xm.habit.data.Repository
import com.xm.habit.widget.ReminderScheduler

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = Repository(this)
        val language = repo.prefs.language
        AppCompatDelegate.setApplicationLocales(
            if (language == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(language)
        )
        ReminderScheduler.reschedule(this)
        val deepLink = intent.data?.toString()
        val fileUri: Uri? = if (intent.data?.scheme == "content") intent.data else null
        setContent {
            XMHabitTheme(repo.prefs) {
                AppRoot(repo = repo, deepLink = if (fileUri != null) null else deepLink, fileUri = fileUri)
            }
        }
    }
}

@Composable
fun AppRoot(repo: Repository, deepLink: String?, fileUri: Uri? = null) {
    val prefs = repo.prefs
    val context = LocalContext.current

    if (!prefs.onboardingDone) {
        OnboardingScreen(repo, onDone = { prefs.onboardingDone = true })
        return
    }

    var tab by remember { mutableStateOf(if (prefs.startTab in listOf("week", "today", "stats", "settings")) prefs.startTab else "week") }
    var editorId by remember { mutableStateOf<String?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var notesOpen by remember { mutableStateOf(false) }

    LaunchedEffect(deepLink) {
        when {
            deepLink?.contains("habit/") == true -> {
                editorId = deepLink.substringAfter("habit/").substringBefore("?").ifEmpty { "new" }
                editorOpen = true
            }
            deepLink?.contains("settings/widget-assign/") == true -> {
                // 小组件分配：打开设置页（小组件入口在其中）
                tab = "settings"
            }
        }
    }

    // 文件分享导入：content:// JSON / ZIP / CSV
    LaunchedEffect(fileUri) {
        if (fileUri == null) return@LaunchedEffect
        try {
            val name = fileUri.toString()
            val data = if (name.contains(".json", true)) {
                ImportExport.importJson(context, fileUri)
            } else {
                ImportExport.importCsvZip(context, fileUri)
            }
            repo.replaceAll(data)
            Toast.makeText(context, context.getString(R.string.imported_habits, data.habits.size), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.import_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        bottomBar = {
            val items = listOf(
                "week" to ("▦" to R.string.tab_week),
                "today" to ("☑" to R.string.tab_today),
                "stats" to ("◔" to R.string.tab_stats),
                "settings" to ("⚙" to R.string.tab_settings)
            )
            NavigationBar {
                items.forEach { (key, label) ->
                    NavigationBarItem(
                        selected = tab == key,
                        onClick = { tab = key },
                        icon = { Text(label.first) },
                        label = { Text(stringResource(label.second)) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                "today" -> TodayScreen(repo, onAddHabit = { editorId = "new"; editorOpen = true })
                "stats" -> StatsScreen(repo)
                "settings" -> SettingsScreen(
                    repo,
                    onEditHabit = { id -> editorId = id ?: "new"; editorOpen = true },
                    onOpenNotes = { notesOpen = true }
                )
                else -> HomeScreen(
                    repo,
                    onAddHabit = { editorId = "new"; editorOpen = true },
                    onEditHabit = { id -> editorId = id; editorOpen = true }
                )
            }
        }
    }

    if (editorOpen) {
        HabitEditorScreen(
            repo = repo,
            habitId = if (editorId == "new") null else editorId,
            onDone = { editorOpen = false }
        )
    }
    if (notesOpen) {
        NotesScreen(repo, onBack = { notesOpen = false })
    }
}
