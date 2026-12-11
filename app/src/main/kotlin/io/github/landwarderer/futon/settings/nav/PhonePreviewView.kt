package io.github.landwarderer.futon.settings.nav

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import kotlin.math.min
import com.google.android.material.R as materialR

/** The lower part of a phone, at a phone's real width, drawn shrunk to fit. */
private const val VISIBLE_HEIGHT_RATIO = 1.0f
private const val SIDE_MARGIN_DP = 28f
private const val TOP_MARGIN_DP = 8f
private const val SCREEN_CORNER_DP = 40f
private const val BEZEL_DP = 10f
private const val BEZEL_EDGE_DP = 1.5f
private const val GESTURE_INSET_DP = 24f
private const val HANDLE_WIDTH_DP = 108f
private const val HANDLE_HEIGHT_DP = 4f
private const val HANDLE_BOTTOM_DP = 10f
private const val FADE_DP = 72f
private const val COLUMNS = 3
private const val TILE_GAP_DP = 12f
private const val SCREEN_PADDING_DP = 16f

/**
 * A phone around the navigation bar preview, so the bar shows as it does in the app: at the screen's real width,
 * above the gesture handle and its real gap, over content, inside the screen's rounded corners and the phone's edge.
 * Its one child (the bar) is laid out at the phone's size; everything is drawn scaled down to the view.
 */
class PhonePreviewView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

	private val density = resources.displayMetrics.density
	private val phoneWidth = min(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
	private val phoneHeight = (phoneWidth * VISIBLE_HEIGHT_RATIO).toInt()

	private val screenColor = context.getThemeColor(android.R.attr.colorBackground)
	private val bezelColor = ColorUtils.blendARGB(
		context.getThemeColor(materialR.attr.colorOnSurface),
		context.getThemeColor(materialR.attr.colorSurface),
		0.82f,
	)
	private val edgeColor = context.getThemeColor(materialR.attr.colorOutlineVariant)
	private val searchColor = context.getThemeColor(materialR.attr.colorSurfaceContainerHigh)
	private val tileColors = intArrayOf(
		context.getThemeColor(materialR.attr.colorPrimaryContainer),
		context.getThemeColor(materialR.attr.colorSecondaryContainer),
		context.getThemeColor(materialR.attr.colorTertiaryContainer),
		context.getThemeColor(materialR.attr.colorSurfaceContainerHighest),
	)
	private val lineColor = ColorUtils.setAlphaComponent(context.getThemeColor(materialR.attr.colorOnSurfaceVariant), 90)
	private val handleColor = ColorUtils.setAlphaComponent(context.getThemeColor(materialR.attr.colorOnSurface), 170)

	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val rect = RectF()
	private val screenPath = Path()
	private val fadePaint = Paint()
	private var phoneScale = 1f
	private var offsetX = 0f
	private var offsetY = 0f
	private val touchMatrix = Matrix()

	init {
		setWillNotDraw(false)
		clipChildren = false
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
	}

	private fun dp(value: Float) = value * density

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val width = MeasureSpec.getSize(widthMeasureSpec)
		val bezel = dp(BEZEL_DP)
		phoneScale = ((width - dp(SIDE_MARGIN_DP) * 2) / (phoneWidth + bezel * 2)).coerceAtMost(1f)
		val bar = getChildAt(0)
		(bar as? NavBarPreviewView)?.systemBottomInset = dp(GESTURE_INSET_DP).toInt()
		bar?.measure(
			MeasureSpec.makeMeasureSpec(phoneWidth, MeasureSpec.EXACTLY),
			MeasureSpec.makeMeasureSpec(phoneHeight, MeasureSpec.AT_MOST),
		)
		val height = dp(TOP_MARGIN_DP) + (phoneHeight + bezel) * phoneScale
		setMeasuredDimension(width, height.toInt())
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		val bezel = dp(BEZEL_DP)
		offsetX = (width - (phoneWidth + bezel * 2) * phoneScale) / 2f + bezel * phoneScale
		offsetY = dp(TOP_MARGIN_DP)
		// The bar sits on the screen's bottom edge; it keeps clear of the gesture handle by its padding, as in the app.
		val bar = getChildAt(0) ?: return
		bar.layout(0, phoneHeight - bar.measuredHeight, phoneWidth, phoneHeight)
		val fade = dp(FADE_DP)
		fadePaint.shader = LinearGradient(
			0f, 0f, 0f, fade,
			context.getThemeColor(materialR.attr.colorSurfaceContainerLowest),
			ColorUtils.setAlphaComponent(context.getThemeColor(materialR.attr.colorSurfaceContainerLowest), 0),
			Shader.TileMode.CLAMP,
		)
	}

	override fun dispatchDraw(canvas: Canvas) {
		val bezel = dp(BEZEL_DP)
		val corner = dp(SCREEN_CORNER_DP)
		canvas.save()
		canvas.translate(offsetX, offsetY)
		canvas.scale(phoneScale, phoneScale)
		// The phone's body, open at the top, where the preview fades out.
		paint.style = Paint.Style.FILL
		paint.color = bezelColor
		rect.set(-bezel, -corner, phoneWidth + bezel, phoneHeight + bezel)
		canvas.drawRoundRect(rect, corner + bezel, corner + bezel, paint)
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = dp(BEZEL_EDGE_DP)
		paint.color = edgeColor
		canvas.drawRoundRect(rect, corner + bezel, corner + bezel, paint)
		// The screen, with its rounded corners.
		screenPath.reset()
		rect.set(0f, -corner, phoneWidth.toFloat(), phoneHeight.toFloat())
		screenPath.addRoundRect(rect, corner, corner, Path.Direction.CW)
		canvas.save()
		canvas.clipPath(screenPath)
		paint.style = Paint.Style.FILL
		paint.color = screenColor
		canvas.drawRect(rect, paint)
		drawContent(canvas)
		super.dispatchDraw(canvas)
		drawHandle(canvas)
		canvas.restore()
		canvas.restore()
		// The top fades into the card, so it reads as the lower part of a phone.
		canvas.drawRect(0f, 0f, width.toFloat(), dp(FADE_DP), fadePaint)
	}

	/** A History screen in the theme's colours: covers with their titles, scrolling on behind the bar. */
	private fun drawContent(canvas: Canvas) {
		val padding = dp(SCREEN_PADDING_DP)
		val gap = dp(TILE_GAP_DP)
		val tileWidth = (phoneWidth - padding * 2 - gap * (COLUMNS - 1)) / COLUMNS
		val tileHeight = tileWidth * 1.4f
		val lineHeight = dp(8f)
		var top = padding
		var row = 0
		while (top < phoneHeight) {
			for (column in 0 until COLUMNS) {
				val left = padding + column * (tileWidth + gap)
				paint.color = tileColors[(row * COLUMNS + column) % tileColors.size]
				rect.set(left, top, left + tileWidth, top + tileHeight)
				canvas.drawRoundRect(rect, dp(12f), dp(12f), paint)
				paint.color = lineColor
				val lineTop = top + tileHeight + dp(8f)
				rect.set(left, lineTop, left + tileWidth * (0.9f - 0.2f * ((row + column) % 2)), lineTop + lineHeight)
				canvas.drawRoundRect(rect, lineHeight / 2f, lineHeight / 2f, paint)
			}
			top += tileHeight + dp(8f) + lineHeight + gap * 1.5f
			row++
		}
		// The search bar of the main screen, where the visible part begins.
		paint.color = searchColor
		rect.set(padding, -dp(24f), phoneWidth - padding, dp(8f))
		canvas.drawRoundRect(rect, dp(28f), dp(28f), paint)
	}

	private fun drawHandle(canvas: Canvas) {
		val width = dp(HANDLE_WIDTH_DP)
		val height = dp(HANDLE_HEIGHT_DP)
		val bottom = phoneHeight - dp(HANDLE_BOTTOM_DP)
		paint.color = handleColor
		rect.set((phoneWidth - width) / 2f, bottom - height, (phoneWidth + width) / 2f, bottom)
		canvas.drawRoundRect(rect, height / 2f, height / 2f, paint)
	}

	/** Whether touches reach the bar, at the place it is drawn, rather than whatever holds the preview. */
	var isBarTouchable = false

	override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = !isBarTouchable

	override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
		val bar = getChildAt(0)
		if (!isBarTouchable || bar == null || phoneScale <= 0f) {
			return super.dispatchTouchEvent(ev)
		}
		// The bar is laid out at the phone's size and drawn scaled down: touches go the reverse way.
		touchMatrix.reset()
		touchMatrix.postTranslate(-offsetX, -offsetY)
		touchMatrix.postScale(1f / phoneScale, 1f / phoneScale)
		touchMatrix.postTranslate(-bar.left.toFloat(), -bar.top.toFloat())
		val event = MotionEvent.obtain(ev)
		event.transform(touchMatrix)
		val isHandled = bar.dispatchTouchEvent(event)
		event.recycle()
		return isHandled
	}
}
