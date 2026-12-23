package com.airia.drone.ui.directflight.dialog;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ExpandableListView;
import android.widget.ImageView;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.directflight.adapter.ExpandListViewFlightAdapter;
import com.fczw.aipatrol.data.FilePointData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SelectAllFlightPathDialog extends CustomDialog {
    private final String TAG = "Patrol@SelectAllFlightPathDialog";
    private TextView dialog_title;
    private ImageView dialog_cancel;
    private ExpandableListView mLv;
    private ExpandListViewFlightAdapter mAdapter;
    private Button btn_map_choose, btn_choose_tower;

    public SelectAllFlightPathDialog(Context context, int width, int height, onSelectFlightDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_select_all_flight, R.style.myDialogTheme, Gravity.CENTER);
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("航线选择");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        mLv = findViewById(R.id.elv_select_flight);
        mAdapter = new ExpandListViewFlightAdapter(App.getInstance().getCurrentFlightPointDatas(), context, true);
        mLv.setAdapter(mAdapter);
        btn_map_choose = findViewById(R.id.btn_map_choose);
        btn_map_choose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
                clickCallback.onMapSelectClick();
            }
        });
        btn_choose_tower = findViewById(R.id.btn_choose_tower);
        btn_choose_tower.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (getChosenTowerPointDatas().isEmpty()) {
                    Log.d(TAG, "未选择航迹，无法执行航迹任务");
                    ToastUtils.setResultToToast("请先至少选择一个至少包含两个航点的航迹");
                    return;
                }
                dismiss();
                clickCallback.onPositiveClick();
            }
        });
    }

    public List<TowerPointData> getChosenTowerPointDatas() {
        List<FilePointData> chosedFilePointDatas = mAdapter.getChosenFilePointData();
        List<TowerPointData> towerPointDataList = new ArrayList<>();
        for (FilePointData chosedFilePointData : chosedFilePointDatas) {
            if (chosedFilePointData.dataList != null) {
                towerPointDataList.addAll(chosedFilePointData.dataList);
            }
        }
        try {
            Collections.sort(towerPointDataList, TowerPointData.TowerPointDataComparator);
        } catch (Exception e) {
            e.printStackTrace();
        }
        Log.i(TAG, "getChosenTowerPointDatas :" + towerPointDataList);
        return towerPointDataList;
    }

    public interface onSelectFlightDialogButtonClickCallback {

        void onMapSelectClick();

        void onPositiveClick();

        void onNegativeClick();
    }
}
