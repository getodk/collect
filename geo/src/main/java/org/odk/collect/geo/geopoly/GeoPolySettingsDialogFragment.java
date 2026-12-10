package org.odk.collect.geo.geopoly;

import android.app.Dialog;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.RadioGroup;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.odk.collect.geo.R;

public class GeoPolySettingsDialogFragment extends DialogFragment {

    private View autoOptions;
    private RadioGroup radioGroup;
    private final SettingsDialogCallback callback;

    private int checkedRadioButtonId = -1;
    private int intervalIndex = -1;
    private int accuracyThresholdIndex = -1;

    public GeoPolySettingsDialogFragment(SettingsDialogCallback callback) {
        this.callback = callback;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        super.onCreateDialog(savedInstanceState);

        View settingsView = getActivity().getLayoutInflater().inflate(R.layout.geopoly_dialog, null);
        radioGroup = settingsView.findViewById(R.id.radio_group);
        radioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            checkedRadioButtonId = checkedId;
            autoOptions.setVisibility(checkedId == R.id.automatic_mode ? View.VISIBLE : View.GONE);
        });

        autoOptions = settingsView.findViewById(R.id.auto_options);
        Spinner autoInterval = settingsView.findViewById(R.id.auto_interval);
        autoInterval.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                intervalIndex = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });

        Interval[] intervals = Interval.values();
        String[] options = new String[intervals.length];
        for (int i = 0; i < intervals.length; i++) {
            options[i] = formatInterval(intervals[i].getSeconds());
        }
        populateSpinner(autoInterval, options);

        Spinner accuracyThreshold = settingsView.findViewById(R.id.accuracy_threshold);
        accuracyThreshold.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                accuracyThresholdIndex = position;
            }

            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });

        AccuracyThreshold[] accuracyThresholds = AccuracyThreshold.values();
        options = new String[accuracyThresholds.length];
        for (int i = 0; i < accuracyThresholds.length; i++) {
            options[i] = formatAccuracyThreshold(accuracyThresholds[i].getMeters());
        }
        populateSpinner(accuracyThreshold, options);

        if (checkedRadioButtonId == -1) {
            checkedRadioButtonId = callback.getCheckedId();
            intervalIndex = callback.getInterval().ordinal();
            accuracyThresholdIndex = callback.getAccuracyThreshold().ordinal();

            radioGroup.check(checkedRadioButtonId);
            autoInterval.setSelection(intervalIndex);
            accuracyThreshold.setSelection(accuracyThresholdIndex);
        }

        return new MaterialAlertDialogBuilder(getActivity())
                .setTitle(getString(org.odk.collect.strings.R.string.input_method))
                .setView(settingsView)
                .setPositiveButton(getString(org.odk.collect.strings.R.string.start), (dialog, id) -> {
                    callback.updateRecordingMode(radioGroup.getCheckedRadioButtonId());
                    callback.setInterval(intervals[intervalIndex]);
                    callback.setAccuracyThreshold(accuracyThresholds[accuracyThresholdIndex]);
                    callback.startInput();
                    dismiss();
                })
                .setNegativeButton(org.odk.collect.strings.R.string.cancel, (dialog, id) -> {
                    dismiss();
                })
                .create();
    }

    /** Formats a time interval as a whole number of seconds or minutes. */
    private String formatInterval(int seconds) {
        int minutes = seconds / 60;
        return minutes > 0
                ? getResources().getQuantityString(org.odk.collect.strings.R.plurals.number_of_minutes, minutes, minutes)
                : getResources().getQuantityString(org.odk.collect.strings.R.plurals.number_of_seconds, seconds, seconds);
    }

    /** Populates a Spinner with the option labels in the given array. */
    private void populateSpinner(Spinner spinner, String[] options) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                getActivity(), android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    /** Formats an entry in the accuracy threshold dropdown. */
    private String formatAccuracyThreshold(Integer meters) {
        return meters == null
                ? getString(org.odk.collect.strings.R.string.none)
                : getResources().getQuantityString(org.odk.collect.strings.R.plurals.number_of_meters, meters, meters);
    }

    public interface SettingsDialogCallback {
        void startInput();
        void updateRecordingMode(int checkedId);

        int getCheckedId();
        Interval getInterval();
        AccuracyThreshold getAccuracyThreshold();

        void setInterval(Interval interval);
        void setAccuracyThreshold(AccuracyThreshold accuracyThreshold);
    }
}
