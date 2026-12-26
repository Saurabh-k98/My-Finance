package com.example.heyfinance
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*

val COLORS = listOf(0xFF3949AB, 0xFFE65100, 0xFF00796B, 0xFFC2185B, 0xFF6A1B9A, 0xFF827717, 0xFF0277BD).map { it.toInt() }
fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun rounded(color: Int, r: Float = 32f) = GradientDrawable().apply { setColor(color); cornerRadius = r }

fun Context.spaced(color: Int, r: Float = 32f) = android.graphics.drawable.InsetDrawable(rounded(color, r), dp(5))

fun Context.card(into: LinearLayout, content: View, color: Int = Color.WHITE) {
  val box = FrameLayout(this).apply { background = rounded(color); setPadding(dp(12), dp(6), dp(12), dp(6))
    elevation = dp(2).toFloat(); addView(content) }
  into.addView(box, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(6), 0, dp(6)) })
}
fun Context.bar(value: Double, max: Double, color: Int) =
  ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
    progress = if (max > 0) (value * 100 / max).toInt() else 100
    progressTintList = android.content.res.ColorStateList.valueOf(color) }

fun Context.emoji(name: String, parent: String = ""): String {
  val own = prefs().getString("emoji:$parent/$name", "")!!
  if (own.isNotEmpty()) return own
  val known = mapOf("food" to "🍔", "transport" to "🚌", "bill" to "🧾", "shopping" to "🛍️", "health" to "💊",
    "salary" to "💼", "business" to "🏢", "coffee" to "☕", "tea" to "🍵", "grocer" to "🛒", "fuel" to "⛽",
    "petrol" to "⛽", "rent" to "🏠", "movie" to "🎬", "electric" to "💡", "mobile" to "📱", "travel" to "✈️", "other" to "📦")
  return known.entries.firstOrNull { it.key in name.lowercase() }?.value ?: if (parent == "") "🏷️" else "🔹"
}

class PieChart(c: Context, private val values: List<Double>) : View(c) {
  private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  override fun onDraw(canvas: Canvas) {
    val size = minOf(width, height) * 0.75f
    p.strokeWidth = size * 0.22f
    val box = RectF((width - size) / 2, (height - size) / 2, (width + size) / 2, (height + size) / 2)
    var start = -90f
    values.forEachIndexed { i, v ->
      val sweep = (v / values.sum() * 360).toFloat()
      p.color = COLORS[i % COLORS.size]
      canvas.drawArc(box, start, sweep, false, p)
      start += sweep
    }
  }
}

class BarChart(c: Context, private val values: DoubleArray, private val labels: List<String>, private val tap: (Int) -> Unit) : View(c) {
  private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = c.dp(10).toFloat() }
  override fun onDraw(canvas: Canvas) {
    val step = width.toFloat() / values.size
    val bottom = height - context.dp(18).toFloat()
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    values.forEachIndexed { i, v ->
      p.color = PRIMARY
      canvas.drawRect(i * step + step * 0.15f, bottom - (v / max * bottom).toFloat(), (i + 1) * step - step * 0.15f, bottom, p)
      p.color = Color.DKGRAY
      if (values.size <= 8 || i % 2 == 1) canvas.drawText(labels[i], i * step + step / 2, height - 4f, p)
    }
  }
  override fun onTouchEvent(e: MotionEvent): Boolean {
    if (e.action == MotionEvent.ACTION_UP) tap((e.x / width * values.size).toInt().coerceIn(0, values.size - 1))
    return true
  }
}
