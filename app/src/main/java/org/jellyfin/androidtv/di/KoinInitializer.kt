// Changed for IDANFLIX between 2026-12-24 and 2026-12-24. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv.di

import android.content.Context
import androidx.startup.Initializer
import org.jellyfin.androidtv.LogInitializer
import org.jellyfin.androidtv.idanflix.idanflixModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin

class KoinInitializer : Initializer<KoinApplication> {
	override fun create(context: Context): KoinApplication = startKoin {
		androidContext(context)

		modules(
			androidModule,
			appModule,
			idanflixModule, // IDANFLIX
			authModule,
			playbackModule,
			preferenceModule,
			utilsModule,
		)
	}

	override fun dependencies() = listOf(LogInitializer::class.java)
}

