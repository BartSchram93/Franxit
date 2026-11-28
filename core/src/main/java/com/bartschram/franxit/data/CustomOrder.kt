package com.bartschram.franxit.data

/**
 * Your own order of the products on the Overview, kept as their ids, first to last. Products not in it yet (added since
 * you last arranged them) come first, newest first: you see what you just added. Products gone are simply skipped.
 */
object CustomOrder {

    /** [items] in your order ([saved]); the ones it doesn't have yet first, as they come in [items] (newest first). */
    fun <T> apply(items: List<T>, saved: List<Long>, id: (T) -> Long): List<T> {
        val place = saved.withIndex().associate { (i, value) -> value to i }
        val (known, new) = items.partition { id(it) in place }
        return new + known.sortedBy { place.getValue(id(it)) }
    }

    /** The ids in [shown] order with [moved] taken out and put where [target] is (before it going up, after going down). */
    fun move(shown: List<Long>, moved: Long, target: Long): List<Long> {
        val from = shown.indexOf(moved)
        val to = shown.indexOf(target)
        if (from < 0 || to < 0 || from == to) return shown
        return shown.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Kept as text ("12,7,3"), read back leniently. */
    fun encode(ids: List<Long>): String = ids.joinToString(",")

    fun decode(text: String?): List<Long> = text.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }
}
