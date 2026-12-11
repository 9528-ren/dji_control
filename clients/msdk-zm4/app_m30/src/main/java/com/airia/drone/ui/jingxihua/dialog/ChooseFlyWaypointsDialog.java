package com.airia.drone.ui.jingxihua.dialog;

import android.content.Context;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.flightpath.data.ChooseTowerPointDataBean;
import com.airia.drone.ui.jingxihua.view.ChooseFlyWaypointsView;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.ArrayList;
import java.util.List;

public class ChooseFlyWaypointsDialog extends CustomDialog implements ChooseFlyWaypointsView.ChooseLineAdapter.OnItemClickListener {
    private final ChooseFlyWaypointsView mDialogChooseLineLv;
    private final TextView mDialogChooseLineActionConfirm;
    private ChooseLineCallback mCallback;
    private CheckBox cb_select_all;
    private final String TAG = "Patrol@ChooseFlyWaypointsDialog";

    public ChooseFlyWaypointsDialog(Context context, int width, int height) {
        super(context, width, height, R.layout.dialog_choose_fly_waypoints, R.style.myDialogTheme);
        setCancelable(false);
        mDialogChooseLineLv = findViewById(R.id.dialog_choose_line_lv);
        mDialogChooseLineLv.setOnItemClickListener(this);
        cb_select_all = findViewById(R.id.cb_select_all);
        cb_select_all.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                mDialogChooseLineLv.setChooseArrayAll(isChecked);
            }
        });
        TextView mDialogChooseLineActionCancel = findViewById(R.id.dialog_choose_line_action_cancel);
        mDialogChooseLineActionCancel.setOnClickListener(v -> {
            if (mCallback != null) {
                mCallback.onCanceled();
            }
            dismiss();
        });

        TextView mDialogChooseLineActionMap = findViewById(R.id.dialog_choose_line_action_map);
        mDialogChooseLineActionMap.setOnClickListener(v -> {
            if (mCallback != null) {
                mCallback.onMapSelect();
            }
            dismiss();
        });
        mDialogChooseLineActionConfirm = findViewById(R.id.dialog_choose_line_action_confirm);
        mDialogChooseLineActionConfirm.setText(String.format(getContext().getString(R.string.dialog_ok), mDialogChooseLineLv.getSelectedData().size()));
        mDialogChooseLineActionConfirm.setOnClickListener(v -> {
            List<TowerPointData> selectedData = mDialogChooseLineLv.getSelectedData();
            if (!selectedData.isEmpty()) {
                if (mCallback != null) {
                    mCallback.onLineChosen(selectedData);
                }
                dismiss();
            } else {
                ToastUtils.setResultToToast("至少选择一个杆塔航迹");
            }
        });
    }

    public void setData(List<TowerPointData> dataList) {
        List<ChooseTowerPointDataBean> chooseTowerPointDataBeans = new ArrayList<>();
        for (int i = 0; i < dataList.size(); i++) {
            ChooseTowerPointDataBean chooseTowerPointDataBean = new ChooseTowerPointDataBean();
            chooseTowerPointDataBean.towerPointData = dataList.get(i);
            chooseTowerPointDataBeans.add(chooseTowerPointDataBean);
        }
        mDialogChooseLineLv.setData(chooseTowerPointDataBeans);
    }

    public void setChooseLineCallback(ChooseLineCallback callback) {
        mCallback = callback;
    }

    @Override
    public void onItemClick(View view, int position) {
        mDialogChooseLineActionConfirm.setText(String.format(getContext().getString(R.string.dialog_ok), mDialogChooseLineLv.getSelectedData().size()));
    }

    public interface ChooseLineCallback {
        void onLineChosen(List<TowerPointData> dataList);

        void onMapSelect();

        void onCanceled();
    }
}
