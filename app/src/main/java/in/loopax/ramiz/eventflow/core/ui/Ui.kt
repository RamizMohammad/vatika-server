package `in`.loopax.ramiz.eventflow.core.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- units

fun Context.dp(value: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)
fun Context.dpInt(value: Int): Int = dp(value.toFloat()).toInt()
fun Context.color(id: Int): Int = ContextCompat.getColor(this, id)

fun parseColorOr(hex: String?, fallback: Int): Int = runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

// ---------------------------------------------------------------- flows

/** Collect a flow while the fragment's view is at least STARTED. */
fun <T> Fragment.collectWhileStarted(flow: Flow<T>, block: suspend (T) -> Unit) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect { block(it) } }
    }
}

// ---------------------------------------------------------------- insets

/** Pad a view by the status bar / navigation bar / keyboard so content is never hidden under them. */
fun View.padForSystemBars(top: Boolean = true, bottom: Boolean = true) {
    val start = paddingTop
    val end = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
        v.updatePadding(top = if (top) start + bars.top else start, bottom = if (bottom) end + bars.bottom else end)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

// ---------------------------------------------------------------- toasts (S99 / A99.8 success toast)

/** Short dark toast with a gold tick: 'Saved'. */
fun View.showSaved(message: CharSequence = context.getString(R.string.toast_saved), action: CharSequence? = null, onAction: (() -> Unit)? = null) =
    snack(message, R.drawable.ic_check_circle, R.color.ef_gold, action, onAction)

fun View.showError(message: CharSequence) = snack(message, R.drawable.ic_error, R.color.ef_status_stuck_bg, null, null)

fun View.showError(error: ApiError) = showError(ErrorText.of(context, error))

private fun View.snack(message: CharSequence, icon: Int, iconColor: Int, action: CharSequence?, onAction: (() -> Unit)?) {
    val bar = Snackbar.make(this, message, if (action != null) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT)
    bar.view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.apply {
        val d = ContextCompat.getDrawable(context, icon)?.mutate()
        d?.setTintList(ColorStateList.valueOf(context.color(iconColor)))
        setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null)
        compoundDrawablePadding = context.dpInt(12)
        maxLines = 3
    }
    if (action != null && onAction != null) bar.setAction(action) { onAction() }
    bar.show()
}

fun Fragment.showSaved(message: CharSequence? = null) = view?.showSaved(message ?: getString(R.string.toast_saved))
fun Fragment.showError(error: ApiError) = view?.showError(error)

// ---------------------------------------------------------------- confirm dialogs (A99.6 / S99.4)

/**
 * Two calm choices. [danger] colours the confirm word red (cancel booking, pause, remove).
 * The safe choice is always on the left and closes the dialog.
 */
fun Context.confirm(
    title: CharSequence,
    message: CharSequence,
    confirmText: CharSequence,
    keepText: CharSequence = getString(R.string.action_keep),
    danger: Boolean = true,
    onConfirm: () -> Unit,
) {
    val dialog = MaterialAlertDialogBuilder(this)
        .setTitle(title)
        .setMessage(message)
        .setNegativeButton(keepText, null)
        .setPositiveButton(confirmText) { _, _ -> onConfirm() }
        .show()
    if (danger) dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setTextColor(color(R.color.ef_status_stuck))
}

fun Context.confirm(@StringRes title: Int, @StringRes message: Int, @StringRes confirmText: Int, danger: Boolean = true, onConfirm: () -> Unit) =
    confirm(getString(title), getString(message), getString(confirmText), danger = danger, onConfirm = onConfirm)
