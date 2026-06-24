package com.yunus.camasirhane.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * Jetpack Compose'da LocalContext.current bazen ContextWrapper döner,
 * doğrudan Activity değil. Bu fonksiyon wrapper zincirini takip ederek
 * gerçek Activity referansını bulur.
 *
 * Firebase Phone Auth gibi Activity gerektiren API'ler için kritiktir.
 */
fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
