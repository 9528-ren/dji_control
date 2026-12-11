package com.airia.drone.ui.jingxihua.dialog;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.application.App;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.dialog.CustomDialog;
import com.airia.drone.ui.dialog.onDialogButtonClickCallback;
import com.bigkoo.pickerview.builder.OptionsPickerBuilder;
import com.bigkoo.pickerview.listener.CustomListener;
import com.bigkoo.pickerview.listener.OnOptionsSelectChangeListener;
import com.bigkoo.pickerview.listener.OnOptionsSelectListener;
import com.bigkoo.pickerview.view.OptionsPickerView;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

public class CreateRefinedTaskDialog extends CustomDialog {
    private final String TAG = "Patrol@CreateAITaskDialog";
    private EditText et_task_name, et_line_name;
    private TextView load_line, drone_info, user_info, company_info, btn_cancel, btn_confirm;
    private Switch switch_startNow;
    private LinearLayout ly_add_line;
    private Context mContext;
    private String taskName, lineName;
    private boolean isStartNow;
    private TextView dialog_title;
    private ImageView dialog_cancel;

    public String getTaskName() {
        return taskName;
    }

    public String getLineName() {
        return lineName;
    }

    public boolean isStartNow() {
        return isStartNow;
    }

    public CreateRefinedTaskDialog(Context context, int width, int height, @NonNull onDialogButtonClickCallback clickCallback) {
        super(context, width, height, R.layout.dialog_create_refined_task, R.style.myDialogTheme, Gravity.CENTER);
        mContext = context;
        dialog_title = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_title);
        dialog_title.setText("创建采点任务");
        dialog_cancel = findViewById(R.id.dialog_ly_title).findViewById(R.id.dialog_cancel);
        dialog_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        et_task_name = findViewById(R.id.et_task_name);
        et_line_name = findViewById(R.id.et_line_name);
        drone_info = findViewById(R.id.drone_info);
        drone_info.setText(AiriaDroneStatus.getDroneStatus().model);
        user_info = findViewById(R.id.user_info);
        user_info.setText(App.getInstance().getLoginUserDetailData().name);
        company_info = findViewById(R.id.company_info);
        company_info.setText(App.getInstance().getLoginUserDetailData().company);
        ly_add_line = findViewById(R.id.ly_add_line);
        ly_add_line.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                initOptionPickerView();
            }
        });
        load_line = findViewById(R.id.load_line);
        btn_cancel = findViewById(R.id.btn_cancel);
        btn_cancel.setOnClickListener(v -> {
            dismiss();
            clickCallback.onNegativeClick();
        });
        btn_confirm = findViewById(R.id.btn_confirm);
        btn_confirm.setOnClickListener(v -> {
            boolean checkOK = confirmPeiWangSettings();
            if (!checkOK) {
                return;
            }
            dismiss();
            clickCallback.onPositiveClick();
        });
        switch_startNow = findViewById(R.id.switch_startNow);
    }

    private boolean confirmPeiWangSettings() {
        if (TextUtils.isEmpty(et_line_name.getText())) {
            ToastUtils.setResultToToast("请填写线路名称");
            return false;
        }
        lineName = et_line_name.getText().toString();

        if (LineRuleUtils.checkLineNameError(lineName)) {
            ToastUtils.setResultToToast("请按照按照默认提示的 多少kV什么线 的格式填写线路名称");
            return false;
        }
        if (lineName.trim().contains(" ")) {
            ToastUtils.setResultToToast("线路名称里不能有空格");
            return false;
        }
        return true;
    }

    OptionsPickerView flightLineOptions;
    boolean isChanged = false;//判断是否改变选择
    private String checkedFlightLine;

    private void initOptionPickerView() {
        //第一项
        List<String> countryList = new ArrayList<>();
        countryList.add("中国");
        countryList.add("美国");

        //第二项
        List<String> cnCityList = new ArrayList<>();
        cnCityList.add("北京");
        cnCityList.add("上海");
        cnCityList.add("深圳");
        List<String> usCityList = new ArrayList<>();
        usCityList.add("华盛顿");
        usCityList.add("纽约");
        List<List<String>> countryCityList = new ArrayList<>();
        countryCityList.add(cnCityList);
        countryCityList.add(usCityList);

        //第三项
        List<String> BJSiteList = new ArrayList<>();
        BJSiteList.add("天安门");
        BJSiteList.add("王府井");
        List<String> SHSiteList = new ArrayList<>();
        SHSiteList.add("陆家嘴");
        SHSiteList.add("外滩");
        List<String> SZSiteList = new ArrayList<>();
        SZSiteList.add("南山");
        SZSiteList.add("福田");
        List<List<String>> cnCitySiteList = new ArrayList<>();
        cnCitySiteList.add(BJSiteList);
        cnCitySiteList.add(SHSiteList);
        cnCitySiteList.add(SZSiteList);
        List<String> WDCSiteList = new ArrayList<>();
        WDCSiteList.add("白宫");
        WDCSiteList.add("国会大厦");
        List<String> NYSiteList = new ArrayList<>();
        NYSiteList.add("时代广场");
        NYSiteList.add("中央公园");
        List<List<String>> usCitySiteList = new ArrayList<>();
        usCitySiteList.add(WDCSiteList);
        usCitySiteList.add(NYSiteList);
        List<List<List<String>>> countryCitySiteList = new ArrayList<>();
        countryCitySiteList.add(cnCitySiteList);
        countryCitySiteList.add(usCitySiteList);
        isChanged = false;
        flightLineOptions = new OptionsPickerBuilder(mContext, new OnOptionsSelectListener() {
            @Override
            public void onOptionsSelect(int options1, int options2, int options3, View v) {

            }
        }).setLayoutRes(R.layout.picker_flight_line, new CustomListener() {
                    @Override
                    public void customLayout(View v) {
                        final TextView tvSubmit = v.findViewById(R.id.picker_line_inc_bg).findViewById(R.id.include_picker_tv_submit);
                        final TextView tvCancle = v.findViewById(R.id.picker_line_inc_bg).findViewById(R.id.include_picker_tv_cancle);
                        tvSubmit.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (!isChanged) {//没有改变默认选择第一项
                                    checkedFlightLine = countryList.get(0) + "\t" + countryCityList.get(0).get(0) + countryCitySiteList.get(0).get(0).get(0);
                                }
                                Log.i(TAG, "flightLineOptions checkedFlightLine :" + checkedFlightLine);
                                flightLineOptions.dismiss();
                            }
                        });
                    }
                })
                .setOptionsSelectChangeListener(new OnOptionsSelectChangeListener() {
                    @Override
                    public void onOptionsSelectChanged(int options1, int options2, int options3) {
                        String opt1tx = countryList.size() > 0 ? countryList.get(options1) : "";
                        String opt2tx = countryCityList.size() > 0 && countryCityList.get(options1).size() > 0 ? countryCityList.get(options1).get(options2) : "";
                        checkedFlightLine = opt1tx + "\t" + opt2tx;
                        isChanged = true;
                    }
                })
                .setLineSpacingMultiplier(2.4f)//设置距离
                .setItemVisibleCount(3)//设置显示的数据数量
                .setContentTextSize(17)//设置标题字号
                .setDividerColor(mContext.getColor(R.color.white))//设置分割线颜色
                .setTextColorCenter(mContext.getColor(R.color.colorAccent))//设置选中字体颜色
                .isRestoreItem(true)//是否每次从头开始显示数据
                .isAlphaGradient(true)
                .isDialog(true) // 设置是否为dialog显示，默认为false
                .build();
        flightLineOptions.setPicker(countryList, countryCityList, countryCitySiteList);
        flightLineOptions.show();

    }
}
