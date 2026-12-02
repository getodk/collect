package org.odk.collect.android.feature.formentry

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.odk.collect.android.support.FakeClickableMapFragment
import org.odk.collect.android.support.TestDependencies
import org.odk.collect.android.support.rules.BlankFormTestRule
import org.odk.collect.android.support.rules.EnableQuestionWidgetLongPressRule
import org.odk.collect.android.support.rules.TestRuleChain
import org.odk.collect.maps.MapFragmentFactory
import org.odk.collect.settings.SettingsProvider
import org.odk.collect.strings.R
import org.odk.collect.testshared.AssertionFramework

class RemoveGeoResponseTest {

    private val mapFragment = FakeClickableMapFragment()
    private val testDependencies = object : TestDependencies() {
        override fun providesMapFragmentFactory(settingsProvider: SettingsProvider): MapFragmentFactory {
            return MapFragmentFactory { mapFragment }
        }
    }

    private val rule = BlankFormTestRule("geo-questions-with-defaults.xml", "Geo questions with defaults")

    @get:Rule
    val ruleChain: RuleChain = TestRuleChain.chain(testDependencies)
        .around(EnableQuestionWidgetLongPressRule())
        .around(rule)

    @Test
    fun removingGeopointResponse_removesThePointFromTheMap() {
        rule.startInFormEntry()
            .longPressOnQuestion("Point")
            .removeResponse()
            .clickOnString(R.string.get_point, AssertionFramework.COMPOSE)
            .checkIsIdDisplayed(org.odk.collect.geo.R.id.accept_location)

        assertThat(mapFragment.hasMarkerAt(10.0, 20.0), equalTo(false))
    }

    @Test
    fun removingGeotraceResponse_removesTheTraceFromTheMap() {
        rule.startInFormEntry()
            .swipeToNextQuestion("Trace")
            .longPressOnQuestion("Trace")
            .removeResponse()
            .clickOnString(R.string.get_line, AssertionFramework.COMPOSE)
            .checkIsIdDisplayed(org.odk.collect.geo.R.id.save)

        assertThat(mapFragment.getPolyPoints(), empty())
    }

    @Test
    fun removingGeoshapeResponse_removesTheShapeFromTheMap() {
        rule.startInFormEntry()
            .swipeToNextQuestion("Trace")
            .swipeToNextQuestion("Shape")
            .longPressOnQuestion("Shape")
            .removeResponse()
            .clickOnString(R.string.get_polygon, AssertionFramework.COMPOSE)
            .checkIsIdDisplayed(org.odk.collect.geo.R.id.save)

        assertThat(mapFragment.getPolyPoints(), empty())
    }
}
