package app.pennymonkey

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LogicTest {
    @Test fun formatsIndianGrouping() {
        assertEquals("₹0", Money.format(0))
        assertEquals("₹999", Money.format(99900))
        assertEquals("₹1,000", Money.format(100000))
        assertEquals("₹1,23,456.78", Money.format(12345678))
        assertEquals("₹1,00,00,000", Money.format(1000000000))
        assertEquals("-₹5.05", Money.format(-505))
    }

    @Test fun groupsWhileTyping() {
        assertEquals("₹0", Money.typed(""))
        assertEquals("₹12,34,567.5", Money.typed("1234567.5"))
        assertEquals("₹1,000.", Money.typed("1000."))
        assertEquals("₹0.05", Money.typed("0.05"))
    }

    @Test fun parsesExactPaise() {
        assertEquals(125050L, Money.parse("1,250.5"))
        assertEquals(1999L, Money.parse("19.99"))
        assertEquals(-500L, Money.parse("-5"))
        for (bad in listOf("", ".", "1.234", "abc", "1e5")) assertNull(bad, Money.parse(bad))
    }

    @Test fun keypadKeepsAmountValid() {
        fun type(keys: String) = keys.fold("") { s, k -> Money.press(s, k.toString()) }
        assertEquals("0.5", type(".5"))
        assertEquals("7", type("07"))
        assertEquals("1.23", type("1.2.34"))
        assertEquals("12345678", type("123456789"))
        assertEquals("1", type("12⌫"))
    }

    @Test fun shakeNeedsTwoJolts() {
        val d = ShakeDetector()
        assertFalse(d.onSample(3f, 1000))
        assertFalse(d.onSample(3f, 1050)) // same jolt
        assertFalse(d.onSample(1f, 1200)) // gentle movement
        assertTrue(d.onSample(3f, 1300))
        assertFalse(d.onSample(3f, 1500)) // cooling down
        assertFalse(d.onSample(3f, 4000))
        assertFalse(d.onSample(3f, 6000)) // too far apart
    }

    @Test fun monthlyRulesKeepTheirDay() {
        val jan = LocalDate.of(2027, 1, 31)
        val feb = nextDue(jan, false, 31)
        assertEquals(LocalDate.of(2027, 2, 28), feb)
        assertEquals(LocalDate.of(2027, 3, 31), nextDue(feb, false, 31))
        assertEquals(LocalDate.of(2027, 2, 7), nextDue(jan, true, 31))
    }

    @Test fun buildsDailySeries() {
        val entries = listOf(1 to 100L, 3 to 50L, 3 to 25L, 9 to 1L)
        assertEquals(listOf(100L, 0L, 75L), dailySeries(entries, 3, false))
        assertEquals(listOf(100L, 100L, 175L), dailySeries(entries, 3, true))
        assertNull(change(5, 0))
        assertEquals(-50, change(5, 10))
    }

    @Test fun csvCellsAreSafe() {
        assertEquals("Tea", csvCell("Tea"))
        assertEquals("\"a,\"\"b\"\"\"", csvCell("a,\"b\""))
        assertEquals("'=1+1", csvCell("=1+1"))
    }

    @Test fun foldsSmallSlices() {
        val groups = listOf("a" to 1L, "b" to 5L, "c" to 3L, "d" to 2L, "e" to 0L)
        assertEquals(listOf("b" to 5L, "c" to 3L, "Other" to 3L), topSlices(groups, 2))
        assertEquals(listOf("b" to 5L, "c" to 3L, "d" to 2L, "a" to 1L), topSlices(groups, 3))
    }

    @Test fun picksIconsByWholeWords() {
        assertEquals("groceries", iconFor("Groceries"))
        assertEquals("transport", iconFor("Car loan"))
        assertEquals("other", iconFor("Carpet"))
        assertEquals("interest", iconFor("Investments"))
    }

    @Test fun sortsEntries() {
        val a = Tx(1, 500, false, null, null, "", 10)
        val b = Tx(2, 100, false, null, null, "", 20)
        val name = { t: Tx -> if (t.id == 1L) "Food" else "bills" }
        assertEquals(listOf(b, a), sortTxs(listOf(a, b), Sort.NEWEST, name))
        assertEquals(listOf(a, b), sortTxs(listOf(a, b), Sort.HIGHEST, name))
        assertEquals(listOf(b, a), sortTxs(listOf(a, b), Sort.CATEGORY, name))
    }
}
