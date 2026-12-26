package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import com.example.util.DeadlineBucket
import kotlin.math.abs

/**
 * Displays a bold task name with animated letters:
 * 1. Fast sequential letter-by-letter fade-in on appearance (no layout jump).
 * 2. Smooth continuous color wave gliding across every bold letter.
 */
@Composable
fun AnimatedTaskNameText(
    text: String,
    bucket: DeadlineBucket,
    baseColor: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val (accentColor, highlightColor) = when (bucket) {
        DeadlineBucket.OVERDUE -> Color(0xFFDC2626) to Color(0xFFF97316)
        DeadlineBucket.TODAY -> Color(0xFFD97706) to Color(0xFFEA580C)
        DeadlineBucket.UPCOMING -> Color(0xFF4338CA) to Color(0xFF0D9488)
    }

    val revealProgress = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        val duration = (text.length * 22).coerceIn(220, 620)
        revealProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = duration, easing = LinearEasing)
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "task_letter_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val charCount = text.length
    val annotated = buildAnnotatedString {
        append(text)
        if (charCount > 0) {
            val revealedCount = revealProgress.value * (charCount + 2f)
            val waveWidth = 0.28f
            for (i in 0 until charCount) {
                val ch = text[i]
                if (ch.isWhitespace()) continue

                val letterAlpha = ((revealedCount - i) / 2.2f).coerceIn(0f, 1f)
                val normalizedIndex = if (charCount == 1) 0.5f else i.toFloat() / (charCount - 1)
                val dist = abs(normalizedIndex - wavePhase)
                val waveStrength = (1f - (dist / waveWidth)).coerceIn(0f, 1f)

                val letterColor = when {
                    waveStrength > 0.55f -> lerp(
                        accentColor,
                        highlightColor,
                        ((waveStrength - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    )
                    waveStrength > 0f -> lerp(
                        baseColor,
                        accentColor,
                        (waveStrength / 0.55f).coerceIn(0f, 1f)
                    )
                    else -> baseColor
                }.copy(alpha = baseColor.alpha * letterAlpha)

                addStyle(
                    style = SpanStyle(
                        color = letterColor,
                        fontWeight = FontWeight.Bold
                    ),
                    start = i,
                    end = i + 1
                )
            }
        }
    }

    Text(
        text = annotated,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = FontWeight.Bold,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier
    )
}
