package app.amphora.sdk.pad

/**
 * Who plays as whom: seat 0 is player 1. A controller that comes back gets its old seat when that is free.
 * [T] tells the controllers apart while they are connected, their key also after that.
 */
internal class PadSeats<T : Any>(private val count: Int = MOST) {
    private val seats = arrayOfNulls<Any>(count)
    private val before = HashMap<String, Int>()

    /** The controllers in the order of their seats. */
    val taken: List<Pair<Int, T>> get() = seats.withIndex().mapNotNull { (n, who) -> at(who)?.let { n to it } }

    fun seatOf(who: T): Int? = seats.indexOf(who).takeIf { it >= 0 }

    fun at(seat: Int): T? = at(seats.getOrNull(seat))

    /** A seat for [who], or null when all are taken. */
    fun sit(who: T, key: String): Int? {
        seatOf(who)?.let { return it }
        val seat = before[key]?.takeIf { seats[it] == null } ?: seats.indexOfFirst { it == null }
        if (seat < 0) return null
        seats[seat] = who
        before[key] = seat
        return seat
    }

    /** [who] goes on where [other] was. */
    fun takeOver(who: T, key: String, other: T): Int? {
        val seat = seatOf(other) ?: return sit(who, key)
        seats[seat] = who
        before[key] = seat
        return seat
    }

    fun leave(who: T): Int? = seatOf(who)?.also { seats[it] = null }

    /** Moves whoever sits in [seat] one up, in place of the one before. The seats that changed, or null. */
    fun up(seat: Int): Pair<Int, Int>? {
        val mine = seats.getOrNull(seat) ?: return null
        val other = (seat - 1 downTo 0).firstOrNull { seats[it] != null } ?: return null
        seats[seat] = seats[other]
        seats[other] = mine
        // Also for when they are away and come back.
        for (entry in before) entry.setValue(when (entry.value) { seat -> other; other -> seat; else -> entry.value })
        return other to seat
    }

    @Suppress("UNCHECKED_CAST")
    private fun at(who: Any?): T? = who as T?

    companion object {
        /** The engine takes no more. */
        const val MOST: Int = 16
    }
}
