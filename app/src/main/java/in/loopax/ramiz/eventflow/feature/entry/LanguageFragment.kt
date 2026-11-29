package `in`.loopax.ramiz.eventflow.feature.entry

import android.os.Bundle
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentLanguageBinding
import `in`.loopax.ramiz.eventflow.databinding.ItemChoiceCardBinding
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession

/** E02 Choose language. Shown once; later the language is changed from Me. */
class LanguageFragment : Fragment(R.layout.fragment_language) {

    private val b by viewBinding(FragmentLanguageBinding::bind)
    private var choice = Language.currentTag()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setUp(b.langEn, "English", getString(R.string.lang_sample_en))
        setUp(b.langHi, "हिंदी", getString(R.string.lang_sample_hi))
        b.langEn.root.setOnClickListener { pick(Language.ENGLISH) }
        b.langHi.root.setOnClickListener { pick(Language.HINDI) }
        b.note.text = if (choice == Language.HINDI) "आप इसे बाद में 'मैं' में बदल सकते हैं" else "You can change this later in Me"
        b.continueBtn.text = "Continue / आगे बढ़ें"
        b.continueBtn.setOnClickListener {
            // Go first, then switch: the activity redraws in the new language on the Welcome screen.
            AuthSession.go(findNavController(), R.id.welcome)
            Language.set(choice)
        }
        paint()
    }

    private fun setUp(card: ItemChoiceCardBinding, label: String, glyph: String) {
        card.label.text = label
        card.label.textSize = 20f
        card.hindi.isVisible = false
        card.desc.isVisible = false
        card.icon.isVisible = false
        card.glyph.isVisible = true
        card.glyph.text = glyph
        card.endIcon.setImageResource(R.drawable.ic_check_circle)
        card.root.minimumHeight = requireContext().dpInt(96)
    }

    private fun pick(tag: String) {
        choice = tag
        b.note.text = if (tag == Language.HINDI) "आप इसे बाद में 'मैं' में बदल सकते हैं" else "You can change this later in Me"
        paint()
    }

    private fun paint() {
        val indigo = ContextCompat.getColor(requireContext(), R.color.ef_indigo)
        val hair = ContextCompat.getColor(requireContext(), R.color.ef_hairline)
        listOf(b.langEn to Language.ENGLISH, b.langHi to Language.HINDI).forEach { (card, tag) ->
            val on = tag == choice
            card.root.isChecked = on
            card.root.strokeColor = if (on) indigo else hair
            card.root.strokeWidth = requireContext().dpInt(if (on) 2 else 1)
            card.endIcon.isVisible = on
            card.endIcon.imageTintList = android.content.res.ColorStateList.valueOf(indigo)
        }
    }
}
