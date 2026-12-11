package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;

import com.airia.drone.R;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class SettingsSpinnerAdapter extends ArrayAdapter<String> {
    private final Context mContext;
    private final Spinner mSpinner;
    private final String[] mList;

    public SettingsSpinnerAdapter(@NonNull Context context, int resource, @NonNull String[] objects, Spinner spinner) {
        super(context, resource, objects);
        mContext = context;
        mSpinner = spinner;
        mList = objects;
    }


    @Override
    public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        View view = View.inflate(mContext, R.layout.settings_spinner_item_layout, null);
        TextView label = view.findViewById(R.id.spinner_item_label);
        ImageView collapse = view.findViewById(R.id.spinner_collapse);
        label.setText(mList[position]);
        if (position == 0 && mSpinner.getSelectedItemPosition() != 0) {
            collapse.setVisibility(View.VISIBLE);
        }
        if (mSpinner.getSelectedItemPosition() == position) {
            label.setTextColor(mContext.getResources().getColor(R.color.blue));
        } else {
            label.setTextColor(mContext.getResources().getColor(R.color.white));
        }
        return view;
    }
}
