package org.jellyfin.androidtv.idanflix.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.extensions.displayPreferencesApi
import org.jellyfin.sdk.model.DeviceInfo
import timber.log.Timber
import java.time.Instant
import java.util.UUID

/** Raise it when what is collected, why, or who sees it changes: everybody is asked again. */
const val PRIVACY_VERSION = 1

/** What somebody answered to the privacy page: [version] 0 is a consent taken back. */
data class Answer(val version: Int, val at: String, val sent: Boolean = false) {
	fun text() = "$version|$at"

	companion object {
		fun of(text: String?, sent: Boolean): Answer? {
			val parts = text?.split('|') ?: return null
			return Answer(parts[0].toIntOrNull() ?: return null, parts.getOrNull(1).orEmpty(), sent)
		}
	}
}

/**
 * Nobody's viewing is collected before they agreed (legal review, 28.12). The answer belongs to a person, never to the
 * TV: it is kept here and with their own account on the server, so another TV of theirs does not ask again.
 */
class Consent(
	context: Context,
	private val household: Household,
	private val jellyfin: Jellyfin,
	private val device: DeviceInfo,
) {
	private val store = context.getSharedPreferences("idanflix_consent", Context.MODE_PRIVATE)
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

	private fun kept(user: UUID) = Answer.of(store.getString("$user", null), store.getBoolean("sent_$user", false))

	private fun keep(user: UUID, answer: Answer) = store.edit {
		putString("$user", answer.text())
		putBoolean("sent_$user", answer.sent)
	}

	/**
	 * Who still has to agree before [profile] opens. A shared profile needs each of its grown people who are signed in
	 * here; when none is, whoever opens it answers for it.
	 */
	suspend fun missing(profile: UUID): Profile? {
		val card = household.list().firstOrNull { it.id == profile } ?: return null
		val people = if (card.shared) household.whose(profile).ifEmpty { listOf(card) } else listOf(card)
		return people.firstOrNull { !given(it.id) }
	}

	private suspend fun given(user: UUID): Boolean {
		val here = kept(user)
		if (here != null) {
			// this answer may have changed on another TV: known from the next opening, so that this one does not wait
			scope.launch { sync(user) }
			return here.version >= PRIVACY_VERSION
		}
		withTimeoutOrNull(ASK_MILLIS) { sync(user) }
		return (kept(user)?.version ?: 0) >= PRIVACY_VERSION
	}

	fun give(user: UUID) = answer(user, PRIVACY_VERSION)

	fun takeBack(user: UUID) = answer(user, 0)

	private fun answer(user: UUID, version: Int) {
		keep(user, Answer(version, Instant.now().toString()))
		scope.launch { sync(user) }
	}

	/** An answer that was not sent yet goes to the server; else the server's is the one that counts. */
	private suspend fun sync(user: UUID) {
		runCatching {
			val token = household.token(user) ?: return
			val address = household.address ?: return
			val api = jellyfin.createApi(address, accessToken = token, deviceInfo = device.forUser(user)).displayPreferencesApi
			val there = withContext(Dispatchers.IO) { api.getDisplayPreferences(displayPreferencesId = ID, userId = user, client = CLIENT).content }
			val here = kept(user)
			if (here != null && !here.sent) {
				val all = there.customPrefs + (KEY to here.text())
				withContext(Dispatchers.IO) {
					api.updateDisplayPreferences(displayPreferencesId = ID, userId = user, client = CLIENT, data = there.copy(customPrefs = all))
				}
				if (kept(user) == here) keep(user, here.copy(sent = true))
			} else Answer.of(there.customPrefs[KEY], sent = true)?.let { if (kept(user) == here) keep(user, it) }
		}.onFailure { Timber.w(it, "The privacy answer stays on this TV for now") }
	}

	private companion object {
		const val ID = "idanflix-privacy"
		const val CLIENT = "idanflix"
		const val KEY = "consent"
		const val ASK_MILLIS = 4_000L
	}
}
