// Changed for IDANFLIX between 2026-12-25 and 2026-12-25. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv.util

import android.content.Context
import org.jellyfin.androidtv.util.apiclient.Response
import org.jellyfin.sdk.model.api.BaseItemDto
import java.util.UUID

interface PlaybackHelper {
	fun getItemsToPlay(
		context: Context,
		mainItem: BaseItemDto,
		allowIntros: Boolean,
		shuffle: Boolean,
		outerResponse: Response<List<BaseItemDto>>,
	)

	fun retrieveAndPlay(itemId: UUID, shuffle: Boolean, context: Context)

	/** IDANFLIX: this version of the film; its place and "watched" are the film's own. */
	fun playVersion(itemId: UUID, version: String, context: Context)

	fun retrieveAndPlay(itemIds: List<UUID>, shuffle: Boolean, position: Long?, index: Int?, context: Context)

	fun playInstantMix(context: Context, item: BaseItemDto)
}
