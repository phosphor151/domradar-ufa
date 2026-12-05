package ru.domradar.ufa

import android.app.Application
import ru.domradar.ufa.sync.Notifier
import ru.domradar.ufa.sync.SyncWorker

class DomRadarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannel(this)
        SyncWorker.schedule(this)
    }
}
