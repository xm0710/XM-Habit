package com.xm.habit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * 字段说明问号：点击展开一段解释气泡，再点收起。
 * 用「点按展开」而非仅悬停，触屏与鼠标都能用；气泡内文字可选可访问。
 */
@Composable
fun HelpTip(explanation: String, label: String = "说明") {
    var expanded by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "?",
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                .clickable { expanded = !expanded }
                .padding(2.dp)
                .semantics { contentDescription = label },
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelSmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (expanded) {
            Text(
                text = explanation,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp)
                    .background(
                        MaterialTheme.colorScheme.secondaryContainer,
                        RoundedCornerShape(6.dp)
                    )
                    .padding(8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

/** 带标签 + 问号的字段行（Switch 类字段用）。 */
@Composable
fun LabeledHelpRow(
    label: String,
    helpText: String,
    modifier: Modifier = Modifier,
    control: @Composable () -> Unit
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        HelpTip(explanation = helpText, label = "$label 说明")
        Row(modifier = Modifier.weight(1f), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
            control()
        }
    }
}
