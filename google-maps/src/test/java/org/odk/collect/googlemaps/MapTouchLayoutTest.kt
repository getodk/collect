package org.odk.collect.googlemaps

import android.content.Context
import android.graphics.Point
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import android.view.View
import android.view.ViewConfiguration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MapTouchLayoutTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val map = FakeMap(context)
    private val markerDragListener = FakeMarkerDragListener()
    private val mapTouchLayout = MapTouchLayout(context).also {
        it.addView(map)
        map.layout(0, 0, 1000, 1000)
        it.markerDragListener = markerDragListener
    }

    @Test
    fun `a tap is passed to the map and recorded`() {
        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_UP, Position(100f, 100f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP))
        assertThat(mapTouchLayout.consumeLastTap(), equalTo(Point(100, 100)))
        assertThat(mapTouchLayout.consumeLastTap(), nullValue())
    }

    @Test
    fun `a touch on a marker that moves within the touch slop is passed to the map`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(100f + touchSlop, 100f))
        touch(MotionEvent.ACTION_UP, Position(100f + touchSlop, 100f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP))
    }

    @Test
    fun `a touch on a marker that moves beyond the touch slop drags the marker instead of moving the map`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(100f + touchSlop + 1, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(300f, 300f))
        touch(MotionEvent.ACTION_UP, Position(300f, 300f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL))
        assertThat(markerDragListener.calls, contains("drag(300, 300)", "dragEnd"))
    }

    @Test
    fun `a touch that does not start on a marker is passed to the map`() {
        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(100f + touchSlop + 1, 100f))
        touch(MotionEvent.ACTION_UP, Position(100f + touchSlop + 1, 100f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP))
    }

    @Test
    fun `a touch without a drag listener is passed to the map`() {
        mapTouchLayout.markerDragListener = null

        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(100f + touchSlop + 1, 100f))
        touch(MotionEvent.ACTION_UP, Position(100f + touchSlop + 1, 100f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP))
    }

    @Test
    fun `a two finger gesture that starts on a marker is passed to the map`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_POINTER_DOWN, Position(100f, 100f), Position(500f, 500f))
        touch(MotionEvent.ACTION_MOVE, Position(100f + touchSlop + 1, 100f), Position(500f, 500f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE))
    }

    @Test
    fun `a second finger ends a drag`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(100f + touchSlop + 1, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(300f, 300f))
        touch(MotionEvent.ACTION_POINTER_DOWN, Position(300f, 300f), Position(800f, 800f))
        touch(MotionEvent.ACTION_MOVE, Position(400f, 400f), Position(800f, 800f))
        touch(MotionEvent.ACTION_UP, Position(400f, 400f))

        assertThat(markerDragListener.calls, contains("drag(300, 300)", "dragEnd"))
        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL))
    }

    @Test
    fun `a cancelled drag ends`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Position(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Position(100f + touchSlop + 1, 100f))
        touch(MotionEvent.ACTION_CANCEL, Position(100f + touchSlop + 1, 100f))

        assertThat(markerDragListener.calls, contains("dragEnd"))
    }

    private fun touch(action: Int, vararg positions: Position) {
        // For POINTER_DOWN Android also stores which finger went down (the last one)
        val actionWithPointerIndex = if (action == MotionEvent.ACTION_POINTER_DOWN) {
            action or (positions.lastIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        } else {
            action
        }

        val properties = positions.indices.map { PointerProperties().apply { id = it } }.toTypedArray()

        val coords = positions.map {
            PointerCoords().apply {
                x = it.x
                y = it.y
            }
        }.toTypedArray()

        val event = MotionEvent.obtain(0, 0, actionWithPointerIndex, positions.size, properties, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        mapTouchLayout.dispatchTouchEvent(event)
        event.recycle()
    }

    private data class Position(val x: Float, val y: Float)

    private class FakeMap(context: Context) : View(context) {
        val actions = mutableListOf<Int>()

        override fun onTouchEvent(event: MotionEvent): Boolean {
            actions.add(event.actionMasked)
            return true
        }
    }

    private class FakeMarkerDragListener : MapTouchLayout.MarkerDragListener {
        var isOnMarker = false
        val calls = mutableListOf<String>()

        override fun onTouchDown(point: Point) = isOnMarker

        override fun onDrag(point: Point) {
            calls.add("drag(${point.x}, ${point.y})")
        }

        override fun onDragEnd() {
            calls.add("dragEnd")
        }
    }
}
