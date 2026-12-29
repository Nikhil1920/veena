package com.byanr.veena.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byanr.veena.android.data.PunctuationKey
import com.byanr.veena.android.ui.theme.veenaColors

/**
 * A small key, on the voice keyboard and under the Dictate text. Not a
 * Material button: those reserve 48 dp of width each, and ten punctuation
 * keys have to share a phone's width.
 */
@Composable
fun FlatKey(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean = true,
    color: Color = veenaColors.backgroundElement,
    content: @Composable () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
    ) {
        content()
    }
}

/** The punctuation [keys], sharing the row's width equally. */
@Composable
fun RowScope.PunctuationKeys(
    keys: List<PunctuationKey>,
    onPunctuation: (String) -> Unit,
    enabled: Boolean = true,
    color: Color = veenaColors.backgroundElement,
) {
    for (key in keys) {
        FlatKey(
            contentDescription = key.name,
            onClick = { onPunctuation(key.mark) },
            modifier = Modifier.weight(1f),
            enabled = enabled,
            color = color,
        ) {
            Text(key.mark, fontSize = 20.sp, color = veenaColors.text, maxLines = 1)
        }
    }
}
