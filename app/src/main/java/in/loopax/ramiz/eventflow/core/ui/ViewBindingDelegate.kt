package `in`.loopax.ramiz.eventflow.core.ui

import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.viewbinding.ViewBinding
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty

/**
 * `private val b by viewBinding(FragmentXBinding::bind)` in a Fragment that passes its layout to the
 * Fragment constructor. The binding is dropped when the view is destroyed, so nothing leaks.
 */
fun <T : ViewBinding> Fragment.viewBinding(bind: (View) -> T): ReadOnlyProperty<Fragment, T> =
    object : ReadOnlyProperty<Fragment, T>, DefaultLifecycleObserver {
        private var binding: T? = null

        override fun getValue(thisRef: Fragment, property: KProperty<*>): T {
            binding?.let { return it }
            val owner = thisRef.viewLifecycleOwner
            owner.lifecycle.addObserver(this)
            return bind(thisRef.requireView()).also { binding = it }
        }

        override fun onDestroy(owner: LifecycleOwner) {
            owner.lifecycle.removeObserver(this)
            binding = null
        }
    }
