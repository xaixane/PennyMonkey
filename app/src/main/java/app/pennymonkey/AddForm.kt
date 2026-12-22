package app.pennymonkey

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

private val KEYS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "⌫")
private enum class Step(val question: String) {
    AMOUNT("How much?"), DIRECTION("Money in or out?"), CATEGORY("Which category?"), CARD("Which card?")
}

/**
 * One question per screen: the amount and a note, then in or out, then the category, then the
 * card if there are any. Choosing an answer moves on, and the last one saves.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddForm(
    store: Store, modifier: Modifier = Modifier, fillHeight: Boolean = false,
    // Set by the floating pop-up, which cannot open dialogs and shows the success screen itself
    onRecorded: ((Long, Boolean, String) -> Unit)? = null,
    onSaved: () -> Unit = {},
) {
    val view = LocalView.current
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var step by rememberSaveable { mutableStateOf(Step.AMOUNT) }
    var raw by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var isIn by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var newCategory by remember { mutableStateOf(false) }
    // Set while the success screen is up
    var savedAmount by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedIn by rememberSaveable { mutableStateOf(false) }
    var savedDetail by rememberSaveable { mutableStateOf("") }

    val data = store.data
    val amount = Money.parse(raw) ?: 0
    val steps = if (data.cards.isEmpty()) 3 else 4
    fun back() { step = Step.entries[maxOf(0, step.ordinal - 1)] }

    fun record(card: Card?) {
        if (amount <= 0) return
        val category = data.categories.find { it.id == categoryId && it.isIn == isIn }
        store.addTx(amount, isIn, category?.id, card?.id, note.trim())
        val detail = listOfNotNull(category?.name, card?.name, note.trim().ifEmpty { null }).joinToString(", ")
        if (onRecorded != null) onRecorded(amount, isIn, detail)
        else { savedAmount = amount; savedIn = isIn; savedDetail = detail }
        raw = ""; note = ""; hint = null; categoryId = null; step = Step.AMOUNT
    }

    fun chooseCategory(id: Long?) {
        view.tap()
        categoryId = id
        if (data.cards.isEmpty()) record(null) else step = Step.CARD
    }

    if (onRecorded == null) BackHandler(step != Step.AMOUNT) { back() }

    Column(modifier.padding(horizontal = 16.dp)) {
        // Where you are
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(steps) { i ->
                Box(Modifier.weight(1f).height(4.dp).background(if (i <= step.ordinal) Ink else Raised, RoundedCornerShape(2.dp)))
            }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(step.question, fontSize = 18.sp, modifier = Modifier.weight(1f))
            if (step != Step.AMOUNT) TextButton({ view.tap(); back() }) { Text("Back") }
        }
        if (step != Step.AMOUNT) Text(
            Money.format(amount), fontSize = 34.sp, textAlign = TextAlign.Center,
            color = if (step == Step.DIRECTION) Ink else if (isIn) In else Out,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )

        AnimatedContent(
            targetState = step,
            modifier = if (fillHeight) Modifier.weight(1f) else Modifier,
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(250, easing = EaseInOut)) { way * it / 4 } + fadeIn(tween(200, easing = EaseInOut))) togetherWith
                    (slideOutHorizontally(tween(180, easing = EaseInOut)) { -way * it / 4 } + fadeOut(tween(120, easing = EaseInOut)))
            },
            label = "step",
        ) { shown ->
            // The quick sheet scrolls by itself, so only the full tab scrolls in here
            val page = if (fillHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
            val scrolling = if (fillHeight) page.verticalScroll(rememberScrollState()) else page
            when (shown) {
                Step.AMOUNT -> Column(page, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val typing = WindowInsets.isImeVisible
                    Text(
                        Money.typed(raw), fontSize = 52.sp, textAlign = TextAlign.Center, maxLines = 1,
                        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (hint != null) Text(hint.orEmpty(), color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = note, onValueChange = { note = it.take(120) }, singleLine = true,
                        placeholder = { Text("Note (optional)") }, leadingIcon = { Glyph("memo", 24.dp) }, shape = Corner, modifier = Modifier.fillMaxWidth(),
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
                            if (amount <= 0) { view.reject(); hint = "Enter an amount first" }
                            else { view.tap(); step = Step.DIRECTION }
                        },
                        shape = Corner, modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("Continue", fontSize = 17.sp) }
                }

                Step.DIRECTION -> Column(page, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                    listOf(Triple(false, "Money out", "Debit"), Triple(true, "Money in", "Credit")).forEach { (dir, title, detail) ->
                        Tile(title, detail, Modifier.fillMaxWidth().height(104.dp), tone = if (dir) In else Out, leading = { ArrowDisc(dir, 64.dp) }) {
                            view.tap()
                            if (dir != isIn) categoryId = null
                            isIn = dir
                            step = Step.CATEGORY
                        }
                    }
                }

                Step.CATEGORY -> Column(scrolling, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val options = data.categories.filter { it.isIn == isIn }
                    // Null is the "new category" tile
                    (if (onRecorded == null) options + null else options).chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { c ->
                                Tile(
                                    c?.name ?: "New category", null, Modifier.weight(1f).height(68.dp), selected = c != null && c.id == categoryId,
                                    leading = { Glyph(c?.glyph ?: "add", 26.dp) },
                                ) {
                                    if (c == null) { view.tap(); newCategory = true } else chooseCategory(c.id)
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    TextButton({ chooseCategory(null) }, Modifier.fillMaxWidth()) { Text("Skip") }
                }

                Step.CARD -> Column(scrolling, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    data.cards.forEach { c ->
                        Column(Modifier.clickable(role = Role.Button, onClickLabel = "Use ${c.name}") { record(c) }) {
                            WalletCard(c)
                            Text("Balance " + Money.format(c.balance), color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                    OutlinedButton(onClick = { record(null) }, shape = Corner, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Glyph("coin", 24.dp, Modifier.padding(end = 8.dp))
                        Text("Cash or no card")
                    }
                }
            }
        }
    }
    savedAmount?.let { SavedScreen(it, savedIn, savedDetail) { savedAmount = null; onSaved() } }
    if (newCategory) CategoryDialog(store, null, isIn) { newCategory = false }
}

/** A big choice. */
@Composable
private fun Tile(
    title: String, detail: String?, modifier: Modifier, tone: androidx.compose.ui.graphics.Color = Ink,
    selected: Boolean = false, leading: @Composable () -> Unit = {}, onClick: () -> Unit,
) {
    Surface(
        onClick = onClick, modifier = modifier, shape = Corner, color = Raised,
        border = BorderStroke(1.dp, if (selected) Ink else Line),
    ) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            leading()
            Column {
                Text(title, fontSize = if (detail == null) 15.sp else 20.sp, color = tone, maxLines = 2)
                if (detail != null) Text(detail, fontSize = 13.sp, color = Muted)
            }
        }
    }
}
