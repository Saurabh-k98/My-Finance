package com.example.heyfinance
import android.app.*
import android.content.*
import android.graphics.*
import android.net.Uri
import android.text.*
import android.widget.*
import org.json.*
import java.io.File
import java.util.Calendar

fun Context.recurring() = JSONArray(prefs().getString("recurring", "[]"))
fun Context.saveRecurring(a: JSONArray) = prefs().edit().putString("recurring", a.toString()).apply()

/** Adds every monthly entry that has fallen due since the app was last opened. */
fun Context.applyRecurring(db: Db) {
  val all = recurring()
  var added = false
  for (i in 0 until all.length()) {
    val r = all.getJSONObject(i)
    while (true) {
      val due = Calendar.getInstance().apply { timeInMillis = r.getLong("start"); add(Calendar.MONTH, r.getInt("n")) }.timeInMillis
      if (due > System.currentTimeMillis()) break
      db.add(r.getDouble("amount"), r.getString("note"), r.getBoolean("income"), due, r.getString("cat"), r.getString("sub"))
      r.put("n", r.getInt("n") + 1); added = true
    }
  }
  if (added) { saveRecurring(all); checkBudget(db) }
}

fun MainActivity.recurringScreen() {
  val all = recurring()
  show(label("To add one, tick \"Repeat every month\" on a new transaction. Due entries appear when you open the app."))
  for (i in 0 until all.length()) {
    val r = all.getJSONObject(i)
    val box = column()
    box.addView(label("${emoji(r.getString("cat"))} ${r.getString("cat")}  ${money(r.getDouble("amount"))}  ${r.getString("note")}"))
    box.addView(button("Stop repeating") { all.remove(i); saveRecurring(all); render() })
    card(body, box)
  }
}

fun MainActivity.budgetScreen() {
  val start = Calendar.getInstance().apply {
    set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
  val spent = db.tx(start.timeInMillis).filter { !it.income }
  show(label("Monthly budget per category. Tap one to set it."))
  db.cats(false).forEach { c ->
    val used = spent.filter { it.cat == c.name }.sumOf { it.amount }
    val limit = prefs().getString("cb:${c.name}", "")!!.toDoubleOrNull()
    val box = column()
    box.addView(label("${emoji(c.name)} ${c.name}\n${money(used)}" + if (limit == null) "" else " of ${money(limit)}") {
      val input = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER }
      AlertDialog.Builder(this).setTitle("${c.name} budget (blank to remove)").setView(input)
        .setPositiveButton("Save") { _, _ -> prefs().edit().putString("cb:${c.name}", "${input.text}").apply(); render() }
        .setNegativeButton("Cancel", null).show()
    })
    if (limit != null) box.addView(bar(used, limit, if (used > limit) RED else GREEN))
    card(body, box)
  }
}

fun MainActivity.searchScreen() {
  val input = EditText(this).apply { hint = "🔍 Note, category, amount or date (2026-12)"; setText(query) }
  val results = column()
  fun update() {
    results.removeAllViews()
    val main = body; body = results
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    db.tx().filter { "${it.note} ${it.cat} ${it.sub} ${it.amount} ${date.format(it.time)}".contains(query, true) }
      .take(100).forEach { txRow(it) }
    body = main
  }
  input.addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { query = "$s"; update() }
    override fun afterTextChanged(s: Editable?) {}
  })
  show(input); show(results); update()
}

fun MainActivity.photo(size: Int): ImageView = ImageView(this).apply {
  val file = File(filesDir, "photo.jpg")
  if (file.exists()) setImageBitmap(BitmapFactory.decodeFile(file.path))
  else setImageResource(android.R.drawable.ic_menu_camera)
  scaleType = ImageView.ScaleType.CENTER_CROP
  background = rounded(Color.LTGRAY, dp(size).toFloat()); clipToOutline = true
  layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}

fun MainActivity.pick(code: Int, action: String, type: String, name: String = "") {
  startActivityForResult(Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
    .putExtra(Intent.EXTRA_TITLE, name), code)
}

fun MainActivity.savePhoto(uri: Uri) = runCatching {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
  val opts = BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / 400) }
  val bmp = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }!!
  File(filesDir, "photo.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
}.onFailure { Toast.makeText(this, "Could not read that picture", Toast.LENGTH_LONG).show() }

private val tables = mapOf("tx" to "id,amount,note,income,time,cat,sub", "cat" to "id,name,parent,income")

fun Context.backupJson(db: Db): String {
  val root = JSONObject()
  tables.forEach { (table, cols) ->
    val rows = JSONArray()
    db.readableDatabase.rawQuery("SELECT $cols FROM $table", null).use { q ->
      while (q.moveToNext()) rows.put(JSONArray().apply { for (i in 0 until q.columnCount) put(q.getString(i)) }) }
    root.put(table, rows)
  }
  root.put("prefs", JSONObject(prefs().all.filterKeys { it !in listOf("lock", "folder", "lastBackup", "backupUri") }))
  val photo = File(filesDir, "photo.jpg")
  if (photo.exists()) root.put("photo", android.util.Base64.encodeToString(photo.readBytes(), android.util.Base64.NO_WRAP))
  return root.toString()
}

fun MainActivity.backup(uri: Uri) {
  val ok = runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(backupJson(db).toByteArray()) } }.isSuccess
  Toast.makeText(this, if (ok) "Backup saved" else "Backup failed", Toast.LENGTH_LONG).show()
}

fun MainActivity.restore(uri: Uri) {
  AlertDialog.Builder(this).setMessage("Replace all current data with this backup?")
    .setNegativeButton("Cancel", null)
    .setPositiveButton("Restore") { _, _ ->
      val ok = runCatching {
        val root = JSONObject(contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
        val saved = root.getJSONObject("prefs")
        val d = db.writableDatabase
        d.beginTransaction()
        try {
          tables.forEach { (table, cols) ->
            d.delete(table, null, null)
            val rows = root.getJSONArray(table)
            for (i in 0 until rows.length()) {
              val row = rows.getJSONArray(i)
              val values = ContentValues()
              cols.split(",").forEachIndexed { n, c -> values.put(c, row.getString(n)) }
              d.insertOrThrow(table, null, values)
            }
          }
          d.setTransactionSuccessful()
        } finally { d.endTransaction() }
        val edit = prefs().edit()
        saved.keys().forEach { k -> val v = saved.get(k)
          if (v is Boolean) edit.putBoolean(k, v) else edit.putString(k, "$v") }
        edit.apply()
        if (root.has("photo")) File(filesDir, "photo.jpg")
          .writeBytes(android.util.Base64.decode(root.getString("photo"), android.util.Base64.DEFAULT))
      }.isSuccess
      Toast.makeText(this, if (ok) "Data restored" else "That is not a valid backup", Toast.LENGTH_LONG).show()
      render()
    }.show()
}
