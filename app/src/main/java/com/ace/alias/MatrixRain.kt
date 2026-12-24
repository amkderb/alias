package com.ace.alias

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas

@Composable
fun MatrixRain(modifier: Modifier = Modifier, tint: Color = Green, intensity: Float = 1f) {
    val chars = "01アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワン<>/{}$#%&@!?=+*"
    val transition = rememberInfiniteTransition(label = "rain")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val paint = remember {
        android.graphics.Paint().apply {
            isAntiAlias = true
            typeface = android.graphics.Typeface.MONOSPACE
            isFakeBoldText = true
        }
    }
    Canvas(modifier) {
        val cols = 16
        val cw = size.width / cols
        val rows = 34
        val rh = size.height / rows
        paint.textSize = rh * 0.92f
        val rr = (tint.red * 255).toInt()
        val gg = (tint.green * 255).toInt()
        val bb = (tint.blue * 255).toInt()
        val tick = (phase * 400).toInt() / 30
        for (c in 0 until cols) {
            val speed = 0.65f + ((c * 37) % 6) * 0.12f
            val head = (((phase * (rows + 12) * speed) + (c * 13) % 19).toInt()) % (rows + 12)
            for (k in 0 until 10) {
                val row = head - k
                if (row < 0 || row >= rows) continue
                val idx = Math.floorMod(c * 31 + row * 17 + tick, chars.length)
                val ch = chars[idx].toString()
                val a = if (k == 0) 0.92f else ((0.44f - k * 0.042f).coerceAtLeast(0.04f)) * intensity
                paint.color = android.graphics.Color.argb((a * 255).toInt().coerceIn(0, 255), rr, gg, bb)
                drawContext.canvas.nativeCanvas.drawText(ch, c * cw + 2f, row * rh + rh, paint)
            }
        }
    }
}

@Composable
fun Scanlines(modifier: Modifier = Modifier) {
    val paint = remember {
        android.graphics.Paint().apply {
            color = android.graphics.Color.argb(30, 0, 0, 0)
            strokeWidth = 2f
        }
    }
    Canvas(modifier.fillMaxSize()) {
        var y = 0f
        while (y < size.height) {
            drawContext.canvas.nativeCanvas.drawLine(0f, y, size.width, y, paint)
            y += 5f
        }
    }
}
