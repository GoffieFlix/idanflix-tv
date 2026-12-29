package org.jellyfin.androidtv.idanflix.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.acra.ACRA
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.idanflix.data.CrashGuard
import org.jellyfin.androidtv.idanflix.data.START_MILLIS
import java.io.File

/** Set once when the app's process starts, before anything that could crash. */
object Safety {
	var guard: CrashGuard? = null
		private set

	val safe get() = guard?.safe == true

	@JvmStatic
	fun install(context: Context) {
		// the crash reporter's own short process must not count the app as having survived
		if (ACRA.isACRASenderServiceProcess()) return
		val guard = CrashGuard(
			context.getSharedPreferences("idanflix_safety", Context.MODE_PRIVATE), BuildConfig.VERSION_CODE,
			SystemClock::elapsedRealtime,
		)
		this.guard = guard
		val next = Thread.getDefaultUncaughtExceptionHandler()
		Thread.setDefaultUncaughtExceptionHandler { thread, error ->
			runCatching { guard.crashed(error) }
			next?.uncaughtException(thread, error)
		}
		// a kept answer may be what crashes: it goes, the reports that wait stay
		if (guard.safe) File(context.filesDir, "idanflix").listFiles { file -> file.name.startsWith("home-") }
			?.forEach { it.delete() }
		Handler(Looper.getMainLooper()).postDelayed({ guard.survived() }, START_MILLIS)
	}
}
