package org.odk.collect.settings.enums

import org.odk.collect.settings.keys.ProjectKeys.KEY_FORM_UPDATE_MODE
import org.odk.collect.shared.settings.Settings

enum class FormUpdateMode(val value: String) {
    MANUAL("manual"),
    PREVIOUSLY_DOWNLOADED_ONLY("previously_downloaded"),
    MATCH_EXACTLY("match_exactly");

    companion object {
        fun fromValue(value: String?): FormUpdateMode {
            for (mode in entries) {
                if (mode.value == value) {
                    return mode
                }
            }

            throw IllegalArgumentException("Unknown FormUpdateMode value: $value")
        }

        @JvmStatic
        fun allValues(): List<String> {
            return entries.map { it.value }.toList()
        }
    }
}

fun Settings.getFormUpdateMode(): FormUpdateMode {
    return FormUpdateMode.fromValue(getString(KEY_FORM_UPDATE_MODE))
}
