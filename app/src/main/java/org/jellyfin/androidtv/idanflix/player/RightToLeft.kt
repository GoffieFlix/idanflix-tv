@file:androidx.annotation.OptIn(UnstableApi::class)

package org.jellyfin.androidtv.idanflix.player

import android.text.SpannableStringBuilder
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.text.TextOutput

private const val RIGHT_TO_LEFT = "\u202B"
private const val END = "\u202C"

private fun Char.isRightToLeft() = Character.getDirectionality(this).let {
	it == Character.DIRECTIONALITY_RIGHT_TO_LEFT || it == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
}

/**
 * One in twenty Hebrew files keeps the full stop, comma, "!" or "?" of a line at its beginning, the way old players
 * needed it. Three dots stay: there they can be the going on of the line before.
 */
private val STOP_FIRST = Regex("^[\u200F\u202B]*([.,!?:;]{1,2})(?!\\.)[\u200F\u202B ]*(?=[\u05D0-\u05EA\"'])") // hebrew
private const val STOPS = ".,!?:;…"

/**
 * Every line with Hebrew in it, marked as right to left. In an app whose language is Hebrew, Media3 (BidiUtils, 1.11)
 * marks each such line as left to right, and its full stop, "!" or "?" then stands on the wrong side.
 */
fun rightToLeft(text: CharSequence): CharSequence {
	if (text.none { it.isRightToLeft() }) return text
	val marked = SpannableStringBuilder(text)
	var end = text.length
	while (end >= 0) {
		val start = text.lastIndexOf('\n', end - 1).let { if (end == 0) 0 else it + 1 }
		val stop = if (end > start && text[end - 1] == '\r') end - 1 else end
		val line = text.subSequence(start, stop)
		if (line.any { it.isRightToLeft() }) {
			marked.insert(stop, END)
			STOP_FIRST.find(line)?.takeIf { line.trimEnd().last() !in STOPS }?.let {
				marked.insert(stop, it.groupValues[1])
				marked.delete(start, start + it.value.length)
			}
			marked.insert(start, RIGHT_TO_LEFT)
		}
		end = start - 1
	}
	return marked
}

class RightToLeftOutput(private val inner: TextOutput) : TextOutput {
	private fun turned(cues: List<Cue>): List<Cue> =
		cues.map { cue -> cue.text?.let { cue.buildUpon().setText(rightToLeft(it)).build() } ?: cue }

	override fun onCues(cueGroup: CueGroup) = inner.onCues(CueGroup(turned(cueGroup.cues), cueGroup.presentationTimeUs))

	@Deprecated("Media3 still calls both")
	@Suppress("DEPRECATION")
	override fun onCues(cues: List<Cue>) = inner.onCues(turned(cues))
}
