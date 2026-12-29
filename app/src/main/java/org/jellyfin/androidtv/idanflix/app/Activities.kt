package org.jellyfin.androidtv.idanflix.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.data.Gate
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.koin.android.ext.android.get
import java.util.Locale

/**
 * The app is in the language its last person chose, whatever language the TV is set to (spec 3.1).
 * ponytail: the few texts that are still upstream's follow a change only when the app opens again.
 */
fun Context.inAppLanguage(): Context {
	val configuration = Configuration(resources.configuration)
	val english = Profiles(this).run { comfort(lastViewer) }.english
	Language.english = english
	configuration.setLocale(Locale.forLanguageTag(if (english) "en-US" else "he-IL"))
	return createConfigurationContext(configuration)
}

/** For a screen that comes back. A film never runs then: it stopped, with its place kept, when the TV went off. */
fun Activity.openAfterTvWasOff() {
	val profiles = application.get<Profiles>()
	Opening.start(this, Opening.sound(profiles.comfort(profiles.lastViewer)))
}

fun Activity.rememberUse() {
	application.get<Profiles>().lastUsed = System.currentTimeMillis()
}

/** After four hours without use (spec 4.1) the app asks again. True: it is on its way there. */
fun Activity.askWhoIsWatching(): Boolean {
	val household = application.get<Household>()
	val current = application.get<SessionRepository>().currentSession.value?.userId
	val ask = Gate.askOnReturn(household.list(), current, application.get<Profiles>().lastUsed, System.currentTimeMillis())
	if (ask) {
		// said outright: leaving this activity counts as use, so the start screen would not ask by itself
		startActivity(Intent(this, StartupActivity::class.java).putExtra(EXTRA_SWITCH_TO, ""))
		finish()
	}
	return ask
}
