package app.pennymonkey

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val KEYS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫")

/** Step one: amount, direction, category and note. Step two, when there are cards: which one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddForm(store: Store, modifier: Modifier = Modifier, fillHeight: Boolean = false, onSaved: () -> Unit = {}) {
    val view = LocalView.current
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var raw by rememberSaveable { mutableStateOf("") }
    var isIn by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var newCategory by remember { mutableStateOf(false) }
    // Set while the success screen is up
    var savedAmount by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedIn by rememberSaveable { mutableStateOf(false) }
    var savedDetail by rememberSaveable { mutableStateOf("") }

    val data = store.data
    val amount = Money.parse(raw) ?: 0
    val typing = WindowInsets.isImeVisible

    fun record(card: Card?) {
        if (amount <= 0) return
        val category = if (isIn) null else data.categories.find { it.id == categoryId }
        store.addTx(amount, isIn, category?.id, card?.id, note.trim())
        savedAmount = amount
        savedIn = isIn
        savedDetail = listOfNotNull(category?.name ?: if (isIn) "Money in" else "Uncategorised", card?.name, note.trim().ifEmpty { null })
            .joinToString(", ")
        raw = ""; note = ""; hint = null; choosing = false
    }

    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Segmented(listOf("out" to "Money out", "in" to "Money in"), if (isIn) "in" else "out", Modifier.fillMaxWidth()) { isIn = it == "in" }
        Text(
            Money.typed(raw),
            fontSize = 52.sp, textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (hint != null) Text(hint.orEmpty(), color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())

        if (!isIn) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(data.categories, key = { it.id }) { c -> Chip(c.name, categoryId == c.id) { categoryId = if (categoryId == c.id) null else c.id } }
            item { Chip("+ Category", false) { newCategory = true } }
        }
        OutlinedTextField(
            value = note, onValueChange = { note = it.take(120) }, singleLine = true,
            placeholder = { Text("Note (optional)") }, shape = Corner, modifier = Modifier.fillMaxWidth(),
        )

        // The system keyboard takes the keypad's place while a note is being typed
        if (!typing) Column(if (fillHeight) Modifier.weight(1f) else Modifier) {
            KEYS.chunked(3).forEach { row ->
                Row(if (fillHeight) Modifier.weight(1f) else Modifier) {
                    row.forEach { key ->
                        Box(
                            Modifier.weight(1f).then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.height(48.dp))
                                .clickable(role = Role.Button) { Prefs.keyPress(context); hint = null; raw = Money.press(raw, key) }
                                .semantics { if (key == "⌫") contentDescription = "Delete" else if (key == ".") contentDescription = "Decimal point" },
                            contentAlignment = Alignment.Center,
                        ) { Text(key, fontSize = 26.sp) }
                    }
                }
            }
        }

        Button(
            onClick = {
                focus.clearFocus()
                when {
                    amount <= 0 -> { view.reject(); hint = "Enter an amount first" }
                    data.cards.isEmpty() -> record(null)
                    else -> { view.tap(); choosing = true }
                }
            },
            shape = Corner,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(if (data.cards.isEmpty()) "Save" else "Continue", fontSize = 17.sp) }
    }

    if (choosing) Dialog(
        onDismissRequest = { choosing = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
            Column {
                Title(if (isIn) "Received on" else "Paid with", "Back") { choosing = false }
                Text(
                    (if (isIn) "+" else "-") + Money.format(amount) + ". Tap a card to save.",
                    color = Muted, modifier = Modifier.padding(horizontal = 20.dp),
                )
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(data.cards, key = { it.id }) { c ->
                        Column(Modifier.clickable(role = Role.Button, onClickLabel = "Use ${c.name}") { record(c) }) {
                            WalletCard(c)
                            Text("Balance " + Money.format(c.balance), color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                OutlinedButton(onClick = { record(null) }, shape = Corner, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)) {
                    Text("Cash or no card")
                }
            }
        }
    }
    savedAmount?.let { SavedScreen(it, savedIn, savedDetail) { savedAmount = null; onSaved() } }
    if (newCategory) CategoryDialog(store, null) { newCategory = false }
}
