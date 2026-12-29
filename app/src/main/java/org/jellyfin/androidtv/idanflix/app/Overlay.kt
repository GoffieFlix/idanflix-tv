package org.jellyfin.androidtv.idanflix.app

import android.content.Context
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory

/**
 * A window of our own over whatever is on the screen, the player too, so the remote belongs to it and upstream's
 * keys stay as they are. Back runs [onBack] and nothing else. With [takesKeys] false it only shows.
 */
class Overlay(
	context: Context,
	comfort: Comfort,
	private val takesKeys: Boolean = true,
	onBack: () -> Unit = {},
	/** Any key closes it: the dark screen. */
	private val anyKey: Boolean = false,
	/** A notice in a corner: the film stays visible. */
	clear: Boolean = false,
	content: @Composable BoxScope.(ScreenMemory) -> Unit,
) {
	private val dialog = ComponentDialog(context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)

	init {
		val memory = ScreenMemory()
		dialog.onBackPressedDispatcher.addCallback { onBack() }
		dialog.setContentView(ComposeView(dialog.context).apply {
			setContent { Frame(comfort, token = { null }, clear = clear) { content(memory) } }
		}, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
		if (!takesKeys) dialog.window?.addFlags(
			WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
		)
		if (anyKey) dialog.setOnKeyListener { _, _, event ->
			if (event.action == KeyEvent.ACTION_UP) close()
			true
		}
		dialog.show()
		// Home, or the TV going off: what it was about is over by the time the app comes back
		(context as? LifecycleOwner)?.lifecycle?.addObserver(LifecycleEventObserver { _, event ->
			if (event == Lifecycle.Event.ON_STOP) close()
		})
	}

	val showing get() = dialog.isShowing

	fun close(): Overlay? {
		if (dialog.isShowing) dialog.dismiss()
		return null
	}
}
