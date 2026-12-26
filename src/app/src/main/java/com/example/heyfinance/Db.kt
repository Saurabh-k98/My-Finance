package com.example.heyfinance
import android.content.*
import android.database.sqlite.*

data class Tx(val id: Long, val amount: Double, val note: String, val income: Boolean,
  val time: Long, val cat: String, val sub: String)
data class Cat(val id: Long, val name: String, val parent: String)

fun Context.prefs() = getSharedPreferences("app", Context.MODE_PRIVATE)
fun Context.money(a: Double) = (if (a < 0) "-" else "") + prefs().getString("currency", "₹") + "%,.2f".format(kotlin.math.abs(a))

class Db(c: Context) : SQLiteOpenHelper(c.applicationContext, "finance.db", null, 2) {
  override fun onCreate(d: SQLiteDatabase) {
    d.execSQL("CREATE TABLE tx(id INTEGER PRIMARY KEY, amount REAL, note TEXT, income INTEGER, time INTEGER)")
    onUpgrade(d, 1, 2)
  }
  override fun onUpgrade(d: SQLiteDatabase, old: Int, new: Int) {
    d.execSQL("ALTER TABLE tx ADD COLUMN cat TEXT NOT NULL DEFAULT 'Other'")
    d.execSQL("ALTER TABLE tx ADD COLUMN sub TEXT NOT NULL DEFAULT ''")
    d.execSQL("CREATE TABLE cat(id INTEGER PRIMARY KEY, name TEXT, parent TEXT, income INTEGER, UNIQUE(name,parent,income))")
    listOf("Food", "Transport", "Bills", "Shopping", "Health", "Other").forEach { insertCat(d, it, "", false) }
    listOf("Salary", "Business", "Other").forEach { insertCat(d, it, "", true) }
  }
  private fun insertCat(d: SQLiteDatabase, name: String, parent: String, income: Boolean) {
    d.insertWithOnConflict("cat", null, ContentValues().apply {
      put("name", name); put("parent", parent); put("income", if (income) 1 else 0)
    }, SQLiteDatabase.CONFLICT_IGNORE)
  }
  fun addCat(name: String, parent: String, income: Boolean) = insertCat(writableDatabase, name, parent, income)
  fun deleteCat(c: Cat, income: Boolean) {
    writableDatabase.delete("cat", "id=? OR (parent=? AND income=?)",
      arrayOf("${c.id}", if (c.parent == "") c.name else "\u0000", if (income) "1" else "0"))
  }
  fun cats(income: Boolean, parent: String = ""): List<Cat> = readableDatabase.rawQuery(
    "SELECT id,name,parent FROM cat WHERE income=? AND parent=? ORDER BY id",
    arrayOf(if (income) "1" else "0", parent)
  ).use { q -> buildList { while (q.moveToNext()) add(Cat(q.getLong(0), q.getString(1), q.getString(2))) } }

  fun add(amount: Double, note: String, income: Boolean, time: Long, cat: String, sub: String) {
    writableDatabase.insert("tx", null, ContentValues().apply {
      put("amount", amount); put("note", note); put("income", if (income) 1 else 0)
      put("time", time); put("cat", cat); put("sub", sub)
    })
  }
  fun update(id: Long, amount: Double, note: String, income: Boolean, time: Long, cat: String, sub: String) {
    writableDatabase.update("tx", ContentValues().apply {
      put("amount", amount); put("note", note); put("income", if (income) 1 else 0)
      put("time", time); put("cat", cat); put("sub", sub)
    }, "id=?", arrayOf("$id"))
  }
  fun delete(id: Long) { writableDatabase.delete("tx", "id=?", arrayOf("$id")) }
  fun tx(from: Long = 0, to: Long = Long.MAX_VALUE): List<Tx> = readableDatabase.rawQuery(
    "SELECT id,amount,note,income,time,cat,sub FROM tx WHERE time>=? AND time<? ORDER BY time DESC",
    arrayOf("$from", "$to")
  ).use { q -> buildList { while (q.moveToNext()) add(Tx(q.getLong(0), q.getDouble(1), q.getString(2),
    q.getInt(3) == 1, q.getLong(4), q.getString(5), q.getString(6))) } }
}
