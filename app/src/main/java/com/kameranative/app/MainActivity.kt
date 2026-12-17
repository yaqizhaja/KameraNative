package com.kameranative.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private lateinit var preview: PreviewView
    private lateinit var root: FrameLayout
    private lateinit var cameraExecutor: ExecutorService

    private var provider: ProcessCameraProvider? = null
    private var camera: androidx.camera.core.Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var liveRecording: Recording? = null
    private var liveVideoFile: File? = null
    private var liveJpegBytes: ByteArray? = null

    private var lens = CameraSelector.LENS_FACING_BACK
    private var mode = 1
    private var filter = 0
    private var ratio = 0
    private var timerSeconds = 0
    private var livePhoto = false
    private var gridEnabled = true
    private var photoFlashMode = ImageCapture.FLASH_MODE_OFF

    private var supportedZoomMin = 1f
    private var supportedZoomMax = 1f
    private var zoom = 1f
    private var exposure = 0
    private var videoQuality = Quality.FHD
    private var latestUri: Uri? = null
    private var busy = false

    private lateinit var status: TextView
    private lateinit var modeStrip: LinearLayout
    private lateinit var shutter: TextView
    private lateinit var grid: GridOverlay
    private lateinit var zoomStrip: LinearLayout

    private var flashControl: TextView? = null
    private var liveControl: TextView? = null
    private var filterControl: TextView? = null
    private var timerControl: TextView? = null
    private var ratioControl: TextView? = null
    private var gridControl: TextView? = null

    private val modeNames = listOf(
        "VIDEO", "FOTO", "POTRET", "MALAM", "PERSEGI"
    )

    private val filterNames = listOf(
        "Asli",
        "Vivid",
        "Vivid Hangat",
        "Vivid Dingin",
        "Dramatic",
        "Dramatic Hangat",
        "Dramatic Dingin",
        "Mono",
        "Silvertone",
        "Noir"
    )

    private val cameraPermission = arrayOf(
        Manifest.permission.CAMERA,
        Manifest.permission.RECORD_AUDIO
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE

        cameraExecutor = Executors.newSingleThreadExecutor()

        buildUi()

        if (hasCameraPermission()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this,
                cameraPermission,
                41
            )
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun toast(message: String) {
        if (::status.isInitialized) {
            runOnUiThread {
                status.text = message
            }
        }
    }

    private fun buildUi() {
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        root.addView(
            column,
            FrameLayout.LayoutParams(-1, -1)
        )

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }

        top.addView(
            txt("KAMERA", 12f),
            LinearLayout.LayoutParams(0, dp(40), 1f)
        )

        flashControl = chip("Flash: Mati") {
            cyclePhotoFlash()
        }
        top.addView(flashControl)

        liveControl = chip("LIVE") {
            livePhoto = !livePhoto
            refreshUi()
            toast(
                if (livePhoto) "Live Photo aktif"
                else "Live Photo mati"
            )
        }
        top.addView(liveControl)

        top.addView(chip("⋯") {
            showSettings()
        })

        column.addView(top)

        val stage = FrameLayout(this)

        preview = PreviewView(this).apply {
            implementationMode =
                PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }

        stage.addView(
            preview,
            FrameLayout.LayoutParams(-1, -1)
        )

        grid = GridOverlay(this).apply {
            visibility = View.VISIBLE
        }

        stage.addView(
            grid,
            FrameLayout.LayoutParams(-1, -1)
        )

        stage.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> true

                MotionEvent.ACTION_UP -> {
                    focusAt(event.x, event.y)
                    true
                }

                else -> true
            }
        }

        column.addView(
            stage,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        zoomStrip = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, dp(3))
        }

        column.addView(zoomStrip)

        status = txt("KAMERA", 11f).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(5))
        }

        column.addView(status)

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(5), dp(14), dp(5))
        }

        controls.addView(
            chip("▣") { openGallery() },
            LinearLayout.LayoutParams(0, dp(62), 1f)
        )

        shutter = txt("●", 54f).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener {
                captureOrRecord()
            }
        }

        controls.addView(
            shutter,
            LinearLayout.LayoutParams(dp(92), dp(72))
        )

        controls.addView(
            chip("⇄") { switchCamera() },
            LinearLayout.LayoutParams(0, dp(62), 1f)
        )

        column.addView(controls)

        val modeArea = FrameLayout(this).apply {
            setPadding(dp(8), dp(3), dp(8), dp(14))
        }

        modeStrip = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }

        modeNames.forEachIndexed { index, name ->
            val button = chip(name) {
                setMode(index)
            }

            modeStrip.addView(
                button,
                LinearLayout.LayoutParams(0, dp(42), 1f)
            )
        }

        val quick = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(2), dp(8), dp(6))
        }

        filterControl = chip("Asli ▾") {
            showFilterPicker()
        }
        quick.addView(filterControl)

        timerControl = chip("Timer: Mati") {
            timerSeconds = when (timerSeconds) {
                0 -> 3
                3 -> 10
                else -> 0
            }
            refreshUi()
        }
        quick.addView(timerControl)

        ratioControl = chip("4:3") {
            ratio = (ratio + 1) % 3
            refreshUi()
        }
        quick.addView(ratioControl)

        gridControl = chip("Grid") {
            gridEnabled = !gridEnabled
            refreshUi()
        }
        quick.addView(gridControl)

        modeArea.addView(
            quick,
            FrameLayout.LayoutParams(
                -1,
                dp(44),
                Gravity.BOTTOM
            )
        )

        modeArea.addView(modeStrip)

        column.addView(modeArea)

        setContentView(root)

        refreshUi()
    }

    private fun txt(
        value: String,
        size: Float
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
        }
    }

    private fun chip(
        value: String,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)

            setPadding(
                dp(10),
                dp(7),
                dp(10),
                dp(7)
            )

            background =
                android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(
                        0xAAFFFFFF.toInt(),
                        0x553A3A42,
                        0x88303038.toInt()
                    )
                ).apply {
                    cornerRadius = dp(24).toFloat()
                    setStroke(dp(1), 0x99FFFFFF.toInt())
                }

            elevation = dp(5).toFloat()

            if (android.os.Build.VERSION.SDK_INT >= 31) {
                outlineProvider = ViewOutlineProvider.BACKGROUND
                clipToOutline = true
            }

            setOnClickListener {
                action()
            }
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)

        future.addListener({
            try {
                provider = future.get()
                bindUseCases()
            } catch (e: Exception) {
                toast("Gagal membuka kamera: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindUseCases() {
        val cameraProvider = provider ?: return

        val previewCase = Preview.Builder()
            .build()
            .also {
                it.setSurfaceProvider(preview.surfaceProvider)
            }

        imageCapture = ImageCapture.Builder()
            .setCaptureMode(
                ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            )
            .setJpegQuality(96)
            .build()

        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.fromOrderedList(
                    listOf(
                        videoQuality,
                        Quality.FHD,
                        Quality.HD,
                        Quality.SD
                    ).distinct(),
                    FallbackStrategy.lowerQualityOrHigherThan(
                        Quality.SD
                    )
                )
            )
            .build()

        videoCapture = VideoCapture.withOutput(recorder)

        try {
            cameraProvider.unbindAll()

            val selector = CameraSelector.Builder()
                .requireLensFacing(lens)
                .build()

            camera = cameraProvider.bindToLifecycle(
                this,
                selector,
                previewCase,
                imageCapture,
                videoCapture
            )

            camera?.let { cam ->
                val zoomState = cam.cameraInfo.zoomState.value

                supportedZoomMin =
                    zoomState?.minZoomRatio ?: 1f

                supportedZoomMax =
                    zoomState?.maxZoomRatio ?: 1f

                flashControl?.visibility =
                    if (cam.cameraInfo.hasFlashUnit()) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }

                val exposureRange =
                    cam.cameraInfo.exposureState
                        .exposureCompensationRange

                exposure = exposure.coerceIn(
                    exposureRange.lower,
                    exposureRange.upper
                )
            }

            imageCapture?.flashMode = photoFlashMode

            camera?.cameraControl?.setZoomRatio(
                zoom.coerceIn(
                    supportedZoomMin,
                    supportedZoomMax
                )
            )

            camera?.cameraControl
                ?.setExposureCompensationIndex(exposure)

            refreshUi()
            toast("CameraX aktif")

        } catch (e: Exception) {
            toast("Kamera gagal dibuka: ${e.localizedMessage}")
        }
    }

    private fun refreshUi() {
        if (!::status.isInitialized) return

        for (index in 0 until modeStrip.childCount) {
            val view = modeStrip.getChildAt(index)

            view.alpha = if (index == mode) 1f else 0.55f

            (view as? TextView)?.setTextColor(
                if (index == mode) {
                    0xFFB8D7FF.toInt()
                } else {
                    Color.WHITE
                }
            )
        }

        grid.visibility =
            if (gridEnabled) View.VISIBLE else View.GONE

        shutter.text =
            if (mode == 0 && recording != null) "■"
            else "●"

        liveControl?.visibility =
            if (mode == 0 ||
                lens == CameraSelector.LENS_FACING_FRONT
            ) View.GONE else View.VISIBLE

        liveControl?.text =
            if (livePhoto) "LIVE ●" else "LIVE"

        filterControl?.text =
            filterNames[filter] + " ▾"

        timerControl?.text =
            "Timer: " +
            if (timerSeconds == 0) "Mati"
            else "${timerSeconds}s"

        ratioControl?.text =
            listOf("4:3", "16:9", "1:1")[ratio]

        gridControl?.text =
            if (gridEnabled) "Grid ●" else "Grid"

        flashControl?.text = when (photoFlashMode) {
            ImageCapture.FLASH_MODE_AUTO -> "Flash Auto"
            ImageCapture.FLASH_MODE_ON -> "Flash On"
            else -> "Flash Off"
        }

        status.text =
            "${modeNames[mode]} • ${filterNames[filter]} • ${zoom}×"

        zoomStrip.removeAllViews()

        val zoomStops = listOf(
            0.5f, 1f, 2f, 3f, 5f
        ).filter {
            it >= supportedZoomMin - 0.01f &&
            it <= supportedZoomMax + 0.01f
        }

        (if (zoomStops.isEmpty()) listOf(1f) else zoomStops)
            .forEach { zoomValue ->
                zoomStrip.addView(
                    chip("${zoomValue}×") {
                        setZoom(zoomValue)
                    }
                )
            }
    }

    private fun setMode(index: Int) {
        if (busy || recording != null) return

        mode = index.coerceIn(0, 4)

        refreshUi()

        toast(
            when (mode) {
                2 -> "Potret: pemrosesan software"
                3 -> "Malam: peningkatan terang software"
                else -> modeNames[mode]
            }
        )
    }

    private fun setZoom(value: Float) {
        val state = camera?.cameraInfo?.zoomState?.value
            ?: return

        zoom = value.coerceIn(
            state.minZoomRatio,
            state.maxZoomRatio
        )

        camera?.cameraControl?.setZoomRatio(zoom)

        refreshUi()
    }

    private fun switchCamera() {
        if (busy || recording != null) return

        lens =
            if (lens == CameraSelector.LENS_FACING_BACK) {
                CameraSelector.LENS_FACING_FRONT
            } else {
                CameraSelector.LENS_FACING_BACK
            }

        zoom = 1f
        bindUseCases()
    }

    private fun cyclePhotoFlash() {
        val cam = camera ?: return

        if (!cam.cameraInfo.hasFlashUnit()) {
            flashControl?.visibility = View.GONE
            return
        }

        photoFlashMode = when (photoFlashMode) {
            ImageCapture.FLASH_MODE_OFF ->
                ImageCapture.FLASH_MODE_AUTO

            ImageCapture.FLASH_MODE_AUTO ->
                ImageCapture.FLASH_MODE_ON

            else ->
                ImageCapture.FLASH_MODE_OFF
        }

        imageCapture?.flashMode = photoFlashMode

        refreshUi()

        toast(
            when (photoFlashMode) {
                ImageCapture.FLASH_MODE_AUTO ->
                    "Flash otomatis saat diperlukan"

                ImageCapture.FLASH_MODE_ON ->
                    "Flash aktif saat foto diambil"

                else ->
                    "Flash foto mati"
            }
        )
    }

    private fun focusAt(x: Float, y: Float) {
        val point = preview.meteringPointFactory
            .createPoint(x, y)

        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()

        camera?.cameraControl
            ?.startFocusAndMetering(action)

        toast("Fokus diperbarui")
    }

    private fun captureOrRecord() {
        if (busy) return

        if (mode == 0) {
            toggleVideo()
            return
        }

        if (recording != null) return

        busy = true

        val waitMs = timerSeconds * 1000L

        if (waitMs > 0) {
            toast("Timer ${timerSeconds} detik")

            shutter.postDelayed({
                if (livePhoto) takeLivePhoto()
                else takePhoto()
            }, waitMs)
        } else {
            if (livePhoto) takeLivePhoto()
            else takePhoto()
        }
    }

    private fun takePhoto() {
        val capture = imageCapture

        if (capture == null) {
            busy = false
            return
        }

        capture.flashMode = photoFlashMode

        capture.takePicture(
            cameraExecutor,
            object : ImageCapture.OnImageCapturedCallback() {

                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bitmap = imageProxyToBitmap(image)
                        image.close()

                        val processed = processImage(bitmap)
                        val uri = saveBitmap(processed)

                        latestUri = uri

                        toast("Foto tersimpan di DCIM/Kamera")

                    } catch (e: Exception) {
                        toast("Gagal memproses foto: ${e.localizedMessage}")
                    } finally {
                        busy = false
                        runOnUiThread {
                            refreshUi()
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    busy = false
                    toast("Gagal mengambil foto: ${exception.message}")
                }
            }
        )
    }

    private fun takeLivePhoto() {
        val video = videoCapture
        val capture = imageCapture

        if (video == null || capture == null) {
            busy = false
            toast("Live Photo tidak tersedia")
            return
        }

        val clip = File(
            cacheDir,
            "live_${System.currentTimeMillis()}.mp4"
        )

        liveVideoFile = clip
        liveJpegBytes = null

        val options = FileOutputOptions.Builder(clip).build()

        val pending = video.output.prepareRecording(
            this,
            options
        )

        liveRecording = pending.start(
            ContextCompat.getMainExecutor(this)
        ) { event ->

            when (event) {

                is VideoRecordEvent.Start -> {
                    toast("Live Photo merekam momen")

                    capture.flashMode = photoFlashMode

                    capture.takePicture(
                        cameraExecutor,
                        object : ImageCapture.OnImageCapturedCallback() {

                            override fun onCaptureSuccess(image: ImageProxy) {
                                try {
                                    val bitmap = processImage(
                                        imageProxyToBitmap(image)
                                    )

                                    val stream = ByteArrayOutputStream()

                                    bitmap.compress(
                                        Bitmap.CompressFormat.JPEG,
                                        95,
                                        stream
                                    )

                                    liveJpegBytes = stream.toByteArray()

                                } catch (e: Exception) {
                                    runOnUiThread {
                                        toast("Foto Live gagal: ${e.message}")
                                    }
                                } finally {
                                    image.close()
                                }

                                runOnUiThread {
                                    shutter.postDelayed({
                                        liveRecording?.stop()
                                    }, 1300L)
                                }
                            }

                            override fun onError(
                                exception: ImageCaptureException
                            ) {
                                runOnUiThread {
                                    toast("Foto Live gagal")
                                    liveRecording?.stop()
                                }
                            }
                        }
                    )
                }

                is VideoRecordEvent.Finalize -> {
                    liveRecording = null

                    val jpeg = liveJpegBytes
                    val file = liveVideoFile

                    if (event.hasError() ||
                        jpeg == null ||
                        file == null ||
                        !file.exists() ||
                        file.length() == 0L
                    ) {
                        busy = false
                        file?.delete()
                        toast("Live Photo gagal dibuat")
                        return@start
                    }

                    cameraExecutor.execute {
                        try {
                            val motionJpeg = buildMotionPhotoJpeg(
                                jpeg,
                                file.readBytes()
                            )

                            val uri = saveJpegBytes(motionJpeg)

                            runOnUiThread {
                                latestUri = uri
                                busy = false
                                toast("Live Photo tersimpan sebagai JPEG")
                                refreshUi()
                            }

                        } catch (e: Exception) {
                            runOnUiThread {
                                busy = false
                                toast("Gagal menggabungkan Live Photo: ${e.message}")
                                refreshUi()
                            }
                        } finally {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    private fun buildMotionPhotoJpeg(
        jpeg: ByteArray,
        mp4: ByteArray
    ): ByteArray {

        require(
            jpeg.size >= 4 &&
            jpeg[0] == 0xFF.toByte() &&
            jpeg[1] == 0xD8.toByte()
        ) {
            "Data foto bukan JPEG"
        }

        val xmp = """
            <?xpacket begin="﻿" id="W5M0MpCehiHzreSzNTczkc9d"?>
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
             <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <rdf:Description rdf:about=""
               xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
               GCamera:MotionPhoto="1"
               GCamera:MotionPhotoVersion="1"
               GCamera:MicroVideo="1"
               GCamera:MicroVideoVersion="1"
               GCamera:MicroVideoOffset="${mp4.size}"
               GCamera:MicroVideoPresentationTimestampUs="-1"/>
             </rdf:RDF>
            </x:xmpmeta>
            <?xpacket end="w"?>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val header =
            "http://ns.adobe.com/xap/1.0/\u0000"
                .toByteArray(Charsets.US_ASCII)

        val payload = header + xmp
        val segmentLength = payload.size + 2

        require(segmentLength <= 65535) {
            "Metadata XMP terlalu besar"
        }

        val app1 = byteArrayOf(
            0xFF.toByte(),
            0xE1.toByte(),
            (segmentLength shr 8).toByte(),
            segmentLength.toByte()
        ) + payload

        return jpeg.copyOfRange(0, 2) +
            app1 +
            jpeg.copyOfRange(2, jpeg.size) +
            mp4
    }

    private fun saveJpegBytes(bytes: ByteArray): Uri {
        val name = "MOTION_" +
            SimpleDateFormat(
                "yyyyMMdd_HHmmss",
                Locale.US
            ).format(Date()) + ".jpg"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Kamera")
        }

        val uri = contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ) ?: throw IllegalStateException(
            "Tidak dapat membuat file di galeri"
        )

        try {
            contentResolver.openOutputStream(uri)?.use {
                it.write(bytes)
            } ?: throw IllegalStateException(
                "Tidak dapat menulis file"
            )
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            throw e
        }

        return uri
    }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())

        buffer.get(bytes)

        val raw = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size
        ) ?: throw IllegalStateException("Gagal membaca gambar")

        val matrix = Matrix().apply {
            postRotate(image.imageInfo.rotationDegrees.toFloat())
        }

        return Bitmap.createBitmap(
            raw,
            0,
            0,
            raw.width,
            raw.height,
            matrix,
            true
        )
    }

    private fun processImage(source: Bitmap): Bitmap {
        val targetRatio = when {
            mode == 4 -> 1f
            ratio == 0 -> 3f / 4f
            ratio == 1 -> 9f / 16f
            else -> 1f
        }

        val cropRatio =
            if (source.height >= source.width) {
                targetRatio
            } else {
                1f / targetRatio
            }

        var width = source.width
        var height = source.height

        if (width.toFloat() / height > cropRatio) {
            width = (height * cropRatio).toInt()
        } else {
            height = (width / cropRatio).toInt()
        }

        val cropped = Bitmap.createBitmap(
            source,
            (source.width - width) / 2,
            (source.height - height) / 2,
            width,
            height
        )

        val output = Bitmap.createBitmap(
            cropped.width,
            cropped.height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(output)

        val paint = Paint(
            Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        )

        val matrix = ColorMatrix()

        when (filter) {
            1 -> matrix.setSaturation(1.35f)

            2 -> {
                matrix.setSaturation(1.3f)
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.08f, 0f, 0f, 0f, 8f,
                            0f, 1.02f, 0f, 0f, 4f,
                            0f, 0f, 0.94f, 0f, 0f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }

            3 -> {
                matrix.setSaturation(1.25f)
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            0.95f, 0f, 0f, 0f, 0f,
                            0f, 1f, 0f, 0f, 0f,
                            0f, 0f, 1.08f, 0f, 4f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }

            4, 5, 6 -> {
                matrix.setSaturation(0.78f)
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.22f, 0f, 0f, 0f, -8f,
                            0f, 1.22f, 0f, 0f, -8f,
                            0f, 0f, 1.22f, 0f, -8f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }

            7 -> matrix.setSaturation(0f)

            8 -> {
                matrix.setSaturation(0f)
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.12f, 0f, 0f, 0f, 8f,
                            0f, 1.12f, 0f, 0f, 8f,
                            0f, 0f, 1.12f, 0f, 8f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }

            9 -> {
                matrix.setSaturation(0f)
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.45f, 0f, 0f, 0f, -18f,
                            0f, 1.45f, 0f, 0f, -18f,
                            0f, 0f, 1.45f, 0f, -18f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
        }

        paint.colorFilter = ColorMatrixColorFilter(matrix)

        canvas.drawBitmap(cropped, 0f, 0f, paint)

        if (mode == 2) {
            applyPortraitBlur(output)
        }

        if (mode == 3) {
            applyNightLift(output)
        }

        if (lens == CameraSelector.LENS_FACING_FRONT) {
            val mirror = Matrix().apply {
                preScale(-1f, 1f)
            }

            return Bitmap.createBitmap(
                output,
                0,
                0,
                output.width,
                output.height,
                mirror,
                true
            )
        }

        return output
    }

    private fun applyNightLift(bitmap: Bitmap) {
        val source = bitmap.copy(
            Bitmap.Config.ARGB_8888,
            true
        )

        val canvas = Canvas(bitmap)
        val paint = Paint()

        paint.colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    1.12f, 0f, 0f, 0f, 10f,
                    0f, 1.12f, 0f, 0f, 10f,
                    0f, 0f, 1.12f, 0f, 10f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )

        canvas.drawBitmap(source, 0f, 0f, paint)
        source.recycle()
    }

    private fun applyPortraitBlur(bitmap: Bitmap) {
        if (android.os.Build.VERSION.SDK_INT < 31) return

        val original = bitmap.copy(
            Bitmap.Config.ARGB_8888,
            true
        )

        val blurred = Bitmap.createBitmap(
            bitmap.width,
            bitmap.height,
            Bitmap.Config.ARGB_8888
        )

        val blurCanvas = Canvas(blurred)
        val blurPaint = Paint(
            Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        )

        blurPaint.maskFilter = BlurMaskFilter(
            18f,
            BlurMaskFilter.Blur.NORMAL
        )

        blurCanvas.drawBitmap(
            original,
            0f,
            0f,
            Paint(Paint.ANTI_ALIAS_FLAG)
        )

        val resultCanvas = Canvas(bitmap)

        resultCanvas.drawBitmap(
            blurred,
            0f,
            0f,
            Paint()
        )

        val path = Path().apply {
            addOval(
                RectF(
                    bitmap.width * 0.2f,
                    bitmap.height * 0.12f,
                    bitmap.width * 0.8f,
                    bitmap.height * 0.9f
                ),
                Path.Direction.CW
            )
        }

        val sharpPaint = Paint(
            Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        )

        resultCanvas.save()
        resultCanvas.clipPath(path)
        resultCanvas.drawBitmap(original, 0f, 0f, sharpPaint)
        resultCanvas.restore()

        original.recycle()
        blurred.recycle()
    }

    private fun saveBitmap(bitmap: Bitmap): Uri {
        val name = "IMG_" +
            SimpleDateFormat(
                "yyyyMMdd_HHmmss",
                Locale.US
            ).format(Date()) + ".jpg"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Kamera")
        }

        val uri = contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ) ?: throw Exception("MediaStore gagal")

        try {
            contentResolver.openOutputStream(uri)?.use {
                bitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    95,
                    it
                )
            } ?: throw Exception("Gagal menulis foto")
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            throw e
        }

        return uri
    }

    private fun toggleVideo() {
        if (recording != null) {
            recording?.stop()
            toast("Menghentikan video…")
            return
        }

        val video = videoCapture ?: return

        val name = "VID_" +
            SimpleDateFormat(
                "yyyyMMdd_HHmmss",
                Locale.US
            ).format(Date()) + ".mp4"

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Kamera")
        }

        val output = MediaStoreOutputOptions.Builder(
            contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        var pending = video.output.prepareRecording(
            this,
            output
        )

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            pending = pending.withAudioEnabled()
        }

        recording = pending.start(
            ContextCompat.getMainExecutor(this)
        ) { event ->

            when (event) {

                is VideoRecordEvent.Start -> {
                    shutter.text = "■"
                    toast("MEREKAM VIDEO")
                }

                is VideoRecordEvent.Finalize -> {
                    recording = null
                    shutter.text = "●"

                    if (event.hasError()) {
                        toast("Video gagal: ${event.error}")
                    } else {
                        latestUri = event.outputResults.outputUri
                        toast("Video tersimpan di DCIM/Kamera")
                    }

                    refreshUi()
                }
            }
        }
    }

    private fun showFilterPicker() {
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Pilih filter")
            .setSingleChoiceItems(
                filterNames.toTypedArray(),
                filter
            ) { dialogInterface, which ->

                filter = which
                refreshUi()

                toast(
                    "Filter ${filterNames[filter]} untuk foto berikutnya"
                )

                dialogInterface.dismiss()
            }
            .setNegativeButton("Tutup", null)
            .create()

        dialog.show()
        applyGlassDialog(dialog)
    }

    private fun showSettings() {
        val labelsList = mutableListOf(
            "Timer: ${if (timerSeconds == 0) "Mati" else "$timerSeconds detik"}",
            "Filter: ${filterNames[filter]}",
            "Rasio: ${listOf("4:3", "16:9", "1:1")[ratio]}",
            "Grid: ${if (gridEnabled) "Aktif" else "Mati"}",
            "Live Photo: ${if (livePhoto) "Aktif" else "Mati"}",
            "Resolusi video: ${videoQuality.name}"
        )

        val exposureRange =
            camera?.cameraInfo?.exposureState
                ?.exposureCompensationRange

        if (
            exposureRange != null &&
            (exposureRange.lower != 0 || exposureRange.upper != 0)
        ) {
            labelsList.add("Exposure: $exposure")
        }

        if (camera?.cameraInfo?.hasFlashUnit() == true) {
            labelsList.add("Flash foto: ${when (photoFlashMode) {
                ImageCapture.FLASH_MODE_AUTO -> "Auto"
                ImageCapture.FLASH_MODE_ON -> "On"
                else -> "Off"
            }}")
        }

        labelsList.add("Info fitur")

        val labels = labelsList.toTypedArray()

        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Pengaturan • Liquid Glass")
            .setItems(labels) { _, which ->

                when (labels[which].substringBefore(":")) {

                    "Timer" -> {
                        timerSeconds = when (timerSeconds) {
                            0 -> 3
                            3 -> 10
                            else -> 0
                        }
                        refreshUi()
                        showSettings()
                    }

                    "Filter" -> showFilterPicker()

                    "Rasio" -> {
                        ratio = (ratio + 1) % 3
                        refreshUi()
                        showSettings()
                    }

                    "Grid" -> {
                        gridEnabled = !gridEnabled
                        refreshUi()
                        showSettings()
                    }

                    "Live Photo" -> {
                        livePhoto = !livePhoto
                        refreshUi()
                        showSettings()
                    }

                    "Resolusi video" -> {
                        videoQuality = when (videoQuality) {
                            Quality.UHD -> Quality.FHD
                            Quality.FHD -> Quality.HD
                            else -> Quality.UHD
                        }
                        bindUseCases()
                    }

                    "Exposure" -> showExposure()

                    "Flash foto" -> {
                        cyclePhotoFlash()
                        showSettings()
                    }

                    "Info fitur" -> {
                        val infoDialog =
                            android.app.AlertDialog.Builder(this)
                                .setTitle("Tentang kamera")
                                .setMessage(
                                    "Aplikasi kamera native CameraX tanpa WebView. " +
                                    "Flash foto menggunakan mode OFF/AUTO/ON. " +
                                    "Live Photo dikemas menjadi satu JPEG Motion Photo. " +
                                    "Dukungan pemutaran bergantung pada aplikasi galeri. " +
                                    "Filter diterapkan pada hasil foto. " +
                                    "Mode Potret dan Malam menggunakan pemrosesan software."
                                )
                                .setPositiveButton("Tutup", null)
                                .create()

                        infoDialog.show()
                        applyGlassDialog(infoDialog)
                    }
                }
            }
            .setNegativeButton("Tutup", null)
            .create()

        dialog.show()
        applyGlassDialog(dialog)
    }

    private fun applyGlassDialog(
        dialog: android.app.AlertDialog
    ) {
        val glass =
            android.graphics.drawable.GradientDrawable().apply {
                setColor(0xE6262A32.toInt())
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), 0x66FFFFFF)
            }

        dialog.window?.setBackgroundDrawable(glass)

        if (android.os.Build.VERSION.SDK_INT >= 31) {
            dialog.window?.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            )

            dialog.window?.attributes =
                dialog.window?.attributes?.apply {
                    blurBehindRadius = dp(28)
                }
        }
    }

    private fun showExposure() {
        val range = camera?.cameraInfo?.exposureState
            ?.exposureCompensationRange ?: return

        val max = range.upper
        val min = range.lower

        if (max == 0 && min == 0) {
            toast("Exposure tidak didukung")
            return
        }

        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = exposure - min
        }

        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Exposure")
            .setView(seek)
            .setPositiveButton("Selesai") { _, _ ->

                exposure = seek.progress + min

                camera?.cameraControl
                    ?.setExposureCompensationIndex(exposure)

                toast("Exposure diubah")
            }
            .setNegativeButton("Batal", null)
            .create()

        dialog.show()
        applyGlassDialog(dialog)
    }

    private fun openGallery() {
        val uri = latestUri

        if (uri != null) {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_VIEW
            ).apply {
                setDataAndType(
                    uri,
                    contentResolver.getType(uri) ?: "image/*"
                )

                addFlags(
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            try {
                startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }

        val intent = android.content.Intent(
            android.content.Intent.ACTION_VIEW
        ).apply {
            setDataAndType(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                "image/*"
            )
        }

        try {
            startActivity(intent)
        } catch (_: Exception) {
            toast("Galeri tidak ditemukan")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == 41 && hasCameraPermission()) {
            startCamera()
        } else {
            toast("Izin kamera diperlukan")
        }
    }

    override fun onDestroy() {
        try {
            recording?.stop()
            liveRecording?.stop()
        } catch (_: Exception) {
        }

        if (::cameraExecutor.isInitialized) {
            cameraExecutor.shutdown()
        }

        super.onDestroy()
    }

    private inner class GridOverlay(
        context: android.content.Context
    ) : View(context) {

        private val paint = Paint(
            Paint.ANTI_ALIAS_FLAG
        ).apply {
            color = 0x88FFFFFF.toInt()
            strokeWidth = dp(1).toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            for (index in 1..2) {
                val x = width * index / 3f
                val y = height * index / 3f

                canvas.drawLine(
                    x,
                    0f,
                    x,
                    height.toFloat(),
                    paint
                )

                canvas.drawLine(
                    0f,
                    y,
                    width.toFloat(),
                    y,
                    paint
                )
            }
        }
    }
}
