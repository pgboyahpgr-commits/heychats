package com.heychats.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.heychats.ui.theme.BrandGradient
import java.util.Locale

/** "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm" reads as "Qwen3-0.6B" in the UI. */
fun modelDisplayName(name: String): String {
    val base = name.substringAfterLast('/').removeSuffix(".litertlm").removeSuffix(".task")
    val short = if ('_' in base) base.substringBefore('_') else base
    return short.ifBlank { name }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "—"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1 -> String.format(Locale.US, "%.0f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

fun formatSpeed(bytesPerSecond: Double): String =
    if (bytesPerSecond <= 0) "" else String.format(Locale.US, "%.1f MB/s", bytesPerSecond / (1024 * 1024))

fun formatEta(seconds: Long): String {
    if (seconds <= 0) return ""
    val m = seconds / 60
    val s = seconds % 60
    return if (m > 0) "${m}m ${s}s left" else "${s}s left"
}

fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(Locale.US, "%.1fK", n / 1_000.0)
    else -> n.toString()
}

fun formatRelative(ts: Long): String {
    val diff = System.currentTimeMillis() - ts
    val min = diff / 60000
    return when {
        min < 1 -> "just now"
        min < 60 -> "${min}m ago"
        min < 1440 -> "${min / 60}h ago"
        min < 10080 -> "${min / 1440}d ago"
        else -> java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(java.util.Date(ts))
    }
}

@Composable
fun BrandAvatar(size: Int = 30) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.3).dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size((size * 0.58).dp),
        )
    }
}

@Composable
fun SectionTitle(text: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    fillHeight: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = (if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .padding(horizontal = 32.dp, vertical = if (fillHeight) 24.dp else 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BrandAvatar(56)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

/** Renders a light subset of Markdown: fenced code, bold, italic and inline code. */
@Composable
fun MarkdownText(text: String, bulletColor: Color = MaterialTheme.colorScheme.primary) {
    val blocks = remember(text) { parseBlocks(text) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Code -> Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        if (block.language.isNotBlank()) {
                            Text(
                                block.language,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            block.code.trimEnd(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                is MdBlock.Text -> Text(
                    text = annotate(block.content, bulletColor),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private sealed interface MdBlock {
    data class Text(val content: String) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
}

private fun parseBlocks(raw: String): List<MdBlock> {
    if (!raw.contains("```")) return listOf(MdBlock.Text(raw))
    val out = mutableListOf<MdBlock>()
    val parts = raw.split("```")
    parts.forEachIndexed { index, part ->
        if (index % 2 == 0) {
            if (part.isNotBlank()) out.add(MdBlock.Text(part))
        } else {
            val firstLine = part.lineSequence().firstOrNull() ?: ""
            val language = if (firstLine.length in 1..20 && !firstLine.contains(" ")) firstLine else ""
            val code = if (language.isNotEmpty()) part.substringAfter("\n", "") else part
            out.add(MdBlock.Code(language, code))
        }
    }
    return out.ifEmpty { listOf(MdBlock.Text(raw)) }
}

private fun annotate(raw: String, bulletColor: Color): AnnotatedString = buildAnnotatedString {
    val lines = raw.split("\n")
    lines.forEachIndexed { lineIndex, line ->
        val trimmed = line.trimStart()
        val isBullet = trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")
        val hashes = trimmed.takeWhile { it == '#' }.length
        val isHeading = hashes in 1..6 && trimmed.length > hashes && trimmed[hashes] == ' '
        when {
            isBullet -> {
                withStyle(SpanStyle(color = bulletColor, fontWeight = FontWeight.Bold)) { append("•  ") }
                appendInline(this, trimmed.drop(2))
            }
            isHeading -> withStyle(
                SpanStyle(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (hashes <= 2) 19.sp else 16.5.sp,
                )
            ) { appendInline(this, trimmed.drop(hashes).trim()) }
            else -> appendInline(this, line)
        }
        if (lineIndex != lines.lastIndex) append("\n")
    }
}

private fun appendInline(builder: AnnotatedString.Builder, value: String) {
    var i = 0
    while (i < value.length) {
        when {
            value.startsWith("**", i) -> {
                val end = value.indexOf("**", i + 2)
                if (end > i) {
                    builder.withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        builder.append(value.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    builder.append(value[i]); i++
                }
            }
            value[i] == '`' -> {
                val end = value.indexOf('`', i + 1)
                if (end > i) {
                    builder.withStyle(
                        SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    ) { builder.append(value.substring(i + 1, end)) }
                    i = end + 1
                } else {
                    builder.append(value[i]); i++
                }
            }
            value[i] == '*' && i + 1 < value.length && value[i + 1] != ' ' -> {
                val end = value.indexOf('*', i + 1)
                if (end > i) {
                    builder.withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        builder.append(value.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    builder.append(value[i]); i++
                }
            }
            else -> {
                builder.append(value[i]); i++
            }
        }
    }
}

@Composable
fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "dots")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "alpha",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = if (it == 1) alpha else alpha * 0.8f))
            )
        }
    }
}

@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg)
    }
}
