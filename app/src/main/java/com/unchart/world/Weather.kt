package com.unchart.world

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * The three moods of a world, named in plain weather words people already know.
 * A falling market brings fog, a flat one a clear sky, a rising one the sun.
 */
enum class Mood(val label: String, val sun: Color) {
    Mist("Foggy", Color(0xFFA9ADB6)),
    Clear("Clear", Color(0xFF7C7FAE)),
    Bloom("Sunny", Color(0xFFE8B79B)),
}

/**
 * The weather painted over a world. Every field goes 0..1 except [saturation].
 * Interpolating two weathers gives the transition the user sees when they unlock the phone.
 */
data class Weather(
    val light: Float,
    val mist: Float,
    val saturation: Float,
    val rain: Float,
    val sunHeight: Float,
    val sunRadius: Float,
    val sun: Color,
) {
    companion object {
        val Mist = Weather(light = 0.62f, mist = 0.8f, saturation = 0.5f, rain = 0.25f, sunHeight = 0.06f, sunRadius = 0.042f, sun = Mood.Mist.sun)
        val Clear = Weather(light = 0.85f, mist = 0.3f, saturation = 1f, rain = 0f, sunHeight = 0.42f, sunRadius = 0.046f, sun = Mood.Clear.sun)
        val Bloom = Weather(light = 1f, mist = 0.08f, saturation = 1.18f, rain = 0f, sunHeight = 0.72f, sunRadius = 0.05f, sun = Mood.Bloom.sun)

        fun of(mood: Mood) = when (mood) {
            Mood.Mist -> Mist
            Mood.Clear -> Clear
            Mood.Bloom -> Bloom
        }

        fun lerp(a: Weather, b: Weather, t: Float): Weather {
            fun f(x: Float, y: Float) = x + (y - x) * t
            return Weather(
                light = f(a.light, b.light),
                mist = f(a.mist, b.mist),
                saturation = f(a.saturation, b.saturation),
                rain = f(a.rain, b.rain),
                sunHeight = f(a.sunHeight, b.sunHeight),
                sunRadius = f(a.sunRadius, b.sunRadius),
                sun = lerp(a.sun, b.sun, t),
            )
        }
    }
}
