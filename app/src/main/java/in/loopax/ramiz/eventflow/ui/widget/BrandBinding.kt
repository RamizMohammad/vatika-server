package `in`.loopax.ramiz.eventflow.ui.widget

import android.view.View
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import `in`.loopax.ramiz.eventflow.ui.theme.BrandColors
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Keeps a view painted in the current venue colours while it is on screen. */
internal class BrandBinding(private val view: View, private val paint: (BrandColors) -> Unit) {
    private var job: Job? = null

    fun attach() {
        paint(VenueTheme.current)
        val owner = view.findViewTreeLifecycleOwner() ?: return
        job?.cancel()
        job = owner.lifecycleScope.launch { VenueTheme.colors.collect { paint(it) } }
    }

    fun detach() {
        job?.cancel()
        job = null
    }
}
