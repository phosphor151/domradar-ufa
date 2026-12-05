package ru.domradar.ufa.sync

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
import ru.domradar.ufa.MainActivity
import ru.domradar.ufa.R
import ru.domradar.ufa.data.FeedDiff
import ru.domradar.ufa.data.Quarter

object Notifier {
    private const val CHANNEL_ID = "updates"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Новые ЖК и сдача домов", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "Новые жилые комплексы, сданные дома и переносы сроков"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun notifyDiff(context: Context, diff: FeedDiff) {
        if (diff.isEmpty) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val lines = buildList {
            diff.added.forEach { add("Новый ЖК: ${it.name}") }
            diff.becameBuilt.forEach { add("Сдан дом: ${it.name}") }
            diff.maxAdded.forEach { add("Чат в MAX: ${it.name}") }
            diff.chatsAdded.forEach { add("Новый чат жильцов: ${it.name}") }
            diff.completionChanged.forEach { (c, old) ->
                add("${c.name}: срок ${Quarter.parse(old)?.title ?: old} → ${c.completion?.let { Quarter.parse(it)?.title ?: it } ?: "?"}")
            }
        }
        val intent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("ДомРадар: ${lines.size} изменени${if (lines.size == 1) "е" else "й"}")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.InboxStyle().also { s -> lines.take(6).forEach(s::addLine) })
            .setContentIntent(intent)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(1, notification)
    }
}
