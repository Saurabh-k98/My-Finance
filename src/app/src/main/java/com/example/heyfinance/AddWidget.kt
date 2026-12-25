package com.example.heyfinance
import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews

class AddWidget : AppWidgetProvider() {
  override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
    val open = PendingIntent.getActivity(c, 0, Intent(c, QuickAddActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    val v = RemoteViews(c.packageName, R.layout.widget)
    v.setOnClickPendingIntent(R.id.add, open)
    ids.forEach { m.updateAppWidget(it, v) }
  }
}
