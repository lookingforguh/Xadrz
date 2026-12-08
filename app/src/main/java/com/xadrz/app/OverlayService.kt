package com.xadrz.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

class OverlayService : Service() {

    companion object {
        const val TAG = "XadrzOverlay"
        const val CHANNEL_ID = "xadrz_overlay"
        const val NOTIFICATION_ID = 1
    }

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var fabView: View? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val boardAnalyzer = BoardAnalyzer()

    // Overlay panel views
    private var tvBestMove: TextView? = null
    private var tvEval: TextView? = null
    private var tvStatus: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, createNotification())
        showFab()
    }

    override fun onDestroy() {
        scope.cancel()
        removeFab()
        removeOverlay()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Xadrz Helper",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Helper de xadrez ativo"
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Xadrz Helper")
            .setContentText("Analisando posição…")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    /**
     * Mostra o botão flutuante (FAB) para capturar a tela.
     */
    private fun showFab() {
        val params = WindowManager.LayoutParams(
            160, 160,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 20
            y = 0
        }

        fabView = View(this).apply {
            setBackgroundResource(android.R.drawable.ic_menu_camera)
            alpha = 0.7f
        }

        // Permitir mover o FAB arrastando
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isMoved = false

        fabView?.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isMoved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) isMoved = true
                    params.x = initialX - dx
                    params.y = initialY + dy
                    windowManager.updateViewLayout(fabView, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isMoved) {
                        onFabClick()
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(fabView, params)
    }

    /**
     * Quando o FAB é clicado, captura a tela e analisa.
     */
    private fun onFabClick() {
        val service = ChessAccessibilityService.instance
        if (service == null) {
            showOverlayResult("Ative a Acessibilidade!", "", "❌")
            return
        }

        showOverlayResult("Capturando…", "", "📸")

        // Esconder o FAB temporariamente para não aparecer na screenshot
        fabView?.visibility = View.INVISIBLE

        // Esperar um frame para o FAB sumir, depois capturar
        fabView?.postDelayed({
            service.captureScreen { bitmap ->
                fabView?.visibility = View.VISIBLE

                if (bitmap == null) {
                    showOverlayResult("Falha na captura", "", "❌")
                    return@captureScreen
                }

                analyzeAndSuggest(bitmap)
            }
        }, 200)
    }

    /**
     * Analisa a screenshot e mostra a sugestão do melhor lance.
     */
    private fun analyzeAndSuggest(screenshot: Bitmap) {
        scope.launch {
            showOverlayResult("Analisando…", "", "🔍")

            val region = withContext(Dispatchers.Default) {
                boardAnalyzer.findBoard(screenshot)
            }

            if (region == null) {
                showOverlayResult("Tabuleiro não encontrado", "Abra o app de xadrez", "❌")
                screenshot.recycle()
                return@launch
            }

            val result = withContext(Dispatchers.Default) {
                boardAnalyzer.analyze(screenshot, region)
            }

            screenshot.recycle()

            // Por enquanto, mostrar a FEN detectada
            // Quando o Stockfish estiver integrado, buscar melhor lance
            val fenShort = result.fen.take(30) + "…"
            showOverlayResult(
                "Posição detectada",
                fenShort,
                if (result.isWhiteBottom) "♙" else "♟"
            )

            // TODO: Integrar com StockfishEngine para obter o melhor lance
            // val engine = StockfishEngine()
            // val bestMove = engine.getBestMove(result.fen)
            // showOverlayResult("Melhor: ${bestMove.from}→${bestMove.to}", "Eval: ${bestMove.eval}", "♟")
        }
    }

    /**
     * Mostra ou atualiza o painel overlay com o resultado.
     */
    private fun showOverlayResult(title: String, detail: String, icon: String) {
        if (overlayView == null) {
            createOverlayPanel()
        }

        tvBestMove?.text = title
        tvEval?.text = detail
        tvStatus?.text = icon
    }

    private fun createOverlayPanel() {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 100
        }

        overlayView = View.inflate(this, android.R.layout.simple_list_item_2, null)?.apply {
            setBackgroundColor(0xDD1A1A1A.toInt())
            setPadding(32, 16, 32, 16)
        }

        // Usar TextViews do layout simples
        tvBestMove = overlayView?.findViewById(android.R.id.text1)
        tvEval = overlayView?.findViewById(android.R.id.text2)

        tvBestMove?.setTextColor(0xFFE8E8E8.toInt())
        tvBestMove?.textSize = 16f
        tvEval?.setTextColor(0xFF5B8DEF.toInt())
        tvEval?.textSize = 12f

        // Criar um TextView separado para o ícone
        tvStatus = TextView(this).apply {
            textSize = 24f
            setPadding(8, 0, 0, 0)
        }

        // Fechar ao tocar
        overlayView?.setOnClickListener {
            removeOverlay()
        }

        try {
            windowManager.addView(overlayView, params)
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao criar overlay", e)
        }
    }

    private fun removeOverlay() {
        try {
            overlayView?.let { windowManager.removeView(it) }
        } catch (_: Exception) {}
        overlayView = null
        tvBestMove = null
        tvEval = null
        tvStatus = null
    }

    private fun removeFab() {
        try {
            fabView?.let { windowManager.removeView(it) }
        } catch (_: Exception) {}
        fabView = null
    }
}
