package `in`.loopax.ramiz.eventflow.feature.admin.bill

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import `in`.loopax.ramiz.eventflow.BuildConfig
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.PaymentOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * A25 Documents: invoice, receipts and the booking letter, made by the server from the bill.
 * Shown as pages here (PdfRenderer), sent on WhatsApp as a link, shared as a file, saved, printed.
 */
class DocumentsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var payments: List<PaymentOut> = emptyList()
    private var receipt: String? = null
    private var job: Job? = null
    private lateinit var pages: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var picker: LinearLayout

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.documents))
        receipt = arguments?.getString(ARG_PAYMENT)
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            if (AdminSession.canSeeMoney) {
                (apiCall { c.adminApi.bill(id) } as? ApiResult.Ok)?.value?.let {
                    payments = it.payments.filterNot { p -> p.voided }
                    b.bar.setUp(this@DocumentsFragment, getString(R.string.documents), "${it.title} · ${it.ref}")
                }
            }
            build()
            b.state.showContent()
        }
    }

    private fun build() {
        val col = b.content
        col.removeAllViews()
        val kinds = col.chipGroup(single = true, top = 0)
        val money = AdminSession.canSeeMoney
        val first = when {
            receipt != null && money -> "receipt"
            money -> "invoice"
            else -> "confirmation"
        }
        if (money) kinds.chip(getString(R.string.doc_invoice), "invoice", first == "invoice")
        if (money) kinds.chip(getString(R.string.doc_receipts), "receipt", first == "receipt")
        kinds.chip(getString(R.string.doc_letter), "confirmation", first == "confirmation")
        picker = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(picker)
        actions = col.row(top = 12)
        pages = col.padCard(top = 12)
        col.text(getString(R.string.doc_note), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
        kinds.onChecked { show(kinds.checkedKey ?: "confirmation") }
        show(first)
    }

    private fun show(kind: String) {
        picker.removeAllViews()
        if (kind == "receipt") {
            if (payments.isEmpty()) {
                actions.removeAllViews()
                pages.removeAllViews()
                pages.text(getString(R.string.no_receipts), R.style.TextAppearance_EventFlow_Body_Secondary)
                return
            }
            if (receipt == null || payments.none { it.id == receipt }) receipt = payments.maxByOrNull { it.paidOn }?.id
            val list = picker.listCard(top = 12)
            payments.sortedByDescending { it.paidOn }.forEach { p ->
                list.addRow(
                    if (p.id == receipt) R.drawable.ic_check_circle else R.drawable.ic_receipt,
                    getString(R.string.receipt_no, p.receiptNo),
                    listOfNotNull(getString(AdminUi.payKind(p.kind)), Dates.parseDate(p.paidOn)?.let(Dates::dayShort)).joinToString(" · "),
                    end = Money.inr(p.amount), chevron = false,
                ) {
                    receipt = p.id
                    show("receipt")
                }
            }
        }
        val path = when (kind) {
            "invoice" -> "admin/bookings/$id/invoice.pdf"
            "receipt" -> "admin/bookings/$id/payments/$receipt/receipt.pdf"
            else -> "admin/bookings/$id/confirmation.pdf"
        }
        val name = "$kind-${if (kind == "receipt") receipt else id}.pdf"
        load(kind, path, name)
    }

    private fun load(kind: String, path: String, name: String) {
        job?.cancel()
        actions.removeAllViews()
        pages.removeAllViews()
        pages.text(getString(R.string.checking), R.style.TextAppearance_EventFlow_Label_Secondary)
        val ctx = requireContext()
        val width = resources.displayMetrics.widthPixels - ctx.dpInt(72)
        job = viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { download(ctx, path, name) }
            val file = when (r) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    pages.removeAllViews()
                    pages.text(getString(R.string.err_unknown), R.style.TextAppearance_EventFlow_Body_Secondary)
                    b.root.showError(r.error)
                    return@launch
                }
            }
            val bitmaps = withContext(Dispatchers.IO) { runCatching { render(file, width) }.getOrDefault(emptyList()) }
            pages.removeAllViews()
            bitmaps.forEachIndexed { i, bm ->
                val iv = ImageView(ctx)
                iv.adjustViewBounds = true
                iv.setImageBitmap(bm)
                iv.contentDescription = "${getString(R.string.documents)} ${i + 1}"
                pages.addView(iv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (i > 0) topMargin = ctx.dpInt(12)
                })
            }
            actions.button(getString(R.string.whatsapp), icon = R.drawable.ic_chat) { whatsapp(kind) }
            actions.button(getString(R.string.download), BrandButton.Role.OUTLINE, R.drawable.ic_download) { save(file) }
            actions.button(getString(R.string.print), BrandButton.Role.OUTLINE, R.drawable.ic_print) { print(file) }
            actions.button("", BrandButton.Role.OUTLINE, R.drawable.ic_share) { share(file) }.apply {
                contentDescription = getString(R.string.action_share_whatsapp)
                iconPadding = 0
                (layoutParams as LinearLayout.LayoutParams).weight = 0.5f
            }
        }
    }

    /** GET the PDF with the signed-in client into the cache. Errors come back as ApiError. */
    private suspend fun download(ctx: Context, path: String, name: String): File = withContext(Dispatchers.IO) {
        val c = ctx.container
        val url = c.api.retrofit.baseUrl().resolve(path) ?: throw IllegalStateException("bad url")
        val dir = File(ctx.cacheDir, "docs").apply { mkdirs() }
        val out = File(dir, name)
        c.api.httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
            if (!res.isSuccessful) throw ApiError.from(res.code, res.body)
            (res.body ?: throw ApiError.from(res.code, null as String?)).byteStream().use { input -> FileOutputStream(out).use { input.copyTo(it) } }
        }
        out
    }

    private fun render(file: File, width: Int): List<Bitmap> {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return PdfRenderer(pfd).use { r ->
            (0 until minOf(r.pageCount, MAX_PAGES)).map { i ->
                r.openPage(i).use { page ->
                    val h = (width.toFloat() * page.height / page.width).toInt()
                    val bm = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
                    bm.eraseColor(Color.WHITE)
                    page.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bm
                }
            }
        }
    }

    private fun whatsapp(kind: String) {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.share(id, kind, receipt.takeIf { kind == "receipt" }) }) {
                is ApiResult.Ok -> AdminUi.whatsapp(requireContext(), r.value.whatsappUrl)
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    private fun share(file: File) {
        val ctx = requireContext()
        val uri = FileProvider.getUriForFile(ctx, "${BuildConfig.APPLICATION_ID}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        AdminUi.open(ctx, Intent.createChooser(send, file.name))
    }

    /** Downloads folder on Android 10+; the app's own Downloads folder before that (no permission needed). */
    private fun save(file: File) {
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                        }
                        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
                        ctx.contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { it.copyTo(out) } }
                    } else {
                        val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: error("no dir")
                        file.copyTo(File(dir, file.name), overwrite = true)
                    }
                }.isSuccess
            }
            if (ok) showSaved(getString(R.string.saved_to_downloads)) else b.root.showError(getString(R.string.err_unknown))
        }
    }

    private fun print(file: File) {
        val ctx = requireContext()
        val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print(file.nameWithoutExtension, object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?, newAttributes: PrintAttributes, cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback, extras: Bundle?,
            ) {
                if (cancellationSignal?.isCanceled == true) return callback.onLayoutCancelled()
                callback.onLayoutFinished(PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }

            override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal?, callback: WriteResultCallback) {
                try {
                    FileInputStream(file).use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }, null)
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_PAYMENT = "payment_id"
        private const val MAX_PAGES = 8
    }
}
