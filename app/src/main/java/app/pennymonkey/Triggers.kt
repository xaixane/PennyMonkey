package app.pennymonkey

import android.os.Handler
import android.os.Looper
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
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
    private var detector = ShakeDetector()
    private val handler = Handler(Looper.getMainLooper())
    private val overlay by lazy { QuickOverlay(this) }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) listen()
            else {
                sensors.unregisterListener(this@ShakeService)
                overlay.dismiss()
            }
        }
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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        detector = ShakeDetector(Prefs.shakeThreshold(this))
        return START_STICKY
    }

    private fun note(outcome: String) = getSharedPreferences("settings", MODE_PRIVATE).edit()
        .putString("last_shake", LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm:ss a")) + ": " + outcome).apply()

    /** Draws the sheet over whatever is open, and falls back to a notification if it never appears. */
    private fun openOrNotify() {
        val failure = runCatching { overlay.show() }.exceptionOrNull()
        handler.postDelayed({
            if (overlay.isVisible) note("opened the pop-up")
            else if (failure != null || overlay.isUp) {
                overlay.dismiss()
                note("detected, but the pop-up could not be drawn" + (failure?.let { " (${it.javaClass.simpleName})" } ?: ""))
                offerNotification()
            }
        }, 1000)
    }

    private fun offerNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("tap", "Tap to add", NotificationManager.IMPORTANCE_HIGH))
        manager.notify(
            2,
            Notification.Builder(this, "tap")
                .setSmallIcon(R.drawable.ic_rupee)
                .setContentTitle("Add money")
                .setContentText("The pop-up could not open. Tap to add.")
                .setContentIntent(PendingIntent.getActivity(this, 2, quickAdd(this), PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .setTimeoutAfter(20_000)
                .build(),
        )
    }

    override fun onDestroy() {
        running = false
        overlay.dismiss()
        unregisterReceiver(screen)
        sensors.unregisterListener(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        val (x, y, z) = event.values
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (g > strongest) strongest = g
        if (!detector.onSample(g, SystemClock.elapsedRealtime())) return
        if (overlay.isUp || QuickAddActivity.visible) return
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) return note("detected while locked, so ignored")
        if (!Settings.canDrawOverlays(this)) return note("detected, but \"Display over other apps\" is off")
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        openOrNotify()
    }

    companion object {
        /** True while the listener is alive in this process. */
        var running = false
            private set

        /** The hardest movement felt since the listener started, in g. */
        var strongest = 0f
            private set

        fun report(context: Context): String {
            val last = prefs(context).getString("last_shake", null) ?: "none yet"
            return (if (running) "Listening" else "Not listening") +
                ". Strongest movement felt: " + String.format(Locale.US, "%.1f", strongest) + " g, needs " +
                Prefs.shakeThreshold(context) + " g twice.\nLast shake: " + last
        }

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
