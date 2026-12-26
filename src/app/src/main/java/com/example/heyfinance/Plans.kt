package com.example.heyfinance
import android.app.*
import android.app.job.*
import android.content.*
import android.text.InputType
import android.widget.*
import org.json.*
import java.text.SimpleDateFormat
import java.util.*

private fun Context.items(key: String) = JSONArray(prefs().getString(key, "[]"))
private fun Context.store(key: String, a: JSONArray) = prefs().edit().putString(key, a.toString()).apply()
private fun midnight() = Calendar.getInstance().apply {
  set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
private fun month(c: Calendar) = SimpleDateFormat("yyyy-MM", Locale.US).format(c.time)

/** Next unpaid due date of a monthly bill, and the days left (negative = overdue). */
private fun due(b: JSONObject): Pair<Calendar, Int> {
  val d = midnight().apply { set(Calendar.DAY_OF_MONTH, 1) }
  while (month(d) <= b.optString("paid")) d.add(Calendar.MONTH, 1)
  d.set(Calendar.DAY_OF_MONTH, minOf(b.getInt("day"), d.getActualMaximum(Calendar.DAY_OF_MONTH)))
  return d to Math.round((d.timeInMillis - midnight().timeInMillis) / 86_400_000.0).toInt()
}

private fun whenText(left: Int) = if (left < 0) "⚠️ overdue by ${-left} days" else if (left == 0) "due today" else "due in $left days"

fun Context.scheduleBills() {
  val jobs = getSystemService(JobScheduler::class.java)
  if (items("bills").length() > 0 && jobs.getPendingJob(2) == null) jobs.schedule(
    JobInfo.Builder(2, ComponentName(this, BackupJob::class.java)).setPeriodic(86_400_000L).setPersisted(true).build())
}

fun Context.checkBills() {
  val all = items("bills")
  val lines = (0 until all.length()).map { all.getJSONObject(it) }.mapNotNull { b ->
    val left = due(b).second
    if (left <= 2) "${b.getString("name")} ${money(b.getDouble("amount"))}, ${whenText(left)}" else null }
  val today = midnight().timeInMillis.toString()
  if (lines.isEmpty() || prefs().getString("billNotified", "") == today) return
  val nm = getSystemService(NotificationManager::class.java)
  nm.createNotificationChannel(NotificationChannel("bills", "Bill reminders", NotificationManager.IMPORTANCE_HIGH))
  nm.notify(3, Notification.Builder(this, "bills").setSmallIcon(android.R.drawable.ic_dialog_info)
    .setContentTitle("Bills to pay").setContentText(lines.first())
    .setStyle(Notification.BigTextStyle().bigText(lines.joinToString("\n"))).setAutoCancel(true).build())
  prefs().edit().putString("billNotified", today).apply()
}

private fun MainActivity.form(title: String, hints: List<String>, done: (List<String>) -> Unit) {
  val fields = hints.mapIndexed { i, h -> EditText(this).apply { hint = h
    if (i > 0 || h == "Amount") inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL } }
  val box = column().apply { fields.forEach { addView(it) } }
  AlertDialog.Builder(this).setTitle(title).setView(box)
    .setPositiveButton("Save") { _, _ -> done(fields.map { it.text.toString().trim() }); render() }
    .setNegativeButton("Cancel", null).show()
}

fun MainActivity.billScreen() {
  val all = items("bills")
  show(button("➕ Add monthly bill") {
    form("New bill", listOf("Name", "Amount", "Due day of month (1-31)")) { (name, amount, day) ->
      val a = amount.toDoubleOrNull(); val d = day.toIntOrNull()
      if (name == "" || a == null || d == null || d !in 1..31) {
        Toast.makeText(this, "Fill in all three fields", Toast.LENGTH_LONG).show()
      } else {
        val passed = d < midnight().get(Calendar.DAY_OF_MONTH)
        store("bills", all.put(JSONObject().put("name", name).put("amount", a).put("day", d)
          .put("paid", if (passed) month(midnight()) else "")))
        scheduleBills(); askNotify()
      }
    }
  })
  for (i in 0 until all.length()) {
    val b = all.getJSONObject(i)
    val (date, left) = due(b)
    val box = column()
    box.addView(label("🧾 ${b.getString("name")}  ${money(b.getDouble("amount"))}\n" +
      SimpleDateFormat("d MMM", Locale.getDefault()).format(date.time) + ", " + whenText(left)))
    box.addView(row(button("✅ Paid") {
      db.add(b.getDouble("amount"), b.getString("name"), false, System.currentTimeMillis(), "Bills", "")
      b.put("paid", month(date)); store("bills", all); checkBudget(db); render()
    }, button("Remove") { all.remove(i); store("bills", all); render() }))
    card(body, box)
  }
}

fun MainActivity.goalScreen() {
  val all = items("goals")
  show(button("➕ Add savings goal") {
    form("New goal", listOf("Name", "Target amount")) { (name, target) ->
      val t = target.toDoubleOrNull()
      if (name != "" && t != null && t > 0) store("goals", all.put(JSONObject().put("name", name).put("target", t).put("saved", 0.0)))
    }
  })
  for (i in 0 until all.length()) {
    val g = all.getJSONObject(i)
    val saved = g.getDouble("saved"); val target = g.getDouble("target")
    val box = column()
    box.addView(label("🎯 ${g.getString("name")}\n${money(saved)} of ${money(target)}" + if (saved >= target) "  🎉" else ""))
    box.addView(bar(saved, target, GREEN))
    box.addView(row(button("➕ Add money") {
      form("Add to ${g.getString("name")}", listOf("Amount")) { (amount) ->
        amount.toDoubleOrNull()?.let { g.put("saved", saved + it); store("goals", all) } }
    }, button("Remove") { all.remove(i); store("goals", all); render() }))
    card(body, box)
  }
}
