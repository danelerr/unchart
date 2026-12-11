package com.unchart.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

val Ink = Color(0xFF2B2630)
val Paper = Color(0xFFF2ECE1)

/**
 * Liquid glass over the world with Backdrop (Kyant0, Apache-2.0):
 * https://kyant.gitbook.io/backdrop/api/backdrop-effects
 * Effect order follows the docs: color, then blur, then lens.
 */
fun Modifier.glass(backdrop: Backdrop, radius: Dp = 28.dp, tint: Float = 0.24f, dark: Boolean = false): Modifier =
    drawBackdrop(
        backdrop = backdrop,
        shape = { RoundedCornerShape(radius) },
        effects = {
            vibrancy()
            blur(14.dp.toPx())
            lens(12.dp.toPx(), 24.dp.toPx())
        },
        onDrawSurface = { drawRect(if (dark) Color.Black.copy(alpha = tint + 0.04f) else Color.White.copy(alpha = tint)) },
    )

@Composable
fun GlassButton(
    text: String,
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    dark: Boolean = false,
) {
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .glass(backdrop, radius = height / 2, tint = 0.34f, dark = dark)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = TextStyle(fontFamily = Sans, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = (if (dark) Paper else Ink).copy(alpha = if (enabled) 1f else 0.5f)),
        )
    }
}
