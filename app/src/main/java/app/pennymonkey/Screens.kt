package app.pennymonkey

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun Tx.time() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
private val dateTime = DateTimeFormatter.ofPattern("d MMM, h:mm a")
private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy")

@Composable
fun ActivityScreen(store: Store) {
    val data = store.data
    var month by remember { mutableStateOf(YearMonth.now()) }
    var removing by remember { mutableStateOf<Tx?>(null) }
    val txs = data.txs.filter { YearMonth.from(it.time()) == month }
    val view = LocalView.current

    Column {
        Title("Activity")
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ view.tap(); month = month.minusMonths(1) }) { Text("Previous") }
            Text(month.format(monthName), Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton({ view.tap(); month = month.plusMonths(1) }, enabled = month < YearMonth.now()) { Text("Next") }
        }
        val received = txs.filter { it.isIn }.sumOf { it.amount }
        val spentNow = txs.filter { !it.isIn }.sumOf { it.amount }
        Figures(
            Triple("Money in", Money.format(received), In),
            Triple("Money out", Money.format(spentNow), Out),
            Triple("Saved", Money.format(received - spentNow), if (received < spentNow) Out else Ink),
        )
        if (txs.isEmpty()) Empty("Nothing recorded this month.")
        LazyColumn {
            items(txs, key = { it.id }) { tx ->
                val category = data.categories.find { it.id == tx.categoryId }?.name ?: if (tx.isIn) "Money in" else "Uncategorised"
                val card = data.cards.find { it.id == tx.cardId }?.name
                Entry(
                    title = tx.note.ifEmpty { category },
                    detail = listOfNotNull(category.takeIf { tx.note.isNotEmpty() }, card, tx.time().format(dateTime)).joinToString(" · "),
                    figure = (if (tx.isIn) "+" else "-") + Money.format(tx.amount),
                    tone = if (tx.isIn) In else Out,
                    onClick = { removing = tx },
                )
            }
        }
    }
    removing?.let { tx ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Delete this entry?") },
            text = { Text(Money.format(tx.amount) + if (tx.note.isEmpty()) "" else " · ${tx.note}") },
            confirmButton = { TextButton({ view.confirm(); store.deleteTx(tx.id); removing = null }) { Text("Delete", color = Out) } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun BudgetsScreen(store: Store) {
    val data = store.data
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    val spent = data.txs.filter { !it.isIn && YearMonth.from(it.time()) == YearMonth.now() }
        .groupBy { it.categoryId }.mapValues { e -> e.value.sumOf { it.amount } }

    Column {
        Title("Budgets", "Add category") { adding = true }
        val budgeted = data.categories.filter { it.budget != null }
        val limit = budgeted.sumOf { it.budget ?: 0L }
        val used = budgeted.sumOf { spent[it.id] ?: 0L }
        if (limit > 0) Figures(
            Triple("Budgeted", Money.format(limit), Ink),
            Triple("Spent", Money.format(used), Ink),
            Triple(if (used > limit) "Over" else "Left", Money.format(kotlin.math.abs(limit - used)), if (used > limit) Out else Ink),
        ) else HorizontalDivider(color = Line)
        if (data.categories.isEmpty()) Empty("No categories yet. Add one, then set its monthly budget.")
        LazyColumn {
            items(data.categories, key = { it.id }) { c ->
                val used = spent[c.id] ?: 0
                val budget = c.budget
                val over = budget != null && used > budget
                Entry(
                    title = c.name,
                    detail = when {
                        budget == null -> "No budget set"
                        over -> "Over by " + Money.format(used - budget)
                        else -> Money.format(budget - used) + " left of " + Money.format(budget)
                    },
                    figure = Money.format(used),
                    tone = if (over) Out else Ink,
                    onClick = { editing = c },
                ) {
                    if (budget != null) LinearProgressIndicator(
                        progress = { (used.toFloat() / budget).coerceIn(0f, 1f) },
                        color = if (over) Out else Ink, trackColor = Raised, drawStopIndicator = {},
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                }
            }
        }
    }
    if (adding) CategoryDialog(store, null) { adding = false }
    editing?.let { CategoryDialog(store, it) { editing = null } }
}

@Composable
fun CardsScreen(store: Store) {
    val data = store.data
    var editing by remember { mutableStateOf<Card?>(null) }
    var adding by remember { mutableStateOf(false) }
    val view = LocalView.current

    Column {
        Title("Cards", "Add card") { adding = true }
        if (data.cards.isEmpty()) Empty("No cards yet. Only a name, the last 4 digits and the balance are stored.")
        else Text("Total " + Money.format(data.cards.sumOf { it.balance }), color = Muted, modifier = Modifier.padding(horizontal = 20.dp))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(data.cards, key = { it.id }) { c ->
                Surface(
                    color = Color.Transparent, shape = Corner, border = BorderStroke(1.dp, Line),
                    modifier = Modifier.fillMaxWidth().aspectRatio(1.586f).clickable { view.tap(); editing = c },
                ) {
                    Column(
                        Modifier.fillMaxSize().background(cardFace(c.id)).padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(c.name, fontSize = 18.sp)
                        Text("•••• •••• •••• " + c.last4, color = Muted, fontSize = 18.sp)
                        Column {
                            Text("Balance", color = Muted, fontSize = 13.sp)
                            Text(Money.format(c.balance), fontSize = 28.sp)
                        }
                    }
                }
            }
        }
    }
    if (adding) CardDialog(store, null) { adding = false }
    editing?.let { CardDialog(store, it) { editing = null } }
}

// The web wallet's palettes: metals and warm darks, no accent hue
private val faces = listOf(
    listOf(Color(0xFF121214), Color(0xFF333338), Color(0xFF4A4A50)), // graphite
    listOf(Color(0xFF14100C), Color(0xFF40332A), Color(0xFF5F4D3C)), // bronze
    listOf(Color(0xFF232326), Color(0xFF45454C), Color(0xFF5A5A61)), // titanium
    listOf(Color(0xFF0B100D), Color(0xFF27362D), Color(0xFF3B5043)), // pine
)

private fun cardFace(id: Long) = Brush.linearGradient(faces[(id % faces.size).toInt()])

private fun plain(paise: Long) = Money.format(paise).replace("₹", "").replace(",", "")

@Composable
private fun Field(value: String, label: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard))

/** Add or edit. Delete sits behind a second press. */
@Composable
private fun Editor(
    title: String, valid: Boolean, onSave: () -> Unit, onDelete: (() -> Unit)?, onClose: () -> Unit,
    fields: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    var sure by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields()
                if (onDelete != null) TextButton({ if (sure) { view.confirm(); onDelete(); onClose() } else { view.reject(); sure = true } }) {
                    Text(if (sure) "Press again to delete. Entries are kept." else "Delete", color = Out)
                }
            }
        },
        confirmButton = { TextButton({ view.confirm(); onSave(); onClose() }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
fun CategoryDialog(store: Store, category: Category?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(category?.name ?: "") }
    var budget by remember { mutableStateOf(category?.budget?.let(::plain) ?: "") }
    val parsed = Money.parse(budget)
    Editor(
        title = if (category == null) "New category" else "Edit category",
        valid = name.isNotBlank() && (budget.isBlank() || (parsed != null && parsed > 0)),
        onSave = { store.saveCategory(category?.id, name.trim(), parsed) },
        onDelete = category?.let { { store.deleteCategory(it.id) } },
        onClose = onClose,
    ) {
        Field(name, "Name") { name = it.take(30) }
        Field(budget, "Monthly budget (optional)", KeyboardType.Decimal) { budget = it }
    }
}

@Composable
fun CardDialog(store: Store, card: Card?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(card?.name ?: "") }
    var last4 by remember { mutableStateOf(card?.last4 ?: "") }
    var balance by remember { mutableStateOf(card?.balance?.let(::plain) ?: "") }
    val parsed = Money.parse(balance)
    Editor(
        title = if (card == null) "New card" else "Edit card",
        valid = name.isNotBlank() && last4.length == 4 && parsed != null,
        onSave = { store.saveCard(card?.id, name.trim(), last4, parsed!!) },
        onDelete = card?.let { { store.deleteCard(it.id) } },
        onClose = onClose,
    ) {
        Field(name, "Name, for example HDFC debit") { name = it.take(30) }
        Field(last4, "Last 4 digits", KeyboardType.NumberPassword) { v -> last4 = v.filter(Char::isDigit).take(4) }
        Field(balance, "Current balance", KeyboardType.Text) { balance = it }
    }
}
