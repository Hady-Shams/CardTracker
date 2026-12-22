package com.example.cardtracker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * The note style. Direction is never forced: each line takes its direction from its own first
 * strong character, so Arabic lines read right to left, English lines read left to right, and a
 * line that starts with English stays left aligned even when the next line is Arabic. Inside a
 * line, the text engine keeps every run in its own direction, so English words inside an Arabic
 * line are not reversed.
 */
fun noteTextStyle(base: TextStyle): TextStyle =
    base.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Start)

/**
 * The notes field of the expense form. It grows to five visible lines and then scrolls inside
 * itself, Enter adds a new line instead of submitting, a chevron folds a longer note to one line,
 * and the corner brackets open the full screen editor.
 */
@Composable
fun NoteField(value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var collapsed by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    val lineCount = if (value.isEmpty()) 1 else value.count { it == '\n' } + 1
    val multi = lineCount > 1
    val style = noteTextStyle(LocalTextStyle.current)

    if (collapsed && multi) {
        Row(
            modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .clickable { collapsed = false }
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Notes (optional)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value.lineSequence().firstOrNull() ?: "", style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(34.dp).clickable { collapsed = false }, contentAlignment = Alignment.Center) {
                ChevronIcon(MaterialTheme.colorScheme.onSurfaceVariant, down = true, sizeDp = 18)
            }
            Box(Modifier.size(34.dp).clickable { full = true }, contentAlignment = Alignment.Center) {
                CornerBracketsIcon(MaterialTheme.colorScheme.primary)
            }
        }
    } else {
        OutlinedTextField(
            value = value, onValueChange = onChange,
            modifier = modifier.fillMaxWidth(),
            label = { Text("Notes (optional)") },
            textStyle = style,
            minLines = 1, maxLines = 5,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (multi) {
                        Box(Modifier.size(32.dp).clickable { collapsed = true }, contentAlignment = Alignment.Center) {
                            ChevronIcon(MaterialTheme.colorScheme.onSurfaceVariant, sizeDp = 18)
                        }
                    }
                    Box(Modifier.size(32.dp).clickable { full = true }, contentAlignment = Alignment.Center) {
                        CornerBracketsIcon(MaterialTheme.colorScheme.primary)
                    }
                }
            }
        )
    }

    if (full) NoteEditor(value, onChange, onClose = { full = false })
}

/** The note filling the screen: back arrow on the left, Save on the right, the note in the body. */
@Composable
fun NoteEditor(value: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onClose() },
                        contentAlignment = Alignment.Center
                    ) { BackArrowIcon(MaterialTheme.colorScheme.onSurface) }
                    TextButton(onClick = onClose) { Text("Save") }
                }
                HorizontalDivider()
                BasicTextField(
                    value = value, onValueChange = onChange,
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(16.dp).focusRequester(focus),
                    textStyle = noteTextStyle(LocalTextStyle.current).copy(
                        fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default),
                    decorationBox = { inner ->
                        if (value.isEmpty()) {
                            Text("Note", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)
                        }
                        inner()
                    }
                )
            }
        }
    }
}
