package com.tracolivre.automator

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class DrawingAccessibilityService : AccessibilityService() {
    private enum class AreaSelectionMode {
        TWO_CORNERS,
        DRAG
    }

    companion object {
        const val PREFERENCES = "drawing_flow"
        const val KEY_TARGET_PACKAGE = "target_package"
        const val KEY_TARGET_LABEL = "target_label"
        const val KEY_IMAGE_ASPECT = "image_aspect"
        const val KEY_AWAITING_TARGET = "awaiting_target"
        const val KEY_PLAN_READY = "plan_ready"
        const val KEY_IS_DRAWING = "is_drawing"
        const val KEY_IS_PAUSED = "is_paused"
        const val KEY_DRAWING_SPEED = "drawing_speed"
        const val KEY_LINE_ART_ENABLED = "line_art_enabled"
        const val KEY_STATUS = "status"
        private const val KEY_SAVED_AREA_LEFT = "saved_area_left"
        private const val KEY_SAVED_AREA_TOP = "saved_area_top"
        private const val KEY_SAVED_AREA_RIGHT = "saved_area_right"
        private const val KEY_SAVED_AREA_BOTTOM = "saved_area_bottom"
        private const val KEY_SAVED_AREA_SCREEN_ASPECT = "saved_area_screen_aspect"
        private const val KEY_SAVED_AREA_TARGET = "saved_area_target"
        private const val KEY_MENU_BUBBLE_X = "menu_bubble_x"
        private const val KEY_MENU_BUBBLE_Y = "menu_bubble_y"
        private const val KEY_MENU_PANEL_X = "menu_panel_x"
        private const val KEY_MENU_PANEL_Y = "menu_panel_y"

        const val DEFAULT_DRAWING_SPEED = 1000
        const val MIN_DRAWING_SPEED = 250
        const val MAX_DRAWING_SPEED = 2000
        private const val INTER_STROKE_ESTIMATE_MS = 60L
        private const val MAX_STROKE_DURATION_MS = 2200L
        private const val AREA_SELECTION_TIMEOUT_MS = 120_000L
        private const val AUTO_START_DELAY_MS = 900L
        private const val MAX_CANCELLED_RETRIES = 3
        private const val CANCELLED_RETRY_DELAY_MS = 350L
        private const val QUICK_ACCESS_HIDE_DELAY_MS = 500L
        private const val QUICK_ACCESS_IDLE_ALPHA = 0.5f
        private const val TAG = "DrawingAccessibility"
        // Fractions are relative to the embedded game screen, not the full reference image.
        private const val BOARD_LEFT_FRACTION = 0.135f
        private const val BOARD_TOP_FRACTION = 0.073f
        private const val BOARD_RIGHT_FRACTION = 0.865f
        private const val BOARD_BOTTOM_FRACTION = 0.835f

        @Volatile
        var isConnected = false
            private set

        @Volatile
        private var connectedInstance: DrawingAccessibilityService? = null

        fun deactivateConnectedService() {
            connectedInstance?.deactivateForUser()
        }

        private fun isLineArtEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .getBoolean(KEY_LINE_ART_ENABLED, false)

        fun isEnabled(context: Context): Boolean {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val expected = ComponentName(context, DrawingAccessibilityService::class.java)
            return enabledServices.split(':').any { entry ->
                ComponentName.unflattenFromString(entry) == expected
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val hideQuickAccessRunnable = Runnable {
        if (!targetIsForeground && !MainActivity.isInForeground) {
            removeQuickAccessPanel()
            quickAccessBubble?.alpha = QUICK_ACCESS_IDLE_ALPHA
        }
    }
    private lateinit var windowManager: WindowManager
    private var promptView: View? = null
    private var progressView: View? = null
    private var progressLabel: TextView? = null
    private var quickAccessBubble: View? = null
    private var quickAccessPanel: View? = null
    private var selectionView: AreaSelectionView? = null
    private val areaSelectionTimeout = Runnable {
        if (selectionView != null) {
            cancelFlow("Seleção cancelada automaticamente após 2 minutos sem interação.")
        }
    }
    private var previewView: BoardPreviewView? = null
    private var targetPackage: String? = null
    private var strokes: List<TraceStroke> = emptyList()
    private var strokeDurations: List<Long> = emptyList()
    private var drawingSpeedPixelsPerSecond = DEFAULT_DRAWING_SPEED.toFloat()
    private var estimatedRemainingMillis = 0L
    private var drawingBounds: RectF? = null
    private var nextStroke = 0
    private var isDrawing = false
    private var isPaused = false
    private var targetIsForeground = false
    private var cancelledRetryCount = 0

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "Serviço de acessibilidade conectado pelo sistema.")
        connectedInstance = this
        isConnected = true
        if (isLineArtEnabled(this)) {
            markServiceConnected()
        } else {
            deactivateForUser()
        }
    }

    private fun markServiceConnected() {
        isConnected = true
        publishStatus("Acessibilidade ativa.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!isLineArtEnabled(this)) {
            if (isDrawing || isPaused || promptView != null || selectionView != null ||
                previewView != null || quickAccessPanel != null || quickAccessBubble != null
            ) {
                deactivateForUser()
            }
            return
        }
        try {
            handleAccessibilityEvent(event)
        } catch (error: RuntimeException) {
            Log.e(TAG, "Falha ao processar evento de acessibilidade.", error)
            stopDrawing(
                "O serviço encontrou um erro ao acompanhar o app. Desative e ative a Acessibilidade novamente. " +
                    (error.message ?: error.javaClass.simpleName)
            )
        }
    }

    private fun handleAccessibilityEvent(event: AccessibilityEvent?) {
        val eventType = event?.eventType ?: return
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return
        val packageName = event.packageName?.toString() ?: return
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        if (packageName == this.packageName) {
            if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && MainActivity.isInForeground) {
                targetIsForeground = false
                mainHandler.removeCallbacks(hideQuickAccessRunnable)
                removeQuickAccessPanel()
                removeQuickAccessBubble()
                if (isDrawing) {
                    pauseDrawing("Desenho pausado para voltar ao app de controle.", false)
                }
            }
            return
        }
        val wantedPackage = preferences.getString(KEY_TARGET_PACKAGE, null)
        val isTargetApp = packageName == wantedPackage
        val wasTargetForeground = targetIsForeground
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            targetIsForeground = isTargetApp
        } else if (isTargetApp) {
            targetIsForeground = true
        } else {
            return
        }
        if (isTargetApp) {
            mainHandler.removeCallbacks(hideQuickAccessRunnable)
            targetPackage = wantedPackage
            quickAccessBubble?.alpha = 1f
            showQuickAccessBubble()
        } else if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            mainHandler.removeCallbacks(hideQuickAccessRunnable)
            mainHandler.postDelayed(hideQuickAccessRunnable, QUICK_ACCESS_HIDE_DELAY_MS)
        }

        val returnedToTarget = isTargetApp && !wasTargetForeground && targetIsForeground
        if (returnedToTarget &&
            (preferences.getBoolean(KEY_AWAITING_TARGET, false) ||
                (preferences.getBoolean(KEY_PLAN_READY, false) && !isDrawing && !isPaused))
        ) {
            targetPackage = wantedPackage
            val savedArea = loadSavedArea(preferences, wantedPackage)
            preferences.edit()
                .putBoolean(KEY_AWAITING_TARGET, false)
                .putString(
                    KEY_STATUS,
                    if (savedArea == null) {
                        "App de desenho aberto. Configure a área de desenho uma vez."
                    } else {
                        "Usando a área de desenho salva. Iniciando automaticamente..."
                    }
                )
                .apply()
            if (savedArea == null) {
                mainHandler.post { showDrawingPrompt() }
            } else {
                mainHandler.postDelayed({
                    val currentPreferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    if (targetIsForeground && currentPreferences.getBoolean(KEY_PLAN_READY, false) &&
                        !isDrawing && !isPaused
                    ) {
                        startDrawing(savedArea)
                    }
                }, AUTO_START_DELAY_MS)
            }
        } else if (isDrawing && packageName != targetPackage) {
            pauseDrawing("O app de desenho perdeu o foco.", false)
        } else if (isPaused && packageName == targetPackage) {
            mainHandler.post { showResumePrompt() }
        }
    }

    override fun onInterrupt() {
        stopDrawing("Acessibilidade foi interrompida.")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isConnected = false
        Log.w(TAG, "Serviço de acessibilidade desvinculado pelo sistema.")
        publishStatus("A Acessibilidade está ativada nas configurações, mas o serviço foi desconectado.")
        if (!isEnabled(this)) {
            stopService(Intent(this, AccessibilityKeepAliveService::class.java))
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        Log.w(TAG, "Serviço de acessibilidade encerrado pelo sistema.")
        if (connectedInstance === this) connectedInstance = null
        isConnected = false
        isDrawing = false
        isPaused = false
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(KEY_IS_DRAWING, false)
            .apply()
        removePrompt()
        removeProgressOverlay()
        removeQuickAccessPanel()
        removeQuickAccessBubble()
        removeSelectionView()
        removePreviewView()
        super.onDestroy()
    }

    private fun showDrawingPrompt() {
        val targetLabel = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getString(KEY_TARGET_LABEL, null)
            ?: "app selecionado"
        showActionPanel(
            "Desenhar em $targetLabel",
            "Escolha como marcar a lousa. Confira a área antes de iniciar; o app precisa aceitar gestos de toque.",
            listOf(
                "Tocar em dois cantos" to {
                    removePrompt()
                    showAreaSelection(AreaSelectionMode.TWO_CORNERS)
                },
                "Área automática (como na lousa)" to {
                    removePrompt()
                    showPresetAreaSelection()
                },
                "Arrastar para marcar" to {
                    removePrompt()
                    showAreaSelection(AreaSelectionMode.DRAG)
                },
                "Cancelar" to { cancelFlow("Operação cancelada.") }
            )
        )
    }

    @Suppress("DEPRECATION")
    private fun showPresetAreaSelection() {
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val bounds = RectF(
            metrics.widthPixels * BOARD_LEFT_FRACTION,
            metrics.heightPixels * BOARD_TOP_FRACTION,
            metrics.widthPixels * BOARD_RIGHT_FRACTION,
            metrics.heightPixels * BOARD_BOTTOM_FRACTION
        )
        showAreaConfirmation(bounds) { showPresetAreaSelection() }
    }

    private fun showActionPanel(
        title: String,
        message: String,
        actions: List<Pair<String, () -> Unit>>
    ) {
        removePrompt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(10), dp(13), dp(8))
            setBackgroundColor(Color.rgb(36, 36, 58))
        }

        val dragHandle = TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(Color.WHITE)
            contentDescription = "$title. Arraste para mover o menu."
            setPadding(0, 0, 0, dp(4))
        }
        panel.addView(dragHandle)
        panel.addView(TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(Color.rgb(225, 225, 240))
            setPadding(0, dp(4), 0, dp(5))
        })
        actions.forEach { (label, action) ->
            panel.addView(Button(this).apply {
                text = label
                setOnClickListener { action() }
            })
        }

        promptView = panel
        try {
            val screen = resources.displayMetrics
            val panelWidth = minOf(dp(360), (screen.widthPixels - dp(32)).coerceAtLeast(dp(1)))
            val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            val savedPosition = preferences.contains(KEY_MENU_PANEL_X) &&
                preferences.contains(KEY_MENU_PANEL_Y)
            val params = WindowManager.LayoutParams(
                panelWidth,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = preferences.getInt(
                    KEY_MENU_PANEL_X,
                    ((screen.widthPixels - panelWidth) / 2).coerceAtLeast(0)
                ).coerceIn(0, (screen.widthPixels - panelWidth).coerceAtLeast(0))
                y = preferences.getInt(
                    KEY_MENU_PANEL_Y,
                    ((screen.heightPixels - dp(240)) / 2).coerceAtLeast(0)
                ).coerceAtLeast(0)
            }
            attachDragHandle(
                handle = dragHandle,
                windowView = panel,
                params = params,
                positionXKey = KEY_MENU_PANEL_X,
                positionYKey = KEY_MENU_PANEL_Y
            )
            windowManager.addView(panel, params)
            panel.post {
                if (promptView === panel && panel.isAttachedToWindow) {
                    val maxX = (screen.widthPixels - panel.width).coerceAtLeast(0)
                    val maxY = (screen.heightPixels - panel.height).coerceAtLeast(0)
                    val nextX = if (savedPosition) params.x.coerceIn(0, maxX) else maxX / 2
                    val nextY = if (savedPosition) params.y.coerceIn(0, maxY) else maxY / 2
                    if (params.x != nextX || params.y != nextY) {
                        params.x = nextX
                        params.y = nextY
                        windowManager.updateViewLayout(panel, params)
                    }
                }
            }
        } catch (error: RuntimeException) {
            promptView = null
            val message = "Não consegui mostrar os controles sobre o app: ${error.message}"
            publishStatus(message)
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun showQuickAccessBubble() {
        if (quickAccessBubble != null || !isConnected || !targetIsForeground) return
        val screen = resources.displayMetrics
        val bubbleWidth = dp(56)
        val bubbleHeight = dp(48)
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val x = preferences.getInt(
            KEY_MENU_BUBBLE_X,
            screen.widthPixels - bubbleWidth - dp(8)
        ).coerceIn(0, (screen.widthPixels - bubbleWidth).coerceAtLeast(0))
        val y = preferences.getInt(KEY_MENU_BUBBLE_Y, dp(72))
            .coerceIn(0, (screen.heightPixels - bubbleHeight).coerceAtLeast(0))
        val bubble = Button(this).apply {
            text = "WL"
            textSize = 12f
            isAllCaps = false
            minWidth = dp(48)
            minHeight = dp(48)
            setPadding(dp(4), 0, dp(4), 0)
            contentDescription = "Abrir controles do WeeLife Line Art; arraste para mover"
        }
        bubble.setOnClickListener {
                if (quickAccessPanel == null) showQuickAccessPanel() else removeQuickAccessPanel()
        }
        quickAccessBubble = bubble
        val params = WindowManager.LayoutParams(
            bubbleWidth,
            bubbleHeight,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
        attachDragHandle(
            handle = bubble,
            windowView = bubble,
            params = params,
            positionXKey = KEY_MENU_BUBBLE_X,
            positionYKey = KEY_MENU_BUBBLE_Y
        )
        try {
            windowManager.addView(bubble, params)
        } catch (error: RuntimeException) {
            quickAccessBubble = null
            publishStatus("Não consegui mostrar o atalho flutuante: ${error.message}")
        }
    }

    private fun showQuickAccessPanel() {
        removeQuickAccessPanel()
        val screen = resources.displayMetrics
        val panelWidth = minOf(dp(280), screen.widthPixels - dp(24))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(8))
            setBackgroundColor(Color.rgb(36, 36, 58))
        }
        val dragHandle = TextView(this).apply {
            text = "WeeLife Line Art · arraste para mover"
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, dp(6))
            contentDescription = "Arraste para mover o menu"
        }
        panel.addView(dragHandle)
        val status = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getString(KEY_STATUS, null)
            .orEmpty()
        panel.addView(TextView(this).apply {
            text = status
            textSize = 11f
            setTextColor(Color.rgb(225, 225, 240))
            setPadding(0, dp(4), 0, dp(5))
            maxLines = 3
        })

        when {
            isDrawing -> addQuickAction(panel, "Pausar desenho") {
                pauseDrawing("Desenho pausado pelo usuário.", false)
                showQuickAccessPanel()
            }
            isPaused -> addQuickAction(panel, "Continuar desenho") {
                removeQuickAccessPanel()
                continueDrawing()
            }
        }
        if (isDrawing || isPaused) {
            addQuickAction(panel, "Parar desenho") {
                stopDrawing("Desenho interrompido pelo usuário.")
                showQuickAccessPanel()
            }
        }
        if (canRepeatLastDrawing()) {
            addQuickAction(panel, "Desenhar novamente") {
                removeQuickAccessPanel()
                repeatLastDrawing()
            }
        }
        if (getSharedPreferences(PREFERENCES, MODE_PRIVATE).getBoolean(KEY_PLAN_READY, false)) {
            addQuickAction(panel, "Preparação e área de desenho") {
                removeQuickAccessPanel()
                showDrawingPrompt()
            }
        }
        addQuickAction(panel, "Trocar imagem / opções") {
            openMainActivityForConfiguration()
        }
        addQuickAction(panel, "Fechar painel") {
            removeQuickAccessPanel()
        }

        quickAccessPanel = panel
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val bubbleParams = quickAccessBubble?.layoutParams as? WindowManager.LayoutParams
        val defaultX = bubbleParams?.let {
            it.x + dp(56) - panelWidth
        } ?: (screen.widthPixels - panelWidth - dp(8))
        val defaultY = bubbleParams?.let {
            it.y + dp(56)
        } ?: dp(124)
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = preferences.getInt(KEY_MENU_PANEL_X, defaultX)
                .coerceIn(0, (screen.widthPixels - panelWidth).coerceAtLeast(0))
            y = preferences.getInt(KEY_MENU_PANEL_Y, defaultY)
                .coerceIn(0, (screen.heightPixels - dp(220)).coerceAtLeast(0))
        }
        attachDragHandle(
            handle = dragHandle,
            windowView = panel,
            params = params,
            positionXKey = KEY_MENU_PANEL_X,
            positionYKey = KEY_MENU_PANEL_Y
        )
        try {
            windowManager.addView(panel, params)
            panel.post {
                if (quickAccessPanel === panel && panel.isAttachedToWindow) {
                    val maxY = (screen.heightPixels - panel.height).coerceAtLeast(0)
                    if (params.y > maxY) {
                        params.y = maxY
                        windowManager.updateViewLayout(panel, params)
                    }
                }
            }
        } catch (error: RuntimeException) {
            quickAccessPanel = null
            publishStatus("Não consegui abrir os controles flutuantes: ${error.message}")
        }
    }

    private fun attachDragHandle(
        handle: View,
        windowView: View,
        params: WindowManager.LayoutParams,
        positionXKey: String,
        positionYKey: String
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - downX
                    val deltaY = event.rawY - downY
                    if (!dragging &&
                        (abs(deltaX) > touchSlop || abs(deltaY) > touchSlop)
                    ) {
                        dragging = true
                    }
                    if (dragging) {
                        val screen = resources.displayMetrics
                        val viewWidth = windowView.width.takeIf { it > 0 } ?: params.width
                        val viewHeight = windowView.height.takeIf { it > 0 } ?: dp(220)
                        params.x = (startX + deltaX.toInt())
                            .coerceIn(0, (screen.widthPixels - viewWidth).coerceAtLeast(0))
                        params.y = (startY + deltaY.toInt())
                            .coerceIn(0, (screen.heightPixels - viewHeight).coerceAtLeast(0))
                        try {
                            windowManager.updateViewLayout(windowView, params)
                        } catch (error: RuntimeException) {
                            Log.e(TAG, "Não foi possível mover o menu flutuante.", error)
                            publishStatus("Não consegui mover o menu flutuante: ${error.message}")
                            dragging = false
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                            .putInt(positionXKey, params.x)
                            .putInt(positionYKey, params.y)
                            .apply()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        handle.performClick()
                    }
                    dragging = false
                    true
                }
                else -> false
            }
        }
    }

    private fun addQuickAction(panel: LinearLayout, label: String, action: () -> Unit) {
        panel.addView(Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        })
    }

    private fun openMainActivityForConfiguration() {
        removeQuickAccessPanel()
        removeQuickAccessBubble()
        removePrompt()
        removeSelectionView()
        removePreviewView()
        if (isDrawing || isPaused) {
            stopDrawing("Desenho interrompido para alterar a imagem ou as opções.")
        }
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (error: RuntimeException) {
            publishStatus("Não consegui abrir o WeeLife Line Art: ${error.message}")
        }
    }

    private fun removeQuickAccessBubble() {
        quickAccessBubble?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        quickAccessBubble = null
    }

    private fun removeQuickAccessPanel() {
        quickAccessPanel?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        quickAccessPanel = null
    }

    private fun showAreaConfirmation(bounds: RectF, onReselect: () -> Unit) {
        removePreviewView()
        previewView = BoardPreviewView(bounds)
        try {
            windowManager.addView(previewView, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ))
        } catch (error: RuntimeException) {
            previewView = null
            publishStatus("Não consegui mostrar a área marcada: ${error.message}")
            showDrawingPrompt()
            return
        }

        publishStatus("Área marcada. Confira o retângulo antes de desenhar.")
        showActionPanel(
            "Área marcada",
            "Confira a área destacada. Os traços ficarão dentro dela e serão enviados como gestos de toque.",
            listOf(
                "Usar esta área" to {
                    removePrompt()
                    removePreviewView()
                    startDrawing(bounds)
                },
                "Marcar novamente" to {
                    removePrompt()
                    removePreviewView()
                    onReselect()
                },
                "Cancelar" to { cancelFlow("Operação cancelada.") }
            )
        )
    }

    private inner class BoardPreviewView(private val bounds: RectF) : View(this@DrawingAccessibilityService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val clearXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            canvas.drawColor(Color.argb(110, 17, 18, 30))
            val location = IntArray(2)
            getLocationOnScreen(location)
            val localBounds = RectF(
                bounds.left - location[0],
                bounds.top - location[1],
                bounds.right - location[0],
                bounds.bottom - location[1]
            )
            paint.xfermode = clearXfermode
            canvas.drawRect(localBounds, paint)
            paint.xfermode = null
            paint.color = Color.rgb(107, 92, 231)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(4).toFloat()
            canvas.drawRect(localBounds, paint)
            paint.style = Paint.Style.FILL
            canvas.restore()
        }
    }

    private fun showAreaSelection(mode: AreaSelectionMode) {
        mainHandler.removeCallbacks(areaSelectionTimeout)
        val view = AreaSelectionView(mode)
        selectionView = view
        try {
            windowManager.addView(view, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ))
            scheduleAreaSelectionTimeout()
            publishStatus(
                if (mode == AreaSelectionMode.TWO_CORNERS) {
                    "Toque nos cantos superior esquerdo e inferior direito da área."
                } else {
                    "Arraste para contornar a área da lousa."
                }
            )
        } catch (error: RuntimeException) {
            mainHandler.removeCallbacks(areaSelectionTimeout)
            selectionView = null
            publishStatus("Não consegui iniciar a seleção da área: ${error.message}")
        }
    }

    private fun scheduleAreaSelectionTimeout() {
        mainHandler.removeCallbacks(areaSelectionTimeout)
        if (selectionView != null) {
            mainHandler.postDelayed(areaSelectionTimeout, AREA_SELECTION_TIMEOUT_MS)
        }
    }

    private inner class AreaSelectionView(
        private val mode: AreaSelectionMode
    ) : View(this@DrawingAccessibilityService) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val clearXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        private var dragStart: PointF? = null
        private var dragEnd: PointF? = null
        private var firstCorner: PointF? = null
        private var firstMarker: PointF? = null
        private val cancelBounds = RectF()
        private var cancelPressed = false

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            canvas.drawColor(Color.argb(145, 17, 18, 30))
            val start = if (mode == AreaSelectionMode.DRAG) dragStart else null
            val end = if (mode == AreaSelectionMode.DRAG) dragEnd else null
            if (start != null && end != null) {
                val location = IntArray(2)
                getLocationOnScreen(location)
                val bounds = RectF(
                    minOf(start.x, end.x) - location[0],
                    minOf(start.y, end.y) - location[1],
                    maxOf(start.x, end.x) - location[0],
                    maxOf(start.y, end.y) - location[1]
                )
                paint.xfermode = clearXfermode
                canvas.drawRect(bounds, paint)
                paint.xfermode = null
                paint.color = Color.rgb(107, 92, 231)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(4).toFloat()
                canvas.drawRect(bounds, paint)
                paint.style = Paint.Style.FILL
            }
            firstMarker?.let { point ->
                paint.color = Color.rgb(107, 92, 231)
                canvas.drawCircle(point.x, point.y, dp(10).toFloat(), paint)
            }
            canvas.restore()
            paint.color = Color.WHITE
            paint.textSize = dp(18).toFloat()
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(
                if (mode == AreaSelectionMode.TWO_CORNERS) {
                    if (firstCorner == null) {
                        "Toque no canto superior esquerdo da lousa"
                    } else {
                        "Agora toque no canto inferior direito"
                    }
                } else {
                    "Arraste para contornar a área da lousa"
                },
                width / 2f,
                dp(80).toFloat(),
                paint
            )
            cancelBounds.set(
                width - dp(132).toFloat(),
                dp(20).toFloat(),
                width - dp(16).toFloat(),
                dp(68).toFloat()
            )
            paint.color = Color.rgb(117, 42, 63)
            canvas.drawRoundRect(cancelBounds, dp(10).toFloat(), dp(10).toFloat(), paint)
            paint.color = Color.WHITE
            paint.textSize = dp(14).toFloat()
            paint.textAlign = Paint.Align.CENTER
            val cancelTextY = cancelBounds.centerY() - (paint.ascent() + paint.descent()) / 2f
            canvas.drawText("Cancelar", cancelBounds.centerX(), cancelTextY, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                scheduleAreaSelectionTimeout()
                cancelPressed = cancelBounds.contains(event.x, event.y)
                if (cancelPressed) return true
            }
            if (cancelPressed) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_UP -> {
                        val cancel = cancelBounds.contains(event.x, event.y)
                        cancelPressed = false
                        if (cancel) cancelFlow("Seleção cancelada pelo usuário.")
                    }
                    MotionEvent.ACTION_CANCEL -> cancelPressed = false
                }
                return true
            }
            if (mode == AreaSelectionMode.TWO_CORNERS) {
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val point = PointF(event.rawX, event.rawY)
                    val first = firstCorner
                    if (first == null) {
                        firstCorner = point
                        val location = IntArray(2)
                        getLocationOnScreen(location)
                        firstMarker = PointF(point.x - location[0], point.y - location[1])
                        invalidate()
                    } else {
                        finishAreaSelection(first, point) {
                            showAreaSelection(mode)
                        }
                    }
                }
                return true
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStart = PointF(event.rawX, event.rawY)
                    dragEnd = dragStart
                    invalidate()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragStart != null) {
                        dragEnd = PointF(event.rawX, event.rawY)
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val start = dragStart
                    if (start != null) {
                        finishAreaSelection(start, PointF(event.rawX, event.rawY)) {
                            showAreaSelection(mode)
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragStart = null
                    dragEnd = null
                    invalidate()
                }
            }
            return true
        }
    }

    private fun finishAreaSelection(
        first: PointF,
        second: PointF,
        onReselect: () -> Unit
    ) {
        val bounds = RectF(
            minOf(first.x, second.x),
            minOf(first.y, second.y),
            maxOf(first.x, second.x),
            maxOf(first.y, second.y)
        )
        if (bounds.width() < dp(50) || bounds.height() < dp(50)) {
            removeSelectionView()
            publishStatus("A área ficou pequena. Prepare o desenho novamente e marque dois cantos mais distantes.")
            return
        }
        removeSelectionView()
        showAreaConfirmation(bounds, onReselect)
    }

    private fun startDrawing(bounds: RectF) {
        if (!isLineArtEnabled(this)) {
            deactivateForUser()
            return
        }
        try {
            val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            targetPackage = preferences.getString(KEY_TARGET_PACKAGE, targetPackage)
            strokes = DrawingPlanFile.read(this)
            val imageAspect = preferences
                .getFloat(KEY_IMAGE_ASPECT, bounds.width() / bounds.height())
                .coerceAtLeast(0.01f)
            val areaAspect = bounds.width() / bounds.height()
            drawingBounds = if (imageAspect > areaAspect) {
                val fittedHeight = bounds.width() / imageAspect
                RectF(bounds.left, bounds.centerY() - fittedHeight / 2f, bounds.right, bounds.centerY() + fittedHeight / 2f)
            } else {
                val fittedWidth = bounds.height() * imageAspect
                RectF(bounds.centerX() - fittedWidth / 2f, bounds.top, bounds.centerX() + fittedWidth / 2f, bounds.bottom)
            }
        } catch (error: Exception) {
            publishStatus("Não foi possível carregar os traços: ${error.message}")
            return
        }
        saveArea(bounds)
        drawingSpeedPixelsPerSecond = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getInt(KEY_DRAWING_SPEED, DEFAULT_DRAWING_SPEED)
            .coerceIn(MIN_DRAWING_SPEED, MAX_DRAWING_SPEED)
            .toFloat()
        val boundsForEstimate = drawingBounds ?: run {
            stopDrawing("Área de desenho indisponível.")
            return
        }
        strokeDurations = strokes.map { strokeDuration(it, boundsForEstimate) }
        estimatedRemainingMillis = estimateRemainingDuration(0)
        nextStroke = 0
        isDrawing = true
        isPaused = false
        cancelledRetryCount = 0
        targetIsForeground = true
        publishStatus("Desenhando 0 de ${strokes.size} traços...")
        showProgressOverlay()
        dispatchNextBatch()
    }

    @Suppress("DEPRECATION")
    private fun loadSavedArea(preferences: android.content.SharedPreferences, wantedPackage: String?): RectF? {
        if (wantedPackage.isNullOrBlank() ||
            preferences.getString(KEY_SAVED_AREA_TARGET, null) != wantedPackage
        ) return null

        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) return null
        val currentAspect = metrics.widthPixels.toFloat() / metrics.heightPixels
        val savedAspect = preferences.getFloat(KEY_SAVED_AREA_SCREEN_ASPECT, Float.NaN)
        if (!savedAspect.isFinite() || abs(currentAspect - savedAspect) > savedAspect * 0.05f) {
            return null
        }

        val left = preferences.getFloat(KEY_SAVED_AREA_LEFT, Float.NaN)
        val top = preferences.getFloat(KEY_SAVED_AREA_TOP, Float.NaN)
        val right = preferences.getFloat(KEY_SAVED_AREA_RIGHT, Float.NaN)
        val bottom = preferences.getFloat(KEY_SAVED_AREA_BOTTOM, Float.NaN)
        if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite() ||
            left < 0f || top < 0f || right > 1f || bottom > 1f || left >= right || top >= bottom
        ) return null

        val bounds = RectF(
            left * metrics.widthPixels,
            top * metrics.heightPixels,
            right * metrics.widthPixels,
            bottom * metrics.heightPixels
        )
        return bounds.takeIf { it.width() >= dp(50) && it.height() >= dp(50) }
    }

    @Suppress("DEPRECATION")
    private fun saveArea(bounds: RectF) {
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        if (metrics.widthPixels <= 0 || metrics.heightPixels <= 0) return
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        preferences.edit()
            .putFloat(KEY_SAVED_AREA_LEFT, bounds.left / metrics.widthPixels)
            .putFloat(KEY_SAVED_AREA_TOP, bounds.top / metrics.heightPixels)
            .putFloat(KEY_SAVED_AREA_RIGHT, bounds.right / metrics.widthPixels)
            .putFloat(KEY_SAVED_AREA_BOTTOM, bounds.bottom / metrics.heightPixels)
            .putFloat(
                KEY_SAVED_AREA_SCREEN_ASPECT,
                metrics.widthPixels.toFloat() / metrics.heightPixels
            )
            .putString(KEY_SAVED_AREA_TARGET, preferences.getString(KEY_TARGET_PACKAGE, null))
            .apply()
    }

    private fun dispatchNextBatch() {
        if (!isLineArtEnabled(this)) {
            deactivateForUser()
            return
        }
        if (!isDrawing) return
        if (nextStroke >= strokes.size) {
            isDrawing = false
            isPaused = false
            cancelledRetryCount = 0
            removeProgressOverlay()
            getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                .putBoolean(KEY_PLAN_READY, false)
                .apply()
            val completionMessage =
                "Envio concluído: $nextStroke de ${strokes.size} traços aceitos pelo Android. Confira o app de destino."
            publishStatus(completionMessage)
            Toast.makeText(this, completionMessage, Toast.LENGTH_LONG).show()
            return
        }

        val bounds = drawingBounds ?: run {
            stopDrawing("Área de desenho indisponível.")
            return
        }
        val strokeIndex = nextStroke
        val points = strokes[strokeIndex].points
        val gesture = GestureDescription.Builder()
        val path = Path()
        val first = points.first()
        path.moveTo(
            bounds.left + first.x * bounds.width(),
            bounds.top + first.y * bounds.height()
        )
        points.drop(1).forEach { point ->
            path.lineTo(
                bounds.left + point.x * bounds.width(),
                bounds.top + point.y * bounds.height()
            )
        }
        val duration = strokeDurations.getOrNull(strokeIndex) ?: 120L
        gesture.addStroke(GestureDescription.StrokeDescription(path, 0L, duration))
        var callbackHandled = false

        val accepted = dispatchGesture(gesture.build(), object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription) {
                if (callbackHandled) return
                callbackHandled = true
                if (!isDrawing && !isPaused) return
                nextStroke = strokeIndex + 1
                cancelledRetryCount = 0
                estimatedRemainingMillis = estimateRemainingDuration(nextStroke)
                publishStatus("Desenhando $nextStroke de ${strokes.size} traços...")
                if (isDrawing) {
                    updateProgressOverlay()
                    dispatchNextBatch()
                } else {
                    pauseDrawing("Desenho pausado.", true)
                }
            }

            override fun onCancelled(gestureDescription: GestureDescription) {
                if (callbackHandled) return
                callbackHandled = true
                if (isDrawing || isPaused) {
                    retryCancelledStroke()
                }
            }
        }, mainHandler)

        if (!accepted && !callbackHandled) {
            callbackHandled = true
            retryCancelledStroke()
        }
    }

    private fun retryCancelledStroke() {
        if (cancelledRetryCount < MAX_CANCELLED_RETRIES) {
            cancelledRetryCount++
            publishStatus(
                "Repetindo o traço ${nextStroke + 1} de ${strokes.size} porque o Android interrompeu o gesto."
            )
            mainHandler.postDelayed({
                if (isDrawing) dispatchNextBatch()
            }, CANCELLED_RETRY_DELAY_MS)
        } else {
            cancelledRetryCount = 0
            pauseDrawing(
                "O Android recusou o traço ${nextStroke + 1} de ${strokes.size} após 3 tentativas.",
                true
            )
        }
    }

    private fun canRepeatLastDrawing(): Boolean =
        !isDrawing && !isPaused && strokes.isNotEmpty() &&
            nextStroke >= strokes.size && drawingBounds != null

    private fun repeatLastDrawing() {
        if (!isLineArtEnabled(this)) {
            publishStatus("Ative o WeeLife Line Art para repetir o desenho.")
            return
        }
        val bounds = drawingBounds ?: run {
            publishStatus("A área anterior não está disponível. Prepare o desenho novamente.")
            return
        }
        if (!canRepeatLastDrawing()) return

        drawingSpeedPixelsPerSecond = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getInt(KEY_DRAWING_SPEED, DEFAULT_DRAWING_SPEED)
            .coerceIn(MIN_DRAWING_SPEED, MAX_DRAWING_SPEED)
            .toFloat()
        strokeDurations = strokes.map { strokeDuration(it, bounds) }
        estimatedRemainingMillis = estimateRemainingDuration(0)
        nextStroke = 0
        isDrawing = true
        isPaused = false
        cancelledRetryCount = 0
        targetIsForeground = true
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(KEY_PLAN_READY, true)
            .putBoolean(KEY_AWAITING_TARGET, false)
            .apply()
        publishStatus("Repetindo desenho: 0 de ${strokes.size} traços...")
        showProgressOverlay()
        if (isDrawing) dispatchNextBatch()
    }

    private fun showProgressOverlay() {
        removeProgressOverlay()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
            setBackgroundColor(Color.rgb(36, 36, 58))
        }
        progressLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 10f
            text = "Desenhando $nextStroke de ${strokes.size} · ~${formatDuration(estimatedRemainingMillis)} restantes"
        }
        panel.addView(progressLabel)
        panel.addView(Button(this).apply {
            text = "Pausar"
            textSize = 10f
            minHeight = dp(38)
            setPadding(dp(2), 0, dp(2), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                if (isDrawing) pauseDrawing("Solicitando pausa...", false)
            }
        })
        progressView = panel
        try {
            windowManager.addView(panel, WindowManager.LayoutParams(
                dp(96),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            ).apply {
                val screen = resources.displayMetrics
                val bounds = drawingBounds
                val leftSpace = bounds?.left ?: 0f
                val rightSpace = bounds?.let { screen.widthPixels - it.right } ?: 0f
                val topSpace = bounds?.top ?: 0f
                val bottomSpace = bounds?.let { screen.heightPixels - it.bottom } ?: 0f
                val sideMargin = dp(4)
                when {
                    maxOf(leftSpace, rightSpace) >= dp(104).toFloat() -> {
                        gravity = Gravity.TOP or
                            (if (rightSpace >= leftSpace) Gravity.END else Gravity.START)
                        x = sideMargin
                        y = maxOf(dp(8), (screen.heightPixels - dp(180)) / 2)
                    }
                    bottomSpace >= dp(180).toFloat() -> {
                        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                        x = 0
                        y = sideMargin
                    }
                    topSpace >= dp(180).toFloat() -> {
                        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        x = 0
                        y = sideMargin
                    }
                    else -> {
                        gravity = Gravity.TOP or Gravity.END
                        x = sideMargin
                        y = dp(8)
                    }
                }
            })
        } catch (error: RuntimeException) {
            progressView = null
            progressLabel = null
            stopDrawing("Não consegui manter a tela ativa durante o desenho: ${error.message}")
        }
    }

    private fun updateProgressOverlay() {
        progressLabel?.text =
            "Desenhando $nextStroke de ${strokes.size} · ~${formatDuration(estimatedRemainingMillis)} restantes"
    }

    private fun pauseDrawing(message: String, showPrompt: Boolean) {
        isDrawing = false
        isPaused = true
        removeProgressOverlay()
        publishStatus("$message Progresso: $nextStroke de ${strokes.size} traços.")
        if (showPrompt) showResumePrompt() else removePrompt()
    }

    private fun showResumePrompt() {
        if (!isPaused || !targetIsForeground || targetPackage == null) return
        showActionPanel(
            "Desenho pausado",
            "Progresso: $nextStroke de ${strokes.size} traços · ~${formatDuration(estimatedRemainingMillis)} restantes.",
            listOf(
                "Continuar" to {
                    removePrompt()
                    continueDrawing()
                },
                "Parar" to { stopDrawing("Desenho cancelado pelo usuário.") }
            )
        )
    }

    private fun continueDrawing() {
        if (!isLineArtEnabled(this)) {
            deactivateForUser()
            return
        }
        if (!isPaused) return
        isPaused = false
        isDrawing = true
        cancelledRetryCount = 0
        publishStatus("Continuando em $nextStroke de ${strokes.size} traços...")
        showProgressOverlay()
        if (isDrawing) dispatchNextBatch()
    }

    private fun strokeDuration(stroke: TraceStroke, bounds: RectF): Long {
        var pathLength = 0.0
        stroke.points.zipWithNext().forEach { (first, second) ->
            val dx = ((second.x - first.x) * bounds.width()).toDouble()
            val dy = ((second.y - first.y) * bounds.height()).toDouble()
            pathLength += kotlin.math.hypot(dx, dy)
        }
        return (pathLength / drawingSpeedPixelsPerSecond * 1000.0)
            .toLong()
            .coerceIn(120L, MAX_STROKE_DURATION_MS)
    }

    private fun estimateRemainingDuration(startIndex: Int): Long {
        val remaining = strokeDurations.drop(startIndex)
        return remaining.sum() + remaining.size * INTER_STROKE_ESTIMATE_MS
    }

    private fun formatDuration(durationMillis: Long): String {
        val totalSeconds = (durationMillis / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (minutes > 0) "${minutes} min ${seconds} s" else "${seconds} s"
    }

    private fun cancelFlow(message: String) {
        removePrompt()
        removeSelectionView()
        stopDrawing(message)
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(KEY_AWAITING_TARGET, false)
            .apply()
    }

    private fun deactivateForUser() {
        cancelFlow("WeeLife Line Art desativado.")
        removeQuickAccessPanel()
        removeQuickAccessBubble()
        targetIsForeground = false
    }

    private fun stopDrawing(message: String) {
        isDrawing = false
        isPaused = false
        removeProgressOverlay()
        removePrompt()
        removePreviewView()
        drawingBounds = null
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(KEY_PLAN_READY, false)
            .apply()
        publishStatus(message)
    }

    private fun publishStatus(message: String) {
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(KEY_IS_DRAWING, isDrawing)
            .putBoolean(KEY_IS_PAUSED, isPaused)
            .putString(KEY_STATUS, message)
            .apply()
    }

    private fun removePrompt() {
        promptView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        promptView = null
    }

    private fun removeProgressOverlay() {
        progressView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        progressView = null
        progressLabel = null
    }

    private fun removeSelectionView() {
        mainHandler.removeCallbacks(areaSelectionTimeout)
        selectionView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        selectionView = null
    }

    private fun removePreviewView() {
        previewView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        previewView = null
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
