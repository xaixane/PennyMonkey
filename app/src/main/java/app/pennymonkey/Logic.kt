package app.pennymonkey

import java.time.LocalDate
import java.time.YearMonth

/** The date after [date]. Monthly rules keep their day, clamped to short months. */
fun nextDue(date: LocalDate, weekly: Boolean, anchorDay: Int): LocalDate {
    if (weekly) return date.plusWeeks(1)
    val month = YearMonth.from(date).plusMonths(1)
    return month.atDay(minOf(anchorDay, month.lengthOfMonth()))
}

/** One amount per day of the month, from the 1st to [days]; running totals when [cumulative]. */
fun dailySeries(entries: List<Pair<Int, Long>>, days: Int, cumulative: Boolean): List<Long> {
    val perDay = LongArray(days)
    for ((day, amount) in entries) if (day in 1..days) perDay[day - 1] += amount
    if (cumulative) for (i in 1 until days) perDay[i] += perDay[i - 1]
    return perDay.toList()
}

/** Percentage change, or null when there is nothing to compare with. */
fun change(now: Long, before: Long): Int? = if (before <= 0) null else ((now - before) * 100 / before).toInt()

/** The biggest [keep] groups, with the rest folded into "Other". */
fun topSlices(groups: List<Pair<String, Long>>, keep: Int): List<Pair<String, Long>> {
    val sorted = groups.filter { it.second > 0 }.sortedByDescending { it.second }
    if (sorted.size <= keep + 1) return sorted
    return sorted.take(keep) + ("Other" to sorted.drop(keep).sumOf { it.second })
}

/** A CSV field. Text that a spreadsheet would run as a formula gets a leading quote mark. */
fun csvCell(value: String): String {
    val safe = if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
    return if (safe.any { it in ",\"\n\r" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
}
