package org.jellyfin.androidtv.idanflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.say

@Composable
private fun BoxScope.Wordmark() {
	Label(
		"IDANFLIX", Modifier.align(Alignment.TopStart).padding(horizontal = 96.dp, vertical = 62.dp),
		size = 40.sp, serif = true, weight = FontWeight.Bold, lines = 1,
	)
}

/** Spec 10: after two crashes in a row at start. Continue watching and search, nothing that our service sends. */
@Composable
fun BoxScope.SafeHomeScreen(
	cards: List<Card>?,
	memory: ScreenMemory,
	onPlay: (Card) -> Unit,
	onSearch: () -> Unit,
	onUsual: () -> Unit,
) {
	val found = cards.orEmpty().distinctBy { it.id }.filter { it.id != null }
	val keys = found.map { "safe/${it.id}" }
	LaunchedEffect(keys, memory.focused) {
		memory.settle(keys + "safe/search" + "safe/usual", keys.firstOrNull() ?: "safe/search")
	}
	Wordmark()
	Column(Modifier.fillMaxWidth().padding(top = 188.dp)) {
		Column(Modifier.padding(horizontal = 96.dp)) {
			Label(say("פתחנו מסך פשוט", "We opened a simple screen"), size = 72.sp, serif = true, weight = FontWeight.Medium)
			Label(say(
				"האפליקציה נסגרה פעמיים ברצף. אפשר להמשיך לצפות מכאן.",
				"The app closed twice in a row. You can keep watching from here.",
			), color = LocalPalette.current.t2)
			Spacer(Modifier.height(40.dp))
			if (cards == null) Waiting(size = 48)
			else Label(
				when {
					found.isEmpty() -> say("אין כרגע מה להמשיך", "Nothing to continue right now")
					else -> say("להמשיך לצפות", "Continue watching")
				},
				size = 34.sp, weight = FontWeight.SemiBold, lines = 1,
			)
		}
		LazyRow(
			contentPadding = PaddingValues(horizontal = 96.dp, vertical = 24.dp),
			horizontalArrangement = Arrangement.spacedBy(28.dp),
		) {
			items(found, key = { it.id.orEmpty() }) { card ->
				WideCard(card, { onPlay(card) }, memory, "safe/${card.id}")
			}
		}
		Row(Modifier.padding(horizontal = 96.dp, vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
			ActionButton(say("חיפוש", "Search"), onSearch, memory = memory, key = "safe/search")
			ActionButton(say("לנסות את הבית הרגיל", "Try the usual home screen"), onUsual, memory = memory, key = "safe/usual")
		}
	}
}

/** Mockup 39. */
@Composable
fun BoxScope.UpdateDialog(mayWait: Boolean, memory: ScreenMemory, onUpdate: () -> Unit, onLater: () -> Unit) = ChoiceDialog(
	say("יש עדכון לאפליקציה", "An app update is available"),
	listOfNotNull(say("לעדכן עכשיו", "Update now") to onUpdate, (say("להזכיר לי מחר", "Remind me tomorrow") to onLater).takeIf { mayWait }),
	memory,
	// Back is "tomorrow"; when it cannot wait any more it leads to the update
	if (mayWait) onLater else onUpdate,
	text = say(
		"צריך לעדכן כדי שהכול ימשיך לעבוד. בסוף העדכון פותחים את האפליקציה שוב.",
		"Update so that everything keeps working. When it's done, open the app again.",
	),
	details = listOf(null, say("אפשר לדחות עד 7 ימים", "You can postpone for up to 7 days").takeIf { mayWait }),
)

/** Mockup 37, once per TV. The report button is on a title's page and on its long press; the player has none yet. */
@Composable
fun BoxScope.FirstStartScreen(memory: ScreenMemory, together: Boolean = true, onDone: () -> Unit) {
	LaunchedEffect(Unit) { memory.focus("first/done") }
	BackHandler(onBack = onDone)
	Wordmark()
	Column(Modifier.fillMaxWidth().padding(top = 230.dp), horizontalAlignment = Alignment.CenterHorizontally) {
		Label(say(
			"שלושה דברים שכדאי להכיר", "Three things to know",
		), size = 72.sp, serif = true, weight = FontWeight.Medium, align = TextAlign.Center)
		Spacer(Modifier.height(110.dp))
		Row(Modifier.padding(horizontal = 152.dp), horizontalArrangement = Arrangement.spacedBy(116.dp)) {
			Tip(
				null, say("לחיצה ארוכה", "Long press"),
				say("על כל סרט או סדרה פותחת עוד אפשרויות", "Opens more options on any movie or series"), Modifier.weight(1f),
			)
			Tip(
				Glyphs.FLAG, say("משהו לא עובד?", "Something not working?"),
				say(
					"כפתור הדיווח נמצא בדף של כל סרט ובלחיצה ארוכה עליו",
					"The report button is on every movie's page and in its long-press menu",
				),
				Modifier.weight(1f),
			)
			// a shared profile is made by our service
			if (!together) Tip(
				Glyphs.MESSAGE, say("חסר משהו?", "Missing something?"),
				say("אפשר לכתוב למנהל השירות", "Send the service a message"), Modifier.weight(1f),
			)
			else Tip(
				Glyphs.PEOPLE, say("צופים ביחד?", "Watching together?"),
				say("יוצרים פרופיל משותף ובוחרים בו בלחיצה אחת", "Create a shared profile and pick it with one press"), Modifier.weight(1f),
			)
		}
		Spacer(Modifier.height(100.dp))
		ActionButton(say("הבנתי, אפשר להתחיל", "Got it, let's start"), onDone, memory = memory, key = "first/done")
	}
}

/** [glyph] null: the word on the remote's middle button. */
@Composable
private fun Tip(glyph: String?, title: String, text: String, modifier: Modifier) {
	val palette = LocalPalette.current
	Column(modifier) {
		Box(
			Modifier.size(92.dp, 88.dp).border(2.dp, palette.t3, RoundedCornerShape(14.dp)),
			contentAlignment = Alignment.Center,
		) {
			if (glyph == null) Label("OK", size = 32.sp, color = Color.White, weight = FontWeight.SemiBold, lines = 1)
			else Glyph(glyph, palette.t1)
		}
		Spacer(Modifier.height(20.dp))
		Label(title, size = 44.sp, serif = true, weight = FontWeight.Medium, lines = 2)
		Spacer(Modifier.height(12.dp))
		Label(text, color = palette.t2)
	}
}
