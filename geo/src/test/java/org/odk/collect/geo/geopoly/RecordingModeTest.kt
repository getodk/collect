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
