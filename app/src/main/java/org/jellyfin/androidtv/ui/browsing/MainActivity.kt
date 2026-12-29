// Changed for IDANFLIX between 2026-12-24 and 2026-12-27. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv.ui.browsing

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import org.jellyfin.androidtv.idanflix.player.PlayerKeys
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.app.Curtain
import org.jellyfin.androidtv.idanflix.app.Opening
import org.jellyfin.androidtv.idanflix.app.PageMotion
import org.jellyfin.androidtv.idanflix.app.askWhoIsWatching
import org.jellyfin.androidtv.idanflix.app.inAppLanguage
import org.jellyfin.androidtv.idanflix.app.openAfterTvWasOff
import org.jellyfin.androidtv.idanflix.app.rememberUse
import org.jellyfin.androidtv.idanflix.app.watchOver
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.background.AppBackground
import org.jellyfin.androidtv.ui.base.JellyfinTheme
import org.jellyfin.androidtv.ui.base.ProvideLocalInteractionTracker
import org.jellyfin.androidtv.ui.composable.compat.AppNavigationHost
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.screensaver.InAppScreensaver
import org.jellyfin.androidtv.ui.settings.compat.MainActivitySettings
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.androidtv.util.applyTheme
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber

class MainActivity : FragmentActivity() {
	private val navigationRepository by inject<NavigationRepository>()
	private val sessionRepository by inject<SessionRepository>()
	private val userRepository by inject<UserRepository>()
	private val interactionTrackerViewModel by viewModel<InteractionTrackerViewModel>()
	private val workManager by inject<WorkManager>()

	override fun onCreate(savedInstanceState: Bundle?) {
		applyTheme()

		super.onCreate(savedInstanceState)

		if (!validateAuthentication()) return

		interactionTrackerViewModel.keepScreenOn.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
			.onEach { keepScreenOn ->
				if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
				else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
			}.launchIn(lifecycleScope)

		if (savedInstanceState == null && navigationRepository.canGoBack) navigationRepository.reset(clearHistory = true)

		navigationRepository.currentAction
			.flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
			.onEach {
				interactionTrackerViewModel.notifyInteraction(canCancel = false, userInitiated = false)
			}.launchIn(lifecycleScope)

		setContent {
			JellyfinTheme {
				ProvideLocalInteractionTracker(
					interactionTracker = { interactionTrackerViewModel.notifyInteraction(false, userInitiated = true) }
				) {
					if (!PageMotion.covers) AppBackground() // IDANFLIX: not under our own wallpaper
					AppNavigationHost(
						navigationRepository = navigationRepository,
					)
					InAppScreensaver()
					MainActivitySettings()
				}
			}
		}

		watchOver(this) // IDANFLIX: a child's time and messages, and auto-off
	}

	// IDANFLIX: keys do nothing during the opening video; then our player's keys
	override fun dispatchKeyEvent(event: KeyEvent) =
		Opening.key(event) || Curtain.key(event) || playerKey(event) || PageMotion.takes(event) || super.dispatchKeyEvent(event)

	/** IDANFLIX: a key our player took is still a person who is watching: "are you still watching" counts from it. */
	private fun playerKey(event: KeyEvent) = PlayerKeys.key(event).also {
		if (it) interactionTrackerViewModel.notifyInteraction(canCancel = false, userInitiated = true)
	}

	override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.inAppLanguage()) // IDANFLIX

	// IDANFLIX: the TV came back on with the app on the screen
	override fun onRestart() {
		super.onRestart()
		openAfterTvWasOff()
	}

	// IDANFLIX: the opening goes on while the home loads behind it, also over a home that was kept
	override fun onStart() {
		super.onStart()
		Opening.follow(this)
	}

	override fun onResume() {
		super.onResume()

		if (!validateAuthentication()) return
		if (askWhoIsWatching()) return // IDANFLIX

		applyTheme()

		interactionTrackerViewModel.activityPaused = false
	}

	private fun validateAuthentication(): Boolean {
		if (sessionRepository.currentSession.value == null || userRepository.currentUser.value == null) {
			Timber.w("Activity ${this::class.qualifiedName} started without a session, bouncing to StartupActivity")
			startActivity(Intent(this, StartupActivity::class.java))
			finish()
			return false
		}

		return true
	}

	override fun onPause() {
		super.onPause()

		interactionTrackerViewModel.activityPaused = true
		rememberUse() // IDANFLIX
	}

	override fun onStop() {
		super.onStop()
		Opening.leave(this) // IDANFLIX

		workManager.enqueue(OneTimeWorkRequestBuilder<LeanbackChannelWorker>().build())

		lifecycleScope.launch(Dispatchers.IO) {
			Timber.i("MainActivity stopped")
			sessionRepository.restoreSession(destroyOnly = true)
		}
	}

	// Forward key events to fragments

	private fun Fragment.onKeyEvent(keyCode: Int, event: KeyEvent?): Boolean {
		var result = childFragmentManager.fragments.any { it.onKeyEvent(keyCode, event) }
		if (!result && this is View.OnKeyListener) result = onKey(currentFocus, keyCode, event)
		return result
	}

	private fun onKeyEvent(keyCode: Int, event: KeyEvent?): Boolean = supportFragmentManager.fragments
		.any { it.onKeyEvent(keyCode, event) }

	override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
		onKeyEvent(keyCode, event) || super.onKeyDown(keyCode, event)

	override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean =
		onKeyEvent(keyCode, event) || super.onKeyUp(keyCode, event)

	override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean =
		onKeyEvent(keyCode, event) || super.onKeyUp(keyCode, event)
}
