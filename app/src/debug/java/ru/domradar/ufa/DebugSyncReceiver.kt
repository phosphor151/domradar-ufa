package ru.domradar.ufa

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import ru.domradar.ufa.sync.SyncWorker

/**
 * Только в отладочной сборке: запустить фоновое обновление прямо сейчас, не открывая приложение.
 *   adb shell am broadcast -a ru.domradar.ufa.DEBUG_SYNC -p ru.domradar.ufa
 */
class DebugSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<SyncWorker>().build())
    }
}
