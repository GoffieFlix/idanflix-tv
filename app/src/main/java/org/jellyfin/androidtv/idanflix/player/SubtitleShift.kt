@file:androidx.annotation.OptIn(UnstableApi::class)

package org.jellyfin.androidtv.idanflix.player

import android.content.Context
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput

/** The person's subtitle delay for the film on screen; negative shows the lines earlier. */
object SubtitleShift {
	@Volatile
	var millis = 0L
}

/** A renderer that is told another time than the film's: its lines move by the delay, nothing else does. */
class ShiftedRenderer(inner: Renderer) : ForwardingRenderer(inner) {
	override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
		super.render(positionUs - SubtitleShift.millis * 1000, elapsedRealtimeUs)
}

/** ponytail: the libass overlay draws by the film's own clock and is not moved. */
class ShiftedRenderers(context: Context) : DefaultRenderersFactory(context) {
	override fun buildTextRenderers(
		context: Context,
		output: TextOutput,
		outputLooper: Looper,
		extensionRendererMode: Int,
		out: ArrayList<Renderer>,
	) {
		val found = ArrayList<Renderer>()
		super.buildTextRenderers(context, RightToLeftOutput(output), outputLooper, extensionRendererMode, found)
		found.forEach { out.add(ShiftedRenderer(it)) }
	}
}
