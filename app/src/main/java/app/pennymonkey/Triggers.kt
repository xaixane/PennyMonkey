package app.pennymonkey

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.service.quicksettings.TileService
import kotlin.math.sqrt

private fun quickAdd(context: Context) =
    Intent(context, QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

class QuickTile : TileService() {
    override fun onClick() {
        unlockAndRun {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, quickAdd(this), PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(quickAdd(this))
            }
        }
    }
}

/** Listens for a shake while the screen is on. Opening over other apps needs the overlay permission. */
class ShakeService : Service(), SensorEventListener {
    private val detector = ShakeDetector()
    private val sensors by lazy { getSystemService(SensorManager::class.java) }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) =
            if (intent.action == Intent.ACTION_SCREEN_ON) listen() else sensors.unregisterListener(this@ShakeService)
    }

    private fun listen() {
        sensors.unregisterListener(this)
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("shake", "Shake to add", NotificationManager.IMPORTANCE_MIN))
        val notification = Notification.Builder(this, "shake")
            .setSmallIcon(R.drawable.ic_rupee)
            .setContentTitle("Shake to add money")
            .setContentIntent(PendingIntent.getActivity(this, 0, quickAdd(this), PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, notification)
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
        listen()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        running = false
        unregisterReceiver(screen)
        sensors.unregisterListener(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        val (x, y, z) = event.values
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (!detector.onSample(g, SystemClock.elapsedRealtime())) return
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked || !Settings.canDrawOverlays(this)) return
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        startActivity(quickAdd(this))
    }

    companion object {
        /** True while the listener is alive in this process. */
        var running = false
            private set

        private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        fun isOn(context: Context) = prefs(context).getBoolean("shake", false) && Settings.canDrawOverlays(context)

        fun setOn(context: Context, on: Boolean) {
            prefs(context).edit().putBoolean("shake", on).apply()
            val service = Intent(context, ShakeService::class.java)
            if (on) context.startForegroundService(service) else context.stopService(service)
        }
    }
}

/** Brings shake to add and recurring alarms back after a restart or an update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (ShakeService.isOn(context)) ShakeService.setOn(context, true)
        Recurring.run(context) // alarms do not survive a restart
    }
}
