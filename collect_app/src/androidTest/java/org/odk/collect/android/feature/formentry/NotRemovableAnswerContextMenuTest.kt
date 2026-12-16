package org.odk.collect.android.feature.formentry

import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.odk.collect.android.support.rules.BlankFormTestRule
import org.odk.collect.android.support.rules.EnableQuestionWidgetLongPressRule
import org.odk.collect.android.support.rules.TestRuleChain
import org.odk.collect.strings.R

class NotRemovableAnswerContextMenuTest {

    private val rule = BlankFormTestRule("url-question-in-repeat.xml", "Url question in repeat")

    @get:Rule
    val ruleChain: RuleChain = TestRuleChain.chain()
        .around(EnableQuestionWidgetLongPressRule())
        .around(rule)

    @Test
    fun longPressingQuestionInRepeat_onlyAllowsDeletingRepeat() {
        rule.startInFormEntry()
            .swipeToNextQuestion("Url in repeat")
            .longClickOnText("Url in repeat")
            .assertText(R.string.delete_repeat)
            .assertTextDoesNotExist(R.string.clear_answer)
    }

    @Test
    fun longPressingQuestionOutsideRepeat_doesNotShowMenu() {
        rule.startInFormEntry()
            .longClickOnText("Url outside repeat")
            .assertTextDoesNotExist(R.string.edit_prompt)
            .assertTextDoesNotExist(R.string.clear_answer)
    }
}
