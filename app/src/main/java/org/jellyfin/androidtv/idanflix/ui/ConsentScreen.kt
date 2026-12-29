package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.say

/** The words of the legal review of 28.12; a change of meaning here raises PRIVACY_VERSION. */
private val Disclosure get() = say(
	"מנהל השירות יכול לראות באיזה פרופיל ובאיזה בית צפו בכל כותר, מתי ועד לאן הגיעו. " +
		"הנתונים משמשים להמשך צפייה, להמלצות ולדוחות לפי פרופיל ובית. " +
		"היסטוריית הצפייה נשמרת ללא מועד מחיקה קבוע, גם לאחר סגירת הפרופיל. " +
		"אפשר לקרוא את הצהרת הפרטיות המלאה ולבקש מחיקה.",
	"Whoever runs the service can see in which profile and which home every title was watched, when, and how far. " +
		"The data is used to continue watching, for recommendations, and for reports by profile and home. " +
		"The viewing history is kept with no fixed deletion date, also after the profile is closed. " +
		"You can read the full privacy statement and ask for deletion.",
)

/**
 * Before anybody's viewing is collected. The box is empty at every entry, and only the button after it agrees: Back, the
 * full statement and "not now" never do.
 */
@Composable
fun BoxScope.ConsentScreen(
	name: String,
	checked: Boolean,
	memory: ScreenMemory,
	onCheck: () -> Unit,
	onAgree: () -> Unit,
	onLater: () -> Unit,
	onStatement: () -> Unit,
) {
	val palette = LocalPalette.current
	Column(
		Modifier.fillMaxSize().padding(horizontal = 200.dp, vertical = 54.dp),
		verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
	) {
		Label(say("הפרטיות של $name", "Privacy for $name"), size = 64.sp, serif = true, weight = FontWeight.Medium, lines = 1)
		Label(Disclosure, size = 30.sp)
		val agree = say(
			"קראתי את הצהרת הפרטיות ואני מסכים/ה לאיסוף נתוני הצפייה ולשימוש בהם כמפורט בה.",
			"I have read the privacy statement and agree to the collection and use of the viewing data as described in it.",
		)
		val state = if (checked) say("מסומן", "Checked") else say("לא מסומן", "Not checked")
		Pressable(
			onCheck, agree,
			Modifier.semantics { stateDescription = state; role = Role.Checkbox }.onPreviewKeyEvent {
				// the wide box stands over all the buttons: down leads to the one that agrees
				val down = it.key == Key.DirectionDown && it.type == KeyEventType.KeyDown
				if (down) memory.focus("consent/agree")
				down
			},
			memory = memory, key = "consent/box",
		) { focused ->
			val ink = if (focused) palette.onLight else palette.t1
			Row(
				Modifier.clip(RoundedCornerShape(12.dp))
					.background(if (focused) palette.t1 else palette.s2.copy(alpha = .88f))
					.padding(horizontal = 28.dp, vertical = 20.dp),
				horizontalArrangement = Arrangement.spacedBy(24.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Box(
					Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(ink).padding(4.dp)
						.clip(RoundedCornerShape(5.dp)).background(if (focused) palette.t1 else palette.s2),
					contentAlignment = Alignment.Center,
				) { if (checked) Box(Modifier.size(22.dp).clip(RoundedCornerShape(4.dp)).background(ink)) }
				Label(agree, Modifier.width(1360.dp), size = 28.sp, color = ink)
			}
		}
		Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
			ActionButton(
				say("אישור והמשך", "Agree and continue"), { if (checked) onAgree() },
				if (checked) Modifier else Modifier.alpha(.45f).semantics { disabled() },
				memory = memory, key = "consent/agree",
			)
			ActionButton(say("לא עכשיו", "Not now"), onLater, memory = memory, key = "consent/later")
			ActionButton(say("הצהרת הפרטיות המלאה", "Full privacy statement"), onStatement, memory = memory, key = "consent/statement")
		}
	}
}
