package org.odk.collect.android.widgets.interfaces;

import org.javarosa.core.model.data.IAnswerData;

import javax.annotation.Nullable;

/**
 * @author James Knight
 */
public interface Widget {

    @Nullable
    IAnswerData getAnswer();

    /**
     * Cleans up anything that isn't part of the answer itself (like files) when the answer is
     * removed. The answer is removed from the form separately.
     */
    default void cleanUpAnswer() {
    }
}
