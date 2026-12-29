package org.jellyfin.androidtv.idanflix.player

import android.content.Context
import androidx.core.content.edit

/**
 * A person's subtitle look and the delay of each file, kept on this TV.
 *
 * ponytail: the server keeps neither yet, so another TV starts from the usual look (docs/server-needs-player.md).
 */
class PlayerStore(context: Context) {
	private val preferences = context.getSharedPreferences("idanflix-player", Context.MODE_PRIVATE)

	fun look(user: String): Look {
		val parts = preferences.getString("look/$user", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
		if (parts == null || parts.size < FIELDS) return Look()
		val (size, height, color, background, font) = parts
		return Look(size.coerceIn(60, 200), height.coerceIn(0, 90), color.coerceIn(0, 2), background.coerceIn(0, 2),
			font.coerceIn(0, 2), easy = parts[FIELDS - 1] == 1)
	}

	fun keep(user: String, look: Look) = preferences.edit {
		val text = with(look) { listOf(size, height, color, background, font, if (easy) 1 else 0).joinToString(",") }
		if (look == Look()) remove("look/$user") else putString("look/$user", text)
	}

	fun shift(user: String, item: String): Long = preferences.getLong("shift/$user/$item", 0)

	fun keepShift(user: String, item: String, millis: Long) = preferences.edit {
		if (millis == 0L) remove("shift/$user/$item") else putLong("shift/$user/$item", millis)
	}

	private companion object {
		const val FIELDS = 6
	}
}
