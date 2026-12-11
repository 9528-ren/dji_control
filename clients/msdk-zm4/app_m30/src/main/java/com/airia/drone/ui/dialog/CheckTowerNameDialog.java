package com.airia.drone.ui.dialog;

import android.content.Context;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import com.airia.drone.R;
import com.airia.drone.application.App;
import com.fczw.aipatrol.autopilot.peiwang.PeiwangTaskManager;
import com.fczw.aipatrol.data.LineTowerTaskData;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;

import java.util.List;

public class CheckTowerNameDialog extends CustomDialog {

    private EditText et_line_name, et_crt_no, et_next_no;
    private TextView negativeBtn, positiveBtn;

    public CheckTowerNameDialog(Context context, LineTowerTaskData lineTowerTaskData, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, CustomDialog.ratioOfWidth(0.65F), CustomDialog.ratioOfHeight(0.6F), R.layout.dialog_tower_name_check, R.style.myDialogTheme);
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        et_line_name = findViewById(R.id.et_line_name);
        et_crt_no = findViewById(R.id.et_crt_no);
        et_next_no = findViewById(R.id.et_next_no);
        et_line_name.setText(lineTowerTaskData.getLineName());
        String channelTowerName = lineTowerTaskData.getTmpNavTpd().getChannelTowerName();
        String[] towerNameArray = channelTowerName.split("_");
        if (towerNameArray.length > 0) {
            et_crt_no.setText(towerNameArray[0]);
            if (towerNameArray.length > 1) {
                et_next_no.setText(towerNameArray[1]);
            } else {
                String towerNameCrt = LineTowerTaskData.addSharpIfNotExist(towerNameArray[0]);
                int step = lineTowerTaskData.isTowerNoOrderIncreasing() ? 1 : -1;
                long crtTowerNo = LineTowerTaskData.getCurrentTowerStepNumber(towerNameCrt) == -99 ? -99 : LineTowerTaskData.getCurrentTowerStepNumber(towerNameCrt) + step;
                String towerNameNext = LineTowerTaskData.getTpdTowerName(towerNameCrt, crtTowerNo);
                et_next_no.setText(towerNameNext);
            }
        }
        positiveBtn = findViewById(R.id.tv_positive);
        positiveBtn.setOnClickListener(v -> {
            //更新当前塔信息
            String towerNameCrt = et_crt_no.getText().toString().trim();
            String towerNameNext = et_next_no.getText().toString().trim();
            if (!towerNameNext.startsWith("#")) {
                towerNameNext = "#" + towerNameNext;
            }
            String towerNameNew = String.format("%s_%s", towerNameCrt, towerNameNext);
            if (!lineTowerTaskData.isOnLineTask()) {
                List<PeiWangLineAndTowerPatch> list = PeiwangTaskManager.getSaveLinePatch();
                if (!list.isEmpty()) {
                    list.get(0).towerName = towerNameCrt;
                    PeiwangTaskManager.saveLinePatch(list);
                }
            }
            String lineName = et_line_name.getText().toString().trim();
            lineTowerTaskData.setLineName(lineName);
            lineTowerTaskData.getTmpNavTpd().setLineName(lineName);
            lineTowerTaskData.getTmpNavTpd().setTowerName(towerNameCrt);
            lineTowerTaskData.getTmpNavTpd().setNextTowerName(towerNameNext);
            lineTowerTaskData.getTmpNavTpd().setName(lineTowerTaskData.getLineName() + App.APPEND_STR + lineTowerTaskData.getTmpNavTpd().getTowerName());
            clickCallback.onPositiveClick();
            dismiss();
        });

        negativeBtn = findViewById(R.id.tv_negative);
        negativeBtn.setOnClickListener(v -> dismiss());

    }
}
