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
    text = s; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(PRIMARY); setOnClickListener { f() } }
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
    val root = FrameLayout(this).apply { fitsSystemWindows = true; setBackgroundColor(Color.WHITE); addView(page) }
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
  }
  private fun go(s: String) { screen = s; drawerOpen = false; render() }

  private fun tabs() {
    fun tab(s: String, v: Boolean) = button(s) { income = v; render() }.apply { alpha = if (income == v) 1f else 0.45f }
    show(row(tab("Expense", false), tab("Income", true)))
  }
  private fun txRow(t: Tx) {
    val path = t.cat + if (t.sub == "") "" else " › " + t.sub
    val date = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(t.time))
    val item = label("${money(t.amount)}  $path\n$date  ${t.note}") {
      AlertDialog.Builder(this).setMessage("Delete this transaction?")
        .setPositiveButton("Delete") { _, _ -> db.delete(t.id); render() }
        .setNegativeButton("Cancel", null).show()
    }
    item.setTextColor(if (t.income) GREEN else RED)
    show(item)
  }

  private fun transactions() {
    val all = db.tx()
    show(label("Balance\n${money(all.sumOf { if (it.income) it.amount else -it.amount })}", 28f).apply {
      setTextColor(Color.WHITE); setBackgroundColor(0xFF00897B.toInt()); setPadding(40, 36, 40, 36) })
    if (prefs().getBoolean("alerts", false)) budgets(db).forEach { (name, spent, limit) ->
      show(label("This $name: ${money(spent)} of ${money(limit)}").apply { setTextColor(if (spent > limit) RED else GREEN) }) }
    tabs()
    show(button("Add " + if (income) "income" else "expense") {
      startActivity(Intent(this, QuickAddActivity::class.java).putExtra("income", income)) })
    all.filter { it.income == income }.forEach { txRow(it) }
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
    fun fmt(p: String, time: Long) = SimpleDateFormat(p, Locale.getDefault()).format(Date(time))
    show(row(*listOf("Day", "Month", "Year").mapIndexed { i, s ->
      button(s) { mode = i; render() }.apply { alpha = if (mode == i) 1f else 0.45f } }.toTypedArray()))
    show(row(button("‹") { anchor.add(field, -1); render() },
      button(fmt(listOf("d MMM yy", "MMM yyyy", "yyyy")[mode], from.timeInMillis)) {
        DatePickerDialog(this, { _, y, m, d -> anchor.set(y, m, d); render() },
          anchor.get(Calendar.YEAR), anchor.get(Calendar.MONTH), anchor.get(Calendar.DAY_OF_MONTH)).show() },
      button("›") { anchor.add(field, 1); render() }))
    val all = db.tx(from.timeInMillis, to.timeInMillis)
    val (inc, exp) = all.partition { it.income }
    val i = inc.sumOf { it.amount }; val e = exp.sumOf { it.amount }
    show(label("Income ${money(i)}\nExpense ${money(e)}\nNet ${money(i - e)}", 18f))
    tabs()
    val list = if (income) inc else exp
    val total = list.sumOf { it.amount }
    if (list.isEmpty()) { show(label("Nothing recorded in this period.")); return }
    show(label("By category", 20f))
    list.groupBy { it.cat }.entries.sortedByDescending { g -> g.value.sumOf { it.amount } }.forEach { (cat, items) ->
      val sum = items.sumOf { it.amount }
      val pct = (sum * 100 / total).toInt()
      show(label("$cat  ${money(sum)}  ($pct%)"))
      show(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { progress = pct })
      items.filter { it.sub != "" }.groupBy { it.sub }.forEach { (sub, s) ->
        show(label("      $sub  ${money(s.sumOf { it.amount })}", 14f)) }
    }
    if (mode == 0) { show(label("Entries", 20f)); list.forEach { txRow(it) }; return }
    show(label(if (mode == 1) "By day" else "By month", 20f))
    list.groupBy { fmt(if (mode == 1) "d MMM" else "MMMM", it.time) }.forEach { (name, items) ->
      show(label("$name  ${money(items.sumOf { it.amount })}") {
        anchor.timeInMillis = items[0].time; mode--; render() })
    }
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
    show(button("Add category") { ask("New category") { db.addCat(it, "", income) } })
    fun remove(c: Cat) = button("Delete") {
      AlertDialog.Builder(this).setMessage("Delete ${c.name}? Past transactions keep the name.")
        .setPositiveButton("Delete") { _, _ -> db.deleteCat(c, income); render() }
        .setNegativeButton("Cancel", null).show() }
    db.cats(income).forEach { c ->
      show(row(label(c.name, 18f), button("+ Sub") { ask("Subcategory of ${c.name}") { db.addCat(it, c.name, income) } }, remove(c)))
      db.cats(income, c.name).forEach { s -> show(row(label("      ${s.name}"), remove(s))) }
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
      edit.apply(); Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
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
