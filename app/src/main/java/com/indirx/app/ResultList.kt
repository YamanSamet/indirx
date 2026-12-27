package com.indirx.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.widget.ListView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isEmpty
import kotlin.math.roundToInt

/** A short list wraps its rows. Longer lists own their scroll gestures inside the page. */
internal class ResultList(context: Context) : ListView(context) {
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    val rowHeight = dp(52)
    private val gap = dp(6)
    private val maxHeight = dp(resources.configuration.screenHeightDp * 2 / 5)
        .coerceIn(rowHeight, rowHeight * 5 + gap * 4)
    private var heightLimit = maxHeight
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumb = RectF()
    private var grabOffset: Float? = null
    private var measuringRow: android.view.View? = null

    init {
        id = R.id.found_results
        divider = Color.TRANSPARENT.toDrawable()
        dividerHeight = gap
        selector = Color.TRANSPARENT.toDrawable()
        isVerticalScrollBarEnabled = false
        isNestedScrollingEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isSaveEnabled = false
    }

    /** Fit whole ordinary rows; a taller, wrapped title can still scroll inside the list. */
    fun fitIn(available: Int): Boolean {
        val space = available.coerceIn(rowHeight, maxHeight)
        val rows = (space + gap) / (rowHeight + gap)
        val limit = if (count > 1 && rows < count) rows * (rowHeight + gap) - gap else space
        if (heightLimit == limit) return false
        heightLimit = limit
        forceLayout()
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) heightLimit
            else minOf(heightLimit, MeasureSpec.getSize(heightMeasureSpec))
        // One extra pixel distinguishes an exact fit from a clipped last row. ListView
        // stops measuring at the limit even when the playlist has thousands of items.
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit + 1, MeasureSpec.AT_MOST))
        val inset = if (measuredHeight > limit) dp(14) else 0
        if (paddingRight != inset) {
            setPadding(0, 0, inset, 0)
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
        } else if (measuredHeight > limit) setMeasuredDimension(measuredWidth, limit)
    }

    private fun updateThumb(): Boolean {
        if (isEmpty() || (!canScrollList(-1) && !canScrollList(1))) return false
        val first = getChildAt(0)
        val last = getChildAt(childCount - 1)
        // Include fractional rows so dragging a wrapped title moves the indicator smoothly.
        val before = (firstVisiblePosition - first.top.toFloat() / (first.height + gap)).coerceAtLeast(0f)
        val after = (count - lastVisiblePosition - 1 + (last.bottom - height).toFloat() / (last.height + gap)).coerceAtLeast(0f)
        val hidden = before + after
        if (hidden <= 0f) return false
        val length = (height * (1f - hidden / count)).coerceAtLeast(dp(40).toFloat()).coerceAtMost(height * .9f)
        val top = (height - length) * before / hidden
        thumb.set((width - dp(7)).toFloat(), top, width.toFloat(), top + length)
        return true
    }

    override fun onDrawForeground(canvas: Canvas) {
        super.onDrawForeground(canvas)
        if (!updateThumb()) return
        val radius = thumb.width() / 2
        paint.color = 0xff0c1626.toInt()
        canvas.drawRoundRect(thumb.left, 0f, thumb.right, height.toFloat(), radius, radius, paint)
        paint.color = if (grabOffset == null) 0xff789dd9.toInt() else 0xffc5dcff.toInt()
        canvas.drawRoundRect(thumb, radius, radius, paint)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            grabOffset = null
            if (updateThumb()) {
                // Keep the outer ScrollView stationary for the entire swipe, including at both ends.
                parent?.requestDisallowInterceptTouchEvent(true)
                if (event.x >= width - dp(26)) {
                    smoothScrollBy(0, 0)
                    grabOffset = if (event.y in thumb.top..thumb.bottom) event.y - thumb.top else thumb.height() / 2
                    if (event.y !in thumb.top..thumb.bottom) dragTo(event.y)
                    invalidate()
                }
            }
        }
        val dragging = grabOffset != null
        if (dragging && event.actionMasked == MotionEvent.ACTION_MOVE) dragTo(event.y)
        val handled = dragging || super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            grabOffset = null
            parent?.requestDisallowInterceptTouchEvent(false)
            if (dragging) invalidate()
        }
        return handled
    }

    private fun dragTo(y: Float) {
        if (count == 0 || height <= thumb.height()) return
        val fraction = ((y - (grabOffset ?: return)) / (height - thumb.height())).coerceIn(0f, 1f)
        // Anchor the corresponding point in the target row under the same fraction of the
        // viewport. Measure only the destination row when jumping over offscreen titles.
        val position = fraction * count
        val index = position.toInt().coerceAtMost(count - 1)
        val targetHeight = getChildAt(index - firstVisiblePosition)?.height ?: run {
            val row = adapter.getView(index, measuringRow, this)
            measuringRow = row
            row.measure(MeasureSpec.makeMeasureSpec(width - paddingRight, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            row.measuredHeight
        }
        val top = fraction * (height + gap) - (position - index) * (targetHeight + gap)
        setSelectionFromTop(index, top.roundToInt())
    }

    override fun setAdapter(adapter: android.widget.ListAdapter?) {
        measuringRow = null
        grabOffset = null
        super.setAdapter(adapter)
    }
}
