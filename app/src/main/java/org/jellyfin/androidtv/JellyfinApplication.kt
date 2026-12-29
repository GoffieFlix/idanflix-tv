// Changed for IDANFLIX between 2026-12-25 and 2026-12-25. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv

import org.jellyfin.androidtv.idanflix.app.Safety
import android.app.Application
import android.content.Context
import org.jellyfin.androidtv.telemetry.TelemetryService

class JellyfinApplication : Application() {
	override fun attachBaseContext(base: Context?) {
		super.attachBaseContext(base)
		TelemetryService.init(this)
		Safety.install(this) // IDANFLIX: two crashes at start lead to a safe home
	}
}
