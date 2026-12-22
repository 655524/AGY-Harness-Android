package com.gmh.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

private sealed class MdBlock {
    data class Paragraph(val text: String) : MdBlock()
    data class Code(val lang: String, val code: String) : MdBlock()
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val result = mutableListOf<MdBlock>()
    val lines = raw.lines()
    var inCode = false
    var codeLang = ""
    val buf = StringBuilder()

    fun flushParagraph() {
        if (buf.isNotEmpty()) {
            result += MdBlock.Paragraph(buf.toString().trimEnd())
            buf.clear()
        }
    }

    for (line in lines) {
        if (line.trimStart().startsWith("```")) {
            if (!inCode) {
                flushParagraph()
                inCode = true
                codeLang = line.trimStart().removePrefix("```").trim()
            } else {
                result += MdBlock.Code(codeLang, buf.toString().trimEnd())
                buf.clear()
                inCode = false
                codeLang = ""
            }
        } else {
            buf.append(line).append('\n')
        }
    }
    if (buf.isNotEmpty()) {
        if (inCode) result += MdBlock.Code(codeLang, buf.toString().trimEnd())
        else result += MdBlock.Paragraph(buf.toString().trimEnd())
    }
    return result
}

@Composable
fun MarkdownMessageView(text: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    val blocks = parseMarkdownBlocks(text)

    SelectionContainer {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Paragraph -> {
                    Text(
                        text = styleInlineMarkdown(block.text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                is MdBlock.Code -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0A0D12), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = block.lang.ifBlank { "code" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            DisableSelection {
                                TextButton(
                                    onClick = { clipboard.setText(AnnotatedString(block.code)) }
                                ) {
                                    Text("复制", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        Text(
                            text = block.code,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD6E4F0),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
        }
    }
}

private fun styleInlineMarkdown(input: String): AnnotatedString = buildAnnotatedString {
    val regex = Regex("""(\*\*[^*]+\*\*|`[^`]+`)""")
    var lastIndex = 0
    for (match in regex.findAll(input)) {
        if (match.range.first > lastIndex) {
            append(input.substring(lastIndex, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("**") && token.endsWith("**") -> {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(token.removeSurrounding("**"))
                }
            }
            token.startsWith("`") && token.endsWith("`") -> {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = Color(0xFF8BE0B5))) {
                    append(token.removeSurrounding("`"))
                }
            }
            else -> append(token)
        }
        lastIndex = match.range.last + 1
    }
    if (lastIndex < input.length) {
        append(input.substring(lastIndex))
    }
}
