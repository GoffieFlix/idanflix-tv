@file:androidx.annotation.OptIn(UnstableApi::class)

package org.jellyfin.androidtv.idanflix.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.Assistant
import org.jellyfin.androidtv.idanflix.ui.Frank
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.exo
import org.jellyfin.androidtv.ui.playback.loadsInPlace
import androidx.core.net.toUri
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.jellyfin.androidtv.ui.playback.setSubtitleIndex
import org.jellyfin.androidtv.idanflix.data.SeriesTracks
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import java.util.Locale

private const val CONTROLS_HEIGHT = 46
private const val SAID_LONGEST = 500
private const val RELOAD_MILLIS = 150L
private val SPEEDS get() = listOf(1f to say("רגילה", "Normal"), .75f to "0.75", 1.25f to "1.25", 1.5f to "1.5", 2f to "2")
private val PICTURES
	get() = listOf(
		ZoomMode.FIT to say("כל התמונה", "Whole picture"),
		ZoomMode.AUTO_CROP to say("למלא את המסך, הקצוות נחתכים", "Fill the screen, edges are cut off"),
		ZoomMode.STRETCH to say("למתוח למסך מלא", "Stretch to full screen"),
	)

/** The font files alone open at their thinnest weight, which the outline swallows on a bright picture. */
internal fun subtitleFace(context: Context, font: Int): Typeface = when (font) {
	0 -> createFontFamilyResolver(context).resolve(Assistant, FontWeight.SemiBold).value as Typeface
	1 -> createFontFamilyResolver(context).resolve(Frank, FontWeight.Medium).value as Typeface
	else -> Typeface.DEFAULT
}

/** What the layer around the film does for [UpstreamFilm]. */
interface Around {
	fun subtitleView(): SubtitleView?
	fun send(reason: String?, subtitle: Boolean, said: Map<String, String>, position: Long)
	fun switchTo(next: Boolean)
	fun shiftSaved(millis: Long)
	fun autoOff()
}

/** [Film] over upstream's player: it stays the one that loads, plays and reports the progress. */
@Suppress("TooManyFunctions")
class UpstreamFilm(
	private val controller: PlaybackController,
	private val preferences: UserPreferences,
	private val store: PlayerStore,
	private val user: () -> String,
	private val around: Around,
) : Film {
	private val item get() = controller.currentlyPlayingItem?.id?.toString().orEmpty()
	private val streams get() = controller.currentMediaSource?.mediaStreams.orEmpty()

	override val position get() = controller.currentPosition
	override val duration get() = controller.duration
	override val playing get() = controller.isPlaying
	override val going get() = controller.isPlaying || controller.isStuck

	/** Played as the file is, with a text track chosen and running after it was read again. */
	override val onClock: Boolean
		get() = !controller.isTranscoding && controller.isPlaying &&
			controller.exo?.currentTracks?.isTypeSelected(C.TRACK_TYPE_TEXT) == true

	private fun current(): MediaStream? =
		streams.firstOrNull { it.type == MediaStreamType.SUBTITLE && it.index == controller.subtitleStreamIndex }

	override val subtitles: Subtitles
		get() {
			val stream = current() ?: return Subtitles.NONE
			return when {
				stream.deliveryMethod == SubtitleDeliveryMethod.ENCODE -> Subtitles.BURNED
				stream.isTextSubtitleStream -> Subtitles.TEXT
				else -> Subtitles.IMAGE
			}
		}

	override var shift: Long
		get() = SubtitleShift.millis
		set(value) {
			SubtitleShift.millis = value
		}

	override val look get() = store.look(user())

	/** A new film or episode: its own delay, and the person's look. */
	fun started(lifted: Boolean) {
		SubtitleShift.millis = store.shift(user(), item)
		apply(look, lifted)
	}

	override fun pause() {
		// a new stream on its way starts by itself: only a film that has one can wait
		if (controller.isPlaying || controller.loadsInPlace) controller.pause()
	}

	override fun resume() {
		if (controller.isPaused) controller.playPause()
	}

	override fun seek(to: Long) = controller.newSeek(to)

	/** The text track off and on again: the renderer reads the lines afresh at the film's clock. */
	override fun reloadSubtitles() {
		val exo = controller.exo ?: return
		val off = { disabled: Boolean ->
			exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
				.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, disabled).build()
		}
		off(true)
		// both in the same instant would cancel out before the player looks at them
		val on = Runnable { off(false) }
		if (around.subtitleView()?.postDelayed(on, RELOAD_MILLIS) != true) on.run()
	}

	override fun savedShift(millis: Long) {
		store.keepShift(user(), item, millis)
		around.shiftSaved(millis)
	}

	override fun look(look: Look, save: Boolean) {
		if (save) store.keep(user(), look)
		apply(look, false)
	}

	/** Spec 5: the lines rise above the controls while they are open. */
	fun apply(look: Look, lifted: Boolean) {
		val view = around.subtitleView() ?: return
		val context = view.context
		val face = subtitleFace(context, look.font)
		val ink = when (look.color) {
			1 -> Color.rgb(0xFF, 0xE1, 0x4D)
			2 -> Color.rgb(0xD5, 0xD6, 0xD8)
			else -> Color.WHITE
		}
		val back = when (look.background) {
			1 -> Color.argb(0x99, 0, 0, 0)
			2 -> Color.BLACK
			else -> Color.TRANSPARENT
		}
		val edge = if (look.background == 0) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE
		view.setApplyEmbeddedStyles(look == Look())
		view.setStyle(CaptionStyleCompat(ink, back, Color.TRANSPARENT, edge, Color.BLACK, face))
		view.setFixedTextSize(TypedValue.COMPLEX_UNIT_DIP, preferences[UserPreferences.subtitlesTextSize] * look.size / 100)
		val height = if (lifted) maxOf(look.height, CONTROLS_HEIGHT) else look.height
		view.setBottomPaddingFraction(height / 100f)
	}

	override fun subtitleChoices(): List<Choice> {
		val chosen = controller.subtitleStreamIndex
		val subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }.sortedBy { rank(it.language) }
		// two of the same language: the kind of file tells them apart, or else a number
		val plain = subtitles.filter { !it.isForced && !it.isHearingImpaired }.groupBy { language(it.language) }
		val all = subtitles.map { stream ->
			val detail = listOfNotNull(
				say("מאולצות", "Forced").takeIf { stream.isForced },
				say("לכבדי שמיעה", "Hard of hearing").takeIf { stream.isHearingImpaired },
			).ifEmpty {
				val same = plain[language(stream.language)].orEmpty()
				listOfNotNull(when {
					same.size < 2 -> null
					same.distinctBy { it.codec }.size == same.size -> stream.codec?.uppercase(Locale.ROOT)
					else -> "${same.indexOf(stream) + 1}"
				})
			}.joinToString(", ")
			Choice(stream.index.toString(), language(stream.language), detail.ifEmpty { null }, stream.index == chosen)
		}
		return all + Choice("-1", say("בלי כתוביות", "No subtitles"), chosen = current() == null)
	}

	override fun audioChoices(): List<Choice> = streams.filter { it.type == MediaStreamType.AUDIO }.map { stream ->
		Choice(
			stream.index.toString(), language(stream.language), channels(stream.channels),
			stream.index == controller.audioStreamIndex,
		)
	}

	/**
	 * Only what is below the file's own picture. ponytail: a cap on the bit rate, which is what Jellyfin takes; there
	 * is no adapting to the network, so none is promised.
	 */
	override fun qualityChoices(): List<Choice> {
		val height = streams.firstOrNull { it.type == MediaStreamType.VIDEO }?.height ?: 0
		val chosen = preferences[UserPreferences.maxBitrate]
		val lower = listOf(Triple("4", say("בינונית", "Medium"), 720), Triple("1.5", say("חוסכת אינטרנט", "Data saver"), 480))
			.filter { (_, _, rows) -> height > rows }
			.map { (rate, name, rows) -> Choice(rate, name, "${rows}p", chosen == rate) }
		val full = Choice(FULL, say("האיכות המלאה", "Full quality"), height.takeIf { it > 0 }?.let { "${it}p" }, lower.none { it.chosen })
		return listOf(full) + lower
	}

	/** For this film only. What cannot go faster (sound that is passed on as it is) says "רגילה" again. */
	override fun speedChoices(): List<Choice> {
		val now = controller.playbackSpeed
		return SPEEDS.map { (speed, name) -> Choice(speed.toString(), name, chosen = speed == now) }
	}

	override fun pictureChoices(): List<Choice> =
		PICTURES.map { (mode, name) -> Choice(mode.name, name, chosen = controller.zoomMode == mode) }

	private val series get() = controller.currentlyPlayingItem?.seriesId

	private fun stream(type: MediaStreamType, id: String) = streams.firstOrNull { it.type == type && it.index.toString() == id }

	override fun choose(kind: Film.Kind, id: String) {
		when (kind) {
			// kept first: some choices start the stream again, and that start asks what was chosen
			Film.Kind.SUBTITLE -> {
				SeriesTracks.keepSubtitle(series, stream(MediaStreamType.SUBTITLE, id))
				controller.setSubtitleIndex(id.toInt())
			}
			Film.Kind.AUDIO -> {
				SeriesTracks.keepAudio(series, stream(MediaStreamType.AUDIO, id))
				controller.switchAudioStream(id.toInt())
			}
			Film.Kind.SPEED -> controller.setPlaybackSpeed(id.toFloat())
			Film.Kind.PICTURE -> controller.setZoom(ZoomMode.valueOf(id))
			Film.Kind.QUALITY -> if (preferences[UserPreferences.maxBitrate] != id) {
				preferences[UserPreferences.maxBitrate] = id
				controller.refreshStream()
			}
		}
	}

	override fun subtitleShows() = controller.exo?.currentCues?.cues?.isNotEmpty() == true

	override fun stats(): List<Pair<String, String>> {
		val exo = controller.exo ?: return emptyList()
		val context = around.subtitleView()?.context
		val video = exo.videoFormat
		val audio = exo.audioFormat
		val method = when (controller.currentStreamInfo?.playMethod) {
			PlayMethod.DIRECT_PLAY -> "Direct Play"
			PlayMethod.DIRECT_STREAM -> "Direct Stream"
			PlayMethod.TRANSCODE -> say("המרה בשרת", "Server conversion") + why(controller.currentStreamInfo?.mediaUrl)
			null -> null
		}
		val source = streams.firstOrNull { it.type == MediaStreamType.AUDIO && it.index == controller.audioStreamIndex }
		return listOfNotNull(
			method?.let { say("אופן ניגון", "Playback method") to it },
			video?.bitrate?.takeIf { it > 0 }?.let { say("קצב עכשיו", "Current bitrate") to mbps(it.toLong()) },
			controller.currentMediaSource?.bitrate?.takeIf { it > 0 }?.let { say("קצב ממוצע", "Average bitrate") to mbps(it.toLong()) },
			video?.let {
				say("וידאו", "Video") to listOfNotNull(
					codec(it), "${it.height}p".takeIf { _ -> it.height > 0 },
					"%.3f".format(Locale.ROOT, it.frameRate).takeIf { _ -> it.frameRate > 0 },
				).joinToString(" ")
			},
			video?.let(::hdr)?.let { "HDR" to it },
			audio?.let {
				say("קול", "Audio") to listOfNotNull(
					listOfNotNull(codec(it), channels(it.channelCount.coerceAtLeast(0))).joinToString(" ").ifEmpty { null },
					source?.bitRate?.takeIf { rate -> rate > 0 && !controller.isTranscoding }?.let { rate -> "${rate / 1000} kbps" },
				).joinToString(", ")
			},
			say("נטען מראש", "Buffered") to "${exo.totalBufferedDuration / 1000} s",
			exo.videoDecoderCounters?.let { say("פריימים שנפלו", "Dropped frames") to it.droppedBufferCount.toString() },
			context?.let { say("מהירות מהשרת", "Speed from server") to mbps(DefaultBandwidthMeter.getSingletonInstance(it).bitrateEstimate) },
			current()?.let {
				say("כתוביות", "Subtitles") to listOfNotNull(
					it.codec?.uppercase(Locale.ROOT), "%+.1f s".format(Locale.ROOT, shift / 1000.0).takeIf { shift != 0L },
				).joinToString(", ")
			},
		).filter { it.second.isNotBlank() }
	}

	override fun report(reason: String?, subtitle: Boolean, at: Long) {
		val said = if (subtitle) emptyMap() else mapOf(
			"tv" to "${Build.MANUFACTURER} ${Build.MODEL}".take(128),
			"version" to BuildConfig.VERSION_NAME.take(40),
			"playback" to stats().joinToString("; ") { "${it.first}: ${it.second}" }.take(SAID_LONGEST),
		)
		around.send(reason, subtitle, said, at)
	}

	override fun playOther(next: Boolean) = around.switchTo(next)

	override fun autoOff() = around.autoOff()

	companion object {
		/** Upstream's own "no cap". */
		const val FULL = "100"

		private fun codec(format: Format) = when (val type = format.sampleMimeType?.substringAfter('/')) {
			null -> null
			"avc" -> "H.264"
			else -> type.removePrefix("vnd.").uppercase(Locale.ROOT)
		}

		/** What the TV was given, so a film converted to a plain picture is not called HDR. */
		private fun hdr(format: Format) = when {
			format.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
			format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
			format.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
			else -> null
		}

		/** Jellyfin writes in the stream's address why it converts. */
		private fun why(url: String?): String {
			val codes = url?.toUri()?.getQueryParameter("TranscodeReasons") ?: return ""
			val said = listOf(
				"Video" to say("הווידאו", "video"), "Audio" to say("הקול", "audio"), "Subtitle" to say("הכתוביות", "subtitles"),
				"Container" to say("סוג הקובץ", "file type"), "Bitrate" to say("הקצב", "bitrate"),
			).filter { (code, _) -> codes.contains(code, ignoreCase = true) }.joinToString(", ") { it.second }
			return if (said.isEmpty()) "" else say(", בגלל $said", ", because of $said")
		}

		private fun rank(language: String?) = when (language?.lowercase(Locale.ROOT)) {
			"heb", "he", "iw" -> 0
			"eng", "en" -> 1
			else -> 2
		}

		fun language(code: String?): String {
			if (code.isNullOrBlank() || code == "und") return say("שפה לא ידועה", "Unknown language")
			return Locale.forLanguageTag(code).getDisplayLanguage(Locale.forLanguageTag(if (Language.english) "en" else "he")).ifBlank { code }
		}

		private fun channels(count: Int?) = when (count) {
			null, 0 -> null
			1 -> say("מונו", "Mono")
			2 -> say("סטריאו", "Stereo")
			else -> "${count - 1}.1"
		}

		private fun mbps(bits: Long) = "%.1f Mbps".format(Locale.ROOT, bits / 1_000_000.0)
	}
}
