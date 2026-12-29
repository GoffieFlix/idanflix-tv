package org.jellyfin.androidtv.idanflix.data

import okhttp3.Interceptor
import okhttp3.Response

/**
 * A page with many pictures can ask for more at once than our service gives one person. It answers "wait" (429), and
 * without another try that picture stays empty for as long as the page is open.
 */
class AskAgain(private val pause: Long = 1_500) : Interceptor {
	override fun intercept(chain: Interceptor.Chain): Response {
		var response = chain.proceed(chain.request())
		var tries = 0
		while (response.code == 429 && tries++ < TRIES && !chain.call().isCanceled()) {
			response.close()
			Thread.sleep(pause)
			response = chain.proceed(chain.request())
		}
		return response
	}

	private companion object {
		const val TRIES = 6
	}
}
