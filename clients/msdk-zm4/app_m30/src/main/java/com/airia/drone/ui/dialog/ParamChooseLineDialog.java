package com.airia.drone.ui.dialog;

import android.content.Context;
import android.view.View;

import com.airia.drone.R;
import com.airia.drone.ui.view.ChooseLineListView;
import com.fczw.aipatrol.autopilot.LineParamData;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.ArrayList;
import java.util.List;

public class ParamChooseLineDialog extends CustomDialog {
    private ChooseLineListView mDialogParamChooseLineLv;
    private View mDialogParamChooseLineActionCancel;
    private View mDialogParamChooseLineActionConfirm;
    private ChooseLineCallback mCallback;

    public ParamChooseLineDialog(Context context, int width, int height) {
        super(context, width, height, R.layout.dialog_param_choose_line, R.style.myDialogTheme);
        setCancelable(false);
        mDialogParamChooseLineLv = findViewById(R.id.dialog_param_choose_line_lv);
        mDialogParamChooseLineActionCancel = findViewById(R.id.dialog_param_choose_line_action_cancel);
        mDialogParamChooseLineActionConfirm = findViewById(R.id.dialog_param_choose_line_action_confirm);

        mDialogParamChooseLineActionCancel.setOnClickListener(v -> {
            if (mCallback != null) {
                mCallback.onCanceled();
            }
            dismiss();
        });
        mDialogParamChooseLineActionConfirm.setOnClickListener(v -> {
            List<LineParamData.LineTowerData> selectedData = mDialogParamChooseLineLv.getSelectedData();
            if (selectedData.size() > 0) {
                if (!judge(selectedData,false)) {
                    ToastUtils.setResultToToast("请确保选择的杆塔连续");
                    return;
                }
                if (mCallback != null) {
                    mCallback.onLineChosen(selectedData);
                }
                dismiss();
            } else {
                ToastUtils.setResultToToast("至少选择一个杆塔航迹");
            }
        });
    }

    public void setData(List<LineParamData.LineTowerData> dataList) {
        mDialogParamChooseLineLv.setData(dataList);
    }

    public void setChooseLineCallback(ChooseLineCallback callback) {
        mCallback = callback;
    }

    public interface ChooseLineCallback {
        void onLineChosen(List<LineParamData.LineTowerData> dataList);

        void onCanceled();
    }

    private boolean judge(List<LineParamData.LineTowerData> list, boolean needSort) {
        boolean flag = false;
        if (list.size() == 1) {
            flag = true;
        } else {
            if (needSort) {
                list.sort((lineTowerData, t1) -> {
                    if (lineTowerData.getIndex() == t1.getIndex()) {
                        return 0;
                    } else {
                        return (lineTowerData.getIndex() > t1.getIndex()) ? 1 : -1;
                    }
                });

                int divider = Math.abs((list.get(list.size() - 1)).getIndex() - (list.get(0)).getIndex());
                int count = list.size() - 2;
                flag = (divider - 1) == count;
            } else {
                List<LineParamData.LineTowerData> tempList = new ArrayList<>(list);

                tempList.sort((lineTowerData, t1) -> {
                    if (lineTowerData.getIndex() == t1.getIndex()) {
                        return 0;
                    } else {
                        return (lineTowerData.getIndex() > t1.getIndex()) ? 1 : -1;
                    }
                });

                int divider = Math.abs((tempList.get(tempList.size() - 1)).getIndex() - (tempList.get(0)).getIndex());
                int count = tempList.size() - 2;
                flag = (divider - 1) == count;
            }
        }
        return flag;
    }
}
