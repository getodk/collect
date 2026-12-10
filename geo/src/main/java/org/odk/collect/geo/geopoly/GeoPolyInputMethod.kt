package org.odk.collect.geo.geopoly

enum class RecordingMode {
    PLACEMENT, MANUAL, AUTOMATIC;

    companion object {
        fun fromString(value: String?): RecordingMode {
            return entries.find { it.name == value } ?: PLACEMENT
        }
    }
}

enum class Interval(val seconds: Int) {
    ONE_SECOND(1),
    FIVE_SECONDS(5),
    TEN_SECONDS(10),
    TWENTY_SECONDS(20),
    THIRTY_SECONDS(30),
    ONE_MINUTE(60),
    FIVE_MINUTES(300),
    TEN_MINUTES(600),
    TWENTY_MINUTES(1200),
    THIRTY_MINUTES(1800);

    companion object {
        fun fromString(value: String?): Interval {
            return entries.find { it.name == value } ?: TWENTY_SECONDS
        }
    }
}

enum class AccuracyThreshold(val meters: Int?) {
    NONE(null),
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
