package org.jellyfin.androidtv.idanflix.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The language of the person at the TV (spec 3.1). Screens that read it are drawn again when it changes. */
object Language {
	var english by mutableStateOf(false)
}

/**
 * Every text of the app is written here in both languages. It is read each time: a text kept in a val or a const would
 * stay in the language it was first read in.
 */
fun say(hebrew: String, english: String): String = if (Language.english) english else hebrew
