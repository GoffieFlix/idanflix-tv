package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.layout.widthIn
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.say

/** Title in the middle of an otherwise empty screen, with the brand in its corner. */
@Composable
private fun BoxScope.Centred(space: Int = 64, content: @Composable () -> Unit) {
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Column(
		Modifier.align(Alignment.Center),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(space.dp),
	) { content() }
}

@Composable
private fun Heading(text: String, size: Int = 88) {
	Label(text, size = size.sp, serif = true, weight = FontWeight.Medium, lines = 2, align = TextAlign.Center)
}

/** The pictures of a profile side by side; a plain tile when there is none. */
@Composable
fun Faces(pictures: List<String?>, width: Int, height: Int, radius: Int, modifier: Modifier = Modifier) {
	val shown = pictures.ifEmpty { listOf(null) }.take(3)
	Row(modifier.size(width.dp, height.dp).clip(RoundedCornerShape(radius.dp)), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
		shown.forEach { Art(it, Modifier.size(((width - 6 * (shown.size - 1)) / shown.size).dp, height.dp)) }
	}
}

/** A person's card, 320 wide, as on "who is watching" (mockup 26); [onEdit] puts a pencil beside the name. */
@Composable
private fun ProfileCard(
	name: String,
	sub: String?,
	pictures: List<String?>,
	memory: ScreenMemory,
	key: String,
	onClick: () -> Unit,
	onLongClick: (() -> Unit)? = null,
	description: String = listOfNotNull(name, sub).joinToString(", "),
	mark: String? = null,
	onEdit: (() -> Unit)? = null,
) {
	val palette = LocalPalette.current
	Column(
		Modifier.width(320.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Pressable(
			onClick, description, onLongClick = onLongClick, memory = memory, key = key, frame = false,
		) { focused ->
			Box(Modifier.size(320.dp).focusFrame(focused, palette.t1, 20.dp)) {
				if (mark == null) Faces(pictures, 320, 320, 20)
				else Box(
					Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(palette.s2),
					contentAlignment = Alignment.Center,
				) { Glyph(mark, palette.t1, size = 96.dp) }
			}
		}
		Spacer(Modifier.height(4.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
			Label(name, Modifier.weight(1f, fill = false), size = 36.sp, weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Center)
			onEdit?.let { EditPencil(name, memory, "edit/${key.substringAfter('/')}", it) }
		}
		sub?.let { Label(it, size = 26.sp, color = palette.t2, lines = 2, align = TextAlign.Center) }
	}
}

@Composable
fun BoxScope.WhoScreen(
	profiles: List<ProfileEntry>,
	memory: ScreenMemory,
	onPick: (String) -> Unit,
	onAdd: () -> Unit,
	onEdit: (String) -> Unit,
) {
	val start = profiles.firstOrNull { it.current } ?: profiles.firstOrNull()
	LaunchedEffect(profiles.map { it.id }, memory.focused) {
		if (!memory.inWindow) memory.settle(
			profiles.flatMap { listOf("who/${it.id}", "edit/${it.id}") } + "who/add", "who/${start?.id ?: "add"}",
		)
	}
	Centred {
		Heading(say("מי צופה?", "Who's watching?"))
		LazyRow(
			state = memory.list("who"),
			contentPadding = PaddingValues(horizontal = 96.dp, vertical = 16.dp),
			horizontalArrangement = Arrangement.spacedBy(64.dp),
			modifier = Modifier.rowFocus(),
		) {
			items(profiles, key = { it.id }) { profile ->
				ProfileCard(
					profile.name, if (profile.shared) say("ביחד", "Together") else null, profile.pictures, memory, "who/${profile.id}",
					onClick = { onPick(profile.id) }, onLongClick = { onEdit(profile.id) },
					onEdit = { onEdit(profile.id) },
				)
			}
			item(key = "add") {
				ProfileCard(
					say("הוספה", "Add"), say("אדם, או פרופיל משותף", "A person or a shared profile"),
					emptyList(), memory, "who/add", onClick = onAdd, mark = Glyphs.PLUS,
				)
			}
		}
	}
}

/** A short list of choices in a window: long press on a profile, or "add". */
@Composable
fun BoxScope.ChoiceDialog(
	title: String,
	choices: List<Pair<String, () -> Unit>>,
	memory: ScreenMemory,
	onDismiss: () -> Unit,
	text: String? = null,
	details: List<String?> = emptyList(),
) {
	LaunchedEffect(Unit) { memory.focus("dialog/0") }
	Dialog(title, onDismiss, text = text) {
		Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
			choices.forEachIndexed { i, (words, press) ->
				OptionRow(words, press, detail = details.getOrNull(i), memory = memory, key = "dialog/$i")
			}
		}
	}
}

/** Who takes part in a new shared profile (mockup 31). */
@Composable
fun BoxScope.TogetherScreen(
	members: List<ProfileEntry>,
	chosen: Set<String>,
	busy: Boolean,
	message: String?,
	memory: ScreenMemory,
	onToggle: (String) -> Unit,
	onCreate: (String) -> Unit,
) {
	val names = members.filter { it.id in chosen }.map { it.name }
	val name = Words.together(names)
	LaunchedEffect(memory.focused) {
		memory.settle(members.map { "pick/${it.id}" } + "pick/create", "pick/${members.firstOrNull()?.id}")
	}
	Centred(space = 40) {
		Heading(say("מי צופים ביחד?", "Who's watching together?"))
		Label(
			say("בוחרים שניים או יותר. מעכשיו יהיה לכם פרופיל משותף.", "Pick two or more. From now on you'll have a shared profile."),
			color = LocalPalette.current.t2, align = TextAlign.Center,
		)
		LazyRow(
			state = memory.list("pick"),
			contentPadding = PaddingValues(horizontal = 96.dp, vertical = 16.dp),
			horizontalArrangement = Arrangement.spacedBy(48.dp),
			modifier = Modifier.rowFocus(),
		) {
			items(members, key = { it.id }) { member ->
				val on = member.id in chosen
				val palette = LocalPalette.current
				Pressable(
					{ onToggle(member.id) }, if (on) say("${member.name}, נבחר", "${member.name}, selected") else member.name,
					memory = memory, key = "pick/${member.id}", frame = false,
				) { focused ->
					Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
						Box(Modifier.size(260.dp).focusFrame(focused, palette.t1, 20.dp)) {
							Faces(member.pictures, 260, 260, 20)
							if (on) Box(
								Modifier.align(Alignment.BottomEnd).padding(12.dp).size(64.dp).clip(CircleShape).background(palette.accent),
								contentAlignment = Alignment.Center,
							) { Glyph(Glyphs.CHECK, palette.onLight, size = 40.dp) }
						}
						Label(member.name, size = 36.sp, weight = FontWeight.SemiBold, lines = 2, align = TextAlign.Center)
					}
				}
			}
		}
		if (chosen.size >= 2) ActionButton(
			if (busy) say("יוצרים", "Creating")
			else say("ליצור את \"${names.joinToString(" & ")}\"", "Create \"${names.joinToString(" & ")}\""),
			{ if (!busy) onCreate(name) }, memory = memory, key = "pick/create",
		)
		message?.let { Label(it, size = 30.sp, align = TextAlign.Center) }
	}
}

/** Four digits, typed with the remote. */
@Composable
fun BoxScope.PinScreen(
	name: String,
	typed: String,
	message: String?,
	memory: ScreenMemory,
	hint: String = say("הקוד שלכם", "Your PIN"),
	onTyped: (String) -> Unit,
) {
	val palette = LocalPalette.current
	LaunchedEffect(memory.focused) {
		memory.settle((0..9).map { "pin/$it" } + "pin/del", "pin/1")
	}
	Centred(space = 32) {
		Heading(name, 72)
		Label(message ?: hint, color = palette.t2, align = TextAlign.Center)
		// numbers read and are laid out left to right
		CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
			Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
				repeat(PIN_LENGTH) { i ->
					Box(Modifier.size(28.dp).clip(CircleShape).background(if (i < typed.length) palette.t1 else palette.s2))
				}
			}
			Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
				listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("0", "del")).forEach { row ->
					Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						row.forEach { digit ->
							val delete = digit == "del"
							Pressable(
								{
									if (delete) onTyped(typed.dropLast(1))
									else if (typed.length < PIN_LENGTH) onTyped(typed + digit)
								},
								if (delete) say("מחק", "Delete") else digit, memory = memory, key = "pin/$digit", frame = false,
							) { focused ->
								Box(
									Modifier.width(if (delete) 252.dp else 120.dp).height(96.dp).clip(RoundedCornerShape(12.dp))
										.background(if (focused) palette.t1 else palette.s2),
									contentAlignment = Alignment.Center,
								) {
									Label(
										if (delete) say("מחק", "Delete") else digit,
										size = 40.sp, weight = FontWeight.SemiBold, lines = 1,
										color = if (focused) palette.onLight else palette.t1, align = TextAlign.Center,
									)
								}
							}
						}
					}
				}
			}
		}
	}
}

const val PIN_LENGTH = 4

class PictureTheme(val name: String, val pictures: List<Picture>)

/** [id] is "theme/file", as the server names it. */
class Picture(val id: String, val url: String?)

private val ThemeNames
	get() = mapOf(
		"animals" to say("חיות", "Animals"),
		"cars" to say("מכוניות", "Cars"),
		"fun" to say("ספורט, מוזיקה ומשחקים", "Sports, music and games"),
		"magic" to say("עולם קסום", "Magic world"),
		"plants" to say("פרחים וצמחים", "Flowers and plants"),
		"space" to say("חלל", "Space"),
		"sweets" to say("מתוקים ונשנושים", "Sweets and snacks"),
	)

/** Rows of pictures by theme, a large one on the side (mockup 58). */
@Composable
fun BoxScope.PictureScreen(
	name: String,
	themes: List<PictureTheme>?,
	memory: ScreenMemory,
	onPick: (Picture) -> Unit,
) {
	val palette = LocalPalette.current
	var shown by remember { mutableStateOf<Picture?>(null) }
	val all = themes.orEmpty().flatMap { it.pictures }
	LaunchedEffect(all.size, memory.focused) {
		memory.settle(all.map { "face/${it.id}" }, all.firstOrNull()?.let { "face/${it.id}" })
	}
	val preview = all.firstOrNull { "face/${it.id}" == memory.focused } ?: shown
	shown = preview
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Label(
		say("בחירת תמונה לפרופיל", "Choose a profile picture"), Modifier.align(Alignment.TopCenter).padding(top = 58.dp),
		size = 34.sp, weight = FontWeight.SemiBold, lines = 1,
	)
	Column(
		Modifier.align(Alignment.TopEnd).padding(end = 96.dp, top = 172.dp).width(400.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(16.dp),
	) {
		Faces(listOf(preview?.url), 400, 400, 24)
		Label(name, size = 52.sp, serif = true, weight = FontWeight.Medium, lines = 2, align = TextAlign.Center)
		Spacer(Modifier.height(40.dp))
		Label(say("OK לבחור", "OK to choose"), size = 26.sp, color = palette.t2, lines = 1, align = TextAlign.Center)
		Label(
			say("Back לחזור בלי לשנות", "Back to return without changes"),
			size = 26.sp, color = palette.t2, lines = 1, align = TextAlign.Center,
		)
	}
	LazyColumn(
		state = memory.list("faces"),
		modifier = Modifier.padding(top = 148.dp).width(1300.dp).fillMaxSize(),
		contentPadding = PaddingValues(bottom = 200.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp),
	) {
		items(themes.orEmpty(), key = { it.name }) { theme ->
			Column {
				Label(
					ThemeNames[theme.name] ?: theme.name, Modifier.padding(horizontal = 96.dp),
					size = 30.sp, weight = FontWeight.SemiBold, lines = 1,
				)
				LazyRow(
					state = memory.list("faces/${theme.name}"),
					contentPadding = PaddingValues(horizontal = 96.dp, vertical = 14.dp),
					horizontalArrangement = Arrangement.spacedBy(24.dp),
					modifier = Modifier.fillMaxWidth().rowFocus(),
				) {
					items(theme.pictures, key = { it.id }) { picture ->
						Pressable(
							{ onPick(picture) },
							say(
								"תמונה ${theme.pictures.indexOf(picture) + 1}, ${ThemeNames[theme.name] ?: theme.name}",
								"Picture ${theme.pictures.indexOf(picture) + 1}, ${ThemeNames[theme.name] ?: theme.name}",
							),
							memory = memory, key = "face/${picture.id}", radius = 16.dp,
						) { Faces(listOf(picture.url), 160, 160, 16) }
					}
				}
			}
		}
	}
	if (themes == null) Shapes(top = 300)
}

/** A QR code of [text], dark on light. */
@Composable
fun Qr(text: String, modifier: Modifier = Modifier) {
	val matrix = remember(text) {
		QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
	}
	Box(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFFF3F2EE)).padding(32.dp)) {
		Canvas(Modifier.fillMaxSize()) {
			val cell = size.width / matrix.width
			for (x in 0 until matrix.width) for (y in 0 until matrix.height) {
				if (matrix[x, y]) drawRect(Color(0xFF16171A), Offset(x * cell, y * cell), Size(cell + .5f, cell + .5f))
			}
		}
	}
}

/** The very first screen on a new TV: the address is pasted on the phone that opens [qr]. */
@Composable
fun BoxScope.PairScreen(qr: String, message: String?, memory: ScreenMemory, onType: () -> Unit) {
	val palette = LocalPalette.current
	LaunchedEffect(Unit) { memory.focus("pair/type") }
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Row(
		Modifier.align(Alignment.Center),
		horizontalArrangement = Arrangement.spacedBy(140.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(Modifier.width(820.dp)) {
			Heading(say("מחברים את הטלוויזיה", "Connect the TV"), 88)
			Spacer(Modifier.height(24.dp))
			Label(
				say(
					"סורקים את הקוד עם הטלפון, ומדביקים שם את הכתובת מההזמנה שקיבלתם",
					"Scan the code with your phone, and paste the address from your invitation there",
				),
				size = 36.sp,
			)
			Spacer(Modifier.height(20.dp))
			Label(
				say("הטלפון והטלוויזיה צריכים להיות באותה רשת WiFi", "The phone and the TV need to be on the same WiFi"),
				size = 30.sp, color = palette.t2,
			)
			message?.let {
				Spacer(Modifier.height(28.dp))
				Label(it, size = 34.sp, weight = FontWeight.SemiBold)
			}
			Spacer(Modifier.height(44.dp))
			ActionButton(
				say("להקליד את הכתובת כאן", "Type the address here"), onType, memory = memory, key = "pair/type",
			)
		}
		Qr(qr, Modifier.size(420.dp))
	}
}

/** First sign-in by code (mockup 30). [qr] is the address the phone opens. */
@Composable
fun BoxScope.SignInScreen(
	code: String?,
	minutesLeft: Int,
	qr: String,
	memory: ScreenMemory,
	/** The server gives no codes (Quick Connect is off): only the name and password are left. */
	codeOff: Boolean = false,
	onPassword: () -> Unit,
) {
	val palette = LocalPalette.current
	LaunchedEffect(Unit) { memory.focus("signin/password") }
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Row(
		Modifier.align(Alignment.Center),
		horizontalArrangement = Arrangement.spacedBy(140.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column {
			Heading(say("מתחברים פעם אחת", "Sign in once"), 96)
			Spacer(Modifier.height(16.dp))
			Label(
				say("סורקים עם הטלפון, או מקלידים שם את הקוד", "Scan with your phone, or type the code there"),
				size = 34.sp, color = palette.t2,
			)
			Label(
				say("יתווסף מי שמחובר עכשיו ל-Jellyfin בטלפון", "This adds whoever is signed in to Jellyfin on the phone"),
				size = 30.sp, color = palette.t2,
			)
			Spacer(Modifier.height(48.dp))
			CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
				Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
					(code ?: "      ").forEach { digit ->
						Box(
							Modifier.size(120.dp, 156.dp).clip(RoundedCornerShape(14.dp)).background(palette.s2),
							contentAlignment = Alignment.Center,
						) {
							Label(digit.toString(), size = 112.sp, serif = true, weight = FontWeight.Medium, lines = 1, align = TextAlign.Center)
						}
					}
				}
			}
			Spacer(Modifier.height(40.dp))
			Label(
				when {
					codeOff -> say(
						"אי אפשר להתחבר עם קוד כרגע. מתחברים עם שם וסיסמה",
						"Signing in with a code isn't available. Use your name and password",
					)
					code == null -> say("מכינים קוד", "Getting a code")
					minutesLeft <= 1 -> say("הקוד מתחלף בעוד דקה", "The code changes in 1 minute")
					else -> say("הקוד מתחלף בעוד $minutesLeft דקות", "The code changes in $minutesLeft minutes")
				},
				color = palette.t2, lines = 1,
			)
			Spacer(Modifier.height(32.dp))
			ActionButton(
				say("להתחבר עם שם וסיסמה", "Sign in with name and password"),
				onPassword, memory = memory, key = "signin/password",
			)
		}
		Qr(qr, Modifier.size(420.dp))
	}
}

/** A line to type into; the TV's own keyboard opens on it. */
@Composable
fun Field(
	label: String,
	value: String,
	memory: ScreenMemory,
	key: String,
	onValue: (String) -> Unit,
	type: KeyboardType = KeyboardType.Text,
	/** The last line of its form: the keyboard's own button sends it. */
	onDone: (() -> Unit)? = null,
) {
	val palette = LocalPalette.current
	val focus = LocalFocusManager.current
	val keyboard = LocalSoftwareKeyboardController.current
	val secret = type == KeyboardType.Password
	// a name may be in Hebrew; an address and a password never turn around
	val direction = if (type == KeyboardType.Text) TextDirection.Content else TextDirection.Ltr
	Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Label(label, size = 28.sp, color = palette.t2, lines = 1)
		var focused by remember { mutableStateOf(false) }
		BasicTextField(
			value = value,
			onValueChange = onValue,
			singleLine = true,
			textStyle = TextStyle(
				color = palette.t1, fontSize = 34.sp * LocalTextScale.current, fontFamily = Assistant, textDirection = direction,
				textAlign = lineStart(),
			),
			cursorBrush = SolidColor(palette.t1),
			visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
			keyboardOptions = KeyboardOptions(
				autoCorrectEnabled = false,
				keyboardType = type,
				imeAction = if (onDone == null) ImeAction.Next else ImeAction.Go,
			),
			keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }, onGo = { onDone?.invoke() }),
			modifier = Modifier
				.remembered(memory, key)
				// a text line keeps the arrows for its cursor; on a remote they are the only way out of it
				.onPreviewKeyEvent {
					when (it.key) {
						Key.DirectionUp, Key.DirectionDown -> {
							if (it.type == KeyEventType.KeyDown) {
								focus.moveFocus(if (it.key == Key.DirectionUp) FocusDirection.Up else FocusDirection.Down)
							}
							true
						}

						Key.DirectionCenter -> {
							if (it.type == KeyEventType.KeyUp) keyboard?.show()
							true
						}

						else -> false
					}
				}
				.onFocusChanged { focused = it.isFocused }
				.semantics { contentDescription = label }
				.focusFrame(focused, palette.t1, 12.dp),
			decorationBox = { inner ->
				Box(
					Modifier.widthIn(max = 900.dp).fillMaxWidth().height(88.dp).clip(RoundedCornerShape(12.dp)).background(palette.s2)
						.padding(horizontal = 28.dp),
					contentAlignment = Alignment.CenterStart,
				) { inner() }
			},
		)
	}
}

/** Name and password, or the server's address on a test build: a title, some fields, one button. */
@Composable
fun BoxScope.FormScreen(
	title: String,
	message: String?,
	button: String,
	memory: ScreenMemory,
	onSubmit: () -> Unit,
	fields: @Composable () -> Unit,
) {
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	// at the top: the TV's keyboard covers the lower half
	Column(
		Modifier.align(Alignment.TopCenter).padding(top = 40.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(24.dp),
	) {
		Heading(title, 64)
		fields()
		ActionButton(button, onSubmit, memory = memory, key = "form/submit")
		message?.let { Label(it, size = 30.sp, align = TextAlign.Center) }
	}
}

/** The server cannot be reached and nothing was kept (mockup 35). Never an error code. */
@Composable
fun BoxScope.DownScreen(
	noInternet: Boolean,
	memory: ScreenMemory,
	/** Test builds: the server moved, or the address was wrong. */
	onAddress: (() -> Unit)? = null,
	/** The server's certificate is "not valid yet": the TV's date is behind. */
	wrongClock: Boolean = false,
	onRetry: () -> Unit,
) {
	val palette = LocalPalette.current
	LaunchedEffect(Unit) { memory.focus("down/retry") }
	Centred(space = 36) {
		val clock = wrongClock && !noInternet
		Heading(
			when {
				noInternet -> say("אין אינטרנט בטלוויזיה", "No internet on this TV")
				clock -> say("השעה בטלוויזיה לא נכונה", "The TV's clock is wrong")
				else -> say("IDANFLIX לא עובד כרגע", "IDANFLIX isn't working right now")
			}
		)
		Label(
			when {
				noInternet -> say("בדקו את החיבור לרשת", "Check the network connection")
				clock -> say("בדקו את התאריך והשעה בהגדרות הטלוויזיה", "Check the date and time in the TV settings")
				else -> say("פנו למנהל", "Contact the admin")
			},
			size = 40.sp, weight = FontWeight.SemiBold, align = TextAlign.Center,
		)
		Label(
			if (noInternet || clock) say("ננסה שוב לבד כל 20 שניות.", "We'll try again every 20 seconds.")
			else say("האינטרנט אצלכם תקין. ננסה שוב לבד כל 20 שניות.", "Your internet is fine. We'll try again every 20 seconds."),
			size = 30.sp, color = palette.t2, align = TextAlign.Center,
		)
		Spacer(Modifier.height(12.dp))
		ActionButton(say("לנסות שוב עכשיו", "Try again now"), onRetry, memory = memory, key = "down/retry")
		onAddress?.let { ActionButton(say("כתובת אחרת", "Different address"), it, memory = memory, key = "down/address") }
	}
}

/** Text on an empty screen, for the moments between two steps. */
@Composable
fun BoxScope.WaitScreen(text: String = "", working: Boolean = true) {
	Column(
		Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(32.dp),
	) {
		if (working) Waiting(size = 110)
		if (text.isNotEmpty()) Label(text, color = LocalPalette.current.t2, align = TextAlign.Center)
	}
}

/** A line at the bottom of a screen. */
@Composable
fun BoxScope.Note(text: String) {
	Label(
		text, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp), size = 30.sp, align = TextAlign.Center,
	)
}

/** Back in a later step of the first start returns to the earlier one. */
@Composable
fun BackTo(step: (() -> Unit)?) {
	BackHandler(enabled = step != null) { step?.invoke() }
}
