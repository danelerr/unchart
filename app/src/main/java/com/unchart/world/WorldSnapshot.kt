package com.unchart.world

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Picture

/**
 * Renders a world to a still image, for widgets (Glance can't run shaders). The picture is played back on a
 * hardware bitmap, which is what RuntimeShader needs, then copied to a regular bitmap that RemoteViews can send.
 * https://developer.android.com/reference/android/graphics/Bitmap#createBitmap(android.graphics.Picture,%20int,%20int,%20android.graphics.Bitmap.Config)
 */
object WorldSnapshot {
    fun render(dna: WorldDna, weather: Weather, width: Int, height: Int, genesis: Boolean = false, horizon: FloatArray? = null, sealed: Boolean = false): Bitmap {
        val painter = WorldPainter()
        val paint = Paint().apply { shader = painter.shader }
        painter.update(dna, weather, width.toFloat(), height.toFloat(), timeSeconds = 0f, reveal = 1f, genesis = genesis, horizon = horizon, sealed = sealed)
        val picture = Picture()
        picture.beginRecording(width, height).drawPaint(paint)
        picture.endRecording()
        val hardware = Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE)
        return hardware.copy(Bitmap.Config.ARGB_8888, false).also { hardware.recycle() }
    }
}
