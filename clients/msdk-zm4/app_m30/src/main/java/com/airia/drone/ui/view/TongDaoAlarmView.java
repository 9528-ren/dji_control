package com.airia.drone.ui.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.bumptech.glide.Glide;
import com.fczw.aipatrol.data.TongDaoAlarmData;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

public class TongDaoAlarmView extends LinearLayout {
    private final String TAG = "Patrol@TongDaoAlarmView";
    private Context mContext;
    private TextView dialog_tongdao_alarm_title, tv_tongdao_alarm_no, tv_tongdao_alarm_msg, btn_last, btn_next;
    private ImageView iv_tongdao_alarm_photo, dialog_tongdao_alarm_cancel;

    private int currentId = 0;

    private List<TongDaoAlarmData> tongDaoAlarmDataList = new ArrayList<>();

    public TongDaoAlarmView(Context context) {
        super(context);
        initView(context);
    }

    public TongDaoAlarmView(Context context, AttributeSet attrs) {
        super(context, attrs);
        initView(context);
    }

    public TongDaoAlarmView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initView(context);
    }

    @SuppressLint("CutPasteId")
    public void initView(@NonNull Context context) {
        mContext = context;
        View view = inflate(mContext, R.layout.layout_tongdao_alarm, this);
        dialog_tongdao_alarm_title = view.findViewById(R.id.layout_info_title).findViewById(R.id.info_title);
        dialog_tongdao_alarm_cancel = view.findViewById(R.id.layout_info_title).findViewById(R.id.info_cancel);

        tv_tongdao_alarm_no = view.findViewById(R.id.tv_tongdao_alarm_no);
        tv_tongdao_alarm_msg = view.findViewById(R.id.tv_tongdao_alarm_msg);
        iv_tongdao_alarm_photo = view.findViewById(R.id.iv_photo);
        btn_last = view.findViewById(R.id.btn_last);
        btn_last.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.i(TAG, "btn_last currentId: " + currentId);
                if (currentId == 0) {
                    ToastUtils.setResultToToast("已经是第一张！");
                } else {
                    currentId--;
                    refreshInfoShow();
                }
            }
        });
        btn_next = findViewById(R.id.btn_next);
        btn_next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.i(TAG, "btn_next currentId: " + currentId + " ; size: " + tongDaoAlarmDataList.size());
                if (tongDaoAlarmDataList != null && !tongDaoAlarmDataList.isEmpty()) {
                    if (currentId == tongDaoAlarmDataList.size() - 1) {
                        ToastUtils.setResultToToast("已经是最后一张！");
                    } else {
                        currentId++;
                        refreshInfoShow();
                    }
                }
            }
        });
    }

    public void setCancelCallback(onDialogButtonClickCallback clickCallback) {
        dialog_tongdao_alarm_cancel.setOnClickListener(v -> {
            clickCallback.onNegativeClick();
        });
    }

    @SuppressLint({"SetTextI18n", "UseCompatLoadingForDrawables"})
    private void refreshInfoShow() {
        Log.i(TAG, "refreshInfoShow currentId:" + currentId);
        FileUtil.printLongText(TAG, "refreshInfoShow :" + tongDaoAlarmDataList.size() + " " + GsonUtil.getJsonString(tongDaoAlarmDataList));
        if (tongDaoAlarmDataList != null && tongDaoAlarmDataList.size() > currentId) {
            String preViewPath = tongDaoAlarmDataList.get(currentId).getPreviewPath();
            Glide.with(mContext)
                    .load(preViewPath)
                    .error(mContext.getDrawable((R.mipmap.ic_no_photo)))
                    .centerCrop()
                    .placeholder(R.color.bg_blue)
                    .into(iv_tongdao_alarm_photo);
            tv_tongdao_alarm_no.setText(Integer.toString(currentId + 1));
            tv_tongdao_alarm_msg.setText(tongDaoAlarmDataList.get(currentId).getAlarmMsg());
            dialog_tongdao_alarm_title.setText("巡检告警");
        }
    }

    public void refreshData(List<TongDaoAlarmData> dataList) {
        FileUtil.printLongText(TAG, "refreshData :" + dataList.size() + " " + GsonUtil.getJsonString(dataList));
        tongDaoAlarmDataList.clear();
        tongDaoAlarmDataList.addAll(dataList);
        FileUtil.printLongText(TAG, "refreshData :" + tongDaoAlarmDataList.size() + " " + GsonUtil.getJsonString(tongDaoAlarmDataList));
        currentId = tongDaoAlarmDataList.size() - 1;
        refreshInfoShow();
    }

    public int getDataCount() {
        int count = 0;
        if (tongDaoAlarmDataList != null && !tongDaoAlarmDataList.isEmpty()) {
            count = tongDaoAlarmDataList.size();
        }
        Log.i(TAG, "getDataCount :" + count);
        return count;
    }

    public interface onDialogButtonClickCallback {
        void onNegativeClick();
    }
}
