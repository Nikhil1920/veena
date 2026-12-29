package com.byanr.veena.android.ui

import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Whether the keyboard in use on the phone is one of Veena's, kept up to date
 * when another is switched to while it is open.
 */
@Composable
fun rememberUsesVeenaKeyboard(): Boolean {
    val context = LocalContext.current
    var uses by remember { mutableStateOf(usesVeenaKeyboard(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                uses = usesVeenaKeyboard(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, observer,
        )
        uses = usesVeenaKeyboard(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return uses
}

private fun usesVeenaKeyboard(context: Context): Boolean {
    val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
    return ComponentName.unflattenFromString(id.orEmpty())?.packageName == context.packageName
}
