package com.airia.drone.ui.dialog;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.core.AiriaRcButtonActionData;
import com.airia.drone.ui.adapter.RcButtonActionListAdapter;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

public class RcButtonActionSelectDialog extends CustomDialog implements View.OnClickListener {
    private final String TAG = "Patrol@RcButtonActionSelectDialog";
    private final List<AiriaRcButtonActionData.ActionData> actionDataArrayList = new ArrayList<>();
    private final RecyclerView rv_cb_settings;
    private final TextView tv_select_function;
    private final RcButtonActionListAdapter rcButtonActionListAdapter;
    private final LinearLayout ly_tab_camera;
    private final LinearLayout ly_tab_gimbal;
    private final LinearLayout ly_tab_fc;
    private final LinearLayout ly_tab_app;
    private final View divider_tab_camera;
    private final View divider_tab_gimbal;
    private final View divider_tab_fc;
    private final View divider_tab_app;
    private OnClickCallback onClickCallback;
    private final RcButtonActionListAdapter.OnActionClickListener onActionClickListener = actionData -> onClickCallback
            .onSelect(actionData);
    private int selectTab = 0;
    private int selectItem = -1;

    public RcButtonActionSelectDialog(Context context, AiriaRcButtonActionData.ActionData actionData,
                                      @NonNull OnClickCallback onClickCallback) {
        super(context, R.layout.layout_custom_button_settings, R.style.myDialogTheme);
        this.onClickCallback = onClickCallback;
        ly_tab_camera = this.findViewById(R.id.ly_tab_camera);
        ly_tab_camera.setOnClickListener(this);
        divider_tab_camera = this.findViewById(R.id.divider_tab_camera);
        ly_tab_gimbal = this.findViewById(R.id.ly_tab_gimbal);
        ly_tab_gimbal.setOnClickListener(this);
        divider_tab_gimbal = this.findViewById(R.id.divider_tab_gimbal);
        ly_tab_fc = this.findViewById(R.id.ly_tab_fc);
        ly_tab_fc.setOnClickListener(this);
        divider_tab_fc = this.findViewById(R.id.divider_tab_fc);
        ly_tab_app = this.findViewById(R.id.ly_tab_app);
        ly_tab_app.setOnClickListener(this);
        divider_tab_app = this.findViewById(R.id.divider_tab_app);
        rv_cb_settings = this.findViewById(R.id.rv_cb_settings);
        tv_select_function = this.findViewById(R.id.tv_select_function);
        rcButtonActionListAdapter = new RcButtonActionListAdapter(actionDataArrayList, context);
        rcButtonActionListAdapter.onActionClickListener = this.onActionClickListener;
        rv_cb_settings.setAdapter(rcButtonActionListAdapter);
        rv_cb_settings.setLayoutManager(new LinearLayoutManager(context));
        checkActionData(actionData);
    }

    private void checkActionData(AiriaRcButtonActionData.ActionData actionData) {
        Log.i(TAG, "checkActionData :" + actionData.getActionDescribe());
        actionDataArrayList.clear();
        actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getCameraActionDataList());
        for (int i = 0; i < actionDataArrayList.size(); i++) {
            if (actionData.getRcButtonAction().equals(actionDataArrayList.get(i).getRcButtonAction())) {
                selectTab = 1;
                selectItem = i;
                Log.i(TAG, "checkActionData getCameraActionDataList :" + selectItem);
                rcButtonActionListAdapter.refreshData(actionDataArrayList, i);
                divider_tab_camera.setVisibility(View.VISIBLE);
                divider_tab_gimbal.setVisibility(View.INVISIBLE);
                divider_tab_fc.setVisibility(View.INVISIBLE);
                divider_tab_app.setVisibility(View.INVISIBLE);
                tv_select_function.setText(actionData.getActionDescribe());
                return;
            }
        }
        actionDataArrayList.clear();
        actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getGimbalActionDataList());
        for (int i = 0; i < actionDataArrayList.size(); i++) {
            if (actionData.getRcButtonAction().equals(actionDataArrayList.get(i).getRcButtonAction())) {
                selectTab = 2;
                selectItem = i;
                Log.i(TAG, "checkActionData getGimbalActionDataList :" + selectItem);
                rcButtonActionListAdapter.refreshData(actionDataArrayList, i);
                divider_tab_camera.setVisibility(View.INVISIBLE);
                divider_tab_gimbal.setVisibility(View.VISIBLE);
                divider_tab_fc.setVisibility(View.INVISIBLE);
                divider_tab_app.setVisibility(View.INVISIBLE);
                tv_select_function.setText(actionData.getActionDescribe());
                return;
            }
        }
        actionDataArrayList.clear();
        actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getFlightControlActionDataList());
        for (int i = 0; i < actionDataArrayList.size(); i++) {
            if (actionData.getRcButtonAction().equals(actionDataArrayList.get(i).getRcButtonAction())) {
                selectTab = 3;
                selectItem = i;
                Log.i(TAG, "checkActionData getFlightControlActionDataList :" + selectItem);
                rcButtonActionListAdapter.refreshData(actionDataArrayList, i);
                divider_tab_camera.setVisibility(View.INVISIBLE);
                divider_tab_gimbal.setVisibility(View.INVISIBLE);
                divider_tab_fc.setVisibility(View.VISIBLE);
                divider_tab_app.setVisibility(View.INVISIBLE);
                tv_select_function.setText(actionData.getActionDescribe());
                return;
            }
        }
        actionDataArrayList.clear();
        actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getAppActionDataList());
        for (int i = 0; i < actionDataArrayList.size(); i++) {
            if (actionData.getRcButtonAction().equals(actionDataArrayList.get(i).getRcButtonAction())) {
                selectTab = 4;
                selectItem = i;
                Log.i(TAG, "checkActionData getAppActionDataList :" + selectItem);
                rcButtonActionListAdapter.refreshData(actionDataArrayList, i);
                divider_tab_camera.setVisibility(View.INVISIBLE);
                divider_tab_gimbal.setVisibility(View.INVISIBLE);
                divider_tab_fc.setVisibility(View.INVISIBLE);
                divider_tab_app.setVisibility(View.VISIBLE);
                tv_select_function.setText(actionData.getActionDescribe());
                return;
            }
        }
    }

    @Override
    public void onClick(View v) {
        switch (v.getId()) {
            case R.id.ly_tab_camera:
                actionDataArrayList.clear();
                actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getCameraActionDataList());
                if (selectTab == 1 || selectItem == actionDataArrayList.size() - 1) {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, selectItem);
                } else {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, -1);
                }
                divider_tab_camera.setVisibility(View.VISIBLE);
                divider_tab_gimbal.setVisibility(View.INVISIBLE);
                divider_tab_fc.setVisibility(View.INVISIBLE);
                divider_tab_app.setVisibility(View.INVISIBLE);
                break;
            case R.id.ly_tab_gimbal:
                actionDataArrayList.clear();
                actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getGimbalActionDataList());
                if (selectTab == 2 || selectItem == actionDataArrayList.size() - 1) {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, selectItem);
                } else {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, -1);
                }
                divider_tab_camera.setVisibility(View.INVISIBLE);
                divider_tab_gimbal.setVisibility(View.VISIBLE);
                divider_tab_fc.setVisibility(View.INVISIBLE);
                divider_tab_app.setVisibility(View.INVISIBLE);
                break;
            case R.id.ly_tab_fc:
                actionDataArrayList.clear();
                actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getFlightControlActionDataList());
                if (selectTab == 3 || selectItem == actionDataArrayList.size() - 1) {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, selectItem);
                } else {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, -1);
                }
                divider_tab_camera.setVisibility(View.INVISIBLE);
                divider_tab_gimbal.setVisibility(View.INVISIBLE);
                divider_tab_fc.setVisibility(View.VISIBLE);
                divider_tab_app.setVisibility(View.INVISIBLE);
                break;
            case R.id.ly_tab_app:
                actionDataArrayList.clear();
                actionDataArrayList.addAll(AiriaRcButtonActionData.getInstance().getAppActionDataList());
                if (selectTab == 4 || selectItem == actionDataArrayList.size() - 1) {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, selectItem);
                } else {
                    rcButtonActionListAdapter.refreshData(actionDataArrayList, -1);
                }
                divider_tab_camera.setVisibility(View.INVISIBLE);
                divider_tab_gimbal.setVisibility(View.INVISIBLE);
                divider_tab_fc.setVisibility(View.INVISIBLE);
                divider_tab_app.setVisibility(View.VISIBLE);
                break;
        }

    }

    public interface OnClickCallback {
        void onSelect(AiriaRcButtonActionData.ActionData actionData);
    }
}
