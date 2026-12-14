package com.unchart.widget

import android.graphics.Matrix
import android.graphics.Path
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import com.unchart.world.WorldDna
import org.json.JSONObject

/**
 * The shapes a token's sticker can have, made with Android's own library for them, the one behind Material's expressive
 * shapes: https://developer.android.com/develop/ui/compose/graphics/draw/shapes
 */
enum class StickerShape(val label: String, private val turn: Float, private val polygon: () -> RoundedPolygon) {
    Pixel("Pixel", 0f, {
        // The brand's squares, as a round seen from close: an 8 by 8 grid with its corners cut.
        val steps = listOf(2 to 0, 6 to 0, 6 to 1, 7 to 1, 7 to 2, 8 to 2, 8 to 6, 7 to 6, 7 to 7, 6 to 7, 6 to 8, 2 to 8, 2 to 7, 1 to 7, 1 to 6, 0 to 6, 0 to 2, 1 to 2, 1 to 1, 2 to 1)
        RoundedPolygon(steps.flatMap { (x, y) -> listOf(x / 4f - 1f, y / 4f - 1f) }.toFloatArray())
    }),
    Cookie("Cookie", -90f, { RoundedPolygon.star(9, innerRadius = 0.82f, rounding = CornerRounding(0.5f)) }),
    Sun("Sun", -90f, { RoundedPolygon.star(12, innerRadius = 0.84f, rounding = CornerRounding(0.12f), innerRounding = CornerRounding(0.12f)) }),
    Flower("Flower", -90f, { RoundedPolygon.star(6, innerRadius = 0.78f, rounding = CornerRounding(0.42f), innerRounding = CornerRounding(0.3f)) }),
    Clover("Clover", 45f, { RoundedPolygon.star(4, innerRadius = 0.56f, rounding = CornerRounding(0.42f), innerRounding = CornerRounding(0.3f)) }),
    Drop("Drop", 0f, {
        RoundedPolygon.rectangle(2f, 2f, perVertexRounding = listOf(CornerRounding(0.96f), CornerRounding(0.96f), CornerRounding(0.96f), CornerRounding(0.3f)))
    });

    /** The shape filling a square of [side] pixels from its top left corner. */
    fun path(side: Float): Path {
        val path = polygon().toPath()
        val fit = Matrix().apply { setRotate(turn) }
        path.transform(fit)
        val b = android.graphics.RectF().also { path.computeBounds(it, true) }
        val scale = side / maxOf(b.width(), b.height())
        path.transform(Matrix().apply {
            setTranslate(-b.centerX(), -b.centerY())
            postScale(scale, scale)
            postTranslate(side / 2f, side / 2f)
        })
        return path
    }
}

/** A sticker's color and the ink that reads on it. At night they trade places. */
enum class StickerColor(val label: String, val fill: Int, val ink: Int) {
    Apricot("Apricot", 0xFFF0A06A.toInt(), 0xFF2A1A12.toInt()),
    Mint("Mint", 0xFFBFE0D6.toInt(), 0xFF15302E.toInt()),
    Rose("Rose", 0xFFE9B7C6.toInt(), 0xFF3A1824.toInt()),
    Lilac("Lilac", 0xFFC9C2EE.toInt(), 0xFF221B47.toInt()),
    Butter("Butter", 0xFFF3E2B8.toInt(), 0xFF33270C.toInt()),
    Paper("Paper", 0xFFFFFAF1.toInt(), 0xFF16141A.toInt()),
}

/**
 * A token on the home screen: which one, in what shape and color. Every widget has its own, so there can be several.
 * [coinId] is a CoinGecko id, or null for the token the person follows in the app.
 */
data class Sticker(val coinId: String?, val shape: StickerShape, val color: StickerColor) {
    fun json(): JSONObject = JSONObject().put("coin", coinId ?: JSONObject.NULL).put("shape", shape.name).put("color", color.name)

    companion object {
        /** The one a wallet's signature picks, until the person chooses another. */
        fun of(dna: WorldDna): Sticker {
            val more = WorldDna.sha256(dna.seed + "unchart-sticker".encodeToByteArray())
            fun <T> List<T>.pick(i: Int) = this[(more[i].toInt() and 0xFF) % size]
            return Sticker(null, StickerShape.entries.pick(0), StickerColor.entries.pick(1))
        }

        fun parse(json: JSONObject): Sticker? {
            val shape = StickerShape.entries.find { it.name == json.optString("shape") } ?: return null
            val color = StickerColor.entries.find { it.name == json.optString("color") } ?: return null
            return Sticker(json.optString("coin").takeIf { it.isNotBlank() && !json.isNull("coin") }, shape, color)
        }
    }
}
