package org.odk.collect.geo.geopoly

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.odk.collect.androidshared.data.Consumable
import org.odk.collect.androidshared.livedata.LiveDataExt.combine
import org.odk.collect.androidshared.livedata.LiveDataExt.withLast
import org.odk.collect.androidshared.ui.DisplayString
import org.odk.collect.async.Cancellable
import org.odk.collect.async.Scheduler
import org.odk.collect.location.tracker.LocationTracker
import org.odk.collect.maps.MapPoint
import org.odk.collect.settings.keys.MetaKeys
import org.odk.collect.shared.settings.Settings

class GeoPolyViewModel(
    points: List<MapPoint>,
    retainMockAccuracy: Boolean,
    private val locationTracker: LocationTracker,
    private val scheduler: Scheduler,
    private val metaSettings: Settings,
    val invalidMessage: LiveData<DisplayString?>
) : ViewModel() {

    enum class RecordingMode {
        PLACEMENT, MANUAL, AUTOMATIC
    }

    var recordingMode: RecordingMode = metaSettings.getString(MetaKeys.LAST_USED_GEOPOLY_RECORDING_MODE)
        ?.let { saved -> RecordingMode.entries.find { it.name == saved } }
        ?: RecordingMode.PLACEMENT
        private set

    var interval: Int = getLastUsedOption(
        MetaKeys.LAST_USED_GEOPOLY_INTERVAL, INTERVAL_OPTIONS, DEFAULT_INTERVAL
    )
        private set

    var accuracyThreshold: Int = getLastUsedOption(
        MetaKeys.LAST_USED_GEOPOLY_ACCURACY_THRESHOLD, ACCURACY_THRESHOLD_OPTIONS, DEFAULT_ACCURACY_THRESHOLD
    )
        private set

    private val _inputActive = MutableStateFlow(false)
    var inputActive: StateFlow<Boolean> = _inputActive
        private set

    private val originalPoints = points
    private val _points = MutableStateFlow(points)
    val points: StateFlow<List<MapPoint>> = _points

    val fixedAlerts = invalidMessage.withLast().map {
        if (it.second == null && it.first != null) {
            Consumable(Unit)
        } else {
            null
        }
    }

    val geoPoly = _points.asLiveData()
        .combine(invalidMessage)
        .map {
            GeoPoly(it.first ?: emptyList(), it.second == null)
        }

    val currentLocation = locationTracker.getLocation()

    private var recording: Cancellable? = null

    init {
        locationTracker.start(retainMockAccuracy)
    }

    fun add(point: MapPoint) {
        val points = _points.value
        if (points.isEmpty() || point != points.last()) {
            _points.value = points + point
        }
    }

    fun removeLast() {
        _points.value = _points.value.dropLast(1)
    }

    fun update(points: List<MapPoint>) {
        _points.value = points
    }

    fun startRecording() {
        recording = scheduler.repeat({ recordPoint(accuracyThreshold) }, interval.toLong() * 1000)
    }

    fun recordPoint(accuracyThreshold: Int = 0) {
        locationTracker.getLocation().value?.let {
            if (accuracyThreshold == 0 || it.accuracy <= accuracyThreshold) {
                add(
                    MapPoint(
                        it.latitude,
                        it.longitude,
                        it.altitude,
                        it.accuracy.toDouble()
                    )
                )
            }
        }
    }

    fun stopRecording() {
        disableInput()
        recording?.cancel()
    }

    fun setRecordingMode(mode: RecordingMode) {
        recordingMode = mode
        metaSettings.save(MetaKeys.LAST_USED_GEOPOLY_RECORDING_MODE, mode.name)
    }

    fun setInterval(interval: Int) {
        this.interval = interval
        metaSettings.save(MetaKeys.LAST_USED_GEOPOLY_INTERVAL, interval)
    }

    fun setAccuracyThreshold(accuracyThreshold: Int) {
        this.accuracyThreshold = accuracyThreshold
        metaSettings.save(MetaKeys.LAST_USED_GEOPOLY_ACCURACY_THRESHOLD, accuracyThreshold)
    }

    fun enableInput() {
        _inputActive.value = true
    }

    fun disableInput() {
        _inputActive.value = false
    }

    public override fun onCleared() {
        stopRecording()
        locationTracker.stop()
    }

    fun hasBeenModified(): Boolean {
        return points.value != originalPoints
    }

    private fun getLastUsedOption(key: String, options: IntArray, default: Int): Int {
        if (!metaSettings.contains(key)) {
            return default
        }

        val saved = metaSettings.getInt(key)
        return if (options.contains(saved)) saved else default
    }

    data class GeoPoly(val points: List<MapPoint>, val isValid: Boolean)

    companion object {
        @JvmField
        val INTERVAL_OPTIONS = intArrayOf(
            1, 5, 10, 20, 30, 60, 300, 600, 1200, 1800
        )
        private const val DEFAULT_INTERVAL = 20

        @JvmField
        val ACCURACY_THRESHOLD_OPTIONS = intArrayOf(
            0, 3, 5, 10, 15, 20
        )
        private const val DEFAULT_ACCURACY_THRESHOLD = 10
    }
}
