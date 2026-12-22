package app.pennymonkey

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun Tx.time() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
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
fun CardsScreen(store: Store) {
    val data = store.data
    var editing by remember { mutableStateOf<Card?>(null) }
    var adding by remember { mutableStateOf(false) }
    val view = LocalView.current

    Column {
        Title("Cards", "Add card") { adding = true }
        if (data.cards.isEmpty()) Empty("No cards yet. Only the last 4 digits are ever stored, never the full number.")
        else Text("Total " + Money.format(data.cards.sumOf { it.balance }), color = Muted, modifier = Modifier.padding(horizontal = 20.dp))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(data.cards, key = { it.id }) { c ->
                Column(Modifier.clickable(onClickLabel = "Edit ${c.name}") { view.tap(); editing = c }) {
                    WalletCard(c)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Balance", color = Muted)
                        Text(Money.format(c.balance), fontSize = 18.sp)
                    }
                }
            }
        }
    }
    if (adding) CardDialog(store, null) { adding = false }
    editing?.let { CardDialog(store, it) { editing = null } }
}

fun plain(paise: Long) = Money.format(paise).replace("₹", "").replace(",", "")

@Composable
fun Field(value: String, label: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard))

/** Add or edit. Delete sits behind a second press. */
@Composable
fun Editor(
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
fun CategoryDialog(store: Store, category: Category?, startIn: Boolean = false, onClose: () -> Unit) {
    var name by remember { mutableStateOf(category?.name ?: "") }
    var budget by remember { mutableStateOf(category?.budget?.let(::plain) ?: "") }
    val isIn = category?.isIn ?: startIn
    val parsed = Money.parse(budget)
    Editor(
        title = when {
            category != null -> "Edit category"
            isIn -> "New income category"
            else -> "New spending category"
        },
        valid = name.isNotBlank() && (budget.isBlank() || (parsed != null && parsed > 0)),
        onSave = { store.saveCategory(category?.id, name.trim(), if (isIn) null else parsed, isIn) },
        onDelete = category?.let { { store.deleteCategory(it.id) } },
        onClose = onClose,
    ) {
        Field(name, "Name") { name = it.take(30) }
        if (!isIn) Field(budget, "Monthly budget (optional)", KeyboardType.Decimal) { budget = it }
    }
}

@Composable
fun CardDialog(store: Store, card: Card?, onClose: () -> Unit) {
    var name by remember { mutableStateOf(card?.name ?: "") }
    var holder by remember { mutableStateOf(card?.holder ?: "") }
    var expiry by remember { mutableStateOf(card?.expiry ?: "") }
    var last4 by remember { mutableStateOf(card?.last4 ?: "") }
    var balance by remember { mutableStateOf(card?.balance?.let(::plain) ?: "") }
    var bank by remember { mutableStateOf(card?.bank ?: "") }
    var network by remember { mutableStateOf(card?.network ?: "") }
    val parsed = Money.parse(balance)
    Editor(
        title = if (card == null) "New card" else "Edit card",
        valid = name.isNotBlank() && last4.length == 4 && parsed != null,
        onSave = { store.saveCard(card?.id, name.trim(), last4, parsed!!, bank, network, holder.trim(), expiry.trim()) },
        onDelete = card?.let { { store.deleteCard(it.id) } },
        onClose = onClose,
    ) {
        Text("Bank", color = Muted)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Bank.entries) { b ->
                Chip(b.label, bank == b.name, leading = { Image(painterResource(b.logo), null, Modifier.size(20.dp)) }) {
                    bank = if (bank == b.name) "" else b.name
                    if (name.isBlank()) name = b.label
                }
            }
        }
        Text("Network", color = Muted)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(NETWORKS) { (key, label) -> Chip(label, network == key) { network = if (network == key) "" else key } }
        }
        Field(name, "Card name") { name = it.take(20) }
        Field(holder, "Name on card (optional)") { holder = it.take(26) }
        Field(last4, "Last 4 digits", KeyboardType.NumberPassword) { v -> last4 = v.filter(Char::isDigit).take(4) }
        Field(expiry, "Expires, MM/YY (optional)") { v -> expiry = v.filter { it.isDigit() || it == '/' }.take(5) }
        Field(balance, "Current balance", KeyboardType.Text) { balance = it }
    }
}
