package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import `in`.loopax.ramiz.eventflow.core.ui.dp

/**
 * Glass surfaces: frosted, slightly see-through panels with a bright hairline edge, like a sheet of
 * glass catching the light. Android cannot blur what is behind a view, so the frost is a soft milky
 * fill; over the aura ground, photos and brand colours it reads as glass.
 *
 * Use them sparingly, where something floats: the bottom bar, chips on a hero, captions on photos.
 */
object Glass {

    /** Milky white glass for light grounds (the floating bottom bar). [radius] in dp; -1 = pill. */
    fun light(ctx: Context, radius: Float = -1f): MaterialShapeDrawable =
        surface(ctx, radius, fill = Color.argb(0xEB, 255, 255, 255), edge = Color.argb(0xFF, 255, 255, 255), edgeDp = 1f)

    /** Clear glass on a brand colour or a gradient (chips inside the hero card). */
    fun onColor(ctx: Context, radius: Float = -1f, ink: Int = Color.WHITE): MaterialShapeDrawable =
        surface(ctx, radius, fill = ColorUtils.setAlphaComponent(ink, 0x26), edge = ColorUtils.setAlphaComponent(ink, 0x4D), edgeDp = 1f)

    /** Smoky glass over photos (captions on the family app's photo hero). */
    fun dark(ctx: Context, radius: Float = 20f): MaterialShapeDrawable =
        surface(ctx, radius, fill = Color.argb(0x73, 14, 13, 36), edge = Color.argb(0x40, 255, 255, 255), edgeDp = 1f)

    private fun surface(ctx: Context, radius: Float, fill: Int, edge: Int, edgeDp: Float): MaterialShapeDrawable {
        val model = if (radius < 0f) {
            ShapeAppearanceModel.builder().setAllCornerSizes(com.google.android.material.shape.RelativeCornerSize(0.5f)).build()
        } else {
            ShapeAppearanceModel.builder().setAllCornerSizes(ctx.dp(radius)).build()
        }
        return MaterialShapeDrawable(model).apply {
            fillColor = ColorStateList.valueOf(fill)
            setStroke(ctx.dp(edgeDp), edge)
        }
    }

}
