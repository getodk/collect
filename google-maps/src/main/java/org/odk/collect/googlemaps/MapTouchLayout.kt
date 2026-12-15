package org.odk.collect.googlemaps

import android.content.Context
import android.graphics.Point
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Handles touches before Google Maps sees them, for two reasons:
 *
 * 1. Taps near a marker are taken by the marker and reported with its position, so this remembers
 * where the last touch ended to get the real tap location
 * (https://github.com/getodk/collect/issues/5226).
 *
 * 2. Markers can only be dragged after a long press, so this starts a drag as soon as a touch
 * that began on a draggable marker moves (https://github.com/getodk/collect/issues/7510).
 */
internal class MapTouchLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var markerDragListener: MarkerDragListener? = null

    private var lastTap: Point? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var touchStartedOnMarker = false
    private var dragging = false

    fun consumeLastTap(): Point? {
        return lastTap.also { lastTap = null }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = false
                downX = ev.x
                downY = ev.y
                touchStartedOnMarker = markerDragListener?.onTouchDown(toPoint(ev)) == true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                touchStartedOnMarker = false
                if (dragging) return endDrag()
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragging) {
                    markerDragListener?.onDrag(toPoint(ev))
                    return true
                }
                // Fingers move slightly even during a tap, so only start dragging once the touch has
                // moved further than that. The children have seen the start of the touch but won't
                // see the rest of it, so tell them that the touch was cancelled.
                if (touchStartedOnMarker && hypot(ev.x - downX, ev.y - downY) > touchSlop) {
                    dragging = true
                    cancelChildrenTouch(ev)
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                if (dragging) return endDrag()
                lastTap = toPoint(ev)
            }

            MotionEvent.ACTION_CANCEL -> if (dragging) return endDrag()
        }

        return super.dispatchTouchEvent(ev)
    }

    private fun endDrag(): Boolean {
        dragging = false
        markerDragListener?.onDragEnd()
        return true
    }

    private fun cancelChildrenTouch(ev: MotionEvent) {
        val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    private fun toPoint(ev: MotionEvent): Point {
        return Point(ev.x.roundToInt(), ev.y.roundToInt())
    }

    interface MarkerDragListener {
        /** Returns whether the touch started on a draggable marker. */
        fun onTouchDown(point: Point): Boolean
        fun onDrag(point: Point)
        fun onDragEnd()
    }
}
