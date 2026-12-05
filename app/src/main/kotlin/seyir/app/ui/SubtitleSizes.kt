package seyir.app.ui

import kotlin.math.roundToInt

internal const val MIN_SUBTITLE_SCALE = 0.5
internal const val MAX_SUBTITLE_SCALE = 2.0
private const val SUBTITLE_SCALE_STEP = 0.1
private const val SCALE_EPSILON = 0.001

/** Altyazı ölçeğini 0.5–2.0 aralığında %10'luk adımlarla değiştirir. */
fun stepSubtitleScale(current: Double, delta: Int): Double =
    (((current + delta * SUBTITLE_SCALE_STEP) * 10).roundToInt() / 10.0)
        .coerceIn(MIN_SUBTITLE_SCALE, MAX_SUBTITLE_SCALE)

fun canDecreaseSubtitleScale(scale: Double): Boolean = scale > MIN_SUBTITLE_SCALE + SCALE_EPSILON

fun canIncreaseSubtitleScale(scale: Double): Boolean = scale < MAX_SUBTITLE_SCALE - SCALE_EPSILON

fun formatSubtitleScale(scale: Double): String = "${(scale * 100).roundToInt()}%"
