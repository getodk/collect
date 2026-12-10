package org.odk.collect.android.formentry.audit

import android.location.Location
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.BEGINNING_OF_FORM
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.CHANGE_REASON
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.CONSTRAINT_ERROR
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.DELETE_REPEAT
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.END_OF_FORM
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.FINALIZE_ERROR
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.FORM_FINALIZE
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.FORM_RESUME
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.FORM_SAVE
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.FORM_START
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.GOOGLE_PLAY_SERVICES_NOT_AVAILABLE
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.GROUP
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.HIERARCHY
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.LOCATION_PERMISSIONS_GRANTED
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.LOCATION_PERMISSIONS_NOT_GRANTED
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.LOCATION_PROVIDERS_DISABLED
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.LOCATION_PROVIDERS_ENABLED
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.LOCATION_TRACKING_DISABLED
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.LOCATION_TRACKING_ENABLED
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.PROMPT_NEW_REPEAT
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.QUESTION
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.REPEAT
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.SAVE_ERROR
import org.odk.collect.android.formentry.audit.AuditEvent.AuditEventType.UNKNOWN_EVENT_TYPE
import org.odk.collect.android.javarosawrapper.FormController
import org.odk.collect.android.support.MockFormEntryPromptBuilder

class AuditEventLoggerTest {
    // All values are set so location coordinates should be collected
    private val testAuditConfig = AuditConfig.Builder().setMode("high-priority").setLocationMinInterval("10").setLocationMaxAge("60").setIsTrackingChangesEnabled(false).setIsIdentifyUserEnabled(false).setIsTrackChangesReasonEnabled(false).createAuditConfig()

    // At least one value is not set so location coordinates shouldn't be collected
    private val testAuditConfigWithNullValues = AuditConfig.Builder().setMode("high-priority").setLocationMinInterval("10").setLocationMaxAge(null).setIsTrackingChangesEnabled(false).setIsIdentifyUserEnabled(false).setIsTrackChangesReasonEnabled(false).createAuditConfig()

    private val testWriter = TestWriter()
    private val formController = mock<FormController>()

    @Before
    fun setup() {
        val prompt = MockFormEntryPromptBuilder()
            .withAnswerDisplayText("The answer")
            .build()
        whenever(formController.getQuestionPrompt(anyOrNull())).thenReturn(prompt)
    }

    @Test
    fun `does not write events when audit config is null`() {
        val auditEventLogger = AuditEventLogger(null, testWriter, formController)

        auditEventLogger.logEvent(END_OF_FORM, false, 0)
        auditEventLogger.flush() // Triggers event writing
        assertThat(testWriter.auditEvents.size, equalTo(0))
    }

    @Test
    fun `uses most accurate location for events`() {
        val auditEventLogger = AuditEventLogger(testAuditConfig, testWriter, formController)

        val location1 = mock<Location>()
        whenever(location1.latitude).thenReturn(54.380746599999995)
        whenever(location1.longitude).thenReturn(18.606523)
        whenever(location1.accuracy).thenReturn(5f)
        whenever(location1.time).thenReturn(1548156641000L)
        auditEventLogger.addLocation(location1)

        val location2 = mock<Location>()
        whenever(location2.latitude).thenReturn(54.37971080550665)
        whenever(location2.longitude).thenReturn(18.612874470947304)
        whenever(location2.accuracy).thenReturn(10f)
        whenever(location2.time).thenReturn(1548156655000L)
        auditEventLogger.addLocation(location2)

        val location3 = mock<Location>()
        whenever(location3.latitude).thenReturn(54.3819102504987)
        whenever(location3.longitude).thenReturn(18.62025591015629)
        whenever(location3.accuracy).thenReturn(12f)
        whenever(location3.time).thenReturn(1548156665000L)
        auditEventLogger.addLocation(location3)

        val location4 = mock<Location>()
        whenever(location4.latitude).thenReturn(54.38620882544086)
        whenever(location4.longitude).thenReturn(18.62523409008793)
        whenever(location4.accuracy).thenReturn(7f)
        whenever(location4.time).thenReturn(1548156688000L)
        auditEventLogger.addLocation(location4)

        val location5 = mock<Location>()
        whenever(location5.latitude).thenReturn(54.39070685202294)
        whenever(location5.longitude).thenReturn(18.617166005371132)
        whenever(location5.accuracy).thenReturn(20f)
        whenever(location5.time).thenReturn(1548156710000L)
        auditEventLogger.addLocation(location5)

        auditEventLogger.logEvent(END_OF_FORM, false, 1548156712000L)
        auditEventLogger.flush()

        val auditEvent = testWriter.auditEvents[0]
        assertThat(auditEvent.latitude, equalTo(location4.latitude.toString()))
        assertThat(auditEvent.longitude, equalTo(location4.longitude.toString()))
        assertThat(auditEvent.accuracy, equalTo(location4.accuracy.toString()))
    }

    @Test
    fun `ignores locations older than location max age`() {
        val auditEventLogger = AuditEventLogger(testAuditConfig, testWriter, formController)

        val location1 = mock<Location>()
        whenever(location1.latitude).thenReturn(54.380746599999995)
        whenever(location1.longitude).thenReturn(18.606523)
        whenever(location1.accuracy).thenReturn(2f)
        whenever(location1.time).thenReturn(0L)
        auditEventLogger.addLocation(location1)

        val location2 = mock<Location>()
        whenever(location2.latitude).thenReturn(54.37971080550665)
        whenever(location2.longitude).thenReturn(18.612874470947304)
        whenever(location2.accuracy).thenReturn(1f)
        whenever(location2.time).thenReturn(61 * 1000L)
        auditEventLogger.addLocation(location2)

        auditEventLogger.logEvent(END_OF_FORM, false, 120 * 1000L)
        auditEventLogger.flush()

        val auditEvent = testWriter.auditEvents[0]
        assertThat(auditEvent.latitude, equalTo(location2.latitude.toString()))
        assertThat(auditEvent.longitude, equalTo(location2.longitude.toString()))
        assertThat(auditEvent.accuracy, equalTo(location2.accuracy.toString()))
    }

    @Test
    fun `does not add location to events when location max age is not set`() {
        val auditEventLogger = AuditEventLogger(testAuditConfigWithNullValues, testWriter, formController)

        auditEventLogger.logEvent(END_OF_FORM, false, 0)
        auditEventLogger.flush() // Triggers event writing

        assertThat(testWriter.auditEvents[0].isLocationAlreadySet, equalTo(false))
    }

    @Test
    fun `#isDuplicateOfLastLocationEvent returns true only for same type as last location event`() {
        val auditEventLogger = AuditEventLogger(testAuditConfig, testWriter, formController)
        auditEventLogger.logEvent(LOCATION_PROVIDERS_ENABLED, false, 0)
        assertThat(auditEventLogger.isDuplicateOfLastLocationEvent(LOCATION_PROVIDERS_ENABLED), equalTo(true))
        auditEventLogger.logEvent(LOCATION_PROVIDERS_DISABLED, false, 0)
        assertThat(auditEventLogger.isDuplicateOfLastLocationEvent(LOCATION_PROVIDERS_DISABLED), equalTo(true))
        assertThat(auditEventLogger.isDuplicateOfLastLocationEvent(LOCATION_PROVIDERS_ENABLED), equalTo(false))

        auditEventLogger.flush() // Triggers event writing
        assertThat(testWriter.auditEvents.size, equalTo(2))
    }

    @Test
    fun `#logEvent adds user to event when user is set`() {
        val auditEventLogger = AuditEventLogger(AuditConfig.Builder().setMode(null).setLocationMinInterval(null).setLocationMaxAge(null).setIsTrackingChangesEnabled(false).setIsIdentifyUserEnabled(true).setIsTrackChangesReasonEnabled(false).createAuditConfig(), testWriter, formController)
        auditEventLogger.setUser("Riker")

        auditEventLogger.logEvent(END_OF_FORM, false, 0)
        auditEventLogger.flush() // Triggers event writing

        assertThat(testWriter.auditEvents[0].user, equalTo("Riker"))
    }

    @Test
    fun `#logEvent adds change reason to event`() {
        val auditEventLogger = AuditEventLogger(AuditConfig.Builder().setMode(null).setLocationMinInterval(null).setLocationMaxAge(null).setIsTrackingChangesEnabled(false).setIsIdentifyUserEnabled(false).setIsTrackChangesReasonEnabled(true).createAuditConfig(), testWriter, formController)

        auditEventLogger.logEvent(CHANGE_REASON, null, false, null, 123L, "Blah")
        auditEventLogger.flush() // Triggers event writing

        assertThat(testWriter.auditEvents[0].changeReason, equalTo("Blah"))
    }

    @Test
    fun `#logEvent sets end time of open question event when logging delete repeat`() {
        val auditEventLogger = AuditEventLogger(testAuditConfig, testWriter, formController)

        auditEventLogger.logEvent(QUESTION, false, 0)
        auditEventLogger.logEvent(DELETE_REPEAT, true, 0)

        assertThat(testWriter.auditEvents.size, equalTo(2))
        assertThat(testWriter.auditEvents[0].isEndTimeSet, equalTo(true))
    }

    @Test
    fun `logs all event types except beginning of form and repeat`() {
        val auditEventLogger = AuditEventLogger(testAuditConfig, testWriter, formController)

        auditEventLogger.logEvent(BEGINNING_OF_FORM, false, 0) // shouldn't be logged
        auditEventLogger.logEvent(QUESTION, false, 0)
        auditEventLogger.logEvent(GROUP, false, 0)
        auditEventLogger.logEvent(PROMPT_NEW_REPEAT, false, 0)
        auditEventLogger.logEvent(REPEAT, false, 0) // shouldn't be logged
        auditEventLogger.logEvent(END_OF_FORM, false, 0)
        auditEventLogger.logEvent(FORM_START, false, 0)
        auditEventLogger.logEvent(FORM_RESUME, false, 0)
        auditEventLogger.logEvent(FORM_SAVE, false, 0)
        auditEventLogger.logEvent(FORM_FINALIZE, false, 0)
        auditEventLogger.logEvent(HIERARCHY, false, 0)
        auditEventLogger.logEvent(SAVE_ERROR, false, 0)
        auditEventLogger.logEvent(FINALIZE_ERROR, false, 0)
        auditEventLogger.logEvent(CONSTRAINT_ERROR, false, 0)
        auditEventLogger.logEvent(DELETE_REPEAT, false, 0)
        auditEventLogger.logEvent(GOOGLE_PLAY_SERVICES_NOT_AVAILABLE, false, 0)
        auditEventLogger.logEvent(LOCATION_PERMISSIONS_GRANTED, false, 0)
        auditEventLogger.logEvent(LOCATION_PERMISSIONS_NOT_GRANTED, false, 0)
        auditEventLogger.logEvent(LOCATION_TRACKING_ENABLED, false, 0)
        auditEventLogger.logEvent(LOCATION_TRACKING_DISABLED, false, 0)
        auditEventLogger.logEvent(LOCATION_PROVIDERS_ENABLED, false, 0)
        auditEventLogger.logEvent(LOCATION_PROVIDERS_DISABLED, false, 0)
        auditEventLogger.logEvent(UNKNOWN_EVENT_TYPE, false, 0)

        auditEventLogger.flush() // Triggers event writing
        assertThat(testWriter.auditEvents.size, equalTo(21))
    }

    private class TestWriter : AuditEventLogger.AuditEventWriter {
        val auditEvents = mutableListOf<AuditEvent>()

        override fun writeEvents(auditEvents: List<AuditEvent>) {
            this.auditEvents.addAll(auditEvents)
        }

        override fun isWriting(): Boolean {
            return false
        }
    }
}
