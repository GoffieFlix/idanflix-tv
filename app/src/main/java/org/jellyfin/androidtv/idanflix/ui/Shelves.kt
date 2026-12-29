@file:OptIn(ExperimentalFoundationApi::class)

package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** A row below the header: its title and cards, the focus keys of its cards, and the room under it. */
class Shelf(val key: String, val space: Int, val keys: List<String>, val content: @Composable () -> Unit)

/**
 * The layout of the home and title pages: a header over a picture, rows under it, the top bar above all. The focused
 * row moves to the top of the screen (mockup 02) and what was above it fades away. Up and down go band by band, and
 * each band remembers its own item.
 */
@Composable
fun BoxScope.Shelves(
	memory: ScreenMemory,
	chrome: Chrome,
	selected: Tab?,
	shelves: List<Shelf>,
	tabs: Boolean = true,
	headerHeight: Int = 640,
	backdrop: (@Composable BoxScope.() -> Unit)? = null,
	header: (@Composable () -> Unit)? = null,
	headerKeys: List<List<String>> = emptyList(),
) {
	val first = if (header == null) 1 else 2
	val count = first + shelves.size
	val tops = remember { mutableStateMapOf<Int, Int>() }
	val still = LocalComfort.current.lessMotion
	val band = memory.band.coerceIn(0, count - 1)
	// rows after the first one take the whole screen
	val moved = band > first || (header == null && band > 1)

	val density = androidx.compose.ui.platform.LocalDensity.current
	val rowTop = with(density) { ROW_TOP.dp.toPx() }.roundToInt()
	LaunchedEffect(band, tops[band]) {
		// also for the top bar: fast steps up reach it before the move to the top is done
		val to = if (moved) ((tops[band] ?: return@LaunchedEffect) - rowTop).coerceAtLeast(0) else 0
		if (still) memory.scroll.scrollTo(to) else memory.scroll.animateScrollTo(to)
	}

	// the bands from the top: name and keys of each. A band without a key is skipped.
	val topKeys = (if (tabs) Tab.entries.map { "tab/${it.name}" } else emptyList()) + "user"
	val bands = buildList {
		add("top" to topKeys)
		headerKeys.forEachIndexed { i, keys -> add("header$i" to keys) }
		shelves.forEach { add(it.key to it.keys) }
	}

	// each band is entered where it was left, else at its first item (the top bar at the open tab)
	fun move(up: Boolean) {
		val now = memory.focused ?: return
		val from = bands.indexOfFirst { now in it.second }
		if (from < 0) return
		memory.inBand[bands[from].first] = now
		val step = if (up) -1 else 1
		var to = from + step
		while (to in bands.indices && bands[to].second.isEmpty()) to += step
		val (name, keys) = bands.getOrNull(to) ?: return
		val start = if (name == "top") "tab/${selected?.name}".takeIf { it in keys } ?: "user" else keys.first()
		memory.focus(memory.inBand[name]?.takeIf { it in keys && name != "top" } ?: start)
	}

	// Only the rows around the focus exist: a series of 35 seasons is hundreds of pictures, more than a TV can hold.
	// The rows above keep their height, so nothing moves; those below have none yet.
	val wanted = memory.wanted ?: memory.focused
	fun near(index: Int, shelf: Shelf) = index in band - ABOVE..maxOf(band, first) + BELOW || wanted in shelf.keys

	fun bandOf(index: Int) = Modifier.band(::move) { memory.band = index }

	if (backdrop != null) {
		val seen by animateFloatAsState(if (moved) 0f else 1f, if (still) snap() else tween(FADE), label = "backdrop")
		if (seen > 0f) Box(Modifier.fillMaxSize().alpha(seen)) {
			backdrop()
		}
	}

	CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
		Column(Modifier.fillMaxSize().verticalScroll(memory.scroll, enabled = false)) {
			val above by animateFloatAsState(if (moved) 0f else 1f, if (still) snap() else tween(FADE), label = "above")
			if (header != null) {
				Box(bandOf(1).fillMaxWidth().heightIn(min = headerHeight.dp).alpha(above)) { header() }
			} else {
				Spacer(Modifier.height(ROW_TOP.dp))
			}
			shelves.forEachIndexed { row, shelf ->
				val index = first + row
				// named: without it, a row appearing above the focused one rebuilt that one too, and the focus fell to the top bar
				key(shelf.key) {
					if (!near(index, shelf)) {
						Spacer(Modifier.height(with(density) { (memory.heights[shelf.key] ?: 0).toDp() }))
					} else {
						Column(
							Modifier
								.onPlaced {
									tops[index] = it.positionInParent().y.roundToInt()
									memory.heights[shelf.key] = it.size.height
								}
								.alpha(if (moved && index < band) 0f else 1f)
								.then(bandOf(index))
								.fillMaxWidth(),
						) {
							shelf.content()
							Spacer(Modifier.height(shelf.space.dp))
						}
					}
				}
			}
			// room for the last row to reach the top
			Spacer(Modifier.height(SCREEN.dp))
		}
	}

	TopBar(chrome, memory, selected, modifier = bandOf(0), tabs = tabs)
}

/**
 * The two gradients of the mockups: darker where the lines begin, under the text, and solid at the bottom. Made once as a
 * small picture and stretched: worked out for each pixel they cost the TCL 24 ms a frame, where 16 is all there is.
 */
@Composable
internal fun Shade() {
	val bg = LocalPalette.current.bg
	val comfort = LocalComfort.current
	val context = LocalContext.current
	val shade = remember(bg, comfort) { Wallpaper.shade(context, comfort, bg).asImageBitmap() }
	Box(Modifier.fillMaxSize().drawBehind { drawImage(shade, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) })
}

internal fun shadeOf(bg: Color, english: Boolean): ImageBitmap {
	val picture = ImageBitmap(SHADE_WIDTH, SHADE_HEIGHT)
	val canvas = Canvas(picture)
	val sides = if (english) arrayOf(0f to bg.copy(alpha = .9f), 0.34f to bg.copy(alpha = .6f), 0.62f to Color.Transparent)
	else arrayOf(0.38f to Color.Transparent, 0.66f to bg.copy(alpha = .6f), 1f to bg.copy(alpha = .9f))
	val across = Brush.horizontalGradient(*sides, endX = SHADE_WIDTH.toFloat())
	val down = Brush.verticalGradient(0.48f to Color.Transparent, 0.74f to bg.copy(alpha = .86f), 0.96f to bg, endY = SHADE_HEIGHT.toFloat())
	val all = Size(SHADE_WIDTH.toFloat(), SHADE_HEIGHT.toFloat())
	for (brush in listOf(across, down)) canvas.drawRect(all.toRect(), Paint().also { brush.applyTo(all, it, 1f) })
	return picture
}

private const val SHADE_WIDTH = 480
private const val SHADE_HEIGHT = 270
private const val ROW_TOP = 172
private const val SCREEN = 1080
private const val FADE = 220
private const val ABOVE = 2
private const val BELOW = 3
