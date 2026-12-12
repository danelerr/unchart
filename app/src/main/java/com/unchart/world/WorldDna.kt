package com.unchart.world

import java.security.MessageDigest

/**
 * A hand-picked set of colors. The seed picks one family, so every world looks good and
 * no two people get the same combination of family and terrain.
 */
data class Palette(
    val name: String,
    val skyTop: Int,
    val skyHorizon: Int,
    /** Ridge colors from the farthest layer to the nearest one. */
    val layers: List<Int>,
    val night: Boolean = false,
)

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
    Palette("Violet night", 0xFF2B2850.toInt(), 0xFF6E5D8F.toInt(),
        listOf(0xFF544A7C.toInt(), 0xFF3B3362.toInt(), 0xFF272145.toInt(), 0xFF16132C.toInt()), night = true),
    Palette("Ash and ink", 0xFFE4E1DB.toInt(), 0xFFF3F0EA.toInt(),
        listOf(0xFFBBB6B0.toInt(), 0xFF8F8A84.toInt(), 0xFF615D59.toInt(), 0xFF353230.toInt())),
    Palette("Autumn", 0xFFF2DEC2.toInt(), 0xFFFAEFE0.toInt(),
        listOf(0xFFDBA65E.toInt(), 0xFFB9703F.toInt(), 0xFF7F4731.toInt(), 0xFF4A2F26.toInt())),
)

/** One ridge line: where it sits, how tall it gets, how often it waves, and its noise offset. */
data class Ridge(val base: Float, val amplitude: Float, val frequency: Float, val offset: Float)

/**
 * Compositions of the same world. Each keeps the signature's palette, ridge shapes, sun and noise: a scene changes
 * how the land is laid out, never whose world it is. The signature picks the first one.
 */
enum class Scene(val title: String) {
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
    val scene: Scene = Scene.Valley,
) {
    /** The same world laid out as another scene. Palette, shapes and sun stay the signature's. */
    fun styled(style: Scene): WorldDna = if (scene == style) this else copy(scene = style, water = waterFor(style, seed))

    /** The first scene of this world, chosen by its signature. */
    val ownScene: Scene get() = sceneOf(seed)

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
        fun signatureFrom(signed: ByteArray): ByteArray {
            val message = SIGN_MESSAGE.encodeToByteArray()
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

            val ridges = listOf(
                Ridge(range(2, 0.52f, 0.60f), range(3, 0.07f, 0.13f), range(4, 3f, 6f), range(5, 0f, 97f)),
                Ridge(range(6, 0.43f, 0.50f), range(7, 0.05f, 0.09f), range(8, 2.5f, 5f), range(9, 0f, 97f)),
                Ridge(range(10, 0.34f, 0.40f), range(11, 0.03f, 0.06f), range(12, 2.2f, 4.5f), range(13, 0f, 97f)),
                Ridge(range(14, 0.24f, 0.30f), range(15, 0.025f, 0.05f), range(16, 2f, 4f), range(17, 0f, 97f)),
            )
            val scene = sceneOf(seed)
            return WorldDna(
                seed = seed,
                palette = PALETTES[(seed[0].toInt() and 0xFF) % PALETTES.size],
                layerCount = 3 + (seed[1].toInt() and 0x01),
                ridges = ridges,
                sunX = range(18, 0.22f, 0.78f),
                water = waterFor(scene, seed),
                clouds = range(22, 0.3f, 1f),
                noiseX = range(20, 0f, 50f),
                noiseY = range(21, 0f, 50f),
                scene = scene,
            )
        }

        private fun sceneOf(seed: ByteArray) = Scene.entries[(seed[25].toInt() and 0xFF) % Scene.entries.size]

        /** A valley has a lake one time in three; a coast always has the sea; dunes never have water. */
        private fun waterFor(scene: Scene, seed: ByteArray) = when (scene) {
            Scene.Valley -> (seed[19].toInt() and 0xFF) < 90
            Scene.Coast -> true
            Scene.Dunes -> false
        }

        fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
    }

    override fun equals(other: Any?) = other is WorldDna && scene == other.scene && seed.contentEquals(other.seed)
    override fun hashCode() = seed.contentHashCode() * 31 + scene.ordinal
}
