package org.odk.collect.geo.geopoint

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.nullValue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.odk.collect.androidtest.FragmentScenarioExtensions.setFragmentResultListener
import org.odk.collect.async.Scheduler
import org.odk.collect.fragmentstest.FragmentScenarioLauncherRule
import org.odk.collect.geo.DaggerGeoDependencyComponent
import org.odk.collect.geo.GeoDependencyModule
import org.odk.collect.geo.GeoUtils.toMapPoint
import org.odk.collect.geo.R
import org.odk.collect.geo.support.FakeLocationTracker
import org.odk.collect.geo.support.FakeMapFragment
import org.odk.collect.geo.support.FakeMappableData
import org.odk.collect.geo.support.MapFragmentAssertions.hasZoomedToCurrentLocation
import org.odk.collect.geo.support.MapFragmentAssertions.showsCurrentLocation
import org.odk.collect.geo.support.MapFragmentAssertions.showsMappableData
import org.odk.collect.geo.support.MappableItemsFixtures
import org.odk.collect.geo.support.RobolectricApplication
import org.odk.collect.location.Location
import org.odk.collect.location.tracker.LocationTracker
import org.odk.collect.maps.MapFragment
import org.odk.collect.maps.MapFragmentFactory
import org.odk.collect.maps.MapPoint
import org.odk.collect.maps.circles.CurrentLocationDelegate
import org.odk.collect.maps.layers.ReferenceLayerRepository
import org.odk.collect.maps.markers.MarkerDescription
import org.odk.collect.material.MaterialProgressDialogFragment
import org.odk.collect.settings.InMemSettingsProvider
import org.odk.collect.settings.SettingsProvider
import org.odk.collect.strings.R.string
import org.odk.collect.testshared.EspressoAssertions
import org.odk.collect.testshared.EspressoInteractions
import org.odk.collect.testshared.FragmentResultRecorder
import org.odk.collect.testshared.RobolectricHelpers.getFragmentByClass
import org.odk.collect.webpage.WebPageService

@RunWith(AndroidJUnit4::class)
class GeoPointMapFragmentTest {
    private val map = FakeMapFragment(ready = true)

    private val locationTracker = FakeLocationTracker()

    @get:Rule
    val launcherRule = FragmentScenarioLauncherRule()

    @Before
    fun setUp() {
        overrideDependencies(map)
    }

    @Test
    fun `displays please wait message when location not set`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }) }

        EspressoAssertions.assertVisible(withText(string.please_wait_long))
    }

    @Test
    fun `displays status message when location set`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }) }

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)
        EspressoAssertions.assertVisible(withText("Accuracy: 4 m"))
    }

    @Test
    fun `returns point from first location fix when not draggable`() {
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false)
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        val firstLocation = Location(1.0, 2.0, 3.0, 4.0f)
        locationTracker.currentLocation = firstLocation
        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)

        EspressoInteractions.clickOn(withContentDescription(string.save))
        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(
            result.second.getString(GeoPointMapFragment.RESULT_GEOPOINT),
            equalTo("1.0 2.0 3.0 4.0")
        )
    }

    @Test
    fun `does not return point from first location fix when draggable`() {
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = true)
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)

        EspressoInteractions.clickOn(withContentDescription(string.save))
        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(result.second.getString(GeoPointMapFragment.RESULT_GEOPOINT), nullValue())
    }

    @Test
    fun `shows marker at first location fix when not draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false) }

        val firstLocation = Location(1.0, 2.0, 3.0, 4.0f)
        locationTracker.currentLocation = firstLocation
        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(firstLocation.toMapPoint()))
    }

    @Test
    fun `does not show marker at first location fix when draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = true) }

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(0))
    }

    @Test
    fun `zooms to first location fix`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }) }

        val location = Location(1.0, 2.0, 3.0, 4.0f)
        locationTracker.currentLocation = location

        assertThat(map, hasZoomedToCurrentLocation(location.toMapPoint()))
    }

    @Test
    fun `long pressing places marker when draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = true) }

        val point = MapPoint(5.0, 6.0)
        map.longPress(point)

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(point))
    }

    @Test
    fun `long pressing does not place marker when not draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false) }

        map.longPress(MapPoint(5.0, 6.0))

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(0))
    }

    @Test
    fun `long pressing does not place marker when read only`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = true, readOnly = true)
        }

        map.longPress(MapPoint(5.0, 6.0))

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(0))
    }

    @Test
    fun `long pressing does not move input point`() {
        val inputPoint = MapPoint(1.0, 2.0)
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, inputPoint, draggable = true)
        }

        map.longPress(MapPoint(5.0, 6.0))

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(inputPoint))
    }

    @Test
    fun `long pressing places marker after input point cleared`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, MapPoint(1.0, 2.0), draggable = true)
        }

        EspressoInteractions.clickOn(withContentDescription(string.clear))
        val point = MapPoint(5.0, 6.0)
        map.longPress(point)

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(point))
    }

    @Test
    fun `clicking add marker moves marker to the current location and centers on it`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false) }

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)
        val secondLocation = Location(5.0, 6.0, 7.0, 8.0f)
        locationTracker.currentLocation = secondLocation

        EspressoInteractions.clickOn(withContentDescription(string.record_geopoint))

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(secondLocation.toMapPoint()))

        assertThat(map.getCenter(), equalTo(secondLocation.toMapPoint()))
    }

    @Test
    fun `can drag marker after adding one when draggable`() {
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = true)
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        val location = Location(1.0, 2.0, 3.0, 4.0f)
        locationTracker.currentLocation = location
        EspressoInteractions.clickOn(withContentDescription(string.record_geopoint))
        assertThat(getPointMarkers().size, equalTo(1))

        val destination = MapPoint(2.0, 3.0)
        map.dragMarker(getPointMarkers().single(), destination)
        assertThat(getPointMarkers().single().point, equalTo(destination))

        EspressoInteractions.clickOn(withContentDescription(string.save))
        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(
            result.second.getString(GeoPointMapFragment.RESULT_GEOPOINT),
            equalTo("2.0 3.0 0.0 0.0")
        )
    }

    @Test
    fun `does not allow dragging marker when not draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false) }

        val location = Location(1.0, 2.0, 3.0, 4.0f)
        locationTracker.currentLocation = location
        map.dragMarker(getPointMarkers().single(), MapPoint(5.0, 6.0))

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(location.toMapPoint()))
    }

    @Test
    fun `shows marker and centers on it when input point provided`() {
        val inputPoint = MapPoint(1.0, 2.0)
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, inputPoint) }

        val markers = map.getMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point.latitude, equalTo(1.0))
        assertThat(markers[0].point.longitude, equalTo(2.0))

        assertThat(map.getCenter(), equalTo(inputPoint))
    }

    @Test
    fun `does not allow editing input point`() {
        val inputPoint = MapPoint(1.0, 2.0)
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, inputPoint, draggable = true)
        }

        map.dragMarker(getPointMarkers().single(), MapPoint(5.0, 6.0))

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(inputPoint))
    }

    @Test
    fun `does not allow editing input point when recreated before map is ready`() {
        val notReadyMap = FakeMapFragment(ready = false)
        overrideDependencies(notReadyMap)

        val inputPoint = MapPoint(1.0, 2.0)
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, inputPoint, draggable = true)
        }
        scenario.recreate()
        notReadyMap.ready()

        notReadyMap.longPress(MapPoint(5.0, 6.0))

        val markers = notReadyMap.getMarkers()
        assertThat(markers.size, equalTo(1))
        assertThat(markers[0].point, equalTo(inputPoint))
    }

    @Test
    fun `does not show accuracy status when there is an input point`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, MapPoint(0.0, 0.0)) }

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)
        EspressoAssertions.assertNotVisible(withText("Accuracy: 4 m"))

        EspressoInteractions.clickOn(withContentDescription(string.clear))
        EspressoAssertions.assertVisible(withText("Accuracy: 4 m"))
    }

    @Test
    fun `passing retain mock accuracy extra updates location tracker`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, retainMockAccuracy = true) }

        assertThat(locationTracker.retainMockAccuracy, equalTo(true))

        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, null, false, false, false)
        }

        assertThat(locationTracker.retainMockAccuracy, equalTo(false))
    }

    @Test
    fun `recreating the fragment with the layers dialog displayed does not crash the app`() {
        val scenario =
            launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }) }

        onView(withId(R.id.layer_menu)).perform(click())

        scenario.recreate()
    }

    @Test
    fun `clicking zoom zooms to the current location`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }) }

        locationTracker.currentLocation = Location(5.0, 5.0)
        locationTracker.currentLocation = Location(6.0, 6.0)

        EspressoInteractions.clickOn(withContentDescription(string.show_my_location))
        assertThat(map, hasZoomedToCurrentLocation(MapPoint(6.0, 6.0)))
    }

    @Test
    fun `shows current location`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }) }

        val firstLocation = Location(2.0, 2.0, accuracy = 5.2f)
        locationTracker.currentLocation = firstLocation
        assertThat(map, showsCurrentLocation(firstLocation.toMapPoint()))

        val secondLocation = Location(3.0, 2.0, accuracy = 2.1f)
        locationTracker.currentLocation = secondLocation
        assertThat(map, showsCurrentLocation(secondLocation.toMapPoint()))
        assertThat(map, not(showsCurrentLocation(firstLocation.toMapPoint())))
    }

    @Test
    fun `clicking clear clears marker`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false) }

        val location = Location(2.0, 2.0, accuracy = 5.2f)
        locationTracker.currentLocation = location
        assertThat(map.getMarkers().size, equalTo(2))

        EspressoInteractions.clickOn(withContentDescription(string.clear))
        assertThat(map.getMarkers().size, equalTo(1))
        assertThat(map, showsCurrentLocation(location.toMapPoint()))
    }

    @Test
    fun `does not place point at location fix after clear when not draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false) }

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)
        EspressoInteractions.clickOn(withContentDescription(string.clear))
        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)

        val markers = getPointMarkers()
        assertThat(markers.size, equalTo(0))
    }

    @Test
    fun `clicking clear when input point provided keeps marker cleared after recreation`() {
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, MapPoint(0.0, 0.0))
        }

        val location = Location(2.0, 2.0, accuracy = 5.2f)
        locationTracker.currentLocation = location

        EspressoInteractions.clickOn(withContentDescription(string.clear))
        assertThat(map.getMarkers().size, equalTo(1))
        assertThat(map, showsCurrentLocation(location.toMapPoint()))

        scenario.recreate()
        assertThat(map.getMarkers().size, equalTo(1))
    }

    @Test
    fun `does not enable place marker button at location fix when input point provided and draggable`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, MapPoint(1.0, 2.0), draggable = true)
        }

        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)
        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `does not enable place marker button at location fix when input point provided and not draggable`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, MapPoint(1.0, 2.0), draggable = false)
        }

        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)
        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `enables place marker button when input point marker cleared and draggable`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, MapPoint(1.0, 2.0), draggable = true)
        }

        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
        EspressoInteractions.clickOn(withContentDescription(string.clear))
        EspressoAssertions.assertEnabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `enables place marker button when input point marker cleared and not draggable`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, MapPoint(1.0, 2.0), draggable = false)
        }

        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
        EspressoInteractions.clickOn(withContentDescription(string.clear))
        EspressoAssertions.assertEnabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `enables place marker button at first location fix when draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = true) }

        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)
        EspressoAssertions.assertEnabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `enables place marker button at first location fix when not draggable`() {
        launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false) }

        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)
        EspressoAssertions.assertEnabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `does not enable place marker button at location fix when read only and draggable`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = true, readOnly = true)
        }

        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)
        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `does not enable place marker button at location fix when read only and not draggable`() {
        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, draggable = false, readOnly = true)
        }

        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)
        EspressoAssertions.assertDisabled(withContentDescription(string.record_geopoint))
    }

    @Test
    fun `shows items from mappable data`() {
        val mappableData = FakeMappableData(
            listOf(
                MappableItemsFixtures.point(),
                MappableItemsFixtures.actionMappableLine(),
                MappableItemsFixtures.actionMappablePolygon()
            )
        )

        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, mappableData = mappableData)
        }
        assertThat(map, showsMappableData(mappableData, background = true, clickable = false))
    }

    @Test
    fun `shows progress while loading mappable items`() {
        val mappableData = FakeMappableData(emptyList())
        mappableData.isLoading = false

        launcherRule.launchInContainer {
            GeoPointMapFragment({ OnBackPressedDispatcher() }, mappableData = mappableData)
        }
            .onFragment {
                val dialogClass = MaterialProgressDialogFragment::class.java
                assertThat(
                    getFragmentByClass(it.childFragmentManager, dialogClass),
                    nullValue()
                )

                mappableData.isLoading = true
                assertThat(
                    getFragmentByClass(it.childFragmentManager, dialogClass),
                    notNullValue()
                )

                mappableData.isLoading = false
                assertThat(
                    getFragmentByClass(it.childFragmentManager, dialogClass),
                    nullValue()
                )
            }
    }

    @Test
    fun `recreating retains center when there is a point`() {
        val inputPoint = MapPoint(-1.0, -1.0)
        val scenario = launcherRule.launchInContainer { GeoPointMapFragment({ OnBackPressedDispatcher() }, inputPoint) }

        val center = MapPoint(5.0, 5.0)
        map.setCenter(center)
        scenario.recreate()
        assertThat(map.getCenter(), equalTo(center))
    }

    @Test
    fun `pressing back sets cancelled result when there is no point`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher })
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        onBackPressedDispatcher.onBackPressed()
        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(result.second.isEmpty, equalTo(true))
    }

    @Test
    fun `pressing back sets cancelled result when input point has not been modified`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, MapPoint(1.0, 2.0))
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        onBackPressedDispatcher.onBackPressed()
        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(result.second.isEmpty, equalTo(true))
    }

    @Test
    fun `pressing back sets cancelled result when point was placed at first location fix`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, draggable = false)
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)

        onBackPressedDispatcher.onBackPressed()
        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(result.second.isEmpty, equalTo(true))
    }

    @Test
    fun `pressing back sets cancelled result when placed point was cleared and there was no input point`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, draggable = true)
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        map.longPress(MapPoint(5.0, 6.0))
        EspressoInteractions.clickOn(withContentDescription(string.clear))

        onBackPressedDispatcher.onBackPressed()
        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(result.second.isEmpty, equalTo(true))
    }

    @Test
    fun `pressing back and clicking cancel sets no result when input point was cleared`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, MapPoint(1.0, 2.0))
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        EspressoInteractions.clickOn(withContentDescription(string.clear))

        onBackPressedDispatcher.onBackPressed()
        EspressoInteractions.clickOn(withText(string.cancel), root = isDialog())

        assertThat(resultListener.getAll().isEmpty(), equalTo(true))
    }

    @Test
    fun `pressing back and clicking discard sets cancelled result when input point was cleared`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        val scenario = launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, MapPoint(1.0, 2.0))
        }

        val resultListener = FragmentResultRecorder()
        scenario.setFragmentResultListener(GeoPointMapFragment.REQUEST_GEOPOINT, resultListener)

        EspressoInteractions.clickOn(withContentDescription(string.clear))

        onBackPressedDispatcher.onBackPressed()
        EspressoInteractions.clickOn(withText(string.discard), root = isDialog())

        val result = resultListener.getAll().last()
        assertThat(result.first, equalTo(GeoPointMapFragment.REQUEST_GEOPOINT))
        assertThat(result.second.isEmpty, equalTo(true))
    }

    @Test
    fun `pressing back shows discard dialog when input point was replaced`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, MapPoint(1.0, 2.0))
        }

        EspressoInteractions.clickOn(withContentDescription(string.clear))
        map.longPress(MapPoint(5.0, 6.0))

        onBackPressedDispatcher.onBackPressed()
        EspressoAssertions.assertVisible(withText(string.geo_exit_warning), root = isDialog())
    }

    @Test
    fun `pressing back shows discard dialog when point placed at first location fix was replaced`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, draggable = false)
        }

        locationTracker.currentLocation = Location(1.0, 2.0, 3.0, 4.0f)
        locationTracker.currentLocation = Location(5.0, 6.0, 7.0, 8.0f)
        EspressoInteractions.clickOn(withContentDescription(string.record_geopoint))

        onBackPressedDispatcher.onBackPressed()
        EspressoAssertions.assertVisible(withText(string.geo_exit_warning), root = isDialog())
    }

    @Test
    fun `pressing back shows discard dialog when point was dragged`() {
        val onBackPressedDispatcher = OnBackPressedDispatcher()
        launcherRule.launchInContainer {
            GeoPointMapFragment({ onBackPressedDispatcher }, draggable = true)
        }

        map.longPress(MapPoint(5.0, 6.0))
        map.dragMarker(getPointMarkers().single(), MapPoint(7.0, 8.0))

        onBackPressedDispatcher.onBackPressed()
        EspressoAssertions.assertVisible(withText(string.geo_exit_warning), root = isDialog())
    }

    private fun getPointMarkers(): List<MarkerDescription> {
        return map.getMarkers()
            .filter { it.iconDescription != CurrentLocationDelegate.ICON_DESCRIPTION }
    }

    private fun overrideDependencies(mapFragment: MapFragment) {
        val application = ApplicationProvider.getApplicationContext<RobolectricApplication>()
        application.geoDependencyComponent = DaggerGeoDependencyComponent.builder()
            .application(application)
            .geoDependencyModule(object : GeoDependencyModule() {
                override fun providesMapFragmentFactory(): MapFragmentFactory {
                    return object : MapFragmentFactory {
                        override fun createMapFragment(): MapFragment {
                            return mapFragment
                        }
                    }
                }

                override fun providesLocationTracker(application: Application): LocationTracker {
                    return locationTracker
                }

                override fun providesReferenceLayerRepository(): ReferenceLayerRepository {
                    return mock()
                }

                override fun providesScheduler(): Scheduler {
                    return mock()
                }

                override fun providesSettingsProvider(): SettingsProvider {
                    return InMemSettingsProvider()
                }

                override fun providesWebPageService(): WebPageService {
                    return mock()
                }
            })
            .build()
    }
}
