// Changed for IDANFLIX between 2026-12-27 and 2026-12-27. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv.ui.browsing

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Rect
import androidx.core.os.BundleCompat
import androidx.core.os.ParcelCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.lifecycle.Lifecycle
import java.util.Stack
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.idanflix.app.IdanPage
import org.jellyfin.androidtv.idanflix.app.PageMotion
import org.jellyfin.androidtv.idanflix.app.profileOrigin
import org.jellyfin.androidtv.ui.navigation.NavigationAction
import org.jellyfin.androidtv.util.createBundle
import timber.log.Timber

private class HistoryEntry(
	val name: Class<out Fragment>,
	val arguments: Bundle = createBundle(),

	var fragment: Fragment? = null,
	var savedState: Fragment.SavedState? = null,
) : Parcelable {
	override fun describeContents(): Int = 0

	override fun writeToParcel(dest: Parcel, flags: Int) {
		dest.writeString(name.name)
		dest.writeBundle(arguments)
		dest.writeParcelable(savedState, 0)
	}

	companion object CREATOR : Parcelable.Creator<HistoryEntry> {
		@Suppress("UNCHECKED_CAST")
		override fun createFromParcel(parcel: Parcel): HistoryEntry = HistoryEntry(
			name = Class.forName(parcel.readString()!!) as Class<out Fragment>,
			arguments = parcel.readBundle(this::class.java.classLoader)!!,
			fragment = null,
			savedState = ParcelCompat.readParcelable(parcel, this::class.java.classLoader, Fragment.SavedState::class.java)!!,
		)

		override fun newArray(size: Int): Array<HistoryEntry?> = arrayOfNulls(size)
	}
}

class DestinationFragmentView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {
	private companion object {
		private const val FRAGMENT_TAG_CONTENT = "content"
		private const val BUNDLE_SUPER = "super"
		private const val BUNDLE_HISTORY = "history"
	}

	private val fragmentManager by lazy {
		FragmentManager.findFragmentManager(this)
	}

	private val container by lazy {
		FragmentContainerView(context).also { view ->
			view.id = R.id.container
			addView(view)
		}
	}

	private val history = Stack<HistoryEntry>()
	private val motion by lazy { container; PageMotion(this) }
	private var active: Fragment? = null

	fun navigate(action: NavigationAction.NavigateFragment) {
		motion.settle()
		val entry = HistoryEntry(action.destination.fragment.java, action.destination.arguments)

		// Create the base transaction so we can mutate everything at once
		val transaction = fragmentManager.beginTransaction()

		if (action.clear) {
			// Clear all current fragments from the history before adding the new entry
			history.mapNotNull { it.fragment }.filter { it !== active }.forEach { transaction.remove(it) }
			history.clear()
			history.push(entry)
		} else if (action.replace && action.addToBackStack && history.isNotEmpty()) {
			// Remove the top-most entry before replacing it with the next
			val currentFragment = history[history.size - 1].fragment
			if (currentFragment != null && currentFragment !== active) transaction.remove(currentFragment)
			history[history.size - 1] = entry
		} else {
			// Add to the end of the history
			saveCurrentFragmentState()
			history.push(entry)
		}

		activateHistoryEntry(entry, transaction)
	}

	fun goBack(): Boolean {
		motion.settle()
		// Require at least 2 items (current & previous) to go back
		if (history.size < 2) return false

		// Create the base transaction so we can mutate everything at once
		val transaction = fragmentManager.beginTransaction()

		// Remove current entry
		val currentEntry = history.pop()

		// Make sure to remove the associated fragment
		val currentFragment = currentEntry.fragment
		if (currentFragment != null && currentFragment !== active) transaction.remove(currentFragment)

		// Read & set previous entry
		val entry = history.last()
		activateHistoryEntry(entry, transaction, back = true, origin = profileOrigin(currentFragment as? IdanPage))

		return true
	}

	private fun saveCurrentFragmentState() {
		if (history.isEmpty()) return

		// Update the top-most history entry with state from current fragment
		val fragment = active ?: fragmentManager.findFragmentByTag(FRAGMENT_TAG_CONTENT) ?: return
		if (!fragment.isAdded) return
		history[history.size - 1].savedState = fragmentManager.saveFragmentInstanceState(fragment)
	}

	@SuppressLint("CommitTransaction")
	private fun activateHistoryEntry(
		entry: HistoryEntry,
		transaction: FragmentTransaction,
		back: Boolean = false,
		origin: Rect? = null,
	) {
		var fragment = entry.fragment

		// Create if there is no existing fragment
		if (fragment == null) {
			fragment = fragmentManager.fragmentFactory.instantiate(context.classLoader, entry.name.name).apply {
				arguments = entry.arguments
				setInitialSavedState(entry.savedState)
			}
			entry.fragment = fragment
		} else if (!fragmentManager.isStateSaved) {
			fragment.arguments = entry.arguments
		}

		val previous = active
		val next = fragment as? IdanPage
		val from = origin ?: profileOrigin(next).takeUnless { back }
		next?.motion = motion
		val moving = motion.prepare(previous as? IdanPage, next, back, from) {
			if (previous != null && previous !== active && previous.isAdded && previous.isHidden && !fragmentManager.isDestroyed) {
				val remove = fragmentManager.beginTransaction()
				if (history.any { it.fragment === previous }) remove.detach(previous) else remove.remove(previous)
				if (fragmentManager.isStateSaved) remove.commitAllowingStateLoss() else remove.commit()
			}
		}
		transaction.apply {
			// Set options
			setReorderingAllowed(true)

			// Detach current fragment
			previous?.let {
				if (moving) { setMaxLifecycle(it, Lifecycle.State.STARTED); hide(it) }
				else if (history.any { entry -> entry.fragment === it }) detach(it)
				else remove(it)
			}

			// Attach or add next fragment
			if (fragment.isDetached) attach(fragment)
			else if (!fragment.isAdded) {
				if (moving) add(container.id, fragment, FRAGMENT_TAG_CONTENT)
				else replace(container.id, fragment, FRAGMENT_TAG_CONTENT)
			}
			show(fragment)
			setMaxLifecycle(fragment, Lifecycle.State.RESUMED)
		}

		if (fragmentManager.isDestroyed) {
			motion.stop()
			Timber.w("FragmentManager is already destroyed")
		} else if (fragmentManager.isStateSaved) {
			transaction.commitAllowingStateLoss()
			active = fragment
		} else {
			transaction.commit()
			active = fragment
		}
	}

	override fun dispatchKeyEvent(event: KeyEvent): Boolean {
		if (motion.key(event)) return true
		if (event.action == KeyEvent.ACTION_DOWN) (active as? IdanPage)?.beforeKey()
		return super.dispatchKeyEvent(event)
	}

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean =
		motion.draw(canvas, child) { super.drawChild(canvas, child, drawingTime) }

	override fun dispatchDraw(canvas: Canvas) {
		super.dispatchDraw(canvas)
		if (active != null) motion.drawEdge(canvas)
	}

	override fun onWindowVisibilityChanged(visibility: Int) {
		if (visibility != VISIBLE) motion.stop()
		super.onWindowVisibilityChanged(visibility)
	}

	override fun onDetachedFromWindow() {
		motion.stop()
		super.onDetachedFromWindow()
	}

	override fun onSaveInstanceState(): Parcelable {
		motion.settle()
		// Always retrieve current state before writing
		saveCurrentFragmentState()

		// Save state
		return createBundle {
			putParcelable(BUNDLE_SUPER, super.onSaveInstanceState())
			putParcelableArrayList(BUNDLE_HISTORY, ArrayList(history))
		}
	}

	override fun onRestoreInstanceState(state: Parcelable?) {
		// Ignore if not a bundle
		if (state !is Bundle) return super.onRestoreInstanceState(state)

		// Call parent
		@Suppress("DEPRECATION")
		val parent = state.getParcelable<Parcelable>(BUNDLE_SUPER)
		super.onRestoreInstanceState(parent)

		// Restore history
		val savedHistory = BundleCompat.getParcelableArrayList(state, BUNDLE_HISTORY, HistoryEntry::class.java)
		if (savedHistory != null) {
			history.clear()
			history.addAll(savedHistory)
			if (history.isNotEmpty()) activateHistoryEntry(history.last(), fragmentManager.beginTransaction())
		}
	}
}
