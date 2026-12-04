// app/src/main/java/bo/caserit/nativeapp/UiIcon.kt
package bo.caserit.nativeapp

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

class UiIcon(private val name: String, color: Int, weight: Float = 1.8f, private val intrinsic: Int = -1) : Drawable() {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = weight
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    override fun getIntrinsicWidth() = intrinsic
    override fun getIntrinsicHeight() = intrinsic

    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
        fun line(x: Float, y: Float, xx: Float, yy: Float) = canvas.drawLine(x, y, xx, yy, pen)
        fun circle(x: Float, y: Float, r: Float) = canvas.drawCircle(x, y, r, pen)
        fun box(x: Float, y: Float, xx: Float, yy: Float, r: Float = 2f) = canvas.drawRoundRect(x, y, xx, yy, r, r, pen)
        fun shape(vararg points: Pair<Float, Float>) = canvas.drawPath(Path().apply {
            points.forEachIndexed { index, (x, y) -> if (index == 0) moveTo(x, y) else lineTo(x, y) }
        }, pen)
        fun closed(vararg points: Pair<Float, Float>) = canvas.drawPath(Path().apply {
            points.forEachIndexed { index, (x, y) -> if (index == 0) moveTo(x, y) else lineTo(x, y) }
            close()
        }, pen)
        when (name) {
            "explore", "search" -> { circle(10.5f, 10.5f, 6.8f); line(15.6f, 15.6f, 21f, 21f) }
            "admin" -> closed(12f to 2.5f, 20f to 6f, 20f to 11.5f, 12f to 21.5f, 4f to 11.5f, 4f to 6f)
            "cart" -> { box(4f, 7f, 20f, 21f, 3.5f); canvas.drawArc(8f, 2.5f, 16f, 12f, 180f, 180f, false, pen) }
            "orders", "adminPayments" -> { box(5f, 3f, 19f, 21f); line(9f, 8f, 15f, 8f); line(9f, 12f, 15f, 12f); line(9f, 16f, 13f, 16f) }
            "account", "adminUsers" -> { circle(12f, 7.5f, 4f); canvas.drawArc(4.5f, 13f, 19.5f, 27f, 180f, 180f, false, pen) }
            "manage" -> {
                closed(3f to 9f, 5f to 3f, 19f to 3f, 21f to 9f)
                line(5f, 10f, 5f, 21f); line(19f, 10f, 19f, 21f); line(5f, 21f, 19f, 21f)
                canvas.drawRect(10f, 14f, 15f, 21f, pen)
            }
            "filter" -> {
                line(3f, 7f, 21f, 7f); circle(9f, 7f, 2.3f)
                line(3f, 12f, 21f, 12f); circle(15.5f, 12f, 2.3f)
                line(3f, 17f, 21f, 17f); circle(7.5f, 17f, 2.3f)
            }
            "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            "check" -> shape(5f to 13f, 10f to 18f, 19f to 6f)
            "chevron" -> shape(9.5f to 5f, 16.5f to 12f, 9.5f to 19f)
            "location" -> {
                canvas.drawArc(5.5f, 3f, 18.5f, 16f, 150f, 240f, false, pen)
                shape(6.4f to 12.8f, 12f to 21f, 17.6f to 12.8f)
                circle(12f, 9.5f, 2.4f)
            }
            "phone" -> { box(7f, 2f, 17f, 22f, 3f); line(10.5f, 19f, 13.5f, 19f) }
            "clock" -> { circle(12f, 12f, 8.2f); line(12f, 6.8f, 12f, 12f); line(12f, 12f, 15.8f, 14f) }
            "camera" -> { box(9f, 3.5f, 15f, 7f, 1f); box(3f, 7f, 21f, 20.5f, 3f); circle(12f, 13.7f, 3.7f) }
            "photo" -> { box(3f, 5f, 21f, 19f, 3f); circle(8.6f, 10f, 1.8f); shape(5f to 17f, 10f to 12f, 14f to 16f, 16.5f to 13.5f, 19.5f to 17f) }
            "bell" -> {
                canvas.drawArc(6f, 4f, 18f, 18f, 180f, 180f, false, pen)
                line(6f, 11f, 6f, 17f); line(18f, 11f, 18f, 17f); line(4f, 17f, 20f, 17f)
                canvas.drawArc(10f, 15.5f, 14f, 21f, 0f, 180f, false, pen)
            }
            "money" -> { box(2f, 6f, 22f, 18f); circle(12f, 12f, 3.2f); line(5.5f, 12f, 6.5f, 12f); line(17.5f, 12f, 18.5f, 12f) }
            "truck" -> {
                box(1.5f, 8f, 15f, 17.5f, 1.5f)
                shape(15f to 11f, 19f to 11f, 22f to 14f, 22f to 17.5f, 15f to 17.5f)
                circle(6f, 19.5f, 2f); circle(18f, 19.5f, 2f)
            }
            "server" -> { box(4f, 4f, 20f, 15.5f, 2.5f); line(2f, 19.5f, 22f, 19.5f) }
            "logout" -> { shape(14f to 4f, 5f to 4f, 5f to 20f, 14f to 20f); line(10f, 12f, 20f, 12f); shape(17f to 9f, 20f to 12f, 17f to 15f) }
            "star" -> canvas.drawPath(Path().apply {
                (0 until 10).forEach { index ->
                    val radius = if (index % 2 == 0) 8.4f else 3.8f
                    val angle = Math.toRadians((-90 + index * 36).toDouble())
                    val x = 12f + radius * Math.cos(angle).toFloat()
                    val y = 12f + radius * Math.sin(angle).toFloat()
                    if (index == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }, pen)
            else -> {
                canvas.drawArc(4f, 6f, 20f, 22f, 180f, 180f, false, pen)
                line(2f, 14f, 22f, 14f); line(4f, 18f, 20f, 18f); line(12f, 4f, 12f, 6f)
            }
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { pen.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { pen.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Legacy Drawable opacity")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
