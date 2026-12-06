package com.xm.habit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 轻量 Markdown 渲染（更新公告用，用户要求「公告样式更好看」）。
 *
 * 不引第三方库：项目依赖已经压得很紧，加一个 Markdown 库至少几百 KB，
 * 而我们只需要公告里常见的这几种子集：
 *  - 标题 `#` / `##` / `###`
 *  - 无序列表 `-` / `*`（按缩进分级）、有序列表 `1.`
 *  - 引用 `>`、分隔线 `---`
 *  - 行内 `**粗体**`、`` `代码` ``、`*斜体*`
 * 解析是纯函数（可 JVM 单测），渲染全部走主题色与字号，亮暗四套主题自动适配。
 */

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullet(val text: String, val level: Int) : MdBlock
    data class Ordered(val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data object Divider : MdBlock
}

private val HEADING = Regex("""^(#{1,6})\s+(.*)$""")
private val BULLET = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val ORDERED = Regex("""^(\s*)(\d+[.)])\s+(.*)$""")

/** 把 Markdown 文本拆成块级元素。空行只用于分块，不产生空块。 */
fun parseMarkdown(markdown: String): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    for (raw in markdown.lines()) {
        val line = raw.trimEnd()
        val t = line.trim()
        when {
            t.isEmpty() -> Unit
            t == "---" || t == "***" || t == "___" -> out += MdBlock.Divider
            HEADING.matches(t) -> {
                val m = HEADING.find(t)!!
                out += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trim())
            }
            BULLET.matches(line) -> {
                val m = BULLET.find(line)!!
                out += MdBlock.Bullet(m.groupValues[2].trim(), m.groupValues[1].length / 2)
            }
            ORDERED.matches(line) -> {
                val m = ORDERED.find(line)!!
                out += MdBlock.Ordered(m.groupValues[2], m.groupValues[3].trim())
            }
            t.startsWith(">") -> out += MdBlock.Quote(t.removePrefix(">").trim())
            else -> out += MdBlock.Paragraph(t)
        }
    }
    return out
}

/**
 * 行内样式：`**粗体**` / `` `代码` `` / `*斜体*`。
 * 用扫描而不是正则 split，避免 `**` 嵌套时把标记当正文吞掉。
 */
fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(text[i]); i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(text[i]); i++
                }
            }
            text[i] == '*' && i + 1 < text.length && text[i + 1] != ' ' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(text[i]); i++
                }
            }
            else -> {
                append(text[i]); i++
            }
        }
    }
}

/**
 * 渲染整段 Markdown。公告 / 说明 / 笔记等所有"大量文字"统一走这里。
 *
 * @param bodyStyle 正文字号档：默认 bodyMedium；辅助说明类小字传 bodySmall。
 * @param bodyColor 正文颜色：默认 [Tone.strong]；辅助说明传 [Tone.muted]。
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    bodyStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    bodyColor: Color = Tone.strong,
    /**
     * 块与块之间的垂直间距。
     *
     * 默认 2dp 是给「笔记正文」这类连续文本用的——条目挨得紧才像个整体。
     * 公告类长文本要「拉开段落间距」（用户规格），传 6dp 以上，让每一条
     * 目自己站住，扫读时不会连成一片。
     */
    blockSpacing: androidx.compose.ui.unit.Dp = 2.dp
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(blockSpacing)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    if (block.level <= 2) Spacer(Modifier.height(6.dp))
                    Text(
                        inlineMarkdown(block.text),
                        style = when (block.level) {
                            1, 2 -> MaterialTheme.typography.titleSmall
                            else -> MaterialTheme.typography.labelLarge
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = Tone.strong
                    )
                    Spacer(Modifier.height(2.dp))
                }

                is MdBlock.Bullet -> Row(
                    Modifier
                        .padding(start = (block.level * 12).dp, top = 1.dp, bottom = 1.dp)
                        .fillMaxHeight(),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        Modifier
                            .padding(top = 7.dp)
                            .size(4.dp)
                            .background(Tone.muted, RoundedCornerShape(1.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        inlineMarkdown(block.text),
                        style = bodyStyle,
                        color = bodyColor
                    )
                }

                is MdBlock.Ordered -> Row(
                    Modifier.padding(top = 1.dp, bottom = 1.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        block.marker,
                        style = bodyStyle,
                        color = Tone.muted,
                        modifier = Modifier.width(22.dp)
                    )
                    Text(
                        inlineMarkdown(block.text),
                        style = bodyStyle,
                        color = bodyColor
                    )
                }

                is MdBlock.Quote -> Row(
                    Modifier.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        Modifier
                            .width(2.dp)
                            .height(18.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                RoundedCornerShape(1.dp)
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        inlineMarkdown(block.text),
                        style = bodyStyle,
                        color = Tone.muted
                    )
                }

                is MdBlock.Divider -> HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    thickness = 1.dp,
                    color = Tone.hairline
                )

                is MdBlock.Paragraph -> Text(
                    inlineMarkdown(block.text),
                    style = bodyStyle,
                    color = bodyColor,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
    }
}
