package com.example.heyfinance
import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

class MainActivity : Activity() {
  private val db by lazy { Db(this) }
  private var screen = "Transactions"
  private var income = false
  private var mode = 1 // 0 day, 1 month, 2 year
  private val anchor = Calendar.getInstance()
  private var drawerOpen = false
  private var shouldAsk = true
  private lateinit var body: LinearLayout

  override fun onResume() { super.onResume(); render() }
  override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f && !drawerOpen && !screen.endsWith("settings")) render() }
  @Deprecated("Deprecated in Java")
  override fun onBackPressed() {
    if (drawerOpen) { drawerOpen = false; render() }
    else if (screen != "Transactions") { screen = "Transactions"; render() }
    else super.onBackPressed()
  }

  private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  private fun label(s: String, size: Float = 16f, click: (() -> Unit)? = null) = TextView(this).apply {
    text = s; textSize = size; setPadding(16, 20, 16, 20); setTextColor(Color.BLACK)
    if (click != null) setOnClickListener { click() }
  }
  private fun button(s: String, f: () -> Unit) = Button(this).apply {
    text = s; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); background = rounded(PRIMARY, 60f)
    stateListAnimator = null; setOnClickListener { f() } }
  private fun toggle(s: String, on: Boolean, f: (Boolean) -> Unit) = show(Switch(this).apply {
    text = s; textSize = 16f; setPadding(16, 28, 16, 28); isChecked = on; setOnCheckedChangeListener { _, v -> f(v) } })
  private fun row(vararg v: View) = LinearLayout(this).apply {
    v.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) } }
  private fun show(v: View) = body.addView(v)

  private fun render() {
    body = column().apply { setPadding(24, 8, 24, 48) }
    val page = column()
    page.addView(label("☰  " + if (screen == "Transactions") "My Finance" else screen, 22f) { drawerOpen = true; render() }.apply {
      setTextColor(Color.WHITE); setBackgroundColor(PRIMARY); setPadding(40, 36, 40, 36) })
    page.addView(ScrollView(this).apply { addView(body) })
    val root = FrameLayout(this).apply { fitsSystemWindows = true; setBackgroundColor(0xFFF2F3FA.toInt()); addView(page) }
    when (screen) {
      "Transactions" -> transactions()
      "Analytics" -> analytics()
      "Categories" -> categories()
      "User settings" -> userSettings()
      else -> appSettings()
    }
    if (drawerOpen) {
      root.addView(View(this).apply { setBackgroundColor(0x88000000.toInt()); setOnClickListener { drawerOpen = false; render() } })
      val menu = column().apply { setBackgroundColor(Color.WHITE); setPadding(32, 48, 32, 32); isClickable = true }
      menu.addView(label(prefs().getString("name", "")!!.ifEmpty { "Create profile" }, 22f) { go("User settings") }.apply { setTextColor(PRIMARY) })
      listOfNotNull("Transactions", "Analytics".takeIf { prefs().getBoolean("analytics", true) }, "Categories", "User settings", "App settings").forEach { s -> menu.addView(label(s) { go(s) }) }
      root.addView(menu, FrameLayout.LayoutParams(resources.displayMetrics.widthPixels * 3 / 4, -1))
    }
    setContentView(root)
    refreshWidget()
  }
  private fun go(s: String) { screen = s; drawerOpen = false; render() }

  private fun tabs() {
    fun tab(s: String, v: Boolean) = button(s) { income = v; render() }.apply { alpha = if (income == v) 1f else 0.4f }
    show(row(tab("💸 Expense", false), tab("💰 Income", true)))
  }
  private fun txRow(t: Tx) {
    val name = if (t.sub == "") t.cat else t.cat + " › " + t.sub
    val icon = if (t.sub == "") emoji(t.cat) else emoji(t.sub, t.cat)
    val date = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(t.time))
    val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    line.addView(label(icon, 28f))
    line.addView(label(name + "\n" + date + "  " + t.note), LinearLayout.LayoutParams(0, -2, 1f))
    line.addView(label((if (t.income) "+" else "-") + money(t.amount), 17f).apply { setTextColor(if (t.income) GREEN else RED) })
    line.setOnClickListener {
      AlertDialog.Builder(this).setMessage("Delete this transaction?")
        .setPositiveButton("Delete") { _, _ -> db.delete(t.id); render() }
        .setNegativeButton("Cancel", null).show()
    }
    card(body, line)
  }

  private fun transactions() {
    val all = db.tx()
    val (inc, exp) = all.partition { it.income }
    val i = inc.sumOf { it.amount }; val e = exp.sumOf { it.amount }
    card(body, label("Balance\n" + money(i - e) + "\n\n▲ Income " + money(i) + "     ▼ Spent " + money(e), 20f)
      .apply { setTextColor(Color.WHITE) }, color = 0xFF00796B.toInt())
    if (prefs().getBoolean("alerts", false)) budgets(db).forEach { (p, spent, limit) ->
      val box = column()
      box.addView(label((if (spent > limit) "⚠️ " else "✅ ") + "This $p: ${money(spent)} of ${money(limit)}"))
      box.addView(bar(spent, limit, if (spent > limit) RED else GREEN))
      card(body, box)
    }
    tabs()
    show(button("➕ Add " + if (income) "income" else "expense") {
      startActivity(Intent(this, QuickAddActivity::class.java).putExtra("income", income)) })
    val list = if (income) inc else exp
    if (list.isEmpty()) show(label("🪙 Nothing here yet"))
    list.forEach { txRow(it) }
    show(label("Developer: Saurabh", 13f).apply { gravity = Gravity.CENTER; setTextColor(PRIMARY) })
  }

  private fun analytics() {
    val field = intArrayOf(Calendar.DAY_OF_MONTH, Calendar.MONTH, Calendar.YEAR)[mode]
    val from = (anchor.clone() as Calendar).apply {
      set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
      if (mode > 0) set(Calendar.DAY_OF_MONTH, 1)
      if (mode > 1) set(Calendar.MONTH, 0)
    }
    val to = (from.clone() as Calendar).apply { add(field, 1) }
    val before = (from.clone() as Calendar).apply { add(field, -1) }
    fun fmt(p: String) = SimpleDateFormat(p, Locale.getDefault()).format(from.time)
    show(row(*listOf("Day", "Month", "Year").mapIndexed { i, s ->
      button(s) { mode = i; render() }.apply { alpha = if (mode == i) 1f else 0.4f } }.toTypedArray()))
    show(row(button("‹") { anchor.add(field, -1); render() },
      button("📅 " + fmt(listOf("d MMM", "MMM yyyy", "yyyy")[mode])) {
        DatePickerDialog(this, { _, y, m, d -> anchor.set(y, m, d); render() },
          anchor.get(Calendar.YEAR), anchor.get(Calendar.MONTH), anchor.get(Calendar.DAY_OF_MONTH)).show() },
      button("›") { anchor.add(field, 1); render() }))
    tabs()
    val all = db.tx(from.timeInMillis, to.timeInMillis)
    val list = all.filter { it.income == income }
    val total = list.sumOf { it.amount }
    val previous = db.tx(before.timeInMillis, from.timeInMillis).filter { it.income == income }.sumOf { it.amount }
    val net = all.sumOf { if (it.income) it.amount else -it.amount }
    val days = ((minOf(to.timeInMillis, System.currentTimeMillis()) - from.timeInMillis) / 86_400_000L + 1).coerceAtLeast(1)
    fun kpi(title: String, value: String) = column().apply {
      background = rounded(Color.WHITE); addView(label(title + "\n" + value, 17f)) }
    show(row(kpi("💵 Total", money(total)), kpi("📆 Daily average", money(total / days))))
    show(row(kpi("🔝 Largest", money(list.maxOfOrNull { it.amount } ?: 0.0)),
      kpi("🧾 Entries", "${list.size}")))
    show(row(kpi("📈 vs previous", if (previous == 0.0) "–" else "%+.0f%%".format((total - previous) * 100 / previous)),
      kpi("🏦 Net saved", money(net))))
    if (list.isEmpty()) { show(label("🪙 Nothing recorded in this period.")); return }

    val groups = list.groupBy { it.cat }.map { it.key to it.value }.sortedByDescending { g -> g.second.sumOf { it.amount } }
    val pie = column()
    pie.addView(label("🥧 Share by category", 19f))
    pie.addView(PieChart(this, groups.map { g -> g.second.sumOf { it.amount } }), LinearLayout.LayoutParams(-1, dp(220)))
    groups.forEachIndexed { n, (cat, items) ->
      val sum = items.sumOf { it.amount }
      pie.addView(label("● ${emoji(cat)} $cat  ${money(sum)}  (${(sum * 100 / total).roundToInt()}%)").apply {
        setTextColor(COLORS[n % COLORS.size]) })
      items.filter { it.sub != "" }.groupBy { it.sub }.forEach { (s, x) ->
        pie.addView(label("        ${emoji(s, cat)} $s  ${money(x.sumOf { it.amount })}", 14f)) }
    }
    card(body, pie)

    if (mode > 0) {
      val part = if (mode == 1) Calendar.DAY_OF_MONTH else Calendar.MONTH
      val values = DoubleArray(if (mode == 1) from.getActualMaximum(part) else 12)
      list.forEach { t -> val c = Calendar.getInstance().apply { timeInMillis = t.time }
        values[c.get(part) - if (mode == 1) 1 else 0] += t.amount }
      val box = column()
      box.addView(label(if (mode == 1) "📊 Day by day" else "📊 Month by month", 19f))
      box.addView(label("Highest bar: ${money(values.maxOrNull() ?: 0.0)}. Tap a bar to open it.", 13f))
      box.addView(BarChart(this, values) { n -> anchor.timeInMillis = from.timeInMillis
        anchor.add(part, n); mode--; render() }, LinearLayout.LayoutParams(-1, dp(200)))
      card(body, box)
    } else list.forEach { txRow(it) }
  }

  private fun ask(title: String, done: (String) -> Unit) {
    val input = EditText(this)
    AlertDialog.Builder(this).setTitle(title).setView(input)
      .setPositiveButton("Add") { _, _ ->
        val s = input.text.toString().trim()
        if (s.isNotEmpty()) { done(s); render() } }
      .setNegativeButton("Cancel", null).show()
  }
  private fun categories() {
    tabs()
    fun add(title: String, parent: String) {
      val icon = EditText(this).apply { hint = "Emoji (optional)" }
      val name = EditText(this).apply { hint = "Name" }
      AlertDialog.Builder(this).setTitle(title)
        .setView(column().apply { addView(icon); addView(name) })
        .setPositiveButton("Add") { _, _ ->
          val n = name.text.toString().trim()
          if (n.isNotEmpty()) {
            db.addCat(n, parent, income)
            prefs().edit().putString("emoji:$parent/$n", icon.text.toString().trim()).apply()
            render()
          }
        }.setNegativeButton("Cancel", null).show()
    }
    fun remove(c: Cat) = button("🗑️") {
      AlertDialog.Builder(this).setMessage("Delete ${c.name}? Past transactions keep the name.")
        .setPositiveButton("Delete") { _, _ -> db.deleteCat(c, income); render() }
        .setNegativeButton("Cancel", null).show() }
    show(button("➕ Add category") { add("New category", "") })
    db.cats(income).forEach { c ->
      val box = column()
      box.addView(row(label("${emoji(c.name)} ${c.name}", 19f), button("➕ Sub") { add("Subcategory of ${c.name}", c.name) }, remove(c)))
      db.cats(income, c.name).forEach { s -> box.addView(row(label("      ${emoji(s.name, c.name)} ${s.name}"), remove(s))) }
      card(body, box)
    }
  }

  private fun userSettings() {
    val number = android.text.InputType.TYPE_CLASS_NUMBER
    fun field(key: String, h: String, type: Int = android.text.InputType.TYPE_CLASS_TEXT): Pair<String, EditText> {
      show(label(h, 13f))
      val e = EditText(this).apply { inputType = type; setText(prefs().getString(key, "")) }
      show(e); return key to e
    }
    val fields = mutableListOf(field("name", "Name"), field("age", "Age", number), field("profession", "Profession"),
      field("email", "Email"))
    show(label("Spending alarm", 20f).apply { setTextColor(PRIMARY) })
    fields.add(field("limitWeek", "Weekly limit (blank for none)", number))
    fields.add(field("limitMonth", "Monthly limit (blank for none)", number))
    show(button("Save") {
      val edit = prefs().edit()
      fields.forEach { edit.putString(it.first, it.second.text.toString().trim()) }
      if (fields.takeLast(2).any { it.second.text.isNotBlank() }) { edit.putBoolean("alerts", true); askNotify() }
      edit.apply(); refreshWidget(); Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
    })
  }

  private fun appSettings() {
    toggle("Floating button", FinanceService.running) { on ->
      if (!on) stopService(Intent(this, FinanceService::class.java))
      else { start(); if (!Settings.canDrawOverlays(this)) render() }
    }
    toggle("Spending alerts", prefs().getBoolean("alerts", false)) {
      prefs().edit().putBoolean("alerts", it).apply(); if (it) askNotify() }
    toggle("Analytics", prefs().getBoolean("analytics", true)) { prefs().edit().putBoolean("analytics", it).apply() }
    show(button("📌 Add summary widget to home screen") {
      val w = android.appwidget.AppWidgetManager.getInstance(this)
      if (w.isRequestPinAppWidgetSupported)
        w.requestPinAppWidget(ComponentName(this, SummaryWidget::class.java), null, null)
      else Toast.makeText(this, "Long-press the home screen and choose Widgets", Toast.LENGTH_LONG).show()
    })
    show(label("Currency (now ${prefs().getString("currency", "₹")})"))
    show(row(*listOf("₹", "$", "€", "£").map { c ->
      button(c) { prefs().edit().putString("currency", c).apply(); render() } }.toTypedArray()))
  }

  private fun askNotify() {
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
      requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
  }

  private fun start() {
    if (Build.VERSION.SDK_INT >= 33 && shouldAsk &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
      shouldAsk = false
      requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    } else if (!Settings.canDrawOverlays(this)) {
      startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    } else startForegroundService(Intent(this, FinanceService::class.java))
  }
}
