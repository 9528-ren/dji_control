package com.airia.drone.ui.view;

import android.content.Context;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import androidx.annotation.Nullable;
import com.airia.drone.R;
import com.fczw.aipatrol.autopilot.peiwang.view.InputFilterPlusMinusNumbers;
import com.fczw.aipatrol.data.PeiWangLineAndTowerPatch;
import com.fczw.aipatrol.util.DateOrTimeFormatUtil;
import com.fczw.aipatrol.util.LineRuleUtils;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.fczw.aipatrol.util.ToolUtil;

public class LineAndTowerPatchView extends LinearLayout {
    private final String TAG = "Patrol@LineAndTowerPatchView";
    EditText edittext_line_name, edittext_tower_no;
    RadioGroup rg_record_tower_direction;
    ImageView iv_delete_item;
    public boolean removed;

    public LineAndTowerPatchView(Context context, @Nullable PeiWangLineAndTowerPatch patch, ViewGroup parent, boolean isDeleteEnable) {
        super(context);
        View view = LayoutInflater.from(context).inflate(R.layout.view_line_tower_edit_item, null);
        parent.addView(view);
        edittext_line_name = view.findViewById(R.id.edittext_line_name);
        edittext_tower_no = view.findViewById(R.id.edittext_tower_no);
        edittext_tower_no.setFilters(new InputFilter[]{new InputFilterPlusMinusNumbers()});
        rg_record_tower_direction = view.findViewById(R.id.rg_record_tower_direction);
        if (patch != null) {
            String processedName = patch.lineName.substring(0, patch.lineName.length() - 1).replace("10kV", "");
            if (processedName.matches("^\\d+$")) {
                processedName = DateOrTimeFormatUtil.getAINavLineTimeTmp(System.currentTimeMillis());
            }
            edittext_line_name.setText(processedName);
            rg_record_tower_direction.check(patch.increaseTowerNo ?
                    R.id.rb_sort_ascend : R.id.rb_sort_descend);
        } else {
            String temp_lineName = DateOrTimeFormatUtil.getAINavLineTimeTmp(System.currentTimeMillis());
            edittext_line_name.setText(temp_lineName);
            rg_record_tower_direction.check(R.id.rb_sort_ascend);
        }
        proTowerNo(patch == null ? null : patch.towerName);
        iv_delete_item = view.findViewById(R.id.iv_delete_item);
        iv_delete_item.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                ToastUtils.setResultToToast("确认删除请长按删除键");
            }
        });
        iv_delete_item.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                parent.removeView(view);
                removed = true;
                return false;
            }
        });
        iv_delete_item.setVisibility(isDeleteEnable ? VISIBLE : GONE);
    }

    public void setOnCheckedChangeListener(RadioGroup.OnCheckedChangeListener listener) {
        rg_record_tower_direction.setOnCheckedChangeListener(listener);
    }

    private void proTowerNo(String towerNo) {
        if (towerNo != null) {
            String[] towerNoArray = towerNo.split("_");
            if (towerNoArray == null || towerNoArray.length < 2) {
                edittext_tower_no.setText(towerNo);
            } else {
                edittext_tower_no.setText(towerNoArray[0]);
            }

        } else {
            edittext_tower_no.setText("#001");
        }
    }

    public PeiWangLineAndTowerPatch getPeiWangLineAndTowerPack() {
        if (removed) {
            return null;
        }
        if (edittext_line_name == null || TextUtils.isEmpty(edittext_line_name.getText())) {
            return null;
        }
        if (edittext_tower_no == null || TextUtils.isEmpty(edittext_tower_no.getText())) {
            return null;
        }
        String towerName = edittext_tower_no.getText().toString();
        if (LineRuleUtils.checkTowerNameError(towerName)) {
            return null;
        }
        if (rg_record_tower_direction.getCheckedRadioButtonId() == -1) {
            return null;
        }
        String tempLineName = edittext_line_name.getText().toString().trim();
        if (tempLineName.startsWith("10kV") || tempLineName.endsWith("线")) {
            ToastUtils.setResultToToast("10kV和线已不需要人工输入，请修改重新输入");
            return null;
        }
        String lineName = "10kV" + edittext_line_name.getText().toString() + "线";
        if (LineRuleUtils.checkLineNameError(lineName)) {
            return null;
        }
        String content = ToolUtil.contains_kv(lineName);
        if (!TextUtils.isEmpty(content)) {
            lineName = lineName.replaceAll(content, "kV");
        }
        return new PeiWangLineAndTowerPatch(lineName.trim(),
                edittext_tower_no.getText().toString(), rg_record_tower_direction.getCheckedRadioButtonId() == R.id.rb_sort_ascend
        );
    }

    public void initContent() {
        String temp_lineName = SharedPreferencesUtil.getSpSaveLinename(getContext());
        if (!TextUtils.isEmpty(temp_lineName)) {
            edittext_line_name.setText(temp_lineName.substring(0, temp_lineName.length() - 1).replace("10kV", ""));
        }
        String temp_towerName = SharedPreferencesUtil.getSpSaveTowername(getContext());
        if (!TextUtils.isEmpty(temp_towerName)) {
            edittext_tower_no.setText(temp_towerName);
        }
    }
}
