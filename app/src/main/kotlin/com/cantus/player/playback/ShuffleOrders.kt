package com.cantus.player.playback

import kotlin.random.Random

/**
 * Builds shuffle orders for the player (pure, so it is unit tested).
 *
 * Why this exists: ExoPlayer makes one shuffle order when the songs are handed to it and keeps it. Turning shuffle
 * off and on, or pressing Shuffle again on the same list, then plays the same sequence. Cantus now makes a fresh
 * order for every explicit Shuffle (Fisher–Yates, a new random seed each time) and hands it to the player.
 */
object ShuffleOrders {

    /**
     * A new order over [count] songs that starts with [first] (the song that is playing), so every other song comes
     * after it and none is skipped. Songs from [split] on (the "continue with All songs" part after Recently Added)
     * are shuffled separately and always come after the songs before [split].
     * If the result equals [previous] and another order is possible, it is made again.
     */
    fun fresh(count: Int, first: Int, split: Int = count, previous: IntArray? = null, random: Random = Random.Default): IntArray {
        if (count <= 0) return IntArray(0)
        val f = first.coerceIn(0, count - 1)
        val s = split.coerceIn(0, count)
        repeat(8) {
            val order = build(count, f, s, random)
            if (previous == null || !order.contentEquals(previous) || count - 1 < 2) return order
        }
        val order = build(count, f, s, random)
        if (previous == null || !order.contentEquals(previous)) return order
        // A random source can repeat even after several attempts. Swap two songs
        // within the same section, keeping the playing song first.
        for (i in 1 until count) {
            for (j in i + 1 until count) {
                if ((order[i] < s) == (order[j] < s)) {
                    val t = order[i]; order[i] = order[j]; order[j] = t
                    return order
                }
            }
        }
        return order // Each section has at most one remaining song.
    }

    private fun build(count: Int, first: Int, split: Int, random: Random): IntArray {
        // The part the playing song belongs to is shuffled after it; the other part keeps its place (before or after).
        val head = (0 until split).filter { it != first }.toMutableList()
        val tail = (split until count).filter { it != first }.toMutableList()
        fisherYates(head, random); fisherYates(tail, random)
        val out = ArrayList<Int>(count)
        out += first
        // Playing from the first part: the rest of it, then the continuation. Already in the continuation: the rest
        // of the continuation, and the first part (already heard) only at the very end.
        if (first < split) { out += head; out += tail } else { out += tail; out += head }
        return out.toIntArray()
    }

    /** Unbiased shuffle in place. */
    fun <T> fisherYates(list: MutableList<T>, random: Random) {
        for (i in list.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            if (i != j) { val t = list[i]; list[i] = list[j]; list[j] = t }
        }
    }

    /**
     * Songs were just added at list positions [from] until [from] + [added], and the player put them at random places
     * in its shuffle [order]. This keeps everything else where it was and moves the new songs right after the
     * playing one [current] ("Play next") or to the very end ("Add to queue"), in the order they were added.
     */
    fun placeAdded(order: IntArray, from: Int, added: Int, current: Int, next: Boolean): IntArray {
        val fresh = (from until from + added).toList()
        val rest = order.filter { it !in from until from + added }.toMutableList()
        if (!next) return (rest + fresh).toIntArray()
        val at = rest.indexOf(current).let { if (it < 0) 0 else it + 1 }
        rest.addAll(at, fresh)
        return rest.toIntArray()
    }

    /** True if [order] uses each index 0 until its size exactly once. */
    fun isPermutation(order: IntArray): Boolean = order.sorted() == order.indices.toList()
}
