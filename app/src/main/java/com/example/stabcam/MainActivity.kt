
package com.example.stabcam

import android.Manifest
import android.content.ContentValues
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.MediaStore
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat

import java.text.SimpleDateFormat
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val yellow = 0xFFFFCC00.toInt()

    // UI
    private lateinit var previewView: PreviewView
    private lateinit var previewHolder: FrameLayout
    private lateinit var statusText: TextView
    private lateinit var focusRing: View
    private lateinit var flashChip: TextView
    private lateinit var stabChip: TextView
    private lateinit var photoLabel: TextView
    private lateinit var videoLabel: TextView
    private lateinit var bottomBar: LinearLayout
    private lateinit var shutterButton: FrameLayout
    private lateinit var shutterInner: View
    private lateinit var flipButton: TextView
    private lateinit var zoom1: TextView
    private lateinit var zoom2: TextView

    // Kamera
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null

    // Pengaturan
    private var useFront = false
    private var isVideoMode = false
    private var stabWanted = true
    private var flashState = 0

    private lateinit var scaleDetector: ScaleGestureDetector
    private lateinit var tapDetector: GestureDetector

    private val shutterFill = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.WHITE)
    }

    private val permissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) {
            if (hasCameraPermission()) {
                startCamera()
            } else {
                toast("Izin kamera dibutuhkan")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestedOrientation =
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        buildUi()

        if (hasCameraPermission()) {
            startCamera()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.RECORD_AUDIO
                )
            )
        }
    }

    // ================= UI =================

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun roundBg(
        color: Int,
        radiusDp: Int
    ): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun makeChip(label: String): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(
                dp(14), dp(8), dp(14), dp(8)
            )
            background = roundBg(
                0x66333333, 18
            )
        }

    private fun makeModeLabel(label: String): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.1f
            setPadding(
                dp(18), dp(8), dp(18), dp(8)
            )
        }

    private fun buildUi() {

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        previewView = PreviewView(this).apply {
            scaleType =
                PreviewView.ScaleType.FILL_CENTER
        }

        statusText = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(
                dp(12), dp(6), dp(12), dp(6)
            )
            background = roundBg(
                0x88000000.toInt(), 12
            )
        }

        zoom1 = makeChip("1×").apply {
            setOnClickListener {
                setZoom(1f)
            }
        }

        zoom2 = makeChip("2×").apply {
            setOnClickListener {
                setZoom(2f)
            }
        }

        val zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(zoom1)

            addView(
                zoom2,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(10)
                }
            )
        }

        focusRing = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), yellow)
                setColor(Color.TRANSPARENT)
            }
            visibility = View.GONE
        }

        previewHolder = FrameLayout(this).apply {

            addView(
                previewView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            addView(
                statusText,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply {
                    topMargin = dp(10)
                }
            )

            addView(
                zoomRow,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ).apply {
                    bottomMargin = dp(14)
                }
            )

            addView(
                focusRing,
                FrameLayout.LayoutParams(
                    dp(70), dp(70)
                )
            )
        }

        root.addView(
            previewHolder,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        // Pinch zoom
        scaleDetector = ScaleGestureDetector(
            this,
            object :
                ScaleGestureDetector.SimpleOnScaleGestureListener() {

                override fun onScale(
                    detector: ScaleGestureDetector
                ): Boolean {

                    val cam = camera ?: return true
                    val z = cam.cameraInfo.zoomState.value
                        ?: return true

                    val ratio = (
                        z.zoomRatio * detector.scaleFactor
                    ).coerceIn(
                        z.minZoomRatio,
                        z.maxZoomRatio
                    )

                    cam.cameraControl.setZoomRatio(ratio)
                    return true
                }
            }
        )

        // Tap autofocus
        tapDetector = GestureDetector(
            this,
            object :
                GestureDetector.SimpleOnGestureListener() {

                override fun onDown(e: MotionEvent): Boolean =
                    true

                override fun onSingleTapUp(
                    e: MotionEvent
                ): Boolean {
                    focusAt(e.x, e.y)
                    return true
                }
            }
        )

        previewView.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            tapDetector.onTouchEvent(event)
            true
        }

        // Top bar
        flashChip = makeChip("⚡ Off").apply {
            setOnClickListener {
                cycleFlash()
            }
        }

        stabChip = makeChip("STAB ON").apply {
            setOnClickListener {
                if (recording == null) {
                    stabWanted = !stabWanted
                    updateStabChip()
                    bindCamera()
                }
            }
        }

        val topBar = FrameLayout(this).apply {

            addView(
                flashChip,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.START or Gravity.CENTER_VERTICAL
                ).apply {
                    marginStart = dp(16)
                }
            )

            addView(
                stabChip,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END or Gravity.CENTER_VERTICAL
                ).apply {
                    marginEnd = dp(16)
                }
            )
        }

        root.addView(
            topBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(56),
                Gravity.TOP
            )
        )

        // Bottom bar
        photoLabel = makeModeLabel("FOTO").apply {
            setOnClickListener {
                setMode(false)
            }
        }

        videoLabel = makeModeLabel("VIDEO").apply {
            setOnClickListener {
                setMode(true)
            }
        }

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(photoLabel)
            addView(videoLabel)
        }

        shutterInner = View(this).apply {
            background = shutterFill
        }

        shutterButton = FrameLayout(this).apply {

            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(4), Color.WHITE)
                setColor(Color.TRANSPARENT)
            }

            addView(
                shutterInner,
                FrameLayout.LayoutParams(
                    dp(62), dp(62), Gravity.CENTER
                )
            )

            setOnClickListener {
                if (isVideoMode) {
                    toggleRecording()
                } else {
                    takePhoto()
                }
            }
        }

        flipButton = TextView(this).apply {
            text = "⟲"
            setTextColor(Color.WHITE)
            textSize = 24f
            gravity = Gravity.CENTER
            background = roundBg(
                0x66333333, 26
            )

            setOnClickListener {
                if (recording == null) {
                    useFront = !useFront
                    bindCamera()
                }
            }
        }

        val shutterRow = FrameLayout(this).apply {

            addView(
                shutterButton,
                FrameLayout.LayoutParams(
                    dp(78), dp(78), Gravity.CENTER
                )
            )

            addView(
                flipButton,
                FrameLayout.LayoutParams(
                    dp(52), dp(52),
                    Gravity.END or Gravity.CENTER_VERTICAL
                ).apply {
                    marginEnd = dp(32)
                }
            )
        }

        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL

            setPadding(
                0, dp(8), 0, dp(20)
            )

            addView(
                modeRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            addView(
                shutterRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(96)
                )
            )
        }

        root.addView(
            bottomBar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        setContentView(root)

        updateModeUi()
        updateStabChip()
        updateFlashUi()
    }

    private fun applyPreviewSize() {

        val w = resources.displayMetrics.widthPixels

        val h = if (isVideoMode) {
            w * 16 / 9
        } else {
            w * 4 / 3
        }

        previewHolder.layoutParams =
            FrameLayout.LayoutParams(
                w, h, Gravity.TOP
            ).apply {
                topMargin = dp(56)
            }
    }

    private fun updateModeUi() {

        photoLabel.setTextColor(
            if (!isVideoMode) yellow else Color.WHITE
        )

        videoLabel.setTextColor(
            if (isVideoMode) yellow else Color.WHITE
        )

        shutterFill.setColor(
            if (isVideoMode) {
                Color.parseColor("#FF3B30")
            } else {
                Color.WHITE
            }
        )

        stabChip.visibility =
            if (isVideoMode) View.VISIBLE else View.INVISIBLE

        statusText.visibility =
            if (isVideoMode) View.VISIBLE else View.GONE

        bottomBar.setBackgroundColor(
            if (isVideoMode) {
                0x99000000.toInt()
            } else {
                Color.BLACK
            }
        )

        applyPreviewSize()
    }

    private fun updateStabChip() {
        stabChip.text =
            if (stabWanted) "STAB ON" else "STAB OFF"

        stabChip.setTextColor(
            if (stabWanted) yellow else Color.WHITE
        )
    }

    private fun updateFlashUi() {

        flashChip.text = when (flashState) {
            0 -> "⚡ Off"
            1 -> "⚡ Auto"
            else -> "⚡ On"
        }

        flashChip.setTextColor(
            if (flashState == 2) yellow else Color.WHITE
        )
    }

    private fun setControlsLocked(locked: Boolean) {

        val a = if (locked) 0.4f else 1f

        flipButton.isEnabled = !locked
        flipButton.alpha = a

        photoLabel.isEnabled = !locked
        videoLabel.isEnabled = !locked

        photoLabel.alpha = a
        videoLabel.alpha = a

        stabChip.isEnabled = !locked
        stabChip.alpha = a
    }

    private fun toast(msg: String) {
        Toast.makeText(
            this,
            msg,
            Toast.LENGTH_SHORT
        ).show()
    }

    // ================= CAMERA =================

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {

        val future =
            ProcessCameraProvider.getInstance(this)

        future.addListener(
            {
                cameraProvider = future.get()
                bindCamera()
            },
            ContextCompat.getMainExecutor(this)
        )
    }

    private fun flashMode(): Int =
        when (flashState) {
            1 -> ImageCapture.FLASH_MODE_AUTO
            2 -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }

    // ================= STABILIZER ENGINE =================

    private fun bindCamera() {

        val provider = cameraProvider ?: return

        val selector =
            if (useFront) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

        try {

            val info = provider.getCameraInfo(selector)

            val ratio =
                if (isVideoMode) {
                    AspectRatioStrategy
                        .RATIO_16_9_FALLBACK_AUTO_STRATEGY
                } else {
                    AspectRatioStrategy
                        .RATIO_4_3_FALLBACK_AUTO_STRATEGY
                }

            val resolution =
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(ratio)
                    .build()

            provider.unbindAll()

            if (isVideoMode) {

                // Check actual device stabilization support
                val previewSupported =
                    Preview.getPreviewCapabilities(info)
                        .isStabilizationSupported

                val videoSupported =
                    Recorder.getVideoCapabilities(info)
                        .isStabilizationSupported

                val usePreviewStab =
                    stabWanted && previewSupported

                val useVideoStab =
                    stabWanted &&
                    !previewSupported &&
                    videoSupported

                // Preview
                val previewBuilder =
                    Preview.Builder()
                        .setResolutionSelector(resolution)

                if (usePreviewStab) {
                    // Stabilizes preview AND video recording
                    previewBuilder
                        .setPreviewStabilizationEnabled(true)
                }

                val preview = previewBuilder.build().also {
                    it.setSurfaceProvider(
                        previewView.surfaceProvider
                    )
                }

                // Recorder: Full HD
                val recorder =
                    Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.from(
                                Quality.FHD,
                                FallbackStrategy
                                    .lowerQualityOrHigherThan(
                                        Quality.FHD
                                    )
                            )
                        )
                        .build()

                // Video capture
                val videoBuilder =
                    VideoCapture.Builder(recorder)

                if (useVideoStab) {
                    videoBuilder
                        .setVideoStabilizationEnabled(true)
                }

                val capture = videoBuilder.build()

                videoCapture = capture
                imageCapture = null

                camera = provider.bindToLifecycle(
                    this,
                    selector,
                    preview,
                    capture
                )

                statusText.text = when {
                    !stabWanted ->
                        "STABILIZER OFF"

                    usePreviewStab ->
                        "EIS ACTIVE • PREVIEW + VIDEO"

                    useVideoStab ->
                        "EIS ACTIVE • VIDEO"

                    else ->
                        "EIS NOT SUPPORTED"
                }

            } else {

                val preview =
                    Preview.Builder()
                        .setResolutionSelector(resolution)
                        .build()
                        .also {
                            it.setSurfaceProvider(
                                previewView.surfaceProvider
                            )
                        }

                val capture =
                    ImageCapture.Builder()
                        .setResolutionSelector(resolution)
                        .setFlashMode(flashMode())
                        .setCaptureMode(
                            ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                        )
                        .build()

                imageCapture = capture
                videoCapture = null

                camera = provider.bindToLifecycle(
                    this,
                    selector,
                    preview,
                    capture
                )
            }

            camera?.cameraControl?.enableTorch(
                isVideoMode && flashState == 2
            )

        } catch (e: Exception) {
            toast(
                "Gagal buka kamera: ${e.message}"
            )
        }
    }

    // ================= CAMERA CONTROLS =================

    private fun setMode(video: Boolean) {

        if (recording != null || video == isVideoMode) {
            return
        }

        isVideoMode = video

        updateModeUi()
        bindCamera()
    }

    private fun cycleFlash() {

        flashState = (flashState + 1) % 3

        updateFlashUi()

        imageCapture?.flashMode = flashMode()

        camera?.cameraControl?.enableTorch(
            isVideoMode && flashState == 2
        )
    }

    private fun setZoom(ratio: Float) {

        val cam = camera ?: return
        val z = cam.cameraInfo.zoomState.value ?: return

        cam.cameraControl.setZoomRatio(
            ratio.coerceIn(
                z.minZoomRatio,
                z.maxZoomRatio
            )
        )
    }

    private fun focusAt(x: Float, y: Float) {

        val cam = camera ?: return

        val point =
            previewView.meteringPointFactory.createPoint(x, y)

        cam.cameraControl.startFocusAndMetering(
            FocusMeteringAction.Builder(point).build()
        )

        focusRing.x = x - dp(35)
        focusRing.y = y - dp(35)
        focusRing.visibility = View.VISIBLE

        focusRing.postDelayed(
            {
                focusRing.visibility = View.GONE
            },
            700
        )
    }

    // ================= PHOTO =================

    private fun timestamp(): String =
        SimpleDateFormat(
            "yyyyMMdd_HHmmss",
            Locale.US
        ).format(System.currentTimeMillis())

    private fun takePhoto() {

        val capture = imageCapture ?: return

        val values = ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                "IMG_${timestamp()}"
            )
            put(
                MediaStore.MediaColumns.MIME_TYPE,
                "image/jpeg"
            )
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "Pictures/StabCam"
            )
        }

        val options =
            ImageCapture.OutputFileOptions.Builder(
                contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ).build()

        previewView.animate()
            .alpha(0.3f)
            .setDuration(60)
            .withEndAction {
                previewView.animate()
                    .alpha(1f)
                    .setDuration(120)
                    .start()
            }
            .start()

        capture.takePicture(
            options,
            ContextCompat.getMainExecutor(this),

            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    output: ImageCapture.OutputFileResults
                ) {
                    toast(
                        "Foto tersimpan di Pictures/StabCam"
                    )
                }

                override fun onError(
                    exception: ImageCaptureException
                ) {
                    toast(
                        "Gagal ambil foto: ${exception.message}"
                    )
                }
            }
        )
    }

    // ================= VIDEO RECORDING =================

    private fun toggleRecording() {

        val capture = videoCapture ?: return

        val active = recording

        if (active != null) {
            active.stop()
            return
        }

        val values = ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                "VID_${timestamp()}"
            )
            put(
                MediaStore.MediaColumns.MIME_TYPE,
                "video/mp4"
            )
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "Movies/StabCam"
            )
        }

        val output =
            MediaStoreOutputOptions.Builder(
                contentResolver,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            )
                .setContentValues(values)
                .build()

        recording = capture.output
            .prepareRecording(this, output)
            .apply {
                if (hasAudioPermission()) {
                    withAudioEnabled()
                }
            }
            .start(
                ContextCompat.getMainExecutor(this)
            ) { event ->

                when (event) {

                    is VideoRecordEvent.Start -> {

                        shutterInner.animate()
                            .scaleX(0.55f)
                            .scaleY(0.55f)
                            .setDuration(150)
                            .start()

                        setControlsLocked(true)
                    }

                    is VideoRecordEvent.Finalize -> {

                        recording = null

                        shutterInner.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(150)
                            .start()

                        setControlsLocked(false)

                        if (event.hasError()) {
                            toast(
                                "Gagal rekam (kode ${event.error})"
                            )
                        } else {
                            toast(
                                "Video tersimpan di Movies/StabCam"
                            )
                        }
                    }

                    else -> Unit
                }
            }
    }
}
