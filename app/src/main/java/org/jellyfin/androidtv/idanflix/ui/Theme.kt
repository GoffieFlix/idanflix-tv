@file:OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class)

package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.Words

/** Colours of the mockups (base.css). [t2] and [t3] brighten under high contrast. */
data class Palette(
	val bg: Color = Color(0xFF101113),
	val s1: Color = Color(0xFF1B1D20),
	val s2: Color = Color(0xFF292C31),
	val panel: Color = Color(0xFF202327),
	val t1: Color = Color(0xFFF3F2EE),
	val t2: Color = Color(0xFFC3C4C6),
	val t3: Color = Color(0xFF989BA0),
	val accent: Color = Color(0xFFA9C0FF),
	/** Something that is ready or went through. */
	val ready: Color = Color(0xFF8FD6A8),
	val onLight: Color = Color(0xFF16171A),
	val onLightSoft: Color = Color(0xFF44474C),
)

val LocalPalette = staticCompositionLocalOf { Palette() }

/** How much larger this person asked the text to be. */
val LocalTextScale = staticCompositionLocalOf { 1f }
val LocalComfort = staticCompositionLocalOf { Comfort() }

private fun family(resource: Int, vararg weights: Int) = FontFamily(
	weights.map {
		Font(resource, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
	}
)

val Assistant = family(R.font.assistant, 400, 500, 600, 700)
val Frank = family(R.font.frank_ruhl_libre, 400, 500, 700)

/** For lists that scroll by their own rules, so the focused item never makes them jump on their own. */
val NoAutoScroll = object : BringIntoViewSpec {
	override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

/** The direction of the app itself; a film's time bar always runs left to right. */
fun appDirection() = if (Language.english) LayoutDirection.Ltr else LayoutDirection.Rtl

/** The side where lines begin, and the other one. Not TextAlign.Start: that follows the words, not the screen. */
fun lineStart() = if (Language.english) TextAlign.Left else TextAlign.Right
fun lineEnd() = if (Language.english) TextAlign.Right else TextAlign.Left

/** The mockups are 1920 wide: inside the theme 1.dp and 1.sp are one pixel of them, on any TV. */
@Composable
fun IdanTheme(
	comfort: Comfort,
	/** Over a film, or over the wallpaper that stands still behind the pages: what is there stays visible. */
	clear: Boolean = false,
	content: @Composable BoxScope.() -> Unit,
) {
	// before anything inside reads it
	if (Language.english != comfort.english) Language.english = comfort.english
	val systemText = LocalConfiguration.current.fontScale
	val palette = if (comfort.highContrast) Palette(bg = Color.Black, t2 = Color(0xFFF3F2EE), t3 = Color(0xFFD5D6D8)) else Palette()
	// a television is driven by keys: without this mode nothing can take the focus before the first press
	val input = LocalInputModeManager.current
	SideEffect { input.requestInputMode(InputMode.Keyboard) }
	val base = LocalViewConfiguration.current
	val press = remember(base, comfort.longLongPress) {
		object : ViewConfiguration by base {
			override val longPressTimeoutMillis = if (comfort.longLongPress) 1200L else base.longPressTimeoutMillis
		}
	}
	val context = LocalContext.current
	val wall = remember(clear, comfort.wallpaper, comfort.highContrast) { if (clear) null else Wallpaper.of(context, comfort)?.asImageBitmap() }
	BoxWithConstraints(Modifier.fillMaxSize().background(if (clear) Color.Transparent else palette.bg).drawBehind {
		wall?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
	}) {
		val text = (comfort.textScale * systemText).coerceIn(1f, MAX_TEXT)
		CompositionLocalProvider(
			// the font scale stays 1 here: Android 14 barely grows sizes above 30 sp by itself, so [Label] scales them
			LocalDensity provides Density(constraints.maxWidth / DESIGN_WIDTH, 1f),
			LocalTextScale provides text,
			LocalLayoutDirection provides appDirection(),
			LocalViewConfiguration provides press,
			LocalPalette provides palette,
			LocalComfort provides comfort,
		) {
			Box(Modifier.fillMaxSize(), content = content)
		}
	}
}

private const val DESIGN_WIDTH = 1920f
private const val MAX_TEXT = 1.3f

/**
 * All text of our screens. The direction follows the words (an English name keeps its punctuation in place) while the
 * alignment follows the language of the app (spec 3.1). A line with Hebrew in it is a Hebrew line, also when it starts with
 * "OK" or with an English name.
 */
@Composable
fun Label(
	text: String,
	modifier: Modifier = Modifier,
	size: TextUnit = 28.sp,
	color: Color = LocalPalette.current.t1,
	weight: FontWeight = FontWeight.Normal,
	serif: Boolean = false,
	lines: Int = Int.MAX_VALUE,
	align: TextAlign = lineStart(),
	lineHeight: Float = if (serif) 1.12f else 1.35f,
	direction: TextDirection = TextDirection.Content,
) {
	val scaled = size * LocalTextScale.current
	BasicText(
		text = Words.plain(text),
		modifier = modifier,
		maxLines = lines,
		overflow = TextOverflow.Ellipsis,
		style = TextStyle(
			color = color,
			fontSize = scaled,
			fontWeight = weight,
			fontFamily = if (serif) Frank else Assistant,
			textAlign = align,
			textDirection = if (direction == TextDirection.Content && Words.isHebrewLine(text)) TextDirection.Rtl else direction,
			lineHeight = scaled * lineHeight,
			// the line box of the mockups: the line height holds for every line, split above and below
			lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
		),
	)
}
