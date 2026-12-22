package app.pennymonkey

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class Category(val id: Long, val name: String, val budget: Long?)
data class Card(val id: Long, val name: String, val last4: String, val opening: Long, val balance: Long)
data class Tx(val id: Long, val amount: Long, val isIn: Boolean, val categoryId: Long?, val cardId: Long?, val note: String, val at: Long)
data class Snapshot(val categories: List<Category> = emptyList(), val cards: List<Card> = emptyList(), val txs: List<Tx> = emptyList())

/** The whole backend: SQLite on the phone. Every write reloads [data], which the screens observe. */
class Store private constructor(context: Context) : SQLiteOpenHelper(context, "pennymonkey.db", null, 1) {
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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun <T> read(sql: String, row: (Cursor) -> T): List<T> =
        readableDatabase.rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(row(c)) } }

    private fun Cursor.longOrNull(i: Int) = if (isNull(i)) null else getLong(i)

    private fun reload() {
        data = Snapshot(
            categories = read("SELECT id, name, budget FROM category ORDER BY name COLLATE NOCASE") {
                Category(it.getLong(0), it.getString(1), it.longOrNull(2))
            },
            cards = read(
                "SELECT id, name, last4, opening, opening + COALESCE((SELECT SUM(CASE is_in WHEN 1 THEN amount ELSE -amount END) " +
                    "FROM tx WHERE card_id = card.id), 0) FROM card ORDER BY id"
            ) { Card(it.getLong(0), it.getString(1), it.getString(2), it.getLong(3), it.getLong(4)) },
            txs = read("SELECT id, amount, is_in, category_id, card_id, note, at FROM tx ORDER BY at DESC, id DESC") {
                Tx(it.getLong(0), it.getLong(1), it.getInt(2) == 1, it.longOrNull(3), it.longOrNull(4), it.getString(5), it.getLong(6))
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

    fun saveCategory(id: Long?, name: String, budget: Long?) =
        save("category", id, ContentValues().apply { put("name", name); put("budget", budget) })

    /** [balance] is what the card holds now; the opening figure is worked back from it. */
    fun saveCard(id: Long?, name: String, last4: String, balance: Long) {
        val moved = data.cards.find { it.id == id }?.let { it.balance - it.opening } ?: 0
        save("card", id, ContentValues().apply { put("name", name); put("last4", last4); put("opening", balance - moved) })
    }

    fun addTx(amount: Long, isIn: Boolean, categoryId: Long?, cardId: Long?, note: String) =
        save("tx", null, ContentValues().apply {
            put("amount", amount); put("is_in", if (isIn) 1 else 0); put("category_id", categoryId)
            put("card_id", cardId); put("note", note); put("at", System.currentTimeMillis())
        })

    fun deleteCategory(id: Long) = delete("category", id)
    fun deleteCard(id: Long) = delete("card", id)
    fun deleteTx(id: Long) = delete("tx", id)

    companion object {
        @Volatile private var instance: Store? = null
        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { it.reload(); instance = it }
        }
    }
}
