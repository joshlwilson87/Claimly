package au.org.claimly.app
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import au.org.claimly.data.*
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class ReminderWorker(context: Context, params: WorkerParameters): Worker(context,params) {
    override fun doWork(): Result {
        return try {
            val location = StorageLocation.forApp(applicationContext)
            val root = location.generations.active() ?: location.root
            if (!File(root, "configuration/settings.enc").isFile) return Result.success()
            val envelope = location.envelope
            val settings = PrivateConfiguration(File(root,"configuration"),envelope).settings()
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            if (!settings.remindersEnabled) { manager.cancel(1001); return Result.success() }
            if (Build.VERSION.SDK_INT >= 33 && applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return Result.success()
            val due = ReminderStore(File(root,"configuration/reminders.enc"),envelope).read().count { it.isDue(LocalDate.now()) }
            if (due == 0) { manager.cancel(1001); return Result.success() }
            manager.createNotificationChannel(NotificationChannel("expenses","Expense reminders",NotificationManager.IMPORTANCE_DEFAULT))
            val notification = NotificationCompat.Builder(applicationContext,"expenses").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Claimly").setContentText("You have expense reminders to review.")
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).build()
            manager.notify(1001,notification); Result.success()
        } catch (_: Exception) { Result.failure() }
    }
    companion object {
        fun configure(context: Context, enabled: Boolean) {
            val work = WorkManager.getInstance(context)
            if (enabled) work.enqueueUniquePeriodicWork("claimly-reminders",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<ReminderWorker>(1,TimeUnit.DAYS).build())
            else { work.cancelUniqueWork("claimly-reminders"); context.getSystemService(NotificationManager::class.java).cancel(1001) }
        }
    }
}
