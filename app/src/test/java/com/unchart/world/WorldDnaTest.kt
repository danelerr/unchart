package com.unchart.world

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature

/** The promise of the app: the same wallet always paints the same world, and another wallet doesn't. */
class WorldDnaTest {

    private fun sign(keys: java.security.KeyPair, message: ByteArray): ByteArray =
        Signature.getInstance("Ed25519").run {
            initSign(keys.private)
            update(message)
            sign()
        }

    @Test
    fun sameKeySignsTheSameWorldEveryTime() {
        val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val message = WorldDna.SIGN_MESSAGE.encodeToByteArray()
        val first = sign(keys, message)
        val second = sign(keys, message)
        assertArrayEquals("Ed25519 is deterministic (RFC 8032)", first, second)
        assertEquals(WorldDna.fromSignature(first), WorldDna.fromSignature(second))
    }

    @Test
    fun walletPayloadAndBareSignatureGiveTheSameWorld() {
        val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val message = WorldDna.SIGN_MESSAGE.encodeToByteArray()
        val bare = sign(keys, message)
        val payload = message + bare // what Mobile Wallet Adapter's sign_messages returns
        assertArrayEquals(bare, WorldDna.signatureFrom(payload))
        assertArrayEquals(bare, WorldDna.signatureFrom(bare))
    }

    @Test
    fun anotherKeyPaintsAnotherWorld() {
        val message = WorldDna.SIGN_MESSAGE.encodeToByteArray()
        val a = WorldDna.fromSignature(sign(KeyPairGenerator.getInstance("Ed25519").generateKeyPair(), message))
        val b = WorldDna.fromSignature(sign(KeyPairGenerator.getInstance("Ed25519").generateKeyPair(), message))
        assertNotEquals(a.seedHex, b.seedHex)
    }

    @Test
    fun dnaStaysInsideItsRanges() {
        repeat(200) { i ->
            val dna = WorldDna.fromSeed(WorldDna.sha256("range-$i".encodeToByteArray()))
            assert(dna.layerCount in 3..4)
            assert(dna.sunX in 0.22f..0.78f)
            dna.ridges.zipWithNext().forEach { (far, near) -> assert(far.base > near.base) }
        }
    }
}
