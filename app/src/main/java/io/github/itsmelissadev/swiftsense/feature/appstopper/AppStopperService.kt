package io.github.itsmelissadev.swiftsense.feature.appstopper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import io.github.itsmelissadev.swiftsense.MainActivity
import io.github.itsmelissadev.swiftsense.R
import io.github.itsmelissadev.swiftsense.data.PreferenceManager
import io.github.itsmelissadev.swiftsense.service.shell.ShellBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppStopperService : Service() {
    private lateinit var preferenceManager: PreferenceManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var configObservationJob: Job? = null
    private var loopJob: Job? = null

    companion object {
        private const val CHANNEL_ID = "stopper_service_channel"
        private const val NOTIFICATION_ID = 105
        const val ACTION_STOP = "io.github.itsmelissadev.swiftsense.feature.appstopper.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        preferenceManager = PreferenceManager(this)

        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                createNotification(0, 10),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, createNotification(0, 10))
        }
        observeConfigChanges()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            serviceScope.launch {
                preferenceManager.setStopperServiceRunning(false)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private data class StopperConfig(
        val apps: Set<String>,
        val interval: Int,
        val mode: String,
        val targetUserId: Int
    )

    private fun observeConfigChanges() {
        configObservationJob?.cancel()
        configObservationJob = serviceScope.launch {
            combine(
                preferenceManager.stopperApps,
                preferenceManager.stopperInterval,
                preferenceManager.stopperMode,
                preferenceManager.stopperTargetUserId
            ) { apps, interval, mode, targetUserId ->
                StopperConfig(apps, interval, mode, targetUserId)
            }.distinctUntilChanged().collectLatest { config ->
                loopJob?.cancel()
                updateNotification(config.apps.size, config.interval)

                if (config.apps.isNotEmpty()) {
                    loopJob = serviceScope.launch {
                        while (true) {
                            stopTargetApps(config.apps, config.mode, config.targetUserId)
                            delay(config.interval * 1000L)
                        }
                    }
                }
            }
        }
    }

    private suspend fun stopTargetApps(apps: Set<String>, mode: String, targetUserId: Int) {
        val filtered = apps.filter { it != packageName && !it.contains("shizuku", ignoreCase = true) && it.isNotBlank() }
        if (filtered.isEmpty()) return
        withContext(Dispatchers.IO) {
            val cmdPrefix = if (mode.equals("SIMPLE", ignoreCase = true)) "am kill" else "am force-stop"
            val cmd = filtered.joinToString("; ") { "$cmdPrefix --user $targetUserId $it" }
            ShellBridge.run(cmd)
        }
    }

    private fun updateNotification(appsCount: Int, intervalSeconds: Int) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, createNotification(appsCount, intervalSeconds))
    }

    private fun createNotification(appsCount: Int, intervalSeconds: Int): Notification {
        val stopIntent = Intent(this, AppStopperService::class.java).apply { action = ACTION_STOP }
        val stopPI = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE)
        val mainPI = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            MainActivity.createRouteIntent(this, "app_stopper"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = getString(R.string.stopper_notif_desc, appsCount, intervalSeconds)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.stopper_notif_title))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_bolt_24px)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(mainPI)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.stop_service),
                stopPI
            )
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.stopper_notif_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onDestroy() {
        _isRunning.value = false
        configObservationJob?.cancel()
        loopJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
