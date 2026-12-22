package app.pennymonkey

import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val VIEWS = listOf("Where it went", "Cashflow", "Day by day", "Budgets", "Paid from", "Money in", "6 months")
private val VIEW_ICONS = listOf("shopping", "interest", "chart", "coin", "card", "salary", "calendar")
private val dayName = DateTimeFormatter.ofPattern("d MMM")
private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy")
private val monthShort = DateTimeFormatter.ofPattern("MMM")

/** One chart at a time, chosen from the strip or swiped to. Nothing scrolls. */
@Composable
fun DashboardScreen(store: Store, onEditBudgets: () -> Unit) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { VIEWS.size }
    val strip = rememberLazyListState()
    var back by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.now().minusMonths(back.toLong())
    val data = store.data
    val txs = data.txs.filter { YearMonth.from(it.time()) == month }

    LaunchedEffect(pager.currentPage) { strip.animateScrollToItem(maxOf(0, pager.currentPage - 1)) }

    Column(Modifier.fillMaxSize()) {
        Title("Dashboard")
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ view.tap(); back++ }) { Text("Previous") }
            Text(month.format(monthTitle), Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({ view.tap(); back-- }, enabled = back > 0) { Text("Next") }
        }
        LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(VIEWS) { i, name -> Chip(name, pager.currentPage == i, leading = { Glyph(VIEW_ICONS[i], 20.dp) }) { scope.launch { pager.animateScrollToPage(i, animationSpec = tween(300, easing = EaseInOut)) } } }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
            Box(
                Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)
                    .background(Raised, Squircle(28.dp)).border(1.dp, Line, Squircle(28.dp)).padding(18.dp),
            ) {
                val out = txs.filter { !it.isIn }
                val days = if (back == 0) LocalDate.now().dayOfMonth else month.lengthOfMonth()
                fun series(isIn: Boolean, total: Boolean) =
                    dailySeries(txs.filter { it.isIn == isIn }.map { it.time().dayOfMonth to it.amount }, days, total)
                when (page) {
                    0 -> Donut("Spent", { name -> data.categories.find { it.name == name }?.glyph ?: "other" }, out.groupBy { tx -> data.categories.find { it.id == tx.categoryId }?.name ?: "Uncategorised" }.totals())
                    1 -> CashChart(series(true, true), series(false, true), month, bars = false)
                    2 -> CashChart(series(true, false), series(false, false), month, bars = true)
                    3 -> BudgetChart(data.categories, out, onEditBudgets)
                    4 -> Donut("Paid", { name -> if (data.cards.any { it.name == name }) "card" else "coin" }, out.groupBy { tx -> data.cards.find { it.id == tx.cardId }?.name ?: "Cash or no card" }.totals())
                    5 -> Donut("Received", { name -> data.categories.find { it.name == name }?.glyph ?: "other" }, txs.filter { it.isIn }.groupBy { tx -> data.categories.find { it.id == tx.categoryId }?.name ?: "Uncategorised" }.totals())
                    else -> MonthsChart(data.txs, YearMonth.now())
                }
            }
        }
    }
}

private fun Map<String, List<Tx>>.totals() = map { (name, list) -> name to list.sumOf { it.amount } }

/** Steps of ink: enough to tell slices apart without any colour. */
@Composable
private fun sliceColors() = listOf(1f, 0.72f, 0.52f, 0.38f, 0.27f, 0.18f).map { Ink.copy(alpha = it) }

@Composable
private fun Donut(label: String, icon: (String) -> String, groups: List<Pair<String, Long>>) {
    val slices = topSlices(groups, 5)
    if (slices.isEmpty()) return Empty("Nothing recorded for this month.")
    val total = slices.sumOf { it.second }
    val colors = sliceColors()
    var picked by remember(slices) { mutableStateOf<Int?>(null) }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(500, easing = EaseInOut)) }
    val shown = picked?.let(slices::getOrNull)

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = "$label pie chart" }) {
                val d = minOf(size.width, size.height) - 36.dp.toPx()
                if (d <= 0) return@Canvas
                var start = -90f
                slices.forEachIndexed { i, (_, amount) ->
                    val sweep = 360f * amount / total
                    val width = if (picked == i) 30.dp.toPx() else 22.dp.toPx()
                    // Round ends reach past the arc by half the stroke, so pull them in
                    val cap = if (slices.size > 1) Math.toDegrees((width / d).toDouble()).toFloat() + 1.5f else 0f
                    drawArc(
                        colors[i], start + cap, maxOf(0.1f, sweep - cap * 2) * grow.value, useCenter = false,
                        topLeft = Offset((size.width - d) / 2, (size.height - d) / 2), size = Size(d, d),
                        style = Stroke(width, cap = StrokeCap.Round),
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(shown?.first ?: label, color = Muted, fontSize = 13.sp, maxLines = 1)
                Text(Money.format(shown?.second ?: total), fontSize = 26.sp)
            }
        }
        slices.forEachIndexed { i, (name, amount) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 36.dp).clickable { picked = if (picked == i) null else i },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).background(colors[i], CircleShape))
                Glyph(icon(name), 22.dp, Modifier.padding(start = 10.dp))
                Text(name, Modifier.weight(1f).padding(horizontal = 8.dp), fontSize = 14.sp, maxLines = 1)
                Text("${amount * 100 / total}%", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
                Text(Money.format(amount), fontSize = 14.sp)
            }
        }
    }
}

/** Received and spent by day, as running-total lines or as paired bars. Tap to read a day. */
@Composable
private fun CashChart(received: List<Long>, spent: List<Long>, month: YearMonth, bars: Boolean) {
    var picked by remember(received, spent) { mutableStateOf<Int?>(null) }
    val top = maxOf(received.maxOrNull() ?: 0, spent.maxOrNull() ?: 0, 1)
    val at = (picked ?: (received.size - 1)).coerceIn(0, received.size - 1)
    val green = In
    val red = Out
    val grid = Line
    val guide = Muted

    Column(Modifier.fillMaxSize()) {
        Text(month.atDay(at + 1).format(dayName), color = Muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text("In " + Money.format(received[at]), fontSize = 20.sp, color = green)
            Text("Out " + Money.format(spent[at]), fontSize = 20.sp, color = red)
        }
        Canvas(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp)
                .semantics { contentDescription = if (bars) "Daily bar chart" else "Running total line chart" }
                .pointerInput(received.size) {
                    detectTapGestures { tap -> picked = (tap.x / size.width * received.size).toInt().coerceIn(0, received.size - 1) }
                },
        ) {
            for (i in 0..4) drawLine(grid, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1.dp.toPx())
            val slot = size.width / received.size
            fun x(i: Int) = slot * (i + 0.5f)
            fun y(v: Long) = size.height * (1f - v.toFloat() / top)
            picked?.let { drawLine(guide, Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx()) }
            for ((values, color) in listOf(received to green, spent to red)) {
                val side = if (color == green) -1 else 1
                if (bars) {
                    val w = minOf(slot * 0.38f, 14.dp.toPx())
                    values.forEachIndexed { i, v ->
                        if (v > 0) drawRoundRect(color, Offset(x(i) + side * w / 2 - w / 2, y(v)), Size(w, size.height - y(v)), CornerRadius(w / 2))
                    }
                } else {
                    val line = Path()
                    values.forEachIndexed { i, v ->
                        // Level handles give a smooth curve that never dips below a real value
                        if (i == 0) line.moveTo(x(i), y(v)) else {
                            val mid = (x(i - 1) + x(i)) / 2
                            line.cubicTo(mid, y(values[i - 1]), mid, y(v), x(i), y(v))
                        }
                    }
                    val fill = Path().apply { addPath(line); lineTo(x(values.size - 1), size.height); lineTo(x(0), size.height); close() }
                    drawPath(fill, color.copy(alpha = 0.12f))
                    drawPath(line, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(color, 5.dp.toPx(), Offset(x(at), y(values[at])))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(month.atDay(1).format(dayName), fontSize = 11.sp, color = Muted)
            Text("Top " + Money.format(top), fontSize = 11.sp, color = Muted)
            Text(month.atDay(received.size).format(dayName), fontSize = 11.sp, color = Muted)
        }
    }
}

/** Spending against each budget: the track is the limit, the bar is what has gone. */
@Composable
private fun BudgetChart(categories: List<Category>, out: List<Tx>, onEdit: () -> Unit) {
    val spent = out.groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }
    val rows = categories.filter { it.budget != null }
        .sortedByDescending { (spent[it.id] ?: 0L).toDouble() / (it.budget ?: 1L) }.take(8)

    Column(Modifier.fillMaxSize()) {
        if (rows.isEmpty()) Empty("No budgets yet.")
        rows.forEach { c ->
            val used = spent[c.id] ?: 0L
            val budget = c.budget ?: 1L
            val over = used > budget
            val color = if (over) Out else Ink
            val track = Line
            Column(Modifier.weight(1f, fill = false).padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(c.glyph, 22.dp, Modifier.padding(end = 8.dp))
                    Text(c.name, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1)
                    Text(Money.format(used) + " of " + Money.format(budget), fontSize = 13.sp, color = if (over) Out else Muted)
                }
                Canvas(Modifier.padding(top = 6.dp).fillMaxWidth().height(12.dp)) {
                    drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
                    val w = size.width * (used.toFloat() / budget).coerceIn(0f, 1f)
                    if (w > 0) drawRoundRect(color, size = Size(maxOf(w, size.height), size.height), cornerRadius = CornerRadius(size.height / 2))
                }
            }
        }
        TextButton(onEdit) { Text("Edit budgets") }
    }
}

@Composable
private fun MonthsChart(all: List<Tx>, now: YearMonth) {
    val months = (5 downTo 0).map { now.minusMonths(it.toLong()) }
    val totals = months.map { m ->
        val txs = all.filter { YearMonth.from(it.time()) == m }
        txs.filter { it.isIn }.sumOf { it.amount } to txs.filter { !it.isIn }.sumOf { it.amount }
    }
    var picked by remember { mutableIntStateOf(5) }
    val top = maxOf(totals.maxOf { maxOf(it.first, it.second) }, 1)
    val green = In
    val red = Out
    val grid = Line

    Column(Modifier.fillMaxSize()) {
        Text(months[picked].format(monthTitle), color = Muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text("In " + Money.format(totals[picked].first), fontSize = 20.sp, color = green)
            Text("Out " + Money.format(totals[picked].second), fontSize = 20.sp, color = red)
        }
        Canvas(
            Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp)
                .semantics { contentDescription = "Six month bar chart" }
                .pointerInput(Unit) { detectTapGestures { picked = (it.x / size.width * 6).toInt().coerceIn(0, 5) } },
        ) {
            for (i in 0..4) drawLine(grid, Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1.dp.toPx())
            val slot = size.width / 6
            val w = slot * 0.3f
            totals.forEachIndexed { i, (received, spent) ->
                val alpha = if (i == picked) 1f else 0.45f
                listOf(received to green, spent to red).forEachIndexed { k, (v, color) ->
                    val h = size.height * v / top
                    drawRoundRect(color.copy(alpha = alpha), Offset(slot * i + slot * 0.18f + k * (w + 4.dp.toPx()), size.height - h), Size(w, h), CornerRadius(w / 2))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            months.forEach { Text(it.format(monthShort), Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 11.sp, color = Muted) }
        }
    }
}
