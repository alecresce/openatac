package it.atacmerda.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import it.atacmerda.app.MainActivity
import it.atacmerda.app.R
import kotlinx.coroutines.flow.first

/** Optional local notification when a newer release is found (requires POST_NOTIFICATIONS on 13+). */
object UpdateNotification {
    private const val CHANNEL_ID = "updates"

    suspend fun showIfNeeded(context: Context, settingsRepository: SettingsRepository, info: UpdateInfo) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val settings = settingsRepository.settings.first()
        if (settings.lastNotifiedVersion == info.tagName) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Aggiornamenti app", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Avvisi quando è disponibile una nuova versione di ATAC merda"
                },
            )
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_settings", true)
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_update)
            .setContentTitle("ATAC merda ${info.versionName} disponibile")
            .setContentText("Apri l'app e vai in Impostazioni per scaricare l'aggiornamento.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(2001, notification) }
        settingsRepository.setLastNotifiedVersion(info.tagName)
    }
}
