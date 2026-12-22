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

private val ICON_WORDS = listOf(
    "groceries" to "grocer|supermarket|vegetable", "coffee" to "coffee|cafe|tea", "food" to "food|dining|restaurant|lunch|dinner",
    "pizza" to "pizza|snack|swiggy|zomato", "fuel" to "fuel|petrol|diesel", "transport" to "transport|car|cab|auto|uber|bus|metro",
    "rent" to "rent|home|house", "power" to "electric|power", "water" to "water", "phone" to "phone|mobile|recharge|internet",
    "bills" to "bill|utility|utilities|emi", "clothes" to "cloth|apparel", "shopping" to "shop", "health" to "health|medic|doctor|pharma",
    "sport" to "gym|sport|fitness", "game" to "game", "music" to "music", "fun" to "entertain|movie|fun|netflix",
    "travel" to "travel|trip|flight|holiday", "education" to "educat|school|college|course|fees", "book" to "book",
    "pet" to "pet|dog|cat", "baby" to "baby|kid|child", "repair" to "repair|service|maintenance", "love" to "donat|charity",
    "salary" to "salary|payroll|wage", "freelance" to "freelance|client|consult", "refund" to "refund|cashback|reimburse",
    "gift" to "gift|bonus", "interest" to "interest|dividend|invest|sip|stock", "bank" to "bank|loan", "coin" to "cash|saving",
)

/** The icon that fits a category name, by whole-word start, so "Carpet" is not a car. */
fun iconFor(name: String): String {
    val words = name.lowercase().split(Regex("[^a-z]+"))
    return ICON_WORDS.firstOrNull { (_, stems) ->
        stems.split('|').any { stem -> words.any { it == stem || (stem.length > 3 && it.startsWith(stem)) } }
    }?.first ?: "other"
}

enum class Sort(val label: String) { NEWEST("Newest"), OLDEST("Oldest"), HIGHEST("Highest"), LOWEST("Lowest"), CATEGORY("Category") }

fun sortTxs(txs: List<Tx>, sort: Sort, category: (Tx) -> String): List<Tx> = when (sort) {
    Sort.NEWEST -> txs.sortedByDescending { it.at }
    Sort.OLDEST -> txs.sortedBy { it.at }
    Sort.HIGHEST -> txs.sortedByDescending { it.amount }
    Sort.LOWEST -> txs.sortedBy { it.amount }
    Sort.CATEGORY -> txs.sortedWith(compareBy<Tx> { category(it).lowercase() }.thenByDescending { it.at })
}
