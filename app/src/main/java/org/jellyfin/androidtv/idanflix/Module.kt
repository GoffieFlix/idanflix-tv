package org.jellyfin.androidtv.idanflix

import org.jellyfin.androidtv.idanflix.data.SeasonRecaps
import org.jellyfin.androidtv.idanflix.data.ViewingHistory
import org.jellyfin.androidtv.idanflix.data.Reports
import java.io.File
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.idanflix.data.AutoOff
import org.jellyfin.androidtv.idanflix.app.Watching
import org.jellyfin.androidtv.di.defaultDeviceInfo
import org.jellyfin.androidtv.idanflix.data.Consent
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Leaving
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.Extras
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.Translating
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val idanflixModule = module {
	single { Profiles(androidContext()) }
	single {
		val sessions = get<SessionRepository>()
		val store = get<AuthenticationStore>()
		ServiceClient {
			val current = sessions.currentSession.value?.serverId
			(current?.let(store::getServer) ?: store.getServers().values.maxByOrNull { it.lastUsed })?.address
				// before the first sign-in: only the clock check asks then, with no token
				?: get<Profiles>().serverAddress.ifBlank { null }
		}
	}
	single { Household(androidContext(), get(), get(), get(), get(), get()) }
	single { Consent(androidContext(), get(), get(), get(defaultDeviceInfo)) }
	single { Extras(get()) }
	single { SeasonRecaps(get()) }
	single { ViewingHistory(get()) }
	single { AutoOff() }
	single { Watching() }
	single { Leaving(get()) }
	single { Translating(get()) }
	single { Reports(get(), File(androidContext().filesDir, "idanflix/reports.json"), get<Household>()::token) }
	single { Content(androidContext(), get(), get(), get(), get(), get()) }
}
