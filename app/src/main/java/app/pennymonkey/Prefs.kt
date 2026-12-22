package app.pennymonkey

import android.content.Context
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Settings the screens observe. Call [load] before drawing. */
object Prefs {
    var theme by mutableStateOf("dark")
        private set
    var vibrate by mutableStateOf(true)
        private set
    var sound by mutableStateOf(true)
        private set

    var strength by mutableStateOf("medium")
        private set

    fun shakeThreshold(context: Context) = when (store(context).getString("strength", "medium")) {
        "light" -> 1.7f
        "firm" -> 2.6f
        else -> 2.1f
    }

    fun setStrength(context: Context, value: String) { strength = value; store(context).edit().putString("strength", value).apply() }

    private fun store(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = store(context)
        theme = p.getString("theme", "dark") ?: "dark"
        vibrate = p.getBoolean("vibrate", true)
        sound = p.getBoolean("sound", true)
        strength = p.getString("strength", "medium") ?: "medium"
    }

    fun setTheme(context: Context, value: String) { theme = value; store(context).edit().putString("theme", value).apply() }
    fun setVibrate(context: Context, value: Boolean) { vibrate = value; store(context).edit().putBoolean("vibrate", value).apply() }
    fun setSound(context: Context, value: Boolean) { sound = value; store(context).edit().putBoolean("sound", value).apply() }

    /** Driven directly, so it works even with the system's touch feedback off. */
    fun keyPress(context: Context) {
        if (vibrate) context.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        if (sound) context.getSystemService(AudioManager::class.java).playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 1f)
    }
}
