package app.pennymonkey

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** This month at a glance: the web app's figures, cashflow chart, budgets and top categories. */
@Composable
fun DashboardScreen(store: Store, onEditBudgets: () -> Unit) {
    val data = store.data
    val month = YearMonth.now()
    val current = data.txs.filter { YearMonth.from(it.time()) == month }
    val previous = data.txs.filter { YearMonth.from(it.time()) == month.minusMonths(1) }
    val received = current.filter { it.isIn }.sumOf { it.amount }
    val spent = current.filter { !it.isIn }.sumOf { it.amount }
    val net = received - spent
    var mode by rememberSaveable { mutableStateOf("total") }
    var side by rememberSaveable { mutableStateOf("out") }

    fun versus(now: Long, isIn: Boolean): String {
        val pct = change(now, previous.filter { it.isIn == isIn }.sumOf { it.amount }) ?: return ""
        return (if (pct >= 0) "+" else "") + "$pct% on last month"
    }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        Title("Dashboard")
        Figures(
            Triple("Received", Money.format(received), In),
            Triple("Spent", Money.format(spent), Out),
            Triple("Saved", if (received > 0) "${(net * 100 / received).coerceIn(0, 100)}%" else "0%", Ink),
        )
        Text(
            listOf(
                versus(received, true).let { if (it.isEmpty()) "" else "Received $it. " },
                versus(spent, false).let { if (it.isEmpty()) "" else "Spent $it. " },
                "Net " + Money.format(net),
            ).joinToString(""),
            color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        Section("Cashflow")
        Segmented(listOf("total" to "Total", "daily" to "Daily"), mode, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { mode = it }
        val days = LocalDate.now().dayOfMonth
        fun series(isIn: Boolean) =
            dailySeries(current.filter { it.isIn == isIn }.map { it.time().dayOfMonth to it.amount }, days, mode == "total")
        CashflowChart(series(true), series(false), month)

        val budgeted = data.categories.filter { it.budget != null }
        val byCategory = current.filter { !it.isIn }.groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
        Section("Budgets", "Edit", onEditBudgets)
        if (budgeted.isEmpty()) Empty("No budgets yet. Add them in Settings.")
        else {
            val limit = budgeted.sumOf { it.budget ?: 0L }
            val used = budgeted.sumOf { byCategory[it.id] ?: 0L }
            Figures(
                Triple("Total budget", Money.format(limit), Ink),
                Triple("Spent", Money.format(used), Ink),
                Triple(if (used > limit) "Over" else "Left", Money.format(kotlin.math.abs(limit - used)), if (used > limit) Out else Ink),
            )
            budgeted.forEach { c ->
                val use = byCategory[c.id] ?: 0L
                val budget = c.budget ?: 0L
                val over = use > budget
                Meter(
                    c.name,
                    if (over) "Over by " + Money.format(use - budget) else Money.format(budget - use) + " left",
                    if (budget > 0) use.toFloat() / budget else 0f,
                    if (over) Out else Ink,
                )
            }
        }

        Section("Top categories")
        Segmented(listOf("out" to "Spent", "in" to "Received"), side, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { side = it }
        val groups = current.filter { it.isIn == (side == "in") }
            .groupBy { tx -> data.categories.find { it.id == tx.categoryId }?.name ?: if (tx.isIn) "Money in" else "Uncategorised" }
            .map { (name, list) -> name to list.sumOf { it.amount } }
            .sortedByDescending { it.second }
        val total = groups.sumOf { it.second }
        if (total == 0L) Empty("Nothing this month yet.")
        groups.forEachIndexed { rank, (name, amount) ->
            val share = amount.toFloat() / total
            // Colour follows rank, stepping down in grey
            Meter(name, Money.format(amount) + ", " + (share * 100).toInt() + "%", share, Ink.copy(alpha = maxOf(0.35f, 1f - rank * 0.15f)))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Meter(label: String, figure: String, fraction: Float, color: androidx.compose.ui.graphics.Color) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 14.sp)
            Text(figure, fontSize = 14.sp)
        }
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).background(Raised, RoundedCornerShape(3.dp))) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color, RoundedCornerShape(3.dp)))
        }
    }
}

/** Received and spent by day. Tap to read a day's figures. */
@Composable
private fun CashflowChart(received: List<Long>, spent: List<Long>, month: YearMonth) {
    var picked by remember(received, spent) { mutableStateOf<Int?>(null) }
    val top = maxOf(received.maxOrNull() ?: 0, spent.maxOrNull() ?: 0, 1)
    val day = DateTimeFormatter.ofPattern("d MMM")
    val at = picked ?: (received.size - 1)
    val green = In
    val red = Out
    val grid = Line
    val guide = Muted

    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(month.atDay(at + 1).format(day), fontSize = 13.sp, color = Muted)
            Text("In " + Money.format(received[at]), fontSize = 13.sp, color = green)
            Text("Out " + Money.format(spent[at]), fontSize = 13.sp, color = red)
        }
        Text("Scale top " + Money.format(top), fontSize = 11.sp, color = Muted)
        Canvas(
            Modifier.fillMaxWidth().height(180.dp).padding(vertical = 8.dp)
                .semantics { contentDescription = "Cashflow chart for this month" }
                .pointerInput(received.size) {
                    detectTapGestures { tap ->
                        picked = (tap.x / size.width * (received.size - 1)).plus(0.5f).toInt().coerceIn(0, received.size - 1)
                    }
                },
        ) {
            for (i in 0..3) drawLine(grid, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.dp.toPx())
            fun x(i: Int) = if (received.size == 1) size.width / 2 else size.width * i / (received.size - 1)
            fun y(v: Long) = size.height * (1f - v.toFloat() / top)
            for ((values, color) in listOf(received to green, spent to red)) {
                val path = Path()
                values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
                drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawCircle(color, 4.dp.toPx(), Offset(x(at), y(values[at])))
            }
            picked?.let { drawLine(guide, Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx()) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(month.atDay(1).format(day), fontSize = 11.sp, color = Muted)
            Text(month.atDay(received.size).format(day), fontSize = 11.sp, color = Muted)
        }
    }
}
