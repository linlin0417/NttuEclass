package tw.edu.irika.nttueclass.ui.motion

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * CompositionLocal indicating whether animations should be minimized for accessibility
 * or user preference.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * Returns true when Android's global animator duration scale is set to 0.
 * Safely falls back to false in environments where Settings cannot be read (e.g. Previews).
 */
@Composable
fun isSystemReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember(context) {
        mutableStateOf(readSystemReducedMotion(context))
    }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readSystemReducedMotion(context)
            }
        }
        val uri = try {
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        } catch (_: Throwable) {
            null
        }
        if (uri != null) {
            try {
                resolver.registerContentObserver(uri, false, observer)
            } catch (_: Throwable) {
                // Ignore in restricted environments
            }
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: Throwable) {
                // Ignore if registration failed
            }
        }
    }

    return reduced
}

/**
 * Provides the effective reduced-motion flag combining explicit user preference and
 * the system animator duration scale.
 */
@Composable
fun ProvideReducedMotion(
    userReducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    val systemReduced = isSystemReducedMotion()
    CompositionLocalProvider(
        LocalReducedMotion provides (userReducedMotion || systemReduced),
        content = content
    )
}

private fun readSystemReducedMotion(context: Context): Boolean {
    return try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    } catch (_: Throwable) {
        false
    }
}
