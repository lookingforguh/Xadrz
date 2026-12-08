package com.xadrz.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent

class ChessAccessibilityService : AccessibilityService() {

    companion object {
        const val TAG = "XadrzAccess"
        const val ACTION_SCREENSHOT = "com.xadrz.app.SCREENSHOT"
        const val EXTRA_BITMAP_PATH = "bitmap_path"

        var instance: ChessAccessibilityService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "AccessibilityService conectado")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Não precisamos reagir a eventos — a captura é sob demanda
    }

    override fun onInterrupt() {
        Log.d(TAG, "AccessibilityService interrompido")
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /**
     * Captura a tela usando a API do AccessibilityService (Android 11+).
     * Retorna o bitmap via callback.
     */
    fun captureScreen(callback: (Bitmap?) -> Unit) {
        try {
            takeScreenshot(
                0, // TAKE_SCREENSHOT_FULLSCREEN
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBitmap = Bitmap.wrapHardwareBuffer(
                            screenshot.hardwareBuffer,
                            screenshot.colorSpace
                        )
                        // Hardware bitmaps não podem ser lidos diretamente, converter para SOFTWARE
                        val bitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        hwBitmap?.recycle()
                        screenshot.hardwareBuffer.close()

                        Log.d(TAG, "Screenshot capturado: ${bitmap?.width}x${bitmap?.height}")
                        callback(bitmap)
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.e(TAG, "Falha ao capturar tela: código $errorCode")
                        callback(null)
                    }
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao capturar tela", e)
            callback(null)
        }
    }
}
