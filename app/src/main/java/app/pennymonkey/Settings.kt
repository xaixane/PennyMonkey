package app.pennymonkey

import kotlinx.coroutines.delay
import android.Manifest
import android.app.DatePickerDialog
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val date = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun csv(data: Snapshot): String = buildString {
    appendLine("Date,Type,Amount,Category,Card,Note")
    for (tx in data.txs.asReversed()) {
        val when_ = Instant.ofEpochMilli(tx.at).atZone(ZoneId.systemDefault()).toLocalDateTime().toString()
        val amount = "${tx.amount / 100}.${(tx.amount % 100).toString().padStart(2, '0')}"
        val category = data.categories.find { it.id == tx.categoryId }?.name ?: ""
        val card = data.cards.find { it.id == tx.cardId }?.let { "${it.name} ${it.last4}" } ?: ""
        appendLine(listOf(when_, if (tx.isIn) "In" else "Out", amount, csvCell(category), csvCell(card), csvCell(tx.note)).joinToString(","))
    }
}

private fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

private fun Context.write(uri: Uri, text: String) {
    val ok = runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
    toast(if (ok) "Saved" else "Could not write that file")
}

class Page(val key: String, val title: String, val detail: String, val icon: String)

val PAGES = listOf(
    Page("appearance", "Appearance", "Light, dark or follow the phone", "look"),
    Page("categories", "Categories and budgets", "Spending and income categories", "folders"),
    Page("recurring", "Autopay and autocredit", "Entries that repeat", "repeat"),
    Page("data", "Data", "Export, back up and restore", "disk"),
    Page("keypad", "Keypad", "Vibration and sound", "keypad"),
    Page("quick", "Quick add", "Shake, back tap and Quick Settings", "quick"),
)

/** Spending and income categories, used by the Categories tab and by Settings. */
@Composable
fun CategoryList(store: Store) {
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf<Boolean?>(null) }
    listOf(false to "Spending", true to "Income").forEach { (isIn, heading) ->
        Section(heading, "Add") { adding = isIn }
        HorizontalDivider(color = Line)
        store.data.categories.filter { it.isIn == isIn }.forEach { c ->
            Entry(c.name, "", if (isIn) "" else c.budget?.let(Money::format) ?: "No budget", icon = c.glyph, onClick = { editing = c })
        }
    }
    adding?.let { CategoryDialog(store, null, it) { adding = null } }
    editing?.let { CategoryDialog(store, it) { editing = null } }
}

@Composable
fun SettingsScreen(store: Store, page: String, onPage: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val data = store.data
    var rule by remember { mutableStateOf<Rule?>(null) }
    var newRule by remember { mutableStateOf(false) }
    var restoreFrom by remember { mutableStateOf<Uri?>(null) }

    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) context.write(uri, csv(store.data))
    }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) context.write(uri, store.backup())
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreFrom = it }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    BackHandler { if (page.isEmpty()) onClose() else onPage("") }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (page.isEmpty()) Title("Settings", "Done", onClose) else Title(PAGES.first { it.key == page }.title, "Back") { onPage("") }
        HorizontalDivider(color = Line)

        when (page) {
            "" -> {
                PAGES.forEach { p -> Setting(p.title, p.detail, p.icon) { onPage(p.key) } }
                Text("Icons by Microsoft Fluent Emoji and Icons8 (icons8.com)", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(20.dp))
            }

            "appearance" -> Segmented(
                listOf("light" to "Light", "dark" to "Dark", "system" to "System"), Prefs.theme,
                Modifier.fillMaxWidth().padding(16.dp),
            ) { Prefs.setTheme(context, it) }

            "categories" -> CategoryList(store)

            "recurring" -> {
                Section("Entries", "Add") {
                    newRule = true
                    if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                HorizontalDivider(color = Line)
                if (data.rules.isEmpty()) Empty("Rent, subscriptions, salary: recorded for you on the day, with a notification.")
                data.rules.forEach { r ->
                    Entry(
                        r.name, (if (r.weekly) "Weekly" else "Monthly") + ", next " + r.next.format(date),
                        (if (r.isIn) "+" else "-") + Money.format(r.amount), if (r.isIn) In else Out,
                        icon = data.categories.find { it.id == r.categoryId }?.glyph ?: "repeat", onClick = { rule = r },
                    )
                }
            }

            "data" -> {
                Setting("Export to CSV", "A spreadsheet of every entry", "chart") { exportCsv.launch("pennymonkey-${LocalDate.now()}.csv") }
                Setting("Back up", "Everything, in one file. Not encrypted, so keep it somewhere private.", "disk") {
                    backup.launch("pennymonkey-${LocalDate.now()}.json")
                }
                Setting("Restore", "Replaces what is on this phone with a backup", "folders") { pick.launch(arrayOf("*/*")) }
            }

            "keypad" -> {
                Toggle("Vibrate on key press", "", Prefs.vibrate) { view.tap(); Prefs.setVibrate(context, it) }
                Toggle("Key sounds", "Follows your phone's volume", Prefs.sound) { view.tap(); Prefs.setSound(context, it) }
            }

            else -> QuickAccess()
        }
        Spacer(Modifier.height(24.dp))
    }

    if (newRule) RuleDialog(store, null) { newRule = false }
    rule?.let { RuleDialog(store, it) { rule = null } }
    restoreFrom?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoreFrom = null },
            title = { Text("Replace everything?") },
            text = { Text("All entries, cards and categories on this phone are replaced by the backup.") },
            confirmButton = {
                TextButton({
                    val ok = runCatching {
                        store.restore(context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
                        Recurring.run(context)
                    }.isSuccess
                    context.toast(if (ok) "Restored" else "That is not a PennyMonkey backup. Nothing changed.")
                    restoreFrom = null
                }) { Text("Replace", color = Out) }
            },
            dismissButton = { TextButton({ restoreFrom = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Setting(title: String, detail: String, icon: String, onClick: () -> Unit) = Entry(title, detail, "", icon = icon, onClick = onClick)

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 16.sp)
            if (detail.isNotEmpty()) Text(detail, color = Muted, fontSize = 13.sp)
        }
        Switch(on, onCheckedChange = onChange)
    }
    HorizontalDivider(color = Line)
}

@Composable
private fun RuleDialog(store: Store, rule: Rule?, onClose: () -> Unit) {
    val context = LocalContext.current
    val data = store.data
    var name by remember { mutableStateOf(rule?.name ?: "") }
    var amount by remember { mutableStateOf(rule?.amount?.let(::plain) ?: "") }
    var isIn by remember { mutableStateOf(rule?.isIn ?: false) }
    var weekly by remember { mutableStateOf(rule?.weekly ?: false) }
    var next by remember { mutableStateOf(rule?.next ?: LocalDate.now()) }
    var categoryId by remember { mutableStateOf(rule?.categoryId) }
    var cardId by remember { mutableStateOf(rule?.cardId) }
    val parsed = Money.parse(amount)

    Editor(
        title = if (rule == null) "New recurring entry" else "Edit recurring entry",
        valid = name.isNotBlank() && parsed != null && parsed > 0,
        onSave = {
            // Keep the original day of the month unless the date was changed
            val anchor = if (rule != null && rule.next == next) rule.anchorDay else next.dayOfMonth
            val kept = data.categories.find { it.id == categoryId && it.isIn == isIn }?.id
            store.saveRule(Rule(rule?.id ?: 0, name.trim(), parsed!!, isIn, kept, cardId, weekly, anchor, next))
            Recurring.run(context)
        },
        onDelete = rule?.let { { store.deleteRule(it.id); Recurring.run(context) } },
        onClose = onClose,
    ) {
        Segmented(listOf("out" to "Autopay", "in" to "Autocredit"), if (isIn) "in" else "out", Modifier.fillMaxWidth()) { isIn = it == "in" }
        Field(name, "Name, for example Rent") { name = it.take(30) }
        Field(amount, "Amount", KeyboardType.Decimal) { amount = it }
        Segmented(listOf("month" to "Monthly", "week" to "Weekly"), if (weekly) "week" else "month", Modifier.fillMaxWidth()) { weekly = it == "week" }
        OutlinedButton(
            onClick = {
                DatePickerDialog(context, { _, y, m, d -> next = LocalDate.of(y, m + 1, d) }, next.year, next.monthValue - 1, next.dayOfMonth)
                    .apply { datePicker.minDate = System.currentTimeMillis() - 1000 }
                    .show()
            },
            shape = Corner, modifier = Modifier.fillMaxWidth(),
        ) { Text("Next on " + next.format(date)) }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(data.categories.filter { it.isIn == isIn }) { c -> Chip(c.name, categoryId == c.id) { categoryId = if (categoryId == c.id) null else c.id } }
        }
        if (data.cards.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(data.cards) { c -> Chip("${c.name} ${c.last4}", cardId == c.id) { cardId = if (cardId == c.id) null else c.id } }
        }
    }
}

/** Where the shortcuts to the quick sheet are switched on. */
@Composable
private fun QuickAccess() {
    val context = LocalContext.current
    val view = LocalView.current
    var shake by remember { mutableStateOf(ShakeService.isOn(context)) }
    var unrestricted by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(ShakeService.running) }
    // Both can change while the user is away in system settings
    LifecycleResumeEffect(shake) {
        unrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        listening = ShakeService.running
        onPauseOrDispose {}
    }

    fun turnOn() {
        ShakeService.setOn(context, true)
        shake = true
    }
    val overlay = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) turnOn()
    }
    // The notification is optional on Android 13+, so carry on whatever the answer
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (Settings.canDrawOverlays(context)) turnOn()
        else overlay.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
    }

    Toggle("Shake to add", "Opens the entry sheet over any app. Needs \"Display over other apps\".", shake) { on ->
        view.tap()
        if (on) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        else { ShakeService.setOn(context, false); shake = false }
    }
    if (shake) {
        Section("How hard to shake")
        Segmented(
            listOf("light" to "Light", "medium" to "Medium", "firm" to "Firm"), Prefs.strength,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) { Prefs.setStrength(context, it); ShakeService.setOn(context, true) }
        var report by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            while (true) {
                report = ShakeService.report(context)
                delay(500)
            }
        }
        Text(report, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
        Setting(
            if (unrestricted) "Battery: unrestricted" else "Stop the phone closing it",
            if (unrestricted) (if (listening) "Listening now" else "Reopen the app to restart listening")
            else "Tap and allow, so shake still works after the app is closed", "power",
        ) {
            if (!unrestricted) context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
            )
        }
        Setting("Still not opening?", "Turn on Autostart and background pop-ups for PennyMonkey here", "gear") {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
        }
    }
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tap the back of the phone", fontSize = 16.sp)
        Text(
            "Set in your phone's settings. Pick the separate \"Add Money\" app as the action.\n\n" +
                "Pixel: Settings, System, Gestures, Quick Tap, Open app.\n" +
                "Samsung: install Good Lock, then RegiStar, Back-Tap action.",
            color = Muted, fontSize = 13.sp,
        )
        if (Build.VERSION.SDK_INT >= 33) OutlinedButton(onClick = {
            view.tap()
            context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(context, QuickTile::class.java), "Add Money",
                Icon.createWithResource(context, R.drawable.ic_rupee), context.mainExecutor,
            ) {}
        }, shape = Corner) { Text("Add to Quick Settings") }
    }
}
