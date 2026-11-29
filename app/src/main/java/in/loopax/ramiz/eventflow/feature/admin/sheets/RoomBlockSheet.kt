package `in`.loopax.ramiz.eventflow.feature.admin.sheets

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.feature.admin.RoomBlockIn
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceOut
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.newbooking.NewBookingViewModel
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.pickDate
import `in`.loopax.ramiz.eventflow.feature.admin.pickerField
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * A17 / A19 rooms: which rooms block, check-in and check-out, how many rooms, with how many are free
 * on those nights. Draft mode adds to NewBookingViewModel.rooms; booking mode saves to [ARG_BOOKING].
 */
class RoomBlockSheet : BottomSheetDialogFragment() {

    private val draft: NewBookingViewModel by activityViewModels()
    private val bookingId get() = arguments?.getString(ARG_BOOKING)

    private var checkIn: LocalDate? = null
    private var checkOut: LocalDate? = null
    private var spaces: List<SpaceOut> = emptyList()
    private var freeMax: Int? = null
    private var job: Job? = null

    private lateinit var which: ChipGroup
    private lateinit var whichBox: LinearLayout
    private lateinit var inField: TextInputLayout
    private lateinit var outField: TextInputLayout
    private lateinit var nights: TextView
    private lateinit var count: TextInputLayout
    private lateinit var free: LinearLayout
    private lateinit var error: TextView
    private lateinit var save: BrandButton

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = NestedScrollView(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpInt(20)
            setPadding(p, p / 2, p, p)
        }
        scroll.addView(col)
        col.text(getString(R.string.add_rooms), R.style.TextAppearance_EventFlow_Title, bottom = 4)

        whichBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(whichBox)
        which = whichBox.chipGroup(single = true)

        checkIn = Dates.parseDate(arguments?.getString(ARG_DATE)) ?: if (bookingId == null) draft.firstDate() else null
        checkOut = checkIn?.plusDays(1)
        inField = col.pickerField(getString(R.string.check_in), checkIn?.let(Dates::dayShort), R.drawable.ic_calendar_month) {
            pickDate(checkIn) { d ->
                checkIn = d
                inField.value = Dates.dayShort(d)
                inField.error = null
                if (checkOut == null || !checkOut!!.isAfter(d)) {
                    checkOut = d.plusDays(1); outField.value = Dates.dayShort(d.plusDays(1))
                }
                recheck()
            }
        }
        outField = col.pickerField(getString(R.string.check_out), checkOut?.let(Dates::dayShort), R.drawable.ic_calendar_month) {
            pickDate(checkOut ?: checkIn) { d ->
                checkOut = d; outField.value = Dates.dayShort(d); outField.error = null; recheck()
            }
        }
        nights = col.text(null, R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
        count = col.input(getString(R.string.rooms), "1", InputType.TYPE_CLASS_NUMBER)
        count.editText?.doAfterTextChanged { showFree() }
        free = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(free)
        error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false
        save = col.button(getString(R.string.add), top = 16) { save() }

        loadSpaces()
        return scroll
    }

    private fun loadSpaces() {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val all = if (bookingId == null && draft.spaces.isNotEmpty()) draft.spaces else
                (apiCall { c.adminApi.spaces() } as? ApiResult.Ok)?.value.orEmpty().also { if (bookingId == null) draft.spaces = it }
            spaces = all.filter { it.isRooms }
            spaces.forEachIndexed { i, s -> which.chip(s.name, s.id, checked = i == 0) }
            whichBox.isVisible = spaces.size > 1
            which.onChecked { recheck() }
            if (spaces.isEmpty()) {
                error.text = getString(R.string.no_room_space); error.isVisible = true; save.isEnabled = false
            }
            recheck()
        }
    }

    private fun recheck() {
        job?.cancel()
        freeMax = null
        free.removeAllViews()
        val a = checkIn
        val b = checkOut
        val n = if (a != null && b != null) ChronoUnit.DAYS.between(a, b).toInt() else 0
        nights.text = when {
            n <= 0 -> ""
            n == 1 -> getString(R.string.one_night)
            else -> getString(R.string.n_nights, n)
        }
        val space = which.checkedKey ?: return
        if (a == null || b == null || n <= 0) return
        val c = requireContext().container
        job = viewLifecycleOwner.lifecycleScope.launch {
            delay(250)
            val r = apiCall { c.adminApi.availability(a.toString(), b.minusDays(1).toString()) }
            if (r !is ApiResult.Ok) return@launch
            // The tightest night decides how many can be booked.
            val perNight = r.value.days.mapNotNull { d -> d.rooms.firstOrNull { it.spaceId == space }?.let { d.date to it.free } }
            val tightest = perNight.minByOrNull { it.second }
            freeMax = tightest?.second ?: spaces.firstOrNull { it.id == space }?.capacity
            showFree(tightest?.first)
        }
    }

    private fun showFree(tightDate: String? = null) {
        free.removeAllViews()
        val max = freeMax ?: return
        val want = count.value.toIntOrNull() ?: 0
        if (want > max) {
            val on = Dates.parseDate(tightDate)?.let(Dates::dayShort).orEmpty()
            free.note(getString(R.string.rooms_free_only, max, on), warn = true, top = 8)
        } else {
            free.note(getString(R.string.rooms_free_up_to, max), top = 8)
        }
    }

    private fun save() {
        error.isVisible = false
        val space = which.checkedKey ?: return
        val a = checkIn ?: run { inField.error = getString(R.string.err_pick_date); return }
        val b = checkOut?.takeIf { it.isAfter(a) } ?: run { outField.error = getString(R.string.err_pick_date); return }
        val n = count.value.toIntOrNull()?.takeIf { it > 0 } ?: run { count.error = getString(R.string.err_amount); return }
        val block = RoomBlockIn(spaceId = space, checkIn = a.toString(), checkOut = b.toString(), rooms = n)
        val booking = bookingId
        if (booking == null) {
            draft.rooms += block
            done()
            return
        }
        val c = requireContext().container
        save.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.addRooms(booking, block) }
            save.loading = false
            when (r) {
                is ApiResult.Ok -> done()
                is ApiResult.Err -> {
                    error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true
                }
            }
        }
    }

    private fun done() {
        parentFragmentManager.setFragmentResult(RESULT, bundleOf())
        dismiss()
    }

    companion object {
        const val RESULT = "rooms_sheet_changed"
        private const val ARG_BOOKING = "booking_id"
        private const val ARG_DATE = "date"

        fun forDraft() = RoomBlockSheet()
        fun forBooking(bookingId: String, date: String? = null) = RoomBlockSheet().apply {
            arguments = bundleOf(ARG_BOOKING to bookingId, ARG_DATE to date)
        }
    }
}
