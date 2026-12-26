package com.example.heyfinance
import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews

class SummaryWidget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
    val db = Db(c)
    val v = RemoteViews(c.packageName, R.layout.summary)
    v.setTextViewText(R.id.total, "Total spent " + c.money(db.tx().filter { !it.income }.sumOf { it.amount }))
    val set = c.budgets(db).associateBy { it.first }
    listOf(Triple("week", R.id.week, R.id.weekBar), Triple("month", R.id.month, R.id.monthBar)).forEach { (p, text, bar) ->
      val b = set[p]
      v.setTextViewText(text, if (b == null) "No ${p}ly limit set"
        else (if (b.second > b.third) "⚠️ " else "✅ ") + "This $p: ${c.money(b.second)} / ${c.money(b.third)}")
      v.setProgressBar(bar, 100, if (b == null || b.third <= 0) 0 else (b.second * 100 / b.third).toInt(), false)
    }
    v.setOnClickPendingIntent(R.id.root,
      PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
    ids.forEach { m.updateAppWidget(it, v) }
  }
}

fun Context.refreshWidget() {
  val m = AppWidgetManager.getInstance(this)
  SummaryWidget().onUpdate(this, m, m.getAppWidgetIds(ComponentName(this, SummaryWidget::class.java)))
}
