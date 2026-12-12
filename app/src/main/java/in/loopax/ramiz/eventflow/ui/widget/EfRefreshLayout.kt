package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.widget.ImageView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import `in`.loopax.ramiz.eventflow.core.ui.dp

/**
 * Pull to refresh in EventFlow's own look: a frosted glass bubble in which the mandap mark draws itself
 * as you pull, then a gold arc circles it while the page loads ([MarkRefreshDrawable]). Same API as
 * SwipeRefreshLayout, so screens use setOnRefreshListener / isRefreshing as before.
 *
 * SwipeRefreshLayout keeps its own spinner private; we only swap the picture inside its circle view
 * and give the circle a glass face with no shadow (the shadow used to peek out under the page's top).
 */
class EfRefreshLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : SwipeRefreshLayout(context, attrs) {

    private val circle: ImageView? = (0 until childCount).map { getChildAt(it) }.firstOrNull { it is ImageView } as ImageView?
    private val full = context.dp(72f)

    private val mark = MarkRefreshDrawable(
        pull = { circle?.let { it.bottom / full } ?: 0f },
        busy = { isRefreshing },
    )

    init {
        setSize(LARGE)
        setProgressViewEndTarget(false, context.dp(72f).toInt())
        circle?.let {
            it.setImageDrawable(mark)
            it.background = Glass.light(context)
            it.elevation = 0f
        }
    }

    // The circle is moved with offsetTopAndBottom, which does not redraw what is inside it, so the
    // picture is redrawn whenever the circle's position changes from one frame to the next.
    private var lastBottom = Int.MIN_VALUE
    private val follow = android.view.ViewTreeObserver.OnPreDrawListener {
        val now = circle?.bottom ?: Int.MIN_VALUE
        if (now != lastBottom) {
            lastBottom = now
            circle?.invalidate()
        }
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(follow)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(follow)
        super.onDetachedFromWindow()
    }

    override fun setRefreshing(refreshing: Boolean) {
        super.setRefreshing(refreshing)
        circle?.invalidate()
    }
}
