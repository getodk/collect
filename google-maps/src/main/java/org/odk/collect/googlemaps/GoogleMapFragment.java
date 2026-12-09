/*
 * Copyright (C) 2018 Nafundi
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

package org.odk.collect.googlemaps;

import static org.odk.collect.androidshared.ui.PrefUtils.getInt;
import static org.odk.collect.googlemaps.MapPointExt.toLatLng;
import static org.odk.collect.maps.traces.TraceDescriptionKt.getMarkersForPoints;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.RectF;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.gms.maps.CameraUpdate;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.Projection;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptor;
import com.google.android.gms.maps.model.CameraPosition;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.Polygon;
import com.google.android.gms.maps.model.PolygonOptions;
import com.google.android.gms.maps.model.Polyline;
import com.google.android.gms.maps.model.PolylineOptions;
import com.google.android.gms.maps.model.TileOverlay;
import com.google.android.gms.maps.model.TileOverlayOptions;

import org.jetbrains.annotations.NotNull;
import org.odk.collect.androidshared.ui.ToastUtils;
import org.odk.collect.googlemaps.circles.CircleFeature;
import org.odk.collect.googlemaps.scaleview.MapScaleView;
import org.odk.collect.maps.MapFragment;
import org.odk.collect.maps.MapPoint;
import org.odk.collect.maps.MapViewModel;
import org.odk.collect.maps.MapViewModelMapFragment;
import org.odk.collect.maps.Zoom;
import org.odk.collect.maps.ZoomObserver;
import org.odk.collect.maps.circles.CircleDescription;
import org.odk.collect.maps.layers.MbtilesFile;
import org.odk.collect.maps.layers.ReferenceLayerRepository;
import org.odk.collect.maps.markers.MarkerDescription;
import org.odk.collect.maps.markers.MarkerIconCreator;
import org.odk.collect.maps.markers.MarkerIconDescription;
import org.odk.collect.maps.traces.LineDescription;
import org.odk.collect.maps.traces.PolygonDescription;
import org.odk.collect.settings.SettingsProvider;
import org.odk.collect.settings.keys.ProjectKeys;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import javax.inject.Inject;

import kotlin.Pair;
import timber.log.Timber;

public class GoogleMapFragment extends MapViewModelMapFragment implements
        GoogleMap.OnMapClickListener, GoogleMap.OnMapLongClickListener,
        GoogleMap.OnMarkerClickListener,
        GoogleMap.OnPolylineClickListener, GoogleMap.OnPolygonClickListener {

    // Bundle keys understood by applyConfig().
    static final String KEY_MAP_TYPE = "MAP_TYPE";

    @Inject
    ReferenceLayerRepository referenceLayerRepository;

    @Inject
    SettingsProvider settingsProvider;

    private GoogleMap map;
    private MapScaleView scaleView;
    private ReadyListener readyListener;
    private ErrorListener errorListener;
    private PointListener clickListener;
    private PointListener longPressListener;
    private FeatureListener featureClickListener;
    private FeatureListener dragEndListener;
    private Marker draggedMarker;

    private int nextFeatureId = 1;
    private final Map<Integer, MapFeature> features = new HashMap<>();
    private int mapType;
    private File referenceLayerFile;
    private TileOverlay referenceOverlay;
    private GoogleMapsOfflineTileProvider referenceTileProvider;

    @Override
    public void init(@Nullable ReadyListener readyListener, @Nullable ErrorListener errorListener) {
        this.readyListener = readyListener;
        this.errorListener = errorListener;
    }

    @Nullable
    @Override
    @SuppressLint("MissingPermission") // Permission checks for location services handled in widgets
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.map_layout, container, false);

        scaleView = view.findViewById(R.id.scale_view);

        MapTouchLayout mapTouchLayout = view.findViewById(R.id.map_touch_layout);
        mapTouchLayout.setMarkerDragListener(new MapTouchLayout.MarkerDragListener() {
            @Override
            public boolean onTouchDown(float x, float y) {
                draggedMarker = findDraggableMarker(x, y);
                return draggedMarker != null;
            }

            @Override
            public void onDrag(float x, float y) {
                if (isDraggedMarkerOnMap()) {
                    Point touchLocation = new Point(Math.round(x), Math.round(y));
                    draggedMarker.setPosition(map.getProjection().fromScreenLocation(touchLocation));
                    onMarkerDrag(draggedMarker);
                }
            }

            @Override
            public void onDragEnd() {
                if (isDraggedMarkerOnMap()) {
                    onMarkerDragEnd(draggedMarker);
                }
                draggedMarker = null;
            }

            // The marker is removed when its feature is redrawn mid-drag (e.g. in automatic
            // recording) and then it no longer belongs to any feature
            private boolean isDraggedMarkerOnMap() {
                return draggedMarker != null && getFeatureId(draggedMarker) != -1;
            }
        });

        SupportMapFragment mapFragment = (SupportMapFragment) getChildFragmentManager().findFragmentById(R.id.map);
        mapFragment.getMapAsync((GoogleMap googleMap) -> {
            if (googleMap == null) {
                ToastUtils.showShortToast(org.odk.collect.strings.R.string.google_play_services_error_occured);
                if (errorListener != null) {
                    errorListener.onError();
                }
                return;
            }
            this.map = googleMap;
            googleMap.setMapType(mapType);
            googleMap.setOnMapClickListener(this);
            googleMap.setOnMapLongClickListener(this);
            googleMap.setOnMarkerClickListener(this);
            googleMap.setOnPolylineClickListener(this);
            googleMap.setOnPolygonClickListener(this);
            googleMap.getUiSettings().setCompassEnabled(true);
            // Don't show the blue dot on the map; we'll draw crosshairs instead.
            googleMap.setMyLocationEnabled(false);
            googleMap.setMinZoomPreference(1);
            googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(
                    toLatLng(MapFragment.Companion.getINITIAL_CENTER()), INITIAL_ZOOM));
            googleMap.setOnCameraMoveListener(() -> scaleView.update(googleMap.getCameraPosition().zoom, googleMap.getCameraPosition().target.latitude));
            CameraListener cameraListener = new CameraListener(googleMap) {
                @Override
                void onCameraMoveFinished(boolean isUser, boolean isZoom) {
                    CameraPosition cameraPosition = googleMap.getCameraPosition();
                    LatLng target = cameraPosition.target;
                    scaleView.update(cameraPosition.zoom, target.latitude);
                    if (isUser) {
                        float newZoomLevel = cameraPosition.zoom;
                        MapPoint center = new MapPoint(target.latitude, target.longitude);
                        if (isZoom) {
                            getMapViewModel().onUserZoom(center, newZoomLevel);
                        } else {
                            getMapViewModel().onUserMove(center, newZoomLevel);
                        }
                    }
                }
            };
            googleMap.setOnCameraMoveStartedListener(cameraListener);
            googleMap.setOnCameraIdleListener(cameraListener);


            loadReferenceOverlay();
            getMapViewModel().getSettings(Collections.singleton(ProjectKeys.KEY_GOOGLE_MAP_STYLE)).observe(getViewLifecycleOwner(), settings -> {
                mapType = getInt(ProjectKeys.KEY_GOOGLE_MAP_STYLE, GoogleMap.MAP_TYPE_NORMAL, settings);
                if (map != null) {
                    map.setMapType(mapType);
                }
            });

            getMapViewModel().getReferenceLayer().observe(getViewLifecycleOwner(), referenceLayer -> {
                referenceLayerFile = referenceLayer;
                if (map != null) {
                    loadReferenceOverlay();
                }
            });

            getMapViewModel().getZoom().observe(getViewLifecycleOwner(), new ZoomObserver() {
                @Override
                public void onZoomToPoint(@NonNull Zoom.Point zoom) {
                    MapPoint point = zoom.getPoint();
                    moveOrAnimateCamera(
                            CameraUpdateFactory.newLatLngZoom(toLatLng(point), (float) zoom.getLevel()), zoom.getAnimate());
                }

                @Override
                public void onZoomToBox(@NonNull Zoom.Box zoom) {
                    List<MapPoint> points = zoom.getBox();
                    int count = 0;
                    LatLngBounds.Builder builder = new LatLngBounds.Builder();
                    MapPoint lastPoint = null;
                    for (MapPoint point : points) {
                        lastPoint = point;
                        builder.include(toLatLng(point));
                        count++;
                    }
                    if (count == 1) {
                        zoomToPoint(lastPoint, zoom.getAnimate());
                    } else if (count > 1) {
                        final LatLngBounds bounds = expandBounds(builder.build(), 1 / zoom.getScaleFactor());
                        new Handler().postDelayed(() -> {
                            try {
                                moveOrAnimateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 0), zoom.getAnimate());
                            } catch (IllegalArgumentException
                                     //https://github.com/getodk/collect/issues/5379
                                     |
                                     IllegalStateException e) { // https://github.com/getodk/collect/issues/5634
                                LatLng boxCenter = bounds.getCenter();
                                zoomToPoint(new MapPoint(boxCenter.latitude, boxCenter.longitude), map.getMinZoomLevel(), false);
                            }
                        }, 100);
                    }
                }
            });

            // If the screen is rotated before the map is ready, this fragment
            // could already be detached, which makes it unsafe to use.  Only
            // call the ReadyListener if this fragment is still attached.
            if (readyListener != null && getActivity() != null) {
                readyListener.onReady(this);
            }
        });

        return view;
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        GoogleMapsDependencyComponent component = ((GoogleMapsDependencyComponentProvider) context.getApplicationContext()).getGoogleMapsDependencyComponent();
        component.inject(this);
    }

    @Override
    public void onDestroy() {
        BitmapDescriptorCache.clearCache();
        closeReferenceTileProvider();
        super.onDestroy();
    }

    @Override
    public @NonNull MapPoint getCenter() {
        if (map == null) {  // during Robolectric tests, map will be null
            return MapFragment.Companion.getINITIAL_CENTER();
        }
        LatLng target = map.getCameraPosition().target;
        return new MapPoint(target.latitude, target.longitude);
    }

    @Override
    public double getZoom() {
        if (map == null) {  // during Robolectric tests, map will be null
            return INITIAL_ZOOM;
        }
        return map.getCameraPosition().zoom;
    }

    @Override
    public List<Integer> addMarkers(List<MarkerDescription> markers) {
        List<Integer> featureIds = new ArrayList<>();
        for (MarkerDescription markerDescription : markers) {
            int featureId = nextFeatureId++;
            features.put(featureId, new MarkerFeature(getActivity(), markerDescription, map));
            featureIds.add(featureId);
        }

        return featureIds;
    }

    @Override
    public void setMarkerIcon(int featureId, MarkerIconDescription markerIconDescription) {
        MapFeature feature = features.get(featureId);
        if (feature instanceof MarkerFeature) {
            ((MarkerFeature) feature).setIcon(markerIconDescription);
        }
    }

    @Override
    public @Nullable MapPoint getMarkerPoint(int featureId) {
        MapFeature feature = features.get(featureId);
        return feature instanceof MarkerFeature ? ((MarkerFeature) feature).getPoint() : null;
    }

    @Override
    public int addPolyLine(LineDescription lineDescription) {
        int featureId = nextFeatureId++;
        addPolyLine(featureId, lineDescription);
        return featureId;
    }

    private void addPolyLine(int featureId, LineDescription lineDescription) {
        if (lineDescription.getDraggable()) {
            features.put(featureId, new DynamicPolyLineFeature(getActivity(), lineDescription, map));
        } else {
            features.put(featureId, new StaticPolyLineFeature(lineDescription, map));
        }
    }

    @Override
    public void updatePolyLine(int featureId, @NotNull LineDescription lineDescription) {
        features.get(featureId).dispose();
        addPolyLine(featureId, lineDescription);
    }

    @Override
    public int addPolygon(PolygonDescription polygonDescription) {
        int featureId = nextFeatureId++;
        addPolygon(featureId, polygonDescription);
        return featureId;
    }

    private void addPolygon(int featureId, PolygonDescription polygonDescription) {
        if (polygonDescription.getDraggable()) {
            features.put(featureId, new DynamicPolygonFeature(map, polygonDescription));
        } else {
            features.put(featureId, new StaticPolygonFeature(map, polygonDescription));
        }
    }

    @Override
    public void updatePolygon(int featureId, @NotNull PolygonDescription polygonDescription) {
        features.get(featureId).dispose();
        addPolygon(featureId, polygonDescription);
    }

    @Override
    public @NonNull List<MapPoint> getPolyPoints(int featureId) {
        MapFeature feature = features.get(featureId);
        if (feature instanceof LineFeature) {
            return ((LineFeature) feature).getPoints();
        }

        return new ArrayList<>();
    }

    @Override
    public void clearFeatures() {
        if (map != null) {  // during Robolectric tests, map will be null
            for (MapFeature feature : features.values()) {
                feature.dispose();
            }
        }
        features.clear();
        nextFeatureId = 1;
    }

    @Override
    public void clearFeatures(@NotNull List<@NotNull Integer> ids) {
        for (Integer id : ids) {
            MapFeature removedFeature = features.remove(id);
            if (removedFeature != null) {
                removedFeature.dispose();
            }
        }
    }

    @Override
    public void setClickListener(@Nullable PointListener listener) {
        clickListener = listener;
    }

    @Override
    public void setLongPressListener(@Nullable PointListener listener) {
        longPressListener = listener;
    }

    @Override
    public void setFeatureClickListener(@Nullable FeatureListener listener) {
        featureClickListener = listener;
    }

    @Override
    public void setDragEndListener(@Nullable FeatureListener listener) {
        dragEndListener = listener;
    }

    @Override
    public void onMapClick(LatLng latLng) {
        if (clickListener != null) {
            clickListener.onPoint(fromLatLng(latLng));
        }
    }

    @Override
    public void onMapLongClick(LatLng latLng) {
        if (draggedMarker != null) {
            return; // the touch started on a draggable marker, so it's a drag rather than a long press
        }

        if (longPressListener != null) {
            longPressListener.onPoint(fromLatLng(latLng));
        }
    }

    @Override
    public boolean onMarkerClick(Marker marker) {
        Pair<Integer, MarkerFeature> markerFeature = getFeature(marker);

        if (markerFeature != null) {
            if (featureClickListener != null && markerFeature.getSecond().isClickable()) {
                featureClickListener.onFeature(markerFeature.getFirst());
            } else {
                onMapClick(getTapLocation(marker));
            }
        } else {
            onMapClick(getTapLocation(marker));
        }

        return true;  // consume the event (no default zoom and popup behaviour)
    }

    private LatLng getTapLocation(Marker marker) {
        MapTouchLayout mapTouchLayout = requireView().findViewById(R.id.map_touch_layout);
        Point tap = mapTouchLayout.consumeLastTap();
        if (tap != null) {
            return map.getProjection().fromScreenLocation(tap);
        } else {
            return marker.getPosition();
        }
    }

    @Override
    public void onPolylineClick(Polyline polyline) {
        if (featureClickListener != null) {
            featureClickListener.onFeature(getFeatureId(polyline));
        }
    }

    @Override
    public void onPolygonClick(@NonNull Polygon polygon) {
        if (featureClickListener != null) {
            featureClickListener.onFeature(getFeatureId(polygon));
        }
    }

    private void onMarkerDrag(Marker marker) {
        // When a marker is manually dragged, the position is no longer
        // obtained from a GPS reading, so the altitude and standard deviation
        // fields are no longer meaningful; reset them to zero.
        marker.setSnippet("0;0");
        updateFeature(getFeatureId(marker));
    }

    private void onMarkerDragEnd(Marker marker) {
        int featureId = getFeatureId(marker);
        updateFeature(featureId);
        if (dragEndListener != null && featureId != -1) {
            dragEndListener.onFeature(featureId);
        }
    }

    private static @NonNull MapPoint fromLatLng(@NonNull LatLng latLng) {
        return new MapPoint(latLng.latitude, latLng.longitude);
    }

    private static @Nullable MapPoint fromLocation(@Nullable Location location) {
        if (location == null) {
            return null;
        }
        return new MapPoint(location.getLatitude(), location.getLongitude(),
                location.getAltitude(), location.getAccuracy());
    }

    private static @NonNull MapPoint fromMarker(@NonNull Marker marker) {
        LatLng position = marker.getPosition();
        String snippet = marker.getSnippet();
        String[] parts = (snippet != null ? snippet : "").split(";");
        double alt = 0;
        double sd = 0;
        try {
            if (parts.length >= 1) {
                alt = Double.parseDouble(parts[0]);
            }
            if (parts.length >= 2) {
                sd = Double.parseDouble(parts[1]);
            }
        } catch (NumberFormatException e) {
            Timber.w("Marker.getSnippet() did not contain two numbers");
        }
        return new MapPoint(position.latitude, position.longitude, alt, sd);
    }


    /**
     * Updates the map to reflect the value of referenceLayerFile.
     */
    private void loadReferenceOverlay() {
        if (referenceOverlay != null) {
            referenceOverlay.remove();
            referenceOverlay = null;
            closeReferenceTileProvider();
        }
        if (referenceLayerFile != null) {
            try {
                referenceTileProvider = new GoogleMapsOfflineTileProvider(new MbtilesFile(referenceLayerFile));
                referenceOverlay = this.map.addTileOverlay(new TileOverlayOptions().tileProvider(referenceTileProvider));
            } catch (MbtilesFile.MbtilesException ignored) {
                // ignored
            }
        }
        setLabelsVisibility(referenceOverlay == null ? "on" : "off");
    }

    private void closeReferenceTileProvider() {
        if (referenceTileProvider != null) {
            referenceTileProvider.close();
            referenceTileProvider = null;
        }
    }

    private void setLabelsVisibility(String state) {
        String style = String.format(" [ { featureType: all, elementType: labels, stylers: [ { visibility: %s } ] } ]", state);
        map.setMapStyle(new MapStyleOptions(style));
    }

    private LatLngBounds expandBounds(LatLngBounds bounds, double factor) {
        double north = bounds.northeast.latitude;
        double south = bounds.southwest.latitude;
        double latCenter = (north + south) / 2;
        double latRadius = ((north - south) / 2) * factor;
        north = Math.min(90, latCenter + latRadius);
        south = Math.max(-90, latCenter - latRadius);

        double east = bounds.northeast.longitude;
        double west = bounds.southwest.longitude;
        while (east < west) {
            east += 360;
        }
        double lonCenter = (east + west) / 2;
        double lonRadius = Math.min(180 - 1e-6, ((east - west) / 2) * factor);
        east = lonCenter + lonRadius;
        west = lonCenter - lonRadius;

        return new LatLngBounds(new LatLng(south, west), new LatLng(north, east));
    }

    private void moveOrAnimateCamera(CameraUpdate movement, boolean animate) {
        if (animate) {
            map.animateCamera(movement);
        } else {
            map.moveCamera(movement);
        }
    }

    @Nullable
    private Pair<Integer, MarkerFeature> getFeature(Marker marker) {
        for (int featureId : features.keySet()) {
            MapFeature mapFeature = features.get(featureId);
            if (mapFeature instanceof MarkerFeature && mapFeature.ownsMarker(marker)) {
                return new Pair<>(featureId, (MarkerFeature) mapFeature);
            }
        }

        return null;
    }

    /**
     * Finds the feature ID to which the given marker belongs.
     */
    private int getFeatureId(Marker marker) {
        for (int featureId : features.keySet()) {
            if (features.get(featureId).ownsMarker(marker)) {
                return featureId;
            }
        }

        return -1;
    }

    /**
     * Finds the feature to which the given polyline belongs.
     */
    private int getFeatureId(Polyline polyline) {
        for (int featureId : features.keySet()) {
            if (features.get(featureId).ownsPolyline(polyline)) {
                return featureId;
            }
        }
        return -1;  // not found
    }

    private int getFeatureId(Polygon polygon) {
        for (int featureId : features.keySet()) {
            if (features.get(featureId).ownsPolygon(polygon)) {
                return featureId;
            }
        }
        return -1;  // not found
    }

    private @Nullable Marker findDraggableMarker(float x, float y) {
        if (map == null) {
            return null;
        }

        // When markers overlap, the last match wins
        Marker draggableMarker = null;
        Projection projection = map.getProjection();
        for (MapFeature feature : features.values()) {
            for (Marker marker : feature.getMarkers()) {
                MarkerDescription markerDescription = (MarkerDescription) marker.getTag();
                if (markerDescription.isDraggable() && isOnIcon(projection, marker, markerDescription, x, y)) {
                    draggableMarker = marker;
                }
            }
        }

        return draggableMarker;
    }

    private boolean isOnIcon(Projection projection, Marker marker, MarkerDescription markerDescription, float x, float y) {
        Bitmap icon = MarkerIconCreator.getMarkerIcon(requireContext(), markerDescription.getIconDescription());
        Point location = projection.toScreenLocation(marker.getPosition());
        float left = location.x - icon.getWidth() * getIconAnchorValueX(markerDescription.getIconAnchor());
        float top = location.y - icon.getHeight() * getIconAnchorValueY(markerDescription.getIconAnchor());
        return new RectF(left, top, left + icon.getWidth(), top + icon.getHeight()).contains(x, y);
    }

    private void updateFeature(int featureId) {
        MapFeature feature = features.get(featureId);
        if (feature != null) {
            feature.update();
        }
    }

    private static Marker createMarker(Context context, MarkerDescription markerDescription, GoogleMap map) {
        if (map == null || context == null) {  // during Robolectric tests, map will be null
            return null;
        }

        // A Marker's position is a LatLng with just latitude and longitude
        // fields.  We need to store the point's altitude and standard
        // deviation values somewhere, so they go in the marker's snippet.
        Marker marker = map.addMarker(new MarkerOptions()
                .position(toLatLng(markerDescription.getPoint()))
                .snippet(markerDescription.getPoint().altitude + ";" + markerDescription.getPoint().accuracy)
                .icon(getBitmapDescriptor(context, markerDescription.getIconDescription()))
                .anchor(getIconAnchorValueX(markerDescription.getIconAnchor()), getIconAnchorValueY(markerDescription.getIconAnchor()))  // center the icon on the position
                .zIndex(getZIndex(markerDescription.getIconDescription().getBackground()))
        );

        // Not .draggable() as MapTouchLayout handles dragging, using the description in the tag
        marker.setTag(markerDescription);
        return marker;
    }

    private static int getZIndex(boolean background) {
        int index;
        if (background) {
            index = 1;
        } else {
            index = 2;
        }
        return index;
    }

    private static float getIconAnchorValueX(MapFragment.IconAnchor iconAnchor) {
        switch (iconAnchor) {
            case BOTTOM:
            default:
                return 0.5f;
        }
    }

    private static float getIconAnchorValueY(MapFragment.IconAnchor iconAnchor) {
        switch (iconAnchor) {
            case BOTTOM:
                return 1.0f;
            default:
                return 0.5f;
        }
    }

    private static BitmapDescriptor getBitmapDescriptor(Context context, MarkerIconDescription markerIconDescription) {
        return BitmapDescriptorCache.getBitmapDescriptor(context, markerIconDescription);
    }

    @Override
    public MapViewModel getMapViewModel() {
        return new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @NonNull
            @Override
            public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
                return (T) new MapViewModel(settingsProvider.getUnprotectedSettings(), settingsProvider.getMetaSettings(), referenceLayerRepository);
            }
        }).get(MapViewModel.class);
    }

    @Override
    public void updateMarker(int featureId, @NotNull MarkerDescription markerDescription) {
        features.get(featureId).dispose();
        features.put(featureId, new MarkerFeature(getActivity(), markerDescription, map));
    }

    @Override
    public int addCircle(@NotNull CircleDescription circleDescription) {
        int featureId = nextFeatureId++;
        addCircle(featureId, circleDescription);
        return featureId;
    }

    private void addCircle(int featureId, @NotNull CircleDescription circleDescription) {
        features.put(featureId, new CircleFeature(circleDescription, map));
    }

    @Override
    public void updateCircle(int featureId, @NotNull CircleDescription circleDescription) {
        features.get(featureId).dispose();
        addCircle(featureId, circleDescription);
    }

    /**
     * A MapFeature is a physical feature on a map, such as a point, a road,
     * a building, a region, etc.  It is presented to the user as one editable
     * object, though its appearance may be constructed from multiple overlays
     * (e.g. geometric elements, handles for manipulation, etc.).
     */
    public interface MapFeature {
        /**
         * Returns true if the given marker belongs to this feature.
         */
        boolean ownsMarker(Marker marker);

        /**
         * Returns true if the given polyline belongs to this feature.
         */
        boolean ownsPolyline(Polyline polyline);

        boolean ownsPolygon(Polygon polygon);

        /**
         * Updates the feature's geometry after any UI handles have moved.
         */
        void update();

        /**
         * Removes the feature from the map, leaving it no longer usable.
         */
        void dispose();

        /**
         * Returns the markers that make up this feature.
         */
        default List<Marker> getMarkers() {
            return Collections.emptyList();
        }
    }

    private static class MarkerFeature implements MapFeature {
        private final MarkerDescription markerDescription;
        private Marker marker;
        private final Context context;

        MarkerFeature(Context context, MarkerDescription markerDescription, GoogleMap map) {
            this.context = context;
            this.markerDescription = markerDescription;
            marker = createMarker(context, this.markerDescription, map);
        }

        public void setIcon(MarkerIconDescription markerIconDescription) {
            marker.setIcon(getBitmapDescriptor(context, markerIconDescription));
        }

        public boolean isClickable() {
            MarkerIconDescription iconDescription = markerDescription.getIconDescription();
            if (iconDescription instanceof MarkerIconDescription.DrawableResource) {
                return ((MarkerIconDescription.DrawableResource) iconDescription).getClickable();
            } else {
                return false;
            }
        }

        public MapPoint getPoint() {
            return fromMarker(marker);
        }

        public boolean ownsMarker(Marker givenMarker) {
            return marker.equals(givenMarker);
        }

        @Override
        public List<Marker> getMarkers() {
            return Collections.singletonList(marker);
        }

        public boolean ownsPolyline(Polyline givenPolyline) {
            return false;
        }

        @Override
        public boolean ownsPolygon(Polygon polygon) {
            return false;
        }

        public void update() {
        }

        public void dispose() {
            marker.remove();
            marker = null;
        }
    }

    private interface LineFeature extends MapFeature {
        List<MapPoint> getPoints();
    }

    /**
     * A polyline or polygon that can not be manipulated by dragging markers at its vertices.
     */
    private static class StaticPolyLineFeature implements LineFeature {

        private List<MapPoint> points;
        private Polyline polyline;

        StaticPolyLineFeature(LineDescription lineDescription, GoogleMap map) {
            if (map == null) {  // during Robolectric tests, map will be null
                return;
            }

            points = lineDescription.getPoints();
            List<LatLng> latLngs = StreamSupport.stream(points.spliterator(), false).map(mapPoint -> new LatLng(mapPoint.latitude, mapPoint.longitude)).collect(Collectors.toList());
            if (latLngs.isEmpty()) {
                clearPolyline();
            } else if (polyline == null) {
                polyline = map.addPolyline(new PolylineOptions()
                        .color(lineDescription.getStrokeColor())
                        .zIndex(getZIndex(lineDescription.getBackground()))
                        .width(lineDescription.getStrokeWidth())
                        .addAll(latLngs)
                        .clickable(lineDescription.getClickable())
                );
            } else {
                polyline.setPoints(latLngs);
            }
        }

        @Override
        public boolean ownsMarker(Marker givenMarker) {
            return false;
        }

        @Override
        public boolean ownsPolyline(Polyline givenPolyline) {
            return polyline.equals(givenPolyline);
        }

        @Override
        public boolean ownsPolygon(Polygon polygon) {
            return false;
        }

        @Override
        public void update() {
        }

        @Override
        public void dispose() {
            clearPolyline();
        }

        private void clearPolyline() {
            if (polyline != null) {
                polyline.setVisible(false);
                polyline.remove();
                polyline = null;
            }
        }

        @Override
        public List<MapPoint> getPoints() {
            return points;
        }
    }

    private class DynamicPolyLineFeature implements LineFeature {

        private final GoogleMap map;
        private final List<Marker> markers = new ArrayList<>();
        private final LineDescription lineDescription;
        private Polyline polyline;

        DynamicPolyLineFeature(Context context, LineDescription lineDescription, GoogleMap map) {
            this.lineDescription = lineDescription;
            this.map = map;

            if (map == null) {  // during Robolectric tests, map will be null
                return;
            }

            List<MarkerDescription> markerDescriptions = getMarkersForPoints(lineDescription);
            for (MarkerDescription markerDescription : markerDescriptions) {
                Marker marker = createMarker(requireContext(), markerDescription, map);
                markers.add(marker);
            }

            update();
        }

        @Override
        public boolean ownsMarker(Marker givenMarker) {
            return markers.contains(givenMarker);
        }

        @Override
        public List<Marker> getMarkers() {
            return markers;
        }

        @Override
        public boolean ownsPolyline(Polyline givenPolyline) {
            return polyline.equals(givenPolyline);
        }

        @Override
        public boolean ownsPolygon(Polygon polygon) {
            return false;
        }

        @Override
        public void update() {
            List<LatLng> latLngs = new ArrayList<>();
            for (Marker marker : markers) {
                latLngs.add(marker.getPosition());
            }
            if (markers.isEmpty()) {
                clearPolyline();
            } else if (polyline == null) {
                polyline = map.addPolyline(new PolylineOptions()
                        .color(lineDescription.getStrokeColor())
                        .zIndex(getZIndex(lineDescription.getBackground()))
                        .width(lineDescription.getStrokeWidth())
                        .addAll(latLngs)
                    .clickable(lineDescription.getClickable())
                );
            } else {
                polyline.setPoints(latLngs);
            }
        }

        @Override
        public void dispose() {
            clearPolyline();
            for (Marker marker : markers) {
                marker.remove();
            }
            markers.clear();
        }

        public List<MapPoint> getPoints() {
            List<MapPoint> points = new ArrayList<>();
            for (Marker marker : markers) {
                points.add(fromMarker(marker));
            }
            return points;
        }

        private void clearPolyline() {
            if (polyline != null) {
                polyline.remove();
                polyline = null;
            }
        }
    }

    private class DynamicPolygonFeature implements LineFeature {

        private final GoogleMap map;
        private final List<Marker> markers = new ArrayList<>();
        private final PolygonDescription polygonDescription;
        private Polygon polygon;

        DynamicPolygonFeature(GoogleMap map, PolygonDescription polygonDescription) {
            this.map = map;
            this.polygonDescription = polygonDescription;

            if (map == null) {  // during Robolectric tests, map will be null
                return;
            }

            List<MarkerDescription> markerDescriptions = getMarkersForPoints(polygonDescription);
            for (MarkerDescription markerDescription : markerDescriptions) {
                Marker marker = createMarker(requireContext(), markerDescription, map);
                markers.add(marker);
            }

            update();
        }

        @Override
        public boolean ownsMarker(Marker givenMarker) {
            return markers.contains(givenMarker);
        }

        @Override
        public List<Marker> getMarkers() {
            return markers;
        }

        @Override
        public boolean ownsPolyline(Polyline givenPolyline) {
            return false;
        }

        @Override
        public boolean ownsPolygon(Polygon polygon) {
            return this.polygon.equals(polygon);
        }

        @Override
        public void update() {
            List<LatLng> latLngs = new ArrayList<>();
            for (Marker marker : markers) {
                latLngs.add(marker.getPosition());
            }
            if (markers.isEmpty()) {
                clearPolygon();
            } else if (polygon == null) {
                polygon = map.addPolygon(new PolygonOptions()
                        .strokeColor(polygonDescription.getStrokeColor())
                        .zIndex(getZIndex(polygonDescription.getBackground()))
                        .strokeWidth(polygonDescription.getStrokeWidth())
                        .fillColor(polygonDescription.getFillColor())
                        .addAll(latLngs)
                        .clickable(polygonDescription.getClickable())
                );
            } else {
                polygon.setPoints(latLngs);
            }
        }

        @Override
        public void dispose() {
            clearPolygon();
            for (Marker marker : markers) {
                marker.remove();
            }
            markers.clear();
        }

        public List<MapPoint> getPoints() {
            List<MapPoint> points = new ArrayList<>();
            for (Marker marker : markers) {
                points.add(fromMarker(marker));
            }
            return points;
        }

        private void clearPolygon() {
            if (polygon != null) {
                polygon.setVisible(false);
                polygon.remove();
                polygon = null;
            }
        }
    }

    private static class StaticPolygonFeature implements LineFeature {
        @NonNull
        private final PolygonDescription polygonDescription;
        private Polygon polygon;

        StaticPolygonFeature(GoogleMap map, PolygonDescription polygonDescription) {
            this.polygonDescription = polygonDescription;
            polygon = map.addPolygon(new PolygonOptions()
                    .addAll(StreamSupport.stream(polygonDescription.getPoints().spliterator(), false).map(mapPoint -> new LatLng(mapPoint.latitude, mapPoint.longitude)).collect(Collectors.toList()))
                    .strokeColor(polygonDescription.getStrokeColor())
                    .strokeWidth(polygonDescription.getStrokeWidth())
                    .fillColor(polygonDescription.getFillColor())
                    .zIndex(getZIndex(polygonDescription.getBackground()))
                    .clickable(polygonDescription.getClickable())
            );
        }

        @Override
        public boolean ownsMarker(Marker marker) {
            return false;
        }

        @Override
        public boolean ownsPolyline(Polyline polyline) {
            return false;
        }

        @Override
        public boolean ownsPolygon(Polygon polygon) {
            return polygon.equals(this.polygon);
        }

        @Override
        public void update() {
        }

        @Override
        public void dispose() {
            if (polygon != null) {
                polygon.remove();
                polygon = null;
            }
        }

        @Override
        public List<MapPoint> getPoints() {
            return polygonDescription.getPoints();
        }
    }

    private abstract static class CameraListener implements GoogleMap.OnCameraMoveStartedListener, GoogleMap.OnCameraIdleListener {

        private final GoogleMap map;
        private boolean isGesture;
        private float startingZoom;

        CameraListener(GoogleMap map) {
            this.map = map;
        }

        abstract void onCameraMoveFinished(boolean isUser, boolean isZoom);

        @Override
        public void onCameraMoveStarted(int reason) {
            isGesture = reason == GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE;
            startingZoom = map.getCameraPosition().zoom;
        }

        @Override
        public void onCameraIdle() {
            onCameraMoveFinished(isGesture, map.getCameraPosition().zoom != startingZoom);
        }
    }
}
