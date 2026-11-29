package `in`.loopax.ramiz.eventflow.feature.admin.bill

import android.content.Context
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
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputLayout
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.LineItemIn
import `in`.loopax.ramiz.eventflow.feature.admin.LineItemOut
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.math.BigDecimal
import java.math.RoundingMode

/** A22 Add / change one bill item: what, category, quantity × rate (with unit), GST, which event. */
class BillItemSheet : BottomSheetDialogFragment() {

    private val bookingId get() = requireArguments().getString(ARG_BOOKING)!!
    private val item: LineItemOut? get() = arguments?.getString(ARG_ITEM)?.let { runCatching { EfJson.decodeFromString(LineItemOut.serializer(), it) }.getOrNull() }

    private lateinit var category: ChipGroup
    private lateinit var description: TextInputLayout
    private lateinit var quantity: TextInputLayout
    private lateinit var unit: ChipGroup
    private lateinit var rate: TextInputLayout
    private var gst: ChipGroup? = null
    private lateinit var event: ChipGroup
    private lateinit var amountLine: TextView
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
        val cur = item
        col.text(getString(if (cur == null) R.string.add_to_bill else R.string.edit_item), R.style.TextAppearance_EventFlow_Title, bottom = 4)

        description = col.input(getString(R.string.what_is_it), cur?.description, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        category = col.chipGroup(single = true)
        AdminUi.CATEGORIES.forEach { c -> category.chip(getString(AdminUi.category(c)), c, checked = c == (cur?.category ?: "other")) }

        val nums = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(nums)
        quantity = nums.input(getString(R.string.quantity), cur?.let { i -> Money.parse(i.quantity).stripTrailingZeros().toPlainString() } ?: "1", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        rate = nums.input(getString(R.string.rate), cur?.let { i -> Money.parse(i.unitPrice).stripTrailingZeros().toPlainString() }, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        listOf(quantity, rate).forEachIndexed { i, f ->
            f.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, if (i == 0) 1f else 1.4f).apply {
                topMargin = ctx.dpInt(12)
                if (i == 0) marginEnd = ctx.dpInt(8)
            }
        }
        unit = col.chipGroup(single = true, required = false)
        UNITS.forEach { u -> unit.chip(unitLabel(ctx, u), u, checked = u == cur?.unit) }

        if (requireArguments().getBoolean(ARG_GST)) {
            col.text(getString(R.string.gst_percent), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
            val g = col.chipGroup(single = true)
            val current = cur?.taxRate?.let { r -> Money.parse(r).stripTrailingZeros().toPlainString() } ?: "18"
            listOf("0", "5", "12", "18", "28").forEach { r -> g.chip("$r%", r, checked = r == current) }
            g.onChecked { showAmount() }
            gst = g
        }

        val ids = requireArguments().getStringArray(ARG_EVENT_IDS).orEmpty()
        val names = requireArguments().getStringArray(ARG_EVENT_NAMES).orEmpty()
        val selected = cur?.eventId ?: requireArguments().getString(ARG_EVENT)
        val eventBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(eventBox)
        eventBox.text(getString(R.string.for_event), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
        event = eventBox.chipGroup(single = true)
        event.chip(getString(R.string.general), "", checked = selected == null)
        ids.forEachIndexed { i, id -> event.chip(names.getOrElse(i) { "" }, id, checked = id == selected) }
        eventBox.isVisible = ids.isNotEmpty()

        amountLine = col.text(null, R.style.TextAppearance_EventFlow_LabelLarge, top = 16)
        quantity.editText?.doAfterTextChanged { showAmount() }
        rate.editText?.doAfterTextChanged { showAmount() }
        showAmount()

        error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false
        save = col.button(getString(if (cur == null) R.string.add else R.string.save_changes), top = 16) { save() }
        if (cur != null) col.dangerButton(getString(R.string.delete_item)) { delete(cur.id) }
        return scroll
    }

    private fun amount(): BigDecimal? {
        val q = moneyInput(quantity.value).toBigDecimalOrNull() ?: return null
        val r = moneyInput(rate.value).toBigDecimalOrNull() ?: return null
        val base = q.multiply(r)
        val tax = gst?.checkedKey?.toBigDecimalOrNull() ?: BigDecimal.ZERO
        return base.add(base.multiply(tax).divide(BigDecimal(100))).setScale(2, RoundingMode.HALF_UP)
    }

    private fun showAmount() {
        amountLine.text = getString(R.string.amount_line, amount()?.let { Money.inr(it) } ?: "—")
    }

    private fun save() {
        error.isVisible = false
        if (description.value.isBlank()) {
            description.error = getString(R.string.err_description); return
        }
        val q = moneyInput(quantity.value).ifBlank { "1" }
        val r = moneyInput(rate.value)
        if (r.isBlank()) {
            rate.error = getString(R.string.err_amount); return
        }
        val body = LineItemIn(
            eventId = event.checkedKey?.ifBlank { null },
            category = category.checkedKey ?: "other",
            description = description.value,
            quantity = q,
            unit = unit.checkedKey,
            unitPrice = r,
            taxRate = gst?.checkedKey,
        )
        val c = requireContext().container
        save.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val existing = item
            val res = apiCall { if (existing == null) c.adminApi.addItem(bookingId, body) else c.adminApi.editItem(bookingId, existing.id, body) }
            save.loading = false
            when (res) {
                is ApiResult.Ok -> done()
                is ApiResult.Err -> {
                    error.text = ErrorText.of(requireContext(), res.error); error.isVisible = true
                }
            }
        }
    }

    private fun delete(itemId: String) {
        requireContext().confirm(getString(R.string.delete_item) + "?", description.value, getString(R.string.remove)) {
            val c = requireContext().container
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { c.adminApi.deleteItem(bookingId, itemId) }
                if (r is ApiResult.Ok && r.value.isSuccessful) done() else {
                    error.text = getString(R.string.err_unknown); error.isVisible = true
                }
            }
        }
    }

    private fun done() {
        parentFragmentManager.setFragmentResult(RESULT, bundleOf())
        dismiss()
    }

    companion object {
        const val RESULT = "bill_item_changed"
        private const val ARG_BOOKING = "booking_id"
        private const val ARG_ITEM = "item"
        private const val ARG_EVENT = "event_id"
        private const val ARG_EVENT_IDS = "event_ids"
        private const val ARG_EVENT_NAMES = "event_names"
        private const val ARG_GST = "gst"

        val UNITS = listOf("plate", "night", "room", "day", "item")

        fun unitLabel(ctx: Context, unit: String): String = when (unit) {
            "plate" -> ctx.getString(R.string.unit_plate)
            "night" -> ctx.getString(R.string.unit_night)
            "room" -> ctx.getString(R.string.unit_room)
            "day" -> ctx.getString(R.string.unit_day)
            "item" -> ctx.getString(R.string.unit_item)
            else -> unit
        }

        private fun args(booking: String, events: List<Pair<String, String>>, gst: Boolean) = bundleOf(
            ARG_BOOKING to booking,
            ARG_EVENT_IDS to events.map { it.first }.toTypedArray(),
            ARG_EVENT_NAMES to events.map { it.second }.toTypedArray(),
            ARG_GST to gst,
        )

        fun add(booking: String, eventId: String?, events: List<Pair<String, String>>, gst: Boolean) = BillItemSheet().apply {
            arguments = args(booking, events, gst).apply { putString(ARG_EVENT, eventId) }
        }

        fun edit(booking: String, item: LineItemOut, events: List<Pair<String, String>>, gst: Boolean) = BillItemSheet().apply {
            arguments = args(booking, events, gst).apply { putString(ARG_ITEM, EfJson.encodeToString(item)) }
        }
    }
}
