package org.jellyfin.androidtv.idanflix.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import org.jellyfin.androidtv.auth.model.PrivateUser
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.ServerUserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import java.io.File
import java.util.UUID

/** A person or shared profile signed in on this TV. [pictures] are files or addresses the artwork loader takes. */
data class Profile(
	val id: UUID,
	val name: String,
	val shared: Boolean,
	val hasPin: Boolean,
	val pictures: List<String?>,
)

sealed interface PinAnswer {
	data object Right : PinAnswer
	data object Wrong : PinAnswer
	data object Wait : PinAnswer
	data object Unreachable : PinAnswer
}

/** Everybody signed in on this TV and what our service knows about each. Calls use the person's own token. */
class Household(
	context: Context,
	private val servers: ServerRepository,
	private val users: ServerUserRepository,
	private val authentication: AuthenticationStore,
	private val profiles: Profiles,
	private val service: ServiceClient,
) {
	private val faces = File(context.filesDir, "idanflix/faces")

	/** The server this TV last used. */
	fun serverId(): UUID? = authentication.getServers().maxByOrNull { it.value.lastUsed }?.key

	suspend fun server(): Server? = serverId()?.let { servers.getServer(it) }

	val address: String? get() = serverId()?.let { authentication.getServer(it)?.address }

	/** Signed-in users only (a token is kept for them). */
	fun members(server: Server): List<PrivateUser> =
		users.getStoredServerUsers(server).filter { it.accessToken != null }.sortedBy { it.name }

	fun token(user: UUID): String? = serverId()?.let { authentication.getUser(it, user)?.accessToken }

	private fun faceFile(picture: String) = File(faces, picture.replace('/', '_'))

	/** People first, shared profiles after them, each in name order. */
	fun list(): List<Profile> {
		val server = serverId() ?: return emptyList()
		val base = authentication.getServer(server)?.address?.trimEnd('/')
		val signedIn = authentication.getUsers(server).orEmpty().filterValues { it.accessToken != null }
		val people = signedIn.filterKeys { profiles.me(it)?.shared != true }.map { it.value.name }
		return signedIn
			.map { (id, user) ->
				val me = profiles.me(id)
				val own = listOfNotNull(me?.picture)
				// a shared profile shows its members until it has a picture of its own
				val wanted = own.ifEmpty { me?.members.orEmpty().mapNotNull { it.picture } }
				val files = wanted.map(::faceFile).filter { it.isFile }.map { it.absolutePath }
				val jellyfin = user.imageTag?.let { "$base/Users/$id/Images/Primary?tag=$it&maxWidth=480" }
				Profile(
					id, if (me?.shared == true) Words.shared(user.name, people) else user.name, me?.shared == true, me?.pin == true, files.ifEmpty { listOfNotNull(jellyfin) },
				)
			}
			.sortedWith(compareBy<Profile> { it.shared }.thenBy { it.name })
	}

	/**
	 * Reads /me and the chosen pictures again. Silent when the service is off: the kept answer stays.
	 * Returns what the server said now, or null.
	 */
	suspend fun refresh(user: UUID): Me? {
		val token = token(user) ?: return null
		val me = service.get("/me", token, Me.serializer()) ?: return null
		profiles.putMe(user, me)
		for (picture in listOfNotNull(me.picture) + me.members.mapNotNull { it.picture }) {
			val file = faceFile(picture)
			if (file.isFile) continue
			val answer = service.call("GET", "/pictures/$picture", token)
			if (answer?.ok == true) withContext(Dispatchers.IO) {
				faces.mkdirs()
				file.writeBytes(answer.body)
			}
		}
		return me
	}

	/**
	 * The grown members of a shared card who are signed in here: a request is a person's (spec 4.9). Nobody else on
	 * this TV is offered: anyone in the shared profile could then act in their name.
	 */
	suspend fun whose(shared: UUID): List<Profile> {
		// what an older version of the app kept has no member ids
		suspend fun known(user: UUID) = profiles.me(user)?.takeIf { it.memberId != null } ?: refresh(user)
		val members = (profiles.me(shared)?.takeIf { card -> card.members.any { it.id != null } } ?: refresh(shared))
			?.members.orEmpty().mapNotNull { it.id }.toSet()
		return list().filter { !it.shared }.filter { person ->
			known(person.id)?.let { !it.child && it.memberId in members } == true
		}
	}

	suspend fun checkPin(user: UUID, pin: String): PinAnswer = code(user, "POST", "/pin/check", buildJsonObject { put("pin", pin) })

	/** T18: a person's own code. [old] is needed when there already is one. */
	suspend fun setPin(user: UUID, pin: String, old: String?): PinAnswer = code(user, "PUT", "/pin", buildJsonObject {
		put("pin", pin)
		old?.let { put("old", it) }
	}).also { if (it == PinAnswer.Right) keepPin(user, true) }

	/** A server without this call (before version 16) answers "cannot". */
	suspend fun removePin(user: UUID, old: String): PinAnswer =
		code(user, "DELETE", "/pin", buildJsonObject { put("pin", old) })
			.also { if (it == PinAnswer.Right) keepPin(user, false) }

	private fun keepPin(user: UUID, on: Boolean) {
		profiles.me(user)?.let { profiles.putMe(user, it.copy(pin = on)) }
	}

	private suspend fun code(user: UUID, method: String, path: String, body: JsonObject): PinAnswer {
		val token = token(user) ?: return PinAnswer.Unreachable
		val answer = service.call(method, path, token, body.toString())
		return when {
			answer == null -> PinAnswer.Unreachable
			answer.ok -> PinAnswer.Right
			answer.status == 429 -> PinAnswer.Wait
			answer.status == 403 -> PinAnswer.Wrong
			else -> PinAnswer.Unreachable
		}
	}

	/** {theme: [pictures]} with the address of each, without the row for small children, or null when the service is off. */
	suspend fun pictures(user: UUID): Map<String, List<Pair<String, String>>>? {
		val token = token(user) ?: return null
		val answer = service.call("GET", "/pictures", token) ?: return null
		if (!answer.ok) return null
		val themes = runCatching {
			ServiceJson.decodeFromString<Map<String, List<String>>>(answer.text)
		}.getOrNull() ?: return null
		return (themes - FOR_CHILDREN).mapValues { (theme, files) ->
			files.mapNotNull { file -> service.url("/pictures/$theme/$file")?.let { "$theme/$file" to it } }
		}
	}

	/**
	 * Somebody without any picture gets one of the set by chance, one that nobody else here has while there
	 * is such. A photo they already have stays.
	 */
	suspend fun defaultPicture(user: UUID) {
		val me = profiles.me(user) ?: return
		val all = list()
		if (me.shared || me.picture != null || all.firstOrNull { it.id == user }?.pictures?.isNotEmpty() == true) return
		val themes = pictures(user)?.mapValues { (_, files) -> files.map { it.first } } ?: return
		val fit = themes.values.flatten()
		val taken = all.mapNotNull { profiles.me(it.id)?.picture }.toSet()
		(fit - taken).ifEmpty { fit }.randomOrNull()?.let { choosePicture(user, it) }
	}

	suspend fun choosePicture(user: UUID, picture: String): Boolean {
		val token = token(user) ?: return false
		val answer = service.call("PUT", "/me/picture", token, buildJsonObject { put("picture", picture) }.toString())
		if (answer?.ok != true) return false
		refresh(user)
		return true
	}

	/**
	 * A shared profile of [members] (spec 4.1): the service makes the account and signs the TV's Quick Connect [code]
	 * in to it. Returns null when done, else what to tell.
	 */
	suspend fun share(name: String, members: List<UUID>, code: String): String? {
		val tokens = members.mapNotNull(::token)
		val body = buildJsonObject {
			put("name", name)
			putJsonArray("tokens") { tokens.drop(1).forEach { add(it) } }
			put("code", code)
		}.toString()
		val answer = service.call("POST", "/shared", tokens.firstOrNull() ?: return FAILED, body) ?: return FAILED
		return when {
			answer.ok -> null
			"full" in answer.text -> say(
				"יש כבר יותר מדי פרופילים משותפים. פנו למנהל",
				"There are too many shared profiles already. Contact the admin",
			)
			"name_taken" in answer.text -> say("כבר יש משתמש בשם הזה", "A user with this name already exists")
			else -> FAILED
		}
	}

	/** A new name for a shared profile. Returns null when done, else what to tell. */
	suspend fun rename(card: UUID, name: String): String? {
		val answer = service.call("PUT", "/shared/${card.compact()}", token(card) ?: return NOT_NOW, buildJsonObject { put("name", name.trim().replace(" & ", " ו")) }.toString()) // hebrew
		return when {
			answer?.ok == true -> null.also { refresh(card) }
			answer?.status == 422 -> say("השם הזה לא מתאים. נסו שם אחר", "That name won't work. Try another one")
			else -> NOT_NOW
		}
	}

	fun signOut(user: UUID) {
		val server = serverId() ?: return
		val stored = authentication.getUser(server, user) ?: return
		authentication.putUser(server, user, stored.copy(accessToken = null))
		profiles.forget(user)
	}

	private companion object {
		const val FOR_CHILDREN = "little"
		val NOT_NOW get() = say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later")
		val FAILED get() = say("לא הצלחנו ליצור את הפרופיל המשותף. פנו למנהל", "Couldn't create the shared profile. Contact the admin")
	}
}
