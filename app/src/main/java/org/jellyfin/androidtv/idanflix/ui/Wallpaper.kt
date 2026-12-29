package org.jellyfin.androidtv.idanflix.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.min
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.say

/**
 * What lies behind every page: one canvas that stands still while the pages slide over it. Made for the app
 * by Gemini. A person chooses it in the settings; high contrast has none.
 */
object Wallpaper {
	private val pictures = listOf(
		R.drawable.wall_bronze, R.drawable.wall_smoke, R.drawable.wall_silk,
		R.drawable.wall_marble, R.drawable.wall_velvet, R.drawable.wall_deco,
	)

	/** By the number that is kept; the last one is none. */
	val names get() = listOf(
		say("ברונזה", "Bronze"), say("עשן וענבר", "Smoke and amber"), say("משי כחול", "Blue silk"),
		say("שיש וזהב", "Marble and gold"), say("קטיפה", "Velvet"), say("ארט דקו", "Art deco"), say("בלי רקע", "None"),
	)

	private var last: Pair<Int, Bitmap>? = null
	private var lastShade: Pair<Triple<Int?, Boolean, Color>, Bitmap>? = null

	private fun picture(comfort: Comfort) = pictures.getOrNull(comfort.wallpaper).takeUnless { comfort.highContrast }

	/** Only the last one is kept: it is 8 MB, and one is on the screen at a time. */
	@Synchronized
	fun of(context: Context, comfort: Comfort): Bitmap? {
		val id = picture(comfort) ?: return null
		last?.let { if (it.first == id) return it.second }
		// a picture that cannot be read leaves the plain colour
		val read = BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false }) ?: return null
		read.prepareToDraw()
		last = id to read
		return read
	}

	/** The shadow over a picture that fills the screen: the wallpaper itself, so the page under it has the same one. */
	@Synchronized
	fun shade(context: Context, comfort: Comfort, bg: Color): Bitmap {
		val key = Triple(picture(comfort), comfort.english, bg)
		lastShade?.let { if (it.first == key) return it.second }
		val shadow = shadeOf(bg, comfort.english).asAndroidBitmap()
		val made = of(context, comfort)?.let { wall ->
			Bitmap.createBitmap(SHADE_WIDTH, SHADE_HEIGHT, Bitmap.Config.ARGB_8888).also {
				val all = Rect(0, 0, it.width, it.height)
				val canvas = Canvas(it)
				canvas.drawBitmap(wall, null, all, Paint(Paint.FILTER_BITMAP_FLAG))
				canvas.drawBitmap(shadow, null, all, over(PorterDuff.Mode.DST_IN))
			}
		} ?: shadow
		lastShade = key to made
		return made
	}

	private const val SHADE_WIDTH = 960
	private const val SHADE_HEIGHT = 540
}

private fun over(mode: PorterDuff.Mode) = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(mode) }

/**
 * The wide picture of a title, already fading out under the words and at the bottom. Done once, when it is loaded: what
 * is behind it shows through without a shadow over the whole screen on every frame.
 */
class Veil(private val english: Boolean) : Transformation() {
	override val cacheKey = "veil/$english"

	override suspend fun transform(input: Bitmap, size: Size): Bitmap {
		// as ContentScale.Crop on the whole screen
		val width = min(input.width, input.height * 16 / 9)
		val height = width * 9 / 16
		val left = (input.width - width) / 2
		val top = (input.height - height) / 2
		val made = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
		val all = Rect(0, 0, width, height)
		val canvas = Canvas(made)
		canvas.drawBitmap(input, Rect(left, top, left + width, top + height), all, Paint(Paint.FILTER_BITMAP_FLAG))
		canvas.drawBitmap(shadeOf(Color.Black, english).asAndroidBitmap(), null, all, over(PorterDuff.Mode.DST_OUT))
		return made
	}
}

/** Loads a picture with its [Veil]; null in previews, which draw the shadow over it. */
val LocalVeiled = staticCompositionLocalOf<(@Composable (String?) -> Painter?)?> { null }

/** The wide picture behind a page. Nothing where it is missing: the wallpaper is there. */
@Composable
fun Backdrop(url: String?) {
	val veiled = LocalVeiled.current
	if (veiled == null) {
		Art(url, Modifier.fillMaxSize())
		Shade()
	} else veiled(url)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}
