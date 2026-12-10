package org.odk.collect.geo.geopoly

enum class RecordingMode {
    PLACEMENT, MANUAL, AUTOMATIC;

    companion object {
        fun fromString(value: String?): RecordingMode {
            return entries.find { it.name == value } ?: PLACEMENT
        }
    }
}
