package com.infinitebugs.ocrpen.camera

import android.hardware.usb.UsbDevice
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import com.herohan.uvcapp.CameraException
import com.herohan.uvcapp.CameraHelper
import com.herohan.uvcapp.ICameraHelper
import com.serenegiant.usb.IFrameCallback
import com.serenegiant.usb.UVCCamera
import com.serenegiant.usb.UVCParam
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Wraps the UVCAndroid library: finds a USB camera, asks for USB permission, opens it, streams the
 * preview to a Surface, and hands out single frames on request.
 *
 * Every library call is guarded so that a misbehaving device (unplugged mid-stream, busy, odd
 * descriptors) results in an [Events] callback instead of a crash. [Events] are always delivered on
 * the main thread.
 */
class UvcCameraController(private val events: Events) {

    interface Events {
        /** A UVC device was found. The owner decides when to call [selectDevice]. */
        fun onDeviceAttached(device: UsbDevice)

        /** The preview is running. [width] and [height] are the frame size in pixels. */
        fun onPreviewStarted(width: Int, height: Int)

        /** The user refused the USB permission dialog. */
        fun onUsbPermissionDenied()

        /** The camera stopped streaming (usually because it was unplugged). */
        fun onCameraClosed()

        /** The device was unplugged. */
        fun onDeviceDetached()

        /** The camera could not be opened. [busy] is true if another app is holding it. */
        fun onCameraError(busy: Boolean)

        /**
         * The user's chosen mode could not be used, so the controller switched to the default mode.
         * The owner should forget the saved choice and tell the user.
         */
        fun onModeFallback()
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private var helper: ICameraHelper? = null
    private var currentDevice: UsbDevice? = null
    private var surface: Surface? = null
    private var attachedSurface: Surface? = null
    @Volatile private var cameraOpen = false
    @Volatile private var previewWidth = 0
    @Volatile private var previewHeight = 0

    /** Set after an open failure so that "Try again" falls back to the library's default mode. */
    private var useDefaultSize = false

    /**
     * The mode the user asked for in settings, or null for the library's default (640x480).
     * Set before [start]; changing it takes effect the next time the camera is opened.
     */
    var preferredMode: SizeOption? = null

    /**
     * Ask the UVC library to recalculate the USB bandwidth it requests. Helps cameras that send
     * uncompressed video and report a wrong bandwidth, which shows up as a torn or shifted picture.
     * The library already does this by itself on MediaTek phones.
     */
    var bandwidthFix = false

    /** Modes the connected camera offers; empty until the camera has been opened. */
    var supportedModes: List<SizeOption> = emptyList()
        private set

    private val pendingCapture = AtomicReference<CaptureRequest?>(null)

    // ---------------------------------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------------------------------

    /** Starts watching for USB cameras. Call from onStart. */
    fun start() {
        if (helper != null) return
        try {
            val newHelper = CameraHelper()
            helper = newHelper
            newHelper.setStateCallback(stateCallback)
        } catch (t: Throwable) {
            // Includes UnsatisfiedLinkError if the native library cannot load on this device.
            Log.e(TAG, "start failed", t)
            helper = null
            events.onCameraError(false)
        }
    }

    /** Releases the camera and the USB watcher. Call from onStop. Safe to call twice. */
    fun stop() {
        cancelCapture(notify = false)
        val current = helper ?: return
        helper = null
        cameraOpen = false
        attachedSurface?.let { runCatching { current.removeSurface(it) } }
        attachedSurface = null
        runCatching { current.release() }
        currentDevice = null
    }

    // ---------------------------------------------------------------------------------------------
    // Device selection
    // ---------------------------------------------------------------------------------------------

    /** Asks for USB permission if needed, then opens [device]. */
    fun selectDevice(device: UsbDevice) {
        currentDevice = device
        try {
            helper?.selectDevice(device)
        } catch (t: Throwable) {
            Log.e(TAG, "selectDevice failed", t)
            events.onCameraError(false)
        }
    }

    /** Tries the last device again (after a denied permission or an open error). */
    fun retry() {
        currentDevice?.let { selectDevice(it) }
    }

    // ---------------------------------------------------------------------------------------------
    // Preview surface
    // ---------------------------------------------------------------------------------------------

    fun onSurfaceAvailable(newSurface: Surface) {
        surface = newSurface
        attachSurfaceIfReady()
    }

    fun onSurfaceDestroyed(oldSurface: Surface) {
        if (attachedSurface === oldSurface) {
            helper?.let { runCatching { it.removeSurface(oldSurface) } }
            attachedSurface = null
        }
        if (surface === oldSurface) surface = null
    }

    private fun attachSurfaceIfReady() {
        val h = helper ?: return
        val s = surface ?: return
        if (!cameraOpen || attachedSurface === s || !s.isValid) return
        try {
            h.addSurface(s, false)
            attachedSurface = s
        } catch (t: Throwable) {
            Log.e(TAG, "addSurface failed", t)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Capturing a frame
    // ---------------------------------------------------------------------------------------------

    /**
     * Grabs the next frame from the stream. [callback] runs on the main thread with the frame, or
     * with null if no frame arrived within [timeoutMs] or the camera went away.
     */
    fun captureFrame(timeoutMs: Long = CAPTURE_TIMEOUT_MS, callback: (Nv21Frame?) -> Unit) {
        if (!cameraOpen || previewWidth <= 0 || previewHeight <= 0) {
            callback(null)
            return
        }
        val request = CaptureRequest(callback)
        if (!pendingCapture.compareAndSet(null, request)) {
            callback(null) // A capture is already waiting for its frame.
            return
        }
        mainHandler.postDelayed({
            pendingCapture.compareAndSet(request, null)
            request.complete(null)
        }, timeoutMs)
    }

    private fun cancelCapture(notify: Boolean) {
        val request = pendingCapture.getAndSet(null) ?: return
        if (notify) request.complete(null) else request.discard()
    }

    /** Called by the library on its own thread for every frame; only copies when a capture waits. */
    private val frameCallback = IFrameCallback { buffer ->
        val request = pendingCapture.getAndSet(null) ?: return@IFrameCallback
        val width = previewWidth
        val height = previewHeight
        val expected = Nv21Frame.expectedSize(width, height)
        if (buffer == null || width <= 0 || height <= 0 || buffer.remaining() < expected) {
            request.complete(null)
            return@IFrameCallback
        }
        val bytes = ByteArray(expected)
        buffer.duplicate().get(bytes)
        request.complete(Nv21Frame(bytes, width, height))
    }

    private inner class CaptureRequest(private val callback: (Nv21Frame?) -> Unit) {
        private val finished = AtomicBoolean(false)

        fun complete(frame: Nv21Frame?) {
            if (finished.compareAndSet(false, true)) {
                mainHandler.post { callback(frame) }
            }
        }

        fun discard() {
            finished.set(true)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Library callbacks (all delivered on the main thread by the library)
    // ---------------------------------------------------------------------------------------------

    private val stateCallback = object : ICameraHelper.StateCallback {
        override fun onAttach(device: UsbDevice?) {
            if (helper == null || device == null) return
            events.onDeviceAttached(device)
        }

        override fun onDeviceOpen(device: UsbDevice?, isFirstOpen: Boolean) {
            if (helper == null) return
            openCamera()
        }

        override fun onCameraOpen(device: UsbDevice?) {
            if (helper == null) return
            startPreview()
        }

        override fun onCameraClose(device: UsbDevice?) {
            if (helper == null) return
            handleCameraClosed()
        }

        override fun onDeviceClose(device: UsbDevice?) {
            // Nothing to do: onCameraClose already covered it.
        }

        override fun onDetach(device: UsbDevice?) {
            if (helper == null) return
            handleCameraClosed()
            if (currentDevice == null || device == null || currentDevice == device) {
                currentDevice = null
                events.onDeviceDetached()
            }
        }

        override fun onCancel(device: UsbDevice?) {
            if (helper == null) return
            events.onUsbPermissionDenied()
        }

        override fun onError(device: UsbDevice?, e: CameraException?) {
            if (helper == null) return
            Log.e(TAG, "camera error: $e")
            val busy = e?.code == CameraException.CAMERA_OPEN_ERROR_BUSY
            // Another app holding the camera says nothing about the chosen mode, so keep the choice.
            if (!busy) fallBackToDefaultMode()
            // The camera is not streaming any more (bug fix): forget it so Try again starts cleanly.
            resetStreamState()
            events.onCameraError(busy)
        }
    }

    private fun openCamera() {
        val h = helper ?: return
        try {
            val sizes = h.supportedSizeList.orEmpty()
            val modes = sizes.map { SizeOption(it.type, it.width, it.height) }
            supportedModes = modes
            val index = if (useDefaultSize) null else ResolutionChooser.indexOf(modes, preferredMode)
            val quirks = if (bandwidthFix) {
                UVCCamera.UVC_QUIRK_FIX_BANDWIDTH
            } else {
                UVCCamera.getRecommendedPlatformQuirks()
            }
            val size = index?.let { sizes[it] }
            Log.i(TAG, "opening camera at ${size ?: "default mode"}, quirks=0x${quirks.toString(16)}")
            h.openCamera(UVCParam(size, quirks))
        } catch (t: Throwable) {
            Log.e(TAG, "openCamera failed", t)
            fallBackToDefaultMode()
            events.onCameraError(false)
        }
    }

    private fun startPreview() {
        val h = helper ?: return
        try {
            h.startPreview()
            val size = h.previewSize
            previewWidth = size?.width?.takeIf { it > 0 } ?: UVCCamera.DEFAULT_PREVIEW_WIDTH
            previewHeight = size?.height?.takeIf { it > 0 } ?: UVCCamera.DEFAULT_PREVIEW_HEIGHT
            cameraOpen = true
            events.onPreviewStarted(previewWidth, previewHeight)
            attachSurfaceIfReady()
            h.setFrameCallback(frameCallback, UVCCamera.PIXEL_FORMAT_NV21)
        } catch (t: Throwable) {
            Log.e(TAG, "startPreview failed", t)
            fallBackToDefaultMode()
            resetStreamState()
            events.onCameraError(false)
        }
    }

    /** Switches to the library's default mode after the chosen mode failed, and tells the owner once. */
    private fun fallBackToDefaultMode() {
        if (useDefaultSize) return
        useDefaultSize = true
        if (preferredMode != null) events.onModeFallback()
    }

    /** Marks the stream as stopped: detaches the surface and fails any waiting capture. */
    private fun resetStreamState() {
        cameraOpen = false
        attachedSurface?.let { s -> helper?.let { runCatching { it.removeSurface(s) } } }
        attachedSurface = null
        cancelCapture(notify = true)
    }

    private fun handleCameraClosed() {
        val wasOpen = cameraOpen
        resetStreamState()
        if (wasOpen) events.onCameraClosed()
    }

    private companion object {
        const val TAG = "UvcCameraController"
        const val CAPTURE_TIMEOUT_MS = 3000L
    }
}
