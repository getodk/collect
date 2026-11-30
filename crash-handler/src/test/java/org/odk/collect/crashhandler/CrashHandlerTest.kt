package org.odk.collect.crashhandler

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class CrashHandlerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>().also {
        it.setTheme(com.google.android.material.R.style.Theme_MaterialComponents)
    }

    @Test
    fun `#hasCrashed returns false when there are no crashes registered and no conditions failed`() {
        val crashHandler = createCrashHandler()
        crashHandler.launchApp({})
        assertThat(crashHandler.hasCrashed(context), equalTo(false))
    }

    @Test
    fun `#hasCrashed returns true when a crash has been registered`() {
        createCrashHandler().registerCrash(context, RuntimeException())
        assertThat(createCrashHandler().hasCrashed(context), equalTo(true))
    }

    @Test
    fun `#hasCrashed returns true when the conditions check fails`() {
        val crashHandler = createCrashHandler()
        crashHandler.launchApp({ throw RuntimeException() })
        assertThat(crashHandler.hasCrashed(context), equalTo(true))
    }

    @Test
    fun `#launchApp runs onSuccess when the conditions check does not fail`() {
        val crashHandler = createCrashHandler()

        val onSuccess = mock<Runnable>()
        crashHandler.launchApp(conditionsCheck = { }, onSuccess = onSuccess)
        verify(onSuccess).run()
    }

    @Test
    fun `#launchApp does not run onSuccess when the conditions check fails`() {
        val crashHandler = createCrashHandler()

        val onSuccess = mock<Runnable>()
        crashHandler.launchApp(
            conditionsCheck = { throw RuntimeException() },
            onSuccess = onSuccess
        )
        verify(onSuccess, never()).run()
    }

    @Test
    fun `#canLaunch returns true  when there are no crashes registered and no conditions failed `() {
        val crashHandler = createCrashHandler()
        crashHandler.launchApp({})
        assertThat(crashHandler.canLaunch(context), equalTo(true))
    }

    @Test
    fun `#canLaunch returns false when a crash has been registered`() {
        createCrashHandler().registerCrash(context, RuntimeException())
        assertThat(createCrashHandler().canLaunch(context), equalTo(true))
    }

    @Test
    fun `#canLaunch returns true when the conditions check fails`() {
        val crashHandler = createCrashHandler()
        crashHandler.launchApp({ throw RuntimeException() })
        assertThat(crashHandler.canLaunch(context), equalTo(false))
    }

    private fun createCrashHandler() = CrashHandler()
}
