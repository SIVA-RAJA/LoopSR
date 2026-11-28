package com.loopsr.loopsr

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast

enum class StopMode {
    INDEFINITELY,
    FIXED_TIME
}

data class TargetItem(
    var id: Int,
    val isSwipe: Boolean,
    var delayMs: Long = 500L,
    var swipeDurationMs: Long = 500L,
    var primaryView: View? = null,
    var primaryParams: WindowManager.LayoutParams? = null,
    var startView: View? = null,
    var startParams: WindowManager.LayoutParams? = null,
    var lineView: SwipeLineView? = null,
    var lineParams: WindowManager.LayoutParams? = null,
)

class SwipeLineView(context: Context) : View(context) {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    var startX: Float = 0f
    var startY: Float = 0f
    var endX: Float = 0f
    var endY: Float = 0f

    fun updatePoints(sx: Float, sy: Float, ex: Float, ey: Float, strokePx: Float) {
        startX = sx
        startY = sy
        endX = ex
        endY = ey
        linePaint.strokeWidth = strokePx
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawLine(startX, startY, endX, endY, linePaint)
    }
}

class AutoClickerAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AutoClickerAccessibilityService? = null
            private set

        var onStateChanged: (() -> Unit)? = null
    }

    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var touchSlop: Int = 12

    private var toolbarView: LinearLayout? = null
    private var toolbarParams: WindowManager.LayoutParams? = null
    private var playIconView: ToolbarIconView? = null

    private var activeDialogView: View? = null

    private val targets = mutableListOf<TargetItem>()

    var isOverlayVisible: Boolean = false
        private set
    var isRunning: Boolean = false
        private set

    var commonDelayMs: Long = 500L
    var stopMode: StopMode = StopMode.INDEFINITELY
    var fixedTimeMs: Long = 5 * 60 * 1000L // 5 minutes default
    var targetSizeDp: Int = 44
    var toolbarSizeDp: Int = 40

    private var currentIndex: Int = 0
    private var runGeneration: Long = 0L
    private var isDispatchingGesture: Boolean = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                stopClicking()
            }
        }
    }

    private val stopTimerRunnable = Runnable {
        stopClicking()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenOffReceiver, filter)
        }
        onStateChanged?.invoke()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not needed; we only dispatch gestures on user command.
    }

    override fun onInterrupt() {
        stopClicking()
    }

    override fun onDestroy() {
        hideOverlay()
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: IllegalArgumentException) {
        }
        if (instance === this) {
            instance = null
        }
        onStateChanged?.invoke()
        super.onDestroy()
    }

    fun showOverlay() {
        if (isOverlayVisible) return
        isOverlayVisible = true
        createToolbar()
        onStateChanged?.invoke()
    }

    fun hideOverlay() {
        stopClicking()
        dismissDialog()
        removeAllTargets()
        toolbarView?.let { view ->
            safeRemoveView(view)
        }
        toolbarView = null
        toolbarParams = null
        playIconView = null
        isDispatchingGesture = false
        isOverlayVisible = false
        onStateChanged?.invoke()
    }

    fun targetCount(): Int = targets.size

    fun saveCurrentConfig(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || targets.isEmpty()) return false
        val savedTargets = targets.map { t ->
            val p = t.primaryParams
            val sp = t.startParams
            SavedTarget(
                id = t.id,
                isSwipe = t.isSwipe,
                x = if (t.isSwipe) (sp?.x ?: 0) else (p?.x ?: 0),
                y = if (t.isSwipe) (sp?.y ?: 0) else (p?.y ?: 0),
                endX = if (t.isSwipe) (p?.x ?: 0) else 0,
                endY = if (t.isSwipe) (p?.y ?: 0) else 0,
                delayMs = t.delayMs,
                swipeDurationMs = t.swipeDurationMs,
            )
        }
        ConfigStore.saveConfig(
            this,
            SavedConfig(
                name = trimmed,
                commonDelayMs = commonDelayMs,
                stopMode = stopMode,
                fixedTimeMs = fixedTimeMs,
                targets = savedTargets,
            )
        )
        onStateChanged?.invoke()
        return true
    }

    fun loadSavedConfig(name: String): Boolean {
        val cfg = ConfigStore.getConfig(this, name) ?: return false
        if (!isOverlayVisible) {
            showOverlay()
        }
        stopClicking()
        dismissDialog()
        removeAllTargets()

        commonDelayMs = cfg.commonDelayMs
        stopMode = cfg.stopMode
        fixedTimeMs = cfg.fixedTimeMs

        for (saved in cfg.targets) {
            addRestoredTarget(saved)
        }
        onStateChanged?.invoke()
        return true
    }

    private fun addRestoredTarget(saved: SavedTarget) {
        val sizePx = dp(targetSizeDp)
        val startSizePx = (sizePx * 0.68f).toInt()
        val index = targets.size + 1

        if (!saved.isSwipe) {
            val target = TargetItem(
                id = index,
                isSwipe = false,
                delayMs = saved.delayMs.coerceAtLeast(50L),
            )
            val view = createNumberedCircleView(index, sizePx)
            val params = baseOverlayParams(sizePx, sizePx, saved.x, saved.y)
            attachTargetTouchListener(view, params, target, onMoved = null)
            target.primaryView = view
            target.primaryParams = params
            targets.add(target)
            windowManager.addView(view, params)
        } else {
            val target = TargetItem(
                id = index,
                isSwipe = true,
                delayMs = saved.delayMs.coerceAtLeast(50L),
                swipeDurationMs = saved.swipeDurationMs.coerceAtLeast(100L),
            )
            val lineView = SwipeLineView(this)
            val lineParams = baseOverlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                0,
                0,
                touchable = false
            )
            val startView = View(this).apply {
                background = swipeStartDrawable(startSizePx)
            }
            val startParams = baseOverlayParams(startSizePx, startSizePx, saved.x, saved.y)
            val endView = createNumberedCircleView(index, sizePx)
            val endParams = baseOverlayParams(sizePx, sizePx, saved.endX, saved.endY)

            attachTargetTouchListener(startView, startParams, target) { updateSwipeLine(target) }
            attachTargetTouchListener(endView, endParams, target) { updateSwipeLine(target) }

            target.lineView = lineView
            target.lineParams = lineParams
            target.startView = startView
            target.startParams = startParams
            target.primaryView = endView
            target.primaryParams = endParams
            targets.add(target)

            windowManager.addView(lineView, lineParams)
            windowManager.addView(startView, startParams)
            windowManager.addView(endView, endParams)
            updateSwipeLine(target)
        }
    }

    fun applyAppearanceSettings(newTargetSizeDp: Int, newToolbarSizeDp: Int) {
        targetSizeDp = newTargetSizeDp.coerceIn(32, 64)
        toolbarSizeDp = newToolbarSizeDp.coerceIn(32, 56)
        if (isOverlayVisible) {
            val wasRunning = isRunning
            if (wasRunning) stopClicking()
            rebuildToolbar()
            rebuildTargetSizes()
        }
    }

    fun applyConfigSettings(
        newCommonDelayMs: Long,
        newStopMode: StopMode,
        newFixedTimeMs: Long,
        applyToExisting: Boolean = false
    ) {
        commonDelayMs = newCommonDelayMs.coerceAtLeast(50L)
        stopMode = newStopMode
        fixedTimeMs = newFixedTimeMs.coerceAtLeast(1000L)
        if (applyToExisting) {
            targets.forEach { it.delayMs = commonDelayMs }
        }
        onStateChanged?.invoke()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun screenMetrics(): DisplayMetrics {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(dm)
        return dm
    }

    private fun baseOverlayParams(
        width: Int,
        height: Int,
        x: Int,
        y: Int,
        touchable: Boolean = true,
        focusable: Boolean = false
    ): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!focusable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (!touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
    }

    private fun createToolbar() {
        val dm = screenMetrics()
        val btnSize = dp(toolbarSizeDp)
        val pad = dp(6)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.argb(235, 0, 0, 0))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1).coerceAtLeast(2), Color.argb(180, 255, 255, 255))
            }
        }

        fun addButton(type: ToolbarIconType, onClick: () -> Unit): ToolbarIconView {
            val icon = ToolbarIconView(this, type).apply {
                layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
                setOnClickListener { onClick() }
            }
            container.addView(icon)
            return icon
        }

        playIconView = addButton(if (isRunning) ToolbarIconType.PAUSE else ToolbarIconType.PLAY) {
            if (isRunning) stopClicking() else startClicking()
        }

        addButton(ToolbarIconType.ADD) {
            if (!isRunning) addTapTarget()
        }

        addButton(ToolbarIconType.SWIPE) {
            if (!isRunning) addSwipeTarget()
        }

        addButton(ToolbarIconType.REMOVE) {
            if (!isRunning) removeLastTarget()
        }

        addButton(ToolbarIconType.SETTINGS) {
            if (!isRunning) showGlobalSettingsDialog()
        }

        addButton(ToolbarIconType.CLOSE) {
            hideOverlay()
        }

        val dragIcon = ToolbarIconView(this, ToolbarIconType.DRAG).apply {
            layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
        }
        container.addView(dragIcon)

        val params = baseOverlayParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            dp(12),
            (dm.heightPixels * 0.25f).toInt()
        )

        attachDragListener(dragIcon, container, params)

        toolbarView = container
        toolbarParams = params
        windowManager.addView(container, params)
    }

    private fun rebuildToolbar() {
        val prevX = toolbarParams?.x ?: dp(12)
        val prevY = toolbarParams?.y ?: dp(200)
        toolbarView?.let { safeRemoveView(it) }
        toolbarView = null
        toolbarParams = null
        createToolbar()
        toolbarParams?.let { p ->
            p.x = prevX
            p.y = prevY
            toolbarView?.let { v -> safeUpdateView(v, p) }
        }
    }

    private fun rebuildTargetSizes() {
        val sizePx = dp(targetSizeDp)
        val startSizePx = (sizePx * 0.68f).toInt()
        targets.forEach { target ->
            target.primaryParams?.let { p ->
                p.width = sizePx
                p.height = sizePx
                target.primaryView?.let { v ->
                    (v as? TextView)?.background = targetCircleDrawable(sizePx)
                    safeUpdateView(v, p)
                }
            }
            if (target.isSwipe) {
                target.startParams?.let { sp ->
                    sp.width = startSizePx
                    sp.height = startSizePx
                    target.startView?.let { sv ->
                        sv.background = swipeStartDrawable(startSizePx)
                        safeUpdateView(sv, sp)
                    }
                }
                updateSwipeLine(target)
            }
        }
    }

    private fun attachDragListener(
        handle: View,
        windowRoot: View,
        params: WindowManager.LayoutParams
    ) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    safeUpdateView(windowRoot, params)
                    true
                }
                else -> false
            }
        }
    }

    private fun targetCircleDrawable(sizePx: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(205, 0, 0, 0))
            setStroke(dp(2).coerceAtLeast(3), Color.WHITE)
            setSize(sizePx, sizePx)
        }
    }

    private fun swipeStartDrawable(sizePx: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(215, 255, 255, 255))
            setStroke(dp(2).coerceAtLeast(3), Color.BLACK)
            setSize(sizePx, sizePx)
        }
    }

    private fun addTapTarget() {
        val dm = screenMetrics()
        val sizePx = dp(targetSizeDp)
        val index = targets.size + 1
        val offset = ((index - 1) % 5) * dp(24)
        val x = (dm.widthPixels / 2) - (sizePx / 2) + offset
        val y = (dm.heightPixels / 2) - (sizePx / 2) + offset

        val target = TargetItem(
            id = index,
            isSwipe = false,
            delayMs = commonDelayMs
        )

        val view = createNumberedCircleView(index, sizePx)
        val params = baseOverlayParams(sizePx, sizePx, x, y)

        attachTargetTouchListener(view, params, target, onMoved = null)

        target.primaryView = view
        target.primaryParams = params
        targets.add(target)
        windowManager.addView(view, params)
    }

    private fun addSwipeTarget() {
        val dm = screenMetrics()
        val sizePx = dp(targetSizeDp)
        val startSizePx = (sizePx * 0.68f).toInt()
        val index = targets.size + 1
        val offset = ((index - 1) % 4) * dp(22)

        val sx = (dm.widthPixels / 2) - (startSizePx / 2) + offset
        val sy = (dm.heightPixels * 0.62f).toInt() - (startSizePx / 2)
        val ex = (dm.widthPixels / 2) - (sizePx / 2) + offset
        val ey = (dm.heightPixels * 0.35f).toInt() - (sizePx / 2)

        val target = TargetItem(
            id = index,
            isSwipe = true,
            delayMs = commonDelayMs,
            swipeDurationMs = 500L
        )

        val lineView = SwipeLineView(this)
        val lineParams = baseOverlayParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            0,
            0,
            touchable = false
        )

        val startView = View(this).apply {
            background = swipeStartDrawable(startSizePx)
        }
        val startParams = baseOverlayParams(startSizePx, startSizePx, sx, sy)

        val endView = createNumberedCircleView(index, sizePx)
        val endParams = baseOverlayParams(sizePx, sizePx, ex, ey)

        attachTargetTouchListener(startView, startParams, target) {
            updateSwipeLine(target)
        }
        attachTargetTouchListener(endView, endParams, target) {
            updateSwipeLine(target)
        }

        target.lineView = lineView
        target.lineParams = lineParams
        target.startView = startView
        target.startParams = startParams
        target.primaryView = endView
        target.primaryParams = endParams
        targets.add(target)

        windowManager.addView(lineView, lineParams)
        windowManager.addView(startView, startParams)
        windowManager.addView(endView, endParams)
        updateSwipeLine(target)
    }

    private fun createNumberedCircleView(number: Int, sizePx: Int): TextView {
        return TextView(this).apply {
            text = number.toString()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = targetCircleDrawable(sizePx)
        }
    }

    private fun updateSwipeLine(target: TargetItem) {
        val line = target.lineView ?: return
        val sp = target.startParams ?: return
        val ep = target.primaryParams ?: return
        val sx = sp.x + sp.width / 2f
        val sy = sp.y + sp.height / 2f
        val ex = ep.x + ep.width / 2f
        val ey = ep.y + ep.height / 2f
        line.updatePoints(sx, sy, ex, ey, dp(10).toFloat())
    }

    private fun attachTargetTouchListener(
        view: View,
        params: WindowManager.LayoutParams,
        target: TargetItem,
        onMoved: (() -> Unit)?
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var isDragging = false

        view.setOnTouchListener { _, event ->
            if (isRunning) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!isDragging && (kotlin.math.abs(dx) > touchSlop || kotlin.math.abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        params.x = startX + dx
                        params.y = startY + dy
                        safeUpdateView(view, params)
                        onMoved?.invoke()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        showTargetSettingsDialog(target)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun removeLastTarget() {
        if (targets.isEmpty()) return
        val last = targets.removeAt(targets.lastIndex)
        last.primaryView?.let { safeRemoveView(it) }
        last.startView?.let { safeRemoveView(it) }
        last.lineView?.let { safeRemoveView(it) }
    }

    private fun removeAllTargets() {
        targets.forEach { target ->
            target.primaryView?.let { safeRemoveView(it) }
            target.startView?.let { safeRemoveView(it) }
            target.lineView?.let { safeRemoveView(it) }
        }
        targets.clear()
    }

    private fun setTargetsTouchable(touchable: Boolean) {
        targets.forEach { target ->
            target.primaryParams?.let { p ->
                p.flags = if (touchable) {
                    p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                } else {
                    p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                }
                target.primaryView?.let { v -> safeUpdateView(v, p) }
            }
            target.startParams?.let { p ->
                p.flags = if (touchable) {
                    p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                } else {
                    p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                }
                target.startView?.let { v -> safeUpdateView(v, p) }
            }
        }
    }

    private fun isDeviceLocked(): Boolean {
        val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return km.isKeyguardLocked
    }

    private fun startClicking() {
        if (!isOverlayVisible || isRunning) return
        if (targets.isEmpty()) {
            Toast.makeText(this, "Add at least 1 target first", Toast.LENGTH_SHORT).show()
            return
        }
        dismissDialog()
        runGeneration++
        val activeGen = runGeneration
        isRunning = true
        isDispatchingGesture = false
        currentIndex = 0
        playIconView?.updateIcon(ToolbarIconType.PAUSE)
        setTargetsTouchable(false)

        handler.removeCallbacksAndMessages(null)
        if (stopMode == StopMode.FIXED_TIME && fixedTimeMs > 0L) {
            handler.postDelayed(stopTimerRunnable, fixedTimeMs)
        }

        scheduleNextStep(activeGen)
        onStateChanged?.invoke()
    }

    fun stopClicking() {
        runGeneration++
        val wasRunning = isRunning
        isRunning = false
        isDispatchingGesture = false
        handler.removeCallbacksAndMessages(null)
        if (isOverlayVisible) {
            playIconView?.updateIcon(ToolbarIconType.PLAY)
            setTargetsTouchable(true)
        }
        if (wasRunning) {
            onStateChanged?.invoke()
        }
    }

    private fun scheduleNextStep(gen: Long) {
        if (!isOverlayVisible || !isRunning || gen != runGeneration || targets.isEmpty()) return
        val target = targets[currentIndex]
        val delay = target.delayMs.coerceAtLeast(50L)
        handler.postDelayed({
            executeTarget(target, gen)
        }, delay)
    }

    private fun executeTarget(target: TargetItem, gen: Long) {
        if (!isOverlayVisible || !isRunning || gen != runGeneration || isDispatchingGesture) return
        if (isDeviceLocked()) {
            stopClicking()
            return
        }

        val dm = screenMetrics()
        val maxX = (dm.widthPixels - 1).coerceAtLeast(1).toFloat()
        val maxY = (dm.heightPixels - 1).coerceAtLeast(1).toFloat()

        val primary = target.primaryView ?: run {
            stopClicking()
            return
        }
        val primaryLoc = IntArray(2)
        primary.getLocationOnScreen(primaryLoc)
        val endX = (primaryLoc[0] + primary.width / 2f).coerceIn(1f, maxX)
        val endY = (primaryLoc[1] + primary.height / 2f).coerceIn(1f, maxY)

        val path = Path()
        val durationMs: Long
        if (target.isSwipe) {
            val start = target.startView ?: run {
                stopClicking()
                return
            }
            val startLoc = IntArray(2)
            start.getLocationOnScreen(startLoc)
            val startX = (startLoc[0] + start.width / 2f).coerceIn(1f, maxX)
            val startY = (startLoc[1] + start.height / 2f).coerceIn(1f, maxY)
            path.moveTo(startX, startY)
            path.lineTo(endX, endY)
            durationMs = target.swipeDurationMs.coerceAtLeast(100L)
        } else {
            path.moveTo(endX, endY)
            durationMs = 50L
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        isDispatchingGesture = true
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    isDispatchingGesture = false
                    if (!isOverlayVisible || !isRunning || gen != runGeneration || targets.isEmpty()) return
                    currentIndex = (currentIndex + 1) % targets.size
                    scheduleNextStep(gen)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    isDispatchingGesture = false
                    if (isRunning && gen == runGeneration) {
                        stopClicking()
                    }
                }
            },
            handler
        )

        if (!dispatched) {
            isDispatchingGesture = false
            stopClicking()
        }
    }

    private fun showTargetSettingsDialog(target: TargetItem) {
        dismissDialog()

        val card = buildDialogCard()
        val title = TextView(this).apply {
            text = if (target.isSwipe) "Swipe #${target.id}" else "Target #${target.id}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        }
        card.addView(title)

        val delayLabel = TextView(this).apply {
            text = "Delay before performing this action"
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        card.addView(delayLabel)

        var useSeconds = target.delayMs >= 1000L && target.delayMs % 1000L == 0L
        val delayRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(12))
        }

        val delayInput = styledEditText(
            if (useSeconds) (target.delayMs / 1000L).toString() else target.delayMs.toString()
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        delayRow.addView(delayInput)

        val unitBtn = Button(this).apply {
            text = if (useSeconds) "Second(s)" else "Millisecond(s)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(28, 28, 28))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                useSeconds = !useSeconds
                text = if (useSeconds) "Second(s)" else "Millisecond(s)"
            }
        }
        delayRow.addView(unitBtn)
        card.addView(delayRow)

        val applyAllCheck = CheckBox(this).apply {
            text = "Apply this delay to all targets"
            setTextColor(Color.WHITE)
            isChecked = false
        }
        card.addView(applyAllCheck)

        var swipeInput: EditText? = null
        if (target.isSwipe) {
            val swipeLabel = TextView(this).apply {
                text = "Swipe duration (Millisecond(s))"
                setTextColor(Color.argb(200, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, dp(12), 0, dp(6))
            }
            card.addView(swipeLabel)

            swipeInput = styledEditText(target.swipeDurationMs.toString())
            card.addView(swipeInput)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(16), 0, 0)
        }

        val cancelBtn = dialogActionButton("CANCEL") {
            dismissDialog()
        }
        val okBtn = dialogActionButton("OK") {
            val rawDelay = delayInput.text.toString().toLongOrNull() ?: 500L
            val computedDelayMs = (if (useSeconds) rawDelay * 1000L else rawDelay).coerceAtLeast(50L)
            if (applyAllCheck.isChecked) {
                commonDelayMs = computedDelayMs
                targets.forEach { it.delayMs = computedDelayMs }
            } else {
                target.delayMs = computedDelayMs
            }
            if (target.isSwipe) {
                val rawSwipe = swipeInput?.text?.toString()?.toLongOrNull() ?: 500L
                target.swipeDurationMs = rawSwipe.coerceAtLeast(100L)
            }
            dismissDialog()
            onStateChanged?.invoke()
        }

        btnRow.addView(cancelBtn)
        btnRow.addView(okBtn)
        card.addView(btnRow)

        presentDialogCard(card)
    }

    private fun showGlobalSettingsDialog() {
        dismissDialog()

        val card = buildDialogCard()
        val title = TextView(this).apply {
            text = "Loop Settings"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        }
        card.addView(title)

        val stopHeader = TextView(this).apply {
            text = "Stop after"
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, 0, 0, dp(6))
        }
        card.addView(stopHeader)

        val radioGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }
        val indefRadio = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Run indefinitely"
            setTextColor(Color.WHITE)
        }
        val fixedRadio = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Fixed time (seconds)"
            setTextColor(Color.WHITE)
        }
        radioGroup.addView(indefRadio)
        radioGroup.addView(fixedRadio)
        radioGroup.check(if (stopMode == StopMode.INDEFINITELY) indefRadio.id else fixedRadio.id)
        card.addView(radioGroup)

        val fixedSecondsInput = styledEditText((fixedTimeMs / 1000L).toString()).apply {
            isEnabled = stopMode == StopMode.FIXED_TIME
        }
        radioGroup.setOnCheckedChangeListener { _, checkedId ->
            fixedSecondsInput.isEnabled = checkedId == fixedRadio.id
        }
        card.addView(fixedSecondsInput)

        val commonLabel = TextView(this).apply {
            text = "Common delay (ms)"
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(12), 0, dp(6))
        }
        card.addView(commonLabel)

        val commonInput = styledEditText(commonDelayMs.toString())
        card.addView(commonInput)

        val applyAllCheck = CheckBox(this).apply {
            text = "Apply common delay to all targets"
            setTextColor(Color.WHITE)
            isChecked = true
        }
        card.addView(applyAllCheck)

        val configRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        val saveCfgBtn = Button(this).apply {
            text = "SAVE CONFIG"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(26, 26, 26))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                if (targets.isEmpty()) {
                    Toast.makeText(this@AutoClickerAccessibilityService, "Add targets before saving", Toast.LENGTH_SHORT).show()
                } else {
                    showSaveConfigDialog()
                }
            }
        }
        val loadCfgBtn = Button(this).apply {
            text = "LOAD CONFIG"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(26, 26, 26))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener { showLoadConfigDialog() }
        }
        configRow.addView(saveCfgBtn)
        configRow.addView(loadCfgBtn)
        card.addView(configRow)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(12), 0, 0)
        }
        btnRow.addView(dialogActionButton("CANCEL") { dismissDialog() })
        btnRow.addView(dialogActionButton("SAVE") {
            val newMode = if (radioGroup.checkedRadioButtonId == fixedRadio.id) {
                StopMode.FIXED_TIME
            } else {
                StopMode.INDEFINITELY
            }
            val sec = fixedSecondsInput.text.toString().toLongOrNull() ?: 300L
            val delay = commonInput.text.toString().toLongOrNull() ?: commonDelayMs
            applyConfigSettings(
                newCommonDelayMs = delay,
                newStopMode = newMode,
                newFixedTimeMs = sec * 1000L,
                applyToExisting = applyAllCheck.isChecked
            )
            dismissDialog()
        })
        card.addView(btnRow)

        presentDialogCard(card)
    }

    private fun showSaveConfigDialog() {
        dismissDialog()
        val card = buildDialogCard()
        card.addView(TextView(this).apply {
            text = "Save Configuration"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(10))
        })
        val nameInput = EditText(this).apply {
            hint = "Configuration name"
            setText("Config ${ConfigStore.listConfigs(this@AutoClickerAccessibilityService).size + 1}")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundColor(Color.rgb(26, 26, 26))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        card.addView(nameInput)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(14), 0, 0)
        }
        btnRow.addView(dialogActionButton("CANCEL") { dismissDialog() })
        btnRow.addView(dialogActionButton("SAVE") {
            val name = nameInput.text.toString().trim()
            if (saveCurrentConfig(name)) {
                Toast.makeText(this, "Saved \"$name\"", Toast.LENGTH_SHORT).show()
                dismissDialog()
            } else {
                Toast.makeText(this, "Enter a valid name", Toast.LENGTH_SHORT).show()
            }
        })
        card.addView(btnRow)
        presentDialogCard(card)
    }

    private fun showLoadConfigDialog() {
        dismissDialog()
        val configs = ConfigStore.listConfigs(this)
        val card = buildDialogCard()
        card.addView(TextView(this).apply {
            text = "Load Configuration"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(10))
        })

        if (configs.isEmpty()) {
            card.addView(TextView(this).apply {
                text = "No saved configurations yet."
                setTextColor(Color.GRAY)
                setPadding(0, dp(8), 0, dp(8))
            })
        } else {
            configs.forEach { cfg ->
                val row = Button(this).apply {
                    text = "${cfg.name} (${cfg.targets.size} targets)"
                    setTextColor(Color.WHITE)
                    setBackgroundColor(Color.rgb(24, 24, 24))
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    setOnClickListener {
                        loadSavedConfig(cfg.name)
                    }
                }
                card.addView(row, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) })
            }
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8), 0, 0)
        }
        btnRow.addView(dialogActionButton("CLOSE") { dismissDialog() })
        card.addView(btnRow)
        presentDialogCard(card)
    }

    private fun buildDialogCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.rgb(12, 12, 12))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1).coerceAtLeast(2), Color.WHITE)
            }
        }
    }

    private fun styledEditText(initial: String): EditText {
        return EditText(this).apply {
            setText(initial)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            inputType = InputType.TYPE_CLASS_NUMBER
            setBackgroundColor(Color.rgb(26, 26, 26))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
    }

    private fun dialogActionButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { onClick() }
        }
    }

    private fun presentDialogCard(card: LinearLayout) {
        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(175, 0, 0, 0))
            setOnClickListener { dismissDialog() }
        }
        val cardParams = FrameLayout.LayoutParams(
            dp(300),
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        card.setOnClickListener { /* consume click inside card */ }
        backdrop.addView(card, cardParams)

        val params = baseOverlayParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            0,
            0,
            touchable = true,
            focusable = true
        )
        activeDialogView = backdrop
        windowManager.addView(backdrop, params)
    }

    private fun dismissDialog() {
        activeDialogView?.let { safeRemoveView(it) }
        activeDialogView = null
    }

    private fun safeRemoveView(view: View) {
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun safeUpdateView(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }
}
