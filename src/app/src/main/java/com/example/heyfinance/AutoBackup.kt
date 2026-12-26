package com.example.heyfinance
import android.app.job.*
import android.content.*
import android.net.Uri
import android.provider.DocumentsContract as Docs
import java.text.SimpleDateFormat
import java.util.*

private const val FILE = "my-finance-auto-backup.json"
private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

/** Updates the one backup file in the chosen folder, creating it if it is missing. */
@Synchronized
fun Context.autoBackup(): Boolean {
  val folder = prefs().getString("folder", "")!!
  if (folder == "") return false
  return runCatching {
    val tree = Uri.parse(folder)
    val root = Docs.buildDocumentUriUsingTree(tree, Docs.getTreeDocumentId(tree))
    val children = Docs.buildChildDocumentsUriUsingTree(tree, Docs.getTreeDocumentId(tree))
    var found: Uri? = null
    contentResolver.query(children, arrayOf(Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_DISPLAY_NAME),
      null, null, null)!!.use { q ->
      while (q.moveToNext()) if (q.getString(1) == FILE)
        found = Docs.buildDocumentUriUsingTree(tree, q.getString(0))
    }
    Db(this).use { db ->
      // Never replace an existing backup with an empty app, for example right after reinstalling.
      check(found == null || db.tx().isNotEmpty())
      val file = found ?: Docs.createDocument(contentResolver, root, "application/json", FILE)!!
      contentResolver.openOutputStream(file, "wt")!!.use { it.write(backupJson(db).toByteArray()) }
      prefs().edit().putString("backupUri", file.toString()).apply()
    }
    prefs().edit().putString("lastBackup", today()).apply()
  }.isSuccess
}

fun Context.scheduleBackup() {
  val jobs = getSystemService(JobScheduler::class.java)
  if (prefs().getString("folder", "") == "") jobs.cancel(1)
  else if (jobs.getPendingJob(1) == null) jobs.schedule(
    JobInfo.Builder(1, ComponentName(this, BackupJob::class.java))
      .setPeriodic(86_400_000L).setPersisted(true).build())
}

/** Catches up if the system delayed the daily job. */
fun Context.backupIfDue() {
  scheduleBackup()
  if (prefs().getString("lastBackup", "") != today()) Thread { autoBackup() }.start()
}

class BackupJob : JobService() {
  override fun onStartJob(p: JobParameters): Boolean {
    Thread { if (p.jobId == 2) checkBills() else autoBackup(); jobFinished(p, false) }.start()
    return true
  }
  override fun onStopJob(p: JobParameters) = true
}
