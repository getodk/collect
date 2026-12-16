package org.odk.collect.android.widgets.items

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.empty
import org.junit.Test
import org.junit.runner.RunWith
import org.odk.collect.android.formentry.questions.QuestionDetails
import org.odk.collect.android.support.MockFormEntryPromptBuilder
import org.odk.collect.android.widgets.support.FormElementFixtures.selectChoice
import org.odk.collect.android.widgets.support.FormEntryPromptSelectChoiceLoader
import org.odk.collect.android.widgets.support.QuestionWidgetHelpers.widgetDependencies
import org.odk.collect.android.widgets.support.QuestionWidgetHelpers.widgetTestActivity

@RunWith(AndroidJUnit4::class)
class LabelWidgetTest {

    @Test
    fun `widget is not registered for context menu`() {
        val activity = widgetTestActivity()
        val choices = listOf(selectChoice("a"), selectChoice("b"))
        val prompt = MockFormEntryPromptBuilder()
            .withSelectChoices(choices)
            .withSelectChoiceText(choices.associateWith { it.value })
            .build()

        LabelWidget(activity, QuestionDetails(prompt), FormEntryPromptSelectChoiceLoader(), widgetDependencies())
        assertThat(activity.viewsRegisterForContextMenu, empty())
    }
}
