package org.odk.collect.googlemaps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Point
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import com.google.android.gms.maps.model.LatLng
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

    var screenToMap: ((Point) -> LatLng)? = null

    private var lastTap: Point? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var touchStartedOnMarker = false
    private var dragging = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            lastTap = Point(ev.x.toInt(), ev.y.toInt())
        }
        return super.dispatchTouchEvent(ev)
    }

    fun consumeLastTap(): LatLng? {
        return lastTap?.let {
            lastTap = null
            screenToMap?.invoke(it)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                touchStartedOnMarker = toLatLng(ev)?.let { markerDragListener?.onTouchDown(it) } ?: false
            }

            MotionEvent.ACTION_POINTER_DOWN -> touchStartedOnMarker = false

            MotionEvent.ACTION_MOVE -> {
                if (touchStartedOnMarker && hypot(ev.x - downX, ev.y - downY) > touchSlop) {
                    dragging = true
                    return true
                }
            }
        }

        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging) {
            return false
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> toLatLng(ev)?.let { markerDragListener?.onDrag(it) }

            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                markerDragListener?.onDragEnd()
            }
        }

        return true
    }

    private fun toLatLng(ev: MotionEvent): LatLng? {
        return screenToMap?.invoke(Point(ev.x.roundToInt(), ev.y.roundToInt()))
    }

    interface MarkerDragListener {
        /** Returns whether the touch started on a draggable marker. */
        fun onTouchDown(latLng: LatLng): Boolean
        fun onDrag(latLng: LatLng)
        fun onDragEnd()
    }
}
