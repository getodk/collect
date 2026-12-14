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
import com.google.android.gms.maps.model.LatLng
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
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
        // Scaled down so that latitudes stay within the valid range
        it.screenToMap = { point -> LatLng(point.y / 10.0, point.x / 10.0) }
    }

    @Test
    fun `a tap is passed to the map and recorded`() {
        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_UP, Finger(100f, 100f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP))
        assertThat(mapTouchLayout.consumeLastTap(), equalTo(LatLng(10.0, 10.0)))
        assertThat(mapTouchLayout.consumeLastTap(), nullValue())
    }

    @Test
    fun `a touch on a marker that moves within the touch slop is passed to the map`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Finger(100f + touchSlop, 100f))
        touch(MotionEvent.ACTION_UP, Finger(100f + touchSlop, 100f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP))
    }

    @Test
    fun `a touch on a marker that moves beyond the touch slop drags the marker instead of moving the map`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Finger(100f + touchSlop + 1, 100f))
        touch(MotionEvent.ACTION_MOVE, Finger(300f, 300f))
        touch(MotionEvent.ACTION_UP, Finger(300f, 300f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL))
        assertThat(markerDragListener.calls, contains("drag(30.0, 30.0)", "dragEnd"))
    }

    @Test
    fun `a touch that does not start on a marker is passed to the map`() {
        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Finger(300f, 300f))
        touch(MotionEvent.ACTION_UP, Finger(300f, 300f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP))
    }

    @Test
    fun `a touch on a marker before the map is ready is passed to the map and not recorded`() {
        mapTouchLayout.screenToMap = null
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Finger(300f, 300f))
        touch(MotionEvent.ACTION_UP, Finger(300f, 300f))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP))
        assertThat(markerDragListener.calls, empty())
        assertThat(mapTouchLayout.consumeLastTap(), nullValue())
    }

    @Test
    fun `a two finger gesture that starts on a marker is passed to the map`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_POINTER_DOWN, Finger(100f, 100f), Finger(500f, 500f, id = 1))
        touch(MotionEvent.ACTION_MOVE, Finger(50f, 50f), Finger(700f, 700f, id = 1))

        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE))
    }

    @Test
    fun `a second finger ends a drag`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Finger(200f, 200f))
        touch(MotionEvent.ACTION_MOVE, Finger(300f, 300f))
        touch(MotionEvent.ACTION_POINTER_DOWN, Finger(300f, 300f), Finger(800f, 800f, id = 1))
        touch(MotionEvent.ACTION_MOVE, Finger(400f, 400f), Finger(800f, 800f, id = 1))
        touch(MotionEvent.ACTION_UP, Finger(400f, 400f))

        assertThat(markerDragListener.calls, contains("drag(30.0, 30.0)", "dragEnd"))
        assertThat(map.actions, contains(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL))
    }

    @Test
    fun `a cancelled drag ends`() {
        markerDragListener.isOnMarker = true

        touch(MotionEvent.ACTION_DOWN, Finger(100f, 100f))
        touch(MotionEvent.ACTION_MOVE, Finger(200f, 200f))
        touch(MotionEvent.ACTION_CANCEL, Finger(200f, 200f))

        assertThat(markerDragListener.calls, contains("dragEnd"))
    }

    private fun touch(action: Int, vararg fingers: Finger) {
        // For POINTER_DOWN Android also stores which finger went down (the last one)
        val actionWithPointerIndex = if (action == MotionEvent.ACTION_POINTER_DOWN) {
            action or (fingers.lastIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        } else {
            action
        }

        val properties = fingers.map { PointerProperties().apply { id = it.id } }.toTypedArray()

        val coords = fingers.map {
            PointerCoords().apply {
                x = it.x
                y = it.y
            }
        }.toTypedArray()

        val event = MotionEvent.obtain(0, 0, actionWithPointerIndex, fingers.size, properties, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        mapTouchLayout.dispatchTouchEvent(event)
        event.recycle()
    }

    private data class Finger(val x: Float, val y: Float, val id: Int = 0)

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

        override fun onDrag(latLng: LatLng) {
            calls.add("drag(${latLng.latitude}, ${latLng.longitude})")
        }

        override fun onDragEnd() {
            calls.add("dragEnd")
        }
    }
}
