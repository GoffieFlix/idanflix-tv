package org.jellyfin.androidtv.idanflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.idanflix.data.say

enum class Tab {
	HOME, MOVIES, SERIES, SEARCH;

	val title get() = when (this) {
		HOME -> say("בית", "Home")
		MOVIES -> say("סרטים", "Movies")
		SERIES -> say("סדרות", "Series")
		SEARCH -> say("חיפוש", "Search")
	}
}

/** One entry of the quick switch list. */
class ProfileEntry(
	val id: String,
	val name: String,
	val pictures: List<String?>,
	val current: Boolean = false,
	val shared: Boolean = false,
)

/** What the top of every screen needs, and what its presses do. */
class Chrome(
	val name: String,
	val profiles: List<ProfileEntry> = emptyList(),
	/** OK on a tab: into its page. */
	val onTab: (Tab) -> Unit = {},
	/** The focus rests on a tab: its page opens and the focus stays on the tab. */
	val onReach: (Tab) -> Unit = {},
	val onSwitch: (String) -> Unit = {},
	/** The screen of everybody, where a person or a shared profile is added. */
	val onEverybody: () -> Unit = {},
	/** The pencil beside a name. */
	val onEdit: (String) -> Unit = {},
	val onSettings: () -> Unit = {},
	val onAbout: () -> Unit = {},
	val clock: String? = null,
)

@Composable
fun Brand(modifier: Modifier = Modifier) {
	Label(
		"IDANFLIX", modifier, size = 38.sp, serif = true, weight = FontWeight.Medium, lineHeight = 1f, lines = 1,
		direction = TextDirection.Ltr,
	)
}

@Composable
private fun clockNow(fixed: String?): String {
	var now by remember { mutableStateOf(fixed ?: time()) }
	if (fixed == null) LaunchedEffect(Unit) {
		while (true) {
			now = time()
			delay(CLOCK_TICK)
		}
	}
	return now
}

private fun time() = SimpleDateFormat("HH:mm", Locale.US).format(Date())
private const val CLOCK_TICK = 10_000L

/**
 * Brand on the right, tabs in the middle, clock and the person's full name on the left. Pressing the name opens the
 * quick switch (mockup 27). Screens without tabs pass [tabs] = false.
 */
@Composable
fun BoxScope.TopBar(
	chrome: Chrome,
	memory: ScreenMemory,
	selected: Tab?,
	modifier: Modifier = Modifier,
	tabs: Boolean = true,
) {
	val palette = LocalPalette.current
	val shared = LocalPageBar.current
	val owner = LocalPageOwner.current
	val owns = shared?.owns(owner) == true
	val userBounds = LocalUserBounds.current
	SideEffect { if (owns) shared?.show(owner) }
	DisposableEffect(shared, owner) { onDispose { shared?.release(owner) } }
	Box(Modifier.fillMaxSize().then(shared?.capture(owner) ?: Modifier)) {
		Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
		// a page without a tab of its own (settings) is left only by a press
		if (tabs && selected != null) Follow(memory) { key ->
			Tab.entries.firstOrNull { it != selected && key == "tab/${it.name}" }?.let { { chrome.onReach(it) } }
		}
		// one group for tabs and name, so left and right move between them
		// up from a page comes to the open tab, not to whatever is nearest
		val entry = if (tabs) selected?.let { "tab/${it.name}" } else null
		Box(
			modifier.align(Alignment.TopStart).fillMaxWidth().focusProperties {
				onEnter = {
					if (entry != null && requestedFocusDirection == FocusDirection.Up) {
						cancelFocusChange()
						memory.focus(entry)
					}
				}
			}.focusGroup(),
		) {
		// on the name, or in its menu, only the name is marked: the mark does not go back to the open tab
		val onName = memory.focused == "user" || memory.focused?.startsWith(WHO_MENU) == true
		val slide = rememberSlide(memory, "tab/", selected?.takeUnless { onName }?.let { "tab/${it.name}" })
		if (tabs) Row(
			modifier = Modifier
				.align(Alignment.TopCenter)
				.padding(top = 44.dp)
				.clip(RoundedCornerShape(40.dp))
				.background(palette.s1.copy(alpha = .86f))
				.padding(8.dp),
			horizontalArrangement = Arrangement.spacedBy(4.dp),
		) {
			Tab.entries.forEach { tab ->
				Pressable(
					onClick = { chrome.onTab(tab) },
					description = tab.title,
					modifier = Modifier.above(slide, "tab/${tab.name}"),
					memory = memory,
					key = "tab/${tab.name}",
					frame = false,
				) { focused ->
					val on = slide.at == "tab/${tab.name}"
					Box(
						Modifier
							.height(56.dp)
							.marked(slide, "tab/${tab.name}", focused, palette.t1, 28.dp) { pill(it, palette.t1, 28.dp) }
							.padding(horizontal = 28.dp),
						contentAlignment = Alignment.Center,
					) {
						Label(
							tab.title, lines = 1,
							color = sliding(if (on) palette.onLight else if (focused) palette.t1 else palette.t2),
							weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
						)
					}
				}
			}
		}
		Row(
			// exactly as high as the tabs, and rounded the same way (44, then 8): one pixel lower and "down" from a tab came to the name, not to the page
			modifier = Modifier.align(Alignment.TopEnd).padding(end = 96.dp, top = 44.dp).padding(top = 8.dp).height(56.dp),
			horizontalArrangement = Arrangement.spacedBy(24.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			// on the same ground as its neighbours: a bright picture can be behind it
			Label(
				clockNow(chrome.clock),
				Modifier.wrapContentHeight(unbounded = true).clip(RoundedCornerShape(28.dp)).background(palette.bg.copy(alpha = .6f))
					.padding(horizontal = 20.dp, vertical = 8.dp),
				color = palette.t1, lines = 1,
			)
			Pressable(
				onClick = { memory.focus(WHO_MENU) },
				modifier = Modifier.onGloballyPositioned {
					val bounds = it.boundsInRoot()
					if (shared == null || shared.owns(owner)) {
						shared?.user = bounds
						userBounds(bounds)
					}
				},
				description = say("${chrome.name}, להחליף צופה", "${chrome.name}, switch viewer"),
				memory = memory,
				key = "user",
				radius = 28.dp,
			) {
				Box(
					Modifier.height(56.dp).clip(RoundedCornerShape(28.dp)).background(palette.s1.copy(alpha = .86f))
						.padding(horizontal = 24.dp),
					contentAlignment = Alignment.Center,
				) { Label(chrome.name, weight = FontWeight.SemiBold, lines = 1) }
			}
		}
		}
	}
}

/** The focus key that means "the quick switch is open". */
const val WHO_MENU = "who-menu"

@Composable
fun BoxScope.WhoMenu(chrome: Chrome, memory: ScreenMemory) {
	val open = memory.focused?.startsWith(WHO_MENU) == true
	if (!open) return
	val palette = LocalPalette.current
	val close = {
		memory.focus("user")
	}
	BackHandler(onBack = close)
	val first = chrome.profiles.firstOrNull { !it.current }?.id
	memory.settle(
		chrome.profiles.flatMap { listOf("$WHO_MENU/${it.id}", "$WHO_MENU/edit/${it.id}") } + "$WHO_MENU/all" + "$WHO_MENU/kids" + "$WHO_MENU/settings" + "$WHO_MENU/about",
		"$WHO_MENU/${first ?: "settings"}",
	)
	Box(Modifier.fillMaxSize()) {
		Box(Modifier.fillMaxSize().background(palette.bg.copy(alpha = .55f)))
		Column(
			Modifier
				.align(Alignment.TopEnd)
				.padding(end = 96.dp, top = 128.dp)
				.width(640.dp)
				.clip(RoundedCornerShape(18.dp))
				.background(palette.panel)
				// a large family: the list scrolls, its last line is the settings
				.heightIn(max = 898.dp)
				.verticalScroll(rememberScrollState())
				.padding(16.dp)
				.trapFocus(),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			chrome.profiles.forEach { profile -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
				Pressable(
					modifier = Modifier.weight(1f),
					onClick = {
						close()
						if (!profile.current) chrome.onSwitch(profile.id)
					},
					description = profile.name,
					memory = memory,
					key = "$WHO_MENU/${profile.id}",
					frame = false,
				) { focused ->
					val ink = if (focused) palette.onLight else palette.t1
					Row(
						Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(12.dp))
							.background(if (focused) palette.t1 else Color.Transparent).padding(horizontal = 28.dp),
						horizontalArrangement = Arrangement.spacedBy(20.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
							profile.pictures.take(3).forEach {
								Art(it, Modifier.size(if (profile.pictures.size > 1) 34.dp else 56.dp, 56.dp).clip(RoundedCornerShape(12.dp)))
							}
						}
						Label(profile.name, Modifier.weight(1f), size = 30.sp, color = ink, weight = FontWeight.SemiBold, lines = 1)
						val tag = if (profile.current) say("עכשיו", "Now") else if (profile.shared) say("ביחד", "Together") else null
						tag?.let {
							Label(
								it, size = 26.sp, color = if (focused) palette.onLightSoft else palette.t2, lines = 1,
								align = lineEnd(),
							)
						}
					}
				}
				EditPencil(profile.name, memory, "$WHO_MENU/edit/${profile.id}", { close(); chrome.onEdit(profile.id) }, size = 64.dp)
			} }
			Spacer(Modifier.fillMaxWidth().height(1.dp).background(palette.t1.copy(alpha = .1f)))
			OptionRow(
				say("החלפה והוספת פרופיל", "Switch or add profile"), { close(); chrome.onEverybody() }, glyph = Glyphs.PEOPLE, plain = true,
				memory = memory, key = "$WHO_MENU/all",
			)
			OptionRow(
				say("הגדרות", "Settings"), { close(); chrome.onSettings() }, glyph = Glyphs.SETTINGS, plain = true,
				memory = memory, key = "$WHO_MENU/settings",
			)
			OptionRow(
				say("אודות IDANFLIX", "About IDANFLIX"), { close(); chrome.onAbout() }, glyph = Glyphs.INFO, plain = true,
				memory = memory, key = "$WHO_MENU/about",
			)
		}
	}
}

/** A question or a choice in the middle of the screen (mockup 29). Back closes it. */
@Composable
fun BoxScope.Dialog(
	title: String,
	onDismiss: () -> Unit,
	modifier: Modifier = Modifier,
	text: String? = null,
	content: @Composable () -> Unit,
) {
	val palette = LocalPalette.current
	BackHandler(onBack = onDismiss)
	Box(Modifier.fillMaxSize().background(palette.bg.copy(alpha = .72f)))
	Column(
		modifier
			.align(Alignment.Center)
			.width(940.dp)
			.clip(RoundedCornerShape(22.dp))
			.background(palette.panel)
			.padding(horizontal = 56.dp, vertical = 40.dp)
			.trapFocus(),
	) {
		Label(title, Modifier.fillMaxWidth(), size = 56.sp, serif = true, weight = FontWeight.Medium, lines = 2)
		text?.let {
			Spacer(Modifier.height(12.dp))
			Label(it, Modifier.fillMaxWidth(), size = 29.sp, color = palette.t2)
		}
		Spacer(Modifier.height(28.dp))
		content()
	}
}
