// Changed for IDANFLIX between 2026-12-24 and 2026-12-26. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv.ui.startup

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.commit
import androidx.fragment.app.replace
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkManager
import androidx.work.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.data.eventhandling.SocketHandler
import org.jellyfin.androidtv.databinding.ActivityStartupBinding
import org.jellyfin.androidtv.idanflix.app.Opening
import org.jellyfin.androidtv.idanflix.app.StartFragment
import org.jellyfin.androidtv.idanflix.app.inAppLanguage
import org.jellyfin.androidtv.idanflix.app.openAfterTvWasOff
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.itemhandling.ItemLauncherHelper
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.androidtv.ui.startup.fragment.SplashFragment
import org.jellyfin.androidtv.util.applyTheme
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.android.ext.android.inject
import timber.log.Timber

class StartupActivity : FragmentActivity() {
	companion object {
		const val EXTRA_ITEM_ID = "ItemId"
		const val EXTRA_ITEM_IS_USER_VIEW = "ItemIsUserView"
		const val EXTRA_HIDE_SPLASH = "HideSplash"
	}

	private val api: ApiClient by inject()
	private val mediaManager: MediaManager by inject()
	private val sessionRepository: SessionRepository by inject()
	private val userRepository: UserRepository by inject()
	private val navigationRepository: NavigationRepository by inject()
	private val workManager: WorkManager by inject()
	private val socketListener: SocketHandler by inject()
	private val profiles: Profiles by inject() // IDANFLIX

	private lateinit var binding: ActivityStartupBinding

	private val networkPermissionsRequester = registerForActivityResult(
		ActivityResultContracts.RequestMultiplePermissions()
	) { grants ->
		val anyRejected = grants.any { !it.value }

		if (anyRejected) {
			// Permission denied, exit the app.
			Toast.makeText(this, R.string.no_network_permissions, Toast.LENGTH_LONG).show()
			finish()
		} else {
			onPermissionsGranted()
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		applyTheme()

		super.onCreate(savedInstanceState)

		binding = ActivityStartupBinding.inflate(layoutInflater)
		// IDANFLIX: our colour from the first frame, never Jellyfin's picture or the last film's
		window.setBackgroundDrawable(Opening.BACKDROP.toDrawable())
		binding.screensaver.isVisible = false
		setContentView(binding.root)

		// IDANFLIX: the opening video, but not before a film or a search from the TV's own home screen. Also when Android had
		// closed the app while the TV was off and now brings back its last screen
		val link = intent.hasExtra(EXTRA_ITEM_ID) || intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_SEARCH
		Opening.start(this, if (link) null else Opening.sound(profiles.comfort(profiles.lastViewer)))

		if (!intent.getBooleanExtra(EXTRA_HIDE_SPLASH, false)) showSplash()

		// Ensure basic permissions
		networkPermissionsRequester.launch(arrayOf(Manifest.permission.INTERNET, Manifest.permission.ACCESS_NETWORK_STATE))
	}

	// IDANFLIX: the TV came back on with the app on the screen
	override fun onRestart() {
		super.onRestart()
		openAfterTvWasOff()
	}

	override fun onResume() {
		super.onResume()

		applyTheme()
	}

	// IDANFLIX: keys do nothing during the opening video
	override fun dispatchKeyEvent(event: KeyEvent) = Opening.key(event) || super.dispatchKeyEvent(event)

	override fun onStop() {
		super.onStop()
		Opening.leave(this)
	}

	private fun onPermissionsGranted() = sessionRepository.state
		.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
		.filter { it == SessionRepositoryState.READY }
		.map { sessionRepository.currentSession.value }
		.distinctUntilChanged()
		// IDANFLIX: our first-start and "who is watching" screens decide what happens with the session
		.onEach {
			showStart()
		}.launchIn(lifecycleScope)

	private suspend fun openNextActivity() {
		val itemId = when {
			intent.action == Intent.ACTION_VIEW && intent.data != null -> intent.data.toString()
			else -> intent.getStringExtra(EXTRA_ITEM_ID)
		}?.toUUIDOrNull()
		val itemIsUserView = intent.getBooleanExtra(EXTRA_ITEM_IS_USER_VIEW, false)

		Timber.i("Determining next activity (action=${intent.action}, itemId=$itemId, itemIsUserView=$itemIsUserView)")

		// Update background worker
		with(ProcessLifecycleOwner.get().lifecycleScope) {
			launch {
				// Cancel all current workers
				workManager.cancelAllWork().await()

				// Recreate periodic workers
				LeanbackChannelWorker.enqueue(workManager)
			}

			// Update WebSockets
			launch { socketListener.updateSession() }
		}

		// Create destination
		val destination = when {
			// Search is requested
			intent.action == Intent.ACTION_SEARCH -> Destinations.search(
				query = intent.getStringExtra(SearchManager.QUERY)
			)
			// User view item is requested
			itemId != null && itemIsUserView -> runCatching {
				val item = withContext(Dispatchers.IO) {
					api.userLibraryApi.getItem(itemId = itemId).content
				}
				ItemLauncherHelper.getUserViewDestination(item)
			}.onFailure { throwable ->
				Timber.w(throwable, "Failed to retrieve item $itemId from server.")
			}.getOrNull()
			// Other item is requested
			itemId != null -> Destinations.itemDetails(itemId)
			// No destination requested, use default
			else -> null
		}

		navigationRepository.reset(destination, true)

		val intent = Intent(this, MainActivity::class.java)
		// Clear navigation history
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_TASK_ON_HOME)
		Timber.i("Opening next activity $intent")
		startActivity(intent)
		finishAfterTransition()
	}

	// IDANFLIX
	private fun showStart() {
		if (supportFragmentManager.findFragmentById(R.id.content_view) is StartFragment) return

		supportFragmentManager.commit {
			replace<StartFragment>(R.id.content_view)
		}
	}

	/** IDANFLIX: the person is chosen and signed in. */
	fun idanflixContinue() {
		lifecycleScope.launch {
			userRepository.currentUser.first { it != null }
			openNextActivity()
		}
	}

	override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.inAppLanguage()) // IDANFLIX

	// Fragment switching
	private fun showSplash() {
		// Prevent progress bar flashing
		if (supportFragmentManager.findFragmentById(R.id.content_view) is SplashFragment) return

		supportFragmentManager.commit {
			replace<SplashFragment>(R.id.content_view)
		}
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
	}
}
