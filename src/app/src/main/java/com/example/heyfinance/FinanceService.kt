package com.example.heyfinance
import android.app.*
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.abs

class FinanceService : Service() {
  companion object { var running = false }
  private var bubble: View? = null

  override fun onBind(i: Intent?) = null

  override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
    if (i?.action == "stop") stopSelf()
    return START_NOT_STICKY
  }

  override fun onCreate() {
    super.onCreate()
    running = true
    getSystemService(NotificationManager::class.java)
      .createNotificationChannel(NotificationChannel("f", "Floating button", NotificationManager.IMPORTANCE_LOW))
    val stop = PendingIntent.getService(this, 1,
      Intent(this, FinanceService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
    startForeground(1, Notification.Builder(this, "f").setSmallIcon(android.R.drawable.ic_input_add)
      .setContentTitle("My Finance").setContentText("Floating button is on")
      .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build())
    showBubble()
  }

  private fun showBubble() {
    if (!Settings.canDrawOverlays(this)) return
    val wm = getSystemService(WindowManager::class.java)
    val size = (56 * resources.displayMetrics.density).toInt()
    val lp = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
      gravity = Gravity.TOP or Gravity.START; x = 20; y = 300 }
    val v = TextView(this).apply {
      text = "₹+"; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
      background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF3949AB.toInt()) }
    }
    var sx = 0; var sy = 0; var dx = 0f; var dy = 0f; var moved = false
    v.setOnTouchListener { _, e ->
      when (e.action) {
        MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; dx = e.rawX; dy = e.rawY; moved = false }
        MotionEvent.ACTION_MOVE -> {
          val mx = e.rawX - dx; val my = e.rawY - dy
          if (abs(mx) > 15 || abs(my) > 15) moved = true
          if (moved) { lp.x = sx + mx.toInt(); lp.y = sy + my.toInt(); wm.updateViewLayout(v, lp) }
        }
        MotionEvent.ACTION_UP -> if (!moved)
          startActivity(Intent(this, QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
      true
    }
    wm.addView(v, lp); bubble = v
  }

  override fun onDestroy() {
    if (bubble?.isAttachedToWindow == true) getSystemService(WindowManager::class.java).removeView(bubble)
    running = false
    super.onDestroy()
  }
}
