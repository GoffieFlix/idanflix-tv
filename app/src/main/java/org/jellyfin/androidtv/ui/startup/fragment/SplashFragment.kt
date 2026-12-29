// Changed for IDANFLIX between 2026-12-25 and 2026-12-25. See docs/IDANFLIX-CHANGES.md.
package org.jellyfin.androidtv.ui.startup.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import org.jellyfin.androidtv.idanflix.app.Opening

/**
 * IDANFLIX: only our colour, for the moment before the first real screen. Upstream loaded Jellyfin's own picture here
 * (3.7 MB from the server at every start) and showed it.
 */
class SplashFragment : Fragment() {
	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
		View(requireContext()).apply { setBackgroundColor(Opening.BACKDROP) }
}
