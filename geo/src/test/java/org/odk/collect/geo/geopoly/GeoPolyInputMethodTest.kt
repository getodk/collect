package org.odk.collect.geo.geopoly

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

class RecordingModeTest {

    @Test
    fun `#fromString returns mode with matching name`() {
        RecordingMode.entries.forEach {
            assertThat(RecordingMode.fromString(it.name), equalTo(it))
        }
    }

    @Test
    fun `#fromString returns PLACEMENT when value is null`() {
        assertThat(RecordingMode.fromString(null), equalTo(RecordingMode.PLACEMENT))
    }

    @Test
    fun `#fromString returns PLACEMENT when value is unknown`() {
        assertThat(RecordingMode.fromString("UNKNOWN"), equalTo(RecordingMode.PLACEMENT))
    }
}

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
