package org.odk.collect.android.widgets.image

import android.content.Intent
import android.provider.MediaStore
import android.view.View
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.imageDecoderEnabled
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import net.bytebuddy.utility.RandomString
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.javarosa.core.model.Constants
import org.javarosa.core.model.data.StringData
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.odk.collect.android.formentry.questions.QuestionDetails
import org.odk.collect.android.support.MockFormEntryPromptBuilder
import org.odk.collect.android.support.WidgetTestActivity
import org.odk.collect.android.widgets.MediaWidgetAnswerViewModel
import org.odk.collect.android.widgets.QuestionWidget
import org.odk.collect.android.widgets.base.BinaryWidgetTest
import org.odk.collect.android.widgets.support.FakeQuestionMediaManager
import org.odk.collect.android.widgets.support.FakeWaitingForDataRegistry
import org.odk.collect.androidtest.onNodeWithClickLabel
import org.odk.collect.shared.TempFiles
import org.odk.collect.strings.R.string
import org.robolectric.Shadows.shadowOf
import java.io.File

class ImageWidgetTest : BinaryWidgetTest<ImageWidget, StringData>() {
    @get:Rule
    val composeRule = createAndroidComposeRule<WidgetTestActivity>()
    private val questionMediaManager = FakeQuestionMediaManager()
    private val mediaWidgetAnswerViewModel = MediaWidgetAnswerViewModel(mock(), questionMediaManager, mock(), mock(), mock())
    private val dependencies = QuestionWidget.Dependencies(
        null,
        mediaWidgetAnswerViewModel
    )

    @Before
    fun setup() {
        SingletonImageLoader.setUnsafe { context ->
            ImageLoader.Builder(context)
                .imageDecoderEnabled(false)
                .build()
        }
    }

    @After
    fun teardown() {
        SingletonImageLoader.reset()
    }

    override fun createWidget(): ImageWidget {
        whenever(formEntryPrompt.controlType).thenReturn(Constants.CONTROL_IMAGE_CHOOSE)

        return ImageWidget(
            composeRule.activity,
            QuestionDetails(formEntryPrompt, readOnlyOverride),
            questionMediaManager,
            FakeWaitingForDataRegistry(),
            TempFiles.getPathInTempDir(),
            dependencies
        ).also {
            widgetInComposeActivity(composeRule, it)
            activity = composeRule.activity
        }
    }

    override fun getNextAnswer(): StringData {
        return StringData(RandomString.make())
    }

    override fun createBinaryData(answerData: StringData): Any {
        return TempFiles.createTempFileWithName(answerData.displayText)
    }

    @Test
    fun `setting a new answer removes the old file and keeps the new one`() {
        super.settingANewAnswerShouldRemoveTheOldAnswer()

        val promptIndex = formEntryPrompt.index.toString()
        assertThat(questionMediaManager.originalFiles[promptIndex], equalTo(formEntryPrompt.answerText))
        assertThat(questionMediaManager.recentFiles[promptIndex], notNullValue())
    }

    @Test
    fun `clearing the answer removes the existing answer and its file`() {
        super.getAnswerShouldReturnExistingAnswerIfPromptHasExistingAnswer()
        spyWidget!!.cleanUpAnswer()

        assertThat(spyWidget!!.answer, equalTo(null))
        val promptIndex = formEntryPrompt.index.toString()
        assertThat(questionMediaManager.originalFiles[promptIndex], equalTo(formEntryPrompt.answerText))
        assertThat(questionMediaManager.recentFiles[promptIndex], equalTo(null))
    }

    @Test
    fun `buttons should launch correct intents when there is no custom package`() {
        stubAllRuntimePermissionsGranted(true)

        composeRule.onNodeWithClickLabel(activity.getString(string.capture_image)).performClick()
        var intent = shadowOf(activity).nextStartedActivity
        assertActionEquals(MediaStore.ACTION_IMAGE_CAPTURE, intent)
        assertThat(intent!!.getPackage(), equalTo(null))

        composeRule.onNodeWithClickLabel(activity.getString(string.choose_image)).performClick()
        intent = shadowOf(activity).nextStartedActivity
        assertActionEquals(Intent.ACTION_GET_CONTENT, intent)
        assertTypeEquals("image/*", intent)
    }

    @Test
    fun `buttons should launch correct intents when custom package is set`() {
        formEntryPrompt = MockFormEntryPromptBuilder(formEntryPrompt)
            .withAdditionalAttribute("intent", "com.customcameraapp")
            .build()

        stubAllRuntimePermissionsGranted(true)

        composeRule.onNodeWithClickLabel(activity.getString(string.capture_image)).performClick()
        var intent = shadowOf(activity).nextStartedActivity
        assertActionEquals(MediaStore.ACTION_IMAGE_CAPTURE, intent)
        assertThat(intent!!.getPackage(), equalTo("com.customcameraapp"))

        composeRule.onNodeWithClickLabel(activity.getString(string.choose_image)).performClick()
        intent = shadowOf(activity).nextStartedActivity
        assertActionEquals(Intent.ACTION_GET_CONTENT, intent)
        assertTypeEquals("image/*", intent)
    }

    @Test
    fun `capture button should not launch any intent when permissions denied`() {
        stubAllRuntimePermissionsGranted(false)

        composeRule.onNodeWithClickLabel(activity.getString(string.capture_image)).performClick()
        assertThat(shadowOf(activity).nextStartedActivity, equalTo(null))
    }

    @Test
    override fun usingReadOnlyOptionShouldMakeAllClickableElementsDisabled() {
        formEntryPrompt = MockFormEntryPromptBuilder(formEntryPrompt)
            .withReadOnly(true)
            .build()
        createWidget()

        composeRule.onNodeWithClickLabel(activity.getString(string.capture_image)).assertDoesNotExist()
        composeRule.onNodeWithClickLabel(activity.getString(string.choose_image)).assertDoesNotExist()
    }

    @Test
    fun `when read-only override option is used should all clickable elements be disabled`() {
        readOnlyOverride = true
        formEntryPrompt = MockFormEntryPromptBuilder(formEntryPrompt)
            .withReadOnly(false)
            .build()
        createWidget()

        composeRule.onNodeWithClickLabel(activity.getString(string.capture_image)).assertDoesNotExist()
        composeRule.onNodeWithClickLabel(activity.getString(string.choose_image)).assertDoesNotExist()
    }

    @Test
    fun `when there is no answer hide image view`() {
        createWidget()
        composeRule.onNodeWithClickLabel(activity.getString(string.open_file)).assertDoesNotExist()
    }

    @Test
    fun `when prompt has current answer shows image view`() {
        val file = questionMediaManager.addAnswerFile(File.createTempFile("current", ".png"))

        formEntryPrompt = MockFormEntryPromptBuilder(formEntryPrompt)
            .withAnswerDisplayText(file.name)
            .build()

        createWidget()
        composeRule.onNodeWithClickLabel(activity.getString(string.open_file)).assertExists()
        composeRule.onNodeWithText(activity.getString(string.selected_invalid_image)).assertDoesNotExist()
    }

    @Test
    fun `long-pressing the button and the answer shows the context menu`() {
        SingletonImageLoader.setUnsafe { context ->
            ImageLoader.Builder(context)
                .components {
                    add { chain -> SuccessResult(createBitmap(10, 10).asImage(), chain.request) }
                }
                .build()
        }
        val file = questionMediaManager.addAnswerFile(File.createTempFile("current", ".png"))

        formEntryPrompt = MockFormEntryPromptBuilder(formEntryPrompt)
            .withAnswerDisplayText(file.name)
            .build()

        val widget = createWidget()

        composeRule.onNodeWithClickLabel(activity.getString(string.capture_image)).performTouchInput { longClick() }
        composeRule.onNodeWithClickLabel(activity.getString(string.open_file)).performTouchInput { longClick() }

        assertThat(viewsWithShownContextMenu, equalTo(listOf<View>(widget, widget)))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `when the answer image cannot be loaded shows error message`() {
        SingletonImageLoader.setUnsafe { context ->
            ImageLoader.Builder(context)
                .components {
                    add { chain -> ErrorResult(null, chain.request, Throwable()) }
                }
                .build()
        }

        val file = questionMediaManager.addAnswerFile(File.createTempFile("current", ".png"))
        formEntryPrompt = MockFormEntryPromptBuilder(formEntryPrompt)
            .withAnswerDisplayText(file.name)
            .build()

        createWidget()
        composeRule.waitUntilAtLeastOneExists(hasText(activity.getString(string.selected_invalid_image)))
    }

    @Test
    fun `when the answer is a reference shows neither the image nor an error message`() {
        formEntryPrompt = MockFormEntryPromptBuilder(formEntryPrompt)
            .withAnswerDisplayText("jr://images/default.png")
            .build()

        createWidget()
        composeRule.onNodeWithClickLabel(activity.getString(string.open_file)).assertDoesNotExist()
        composeRule.onNodeWithText(activity.getString(string.selected_invalid_image)).assertDoesNotExist()
    }
}
