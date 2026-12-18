package org.odk.collect.geo.geopoint

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.odk.collect.maps.MapPoint

class GeoPointViewModel(private val inputPoint: MapPoint?) : ViewModel() {

    private val _isInputPoint = MutableStateFlow(inputPoint != null)
    val isInputPoint = _isInputPoint.asStateFlow()

    private val _geoPoint = MutableStateFlow(inputPoint)
    val geoPoint = _geoPoint.asStateFlow()

    private var isPlacedAutomatically = false

    fun place(point: MapPoint, automatically: Boolean = false) {
        _geoPoint.value = point
        isPlacedAutomatically = automatically
    }

    fun hasGeoPoint(): Boolean {
        return _geoPoint.value != null
    }

    fun clear() {
        _geoPoint.value = null
        _isInputPoint.value = false
    }

    fun hasBeenModified(): Boolean {
        return !isPlacedAutomatically && _geoPoint.value != inputPoint
    }
}
