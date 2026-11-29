package `in`.loopax.ramiz.eventflow.core.i18n

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * English and Hindi (E02 Choose language). Uses the per-app language API, so the choice also shows in
 * the phone's Settings > Apps > EventFlow > Language, and survives restarts (AppLocalesMetadataHolderService).
 */
object Language {
    const val ENGLISH = "en"
    const val HINDI = "hi"

    /** "en" or "hi". Follows the phone's language until the person picks one. */
    fun currentTag(): String {
        val app = AppCompatDelegate.getApplicationLocales()
        val tag = if (!app.isEmpty) app[0]?.language else Locale.getDefault().language
        return if (tag == HINDI) HINDI else ENGLISH
    }

    fun isHindi(): Boolean = currentTag() == HINDI

    /** True once the person chose a language in the app (E02 is then skipped). */
    fun isChosen(): Boolean = !AppCompatDelegate.getApplicationLocales().isEmpty

    /** Recreates visible activities in the new language. */
    fun set(tag: String) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    }

    /**
     * The Hindi text of a string, whatever the app language is. Used for the small Hindi line under
     * main labels (design system: 'Collect Payment' / 'भुगतान लें').
     */
    /**
     * Whether a second-language line (the Hindi under English labels) shows. Off: the app shows only the
     * language the person chose. Turn on to bring back the side-by-side English + Hindi labels.
     */
    const val SHOW_BOTH = false

    fun showSecond(): Boolean = SHOW_BOTH && !isHindi()

    fun hindi(context: Context, @StringRes id: Int): String {
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(HINDI)) }
        return context.createConfigurationContext(config).getString(id)
    }
}

/** Main buttons and titles in the chosen language ('Send code' or 'कोड भेजें'); both only when [Language.SHOW_BOTH]. */
fun Context.bilingual(@StringRes id: Int): String {
    val main = getString(id)
    if (!Language.showSecond()) return main
    val hi = Language.hindi(this, id)
    return if (hi == main) main else "$main / $hi"
}
