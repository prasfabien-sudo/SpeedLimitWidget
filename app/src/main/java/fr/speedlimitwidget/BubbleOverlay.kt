package fr.speedlimitwidget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Bulle flottante affichee par-dessus les autres applications pendant le suivi.
 *
 * Creee et pilotee par [SpeedMonitorService], elle n'est visible que si l'utilisateur
 * l'a activee dans l'ecran principal et si l'autorisation « Afficher par-dessus les
 * autres applications » est accordee. Deplacable au doigt, un appui ouvre l'application.
 * Elle affiche l'etat du controle, puis la vitesse et la limite quand un releve est disponible.
 */
class BubbleOverlay(private val context: Context) {

    private val prefs = Prefs(context)
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val handler = Handler(Looper.getMainLooper())

    private var bubbleView: LinearLayout? = null
    private var stateView: TextView? = null
    private var detailView: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var lastLabel: String? = null
    private var lastDetail: String? = null
    private var lastBackgroundRes = 0
    private var startX = 0
    private var startY = 0
    private var startRawX = 0f
    private var startRawY = 0f
    private var moved = false

    /**
     * Relit regulierement l'etat partage : la bulle ne depend pas des seuls releves GPS.
     * Recree aussi la fenetre si le systeme l'a retiree entre-temps.
     */
    private val tickRunnable = object : Runnable {
        override fun run() {
            val view = bubbleView ?: return
            if (!view.isAttachedToWindow) {
                Log.d(TAG, "Fenetre de la bulle retiree par le systeme : recreation")
                detachView()
                refresh()
                return
            }
            updateContent(prefs.readState())
            clampIntoBounds()
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    /** Nouvel essai d'affichage quand le systeme a refuse l'ajout de la fenetre. */
    private val retryRunnable = Runnable {
        Log.d(TAG, "Nouvel essai d'affichage de la bulle")
        refresh()
    }

    /** Affiche, masque ou met a jour la bulle selon les reglages et l'etat du suivi. */
    fun refresh() {
        val runtime = prefs.readState()
        if (prefs.bubbleEnabled && runtime.monitoring && canDrawOverlays()) {
            show()
            updateContent(runtime)
        } else {
            Log.d(
                TAG,
                "Bulle masquee : activee=${prefs.bubbleEnabled}, suivi=${runtime.monitoring}, " +
                    "autorisation=${canDrawOverlays()}"
            )
            hide()
        }
    }

    /** Met a jour le contenu de la bulle si elle est visible. */
    fun update() {
        if (bubbleView == null) return
        updateContent(prefs.readState())
    }

    /** Retire la bulle de l'ecran. */
    fun hide() {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(retryRunnable)
        detachView()
    }

    /** Retire la vue de la fenetre et oublie toutes ses references. */
    private fun detachView() {
        handler.removeCallbacks(tickRunnable)
        val view = bubbleView ?: return
        try {
            windowManager.removeView(view)
        } catch (_: IllegalArgumentException) {
            // Vue deja retiree.
        } catch (error: RuntimeException) {
            Log.d(TAG, "Retrait de la bulle refuse par le systeme : $error")
        }
        bubbleView = null
        stateView = null
        detailView = null
        bubbleParams = null
        lastLabel = null
        lastDetail = null
        lastBackgroundRes = 0
    }

    private fun show() {
        if (bubbleView != null) return
        val state = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val detail = TextView(context).apply {
            setTextColor(Color.WHITE)
            alpha = DETAIL_ALPHA
            textSize = 12f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addView(state)
            addView(detail)
            setOnTouchListener(touchListener)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START

        val metrics = context.resources.displayMetrics
        val maxX = (metrics.widthPixels - dp(MIN_VISIBLE_DP)).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - dp(MIN_VISIBLE_DP)).coerceAtLeast(0)
        val storedX = prefs.bubbleX
        val storedY = prefs.bubbleY
        params.x = if (storedX == Prefs.NO_BUBBLE_POSITION) {
            (metrics.widthPixels - dp(DEFAULT_RIGHT_INSET_DP)).coerceAtLeast(0)
        } else {
            storedX.coerceIn(0, maxX)
        }
        params.y = if (storedY == Prefs.NO_BUBBLE_POSITION) {
            (metrics.heightPixels * DEFAULT_Y_RATIO).roundToInt().coerceIn(0, maxY)
        } else {
            storedY.coerceIn(0, maxY)
        }

        try {
            windowManager.addView(view, params)
        } catch (error: RuntimeException) {
            // Fenetre d'overlay refusee par le systeme : nouvel essai au cycle suivant.
            Log.d(TAG, "Affichage de la bulle refuse par le systeme : $error")
            handler.removeCallbacks(retryRunnable)
            handler.postDelayed(retryRunnable, REFRESH_INTERVAL_MS)
            return
        }
        bubbleView = view
        stateView = state
        detailView = detail
        bubbleParams = params
        lastLabel = null
        lastDetail = null
        lastBackgroundRes = 0
        view.post { clampIntoBounds() }
        handler.removeCallbacks(tickRunnable)
        handler.postDelayed(tickRunnable, REFRESH_INTERVAL_MS)
    }

    private val touchListener = View.OnTouchListener { _, event ->
        val view = bubbleView ?: return@OnTouchListener false
        val params = bubbleParams ?: return@OnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = params.x
                startY = params.y
                startRawX = event.rawX
                startRawY = event.rawY
                moved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = (event.rawX - startRawX).roundToInt()
                val dy = (event.rawY - startRawY).roundToInt()
                if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    moved = true
                }
                if (moved) {
                    val metrics = context.resources.displayMetrics
                    val maxX = (metrics.widthPixels - view.width).coerceAtLeast(0)
                    val maxY = (metrics.heightPixels - view.height).coerceAtLeast(0)
                    params.x = (startX + dx).coerceIn(0, maxX)
                    params.y = (startY + dy).coerceIn(0, maxY)
                    applyParams(view, params)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (moved) {
                    prefs.bubbleX = params.x
                    prefs.bubbleY = params.y
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    openApp()
                }
            }
        }
        true
    }

    private fun updateContent(runtime: RuntimeState) {
        val view = bubbleView ?: return
        val stateText = stateView ?: return
        val detailText = detailView ?: return
        val nowMs = System.currentTimeMillis()
        val label = stateLabel(context, runtime, nowMs)
        val detail = detailLabel(context, runtime, nowMs)
        val backgroundRes = backgroundFor(runtime, nowMs)
        var resized = false
        if (label != lastLabel) {
            stateText.text = label
            lastLabel = label
            resized = true
        }
        if (detail != lastDetail) {
            if (detail == null) {
                detailText.visibility = View.GONE
            } else {
                detailText.text = detail
                detailText.visibility = View.VISIBLE
            }
            lastDetail = detail
            resized = true
        }
        if (backgroundRes != lastBackgroundRes) {
            view.setBackgroundResource(backgroundRes)
            lastBackgroundRes = backgroundRes
        }
        if (resized) {
            view.post { clampIntoBounds() }
        }
    }

    /** Ramene la bulle dans l'ecran quand le texte change de largeur ou apres restauration. */
    private fun clampIntoBounds() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val width = view.width
        val height = view.height
        if (width <= 0 || height <= 0) return
        val metrics = context.resources.displayMetrics
        val maxX = (metrics.widthPixels - width).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - height).coerceAtLeast(0)
        val clampedX = params.x.coerceIn(0, maxX)
        val clampedY = params.y.coerceIn(0, maxY)
        if (clampedX == params.x && clampedY == params.y) return
        params.x = clampedX
        params.y = clampedY
        applyParams(view, params)
    }

    /** Applique la position sans laisser une fenetre deja retiree tuer le processus. */
    private fun applyParams(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // Vue deja retiree.
        } catch (error: RuntimeException) {
            Log.d(TAG, "Mise a jour de la position de la bulle refusee : $error")
        }
    }

    private fun openApp() {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        try {
            context.startActivity(intent)
        } catch (_: RuntimeException) {
            // Application indisponible.
        }
    }

    private fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    companion object {
        internal fun backgroundFor(runtime: RuntimeState, nowMs: Long = System.currentTimeMillis()): Int =
            when (RuntimePresentation.displayState(runtime, nowMs)) {
                DisplayState.NOT_MONITORING,
                DisplayState.WAITING_GPS,
                DisplayState.STOPPED -> R.drawable.bubble_bg_stopped
                DisplayState.OVERSPEED -> R.drawable.bubble_bg_overspeed
                DisplayState.UNKNOWN_LIMIT -> R.drawable.bubble_bg_unknown
                DisplayState.OK -> R.drawable.bubble_bg_ok
            }

        internal fun stateLabel(
            context: Context,
            runtime: RuntimeState,
            nowMs: Long = System.currentTimeMillis()
        ): String = when (RuntimePresentation.displayState(runtime, nowMs)) {
            DisplayState.NOT_MONITORING -> context.getString(R.string.state_not_monitoring)
            DisplayState.WAITING_GPS -> context.getString(R.string.state_waiting_gps)
            DisplayState.OVERSPEED -> context.getString(R.string.state_overspeed, runtime.overspeedKmh)
            DisplayState.UNKNOWN_LIMIT -> context.getString(R.string.state_unknown_limit)
            DisplayState.STOPPED -> context.getString(R.string.state_stopped)
            DisplayState.OK -> context.getString(R.string.state_ok)
        }

        /** Ligne detail de la bulle (vitesse et limite), ou null si aucun releve exploitable. */
        internal fun detailLabel(
            context: Context,
            runtime: RuntimeState,
            nowMs: Long = System.currentTimeMillis()
        ): String? = when (val detail = RuntimePresentation.detail(runtime, nowMs)) {
            null -> null
            is SpeedDetail.SpeedOnly ->
                context.getString(R.string.bubble_detail_speed_format, detail.speedKmh)
            is SpeedDetail.SpeedAndLimit -> context.getString(
                R.string.bubble_detail_speed_limit_format,
                detail.speedKmh,
                detail.limitKmh
            )
        }

        private const val TAG = "SpeedBubble"
        private const val DEFAULT_RIGHT_INSET_DP = 96
        private const val DEFAULT_Y_RATIO = 0.25f
        private const val MIN_VISIBLE_DP = 48
        private const val DETAIL_ALPHA = 0.9f
        private const val REFRESH_INTERVAL_MS = 1000L
    }
}
