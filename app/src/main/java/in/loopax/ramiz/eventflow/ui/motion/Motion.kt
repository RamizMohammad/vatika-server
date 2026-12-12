package `in`.loopax.ramiz.eventflow.ui.motion

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.ui.dp

/**
 * The app's small motion vocabulary. Everything here is calm and short, and does nothing when the
 * phone has animations turned off (Settings → Accessibility → Remove animations).
 */
object Motion {
    /** Material 3 'emphasized decelerate': quick start, long soft landing. */
    val EASE = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)

    val enabled: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()
}

/**
 * Children of a column rise into place one after another (40ms apart). Used when a screen's content
 * first appears. Hidden children are skipped; at most [maxSteps] steps of delay so long pages don't lag.
 */
fun ViewGroup.revealChildren(delayMs: Long = 0, stepMs: Long = 45, maxSteps: Int = 8) {
    if (!Motion.enabled) return
    val dy = context.dp(18f)
    var n = 0
    for (i in 0 until childCount) {
        val v = getChildAt(i)
        if (v.visibility != View.VISIBLE) continue
        v.rise(delayMs + stepMs * minOf(n, maxSteps), dy)
        n++
    }
}

/** One view fades and rises into place. */
fun View.rise(delayMs: Long = 0, distance: Float = context.dp(18f), durationMs: Long = 460) {
    if (!Motion.enabled) return
    // Remember the alpha the screen wants (some views are half see-through on purpose).
    val target = (getTag(R.id.ef_motion_alpha) as? Float) ?: alpha
    setTag(R.id.ef_motion_alpha, target)
    animate().cancel()
    alpha = 0f
    translationY = distance
    animate()
        .alpha(target)
        .translationY(0f)
        .setStartDelay(delayMs)
        .setDuration(durationMs)
        .setInterpolator(Motion.EASE)
        .withEndAction { setTag(R.id.ef_motion_alpha, null) }
        .start()
}

/** The whole view fades in (lists and other views whose children should not move on their own). */
fun View.fadeIn(durationMs: Long = 280) {
    if (!Motion.enabled) return
    val target = (getTag(R.id.ef_motion_alpha) as? Float) ?: alpha
    setTag(R.id.ef_motion_alpha, target)
    animate().cancel()
    alpha = 0f
    animate().alpha(target).setStartDelay(0).setDuration(durationMs).setInterpolator(Motion.EASE)
        .withEndAction { setTag(R.id.ef_motion_alpha, null) }
        .start()
}

/** A small celebratory arrival: grows from 86% with a gentle overshoot. */
fun View.popIn(delayMs: Long = 0, durationMs: Long = 560) {
    if (!Motion.enabled) return
    animate().cancel()
    alpha = 0f
    scaleX = 0.86f
    scaleY = 0.86f
    animate().alpha(1f).scaleX(1f).scaleY(1f)
        .setStartDelay(delayMs)
        .setDuration(durationMs)
        .setInterpolator(OvershootInterpolator(1.6f))
        .start()
}

/**
 * A number counts up to [target] (tiles, counters). Counts from the last number shown, so a refresh
 * with the same number does nothing and a change animates only the difference.
 */
fun TextView.countUp(target: Long, durationMs: Long = 900, format: (Long) -> String = { Money.count(it) }) {
    (getTag(R.id.ef_motion_count_anim) as? Animator)?.let {
        setTag(R.id.ef_motion_count_anim, null)
        it.cancel()
    }
    val from = (getTag(R.id.ef_motion_count) as? Long) ?: 0L
    setTag(R.id.ef_motion_count, target)
    if (!Motion.enabled || from == target) {
        text = format(target)
        return
    }
    val anim = ValueAnimator.ofFloat(0f, 1f)
    anim.duration = durationMs
    anim.interpolator = DecelerateInterpolator(2f)
    anim.addUpdateListener {
        val f = it.animatedValue as Float
        text = format(from + ((target - from) * f).toLong())
    }
    anim.addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
            if (getTag(R.id.ef_motion_count_anim) === animation) setTag(R.id.ef_motion_count_anim, null)
            text = format(target)
        }
    })
    setTag(R.id.ef_motion_count_anim, anim)
    anim.start()
}

/** Illustrations breathe: a slow up-and-down drift, only while on screen. */
fun View.floatGently(amplitudeDp: Float = 5f, periodMs: Long = 3200) {
    val a = context.dp(amplitudeDp)
    val anim = ObjectAnimator.ofFloat(this, View.TRANSLATION_Y, -a, a).apply {
        duration = periodMs / 2
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
    }
    loopWhileAttached(anim)
}

/** A photo slowly zooms in and out (the 'Ken Burns' effect), only while on screen. */
fun View.kenBurns(scaleTo: Float = 1.08f, periodMs: Long = 16000) {
    val anim = ObjectAnimator.ofPropertyValuesHolder(
        this,
        PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, scaleTo),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, scaleTo),
    ).apply {
        duration = periodMs / 2
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
    }
    loopWhileAttached(anim)
}

/** Runs an endless animator while the view is attached; one loop per view, never stacked. */
private fun View.loopWhileAttached(anim: Animator) {
    (getTag(R.id.ef_motion_loop) as? Animator)?.cancel()
    (getTag(R.id.ef_motion_loop_listener) as? View.OnAttachStateChangeListener)?.let { removeOnAttachStateChangeListener(it) }
    setTag(R.id.ef_motion_loop, null)
    setTag(R.id.ef_motion_loop_listener, null)
    if (!Motion.enabled) return
    val listener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            if (!anim.isStarted) anim.start()
        }

        override fun onViewDetachedFromWindow(v: View) {
            anim.cancel()
        }
    }
    addOnAttachStateChangeListener(listener)
    setTag(R.id.ef_motion_loop, anim)
    setTag(R.id.ef_motion_loop_listener, listener)
    if (isAttachedToWindow) anim.start()
}
