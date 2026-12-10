package org.odk.collect.geo.geopoly

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

class IntervalTest {

    @Test
    fun `#fromString returns interval with matching name`() {
        Interval.entries.forEach {
            assertThat(Interval.fromString(it.name), equalTo(it))
        }
    }

    @Test
    fun `#fromString returns TWENTY_SECONDS when value is null`() {
        assertThat(Interval.fromString(null), equalTo(Interval.TWENTY_SECONDS))
    }

    @Test
    fun `#fromString returns TWENTY_SECONDS when value is unknown`() {
        assertThat(Interval.fromString("UNKNOWN"), equalTo(Interval.TWENTY_SECONDS))
    }
}
