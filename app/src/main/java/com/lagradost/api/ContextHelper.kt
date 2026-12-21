@file:JvmName("ContextHelper_jvmKt")

package com.lagradost.api

import android.content.Context
import java.lang.ref.WeakReference

// Android implementation of the bundled SDK's no-op JVM context helper.
// Reference: CloudStream v4.8.0 ContextHelper.android.kt (GPL-3.0).
@Volatile private var androidContext: WeakReference<Context>? = null

fun getContext(): Any? = androidContext?.get()

/** Object descriptor deliberately matches the bundled SDK's setContext(Object) ABI. */
fun setContext(context: Any?) {
    val actual = (if (context is WeakReference<*>) context.get() else context) as? Context
    androidContext = actual?.let { WeakReference(it) }
}
