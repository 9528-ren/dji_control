package com.airia.drone.smart_collect_point;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Spinner;
import android.widget.TextView;

import com.airia.drone.R;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.Objects;

public class SelectPartNameDialog extends Dialog {
    private TextView tv_pre, tv_next, tv_cancel, tv_sure;
    private Spinner spinner_device_name;
    private int index = 0;
    private String devicePartName = "变压器";
    private SelectResult selectResult;
    private String[] arrays = null;

    public SelectPartNameDialog(Context context, SelectResult selectResult) {
        super(context);
        this.selectResult = selectResult;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dialog_add_other_point);
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        Objects.requireNonNull(getWindow()).setBackgroundDrawableResource(android.R.color.transparent);
        arrays = getContext().getResources().getStringArray(R.array.devicepart_name_list);
        tv_pre = findViewById(R.id.tv_pre);
        tv_next = findViewById(R.id.tv_next);
        tv_cancel = findViewById(R.id.tv_cancel);
        tv_sure = findViewById(R.id.tv_sure);
        tv_pre.setSelected(true);
        tv_next.setSelected(false);

        tv_pre.setOnClickListener(view -> {
            if (tv_pre.isSelected()) {
                return;
            }
            tv_pre.setSelected(true);
            tv_next.setSelected(false);
            index = 0;
        });
        tv_next.setOnClickListener(view -> {
            if (tv_next.isSelected()) {
                return;
            }
            tv_pre.setSelected(false);
            tv_next.setSelected(true);
            index = 1;
        });

        tv_cancel.setOnClickListener(view -> {
            dismiss();
            selectResult.cancel();
        });

        tv_sure.setOnClickListener(view -> {
            if (!tv_pre.isSelected() && !tv_next.isSelected()) {
                ToastUtils.setResultToToast("请指定一个杆塔");
                return;
            }

            if (TextUtils.isEmpty(devicePartName)) {
                ToastUtils.setResultToToast("请选择设备类型");
                return;
            }
            selectResult.result(index, devicePartName);
            dismiss();

        });
        spinner_device_name = findViewById(R.id.spinner_device_name);
        spinner_device_name.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position < arrays.length) {
                    devicePartName = arrays[position];
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });

    }


    public interface SelectResult {
        void result(int position, String devicePartName);
        void cancel();
    }
}

