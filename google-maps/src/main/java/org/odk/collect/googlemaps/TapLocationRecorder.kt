package org.odk.collect.googlemaps

import android.content.Context
import android.graphics.Point
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Remembers where the user last tapped the map.
 *
 * In Google Maps a marker swallows any tap on or near it (within its icon): the tap is reported
 * as a marker click instead of a map click, and the marker click doesn't say where the tap was.
 * Without knowing the tap location, the only position available is the marker's, so tapping close
 * to a marker (e.g. to add a new vertex next to an existing one) would add the point exactly on
 * top of that marker. [GoogleMapFragment] uses the location recorded here to add it where the
 * user actually tapped instead.
 */
class TapLocationRecorder @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private var lastTap: Point? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            lastTap = Point(ev.x.toInt(), ev.y.toInt())
        }
        return super.dispatchTouchEvent(ev)
    }

    fun consumeLastTap(): Point? {
        return lastTap.also { lastTap = null }
    }
}
