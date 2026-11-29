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
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputLayout
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.Clash
import `in`.loopax.ramiz.eventflow.feature.admin.EventIn
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceOut
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKeys
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.newbooking.NewBookingViewModel
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.pickDate
import `in`.loopax.ramiz.eventflow.feature.admin.pickTime
import `in`.loopax.ramiz.eventflow.feature.admin.pickerField
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.time.LocalDate
import java.time.LocalTime

/**
 * A16 / A20 Event sheet: type, name, date, start and end, guests, places, notes, with a live
 * 'is it free?' check. Two modes:
 *  - draft (new booking): edits NewBookingViewModel.events at [ARG_INDEX] (-1 = new);
 *  - booking (A20 edit): saves straight to the booking with [ARG_BOOKING] / [ARG_EVENT_ID].
 * Either way the host gets the fragment result [RESULT] when something changed.
 */
class EventSheet : BottomSheetDialogFragment() {

    private val draft: NewBookingViewModel by activityViewModels()
    private val bookingId get() = arguments?.getString(ARG_BOOKING)
    private val eventId get() = arguments?.getString(ARG_EVENT_ID)
    private val index get() = arguments?.getInt(ARG_INDEX, -1) ?: -1

    private var date: LocalDate? = null
    private var start: LocalTime? = null
    private var end: LocalTime? = null
    private var spaces: List<SpaceOut> = emptyList()
    private var checkJob: Job? = null

    private lateinit var types: ChipGroup
    private lateinit var name: TextInputLayout
    private lateinit var dateField: TextInputLayout
    private lateinit var startField: TextInputLayout
    private lateinit var endField: TextInputLayout
    private lateinit var midnight: TextView
    private lateinit var guests: TextInputLayout
    private lateinit var places: ChipGroup
    private lateinit var placesBox: LinearLayout
    private lateinit var check: LinearLayout
    private lateinit var notes: TextInputLayout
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
        val initial: EventIn? = arguments?.getString(ARG_EVENT)?.let { runCatching { EfJson.decodeFromString(EventIn.serializer(), it) }.getOrNull() }
            ?: if (bookingId == null && index >= 0) draft.events.getOrNull(index) else null
        val editing = initial != null && (eventId != null || index >= 0)

        col.text(getString(if (editing) R.string.edit else R.string.add_event), R.style.TextAppearance_EventFlow_Title, bottom = 4)

        col.text(getString(R.string.event_type), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)
        types = col.chipGroup(single = true)
        val firstType = initial?.eventType ?: draft.presetType?.takeIf { bookingId == null } ?: "wedding"
        AdminUi.EVENT_TYPES.forEach { t -> types.chip(getString(AdminUi.eventType(t)), t, checked = t == firstType) }

        name = col.input(getString(R.string.field_event_name), initial?.title)
        date = Dates.parseDate(initial?.eventDate) ?: Dates.parseDate(arguments?.getString(ARG_DATE)) ?: if (bookingId == null) draft.firstDate() else null
        start = Dates.parseTime(initial?.startTime) ?: LocalTime.of(19, 0)
        end = Dates.parseTime(initial?.endTime) ?: LocalTime.of(23, 0)

        dateField = col.pickerField(getString(R.string.field_date), date?.let(Dates::dayShort), R.drawable.ic_calendar_month) {
            pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d); dateField.error = null; recheck() }
        }
        val times = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(times)
        startField = times.pickerField(getString(R.string.field_start), start?.let(Dates::time), R.drawable.ic_schedule) {
            pickTime(start) { t -> start = t; startField.value = Dates.time(t); recheck() }
        }
        endField = times.pickerField(getString(R.string.field_end), end?.let(Dates::time), R.drawable.ic_schedule) {
            pickTime(end) { t -> end = t; endField.value = Dates.time(t); recheck() }
        }
        listOf(startField, endField).forEachIndexed { i, f ->
            f.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                topMargin = ctx.dpInt(12)
                if (i == 0) marginEnd = ctx.dpInt(8)
            }
        }
        midnight = col.text(getString(R.string.ends_after_midnight), R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)

        guests = col.input(getString(R.string.guests), (initial?.guests ?: draft.presetGuests.takeIf { bookingId == null })?.toString(), InputType.TYPE_CLASS_NUMBER)

        placesBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(placesBox)
        placesBox.text(getString(R.string.place), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        places = placesBox.chipGroup(single = false, required = false)
        check = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(check)

        notes = col.input(getString(R.string.field_notes_optional), initial?.notes, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 2)
        error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        save = col.button(getString(if (editing) R.string.save_changes else R.string.add_event), top = 16) { save() }
        if (editing) col.dangerButton(getString(R.string.remove_event)) { remove() }

        loadSpaces(initial?.spaceIds.orEmpty())
        updateMidnight()
        return scroll
    }

    private fun loadSpaces(selected: List<String>) {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            spaces = if (bookingId == null && draft.spaces.isNotEmpty()) draft.spaces else {
                (apiCall { c.adminApi.spaces() } as? ApiResult.Ok)?.value.orEmpty().also { if (bookingId == null) draft.spaces = it }
            }
            val halls = spaces.filterNot { it.isRooms }
            halls.forEach { s -> places.chip(s.name, s.id, checked = s.id in selected || (selected.isEmpty() && halls.size == 1)) }
            places.onChecked { recheck() }
            placesBox.isVisible = halls.isNotEmpty()
            recheck()
        }
    }

    private fun updateMidnight() {
        val s = start
        val e = end
        midnight.isVisible = s != null && e != null && !e.isAfter(s)
    }

    /** Live check, a moment after the last change. Clashes with this same booking are not counted. */
    private fun recheck() {
        updateMidnight()
        checkJob?.cancel()
        check.removeAllViews()
        val d = date ?: return
        val s = start ?: return
        val e = end ?: return
        val ids = places.checkedKeys
        if (ids.isEmpty()) return
        val c = requireContext().container
        checkJob = viewLifecycleOwner.lifecycleScope.launch {
            delay(300)
            check.text(getString(R.string.checking), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)
            val r = apiCall { c.adminApi.check(d.toString(), AdminUi.iso(s), AdminUi.iso(e), ids, bookingId) }
            check.removeAllViews()
            if (r is ApiResult.Ok) {
                if (r.value.free) check.note("✓ " + getString(R.string.free), top = 8)
                else showClashes(r.value.clashes)
            }
        }
    }

    private fun showClashes(list: List<Clash>) {
        check.removeAllViews()
        list.groupBy { it.spaceName }.forEach { (space, cs) ->
            val lines = cs.joinToString("\n") { AdminUi.clashLine(requireContext(), it) }
            check.note(getString(R.string.clash_title, space) + "\n" + lines, warn = true, top = 8)
        }
    }

    private fun build(): EventIn? {
        error.isVisible = false
        val d = date
        val s = start
        val e = end
        if (d == null) {
            dateField.error = getString(R.string.err_pick_date); return null
        }
        if (s == null || e == null || s == e) {
            endField.error = getString(R.string.err_pick_time); return null
        }
        val ids = places.checkedKeys
        if (placesBox.isVisible && ids.isEmpty()) {
            error.text = getString(R.string.err_pick_place); error.isVisible = true; return null
        }
        val type = types.checkedKey ?: "other"
        return EventIn(
            title = name.value.ifBlank { getString(AdminUi.eventType(type)) },
            eventType = type,
            eventDate = d.toString(),
            startTime = AdminUi.iso(s),
            endTime = AdminUi.iso(e),
            guests = guests.value.toIntOrNull(),
            notes = notes.value.ifBlank { null },
            spaceIds = ids,
        )
    }

    private fun save() {
        val ev = build() ?: return
        val booking = bookingId
        if (booking == null) {
            if (index >= 0 && index < draft.events.size) draft.events[index] = ev else draft.events += ev
            done()
            return
        }
        val c = requireContext().container
        save.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val id = eventId
            val r = apiCall { if (id == null) c.adminApi.addEvent(booking, ev) else c.adminApi.editEvent(booking, id, ev) }
            save.loading = false
            when (r) {
                is ApiResult.Ok -> done()
                is ApiResult.Err -> {
                    val clashes = AdminUi.clashes(r.error)
                    if (clashes.isNotEmpty()) showClashes(clashes) else {
                        error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true
                    }
                }
            }
        }
    }

    private fun remove() {
        requireContext().confirm(R.string.remove_event_q, R.string.remove_event_line, R.string.remove) {
            val booking = bookingId
            val id = eventId
            if (booking == null) {
                if (index in draft.events.indices) draft.events.removeAt(index)
                done()
                return@confirm
            }
            if (id == null) return@confirm
            val c = requireContext().container
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { c.adminApi.deleteEvent(booking, id) }) {
                    is ApiResult.Ok -> done()
                    is ApiResult.Err -> {
                        error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true
                    }
                }
            }
        }
    }

    private fun done() {
        parentFragmentManager.setFragmentResult(RESULT, bundleOf())
        dismiss()
    }

    companion object {
        const val RESULT = "event_sheet_changed"
        private const val ARG_BOOKING = "booking_id"
        private const val ARG_EVENT_ID = "event_id"
        private const val ARG_EVENT = "event"
        private const val ARG_INDEX = "index"
        private const val ARG_DATE = "date"

        fun forDraft(index: Int = -1) = EventSheet().apply { arguments = bundleOf(ARG_INDEX to index) }

        fun forBooking(bookingId: String, eventId: String? = null, event: EventIn? = null, date: String? = null) = EventSheet().apply {
            arguments = bundleOf(
                ARG_BOOKING to bookingId,
                ARG_EVENT_ID to eventId,
                ARG_EVENT to event?.let { EfJson.encodeToString(it) },
                ARG_DATE to date,
            )
        }
    }
}
