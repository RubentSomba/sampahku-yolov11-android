package com.example.sampahku

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.example.sampahku.databinding.ActivityMainBinding
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var inferenceExecutor: ExecutorService

    @Volatile
    private var yoloDetector: YoloDetector? = null
    private var cameraProvider: ProcessCameraProvider? = null

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isMuted = false
    private var isCameraMode = true
    private var lastTtsTimeMs = 0L

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                if (isCameraMode) startCamera()
            } else {
                Toast.makeText(
                    this,
                    "Izin kamera diperlukan untuk deteksi real-time",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                processGalleryImage(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        inferenceExecutor = Executors.newSingleThreadExecutor()
        inferenceExecutor.execute {
            try {
                yoloDetector = YoloDetector(applicationContext)
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Gagal memuat model: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        tts = TextToSpeech(this, this)

        setupControls()
        switchToCameraMode()
    }

    private fun setupControls() {
        binding.btnModeCamera.setOnClickListener {
            switchToCameraMode()
        }

        binding.btnModeGallery.setOnClickListener {
            switchToGalleryMode()
            galleryLauncher.launch("image/*")
        }

        binding.btnMuteToggle.setOnClickListener {
            isMuted = !isMuted
            binding.btnMuteToggle.text = if (isMuted) "Suara: OFF" else "Suara: ON"
            if (isMuted) {
                tts?.stop()
            }
        }
    }

    private fun switchToCameraMode() {
        isCameraMode = true
        binding.previewView.visibility = View.VISIBLE
        binding.galleryImageView.visibility = View.GONE
        binding.overlayView.clear()
        resetInstructionCard("Arahkan kamera ke sampah")
        updateModeButtons()

        if (hasCameraPermission()) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun switchToGalleryMode() {
        isCameraMode = false
        cameraProvider?.unbindAll()
        binding.previewView.visibility = View.GONE
        binding.galleryImageView.visibility = View.VISIBLE
        binding.overlayView.clear()
        resetInstructionCard("Pilih foto sampah dari galeri")
        updateModeButtons()
    }

    private fun updateModeButtons() {
        if (isCameraMode) {
            binding.btnModeCamera.setBackgroundColor(Color.parseColor("#2E7D32"))
            binding.btnModeGallery.setBackgroundColor(Color.parseColor("#CC1F1F1F"))
        } else {
            binding.btnModeCamera.setBackgroundColor(Color.parseColor("#CC1F1F1F"))
            binding.btnModeGallery.setBackgroundColor(Color.parseColor("#2E7D32"))
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (!isCameraMode) return@addListener
            val provider = providerFuture.get()
            cameraProvider = provider

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = binding.previewView.surfaceProvider
            }

            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
                .also { analysis ->
                    analysis.setAnalyzer(inferenceExecutor) { imageProxy ->
                        analyzeCameraFrame(imageProxy)
                    }
                }

            try {
                provider.unbindAll()
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal membuka kamera: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeCameraFrame(imageProxy: ImageProxy) {
        try {
            if (!isCameraMode) return
            val detector = yoloDetector ?: return

            val rawBitmap = imageProxy.toBitmap()
            val rotatedBitmap = rotateBitmapIfNeeded(rawBitmap, imageProxy.imageInfo.rotationDegrees)
            if (rotatedBitmap !== rawBitmap) {
                rawBitmap.recycle()
            }

            val detections = detector.detect(rotatedBitmap)
            val srcW = rotatedBitmap.width
            val srcH = rotatedBitmap.height
            rotatedBitmap.recycle()

            runOnUiThread {
                if (!isCameraMode) return@runOnUiThread
                binding.overlayView.setResults(detections, srcW, srcH, fillCenter = true)
                updateInstructionAndSpeak(detections, forceSpeak = false)
            }
        } finally {
            imageProxy.close()
        }
    }

    private fun processGalleryImage(uri: Uri) {
        inferenceExecutor.execute {
            try {
                val bitmap = decodeUriToBitmap(uri)
                val detector = yoloDetector
                val detections = detector?.detect(bitmap) ?: emptyList()

                runOnUiThread {
                    binding.galleryImageView.setImageBitmap(bitmap)
                    binding.overlayView.setResults(
                        detections,
                        bitmap.width,
                        bitmap.height,
                        fillCenter = false
                    )
                    updateInstructionAndSpeak(detections, forceSpeak = true)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Gagal memproses gambar: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeUriToBitmap(uri: Uri): Bitmap {
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
            }
        } else {
            MediaStore.Images.Media.getBitmap(contentResolver, uri)
        }
        return if (decoded.config == Bitmap.Config.ARGB_8888) {
            decoded
        } else {
            decoded.copy(Bitmap.Config.ARGB_8888, false)
        }
    }

    private fun rotateBitmapIfNeeded(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun updateInstructionAndSpeak(
        detections: List<YoloDetector.DetectionResult>,
        forceSpeak: Boolean
    ) {
        val top = detections.maxByOrNull { it.confidence }
        if (top == null) {
            val emptyTitle = if (isCameraMode) {
                "Arahkan kamera ke sampah"
            } else {
                "Tidak ada sampah terdeteksi"
            }
            resetInstructionCard(emptyTitle)
            return
        }

        val category = WasteCategory.fromClassIndex(top.classIndex)
        val textColor = if (category == WasteCategory.PLASTIC) Color.BLACK else Color.WHITE
        val subtitleColor = if (category == WasteCategory.PLASTIC) {
            Color.parseColor("#212121")
        } else {
            Color.parseColor("#F5F5F5")
        }

        binding.instructionCard.setCardBackgroundColor(category.colorInt)
        binding.tvBinTitle.setTextColor(textColor)
        binding.tvBinSubtitle.setTextColor(subtitleColor)

        binding.tvBinTitle.text = "${category.binName} • ${top.label} (${(top.confidence * 100).toInt()}%)"
        binding.tvBinSubtitle.text = "${category.categoryDescription}\n${category.ttsMessage}"

        speakWithCooldown(category.ttsMessage, forceSpeak)
    }

    private fun resetInstructionCard(title: String) {
        binding.instructionCard.setCardBackgroundColor(Color.parseColor("#E6212121"))
        binding.tvBinTitle.setTextColor(Color.WHITE)
        binding.tvBinSubtitle.setTextColor(Color.parseColor("#E0E0E0"))
        binding.tvBinTitle.text = title
        binding.tvBinSubtitle.text = "Menunggu deteksi objek (Paper, Plastic, Wet Waste)"
    }

    private fun speakWithCooldown(message: String, forceSpeak: Boolean) {
        if (isMuted || !isTtsReady) return
        val now = SystemClock.elapsedRealtime()
        if (forceSpeak || now - lastTtsTimeMs >= TTS_COOLDOWN_MS) {
            lastTtsTimeMs = now
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "sampahku_tts")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val localeId = Locale.forLanguageTag("id-ID")
            val result = tts?.setLanguage(localeId)
            isTtsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tts?.stop()
        tts?.shutdown()
        inferenceExecutor.execute {
            yoloDetector?.close()
            yoloDetector = null
        }
        inferenceExecutor.shutdown()
    }

    companion object {
        private const val TTS_COOLDOWN_MS = 3000L
    }
}
