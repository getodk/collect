package org.odk.collect.googlemaps

import android.content.Context
import android.graphics.Point
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Remembers where the last touch on this view or any of its children ended. It uses
 * [dispatchTouchEvent] because that also sees touches handled by its children.
 */
internal class TapRecorder @JvmOverloads constructor(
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
