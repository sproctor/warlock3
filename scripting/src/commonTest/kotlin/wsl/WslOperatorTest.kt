package warlockfe.warlock3.scripting.wsl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WslOperatorTest {
    private fun num(value: Int) = WslNumber(value.toDouble())

    // --- additive ---

    @Test
    fun add_numbers() {
        val result = WslBinaryOperator.ADD.getValue(num(2), num(3))
        assertTrue(result.isNumeric())
        assertEquals("5", result.toString())
    }

    @Test
    fun add_stringsConcatenates() {
        val result = WslBinaryOperator.ADD.getValue(WslString("foo"), WslString("bar"))
        assertEquals("foobar", result.toString())
    }

    @Test
    fun add_numberAndStringConcatenates() {
        // Non-numeric string forces string concatenation
        val result = WslBinaryOperator.ADD.getValue(num(2), WslString("abc"))
        assertEquals("2abc", result.toString())
    }

    @Test
    fun subtract_numbers() {
        val result = WslBinaryOperator.SUB.getValue(num(10), num(4))
        assertEquals("6", result.toString())
    }

    @Test
    fun subtract_nonNumericThrows() {
        assertFailsWith<WslRuntimeException> {
            WslBinaryOperator.SUB.getValue(WslString("abc"), num(1))
        }
    }

    // --- multiplicative ---

    @Test
    fun multiply_numbers() {
        val result = WslBinaryOperator.MULT.getValue(num(6), num(7))
        assertEquals("42", result.toString())
    }

    @Test
    fun multiply_stringRepeats() {
        val result = WslBinaryOperator.MULT.getValue(WslString("ab"), num(3))
        assertEquals("ababab", result.toString())
    }

    @Test
    fun multiply_nonNumericSecondArgThrows() {
        assertFailsWith<WslRuntimeException> {
            WslBinaryOperator.MULT.getValue(num(2), WslString("abc"))
        }
    }

    @Test
    fun divide_numbers() {
        val result = WslBinaryOperator.DIV.getValue(num(10), num(4))
        assertEquals("2.5", result.toString())
    }

    @Test
    fun divide_byZeroThrows() {
        assertFailsWith<WslRuntimeException> {
            WslBinaryOperator.DIV.getValue(num(1), num(0))
        }
    }

    // --- infix ---

    @Test
    fun contains_substring() {
        val yes = WslBinaryOperator.CONTAINS.getValue(WslString("hello world"), WslString("World"))
        assertTrue(yes.toBoolean())
        val no = WslBinaryOperator.CONTAINS.getValue(WslString("hello world"), WslString("xyz"))
        assertFalse(no.toBoolean())
    }

    @Test
    fun contains_mapChecksKeyPresence() {
        val map = WslMap(mapOf("key" to WslString("value")))
        assertTrue(WslBinaryOperator.CONTAINS.getValue(map, WslString("key")).toBoolean())
        assertFalse(WslBinaryOperator.CONTAINS.getValue(map, WslString("absent")).toBoolean())
    }

    @Test
    fun containsRegex_matches() {
        val yes = WslBinaryOperator.CONTAINSRE.getValue(WslString("order 66"), WslString("[0-9]+"))
        assertTrue(yes.toBoolean())
        val no = WslBinaryOperator.CONTAINSRE.getValue(WslString("no digits"), WslString("[0-9]+"))
        assertFalse(no.toBoolean())
    }

    @Test
    fun containsRegex_takesSlashesAsMatchreDoes() {
        fun containsRegex(regex: String) = WslBinaryOperator.CONTAINSRE.getValue(WslString("an Orc"), WslString(regex)).toBoolean()
        assertTrue(containsRegex("/Orc$/"))
        assertFalse(containsRegex("/orc/"))
        assertTrue(containsRegex("/orc/i"))
        assertFailsWith<WslRuntimeException> { containsRegex("/(/") }
    }
}
