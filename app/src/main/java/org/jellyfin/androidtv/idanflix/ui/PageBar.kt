package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The page owns the keys and draws its bar; only while pages move it is drawn once, outside the moving layers. */
class PageBar {
	var layer: GraphicsLayer? = null
	var scope: CoroutineScope? = null
	var user: Rect? = null
	private var owner by mutableStateOf<Any?>(null)
	private var shown: Any? = null
	var visible by mutableStateOf(false)
	/** Pages move: the bar stands still above them. Otherwise it lies in its page, under the menus and questions there. */
	var apart by mutableStateOf(false)
	val slide = Slide(null)
	private var aimed: String? = null
	private var travelling: Job? = null

	fun claim(owner: Any?) {
		this.owner = owner
		if (owner == null) visible = false
	}

	fun owns(owner: Any?) = owner != null && this.owner === owner
	fun hasBar(owner: Any?) = owner != null && shown === owner

	fun show(owner: Any?) {
		if (owns(owner)) { shown = owner; visible = true }
	}

	fun arrived(owner: Any?) {
		if (owns(owner)) visible = hasBar(owner)
	}

	fun release(owner: Any?) {
		if (shown === owner) shown = null
		if (owns(owner)) visible = false
	}

	fun aim(owner: Any?, to: String?, still: Boolean) {
		if (!owns(owner)) return
		if (to == aimed) return
		aimed = to
		if (scope == null) {
			slide.first(to)
			return
		}
		travelling?.cancel()
		travelling = scope?.launch { slide.go(to, still) }
	}

	fun capture(owner: Any?): Modifier = Modifier.drawWithContent {
		val into = layer
		if (!apart && (into == null || !owns(owner))) return@drawWithContent drawContent()
		if (into == null || !owns(owner)) return@drawWithContent
		into.record { this@drawWithContent.drawContent() }
		if (!apart) drawLayer(into)
	}
}

val LocalPageBar = compositionLocalOf<PageBar?> { null }
val LocalPageOwner = compositionLocalOf<Any?> { null }
val LocalUserBounds = compositionLocalOf<(Rect) -> Unit> { {} }
