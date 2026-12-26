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
    val income = Switch(this).apply { text = "Income"; isChecked = intent.getBooleanExtra("income", false) }
    val cat = Spinner(this); val sub = Spinner(this)
    fun picked(s: Spinner) = (s.tag as List<*>)[s.selectedItemPosition].toString()
    fun fill(s: Spinner, items: List<String>, parent: String = "") {
      s.tag = items
      s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
        items.map { if (it == "No subcategory") it else emoji(it, parent) + "  " + it }) }
    fun fillCats() = fill(cat, db.cats(income.isChecked).map { it.name }.ifEmpty { listOf("Other") })
    income.setOnCheckedChangeListener { _, _ -> fillCats() }
    cat.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
      override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) =
        fill(sub, listOf("No subcategory") + db.cats(income.isChecked, picked(cat)).map { it.name }, picked(cat))
      override fun onNothingSelected(p: AdapterView<*>?) {}
    }
    fillCats()
    val amount = EditText(this).apply {
      hint = "Amount"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
    val note = EditText(this).apply { hint = "Note" }
    val date = Button(this)
    fun showDate() { date.text = DateFormat.getDateInstance().format(day.time) }
    showDate()
    date.setOnClickListener {
      DatePickerDialog(this, { _, y, m, d -> day.set(y, m, d); showDate() },
        day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH)).show()
    }
    val save = Button(this).apply { text = "Save" }
    save.setOnClickListener {
      val a = amount.text.toString().toDoubleOrNull()
      if (a == null || a <= 0) amount.error = "Enter an amount"
      else {
        db.add(a, note.text.toString(), income.isChecked, day.timeInMillis, picked(cat),
          if (sub.selectedItemPosition > 0) picked(sub) else "")
        if (!income.isChecked) checkBudget(db)
        refreshWidget()
        finish()
      }
    }
    setContentView(ScrollView(this).apply { addView(LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL; setPadding(48, 24, 48, 24)
      listOf(income, cat, sub, amount, note, date, save).forEach { addView(it) }
    }) })
  }
}
