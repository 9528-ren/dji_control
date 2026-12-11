package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.airia.drone.R;

public class SpinnerAdapter extends ArrayAdapter<String> {
    private final Context mContext;
    private final Spinner mSpinner;
    private final String[] mList;

    public SpinnerAdapter(@NonNull Context context, int resource, @NonNull String[] objects, Spinner spinner) {
        super(context, resource, objects);
        mContext = context;
        mSpinner = spinner;
        mList = objects;
    }


    @Override
    public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        View view = View.inflate(mContext, R.layout.spinner_item_layout, null);
        TextView label = view.findViewById(R.id.spinner_item_label);
        label.setText(mList[position]);
        if (mSpinner.getSelectedItemPosition() == position) {
            label.setBackgroundColor(mContext.getResources().getColor(R.color.color_D8EBFF));
        } else {
            label.setBackgroundColor(mContext.getResources().getColor(R.color.white));
        }
        return view;
    }
}
