package com.infinitebugs.ocrpen

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.SurfaceHolder
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.infinitebugs.ocrpen.camera.ResolutionChooser
import com.infinitebugs.ocrpen.camera.UvcCameraController
import com.infinitebugs.ocrpen.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.infinitebugs.ocrpen.speech.SpeechController
import com.infinitebugs.ocrpen.speech.VoiceChooser
import com.infinitebugs.ocrpen.speech.VoiceInfo

/**
 * The single screen of the app:
 *  live preview -> Capture -> still + recognized text -> Copy / Read aloud / Retake.
 */
class MainActivity : AppCompatActivity(), UvcCameraController.Events, SpeechController.Listener {

    private enum class StatusAction { NONE, ALLOW_CAMERA, OPEN_SETTINGS, RETRY }

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private var camera: UvcCameraController? = null
    private var speech: SpeechController? = null
    private val settings by lazy { SettingsStore(this) }

    private var deviceWaitingForCameraPermission: UsbDevice? = null
    private var cameraPermissionRequestInFlight = false
    private var capturing = false
    private var statusAction = StatusAction.NONE
    private var shownBitmap: Bitmap? = null

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            cameraPermissionRequestInFlight = false
            onCameraPermissionResult(granted)
        }

    // ---------------------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyInsets()
        applyOrientation()
        setUpPreviewSurface()
        setUpControls()
        observeState()
    }

    override fun onStart() {
        super.onStart()
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)) {
            viewModel.cameraStatus.value = CameraStatus.NO_USB_HOST
            return
        }
        startCamera()
    }

    /** (Re)starts watching for the camera, using the resolution saved in settings. */
    private fun startCamera() {
        camera?.stop()
        viewModel.cameraStatus.value = CameraStatus.NO_DEVICE
        capturing = false
        val controller = UvcCameraController(this)
        controller.preferredMode = ResolutionChooser.parse(settings.resolution)
        controller.bandwidthFix = settings.bandwidthFix
        camera = controller
        controller.start()
        binding.preview.holder.surface?.takeIf { it.isValid }?.let { controller.onSurfaceAvailable(it) }
    }

    override fun onStop() {
        super.onStop()
        camera?.stop()
        camera = null
        speech?.stop()
        capturing = false
    }

    override fun onDestroy() {
        super.onDestroy()
        speech?.shutdown()
        speech = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The activity is not recreated on rotation, so the camera keeps streaming. Just re-lay out.
        applyOrientation()
    }

    // ---------------------------------------------------------------------------------------------
    // Layout
    // ---------------------------------------------------------------------------------------------

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    /** Stacked in portrait, side by side in landscape. */
    private fun applyOrientation() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        binding.root.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        for (panel in listOf(binding.previewPanel, binding.controlsPanel)) {
            panel.layoutParams = LinearLayout.LayoutParams(
                if (landscape) 0 else ViewGroup.LayoutParams.MATCH_PARENT,
                if (landscape) ViewGroup.LayoutParams.MATCH_PARENT else 0,
                1f,
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Setup
    // ---------------------------------------------------------------------------------------------

    private fun setUpPreviewSurface() {
        binding.preview.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                camera?.onSurfaceAvailable(holder.surface)
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                camera?.onSurfaceDestroyed(holder.surface)
            }
        })
    }

    private fun setUpControls() {
        binding.captureButton.setOnClickListener { onCaptureClicked() }
        binding.retakeButton.setOnClickListener {
            speech?.stop()
            viewModel.retake()
        }
        binding.copyButton.setOnClickListener { copyText() }
        binding.speakButton.setOnClickListener { toggleSpeech() }
        binding.settingsButton.setOnClickListener { showSettingsMenu() }
        binding.statusAction.setOnClickListener { onStatusActionClicked() }
        binding.recognizedText.doAfterTextChanged { editable ->
            val value = editable?.toString().orEmpty()
            if (viewModel.text.value != value) viewModel.text.value = value
            updateTextButtons()
        }
    }

    private fun observeState() {
        viewModel.cameraStatus.observe(this) { render() }
        viewModel.phase.observe(this) { render() }
        viewModel.stillImage.observe(this) { render() }
        viewModel.quality.observe(this) { renderQualityNote() }
        viewModel.noTextFound.observe(this) { renderQualityNote() }
        viewModel.text.observe(this) { value ->
            if (binding.recognizedText.text?.toString() != value) {
                binding.recognizedText.setText(value)
                binding.recognizedText.setSelection(binding.recognizedText.text?.length ?: 0)
            }
            updateTextButtons()
        }
        viewModel.message.observe(this) { res ->
            if (res != null) {
                Toast.makeText(this, res, Toast.LENGTH_LONG).show()
                viewModel.consumeMessage()
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------------------------------

    private fun render() {
        val status = viewModel.cameraStatus.value ?: CameraStatus.NO_DEVICE
        val phase = viewModel.phase.value ?: Phase.LIVE
        val live = phase == Phase.LIVE
        val previewing = status == CameraStatus.PREVIEWING

        // Still image shown (covering the live preview) once a frame was captured.
        binding.stillImage.isVisible = !live
        val still = viewModel.stillImage.value
        if (shownBitmap !== still) {
            binding.stillImage.setImageBitmap(still)
            shownBitmap = still
        }
        binding.progress.isVisible = phase == Phase.PROCESSING

        // Status overlay: only while live and not yet streaming.
        val showStatus = live && !previewing
        binding.statusPanel.isVisible = showStatus
        if (showStatus) {
            binding.statusMessage.setText(statusMessage(status))
            statusAction = actionFor(status)
            val actionLabel = when (statusAction) {
                StatusAction.NONE -> null
                StatusAction.ALLOW_CAMERA -> R.string.action_allow
                StatusAction.OPEN_SETTINGS -> R.string.action_open_settings
                StatusAction.RETRY -> R.string.action_try_again
            }
            binding.statusAction.isVisible = actionLabel != null
            if (actionLabel != null) binding.statusAction.setText(actionLabel)
        }

        binding.captureButton.isVisible = live
        binding.captureButton.isEnabled = live && previewing && !capturing
        binding.retakeButton.isVisible = !live
        renderQualityNote()
        updateTextButtons()
    }

    @StringRes
    private fun statusMessage(status: CameraStatus): Int = when (status) {
        CameraStatus.NO_USB_HOST -> R.string.status_no_usb_host
        CameraStatus.NO_DEVICE -> R.string.status_no_camera
        CameraStatus.NEEDS_CAMERA_PERMISSION -> R.string.status_camera_permission_needed
        CameraStatus.CAMERA_PERMISSION_DENIED -> R.string.status_camera_permission_denied
        CameraStatus.WAITING_USB_PERMISSION -> R.string.status_waiting_usb_permission
        CameraStatus.CONNECTING, CameraStatus.PREVIEWING -> R.string.status_connecting
        CameraStatus.USB_PERMISSION_DENIED -> R.string.status_usb_permission_denied
        CameraStatus.BUSY -> R.string.status_camera_busy
        CameraStatus.ERROR -> R.string.status_camera_error
    }

    private fun actionFor(status: CameraStatus): StatusAction = when (status) {
        CameraStatus.NEEDS_CAMERA_PERMISSION -> StatusAction.ALLOW_CAMERA
        CameraStatus.CAMERA_PERMISSION_DENIED ->
            if (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                StatusAction.ALLOW_CAMERA
            } else {
                StatusAction.OPEN_SETTINGS
            }
        CameraStatus.USB_PERMISSION_DENIED, CameraStatus.BUSY, CameraStatus.ERROR -> StatusAction.RETRY
        else -> StatusAction.NONE
    }

    private fun renderQualityNote() {
        val phase = viewModel.phase.value ?: Phase.LIVE
        val note = viewModel.quality.value
        val view = binding.qualityNote
        when {
            phase == Phase.PROCESSING -> {
                view.setText(R.string.recognizing)
                view.isVisible = true
            }
            phase == Phase.CAPTURED && note != null -> {
                val lines = mutableListOf<String>()
                if (viewModel.noTextFound.value == true) lines += getString(R.string.text_no_text_found)
                val summary = StringBuilder(getString(R.string.quality_resolution, note.width, note.height))
                note.confidencePercent?.let {
                    summary.append(' ').append(getString(R.string.quality_confidence, it))
                }
                lines += summary.toString()
                if (note.lowResolution) lines += getString(R.string.quality_low_resolution)
                if (note.lowConfidence) lines += getString(R.string.quality_low_confidence)
                lines += getString(R.string.quality_check_text)
                view.text = lines.joinToString("\n")
                view.isVisible = true
            }
            else -> view.isVisible = false
        }
    }

    private fun updateTextButtons() {
        val hasText = binding.recognizedText.text?.isNotBlank() == true
        binding.copyButton.isEnabled = hasText
        binding.speakButton.isEnabled = hasText || speech?.isSpeaking == true
        binding.speakButton.setText(
            if (speech?.isSpeaking == true) R.string.btn_stop else R.string.btn_read_aloud,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // User actions
    // ---------------------------------------------------------------------------------------------

    private fun onCaptureClicked() {
        val controller = camera ?: return
        if (capturing ||
            viewModel.cameraStatus.value != CameraStatus.PREVIEWING ||
            viewModel.phase.value != Phase.LIVE
        ) {
            return
        }
        capturing = true
        binding.captureButton.isEnabled = false
        controller.captureFrame { frame ->
            capturing = false
            viewModel.onFrameCaptured(frame)
            render()
        }
    }

    private fun copyText() {
        val text = binding.recognizedText.text?.toString().orEmpty()
        if (text.isBlank()) {
            Toast.makeText(this, R.string.nothing_to_copy, Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        // Android 13+ shows its own confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun speechController(): SpeechController =
        speech ?: SpeechController(this, this).also {
            it.voiceName = settings.voiceName
            speech = it
        }

    private fun showSettingsMenu() {
        val fixState = getString(if (settings.bandwidthFix) R.string.state_on else R.string.state_off)
        val items = arrayOf(
            getString(R.string.settings_voice),
            getString(R.string.settings_resolution),
            getString(R.string.settings_bandwidth_fix, fixState),
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> openVoiceSettings()
                    1 -> openResolutionSettings()
                    else -> toggleBandwidthFix()
                }
            }
            .show()
    }

    /** Settings: lets the user pick the camera mode (higher reads small print better but may glitch). */
    private fun openResolutionSettings() {
        val modes = camera?.supportedModes.orEmpty()
        if (modes.isEmpty()) {
            Toast.makeText(this, R.string.resolution_no_camera, Toast.LENGTH_LONG).show()
            return
        }
        val choices = ResolutionChooser.choices(modes, getString(R.string.resolution_automatic))
        val saved = ResolutionChooser.parse(settings.resolution)
        var selected = ResolutionChooser.selectedIndex(choices, saved)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.resolution_title)
            .setSingleChoiceItems(choices.map { it.label }.toTypedArray(), selected) { _, which ->
                selected = which
            }
            .setPositiveButton(R.string.resolution_apply) { _, _ ->
                val mode = choices[selected].mode
                settings.resolution = ResolutionChooser.serialize(mode)
                // The mode is chosen when the camera opens, so reconnect with the new setting.
                startCamera()
                Toast.makeText(this, R.string.resolution_hint, Toast.LENGTH_LONG).show()
            }
            .setNegativeButton(R.string.voice_cancel, null)
            .show()
    }

    /** Settings: turns the USB bandwidth fix on or off and reconnects the camera. */
    private fun toggleBandwidthFix() {
        settings.bandwidthFix = !settings.bandwidthFix
        startCamera()
        Toast.makeText(this, R.string.bandwidth_fix_hint, Toast.LENGTH_LONG).show()
    }

    /** Settings: lets the user pick which installed English voice reads the text aloud. */
    private fun openVoiceSettings() {
        speechController().loadVoices { voices -> showVoiceDialog(voices) }
    }

    private fun showVoiceDialog(voices: List<VoiceInfo>) {
        if (isFinishing || isDestroyed) return
        val choices = VoiceChooser.choices(voices, getString(R.string.voice_default))
        if (choices.size == 1) {
            Toast.makeText(this, R.string.voice_none_found, Toast.LENGTH_LONG).show()
        }
        var selected = VoiceChooser.selectedIndex(choices, settings.voiceName)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.voice_title)
            .setSingleChoiceItems(choices.map { it.label }.toTypedArray(), selected) { _, which ->
                selected = which
            }
            .setPositiveButton(R.string.voice_use) { _, _ ->
                val name = choices[selected].name
                settings.voiceName = name
                val controller = speechController()
                controller.voiceName = name
                // Let the user hear the voice they just picked.
                controller.speak(getString(R.string.voice_sample))
            }
            .setNegativeButton(R.string.voice_cancel, null)
            .show()
    }

    private fun toggleSpeech() {
        val controller = speechController()
        if (controller.isSpeaking) {
            controller.stop()
            return
        }
        val text = binding.recognizedText.text?.toString().orEmpty()
        if (text.isBlank()) {
            Toast.makeText(this, R.string.nothing_to_read, Toast.LENGTH_SHORT).show()
            return
        }
        controller.speak(text)
    }

    private fun onStatusActionClicked() {
        when (statusAction) {
            StatusAction.NONE -> Unit
            StatusAction.ALLOW_CAMERA -> requestCameraPermission()
            StatusAction.OPEN_SETTINGS -> openAppSettings()
            StatusAction.RETRY -> {
                val controller = camera
                if (controller != null) {
                    viewModel.cameraStatus.value = CameraStatus.CONNECTING
                    controller.retry()
                }
            }
        }
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.status_camera_permission_denied, Toast.LENGTH_LONG).show()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Camera permission (Android requires it before any app may open a USB video device)
    // ---------------------------------------------------------------------------------------------

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun requestCameraPermission() {
        if (cameraPermissionRequestInFlight) return
        cameraPermissionRequestInFlight = true
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun onCameraPermissionResult(granted: Boolean) {
        val device = deviceWaitingForCameraPermission
        if (granted && device != null) {
            deviceWaitingForCameraPermission = null
            connect(device)
        } else if (!granted) {
            viewModel.cameraStatus.value = CameraStatus.CAMERA_PERMISSION_DENIED
        }
    }

    private fun connect(device: UsbDevice) {
        val controller = camera ?: return
        val hasUsbPermission = try {
            getSystemService(UsbManager::class.java).hasPermission(device)
        } catch (e: Exception) {
            false
        }
        viewModel.cameraStatus.value =
            if (hasUsbPermission) CameraStatus.CONNECTING else CameraStatus.WAITING_USB_PERMISSION
        controller.selectDevice(device)
    }

    // ---------------------------------------------------------------------------------------------
    // UvcCameraController.Events
    // ---------------------------------------------------------------------------------------------

    override fun onDeviceAttached(device: UsbDevice) {
        if (hasCameraPermission()) {
            connect(device)
        } else {
            deviceWaitingForCameraPermission = device
            viewModel.cameraStatus.value = CameraStatus.NEEDS_CAMERA_PERMISSION
            requestCameraPermission()
        }
    }

    override fun onPreviewStarted(width: Int, height: Int) {
        binding.preview.setAspectRatio(width, height)
        viewModel.cameraStatus.value = CameraStatus.PREVIEWING
    }

    override fun onUsbPermissionDenied() {
        viewModel.cameraStatus.value = CameraStatus.USB_PERMISSION_DENIED
    }

    override fun onCameraClosed() {
        // The stream ended. If the endoscope was unplugged, onDeviceDetached follows right away and
        // shows "No USB camera". If it is still attached, offer Try again instead of a dead end.
        if (viewModel.cameraStatus.value == CameraStatus.PREVIEWING) {
            viewModel.cameraStatus.value = CameraStatus.ERROR
        }
    }

    override fun onDeviceDetached() {
        deviceWaitingForCameraPermission = null
        viewModel.cameraStatus.value = CameraStatus.NO_DEVICE
    }

    override fun onModeFallback() {
        // The saved mode did not work; stop retrying it on every start.
        settings.resolution = null
        Toast.makeText(this, R.string.resolution_fallback, Toast.LENGTH_LONG).show()
    }

    override fun onCameraError(busy: Boolean) {
        viewModel.cameraStatus.value = if (busy) CameraStatus.BUSY else CameraStatus.ERROR
    }

    // ---------------------------------------------------------------------------------------------
    // SpeechController.Listener
    // ---------------------------------------------------------------------------------------------

    override fun onSpeakingChanged(speaking: Boolean) {
        updateTextButtons()
    }

    override fun onProblem(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        updateTextButtons()
    }
}
