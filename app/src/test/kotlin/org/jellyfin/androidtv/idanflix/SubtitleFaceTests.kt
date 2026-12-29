package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.idanflix.player.subtitleFace
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SubtitleFaceTests {
	private val context = RuntimeEnvironment.getApplication()

	/** How much of the picture the letters cover. */
	private fun ink(face: Typeface): Int {
		val picture = Bitmap.createBitmap(600, 120, Bitmap.Config.ARGB_8888)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 60f; color = Color.WHITE }
		Canvas(picture).drawText("אני מבקש ממך להניח לנו", 10f, 80f, paint)
		return (0 until 600).sumOf { x -> (0 until 120).count { y -> Color.alpha(picture.getPixel(x, y)) > 127 } }
	}

	@Test
	fun `subtitles are drawn in a full weight, not the thinnest one the font file opens with`() {
		for ((font, file) in listOf(0 to R.font.assistant, 1 to R.font.frank_ruhl_libre)) {
			val thin = ink(checkNotNull(ResourcesCompat.getFont(context, file)))
			val ours = ink(subtitleFace(context, font))
			assertTrue("font $font: $ours against $thin", thin > 0 && ours > thin * 1.2)
		}
	}
}
