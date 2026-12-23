package com.novz1221.opencodeapk

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket

/** Captures the screen in realtime and exposes /latest.jpg + /control?tap=x,y on 127.0.0.1:4101. */
class ScreenControlService : Service() {
    private val thread = HandlerThread("OpenCodeScreen")
    private var handler: Handler? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var server: ServerSocket? = null
    @Volatile
    private var running = false
    @Volatile
    private var latestJpeg = ByteArray(0)
    private var lastFrameMs = 0L

    override fun onCreate() {
        super.onCreate()
        thread.start()
        handler = Handler(thread.looper)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Tangkap layar OpenCode", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1002, notification())
        if (running) return START_STICKY
        val data = intent?.getParcelableExtra<Intent>("data")
        val code = intent?.getIntExtra("result_code", 0) ?: 0
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            projection = mpm.getMediaProjection(code, data)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, handler)

            val metrics = resources.displayMetrics
            val w = 720
            val h = (metrics.heightPixels.toFloat() * w / metrics.widthPixels).toInt().coerceAtLeast(1)
            displaySize = metrics.widthPixels to metrics.heightPixels

            imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
            imageReader?.setOnImageAvailableListener({ reader ->
                val now = System.currentTimeMillis()
                if (now - lastFrameMs < 800) {
                    reader.acquireLatestImage()?.close()
                    return@setOnImageAvailableListener
                }
                lastFrameMs = now
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val plane = image.planes[0]
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bitmap.copyPixelsFromBuffer(plane.buffer)
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 62, out)
                    bitmap.recycle()
                    latestJpeg = out.toByteArray()
                    val dir = File(filesDir, "screen")
                    dir.mkdirs()
                    File(dir, "latest.jpg").writeBytes(latestJpeg)
                } catch (e: Exception) {
                    Log.w(TAG, "frame error: ${e.message}")
                } finally {
                    image.close()
                }
            }, handler)

            virtualDisplay = projection?.createVirtualDisplay(
                "opencode_screen", w, h, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface, null, handler
            )
            startHttp()
        } catch (e: Exception) {
            Log.e(TAG, "start error", e)
            stopSelf()
        }
        return START_STICKY
    }

    private fun notification(): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_opencode)
        .setContentTitle("OpenCode: tangkap layar aktif")
        .setContentText("http://127.0.0.1:4101/latest.jpg")
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    private fun startHttp() {
        Thread({
            try {
                val srv = ServerSocket(4101, 4, InetAddress.getByName("127.0.0.1"))
                server = srv
                while (running && !srv.isClosed) {
                    val sock = try { srv.accept() } catch (_: Exception) { break }
                    Thread({ handle(sock) }).start()
                }
            } catch (e: Exception) {
                Log.e(TAG, "http error", e)
            }
        }, "OpenCodeScreenHttp").start()
    }

    private fun handle(sock: java.net.Socket) {
        try {
            sock.soTimeout = 3000
            val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine().orEmpty()
            val output = sock.getOutputStream()
            val ctl = OpenCodeAccessibilityService.instance
            val (dw, dh) = displaySize
            when {
                line.startsWith("GET /latest.jpg") -> {
                    output.write("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${latestJpeg.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(latestJpeg)
                }
                line.startsWith("GET /control?tap=") -> {
                    val p = line.substringAfter("tap=").substringBefore(' ')
                    val parts = p.split(',')
                    val x = parts.getOrNull(0)?.toFloatOrNull()
                    val y = parts.getOrNull(1)?.toFloatOrNull()
                    val ok = if (x != null && y != null && ctl != null) ctl.tap(x * dw, y * dh) else false
                    respond(output, if (ok) "ok" else "no-accessibility")
                }
                line.startsWith("GET /control?swipe=") -> {
                    val p = line.substringAfter("swipe=").substringBefore(' ')
                    val parts = p.split(',')
                    val nums = parts.mapNotNull { it.toFloatOrNull() }
                    val ok = if (nums.size == 4 && ctl != null)
                        ctl.swipe(nums[0] * dw, nums[1] * dh, nums[2] * dw, nums[3] * dh)
                    else false
                    respond(output, if (ok) "ok" else "no-accessibility")
                }
                line.startsWith("GET /ui.xml") -> {
                    val path = ctl?.dumpUi(this).orEmpty()
                    val body = if (path.isNotBlank()) File(path).readBytes() else "no-accessibility".toByteArray()
                    output.write("HTTP/1.1 200 OK\r\nContent-Type: text/xml\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(body)
                }
                else -> respond(output, "OpenCode screen bridge. GET /latest.jpg | /ui.xml | /control?tap=x,y | /control?swipe=x1,y1,x2,y2 (0..1 normalized)")
            }
            output.flush()
        } catch (_: Exception) {
        } finally {
            try { sock.close() } catch (_: Exception) {}
        }
    }

    private fun respond(out: java.io.OutputStream, text: String) {
        val bytes = text.toByteArray()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
    }

    override fun onDestroy() {
        running = false
        try { server?.close() } catch (_: Exception) {}
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { imageReader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        try { handler?.looper?.quitSafely() } catch (_: Exception) {}
        thread.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "OpenCodeScreen"
        private const val CHANNEL = "opencode_screen"
        var displaySize: Pair<Int, Int> = 1080 to 2400
    }
}
