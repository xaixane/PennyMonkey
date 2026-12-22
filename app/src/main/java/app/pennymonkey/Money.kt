package app.pennymonkey

import kotlin.math.abs

/** Money is held in paise (Long), never floating point. */
object Money {
    /** Indian grouping: 12345678 paise is ₹1,23,456.78 */
    fun format(paise: Long): String {
        val rupees = (abs(paise) / 100).toString()
        val cents = abs(paise) % 100
        val grouped = if (rupees.length <= 3) rupees else
            rupees.dropLast(3).reversed().chunked(2).joinToString(",").reversed() + "," + rupees.takeLast(3)
        val tail = if (cents == 0L) "" else "." + cents.toString().padStart(2, '0')
        return (if (paise < 0) "-" else "") + "₹" + grouped + tail
    }

    /** The keypad text with grouping, keeping a half-typed decimal: "123456." to "₹1,23,456." */
    fun typed(raw: String): String {
        val whole = raw.substringBefore('.').toLongOrNull() ?: 0
        return format(whole * 100) + if ('.' in raw) "." + raw.substringAfter('.') else ""
    }

    /** "1,250.5" to 125050. Null when it is not an amount. */
    fun parse(text: String): Long? {
        val t = text.trim().replace(",", "")
        if (!Regex("-?(\\d{1,10}(\\.\\d{0,2})?|\\.\\d{1,2})").matches(t)) return null
        return t.toBigDecimal().movePointRight(2).toLong()
    }

    /** The amount text after one keypad press. */
    fun press(current: String, key: String): String = when {
        key == "⌫" -> current.dropLast(1)
        key == "." -> if ('.' in current) current else current.ifEmpty { "0" } + "."
        '.' in current && current.substringAfter('.').length >= 2 -> current
        current == "0" -> key
        current.substringBefore('.').length >= 8 && '.' !in current -> current
        else -> current + key
    }
}
