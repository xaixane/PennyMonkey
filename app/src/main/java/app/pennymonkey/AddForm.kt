package app.pennymonkey

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

private val KEYS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫")

/** Amount, direction, category, card and note on one screen. Used by the Add tab and the quick sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddForm(store: Store, modifier: Modifier = Modifier, fillHeight: Boolean = false, onSaved: () -> Unit = {}) {
    val view = LocalView.current
    val focus = LocalFocusManager.current
    var raw by rememberSaveable { mutableStateOf("") }
    var isIn by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var cardId by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    // Set while the success screen is up
    var savedAmount by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedIn by rememberSaveable { mutableStateOf(false) }
    var savedDetail by rememberSaveable { mutableStateOf("") }
    var newCategory by remember { mutableStateOf(false) }

    val data = store.data
    val amount = Money.parse(raw) ?: 0
    val typing = WindowInsets.isImeVisible

    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Money out", !isIn) { isIn = false }
            Chip("Money in", isIn) { isIn = true }
        }
        Text(
            Money.typed(raw),
            fontSize = 52.sp, textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (hint != null) Text(hint.orEmpty(), color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })

        if (!isIn) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            data.categories.forEach { c -> Chip(c.name, categoryId == c.id) { categoryId = if (categoryId == c.id) null else c.id } }
            Chip("+ Category", false) { newCategory = true }
        }
        if (data.cards.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            data.cards.forEach { c -> Chip("${c.name} ${c.last4}", cardId == c.id) { cardId = if (cardId == c.id) null else c.id } }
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
                                .clickable(role = Role.Button) { view.tap(); hint = null; raw = Money.press(raw, key) }
                                .semantics { if (key == "⌫") contentDescription = "Delete" else if (key == ".") contentDescription = "Decimal point" },
                            contentAlignment = Alignment.Center,
                        ) { Text(key, fontSize = 26.sp) }
                    }
                }
            }
        }

        Button(
            onClick = {
                if (amount <= 0) { view.reject(); hint = "Enter an amount first"; return@Button }
                val category = if (isIn) null else data.categories.find { it.id == categoryId }
                store.addTx(amount, isIn, category?.id, data.cards.find { it.id == cardId }?.id, note.trim())
                savedAmount = amount
                savedIn = isIn
                savedDetail = listOf(category?.name ?: if (isIn) "Money in" else "Uncategorised", note.trim())
                    .filter { it.isNotEmpty() }.joinToString(" · ")
                raw = ""; note = ""; hint = null; focus.clearFocus()
            },
            shape = Corner,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("Save", fontSize = 17.sp) }
    }

    savedAmount?.let { SavedScreen(it, savedIn, savedDetail) { savedAmount = null; onSaved() } }
    if (newCategory) CategoryDialog(store, null) { newCategory = false }
}
