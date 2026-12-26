package com.example.heyfinance
import android.app.*
import android.content.Context
import android.widget.Toast
import java.util.Calendar

val PRIMARY = 0xFF3949AB.toInt()
val GREEN = 0xFF2E7D32.toInt()
val RED = 0xFFC62828.toInt()

/** (period, spent, limit) for every limit the user has set */
fun Context.budgets(db: Db): List<Triple<String, Double, Double>> = listOf("week", "month").mapNotNull { p ->
  val limit = prefs().getString(if (p == "week") "limitWeek" else "limitMonth", "")!!.toDoubleOrNull()
    ?: return@mapNotNull null
  val from = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    if (p == "week") add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))
    else set(Calendar.DAY_OF_MONTH, 1)
  }
  val to = (from.clone() as Calendar).apply { add(if (p == "week") Calendar.WEEK_OF_YEAR else Calendar.MONTH, 1) }
  Triple(p, db.tx(from.timeInMillis, to.timeInMillis).filter { !it.income }.sumOf { it.amount }, limit)
}

fun Context.checkBudget(db: Db) {
  if (!prefs().getBoolean("alerts", false)) return
  val over = budgets(db).filter { it.second > it.third }
  val start = Calendar.getInstance().apply {
    set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
  val byCat = db.tx(start.timeInMillis).filter { !it.income }.groupBy { it.cat }.mapNotNull { (c, list) ->
    val limit = prefs().getString("cb:$c", "")!!.toDoubleOrNull()
    val sum = list.sumOf { it.amount }
    if (limit != null && sum > limit) "$c this month: ${money(sum)}, budget ${money(limit)}" else null }
  val lines = over.map { "This ${it.first}: ${money(it.second)}, limit ${money(it.third)}" } + byCat
  if (lines.isEmpty()) return
  val text = lines.joinToString("\n")
  val nm = getSystemService(NotificationManager::class.java)
  nm.createNotificationChannel(NotificationChannel("budget", "Spending alarm", NotificationManager.IMPORTANCE_HIGH))
  nm.notify(2, Notification.Builder(this, "budget").setSmallIcon(android.R.drawable.ic_dialog_alert)
    .setContentTitle("Spending limit crossed").setContentText(text)
    .setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).build())
  Toast.makeText(applicationContext, "Spending limit crossed\n$text", Toast.LENGTH_LONG).show()
}
