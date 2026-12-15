package org.odk.collect.android.widgets

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.empty
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.odk.collect.android.formentry.FormEntryViewModel
import org.odk.collect.android.formentry.questions.QuestionDetails
import org.odk.collect.android.support.MockFormEntryPromptBuilder
import org.odk.collect.android.utilities.Appearances
import org.odk.collect.android.widgets.support.FormElementFixtures.selectChoice
import org.odk.collect.android.widgets.support.QuestionWidgetHelpers.widgetDependencies
import org.odk.collect.android.widgets.support.QuestionWidgetHelpers.widgetTestActivity

@RunWith(AndroidJUnit4::class)
class TimedGridWidgetTest {

    @Test
    fun `widget is not registered for context menu`() {
        val activity = widgetTestActivity()
        val choices = listOf(selectChoice("a"), selectChoice("b"))
        val prompt = MockFormEntryPromptBuilder()
            .withAppearance(Appearances.X_TIMED_GRID)
            .withSelectChoices(choices)
            .withSelectChoiceText(choices.associateWith { it.value })
            .build()
        val formEntryViewModel = mock<FormEntryViewModel> {
            on { loadSelectChoices(any()) } doReturn choices
        }

        TimedGridWidget(activity, QuestionDetails(prompt), widgetDependencies(), formEntryViewModel)
        assertThat(activity.viewsRegisterForContextMenu, empty())
    }
}
