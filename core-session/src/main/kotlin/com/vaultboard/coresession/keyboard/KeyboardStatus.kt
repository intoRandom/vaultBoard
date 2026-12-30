// core-session/src/main/kotlin/com/vaultboard/coresession/keyboard/KeyboardStatus.kt

package com.vaultboard.coresession.keyboard

import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo

enum class KeyboardStatus {
    /** Not enabled in the system settings. */
    DISABLED,
    /** Enabled, but the keyboard in use is another one. */
    NOT_SELECTED,
    ACTIVE;

    companion object {
        /** Compared by package: the concrete Service changes if the base keyboard is replaced. */
        fun resolve(ownPackage: String, enabledPackages: List<String>, selectedPackage: String?): KeyboardStatus =
            when {
                ownPackage !in enabledPackages -> DISABLED
                selectedPackage != ownPackage -> NOT_SELECTED
                else -> ACTIVE
            }

        fun read(context: Context): KeyboardStatus {
            val selected = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            return resolve(
                ownPackage = context.packageName,
                enabledPackages = context.getSystemService(InputMethodManager::class.java)
                    .enabledInputMethodList.map { it.packageName },
                selectedPackage = selected?.let(ComponentName::unflattenFromString)?.packageName
            )
        }
    }
}

/** Live status: observes the selected keyboard and reads it again when focus returns. */
@Composable
internal fun rememberKeyboardStatus(): KeyboardStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(KeyboardStatus.read(context)) }
    val focused = LocalWindowInfo.current.isWindowFocused

    LaunchedEffect(focused) { status = KeyboardStatus.read(context) }
    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                status = KeyboardStatus.read(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, observer
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return status
}
