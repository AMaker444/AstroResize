package astro.resize

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import kotlin.math.min

internal class WidgetCalendarView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val ptSerif by lazy {
        runCatching {
            val assets = if (context.packageName == "astro.resize") context.assets
            else context.createPackageContext("astro.resize", 0).assets
            Typeface.createFromAsset(assets, "fonts/PTSerif-Bold.ttf")
        }.getOrElse { Typeface.create("serif", Typeface.BOLD) }
    }
    private val capsule = RectF()
    private var registered = false
    private val dateChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = invalidate()
    }

    var font = CalendarFont.SERIF
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val today = LocalDate.now()
        val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val locale = resources.configuration.locales[0]
        val rowStep = min(height * .21f, width * .8f / 7f)
        val columnStep = min(rowStep * 1.43f, width * .9f / 7f)
        val left = (width - 7 * columnStep) / 2f
        val top = (height - 4 * rowStep) / 2f
        paint.textSize = rowStep * .73f
        paint.typeface = if (font == CalendarFont.SERIF) ptSerif else Typeface.DEFAULT_BOLD
        val offset = -(paint.ascent() + paint.descent()) / 2f
        for (column in 0..6) {
            val x = left + columnStep * (column + .5f)
            val weekday = DayOfWeek.of(column + 1).getDisplayName(TextStyle.NARROW_STANDALONE, locale)
            paint.color = Color.WHITE
            canvas.drawText(weekday, x, top + .5f * rowStep + offset, paint)
            for (week in 0..2) {
                val day = start.plusDays((week * 7 + column).toLong())
                val y = top + (week + 1.5f) * rowStep
                if (day == today) {
                    val halfWidth = columnStep * .41f
                    val halfHeight = rowStep * .4f
                    capsule.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
                    paint.color = Color.WHITE
                    canvas.drawRoundRect(capsule, halfHeight, halfHeight, paint)
                    paint.color = 0xFF252925.toInt()
                } else {
                    paint.color = if (day.isBefore(today)) 0x80FFFFFF.toInt() else Color.WHITE
                }
                canvas.drawText(day.dayOfMonth.toString(), x, y + offset, paint)
            }
        }
    }

    fun formattedDate(): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
        .withLocale(resources.configuration.locales[0]).format(LocalDate.now())

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        registered = runCatching {
            context.registerReceiver(dateChanged, IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            }, Context.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        invalidate()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }

    override fun onDetachedFromWindow() {
        if (registered) {
            context.unregisterReceiver(dateChanged)
            registered = false
        }
        super.onDetachedFromWindow()
    }
}
