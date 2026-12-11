package com.airia.drone.ui.view;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;

import androidx.annotation.Nullable;

import com.airia.drone.R;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;

public class LineAndTowerCheckDarkView extends LinearLayout {
    EditText edittext_line_name, edittext_tower_no;
    private PeiWangLineAndTowerPatch currentPatch;
    private Switch switch_tower_belong_line;

    public LineAndTowerCheckDarkView(Context context, @Nullable PeiWangLineAndTowerPatch patch, ViewGroup parent) {
        super(context);
        View view = LayoutInflater.from(context).inflate(R.layout.view_line_tower_check_dark, null);
        parent.addView(view);
        currentPatch = patch;
        edittext_line_name = view.findViewById(R.id.edittext_line_name);
        edittext_tower_no = view.findViewById(R.id.edittext_tower_no);
        switch_tower_belong_line = view.findViewById(R.id.switch_tower_belong_line);

        if (patch != null) {
            edittext_line_name.setText(patch.lineName);
            edittext_tower_no.setText(patch.towerName);
            switch_tower_belong_line.setChecked(patch.enable);
        } else {
            edittext_line_name.setText("10kV");
            edittext_tower_no.setText("#001");
        }
    }

    public PeiWangLineAndTowerPatch getPeiWangLineAndTowerPack() {
        if (edittext_tower_no == null || TextUtils.isEmpty(edittext_tower_no.getText())) {
            return null;
        }
        currentPatch.towerName = edittext_tower_no.getText().toString().trim();
        currentPatch.enable = switch_tower_belong_line.isChecked();
        return currentPatch;
    }
}
