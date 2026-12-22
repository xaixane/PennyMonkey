package app.pennymonkey

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri

/** Where the shortcuts to the quick sheet are switched on. */
@Composable
fun QuickAccessScreen() {
    val context = LocalContext.current
    val view = LocalView.current
    var shake by remember { mutableStateOf(ShakeService.isOn(context)) }

    fun turnOn() {
        ShakeService.setOn(context, true)
        shake = true
    }
    val overlay = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) turnOn()
    }
    // The notification is optional on Android 13+, so carry on whatever the answer
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (Settings.canDrawOverlays(context)) turnOn()
        else overlay.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
    }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        Title("Quick add")
        HorizontalDivider(color = Line)
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Shake to add", fontSize = 16.sp)
                Text("Opens the entry sheet over any app. Needs \"Display over other apps\" and keeps a notification running.", color = Muted, fontSize = 13.sp)
            }
            Switch(shake, onCheckedChange = { on ->
                view.tap()
                if (on) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                else { ShakeService.setOn(context, false); shake = false }
            })
        }
        HorizontalDivider(color = Line)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tap the back of the phone", fontSize = 16.sp)
            Text(
                "This is set in your phone's settings. Pick the separate \"Add Money\" app as the action.\n\n" +
                    "Pixel: Settings, System, Gestures, Quick Tap, Open app.\n" +
                    "Samsung: install Good Lock, then RegiStar, Back-Tap action.",
                color = Muted, fontSize = 13.sp,
            )
            if (android.os.Build.VERSION.SDK_INT >= 33) OutlinedButton(onClick = {
                view.tap()
                context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                    ComponentName(context, QuickTile::class.java), "Add Money",
                    Icon.createWithResource(context, R.drawable.ic_rupee), context.mainExecutor,
                ) {}
            }, shape = Corner) { Text("Add to Quick Settings") }
        }
    }
}
