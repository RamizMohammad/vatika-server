package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textview.MaterialTextView
import `in`.loopax.ramiz.eventflow.EventFlowApp
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Thin calm banner 'You are offline' that shows and hides itself (A99.4, W99.3). */
class OfflineBannerView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private var job: Job? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundResource(R.drawable.bg_offline_banner)
        val pad = context.dpInt(16)
        setPadding(pad, context.dpInt(10), pad, context.dpInt(10))
        minimumHeight = context.dpInt(44)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_wifi_off)
            imageTintList = ColorStateList.valueOf(context.color(R.color.ef_status_waiting))
        }, LayoutParams(context.dpInt(20), context.dpInt(20)).apply { marginEnd = context.dpInt(12) })
        addView(MaterialTextView(context).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_Label)
            setText(R.string.state_offline_banner)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        isVisible = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val online = (context.applicationContext as EventFlowApp).container.network.online
        isVisible = !online.value
        val owner = findViewTreeLifecycleOwner() ?: return
        job = owner.lifecycleScope.launch {
            online.collect { isOnline ->
                if (isOnline == !isVisible) return@collect
                if (isOnline) {
                    animate().alpha(0f).setDuration(200).withEndAction { isVisible = false; alpha = 1f }.start()
                } else {
                    alpha = 0f
                    isVisible = true
                    animate().alpha(1f).setDuration(200).start()
                }
            }
        }
    }

    override fun onDetachedFromWindow() {
        job?.cancel()
        super.onDetachedFromWindow()
    }
}
