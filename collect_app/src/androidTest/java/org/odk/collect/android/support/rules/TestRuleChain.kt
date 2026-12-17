package org.odk.collect.android.support.rules

import android.Manifest
import android.os.Build
import androidx.test.rule.GrantPermissionRule
import org.junit.rules.RuleChain
import org.odk.collect.android.support.CountingTaskExecutorIdlingResource
import org.odk.collect.android.support.TestDependencies
import org.odk.collect.android.support.async.AsyncWorkTrackerIdlingResource

object TestRuleChain {

    @JvmStatic
    @JvmOverloads
    fun chain(
        testDependencies: TestDependencies = TestDependencies(),
        longPressMenuEnabled: Boolean = false
    ): RuleChain {
        val asyncWorkTrackerIdlingResource = AsyncWorkTrackerIdlingResource()
        val countingTaskExecutorIdlingResource = CountingTaskExecutorIdlingResource()
        val pageComposeRule = PageComposeRule()

        return RuleChain
            .outerRule(pageComposeRule.composeRule)
            .around(RetryOnDeviceErrorRule())
            .around(createGrantPermissionRule())
            .around(ResetRotationRule())
            .around(PrepDeviceForTestsRule())
            .around(ResetStateRule(testDependencies, longPressMenuEnabled))
            .around(countingTaskExecutorIdlingResource)
            .around(
                IdlingResourceRule(
                    listOf(asyncWorkTrackerIdlingResource, countingTaskExecutorIdlingResource)
                )
            )
            .around(pageComposeRule)
    }

    private fun createGrantPermissionRule() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GrantPermissionRule.grant(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            GrantPermissionRule.grant(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO
            )
        }
}
