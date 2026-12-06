package com.xm.habit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xm.habit.R
import com.xm.habit.domain.UpdateChecker
import java.time.LocalDate

/**
 * 发现新版本弹窗（用户给定版式）：
 * - 顶部圆形 info 图标 + 标题「发现新版本」；
 * - 版本徽标 + 日期；
 * - 正文最上面是用户特殊交代的更新公告（无交代则直接给更新内容），
 *   一律不展示「相对上一版本改了什么」的自动 diff；
 * - 主按钮「立即更新」+ 次要「稍后再说」，点任一/点外部都能关闭当前弹窗。
 *
 * 内容多时可滚动，避免长公告把两个按钮挤出屏幕——用户必须始终能关掉弹窗。
 */
@Composable
fun UpdatePromptDialog(
    release: UpdateChecker.Release,
    onGoManager: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(Size.x0)
                        )
                    }
                    Spacer(Modifier.width(Space.x2))
                    Text(
                        stringResource(R.string.update_dialog_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Tone.strong
                    )
                }
                Spacer(Modifier.height(Space.x3))

                // 版本徽标 + 日期（当天，说明是何时检测到）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        release.tagName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                RoundedCornerShape(Radius.xs)
                            )
                            .padding(horizontal = Space.x2, vertical = Space.x1)
                    )
                    Spacer(Modifier.width(Space.x3))
                    Text(
                        runCatching { LocalDate.now().toString() }.getOrDefault(""),
                        style = MaterialTheme.typography.labelMedium,
                        color = Tone.muted
                    )
                }
                Spacer(Modifier.height(Space.x3))

                val content = UpdateChecker.dialogNotes(release.notes)
                // 正文上限按屏高 40% 走：横屏/超小屏时自动收窄，
                // 保证「立即更新 / 稍后再说」两个 48dp 按钮永远在可视区内
                // ——用户必须随时能关掉这个弹窗，不能被长公告顶出屏幕。
                val notesMaxH = (LocalConfiguration.current.screenHeightDp * 0.4f)
                    .coerceIn(120f, 360f).dp
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = notesMaxH)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (content.isBlank()) {
                        Text(
                            stringResource(R.string.update_notes_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Tone.muted
                        )
                    } else {
                        // 公告按 Markdown 渲染：标题/分组/列表/粗体/代码都有版式，
                        // 不再是一坨等宽纯文本
                        MarkdownText(content, blockSpacing = 6.dp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onGoManager,
                modifier = Modifier.fillMaxWidth().height(Size.touch),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(Size.buttonRadius)
            ) {
                Text(stringResource(R.string.update_install_now))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(Size.touch)) {
                Text(stringResource(R.string.update_later), color = Tone.muted)
            }
        }
    )
}
