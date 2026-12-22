package app.pennymonkey

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The entry sheet drawn straight over other apps. Phones often refuse to let a background app open a
 * screen, but "Display over other apps" still allows drawing a window.
 */
class QuickOverlay(private val context: Context) {
    /** What Compose expects an activity to provide. */
    private class Host : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
        val registry = LifecycleRegistry(this)
        val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        override val viewModelStore = ViewModelStore()
    }

    private var view: View? = null
    private var host: Host? = null
    private var windows: WindowManager? = null

    val isUp get() = view != null
    val isVisible get() = view?.let { it.isAttachedToWindow && it.windowVisibility == View.VISIBLE } == true

    fun show() {
        if (view != null) return
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val window = context.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val themed = ContextThemeWrapper(window, R.style.App)
        Prefs.load(context)
        val store = Store.get(context)

        val owner = Host().apply {
            saved.performAttach()
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }
        val root = object : FrameLayout(themed) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP) dismiss()
                return true
            }
        }
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.setViewTreeViewModelStoreOwner(owner)
        root.addView(ComposeView(themed).apply { setContent { AppTheme { QuickSheet(store, floating = true, ::dismiss) } } })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, 0, PixelFormat.TRANSLUCENT,
        ).apply {
            // Shrinks the window when the keyboard opens, so the sheet stays above it
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.ime()
        }
        val manager = themed.getSystemService(WindowManager::class.java)
        manager.addView(root, params)
        view = root
        host = owner
        windows = manager
    }

    fun dismiss() {
        val shown = view ?: return
        view = null
        runCatching { windows?.removeView(shown) }
        host?.run { registry.currentState = Lifecycle.State.DESTROYED; viewModelStore.clear() }
        host = null
    }
}
