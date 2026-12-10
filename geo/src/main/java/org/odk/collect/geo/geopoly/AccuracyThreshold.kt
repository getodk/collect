package org.odk.collect.geo.geopoly

enum class AccuracyThreshold(val meters: Int) {
    NONE(0),
    THREE_METERS(3),
    FIVE_METERS(5),
    TEN_METERS(10),
    FIFTEEN_METERS(15),
    TWENTY_METERS(20);

    companion object {
        fun fromString(value: String?): AccuracyThreshold {
            return entries.find { it.name == value } ?: TEN_METERS
        }
    }
}
