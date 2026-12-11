package com.airia.drone.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.airia.drone.R;
import com.airia.drone.ui.view.base.DataChangedCallback;
import com.airia.drone.ui.view.base.StepAdjustTextWidget;
import com.airia.drone.ui.view.base.checkable.OnCheckChangedListener;
import com.airia.drone.ui.view.base.set.SettingCheckWidget;
import com.airia.drone.ui.view.base.checkable.CheckableLayout;
import com.airia.drone.ui.view.base.checkable.OnItemCheckedListener;
import com.airia.drone.ui.view.base.checkable.SimpleCheckableAdapter;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.List;

import dji.v5.ux.core.util.DisplayUtil;

public class ViewTutorialActivity extends AppCompatActivity {
    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, ViewTutorialActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_view_tutorial);

        // 动态设置
        CheckableLayout viewTutorialCl = findViewById(R.id.view_tutorial_cl);
        viewTutorialCl.setMultiChoice(false);
        viewTutorialCl.setDividerSize((int) DisplayUtil.dipToPx(this, 10F));
        // 均分容器宽度
        viewTutorialCl.setEqualization(true);
        String[] dataArray = {"星期一", "星期二", "星期三", "星期四", "星期五"};
        viewTutorialCl.setAdapter(new SimpleCheckableAdapter<String>(this, dataArray) {
            // 如果仅需展示对象中的某个字段，可以实现该方法，否则不需要实现
            @Override
            protected String parseT(String raw) {
                return super.parseT(raw);
            }
        });
        viewTutorialCl.setOnItemCheckedListener(new OnItemCheckedListener<String>() {
            @Override
            public void onItemChecked(int index, String item) {
                ToastUtils.setResultToToast(item);
            }
        });
        // 获取所有选中项目
        List<Integer> checkedIndexList = viewTutorialCl.getCheckedIndex();


        SettingCheckWidget viewTutorialSc = findViewById(R.id.view_tutorial_sc);
        viewTutorialSc.setOnCheckChangeListener(new OnCheckChangedListener() {
            @Override
            public boolean onCheckChanged(boolean checked) {
                // 返回false，则用户点击状态立即变化；
                // 返回true，用于异步设置，在设置成功后，再手动check
                return false;
            }
        });

        SettingCheckWidget viewTutorialSc1 = findViewById(R.id.view_tutorial_sc1);
        viewTutorialSc1.setOnCheckChangeListener(new OnCheckChangedListener() {
            @Override
            public boolean onCheckChanged(boolean checked) {
                // 模拟异步请求
                new Handler().postDelayed(() -> {
                    viewTutorialSc1.check(!viewTutorialSc1.checked());
                }, 3000);
                return true;
            }
        });

        CheckableLayout viewTutorialCl1 = findViewById(R.id.view_tutorial_cl1);
        viewTutorialCl1.check(1);


        StepAdjustTextWidget viewTutorialSat = findViewById(R.id.view_tutorial_sat);
        viewTutorialSat.setData(1.0F, "%.1f");
        viewTutorialSat.setMinLimit(-2F);
        viewTutorialSat.setMaxLimit(2F);
        viewTutorialSat.setAdjustOption(new float[]{-0.5F, -0.1F}, new float[]{0.1F, 0.5F}, new StepAdjustTextWidget.Option2DesCallback() {
            @NonNull
            @Override
            public String parse(float raw) {
                if (raw > 0) {
                    return String.format("+%.1f", raw);
                }
                return String.format("-%.1f", raw);
            }
        });
        viewTutorialSat.setDataChangedCallback(new DataChangedCallback<Float>() {
            @Override
            public void onDataChanged(Float data) {
                // 值变更回调
                ToastUtils.setResultToToast(data.toString());
            }
        });

        StepAdjustTextWidget viewTutorialSat1 = findViewById(R.id.view_tutorial_sat1);
        viewTutorialSat1.setData(20.0F, "%.0f m");
        viewTutorialSat1.setAdjustOption(new float[]{-5F, -1F}, new float[]{1F, 5F}, new StepAdjustTextWidget.Option2DesCallback() {
            @NonNull
            @Override
            public String parse(float raw) {
                if (raw > 0) {
                    return String.format("+%.0f", raw);
                }
                return String.format("-%.0f", raw);
            }
        });
    }
}
