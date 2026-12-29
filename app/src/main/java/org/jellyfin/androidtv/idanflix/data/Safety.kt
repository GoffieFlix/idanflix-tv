package org.jellyfin.androidtv.idanflix.data

import android.content.SharedPreferences
import androidx.core.content.edit
import java.security.cert.CertificateNotYetValidException

/** A crash this soon after the app started counts as a crash at start. */
const val START_MILLIS = 60_000L
private const val CRASHES = "crashes"
private const val ERROR = "error"
private const val VERSION = "version"

/**
 * Spec 10: two crashes in a row at start lead to the safe home, and it stays until the person asks for the usual one
 * or a new version is installed.
 */
class CrashGuard(private val store: SharedPreferences, version: Int, private val now: () -> Long) {
	private val started = now()

	init {
		if (store.getInt(VERSION, version) != version) store.edit { remove(CRASHES) }
		store.edit { putInt(VERSION, version) }
	}

	val safe get() = store.getInt(CRASHES, 0) >= 2

	/** The last crash, until the server was told. */
	val lastError get() = store.getString(ERROR, null)

	// written at once: the process is about to die
	fun crashed(error: Throwable) = store.edit(commit = true) {
		putString(ERROR, describe(error))
		if (now() - started < START_MILLIS) putInt(CRASHES, store.getInt(CRASHES, 0) + 1)
	}

	/** The app ran long enough. The safe home running says nothing about the usual one. */
	fun survived() {
		if (!safe) store.edit { remove(CRASHES) }
	}

	/** One more crash leads straight back. */
	fun tryUsual() = store.edit(commit = true) { putInt(CRASHES, 1) }

	fun reported() = store.edit { remove(ERROR) }
}

/** Kinds of error and places in the code. Never the message: it can hold a name or an address. */
fun describe(error: Throwable): String = generateSequence(error) { it.cause }.take(4).joinToString(" < ") { cause ->
	val places = cause.stackTrace
	val place = places.firstOrNull { it.className.startsWith("org.jellyfin.androidtv") } ?: places.firstOrNull()
	cause.javaClass.simpleName + place?.let { " at ${it.className.substringAfterLast('.')}:${it.lineNumber}" }.orEmpty()
}.take(200)

/** A stack trace without the messages in it: kinds of error and places in the code. */
fun wordless(trace: String?): String = trace.orEmpty().lines().mapNotNull { line ->
	if (line.startsWith("\t")) line.takeIf { PLACE.containsMatchIn(it) } ?: KIND.find(line.trim())?.let { "\t${it.value}" }
	else KIND.find(line)?.value
}.joinToString("\n")

private val PLACE = Regex("^\\s+(at [\\w.$/@<>-]+\\(|\\.\\.\\. \\d+ more)")
private val KIND = Regex("^(Caused by: |Suppressed: )?([a-z]\\w*\\.)+[A-Z][\\w$]*(?=:|$)")

/** A certificate that is "not valid yet" means the TV's date is wrong (spec 14, row 8). */
fun clockBehind(error: Throwable): Boolean =
	generateSequence(error) { it.cause }.take(8).any { it is CertificateNotYetValidException }
