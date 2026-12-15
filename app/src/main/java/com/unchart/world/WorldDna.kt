package com.unchart.world

import java.security.MessageDigest

/**
 * A hand-picked set of colors. The seed picks one family, so every world looks good and
 * no two people get the same combination of family and terrain.
 *
 * Every family has a day and a night. Which one shows is the person's choice (their phone's dark mode, or the app's
 * setting), never the signature's: the signature decides whose world it is, not what time it is.
 */
data class Palette(
    val name: String,
    val skyTop: Int,
    val skyHorizon: Int,
    /** Ridge colors from the farthest layer to the nearest one. */
    val layers: List<Int>,
    val night: Boolean = false,
    /** A night painted by hand for this family; others get one derived by [atNight]. */
    val handNight: Palette? = null,
) {
    /** The same family of colors turned around the color wheel by [degrees]: each signature gets its own tint. */
    fun shifted(degrees: Float): Palette = copy(
        skyTop = rotateHue(skyTop, degrees),
        skyHorizon = rotateHue(skyHorizon, degrees),
        layers = layers.map { rotateHue(it, degrees) },
        handNight = handNight?.shifted(degrees),
    )

    /**
     * The same family at night, not a dark filter: each color keeps its own hue, darkened and quieted the way
     * moonlight quiets color, then mixed with a night blue (strongly in the sky, a little in the land). Mixing, not
     * turning the hue, keeps warm families from passing through magenta: an ochre desert becomes a cool umber under
     * an indigo sky. Brightness follows the two night palettes painted by hand.
     */
    fun atNight(): Palette {
        if (night) return this
        handNight?.let { return it.copy(name = name, night = true, handNight = null) }
        val far = floatArrayOf(0.36f, 0.29f, 0.21f, 0.13f)
        return copy(
            // Day skies are pale; at night their hue is given more body so each family's sky stays its own.
            skyTop = nightTone(skyTop, value = 0.30f, saturation = { maxOf(it * 2.4f, 0.4f) }, blue = 0xFF0F1430.toInt(), mix = 0.5f),
            skyHorizon = nightTone(skyHorizon, value = 0.52f, saturation = { maxOf(it * 1.8f, 0.3f) }, blue = 0xFF333A5C.toInt(), mix = 0.4f),
            layers = layers.mapIndexed { i, c ->
                nightTone(c, value = far[i.coerceAtMost(far.lastIndex)], saturation = { it * 0.8f }, blue = 0xFF1C2033.toInt(), mix = 0.2f)
            },
            night = true,
            handNight = null,
        )
    }
}

/** A color moved into the night: its hue kept, its value set and its saturation reshaped, then mixed with a night blue. */
private fun nightTone(argb: Int, value: Float, saturation: (Float) -> Float, blue: Int, mix: Float): Int {
    val (h, s, _) = toHsv(argb)
    val shaded = fromHsv(argb, h, saturation(s).coerceIn(0f, 1f), value)
    fun channel(shift: Int) = ((shaded shr shift and 0xFF) * (1f - mix) + (blue shr shift and 0xFF) * mix + 0.5f).toInt().coerceIn(0, 255)
    return (argb and 0xFF000000.toInt()) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

/** Hue (degrees), saturation and value of an ARGB color, in plain HSV (no Android classes, testable on the JVM). */
private fun toHsv(argb: Int): Triple<Float, Float, Float> {
    val r = (argb shr 16 and 0xFF) / 255f
    val g = (argb shr 8 and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val d = max - minOf(r, g, b)
    val h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    return Triple((h + 360f) % 360f, if (max == 0f) 0f else d / max, max)
}

/** The ARGB color with hue [h], saturation [s] and value [v], keeping [argb]'s alpha. */
private fun fromHsv(argb: Int, h: Float, s: Float, v: Float): Int {
    val c = v * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r1, g1, b1) = when ((h / 60f).toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun ch(value: Float) = ((value + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (argb and 0xFF000000.toInt()) or (ch(r1) shl 16) or (ch(g1) shl 8) or ch(b1)
}

/** Rotates the hue of an ARGB color, keeping its saturation and brightness (plain HSV, no Android classes). */
fun rotateHue(argb: Int, degrees: Float): Int {
    val r = (argb shr 16 and 0xFF) / 255f
    val g = (argb shr 8 and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    var h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    h = ((h + degrees) % 360f + 360f) % 360f
    val s = if (max == 0f) 0f else d / max
    val c = max * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = max - c
    val (r1, g1, b1) = when ((h / 60f).toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun ch(v: Float) = ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (argb and 0xFF000000.toInt()) or (ch(r1) shl 16) or (ch(g1) shl 8) or ch(b1)
}

val PALETTES = listOf(
    Palette("Lavender dusk", 0xFFE6D3E2.toInt(), 0xFFF4DCCD.toInt(),
        listOf(0xFFB9A6C2.toInt(), 0xFFA3869E.toInt(), 0xFF6E5879.toInt(), 0xFF46566A.toInt())),
    Palette("Desert ochre", 0xFFF3D3AE.toInt(), 0xFFFAEAD5.toInt(),
        listOf(0xFFE2AE78.toInt(), 0xFFC97C4D.toInt(), 0xFF9C5236.toInt(), 0xFF5E3527.toInt())),
    Palette("Deep ocean", 0xFFC9DFE3.toInt(), 0xFFEDF3EE.toInt(),
        listOf(0xFF94BCC2.toInt(), 0xFF548F9B.toInt(), 0xFF2D6373.toInt(), 0xFF183A4B.toInt())),
    Palette("Jungle", 0xFFDDE8CF.toInt(), 0xFFF2F2E1.toInt(),
        listOf(0xFFADC59E.toInt(), 0xFF739D6E.toInt(), 0xFF41704F.toInt(), 0xFF244434.toInt())),
    Palette("Rose dawn", 0xFFF4D2D4.toInt(), 0xFFFBE8DD.toInt(),
        listOf(0xFFE3ABB5.toInt(), 0xFFC48095.toInt(), 0xFF8E5870.toInt(), 0xFF573B51.toInt())),
    Palette("Violet", 0xFFDCD8F0.toInt(), 0xFFF3E4E6.toInt(),
        listOf(0xFFAFA7D8.toInt(), 0xFF8A80C0.toInt(), 0xFF5D5590.toInt(), 0xFF35315C.toInt()),
        handNight = Palette("Violet", 0xFF2B2850.toInt(), 0xFF6E5D8F.toInt(),
            listOf(0xFF544A7C.toInt(), 0xFF3B3362.toInt(), 0xFF272145.toInt(), 0xFF16132C.toInt()), night = true)),
    Palette("Ash and ink", 0xFFE4E1DB.toInt(), 0xFFF3F0EA.toInt(),
        listOf(0xFFBBB6B0.toInt(), 0xFF8F8A84.toInt(), 0xFF615D59.toInt(), 0xFF353230.toInt())),
    Palette("Autumn", 0xFFF2DEC2.toInt(), 0xFFFAEFE0.toInt(),
        listOf(0xFFDBA65E.toInt(), 0xFFB9703F.toInt(), 0xFF7F4731.toInt(), 0xFF4A2F26.toInt())),
    Palette("Sea glass", 0xFFD6ECE6.toInt(), 0xFFF4F1E4.toInt(),
        listOf(0xFFA9D3C8.toInt(), 0xFF6FB0A3.toInt(), 0xFF3E7F75.toInt(), 0xFF1F4C47.toInt())),
    Palette("Terracotta", 0xFFF6D9C4.toInt(), 0xFFFBEBDC.toInt(),
        listOf(0xFFE3A47F.toInt(), 0xFFC8714B.toInt(), 0xFF934733.toInt(), 0xFF5A2C22.toInt())),
    Palette("Indigo dusk", 0xFFC9CBEA.toInt(), 0xFFF3DCD3.toInt(),
        listOf(0xFF9EA2D2.toInt(), 0xFF6E70AE.toInt(), 0xFF45467F.toInt(), 0xFF262650.toInt())),
    Palette("Saffron", 0xFFFBE3A8.toInt(), 0xFFFFF3D6.toInt(),
        listOf(0xFFF2C063.toInt(), 0xFFD9913A.toInt(), 0xFFA6602A.toInt(), 0xFF63391F.toInt())),
    Palette("Moss", 0xFFE3E6CC.toInt(), 0xFFF5F2E2.toInt(),
        listOf(0xFFB9C08F.toInt(), 0xFF8C9763.toInt(), 0xFF5E6A3F.toInt(), 0xFF353F25.toInt())),
    Palette("Lilac haze", 0xFFE8DDF3.toInt(), 0xFFF8EDEA.toInt(),
        listOf(0xFFCBB8E0.toInt(), 0xFFA88FC6.toInt(), 0xFF7B6399.toInt(), 0xFF4B3B62.toInt())),
    Palette("Slate and coral", 0xFFF5C6B4.toInt(), 0xFFFBE6DA.toInt(),
        listOf(0xFFA9B4C2.toInt(), 0xFF7D8B9E.toInt(), 0xFF546277.toInt(), 0xFF313A4B.toInt())),
    Palette("Teal", 0xFFCFE6EA.toInt(), 0xFFF1F1E6.toInt(),
        listOf(0xFF93C5C9.toInt(), 0xFF5E9CA6.toInt(), 0xFF376E79.toInt(), 0xFF1B414A.toInt()),
        handNight = Palette("Teal", 0xFF10283A.toInt(), 0xFF3E6E7A.toInt(),
            listOf(0xFF2F5866.toInt(), 0xFF20414D.toInt(), 0xFF142C35.toInt(), 0xFF0A1A20.toInt()), night = true)),
)

/**
 * How this wallet's painter holds the brush: how grainy the pigment is, how dark the dried edges get, how many
 * blooms the washes leave, and how wet the far washes were. Each from 0 to 1.
 */
data class Hand(val grain: Float, val edge: Float, val blooms: Float, val wet: Float)

/** One ridge line: where it sits, how tall it gets, how often it waves, and its noise offset. */
data class Ridge(val base: Float, val amplitude: Float, val frequency: Float, val offset: Float)

/** The land a signature paints: a valley, a coast or dunes. A trait of the world, never a choice. */
enum class Land(val title: String) {
    Valley("Valley"), Coast("Coast"), Dunes("Dunes")
}

data class WorldDna(
    val seed: ByteArray,
    val palette: Palette,
    val layerCount: Int,
    val ridges: List<Ridge>,
    val sunX: Float,
    val water: Boolean,
    val clouds: Float,
    val noiseX: Float,
    val noiseY: Float,
    val land: Land = Land.Valley,
    /** How far the signature turned the palette around the color wheel. */
    val tint: Float = 0f,
    /** The painter's hand: texture of the pigment, edges, blooms and wetness. */
    val hand: Hand = Hand(0.5f, 0.5f, 0.5f, 0.5f),
    /** How sharp each ridge is, far to near: 0 rolling hills, 1 jagged peaks. */
    val sharpness: List<Float> = listOf(1f, 0.6f, 0.2f, 0f),
    /** The sun's size, as a factor. */
    val sunScale: Float = 1f,
    /** Clouds as soft puffs (false) or long streaks (true). */
    val streaks: Boolean = false,
    /** Rocks standing in the sea, on a coast: 0 to 3. */
    val stacks: Int = 0,
    /** How many firs grow in a valley: 0 none, 1 a forest. */
    val trees: Float = 0f,
) {
    /**
     * The wallet's seal: 8 by 8 squares, mirrored left to right like a stamp, read from 32 bits of the seed. It is
     * pressed on the painting in red ink, the way painters sign with a seal. Row by row, true = ink.
     */
    val seal: BooleanArray get() = BooleanArray(64) { i ->
        val row = i / 8
        val col = (i % 8).let { if (it < 4) it else 7 - it }
        val bit = row * 4 + col
        (seed[27 + bit / 8].toInt() shr (bit % 8) and 1) == 1
    }

    val seedHex: String get() = seed.joinToString("") { "%02x".format(it) }

    companion object {
        /** Message the wallet signs. Never change it: a new text would give everyone a new world. */
        const val SIGN_MESSAGE =
            "Unchart\n\nSign to paint your world.\nThis signature is the seed of your landscape. " +
                "It moves no funds and approves nothing."

        fun fromSignature(signature: ByteArray): WorldDna = fromSeed(sha256(signature))

        /**
         * Mobile Wallet Adapter's sign_messages returns the signed payload: the message with the 64-byte
         * Ed25519 signature appended. Some wallets return the signature alone. The seed always comes from the
         * bare signature, which is what the Unchart program checks on chain.
         */
        fun signatureFrom(signed: ByteArray): ByteArray = signatureOver(SIGN_MESSAGE.encodeToByteArray(), signed)

        /** The 64-byte signature a wallet returned for [message]: some return it alone, some after the message. */
        fun signatureOver(message: ByteArray, signed: ByteArray): ByteArray {
            return when {
                signed.size == 64 -> signed
                signed.size == message.size + 64 && signed.copyOfRange(0, message.size).contentEquals(message) ->
                    signed.copyOfRange(message.size, signed.size)
                else -> error("unexpected signed message (${signed.size} bytes)")
            }
        }

        /** Demo worlds for exploring without a wallet, ordered so the first ones show the range. */
        fun demo(index: Int): WorldDna {
            val seedIndex = DEMO_ORDER[Math.floorMod(index, DEMO_ORDER.size)]
            return fromSeed(sha256("unchart-demo-$seedIndex".encodeToByteArray()))
        }

        val DEMO_COUNT get() = DEMO_ORDER.size
        private val DEMO_ORDER = intArrayOf(5, 1, 6, 9, 2, 3, 7, 10, 4, 0, 8, 11)

        fun fromSeed(seed: ByteArray): WorldDna {
            require(seed.size == 32) { "seed must be 32 bytes" }
            fun u(i: Int) = (seed[i].toInt() and 0xFF) / 255f
            fun range(i: Int, lo: Float, hi: Float) = lo + (hi - lo) * u(i)

            // More of the signature, for the composition and the painter's hand: the seed's own hash.
            val more = sha256(seed + "unchart-hand".encodeToByteArray())
            fun m(i: Int) = (more[i].toInt() and 0xFF) / 255f
            fun mr(i: Int, lo: Float, hi: Float) = lo + (hi - lo) * m(i)
            // A low horizon gives a big sky; a high one, more land.
            val horizon = mr(0, -0.06f, 0.06f)
            val ridges = listOf(
                Ridge(range(2, 0.52f, 0.60f) + horizon, range(3, 0.07f, 0.13f), range(4, 3f, 6f), range(5, 0f, 97f)),
                Ridge(range(6, 0.43f, 0.50f) + horizon, range(7, 0.05f, 0.09f), range(8, 2.5f, 5f), range(9, 0f, 97f)),
                Ridge(range(10, 0.34f, 0.40f) + horizon * 0.7f, range(11, 0.03f, 0.06f), range(12, 2.2f, 4.5f), range(13, 0f, 97f)),
                Ridge(range(14, 0.24f, 0.30f) + horizon * 0.4f, range(15, 0.025f, 0.05f), range(16, 2f, 4f), range(17, 0f, 97f)),
            )
            val land = landOf(seed)
            val tint = range(26, -30f, 30f)
            return WorldDna(
                seed = seed,
                palette = PALETTES[(seed[0].toInt() and 0xFF) % PALETTES.size].shifted(tint),
                layerCount = 3 + (seed[1].toInt() and 0x01),
                ridges = ridges,
                sunX = range(18, 0.22f, 0.78f),
                water = waterFor(land, seed),
                clouds = range(22, 0.3f, 1f),
                noiseX = range(20, 0f, 50f),
                noiseY = range(21, 0f, 50f),
                land = land,
                tint = tint,
                hand = Hand(grain = m(1), edge = m(2), blooms = m(3), wet = m(4)),
                sharpness = listOf(mr(5, 0.55f, 1f), mr(6, 0.25f, 0.85f), mr(7, 0f, 0.6f), mr(8, 0f, 0.35f)),
                sunScale = mr(9, 0.8f, 1.35f),
                streaks = m(10) > 0.5f,
                stacks = (more[11].toInt() and 0xFF) % 4,
                trees = m(12),
            )
        }

        private fun landOf(seed: ByteArray) = Land.entries[(seed[25].toInt() and 0xFF) % Land.entries.size]

        /** A valley has a lake one time in three; a coast always has the sea; dunes never have water. */
        private fun waterFor(land: Land, seed: ByteArray) = when (land) {
            Land.Valley -> (seed[19].toInt() and 0xFF) < 90
            Land.Coast -> true
            Land.Dunes -> false
        }

        fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
    }

    // By content: the world the wallpaper reads from storage is the app's world, so they share its painting.
    override fun equals(other: Any?) = other is WorldDna && seed.contentEquals(other.seed)
    override fun hashCode() = seed.contentHashCode()
}
