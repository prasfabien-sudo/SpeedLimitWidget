package fr.speedlimitwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Jauge circulaire compacte de la bulle flottante : cadran sombre a graduations, vitesse au
 * centre, mention « km/h » dessous et pastille de limite en haut a droite.
 *
 * Le dessin suit l'etat affiche : nombre et arc rouges en exces, arc vert quand la vitesse
 * est conforme, orange quand la limite est inconnue, gris a l'arret. La pastille reprend le
 * panneau de limitation (disque blanc, anneau colore, nombre noir) : anneau rouge pour une
 * limite explicite, orange pour une limite deduite du code de la route ; elle affiche
 * « -- » quand la limite est inconnue et disparait sans releve exploitable.
 */
class SpeedGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density

    private var displayState: DisplayState = DisplayState.NOT_MONITORING
    private var detail: SpeedDetail? = null
    private var overspeedKmh = 0

    private val dialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    private val badgeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val badgeFacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }

    private val dialColor = ContextCompat.getColor(context, R.color.gauge_dial)
    private val tickColor = ContextCompat.getColor(context, R.color.gauge_tick)
    private val speedColor = ContextCompat.getColor(context, R.color.gauge_speed)
    private val unitColor = ContextCompat.getColor(context, R.color.gauge_unit)
    private val okColor = ContextCompat.getColor(context, R.color.gauge_ok)
    private val warnColor = ContextCompat.getColor(context, R.color.gauge_warn)
    private val redColor = ContextCompat.getColor(context, R.color.gauge_red)
    private val idleColor = ContextCompat.getColor(context, R.color.gauge_idle)
    private val badgeFaceColor = ContextCompat.getColor(context, R.color.gauge_badge_face)
    private val badgeTextColor = ContextCompat.getColor(context, R.color.gauge_badge_text)
    private val badgeIdleRingColor = ContextCompat.getColor(context, R.color.gauge_badge_idle_ring)

    init {
        badgeFacePaint.color = badgeFaceColor
        badgeTextPaint.color = badgeTextColor
    }

    /** Met a jour l'etat affiche ; ne redessine que si une valeur change. */
    fun render(state: DisplayState, detail: SpeedDetail?, overspeedKmh: Int = 0) {
        if (state == displayState && detail == this.detail && overspeedKmh == this.overspeedKmh) return
        displayState = state
        this.detail = detail
        this.overspeedKmh = overspeedKmh
        contentDescription = describe(state, detail, overspeedKmh)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val defaultSize = (DEFAULT_SIZE_DP * density).roundToInt()
        val width = resolveSize(defaultSize, widthMeasureSpec)
        val height = resolveSize(defaultSize, heightMeasureSpec)
        val square = min(width, height)
        setMeasuredDimension(square, square)
    }

    private fun describe(state: DisplayState, detail: SpeedDetail?, overspeedKmh: Int): String =
        when (detail) {
            null -> context.getString(R.string.gauge_description_no_speed)
            is SpeedDetail.SpeedOnly ->
                context.getString(R.string.gauge_description_speed, detail.speedKmh)
            is SpeedDetail.SpeedAndLimit -> when {
                state == DisplayState.OVERSPEED && overspeedKmh > 0 -> context.getString(
                    if (detail.inferred) {
                        R.string.gauge_description_overspeed_default
                    } else {
                        R.string.gauge_description_overspeed
                    },
                    detail.speedKmh,
                    detail.limitKmh,
                    overspeedKmh
                )
                detail.inferred -> context.getString(
                    R.string.gauge_description_speed_limit_default,
                    detail.speedKmh,
                    detail.limitKmh
                )
                else -> context.getString(
                    R.string.gauge_description_speed_limit,
                    detail.speedKmh,
                    detail.limitKmh
                )
            }
        }

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val dialCx = size * DIAL_CENTER_X_RATIO
        val dialCy = size * DIAL_CENTER_Y_RATIO
        val dialRadius = size * DIAL_RADIUS_RATIO
        drawDial(canvas, dialCx, dialCy, dialRadius)
        drawTicks(canvas, dialCx, dialCy, dialRadius)
        drawSpeed(canvas, dialCx, dialCy, dialRadius)
        drawBadge(
            canvas,
            size * BADGE_CENTER_X_RATIO,
            size * BADGE_CENTER_Y_RATIO,
            size * BADGE_RADIUS_RATIO
        )
    }

    private fun drawDial(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        dialPaint.color = dialColor
        canvas.drawCircle(cx, cy, radius, dialPaint)
    }

    /** Couronne de graduations : la portion parcourue jusqu'a la vitesse est coloree. */
    private fun drawTicks(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        tickPaint.strokeWidth = radius * TICK_WIDTH_RATIO
        val inner = radius * TICK_INNER_RATIO
        val outer = radius * TICK_OUTER_RATIO
        val speedFraction = speedFraction()
        val limitFraction = limitFraction()
        for (index in 0 until TICK_COUNT) {
            val relative = index.toFloat() / TICK_COUNT
            val radians = Math.toRadians((START_ANGLE + relative * 360f).toDouble())
            val cosA = cos(radians).toFloat()
            val sinA = sin(radians).toFloat()
            tickPaint.color = if (relative < speedFraction) {
                accentColorFor(relative, limitFraction)
            } else {
                tickColor
            }
            canvas.drawLine(
                cx + cosA * inner,
                cy + sinA * inner,
                cx + cosA * outer,
                cy + sinA * outer,
                tickPaint
            )
        }
    }

    private fun drawSpeed(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val speedText = detail?.let { speedOf(it).toString() }
            ?: context.getString(R.string.gauge_no_value)
        val speedCenterY = cy + radius * SPEED_TEXT_OFFSET_RATIO
        speedPaint.color = if (displayState == DisplayState.OVERSPEED) redColor else speedColor
        speedPaint.textSize = radius * SPEED_TEXT_RATIO
        val maxSpeedWidth = radius * SPEED_MAX_WIDTH_RATIO
        val speedWidth = speedPaint.measureText(speedText)
        if (speedWidth > maxSpeedWidth) {
            speedPaint.textSize = speedPaint.textSize * maxSpeedWidth / speedWidth
        }
        canvas.drawText(speedText, cx, baselineFor(speedPaint, speedCenterY), speedPaint)

        unitPaint.color = unitColor
        unitPaint.textSize = radius * UNIT_TEXT_RATIO
        val unitCenterY = cy + radius * UNIT_TEXT_OFFSET_RATIO
        canvas.drawText(
            context.getString(R.string.gauge_unit),
            cx,
            baselineFor(unitPaint, unitCenterY),
            unitPaint
        )
    }

    /**
     * Panneau de limitation en haut a droite, absent sans releve exploitable. L'anneau est
     * rouge pour une limite explicite et orange pour une limite deduite du code de la route.
     */
    private fun drawBadge(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val current = detail ?: return
        val limit = limitOf(current)
        val inferred = (current as? SpeedDetail.SpeedAndLimit)?.inferred == true
        badgeRingPaint.color = when {
            limit == null -> badgeIdleRingColor
            inferred -> warnColor
            else -> redColor
        }
        canvas.drawCircle(cx, cy, radius, badgeRingPaint)
        canvas.drawCircle(cx, cy, radius * BADGE_FACE_RATIO, badgeFacePaint)

        val label = limit?.toString() ?: context.getString(R.string.gauge_no_value)
        badgeTextPaint.textSize = radius * BADGE_TEXT_RATIO
        val maxTextWidth = radius * BADGE_TEXT_MAX_WIDTH_RATIO
        val measured = badgeTextPaint.measureText(label)
        if (measured > maxTextWidth) {
            badgeTextPaint.textSize = badgeTextPaint.textSize * maxTextWidth / measured
        }
        canvas.drawText(label, cx, baselineFor(badgeTextPaint, cy), badgeTextPaint)
    }

    private fun accentColorFor(relative: Float, limitFraction: Float): Int =
        when (displayState) {
            DisplayState.OVERSPEED -> if (relative >= limitFraction) redColor else warnColor
            DisplayState.OK -> okColor
            DisplayState.UNKNOWN_LIMIT -> warnColor
            DisplayState.STOPPED -> idleColor
            DisplayState.NOT_MONITORING,
            DisplayState.WAITING_GPS -> tickColor
        }

    /** Part de la couronne remplie jusqu'a la vitesse affichee. */
    private fun speedFraction(): Float {
        val current = detail ?: return 0f
        val speed = speedOf(current)
        if (speed <= 0) return 0f
        return (speed / scaleMax(speed, limitOf(current))).coerceIn(0f, 1f)
    }

    /** Part de la couronne correspondant a la limite, pour separer l'orange du rouge. */
    private fun limitFraction(): Float {
        val current = detail ?: return 0f
        val limit = limitOf(current) ?: return 0f
        return (limit / scaleMax(speedOf(current), limit)).coerceIn(0f, 1f)
    }

    private fun scaleMax(speedKmh: Int, limitKmh: Int?): Float =
        if (limitKmh != null) {
            maxOf(MIN_SCALE_KMH, limitKmh + OVER_LIMIT_HEADROOM_KMH).toFloat()
        } else {
            maxOf(MIN_SCALE_KMH, ((speedKmh / 10) + 3) * 10).toFloat()
        }

    private fun speedOf(current: SpeedDetail): Int = when (current) {
        is SpeedDetail.SpeedOnly -> current.speedKmh
        is SpeedDetail.SpeedAndLimit -> current.speedKmh
    }

    private fun limitOf(current: SpeedDetail): Int? =
        (current as? SpeedDetail.SpeedAndLimit)?.limitKmh

    private fun baselineFor(paint: Paint, centerY: Float): Float {
        val metrics = paint.fontMetrics
        return centerY - (metrics.ascent + metrics.descent) / 2f
    }

    companion object {
        private const val DEFAULT_SIZE_DP = 128

        /** Proportions du cadran et de la pastille dans le carre de la vue. */
        private const val DIAL_RADIUS_RATIO = 0.44f
        private const val DIAL_CENTER_X_RATIO = 0.44f
        private const val DIAL_CENTER_Y_RATIO = 0.56f
        private const val BADGE_RADIUS_RATIO = 0.22f
        private const val BADGE_CENTER_X_RATIO = 0.78f
        private const val BADGE_CENTER_Y_RATIO = 0.22f

        /** Couronne de graduations : 48 traits autour du cadran, comme sur le visuel. */
        private const val TICK_COUNT = 48
        private const val TICK_INNER_RATIO = 0.80f
        private const val TICK_OUTER_RATIO = 0.95f
        private const val TICK_WIDTH_RATIO = 0.055f

        /** Angle de depart de l'arc (bas gauche) ; le remplissage tourne dans le sens horaire. */
        private const val START_ANGLE = 135f

        /** Echelle : la zone au-dela de la limite reste visible en exces. */
        private const val OVER_LIMIT_HEADROOM_KMH = 40
        private const val MIN_SCALE_KMH = 60

        private const val SPEED_TEXT_RATIO = 1.05f
        private const val SPEED_TEXT_OFFSET_RATIO = -0.10f
        private const val SPEED_MAX_WIDTH_RATIO = 1.25f
        private const val UNIT_TEXT_RATIO = 0.30f
        private const val UNIT_TEXT_OFFSET_RATIO = 0.50f

        /** Pastille de limite : anneau epais, disque blanc et nombre noir bien lisible. */
        private const val BADGE_FACE_RATIO = 0.74f
        private const val BADGE_TEXT_RATIO = 0.95f
        private const val BADGE_TEXT_MAX_WIDTH_RATIO = 1.05f
    }
}
