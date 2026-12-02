package com.example.stabcam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Locale

class MainActivity : ComponentActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var recordButton: Button
    private lateinit var stabSwitch: Switch
    private lateinit var statusText: TextView

    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var stabWanted = true

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasCameraPermission()) bindCamera()
            else Toast.makeText(this, "Izin kamera dibutuhkan", Toast.LENGTH_LONG).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()

        if (hasCameraPermission()) {
            bindCamera()
        } else {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    // ---------- UI (dibuat lewat kode biar cuma 1 file) ----------

    private fun buildUi() {
        val root = FrameLayout(this)

        previewView = PreviewView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        root.addView(previewView)

        statusText = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0x88000000.toInt())
            setPadding(24, 16, 24, 16)
            text = "Menyiapkan kamera..."
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = 120 }
        }
        root.addView(statusText)

        stabSwitch = Switch(this).apply {
            text = "Stabilizer  "
            setTextColor(Color.WHITE)
            isChecked = true
            setOnCheckedChangeListener { _, checked ->
                stabWanted = checked
                bindCamera()
            }
        }

        recordButton = Button(this).apply {
            text = "REKAM"
            setOnClickListener { toggleRecording() }
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(stabSwitch)
            addView(recordButton)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { bottomMargin = 120 }
        }
        root.addView(controls)

        setContentView(root)
    }

    // ---------- Kamera ----------

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val selector = CameraSelector.DEFAULT_BACK_CAMERA
            val info = provider.getCameraInfo(selector)

            // Cek HP support stabilizer apa ngga
            val previewStabOk = Preview.getPreviewCapabilities(info).isStabilizationSupported
            val videoStabOk = Recorder.getVideoCapabilities(info).isStabilizationSupported

            // Preview stabilization (kalau ada) sekalian menstabilkan video.
            // Kalau ngga ada, pakai video stabilization biasa.
            val usePreviewStab = stabWanted && previewStabOk
            val useVideoStab = stabWanted && !previewStabOk && videoStabOk

            val preview = Preview.Builder()
                .setPreviewStabilizationEnabled(usePreviewStab)
                .build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }

            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(Quality.FHD))
                .build()

            val capture = VideoCapture.Builder(recorder)
                .setVideoStabilizationEnabled(useVideoStab)
                .build()
            videoCapture = capture

            provider.unbindAll()
            provider.bindToLifecycle(this, selector, preview, capture)

            statusText.text = when {
                !stabWanted -> "Stabilizer: OFF"
                usePreviewStab -> "Stabilizer: ON (preview stabilization)"
                useVideoStab -> "Stabilizer: ON (video stabilization)"
                else -> "Stabilizer: HP/kamera ini tidak support"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun toggleRecording() {
        val capture = videoCapture ?: return

        // Kalau lagi rekam -> stop
        recording?.let {
            it.stop()
            recording = null
            return
        }

        val name = "VID_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            .format(System.currentTimeMillis())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/StabCam")
        }
        val output = MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        recording = capture.output
            .prepareRecording(this, output)
            .apply { if (hasAudioPermission()) withAudioEnabled() }
            .start(ContextCompat.getMainExecutor(this)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        recordButton.text = "STOP"
                        stabSwitch.isEnabled = false
                    }
                    is VideoRecordEvent.Finalize -> {
                        recordButton.text = "REKAM"
                        stabSwitch.isEnabled = true
                        val msg = if (event.hasError())
                            "Gagal rekam (kode ${event.error})"
                        else "Tersimpan di Movies/StabCam"
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
    }
}
