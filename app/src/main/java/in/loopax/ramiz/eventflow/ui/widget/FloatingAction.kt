package `in`.loopax.ramiz.eventflow.ui.widget

import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.widget.TextViewCompat
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * On tab screens the one main action ('New booking', 'Add entry') is a floating pill at the bottom-right,
 * just above the floating tab bar, with a shadow in the venue colour. [root] is view_bottom_action's
 * root (inside a FrameLayout), [button] its BrandButton.
 */
object FloatingAction {

    fun pill(root: View, button: BrandButton) {
        val ctx = root.context
        root.background = null
        (root.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.gravity = Gravity.BOTTOM or Gravity.END
            root.layoutParams = lp
        }
        // Room for the soft shadow on every side, and nothing clipped, so no box shows around the pill.
        root.setPadding(ctx.dpInt(28), ctx.dpInt(24), ctx.dpInt(20), ctx.dpInt(14))
        (root as? ViewGroup)?.apply { clipChildren = false; clipToPadding = false }
        (root.parent as? ViewGroup)?.clipChildren = false
        (button.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
            button.layoutParams = lp
        }
        TextViewCompat.setAutoSizeTextTypeWithDefaults(button, TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE)
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        button.cornerRadius = ctx.dpInt(28)
        button.setPaddingRelative(ctx.dpInt(20), 0, ctx.dpInt(24), 0)
        button.elevation = ctx.dp(10f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            button.outlineSpotShadowColor = VenueTheme.current.primary
            button.outlineAmbientShadowColor = VenueTheme.current.primary
        }
    }
}
