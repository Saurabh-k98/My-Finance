package com.example.heyfinance
import android.app.*
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import java.text.DateFormat
import java.util.Calendar

class QuickAddActivity : Activity() {
  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    title = "New transaction"
    val db = Db(this)
    val day = Calendar.getInstance()
    val old = db.tx().find { it.id == intent.getLongExtra("id", -1) }
    if (old != null) { title = "Edit transaction"; day.timeInMillis = old.time }
    val income = Switch(this).apply { text = "Income"; isChecked = old?.income ?: intent.getBooleanExtra("income", false) }
    val cat = Spinner(this); val sub = Spinner(this)
    fun picked(s: Spinner) = (s.tag as List<*>)[s.selectedItemPosition].toString()
    fun fill(s: Spinner, items: List<String>, parent: String = "") {
      s.tag = items
      s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
        items.map { if (it == "No subcategory") it else emoji(it, parent) + "  " + it }) }
    fun fillCats() = fill(cat, db.cats(income.isChecked).map { it.name }.let { names ->
      if (old != null && old.income == income.isChecked && old.cat !in names) names + old.cat else names }
      .ifEmpty { listOf("Other") })
    income.setOnCheckedChangeListener { _, _ -> fillCats() }
    cat.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
      override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) {
        var names = listOf("No subcategory") + db.cats(income.isChecked, picked(cat)).map { it.name }
        val mine = old != null && old.sub != "" && old.cat == picked(cat) && old.income == income.isChecked
        if (mine && old!!.sub !in names) names = names + old.sub
        fill(sub, names, picked(cat))
        if (mine) sub.setSelection(names.indexOf(old!!.sub))
      }
      override fun onNothingSelected(p: AdapterView<*>?) {}
    }
    fillCats()
    if (old != null) cat.setSelection((cat.tag as List<*>).indexOf(old.cat).coerceAtLeast(0))
    val amount = EditText(this).apply {
      hint = "Amount"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
    val note = EditText(this).apply { hint = "Note" }
    if (old != null) { amount.setText(old.amount.toBigDecimal().toPlainString()); note.setText(old.note) }
    val date = Button(this)
    fun showDate() { date.text = DateFormat.getDateInstance().format(day.time) }
    showDate()
    date.setOnClickListener {
      DatePickerDialog(this, { _, y, m, d -> day.set(y, m, d); showDate() },
        day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH)).show()
    }
    val repeat = CheckBox(this).apply { text = "Repeat every month" }
    val save = Button(this).apply { text = "Save" }
    save.setOnClickListener {
      val a = amount.text.toString().toDoubleOrNull()
      if (a == null || a <= 0) amount.error = "Enter an amount"
      else {
        val s = if (sub.selectedItemPosition > 0) picked(sub) else ""
        if (old == null && repeat.isChecked) saveRecurring(recurring().put(org.json.JSONObject()
          .put("amount", a).put("note", note.text.toString()).put("income", income.isChecked)
          .put("cat", picked(cat)).put("sub", s).put("start", day.timeInMillis).put("n", 1)))
        if (old == null) db.add(a, note.text.toString(), income.isChecked, day.timeInMillis, picked(cat), s)
        else db.update(old.id, a, note.text.toString(), income.isChecked, day.timeInMillis, picked(cat), s)
        if (!income.isChecked) checkBudget(db)
        refreshWidget()
        finish()
      }
    }
    setContentView(ScrollView(this).apply { addView(LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 24)
      listOf(income, cat, sub, amount, note, date, repeat, save).filter { it != repeat || old == null }.forEach { addView(it) }
    }) })
  }
}
