package `in`.loopax.ramiz.eventflow.feature.auth

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Outline
import android.os.Bundle
import android.view.View
import android.view.ViewOutlineProvider
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ImageBytes
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentWorkerPhotoBinding
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/** W03 Your photo: full-time workers register a live photo once (only their venue sees it). */
class WorkerPhotoFragment : Fragment(R.layout.fragment_worker_photo) {

    private val b by viewBinding(FragmentWorkerPhotoBinding::bind)
    private var capture: ImageCapture? = null
    private var shot: ByteArray? = null

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else showPermission(true)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        val ctx = requireContext()
        b.titleHi.text = Language.hindi(ctx, R.string.photo_title)
        b.titleHi.isVisible = Language.showSecond()
        b.shutterLabel.text = ctx.bilingual(R.string.click)
        b.retake.text = ctx.bilingual(R.string.retake)
        b.use.text = ctx.bilingual(R.string.use_this)

        b.oval.clipToOutline = true
        b.oval.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
        }
        // TextureView mode so the live picture can be clipped to the oval.
        b.preview.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        b.preview.scaleType = PreviewView.ScaleType.FILL_CENTER

        b.allow.setOnClickListener { askCamera.launch(Manifest.permission.CAMERA) }
        b.shutter.setOnClickListener { takePhoto() }
        b.retake.setOnClickListener { retake() }
        b.use.setOnClickListener { upload() }
        b.consent.setOnCheckedChangeListener { _, _ -> b.error.hideBanner() }

        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun showPermission(on: Boolean) {
        b.permissionBox.isVisible = on
        b.shutter.isEnabled = !on
    }

    private fun startCamera() {
        showPermission(false)
        val ctx = requireContext()
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            if (view == null) return@addListener
            try {
                val provider = future.get()
                val selector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) CameraSelector.DEFAULT_FRONT_CAMERA
                else CameraSelector.DEFAULT_BACK_CAMERA
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(b.preview.surfaceProvider) }
                val cap = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                provider.unbindAll()
                provider.bindToLifecycle(viewLifecycleOwner, selector, preview, cap)
                capture = cap
            } catch (e: Exception) {
                b.error.showBanner(getString(R.string.camera_failed))
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    private fun takePhoto() {
        val cap = capture ?: return
        val file = File(requireContext().cacheDir, "worker_photo.jpg")
        b.shutter.loading = true
        cap.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(requireContext()),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val bytes = ImageBytes.fromFile(file)
                        file.delete()
                        shot = bytes
                        b.shutter.loading = false
                        b.shot.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                        b.shot.isVisible = true
                        b.preview.isVisible = false
                        b.captureBox.isVisible = false
                        b.tips.isVisible = false
                        b.reviewBox.isVisible = true
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    b.shutter.loading = false
                    b.error.showBanner(getString(R.string.camera_failed))
                }
            })
    }

    private fun retake() {
        shot = null
        b.consent.isChecked = false
        b.shot.isVisible = false
        b.preview.isVisible = true
        b.captureBox.isVisible = true
        b.tips.isVisible = true
        b.reviewBox.isVisible = false
        b.error.hideBanner()
    }

    private fun upload() {
        val bytes = shot ?: return
        if (!b.consent.isChecked) {
            b.error.showBanner(getString(R.string.err_consent_needed))
            return
        }
        val c = requireContext().container
        b.use.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall {
                c.authFlowApi.workerPhoto(ImageBytes.part(bytes), "true".toRequestBody("text/plain".toMediaType()))
            }
            b.use.loading = false
            when (r) {
                is ApiResult.Ok -> AuthSession.go(findNavController(), AuthSession.nextForWorker(c, r.value))
                is ApiResult.Err -> b.error.showBanner(r.error)
            }
        }
    }
}
