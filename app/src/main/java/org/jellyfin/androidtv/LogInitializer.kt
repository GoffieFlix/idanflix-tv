// Changed for IDANFLIX between 2026-12-26 and 2026-12-26. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv

import android.content.Context
import android.util.Log
import androidx.startup.Initializer
import timber.log.Timber

class LogInitializer : Initializer<Unit> {
	override fun create(context: Context) {
		// Enable improved logging for leaking resources
		// https://wh0.github.io/2020/08/12/closeguard.html
		if (BuildConfig.DEBUG) {
			try {
				Class.forName("dalvik.system.CloseGuard")
					.getMethod("setEnabled", Boolean::class.javaPrimitiveType)
					.invoke(null, true)
			} catch (e: ReflectiveOperationException) {
				@Suppress("TooGenericExceptionThrown")
				throw RuntimeException(e)
			}
		}

		// Initialize the logging library
		// IDANFLIX: the version of the store keeps the server's address, which every request names, out of the TV's log
		Timber.plant(object : Timber.DebugTree() {
			override fun isLoggable(tag: String?, priority: Int) = BuildConfig.BUILD_TYPE != "release" || priority >= Log.WARN
		})
		Timber.i("Debug tree planted")
	}

	override fun dependencies() = emptyList<Class<out Initializer<*>>>()
}
