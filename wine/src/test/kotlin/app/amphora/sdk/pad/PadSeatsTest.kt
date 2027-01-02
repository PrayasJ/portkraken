package app.amphora.sdk.pad

import app.amphora.sdk.internal.AmphoraJson
import app.amphora.sdk.internal.session.SessionGamepad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PadSeatsTest {
    @Test fun `players sit in the order they come`() {
        val seats = PadSeats<Int>()
        assertEquals(0, seats.sit(7, "a"))
        assertEquals(1, seats.sit(3, "b"))
        assertEquals(0, seats.sit(7, "a"))
        assertEquals(listOf(0 to 7, 1 to 3), seats.taken)
    }

    @Test fun `one that comes back gets its seat again`() {
        val seats = PadSeats<Int>()
        seats.sit(1, "a"); seats.sit(2, "b")
        assertEquals(0, seats.leave(1))
        // Android gives it a new number.
        assertEquals(0, seats.sit(9, "a"))
        // Not when somebody else sits there meanwhile.
        seats.leave(9); seats.sit(4, "c")
        assertEquals(2, seats.sit(10, "a"))
    }

    @Test fun `a real one takes over from the screen`() {
        val seats = PadSeats<Int>()
        seats.sit(-100, "screen")
        assertEquals(0, seats.takeOver(5, "a", -100))
        assertNull(seats.seatOf(-100))
        assertNull(seats.leave(-100))
        assertEquals(5, seats.at(0))
    }

    @Test fun `moving up changes places over empty seats`() {
        val seats = PadSeats<Int>()
        seats.sit(1, "a"); seats.sit(2, "b"); seats.sit(3, "c"); seats.leave(2)
        assertEquals(0 to 2, seats.up(2))
        assertEquals(listOf(0 to 3, 2 to 1), seats.taken)
        assertNull(seats.up(0))
        assertNull(seats.up(1))
    }

    @Test fun `changed places are kept by those who come back`() {
        val seats = PadSeats<Int>()
        seats.sit(1, "a"); seats.sit(2, "b"); seats.up(1)
        seats.leave(1); seats.leave(2)
        assertEquals(1, seats.sit(8, "a"))
        assertEquals(0, seats.sit(9, "b"))
    }

    @Test fun `there is an end to it`() {
        val seats = PadSeats<Int>(2)
        seats.sit(1, "a"); seats.sit(2, "b")
        assertNull(seats.sit(3, "c"))
    }

    @Test fun `the order is remembered for those away too`() {
        val book = PadBook(order = listOf("a", "b", "c"))
        assertEquals(listOf("c", "a", "b"), book.ordered(listOf("c", "a")).order)
        assertEquals(listOf("b", "new", "newer"), book.sort(listOf("new", "b", "newer")) { it })
    }

    @Test fun `a book written before the shaking switch has it on`() {
        assertEquals(true, AmphoraJson.decodeFromString(PadBook.serializer(), """{"order":["a"],"swapped":[]}""").vibrate)
    }

    @Test fun `swapping goes both ways`() {
        for (b in listOf(SessionGamepad.BTN_A, SessionGamepad.BTN_B, SessionGamepad.BTN_X, SessionGamepad.BTN_Y, SessionGamepad.BTN_LB)) assertEquals(b, SessionGamepad.swapped(SessionGamepad.swapped(b)))
        assertEquals(SessionGamepad.BTN_B, SessionGamepad.swapped(SessionGamepad.BTN_A))
    }
}
