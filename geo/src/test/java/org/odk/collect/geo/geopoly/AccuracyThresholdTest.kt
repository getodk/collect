package org.odk.collect.geo.geopoly

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

class AccuracyThresholdTest {

    @Test
    fun `#fromString returns accuracy threshold with matching name`() {
        AccuracyThreshold.entries.forEach {
            assertThat(AccuracyThreshold.fromString(it.name), equalTo(it))
        }
    }

    @Test
    fun `#fromString returns TEN_METERS when value is null`() {
        assertThat(AccuracyThreshold.fromString(null), equalTo(AccuracyThreshold.TEN_METERS))
    }

    @Test
    fun `#fromString returns TEN_METERS when value is unknown`() {
        assertThat(AccuracyThreshold.fromString("UNKNOWN"), equalTo(AccuracyThreshold.TEN_METERS))
    }
}
