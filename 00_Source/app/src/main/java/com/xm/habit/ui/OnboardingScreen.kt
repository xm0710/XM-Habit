package com.xm.habit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.data.Repository

@Composable
fun OnboardingScreen(repo: Repository, onDone: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    var reminder by remember { mutableStateOf("09:00") }

    fun finish() {
        repo.prefs.onboardingDone = true
        onDone()
    }

    Column(Modifier.fillMaxWidth().padding(24.dp)) {
        when (step) {
            0 -> {
                Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.onboarding_desc))
                Spacer(Modifier.height(20.dp))
                Button(onClick = { step = 1 }, Modifier.fillMaxWidth().pressScale()) { Text(stringResource(R.string.get_started)) }
                TextButton(text = stringResource(R.string.skip), onClick = { finish() })
            }
            else -> {
                Text(stringResource(R.string.gentle_nudge), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = reminder, onValueChange = { reminder = it }, label = { Text(stringResource(R.string.reminder_time)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    // 默认提醒关闭：仅保存时间，不开启总开关（用户可在设置里开启）
                    repo.habits(false).firstOrNull()?.let { repo.saveHabit(it.copy(reminderTime = reminder.ifBlank { null })) }
                    finish()
                }, Modifier.fillMaxWidth().pressScale()) { Text(stringResource(R.string.finish)) }
                TextButton(text = stringResource(R.string.skip), onClick = { finish() })
            }
        }
    }
}

@Composable
private fun TextButton(text: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = Modifier.pressScale()
    ) { Text(text) }
}
