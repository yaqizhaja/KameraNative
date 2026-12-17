package com.kameranative.app

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.camera.core.*
import androidx.camera.core.Camera as CameraX
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.*

class MainActivity : ComponentActivity() {
    private lateinit var preview: PreviewView
    private lateinit var root: FrameLayout
    private lateinit var cameraExecutor: ExecutorService
    private var provider: ProcessCameraProvider? = null
    private var camera: CameraX? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var liveRecording: Recording? = null
    private var liveVideoFile: File? = null
    private var liveJpegBytes: ByteArray? = null
    private var liveStarted = false
    private var lens = CameraSelector.LENS_FACING_BACK
    private var mode = 1 // Video, Foto, Potret, Malam, Persegi
    private var filter = 0
    private var ratio = 0
    private var timerSeconds = 0
    private var livePhoto = false
    private var gridEnabled = true
    private var torch = false
    private var photoFlashMode = ImageCapture.FLASH_MODE_OFF
    private var flashControl: TextView? = null
    private var liveControl: TextView? = null
    private var filterControl: TextView? = null
    private var timerControl: TextView? = null
    private var ratioControl: TextView? = null
    private var gridControl: TextView? = null
    private var supportedZoomMin = 1f
    private var supportedZoomMax = 1f
    private var zoom = 1f
    private var exposure = 0
    private var fps = 30
    private var videoQuality = Quality.FHD
    private var latestUri: Uri? = null
    private var busy = false
    private lateinit var status: TextView
    private lateinit var modeStrip: LinearLayout
    private lateinit var shutter: TextView
    private lateinit var grid: GridOverlay
    private lateinit var zoomStrip: LinearLayout
    private val modeNames = listOf("VIDEO", "FOTO", "POTRET", "MALAM", "PERSEGI")
    private val filterNames = listOf("Asli", "Vivid", "Vivid Hangat", "Vivid Dingin", "Dramatic", "Dramatic Hangat", "Dramatic Dingin", "Mono", "Silvertone", "Noir")
    private val cameraPermission = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        cameraExecutor = Executors.newSingleThreadExecutor()
        buildUi()
        if (hasCameraPermission()) startCamera() else ActivityCompat.requestPermissions(this, cameraPermission, 41)
    }

    private fun hasCameraPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) { if (::status.isInitialized) runOnUiThread { status.text = s } }

    private fun buildUi() {
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        root.addView(column, FrameLayout.LayoutParams(-1, -1))
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        top.addView(txt("KAMERA", 12f), LinearLayout.LayoutParams(0, dp(40), 1f))
        flashControl = chip("Flash: Mati") { cyclePhotoFlash() }
        top.addView(flashControl)
        liveControl = chip("LIVE") { livePhoto = !livePhoto; refreshUi(); toast(if (livePhoto) "Live Photo aktif • satu file Motion Photo" else "Live Photo mati") }
        top.addView(liveControl)
        top.addView(chip("⋯") { showSettings() })
        column.addView(top)

        val stage = FrameLayout(this)
        preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        stage.addView(preview, FrameLayout.LayoutParams(-1, -1))
        grid = GridOverlay(this).apply { visibility = View.VISIBLE }
        stage.addView(grid, FrameLayout.LayoutParams(-1, -1))
        stage.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> true
                MotionEvent.ACTION_UP -> { focusAt(event.x, event.y); true }
                else -> true
            }
        }
        column.addView(stage, LinearLayout.LayoutParams(-1, 0, 1f))

        zoomStrip = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(7), 0, dp(3)) }
        column.addView(zoomStrip)
        status = txt("KAMERA", 11f).apply { gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(5)) }
        column.addView(status)

        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(dp(14), dp(5), dp(14), dp(5)) }
        controls.addView(chip("▣") { openGallery() }, LinearLayout.LayoutParams(0, dp(62), 1f))
        shutter = txt("●", 54f).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener { captureOrRecord() }
        }
        controls.addView(shutter, LinearLayout.LayoutParams(dp(92), dp(72)))
        controls.addView(chip("⇄") { switchCamera() }, LinearLayout.LayoutParams(0, dp(62), 1f))
        column.addView(controls)

        val modeArea = FrameLayout(this).apply { setPadding(dp(8), dp(3), dp(8), dp(14)) }
        modeStrip = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        modeNames.forEachIndexed { i, n ->
            val b = chip(n) { setMode(i) }
            modeStrip.addView(b, LinearLayout.LayoutParams(0, dp(42), 1f))
        }
        // Quick controls live in the native glass strip; unsupported hardware controls are hidden after bind.
        val quick = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(2), dp(8), dp(6)) }
        filterControl = chip("Asli ▾") { showFilterPicker() }; quick.addView(filterControl)
        timerControl = chip("Timer: Mati") { timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }; refreshUi() }; quick.addView(timerControl)
        ratioControl = chip("4:3") { ratio = (ratio + 1) % 3; refreshUi() }; quick.addView(ratioControl)
        gridControl = chip("Grid") { gridEnabled = !gridEnabled; refreshUi() }; quick.addView(gridControl)
        modeArea.addView(quick, FrameLayout.LayoutParams(-1, dp(44), Gravity.BOTTOM))
        modeArea.addView(modeStrip)
        column.addView(modeArea)
        setContentView(root)
        refreshUi()
    }

    private fun txt(s: String, size: Float) = TextView(this).apply {
        text = s; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
    }
    private fun chip(s: String, action: () -> Unit) = TextView(this).apply {
        text = s; textSize = 12f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        setPadding(dp(10), dp(7), dp(10), dp(7))
        background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xAAFFFFFF.toInt(), 0x553A3A42, 0x88303038.toInt())
        ).apply {
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), 0x99FFFFFF.toInt())
        }
        elevation = dp(5).toFloat()
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        setOnClickListener { action() }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            provider = future.get()
            bindUseCases()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindUseCases() {
        val p = provider ?: return
        val previewCase = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setJpegQuality(96).build()
        val recorder = Recorder.Builder().setQualitySelector(
            QualitySelector.fromOrderedList(listOf(videoQuality, Quality.FHD, Quality.HD, Quality.SD).distinct(),
                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
        ).build()
        videoCapture = VideoCapture.withOutput(recorder)
        try {
            p.unbindAll()
            val selector = CameraSelector.Builder().requireLensFacing(lens).build()
            camera = p.bindToLifecycle(this, selector, previewCase, imageCapture, videoCapture)
            camera?.let { cam ->
                val zs = cam.cameraInfo.zoomState.value
                supportedZoomMin = zs?.minZoomRatio ?: 1f
                supportedZoomMax = zs?.maxZoomRatio ?: 1f
                if (!cam.cameraInfo.hasFlashUnit()) flashControl?.visibility = View.GONE
                else flashControl?.visibility = View.VISIBLE
                val ev = cam.cameraInfo.exposureState.exposureCompensationRange
                // Exposure entry is hidden when the device exposes no compensation range.
                exposure = exposure.coerceIn(ev.lower, ev.upper)
            }
            imageCapture?.flashMode = photoFlashMode
            camera?.cameraControl?.setZoomRatio(zoom.coerceIn(supportedZoomMin, supportedZoomMax))
            camera?.cameraControl?.setExposureCompensationIndex(exposure)
            refreshUi()
            toast("CameraX aktif")
        } catch (e: Exception) { toast("Kamera tidak dapat dibuka: ${e.localizedMessage}") }
    }

    private fun refreshUi() {
        if (!::status.isInitialized) return
        for (i in 0 until modeStrip.childCount) {
            val v = modeStrip.getChildAt(i)
            v.alpha = if (i == mode) 1f else .55f
            (v as? TextView)?.setTextColor(if (i == mode) 0xFFB8D7FF.toInt() else Color.WHITE)
        }
        grid.visibility = if (gridEnabled) View.VISIBLE else View.GONE
        shutter.text = if (mode == 0 && recording != null) "■" else "●"
        liveControl?.visibility = if (mode == 0 || lens == CameraSelector.LENS_FACING_FRONT) View.GONE else View.VISIBLE
        liveControl?.text = if (livePhoto) "LIVE ●" else "LIVE"
        filterControl?.text = filterNames[filter] + " ▾"
        timerControl?.text = "Timer: ${if (timerSeconds == 0) "Mati" else "${timerSeconds}s"}"
        ratioControl?.text = listOf("4:3", "16:9", "1:1")[ratio]
        gridControl?.text = if (gridEnabled) "Grid ●" else "Grid"
        flashControl?.text = when (photoFlashMode) { ImageCapture.FLASH_MODE_AUTO -> "Flash Auto"; ImageCapture.FLASH_MODE_ON -> "Flash On"; else -> "Flash Off" }
        status.text = "${modeNames[mode]}  •  ${filterNames[filter]}  •  ${zoom}×"
        zoomStrip.removeAllViews()
        val zoomStops = listOf(0.5f, 1f, 2f, 3f, 5f).filter { it >= supportedZoomMin - 0.01f && it <= supportedZoomMax + 0.01f }
        (if (zoomStops.isEmpty()) listOf(1f) else zoomStops).forEach { z ->
            zoomStrip.addView(chip("${z}×") { setZoom(z) })
        }
    }

    private fun setMode(i: Int) {
        if (busy || recording != null) return
        mode = i.coerceIn(0, 4)
        refreshUi()
        toast(when (mode) {
            2 -> "Potret: pemrosesan software"
            3 -> "Malam: peningkatan terang software"
            else -> modeNames[mode]
        })
    }

    private fun setZoom(z: Float) {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        zoom = z.coerceIn(state.minZoomRatio, state.maxZoomRatio)
        camera?.cameraControl?.setZoomRatio(zoom)
        refreshUi()
    }

    private fun switchCamera() {
        if (busy || recording != null) return
        lens = if (lens == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        zoom = 1f
        bindUseCases()
    }

    private fun cyclePhotoFlash() {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) { flashControl?.visibility = View.GONE; return }
        photoFlashMode = when (photoFlashMode) {
            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        imageCapture?.flashMode = photoFlashMode
        refreshUi()
        toast(when (photoFlashMode) {
            ImageCapture.FLASH_MODE_AUTO -> "Flash otomatis saat jepretan membutuhkan cahaya"
            ImageCapture.FLASH_MODE_ON -> "Flash menyala saat foto diambil"
            else -> "Flash foto mati"
        })
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) { toast("Lampu kilat tidak tersedia"); return }
        torch = !torch
        cam.cameraControl.enableTorch(torch)
        toast(if (torch) "Lampu video aktif" else "Lampu video mati")
    }

    private fun focusAt(x: Float, y: Float) {
        val point = preview.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point).setAutoCancelDuration(4, java.util.concurrent.TimeUnit.SECONDS).build()
        camera?.cameraControl?.startFocusAndMetering(action)
        toast("Fokus diperbarui")
    }

    private fun captureOrRecord() {
        if (busy) return
        if (mode == 0) { toggleVideo(); return }
        if (recording != null) return
        busy = true
        val waitMs = timerSeconds * 1000L
        if (waitMs > 0) {
            toast("Timer ${timerSeconds} detik")
            shutter.postDelayed({ if (livePhoto) takeLivePhoto() else takePhoto(); }, waitMs)
        } else if (livePhoto) takeLivePhoto() else takePhoto()
    }

    private fun takePhoto() {
        val capture = imageCapture
        if (capture == null) { busy = false; return }
        val callback = object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val bitmap = imageProxyToBitmap(image)
                    image.close()
                    val processed = processImage(bitmap)
                    val uri = saveBitmap(processed)
                    latestUri = uri
                    toast("Foto tersimpan di DCIM/Kamera")
                    if (mode == 2) toast("Potret: hasil dengan blur radial tersimpan")
                    if (mode == 3) toast("Malam: hasil foto diproses")
                } catch (e: Exception) { toast("Gagal memproses foto: ${e.localizedMessage}") }
                finally { busy = false; runOnUiThread { refreshUi() } }
            }
            override fun onError(exception: ImageCaptureException) {
                busy = false; toast("Gagal mengambil foto: ${exception.message}")
            }
        }
        capture.flashMode = photoFlashMode
        capture.takePicture(cameraExecutor, callback)
    }

    /** Records a short native CameraX clip while capturing the still image, then packages
     *  both streams into one JPEG using the Google Camera Motion Photo XMP convention. */
    private fun takeLivePhoto() {
        val vc = videoCapture
        val capture = imageCapture
        if (vc == null || capture == null) { busy = false; toast("Live Photo tidak tersedia pada sesi kamera ini"); return }
        val clip = File(cacheDir, "live_${System.currentTimeMillis()}.mp4")
        liveVideoFile = clip
        liveJpegBytes = null
        liveStarted = false
        val options = FileOutputOptions.Builder(clip).build()
        val pending = vc.output.prepareRecording(this, options)
        liveRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    liveStarted = true
                    toast("Live Photo • merekam momen…")
                    capture.flashMode = photoFlashMode
                    capture.takePicture(cameraExecutor, object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) {
                            try {
                                val bitmap = processImage(imageProxyToBitmap(image))
                                val stream = ByteArrayOutputStream()
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, stream)
                                liveJpegBytes = stream.toByteArray()
                            } catch (e: Exception) {
                                runOnUiThread { toast("Gagal mengambil foto Live: ${e.localizedMessage}") }
                            } finally { image.close() }
                            runOnUiThread { shutter.postDelayed({ liveRecording?.stop() }, 1300L) }
                        }
                        override fun onError(exception: ImageCaptureException) {
                            runOnUiThread { toast("Foto Live gagal: ${exception.message}"); liveRecording?.stop() }
                        }
                    })
                }
                is VideoRecordEvent.Finalize -> {
                    liveRecording = null
                    val jpeg = liveJpegBytes
                    val video = liveVideoFile
                    if (event.hasError() || jpeg == null || video == null || !video.exists() || video.length() == 0L) {
                        busy = false
                        toast("Live Photo gagal dibuat; coba lagi dengan kamera belakang")
                        video?.delete()
                        return@start
                    }
                    cameraExecutor.execute {
                        try {
                            val motionJpeg = buildMotionPhotoJpeg(jpeg, video.readBytes())
                            val uri = saveJpegBytes(motionJpeg)
                            runOnUiThread { latestUri = uri; busy = false; toast("Live Photo tersimpan sebagai satu file JPEG") ; refreshUi() }
                        } catch (e: Exception) {
                            runOnUiThread { busy = false; toast("Gagal menggabungkan Live Photo: ${e.localizedMessage}"); refreshUi() }
                        } finally { video.delete() }
                    }
                }
            }
        }
    }

    private fun buildMotionPhotoJpeg(jpeg: ByteArray, mp4: ByteArray): ByteArray {
        if (jpeg.size < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte())
            throw IllegalArgumentException("Data foto bukan JPEG")
        val xmp = """
            <?xpacket begin="﻿" id="W5M0MpCehiHzreSzNTczkc9d"?>
            <x:xmpmeta xmlns:x="adobe:ns:meta/">
             <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
              <rdf:Description rdf:about="" xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
               GCamera:MotionPhoto="1" GCamera:MotionPhotoVersion="1"
               GCamera:MicroVideo="1" GCamera:MicroVideoVersion="1"
               GCamera:MicroVideoOffset="${mp4.size}" GCamera:MicroVideoPresentationTimestampUs="-1"/>
             </rdf:RDF>
            </x:xmpmeta>
            <?xpacket end="w"?>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val header = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)
        val payload = header + xmp
        val segmentLength = payload.size + 2
        if (segmentLength > 65535) throw IllegalStateException("Metadata XMP terlalu besar")
        val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (segmentLength shr 8).toByte(), segmentLength.toByte()) + payload
        return jpeg.copyOfRange(0, 2) + app1 + jpeg.copyOfRange(2, jpeg.size) + mp4
    }

    private fun saveJpegBytes(bytes: ByteArray): Uri {
        val name = "MOTION_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Kamera")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Tidak dapat membuat file di galeri")
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("Tidak dapat menulis file")
        } catch (e: Exception) {
            contentResolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining()); buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val matrix = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    }

    private fun processImage(source: Bitmap): Bitmap {
        val targetRatio = when {
            mode == 4 -> 1f
            ratio == 0 -> 3f / 4f
            ratio == 1 -> 9f / 16f
            else -> 1f
        }
        val portraitRatio = source.height.toFloat() / source.width
        val cropRatio = if (source.height >= source.width) targetRatio else 1f / targetRatio
        var w = source.width; var h = source.height
        if (w.toFloat() / h > cropRatio) w = (h * cropRatio).toInt() else h = (w / cropRatio).toInt()
        val cropped = Bitmap.createBitmap(source, (source.width-w)/2, (source.height-h)/2, w, h)
        val output = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val cm = ColorMatrix()
        when (filter) {
            1 -> { cm.setSaturation(1.35f) }
            2 -> { cm.setSaturation(1.3f); cm.postConcat(ColorMatrix(floatArrayOf(1.08f,0f,0f,0f,8f, 0f,1.02f,0f,0f,4f, 0f,0f,.94f,0f,0f, 0f,0f,0f,1f,0f))) }
            3 -> { cm.setSaturation(1.25f); cm.postConcat(ColorMatrix(floatArrayOf(.95f,0f,0f,0f,0f, 0f,1f,0f,0f,0f, 0f,0f,1.08f,0f,4f, 0f,0f,0f,1f,0f))) }
            4,5,6 -> { cm.setSaturation(.78f); cm.postConcat(ColorMatrix(floatArrayOf(1.22f,0f,0f,0f,-8f, 0f,1.22f,0f,0f,-8f, 0f,0f,1.22f,0f,-8f, 0f,0f,0f,1f,0f))) }
            7 -> cm.setSaturation(0f)
            8 -> { cm.setSaturation(0f); cm.postConcat(ColorMatrix(floatArrayOf(1.12f,0f,0f,0f,8f, 0f,1.12f,0f,0f,8f, 0f,0f,1.12f,0f,8f, 0f,0f,0f,1f,0f))) }
            9 -> { cm.setSaturation(0f); cm.postConcat(ColorMatrix(floatArrayOf(1.45f,0f,0f,0f,-18f, 0f,1.45f,0f,0f,-18f, 0f,0f,1.45f,0f,-18f, 0f,0f,0f,1f,0f))) }
        }
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(cropped, 0f, 0f, paint)
        if (mode == 2) applyPortraitBlur(output)
        if (mode == 3) applyNightLift(output)
        if (lens == CameraSelector.LENS_FACING_FRONT) {
            val m = Matrix().apply { preScale(-1f, 1f) }
            return Bitmap.createBitmap(output, 0, 0, output.width, output.height, m, true)
        }
        return output
    }

    private fun applyNightLift(b: Bitmap) {
        val c = Canvas(b); val p = Paint()
        p.colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(1.12f,0f,0f,0f,10f, 0f,1.12f,0f,0f,10f, 0f,0f,1.12f,0f,10f, 0f,0f,0f,1f,0f)))
        c.drawBitmap(b.copy(Bitmap.Config.ARGB_8888, true), 0f, 0f, p)
    }

    private fun applyPortraitBlur(b: Bitmap) {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        val blurred = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(blurred); val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        p.shader = shader
        p.maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL)
        c.drawBitmap(b, 0f, 0f, p)
        val center = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val sharp = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = center }
        val path = Path().apply { addOval(RectF(b.width*.2f, b.height*.12f, b.width*.8f, b.height*.9f), Path.Direction.CW) }
        c.drawPath(path, sharp)
        val out = Canvas(b); out.drawBitmap(blurred, 0f, 0f, Paint())
    }

    private fun saveBitmap(bitmap: Bitmap): Uri {
        val name = "IMG_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Kamera")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw Exception("MediaStore gagal")
        contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } ?: throw Exception("Gagal menulis foto")
        return uri
    }

    private fun toggleVideo() {
        if (recording != null) { recording?.stop(); recording = null; shutter.text = "●"; toast("Menghentikan video…"); return }
        val vc = videoCapture ?: return
        val name = "VID_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Kamera")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(values).build()
        var pending = vc.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) pending = pending.withAudioEnabled()
        recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> { shutter.text = "■"; toast("MEREKAM VIDEO") }
                is VideoRecordEvent.Finalize -> {
                    recording = null; shutter.text = "●"
                    if (event.hasError()) toast("Video gagal: ${event.error}") else { latestUri = event.outputResults.outputUri; toast("Video tersimpan di DCIM/Kamera") }
                }
            }
        }
    }

    private fun showFilterPicker() {
        android.app.AlertDialog.Builder(this).setTitle("Pilih filter")
            .setSingleChoiceItems(filterNames.toTypedArray(), filter) { dialog, which ->
                filter = which
                refreshUi()
                toast("Filter ${filterNames[filter]} untuk foto berikutnya")
                dialog.dismiss()
            }.setNegativeButton("Tutup", null).show().also { applyGlassDialog(it) }
    }

    private fun showSettings() {
        val labelsList = mutableListOf(
            "Timer: ${if (timerSeconds == 0) "Mati" else "$timerSeconds detik"}",
            "Filter: ${filterNames[filter]}",
            "Rasio: ${listOf("4:3", "16:9", "1:1")[ratio]}",
            "Grid: ${if (gridEnabled) "Aktif" else "Mati"}",
            "Live Photo: ${if (livePhoto) "Aktif (satu file)" else "Mati"}",
            "Resolusi video: ${videoQuality.toString()}"
        )
        val evRange = camera?.cameraInfo?.exposureState?.exposureCompensationRange
        if (evRange != null && (evRange.getLower() != 0 || evRange.getUpper() != 0)) labelsList.add("Exposure: $exposure EV")
        if (camera?.cameraInfo?.hasFlashUnit() == true) labelsList.add("Flash foto: ${when (photoFlashMode) { ImageCapture.FLASH_MODE_AUTO -> "Auto"; ImageCapture.FLASH_MODE_ON -> "On"; else -> "Off" }}")
        labelsList.add("Info fitur")
        val labels = labelsList.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle("Pengaturan • Liquid Glass")
            .setItems(labels) { _, which ->
                when (labels[which].substringBefore(":")) {
                    "Timer" -> { timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }; showSettings() }
                    "Filter" -> showFilterPicker()
                    "Rasio" -> { ratio = (ratio + 1) % 3; refreshUi(); showSettings() }
                    "Grid" -> { gridEnabled = !gridEnabled; refreshUi(); showSettings() }
                    "Live Photo" -> { livePhoto = !livePhoto; refreshUi(); showSettings() }
                    "Resolusi video" -> { videoQuality = when (videoQuality) { Quality.UHD -> Quality.FHD; Quality.FHD -> Quality.HD; else -> Quality.UHD }; bindUseCases() }
                    "Exposure" -> showExposure()
                    "Flash foto" -> { cyclePhotoFlash(); showSettings() }
                    "Info fitur" -> android.app.AlertDialog.Builder(this).setTitle("Tentang kamera")
                        .setMessage("Aplikasi native CameraX tanpa WebView. Flash foto menggunakan mode OFF/AUTO/ON dari ImageCapture agar menyala saat jepretan, bukan lampu senter terus-menerus. Live Photo dikemas menjadi satu JPEG Motion Photo; pemutaran bergantung dukungan galeri bawaan merek HP. Filter diterapkan pada hasil foto. Mode Potret/Malam memakai pemrosesan software sederhana, bukan sensor depth atau multi-frame night mode.")
                        .setPositiveButton("Tutup", null).show()
                }
            }.setNegativeButton("Tutup", null).show().also { applyGlassDialog(it) }
    }

    private fun applyGlassDialog(dialog: android.app.AlertDialog) {
        val glass = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xE6262A32.toInt())
            cornerRadius = dp(26).toFloat()
            setStroke(dp(1), 0x66FFFFFF)
        }
        dialog.window?.setBackgroundDrawable(glass)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            dialog.window?.attributes = dialog.window?.attributes?.apply { blurBehindRadius = dp(28) }
        }
    }

    private fun showExposure() {
        val max = camera?.cameraInfo?.exposureState?.exposureCompensationRange?.getUpper() ?: 0
        val min = camera?.cameraInfo?.exposureState?.exposureCompensationRange?.getLower() ?: 0
        if (max == 0 && min == 0) { toast("Exposure tidak didukung"); return }
        val seek = SeekBar(this).apply { this.max = (max - min).coerceAtLeast(0); progress = (exposure - min).coerceIn(0, this.max) }
        android.app.AlertDialog.Builder(this).setTitle("Exposure (EV)")
            .setView(seek).setPositiveButton("Selesai") { _, _ ->
                exposure = seek.progress + min
                camera?.cameraControl?.setExposureCompensationIndex(exposure)
                toast("Exposure diubah")
            }.setNegativeButton("Batal", null).show().also { applyGlassDialog(it) }
    }

    private fun openGallery() {
        val uri = latestUri
        if (uri != null) {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, contentResolver.getType(uri) ?: "image/*")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try { startActivity(intent); return } catch (_: Exception) {}
        }
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
        }
        try { startActivity(intent) } catch (_: Exception) { toast("Galeri tidak ditemukan") }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && hasCameraPermission()) startCamera() else if (::status.isInitialized) toast("Izin kamera diperlukan")
    }
    override fun onDestroy() { super.onDestroy(); try { recording?.stop() } catch (_: Exception) {}; if (::cameraExecutor.isInitialized) cameraExecutor.shutdown() }

    private inner class GridOverlay(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88FFFFFF.toInt(); strokeWidth = dp(1).toFloat() }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            for (i in 1..2) {
                val x = width * i / 3f; val y = height * i / 3f
                canvas.drawLine(x, 0f, x, height.toFloat(), paint)
                canvas.drawLine(0f, y, width.toFloat(), y, paint)
            }
        }
    }
}
