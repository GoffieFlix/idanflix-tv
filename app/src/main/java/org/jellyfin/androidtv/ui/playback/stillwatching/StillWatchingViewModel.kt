// Changed for IDANFLIX between 2026-12-25 and 2026-12-25. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv.ui.playback.stillwatching

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.parentImages
import org.jellyfin.androidtv.util.sdk.getDisplayName
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.UUID
import org.jellyfin.sdk.model.api.ImageType
import timber.log.Timber

class StillWatchingViewModel(
	private val context: Context,
	private val api: ApiClient,
	private val userPreferences: UserPreferences,
	private val interactionTrackerViewModel: InteractionTrackerViewModel,
) : ViewModel() {
	private val _item = MutableStateFlow<StillWatchingItemData?>(null)
	val item: StateFlow<StillWatchingItemData?> = _item
	private val _state = MutableStateFlow(StillWatchingState.INITIALIZED)
	val state: StateFlow<StillWatchingState> = _state

	fun setItemId(id: UUID?) = viewModelScope.launch {
		if (id == null) {
			_item.value = null
			_state.value = StillWatchingState.NO_DATA
		} else {
			// IDANFLIX: the server went away: the question stays, without the title. It crashed the app
			_item.value = try {
				loadItemData(id)
			} catch (error: ApiClientException) {
				Timber.w("Next episode not read: %s", error.javaClass.simpleName)
				null
			}
		}
	}

	fun stillWatching() {
		interactionTrackerViewModel.notifyStillWatching()
		_state.value = StillWatchingState.STILL_WATCHING
	}

	fun close() {
		_state.value = StillWatchingState.CLOSE
	}

	private suspend fun loadItemData(id: UUID) = withContext(Dispatchers.IO) {
		val item by api.userLibraryApi.getItem(itemId = id)

		val thumbnail = when (userPreferences[UserPreferences.nextUpBehavior]) {
			NextUpBehavior.EXTENDED -> item.itemImages[ImageType.PRIMARY]
			else -> null
		}
		val logo = item.itemImages[ImageType.LOGO] ?: item.parentImages[ImageType.LOGO]
		val title = item.getDisplayName(context)

		StillWatchingItemData(
			item,
			item.id,
			title,
			thumbnail,
			logo
		)
	}
}

