package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.UiState
import `in`.loopax.ramiz.eventflow.databinding.ViewStateBinding
import `in`.loopax.ramiz.eventflow.ui.motion.fadeIn
import `in`.loopax.ramiz.eventflow.ui.motion.floatGently
import `in`.loopax.ramiz.eventflow.ui.motion.popIn
import `in`.loopax.ramiz.eventflow.ui.motion.revealChildren

/**
 * Wraps a screen's content and shows the shared states instead of it (A99 / W99 / C99):
 * loading skeleton, empty (gold line art + one line + next step), error with one retry,
 * offline, not allowed, code ended. Put the content as the only child in XML.
 *
 * Sits on the soft [AuraDrawable] ground. When content first appears (or comes back after loading or an
 * error), its cards rise into place one after another; message art pops in and then drifts gently.
 */
class StateView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {

    private val ui = ViewStateBinding.inflate(LayoutInflater.from(context), this, false)
    private val contentViews = mutableListOf<View>()

    /** True until content has been revealed after a loading/message state (and at first show). */
    private var revealNext = true

    init {
        addView(ui.root)
        ui.root.isVisible = false
        background = AuraDrawable(context)
        ui.art.floatGently()
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            if (v !== ui.root) contentViews += v
        }
        ui.root.bringToFront()
    }

    fun showContent() {
        ui.root.isVisible = false
        contentViews.forEach { it.isVisible = true }
        if (revealNext) {
            revealNext = false
            contentViews.forEach { v ->
                // A plain column: its cards rise one by one. Anything else (lists, frames) just fades in.
                if (v is LinearLayout && v.orientation == LinearLayout.VERTICAL) v.revealChildren() else v.fadeIn()
            }
        }
    }

    fun showLoading() {
        revealNext = true
        contentViews.forEach { it.isVisible = false }
        ui.root.isVisible = true
        ui.skeleton.isVisible = true
        ui.message.isVisible = false
    }

    fun showEmpty(
        @StringRes title: Int,
        @StringRes body: Int = 0,
        @StringRes action: Int = 0,
        @DrawableRes art: Int = R.drawable.ill_pavilion,
        onAction: (() -> Unit)? = null,
    ) = showMessage(art, context.getString(title), if (body != 0) context.getString(body) else null, action, onAction)

    fun showError(error: ApiError, onRetry: (() -> Unit)?) = when {
        error.isOffline -> showOffline(onRetry)
        error.code == "not_allowed" -> showNotAllowed()
        error.code == "code_ended" -> showMessage(R.drawable.ill_hourglass, context.getString(R.string.state_code_ended_title), context.getString(R.string.state_code_ended_body), 0, null)
        else -> showMessage(
            R.drawable.ill_no_signal,
            context.getString(R.string.state_error_title),
            ErrorText.of(context, error),
            if (onRetry != null) R.string.action_try_again else 0,
            onRetry,
        )
    }

    fun showOffline(onRetry: (() -> Unit)?) = showMessage(
        R.drawable.ill_no_signal,
        context.getString(R.string.state_offline_title),
        context.getString(R.string.state_offline_body),
        if (onRetry != null) R.string.action_try_again else 0,
        onRetry,
    )

    fun showNotAllowed() = showMessage(
        R.drawable.ill_lock,
        context.getString(R.string.state_not_allowed_title),
        context.getString(R.string.state_not_allowed_body),
        0,
        null,
    )

    /** Draw any UiState. [empty] is called to set up the empty message for this screen. */
    fun <T> render(state: UiState<T>, onRetry: (() -> Unit)?, empty: (StateView.() -> Unit)? = null, content: (T) -> Unit) {
        when (state) {
            is UiState.Loading -> showLoading()
            is UiState.Error -> showError(state.error, onRetry)
            is UiState.Empty -> if (empty != null) empty() else showEmpty(R.string.state_empty_title)
            is UiState.Content -> {
                content(state.data)
                showContent()
            }
        }
    }

    private fun showMessage(@DrawableRes art: Int, title: String, body: String?, @StringRes action: Int, onAction: (() -> Unit)?) {
        revealNext = true
        val wasShowing = ui.root.isVisible && ui.message.isVisible
        contentViews.forEach { it.isVisible = false }
        ui.root.isVisible = true
        ui.skeleton.isVisible = false
        ui.message.isVisible = true
        ui.art.setImageDrawable(EmptyFigureDrawable.of(context, art))
        ui.title.text = title
        ui.body.text = body
        ui.body.isVisible = !body.isNullOrBlank()
        ui.action.isVisible = action != 0 && onAction != null
        if (action != 0) ui.action.setText(action)
        ui.action.setOnClickListener { onAction?.invoke() }
        if (!wasShowing) ui.art.popIn()
    }
}
