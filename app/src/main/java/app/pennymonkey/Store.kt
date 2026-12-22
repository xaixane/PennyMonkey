package app.pennymonkey

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class Category(val id: Long, val name: String, val budget: Long?, val isIn: Boolean = false, val icon: String = "") {
    val glyph get() = icon.ifEmpty { iconFor(name) }
}
data class Card(
    val id: Long, val name: String, val last4: String, val opening: Long, val balance: Long,
    val bank: String = "", val network: String = "", val holder: String = "", val expiry: String = "",
)
data class Tx(val id: Long, val amount: Long, val isIn: Boolean, val categoryId: Long?, val cardId: Long?, val note: String, val at: Long)
data class Rule(
    val id: Long, val name: String, val amount: Long, val isIn: Boolean, val categoryId: Long?, val cardId: Long?,
    val weekly: Boolean, val anchorDay: Int, val next: LocalDate,
)
data class Snapshot(
    val categories: List<Category> = emptyList(), val cards: List<Card> = emptyList(),
    val txs: List<Tx> = emptyList(), val rules: List<Rule> = emptyList(),
)

private const val VERSION = 4

val STARTER_OUT = listOf("Food", "Groceries", "Transport", "Rent", "Bills", "Shopping", "Health", "Entertainment", "Travel", "Education")
val STARTER_IN = listOf("Salary", "Freelance", "Refund", "Gift", "Interest")

// Parents before children, so a restore never points at a missing row
private val TABLES = listOf(
    "category" to listOf("id", "name", "budget", "is_in", "icon"),
    "card" to listOf("id", "name", "last4", "opening", "bank", "network", "holder", "expiry"),
    "tx" to listOf("id", "amount", "is_in", "category_id", "card_id", "note", "at"),
    "recurring" to listOf("id", "name", "amount", "is_in", "category_id", "card_id", "weekly", "anchor_day", "next_day"),
)

/** The whole backend: SQLite on the phone. Every write reloads [data], which the screens observe. */
class Store private constructor(context: Context) : SQLiteOpenHelper(context, "pennymonkey.db", null, VERSION) {
    var data by mutableStateOf(Snapshot())
        private set

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE category(id INTEGER PRIMARY KEY, name TEXT NOT NULL, budget INTEGER)")
        db.execSQL("CREATE TABLE card(id INTEGER PRIMARY KEY, name TEXT NOT NULL, last4 TEXT NOT NULL, opening INTEGER NOT NULL)")
        db.execSQL(
            "CREATE TABLE tx(id INTEGER PRIMARY KEY, amount INTEGER NOT NULL CHECK(amount > 0), is_in INTEGER NOT NULL, " +
                "category_id INTEGER REFERENCES category(id) ON DELETE SET NULL, " +
                "card_id INTEGER REFERENCES card(id) ON DELETE SET NULL, note TEXT NOT NULL, at INTEGER NOT NULL)"
        )
        onUpgrade(db, 1, VERSION)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            for (column in listOf("bank", "network", "holder", "expiry")) {
                db.execSQL("ALTER TABLE card ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
            }
            db.execSQL(
                "CREATE TABLE recurring(id INTEGER PRIMARY KEY, name TEXT NOT NULL, amount INTEGER NOT NULL CHECK(amount > 0), " +
                    "is_in INTEGER NOT NULL, category_id INTEGER REFERENCES category(id) ON DELETE SET NULL, " +
                    "card_id INTEGER REFERENCES card(id) ON DELETE SET NULL, weekly INTEGER NOT NULL, " +
                    "anchor_day INTEGER NOT NULL, next_day INTEGER NOT NULL)"
            )
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE category ADD COLUMN is_in INTEGER NOT NULL DEFAULT 0")
            // Starter categories, skipping any name already in use
            for ((names, isIn) in listOf(STARTER_OUT to 0, STARTER_IN to 1)) {
                for (name in names) db.execSQL(
                    "INSERT INTO category(name, is_in) SELECT ?, ? WHERE NOT EXISTS (SELECT 1 FROM category WHERE name = ? COLLATE NOCASE)",
                    arrayOf<Any>(name, isIn, name),
                )
            }
        }
        if (oldVersion < 4) db.execSQL("ALTER TABLE category ADD COLUMN icon TEXT NOT NULL DEFAULT ''")
    }

    private fun <T> read(sql: String, row: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(row(c)) } }

    private fun Cursor.longOrNull(i: Int) = if (isNull(i)) null else getLong(i)

    private fun reload() {
        data = Snapshot(
            categories = read("SELECT id, name, budget, is_in, icon FROM category ORDER BY id") {
                Category(it.getLong(0), it.getString(1), it.longOrNull(2), it.getInt(3) == 1, it.getString(4))
            },
            cards = read(
                "SELECT id, name, last4, opening, opening + COALESCE((SELECT SUM(CASE is_in WHEN 1 THEN amount ELSE -amount END) " +
                    "FROM tx WHERE card_id = card.id), 0), bank, network, holder, expiry FROM card ORDER BY id"
            ) {
                Card(it.getLong(0), it.getString(1), it.getString(2), it.getLong(3), it.getLong(4),
                    it.getString(5), it.getString(6), it.getString(7), it.getString(8))
            },
            txs = read("SELECT id, amount, is_in, category_id, card_id, note, at FROM tx ORDER BY at DESC, id DESC") {
                Tx(it.getLong(0), it.getLong(1), it.getInt(2) == 1, it.longOrNull(3), it.longOrNull(4), it.getString(5), it.getLong(6))
            },
            rules = read("SELECT id, name, amount, is_in, category_id, card_id, weekly, anchor_day, next_day FROM recurring ORDER BY next_day") {
                Rule(it.getLong(0), it.getString(1), it.getLong(2), it.getInt(3) == 1, it.longOrNull(4), it.longOrNull(5),
                    it.getInt(6) == 1, it.getInt(7), LocalDate.ofEpochDay(it.getLong(8)))
            },
        )
    }

    private fun save(table: String, id: Long?, values: ContentValues) {
        if (id == null) writableDatabase.insertOrThrow(table, null, values)
        else writableDatabase.update(table, values, "id = ?", arrayOf(id.toString()))
        reload()
    }

    private fun delete(table: String, id: Long) {
        writableDatabase.delete(table, "id = ?", arrayOf(id.toString()))
        reload()
    }

    fun saveCategory(id: Long?, name: String, budget: Long?, isIn: Boolean, icon: String) =
        save("category", id, ContentValues().apply {
            put("name", name); put("budget", budget); put("is_in", if (isIn) 1 else 0); put("icon", icon)
        })

    fun updateTx(tx: Tx) = save("tx", tx.id, txValues(tx.amount, tx.isIn, tx.categoryId, tx.cardId, tx.note, tx.at))

    /** [balance] is what the card holds now; the opening figure is worked back from it. */
    fun saveCard(id: Long?, name: String, last4: String, balance: Long, bank: String, network: String, holder: String, expiry: String) {
        val moved = data.cards.find { it.id == id }?.let { it.balance - it.opening } ?: 0
        save("card", id, ContentValues().apply {
            put("name", name); put("last4", last4); put("opening", balance - moved)
            put("bank", bank); put("network", network); put("holder", holder); put("expiry", expiry)
        })
    }

    private fun txValues(amount: Long, isIn: Boolean, categoryId: Long?, cardId: Long?, note: String, at: Long) =
        ContentValues().apply {
            put("amount", amount); put("is_in", if (isIn) 1 else 0); put("category_id", categoryId)
            put("card_id", cardId); put("note", note); put("at", at)
        }

    fun addTx(amount: Long, isIn: Boolean, categoryId: Long?, cardId: Long?, note: String) =
        save("tx", null, txValues(amount, isIn, categoryId, cardId, note, System.currentTimeMillis()))

    fun saveRule(rule: Rule) = save("recurring", rule.id.takeIf { it != 0L }, ContentValues().apply {
        put("name", rule.name); put("amount", rule.amount); put("is_in", if (rule.isIn) 1 else 0)
        put("category_id", rule.categoryId); put("card_id", rule.cardId); put("weekly", if (rule.weekly) 1 else 0)
        put("anchor_day", rule.anchorDay); put("next_day", rule.next.toEpochDay())
    })

    /** Writes one due entry and moves the rule on, together, so it can never be recorded twice. */
    fun applyRule(rule: Rule, at: Long, next: LocalDate) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertOrThrow("tx", null, txValues(rule.amount, rule.isIn, rule.categoryId, rule.cardId, rule.name, at))
            db.update("recurring", ContentValues().apply { put("next_day", next.toEpochDay()) }, "id = ?", arrayOf(rule.id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        reload()
    }

    fun deleteCategory(id: Long) = delete("category", id)
    fun deleteCard(id: Long) = delete("card", id)
    fun deleteTx(id: Long) = delete("tx", id)
    fun deleteRule(id: Long) = delete("recurring", id)

    /** Every row of every table. */
    fun backup(): String {
        val root = JSONObject().put("app", "pennymonkey").put("version", VERSION)
        for ((table, columns) in TABLES) {
            val rows = read("SELECT ${columns.joinToString()} FROM $table") { c ->
                JSONObject().apply {
                    columns.forEachIndexed { i, name ->
                        when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> Unit
                            Cursor.FIELD_TYPE_INTEGER -> put(name, c.getLong(i))
                            else -> put(name, c.getString(i))
                        }
                    }
                }
            }
            root.put(table, JSONArray(rows))
        }
        return root.toString()
    }

    /** Replaces everything with the file's contents, or changes nothing if the file is bad. */
    fun restore(json: String) {
        val root = JSONObject(json)
        require(root.getString("app") == "pennymonkey" && root.getInt("version") <= VERSION)
        val db = writableDatabase
        db.beginTransaction()
        try {
            for ((table, _) in TABLES.asReversed()) db.delete(table, null, null)
            for ((table, columns) in TABLES) {
                val rows = root.getJSONArray(table)
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    db.insertOrThrow(table, null, ContentValues().apply {
                        for (name in columns) if (row.has(name)) {
                            when (val v = row.get(name)) {
                                is Int -> put(name, v.toLong())
                                is Long -> put(name, v)
                                else -> put(name, v.toString())
                            }
                        }
                    })
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        reload()
    }

    companion object {
        @Volatile private var instance: Store? = null
        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { it.reload(); instance = it }
        }
    }
}
