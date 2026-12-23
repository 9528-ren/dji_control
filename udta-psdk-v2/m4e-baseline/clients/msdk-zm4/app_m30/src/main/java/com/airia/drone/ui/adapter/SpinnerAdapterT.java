package com.airia.drone.ui.adapter;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.airia.drone.R;

import java.util.List;

public abstract class SpinnerAdapterT<T> extends ArrayAdapter<T> {
    private final Context mContext;
    private final Spinner mSpinner;
    private final List<T> mList;

    public SpinnerAdapterT(@NonNull Context context, int resource, @NonNull List<T> objects, Spinner spinner) {
        super(context, resource, objects);
        mContext = context;
        mSpinner = spinner;
        mList = objects;
    }

    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        View view = View.inflate(mContext, android.R.layout.simple_list_item_1, null);
        TextView label = view.findViewById(android.R.id.text1);
        label.setTextColor(Color.WHITE);
        label.setText(parse(mList.get(position)));
        return view;
    }

    @Override
    public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        View view = View.inflate(mContext, R.layout.spinner_item_layout, null);
        TextView label = view.findViewById(R.id.spinner_item_label);
        label.setText(parse(mList.get(position)));
        if (mSpinner.getSelectedItemPosition() == position) {
            label.setBackgroundColor(mContext.getResources().getColor(R.color.color_D8EBFF));
        } else {
            label.setBackgroundColor(mContext.getResources().getColor(R.color.white));
        }
        return view;
    }

    public abstract String parse(T item);
}
