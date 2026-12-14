package com.unchart.market

/** How many of the person's tokens are always on the main screen. */
const val RAIL_TOKENS = 5

/**
 * The tokens on the main screen: the first [RAIL_TOKENS] of the person's list, always, in their order. If they follow
 * one that isn't among them, it comes after them, in a place of its own: it never takes another token's.
 */
fun railOf(mine: List<String>, followed: String?): List<String> {
    val first = mine.take(RAIL_TOKENS)
    return if (followed == null || followed in first) first else first + followed
}

/**
 * The readings of the person's tokens, in the order of the list as it is now. [fresh] ones replace the [known] ones of
 * the same token; a token with no fresh reading keeps the one it had. The order never comes from the answer: it may
 * arrive after a token was added, moved or taken out.
 */
fun readingsInOrder(order: List<String>, known: List<Coin>, fresh: List<Coin>): List<Coin> {
    val byId = known.associateBy { it.id } + fresh.associateBy { it.id }
    return order.mapNotNull(byId::get)
}
