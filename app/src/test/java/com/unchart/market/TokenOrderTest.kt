package com.unchart.market

import org.junit.Assert.assertEquals
import org.junit.Test

class TokenOrderTest {
    private val mine = listOf("solana", "bitcoin", "bonk", "seeker", "ethereum", "jupiter", "zcash")
    private fun coin(id: String, price: Double = 1.0) = Coin(id, id.uppercase(), price, 0.0, 0.0, 1L)

    /** December 13: ETH was the fifth, another token was followed from the sheet, and ETH was gone from the row for good. */
    @Test fun followingATokenFromBelowNeverTakesAnothersPlace() {
        assertEquals(listOf("solana", "bitcoin", "bonk", "seeker", "ethereum"), railOf(mine, "solana"))
        assertEquals(listOf("solana", "bitcoin", "bonk", "seeker", "ethereum", "zcash"), railOf(mine, "zcash"))
        assertEquals("and back", listOf("solana", "bitcoin", "bonk", "seeker", "ethereum"), railOf(mine, "ethereum"))
    }

    @Test fun theRowFollowsTheList() {
        assertEquals(listOf("ethereum", "solana", "bitcoin", "bonk", "seeker"), railOf(listOf("ethereum") + (mine - "ethereum"), "solana"))
        assertEquals(listOf("solana", "bitcoin"), railOf(listOf("solana", "bitcoin"), "bitcoin"))
        assertEquals("followed but taken out of the list", listOf("solana", "monad"), railOf(listOf("solana"), "monad"))
        assertEquals(listOf("solana"), railOf(listOf("solana"), null))
        assertEquals(emptyList<String>(), railOf(emptyList(), null))
    }

    /** The prices asked for before a change arrive after it. */
    @Test fun aLateAnswerNeverUndoesTheOrder() {
        val known = listOf(coin("solana"), coin("ethereum", 5.0))
        val late = listOf(coin("bitcoin", 2.0), coin("solana", 3.0), coin("wif"))
        val now = listOf("ethereum", "solana", "bitcoin", "zcash")
        val readings = readingsInOrder(now, known, late)
        assertEquals("in the order of now, without the one taken out", listOf("ethereum", "solana", "bitcoin"), readings.map { it.id })
        assertEquals("fresh where there is one, what it had where there isn't", listOf(5.0, 3.0, 2.0), readings.map { it.price })
    }
}
