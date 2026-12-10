package org.odk.collect.geo.geopoly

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
