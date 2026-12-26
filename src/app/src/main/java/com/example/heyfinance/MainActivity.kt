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
  val db by lazy { Db(this) }
  private var screen = "Transactions"
  private var income = false
  private var mode = 1 // 0 day, 1 month, 2 year
  private val anchor = Calendar.getInstance()
  private var drawerOpen = false
  private var shouldAsk = true
  lateinit var body: LinearLayout

  internal var query = ""
  private var unlocked = false
  private var leftAt = 0L
  private fun locked() = prefs().getBoolean("lock", false) && !unlocked
  override fun onStop() { super.onStop(); leftAt = SystemClock.elapsedRealtime() }
  override fun onResume() {
    super.onResume()
    if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 60_000) unlocked = false
    applyRecurring(db); backupIfDue(); scheduleBills(); checkBills(); render()
  }
  override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f && !drawerOpen && !screen.endsWith("settings")) render() }
  @Deprecated("Deprecated in Java")
  override fun onBackPressed() {
    if (drawerOpen) { drawerOpen = false; render() }
    else if (screen != "Transactions") { screen = "Transactions"; render() }
    else super.onBackPressed()
  }

  fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  fun label(s: String, size: Float = 16f, click: (() -> Unit)? = null) = TextView(this).apply {
    text = s; textSize = size; setPadding(16, 20, 16, 20); setTextColor(Color.BLACK)
    if (click != null) setOnClickListener { click() }
  }
  fun button(s: String, f: () -> Unit) = Button(this).apply {
    text = s; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); background = spaced(PRIMARY, 60f)
    stateListAnimator = null; setOnClickListener { f() } }
  private fun toggle(s: String, on: Boolean, f: (Boolean) -> Unit) = show(Switch(this).apply {
    text = s; textSize = 16f; setPadding(16, 28, 16, 28); isChecked = on; setOnCheckedChangeListener { _, v -> f(v) } })
  fun row(vararg v: View) = LinearLayout(this).apply {
    v.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) } }
  fun show(v: View) = body.addView(v)

  private var scroller: ScrollView? = null
  private var shown = ""
  private var span = 0

  fun render() {
    val y = if (shown == screen) scroller?.scrollY ?: 0 else 0
    shown = screen
    if (locked()) {
      setContentView(column().apply {
        gravity = Gravity.CENTER; setPadding(64, 64, 64, 64)
        addView(button("🔒 Unlock My Finance") {
          val k = getSystemService(KeyguardManager::class.java)
          @Suppress("DEPRECATION") val i = k.createConfirmDeviceCredentialIntent("My Finance", "Unlock to continue")
          if (i != null) startActivityForResult(i, 8) else { unlocked = true; render() }
        })
      })
      return
    }
    body = column().apply { setPadding(24, 8, 24, 48) }
    val page = column()
    page.addView(label("☰  " + if (screen == "Transactions") "My Finance" else screen, 22f) { drawerOpen = true; render() }.apply {
      setTextColor(Color.WHITE); setBackgroundColor(PRIMARY); setPadding(40, 36, 40, 36) })
    val scroll = ScrollView(this).apply { addView(body) }
    scroller = scroll; page.addView(scroll)
    scroll.post { scroll.scrollTo(0, y) }
    val root = FrameLayout(this).apply { fitsSystemWindows = true; setBackgroundColor(0xFFF2F3FA.toInt()); addView(page) }
    when (screen) {
      "Transactions" -> transactions()
      "Analytics" -> analytics()
      "Categories" -> categories()
      "Search" -> searchScreen()
      "Recurring" -> recurringScreen()
      "Budgets" -> budgetScreen()
      "Bills" -> billScreen()
      "Goals" -> goalScreen()
      "User settings" -> userSettings()
      else -> appSettings()
    }
    if (drawerOpen) {
      root.addView(View(this).apply { setBackgroundColor(0x88000000.toInt()); setOnClickListener { drawerOpen = false; render() } })
      val menu = column().apply { setBackgroundColor(Color.WHITE); setPadding(32, 48, 32, 32); isClickable = true }
      menu.addView(photo(88))
      menu.addView(label(prefs().getString("name", "")!!.ifEmpty { "Create profile" }, 22f) { go("User settings") }.apply { setTextColor(PRIMARY) })
      listOfNotNull("Transactions", "Analytics".takeIf { prefs().getBoolean("analytics", true) }, "Categories", "Search", "Recurring", "Budgets", "Bills", "Goals", "User settings", "App settings").forEach { s -> menu.addView(label(s) { go(s) }) }
      root.addView(ScrollView(this).apply { setBackgroundColor(Color.WHITE); isClickable = true; addView(menu) },
        FrameLayout.LayoutParams(resources.displayMetrics.widthPixels * 3 / 4, -1))
    }
    setContentView(root)
    refreshWidget()
  }
  private fun go(s: String) { screen = s; drawerOpen = false; render() }

  private fun tabs() {
    fun tab(s: String, v: Boolean) = button(s) { income = v; render() }.apply { alpha = if (income == v) 1f else 0.4f }
    show(row(tab("💸 Expense", false), tab("💰 Income", true)))
  }
  fun txRow(t: Tx) {
    val name = if (t.sub == "") t.cat else t.cat + " › " + t.sub
    val icon = if (t.sub == "") emoji(t.cat) else emoji(t.sub, t.cat)
    val date = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(t.time))
    val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    line.addView(label(icon, 28f))
    line.addView(label(name + "\n" + date + "  " + t.note), LinearLayout.LayoutParams(0, -2, 1f))
    line.addView(label((if (t.income) "+" else "-") + money(t.amount), 17f).apply { setTextColor(if (t.income) GREEN else RED) })
    line.setOnClickListener {
      AlertDialog.Builder(this).setTitle(name + "  " + money(t.amount))
        .setPositiveButton("Edit") { _, _ ->
          startActivity(Intent(this, QuickAddActivity::class.java).putExtra("id", t.id)) }
        .setNeutralButton("Delete") { _, _ -> db.delete(t.id); render() }
        .setNegativeButton("Cancel", null).show()
    }
    card(body, line)
  }

  private fun transactions() {
    val main = body
    val wide = resources.configuration.screenWidthDp >= 600
    val left = if (wide) column() else main
    val right = if (wide) column() else main
    if (wide) show(LinearLayout(this).apply {
      addView(left, LinearLayout.LayoutParams(0, -2, 1f)); addView(right, LinearLayout.LayoutParams(0, -2, 1f)) })
    body = left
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
    trend()
    val start = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
    val month = exp.filter { it.time >= start.timeInMillis }.groupBy { it.cat }.map { it.key to it.value.sumOf { t -> t.amount } }
    if (month.isNotEmpty()) {
      val box = column()
      box.addView(label("🥧 This month by category", 19f))
      box.addView(PieChart(this, month.map { it.second }), LinearLayout.LayoutParams(-1, dp(180)))
      month.forEachIndexed { n, (c, sum) ->
        box.addView(label("● ${emoji(c)} $c  ${money(sum)}").apply { setTextColor(COLORS[n % COLORS.size]) }) }
      card(body, box)
    }
    body = right
    tabs()
    show(button("➕ Add " + if (income) "income" else "expense") {
      startActivity(Intent(this, QuickAddActivity::class.java).putExtra("income", income)) })
    val list = if (income) inc else exp
    if (list.isEmpty()) show(label("🪙 Nothing here yet"))
    list.forEach { txRow(it) }
    body = main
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
    val days = ((minOf(to.timeInMillis, System.currentTimeMillis()) - from.timeInMillis - 1) / 86_400_000L + 1).coerceAtLeast(1)
    fun kpi(title: String, value: String) = column().apply {
      background = spaced(Color.WHITE); addView(label(title + "\n" + value, 17f)) }
    show(row(kpi("💵 Total", money(total)), kpi("📆 Daily average", money(total / days))))
    show(row(kpi("🔝 Largest", money(list.maxOfOrNull { it.amount } ?: 0.0)),
      kpi("🧾 Entries", "${list.size}")))
    show(row(kpi("📈 vs previous", if (previous == 0.0) "–" else "%+.0f%%".format((total - previous) * 100 / previous)),
      kpi("🏦 Net saved", money(net))))
    val limits = listOf("week" to "limitWeek", "month" to "limitMonth")
    val spent = db.tx().filter { !it.income }
    show(label("🎯 Spend against target", 19f))
    limits.forEach { (p, key) ->
      val from2 = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        if (p == "week") add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))
        else set(Calendar.DAY_OF_MONTH, 1) }
      val to2 = (from2.clone() as Calendar).apply { add(if (p == "week") Calendar.WEEK_OF_YEAR else Calendar.MONTH, 1) }
      val used = spent.filter { it.time >= from2.timeInMillis && it.time < to2.timeInMillis }.sumOf { it.amount }
      val limit = prefs().getString(key, "")!!.toDoubleOrNull()
      val box = column()
      box.addView(label("This $p: ${money(used)}\n" + if (limit == null) "No target. Set one in User settings."
        else if (used > limit) "⚠️ ${money(used - limit)} over ${money(limit)}" else "✅ ${money(limit - used)} left of ${money(limit)}"))
      if (limit != null) box.addView(bar(used, limit, if (used > limit) RED else GREEN))
      card(body, box)
    }
    trend()
    show(button("📤 Export data (CSV)") { export() })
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

    if (mode == 0) list.forEach { txRow(it) }
  }

  private fun trend() {
    val unit = intArrayOf(Calendar.DAY_OF_MONTH, Calendar.WEEK_OF_YEAR, Calendar.MONTH, Calendar.YEAR)[span]
    val count = intArrayOf(14, 8, 12, 5)[span]
    val now = Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
      if (span == 1) add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))
      if (span > 1) set(Calendar.DAY_OF_MONTH, 1)
      if (span == 3) set(Calendar.MONTH, 0) }
    val starts = (count - 1 downTo 0).map { (now.clone() as Calendar).apply { add(unit, -it) } }
    val values = DoubleArray(count) { n ->
      val end = (starts[n].clone() as Calendar).apply { add(unit, 1) }
      db.tx(starts[n].timeInMillis, end.timeInMillis).filter { it.income == income }.sumOf { it.amount } }
    val format = SimpleDateFormat(listOf("d", "d/M", "MMM", "yyyy")[span], Locale.getDefault())
    val names = starts.map { format.format(it.time) }
    val box = column()
    box.addView(label("📊 " + (if (income) "Income" else "Spending") + " trend", 19f))
    box.addView(row(*listOf("Daily", "Weekly", "Monthly", "Yearly").mapIndexed { n, s ->
      button(s) { span = n; render() }.apply { textSize = 13f; alpha = if (span == n) 1f else 0.4f } }.toTypedArray()))
    box.addView(BarChart(this, values, names) { n ->
      Toast.makeText(this, names[n] + ": " + money(values[n]), Toast.LENGTH_SHORT).show() }, LinearLayout.LayoutParams(-1, dp(180)))
    card(body, box)
  }

  private fun export() {
    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
      .setType("text/csv").putExtra(Intent.EXTRA_TITLE, "my-finance.csv"), 7)
  }

  @Deprecated("Deprecated in Java")
  override fun onActivityResult(code: Int, result: Int, data: Intent?) {
    val uri = data?.data
    if (code == 8 && result == RESULT_OK) { unlocked = true; leftAt = 0; return }
    if (result == RESULT_OK && uri != null) when (code) {
      9 -> savePhoto(uri)
      10 -> backup(uri)
      11 -> restore(uri)
      12 -> {
        contentResolver.takePersistableUriPermission(uri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs().edit().putString("folder", uri.toString()).remove("lastBackup").apply()
        scheduleBackup()
        val ok = autoBackup()
        Toast.makeText(this, if (ok) "Backup saved in that folder" else "Not saved: cannot write there, or a backup exists and the app is empty (restore it first)",
          Toast.LENGTH_LONG).show()
        render()
      }
    }
    if (code != 7 || result != RESULT_OK || uri == null) return
    fun cell(s: String) = "\"" + (if (s.firstOrNull() in listOf('=', '+', '-', '@')) "'" else "") + s.replace("\"", "\"\"") + "\""
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val text = "\uFEFFDate,Type,Category,Subcategory,Amount,Note\n" + db.tx().joinToString("\n") { t ->
      listOf(date.format(Date(t.time)), if (t.income) "Income" else "Expense", cell(t.cat), cell(t.sub),
        t.amount.toBigDecimal().toPlainString(), cell(t.note)).joinToString(",") }
    val ok = runCatching { contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) } }.isSuccess
    Toast.makeText(this, if (ok) "Data exported" else "Export failed", Toast.LENGTH_LONG).show()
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
    show(photo(120))
    show(button("📷 Change profile picture") { pick(9, Intent.ACTION_OPEN_DOCUMENT, "image/*") })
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
    show(button("📤 Export data (CSV)") { export() })
    show(button("💾 Back up data") { pick(10, Intent.ACTION_CREATE_DOCUMENT, "application/json", "my-finance-backup.json") })
    show(button("♻️ Restore backup") { pick(11, Intent.ACTION_OPEN_DOCUMENT, "*/*") })
    val folder = prefs().getString("folder", "")!!
    show(label("Daily auto backup: " + if (folder == "") "off" else
      Uri.decode(folder.substringAfterLast("/")) + "\nLast backup: " + prefs().getString("lastBackup", "not yet")))
    show(button("📁 Choose auto backup folder") {
      startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 12) })
    if (folder != "") show(button("Turn off auto backup") {
      prefs().edit().remove("folder").remove("lastBackup").apply(); scheduleBackup(); render() })
    show(button("📧 Email backup") { emailBackup() })
    toggle("App lock (uses your screen lock)", prefs().getBoolean("lock", false)) { on ->
      if (on && !getSystemService(KeyguardManager::class.java).isDeviceSecure) {
        Toast.makeText(this, "Set a screen lock on the device first", Toast.LENGTH_LONG).show(); render()
      } else { unlocked = true; prefs().edit().putBoolean("lock", on).apply() }
    }
    show(label("Currency (now ${prefs().getString("currency", "₹")})"))
    show(row(*listOf("₹", "$", "€", "£").map { c ->
      val on = prefs().getString("currency", "₹") == c
      button(if (on) "✓ $c" else c) { prefs().edit().putString("currency", c).apply(); render() }
        .apply { alpha = if (on) 1f else 0.35f } }.toTypedArray()))
  }

  private fun emailBackup() {
    val address = prefs().getString("email", "")!!
    if (address == "" || !autoBackup()) {
      Toast.makeText(this, "Add your email in User settings and choose an auto backup folder first", Toast.LENGTH_LONG).show()
      return
    }
    val file = Uri.parse(prefs().getString("backupUri", ""))
    val mail = Intent(Intent.ACTION_SEND).setType("application/json")
      .putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
      .putExtra(Intent.EXTRA_SUBJECT, "My Finance backup")
      .putExtra(Intent.EXTRA_STREAM, file)
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    mail.clipData = ClipData.newRawUri("backup", file)
    mail.selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
    runCatching { startActivity(mail) }.onFailure {
      Toast.makeText(this, "No email app found", Toast.LENGTH_LONG).show() }
  }

  fun askNotify() {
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
