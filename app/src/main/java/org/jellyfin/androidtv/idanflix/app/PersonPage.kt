package org.jellyfin.androidtv.idanflix.app

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.jellyfin.androidtv.idanflix.data.Actor
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.ui.PersonScreen
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.jellyfin.androidtv.idanflix.data.say

private const val ARG_PERSON = "person"
private const val ARG_NAME = "name"

fun personDestination(actor: Actor): Destination.Fragment = fragmentDestination<PersonPage> {
	putString(ARG_PERSON, actor.id)
	putString(ARG_NAME, actor.name)
}

/** More of what is here with one actor. */
class PersonPage : IdanPage() {
	private var titles by mutableStateOf<List<Card>?>(null)

	override fun forget() {
		super.forget()
		titles = null
	}

	override suspend fun load() {
		val person = arguments?.getString(ARG_PERSON) ?: return
		val found = data.titlesWith(person)
		afterMovement()
		if (found == null && titles == null) window.message = say(
			"אי אפשר כרגע. נסו שוב מאוחר יותר", "Can't do that right now. Try again later",
		)
		titles = found ?: titles ?: emptyList()
	}

	@Composable
	override fun BoxScope.Screen() =
		PersonScreen(arguments?.getString(ARG_NAME).orEmpty(), titles, chrome(), memory, window, cardActions())
}
