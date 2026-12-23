package com.fczw.aipatrol.autopilot.peiwang;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.airia.drone.R;
import com.fczw.aipatrol.util.LineRuleUtils;

public class TowerLineNameView extends RelativeLayout {
    private TextView mTowerLineNameKv;
    private TextView mTowerLineNameLine;

    public TowerLineNameView(Context context) {
        super(context);
        init();
    }

    public TowerLineNameView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TowerLineNameView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    public void setContent(String kv, String line) {
        mTowerLineNameKv.setText(kv);
        mTowerLineNameLine.setText(line);
    }

    public String getContent() {
        String kv = mTowerLineNameKv.getText().toString();
        String line = mTowerLineNameLine.getText().toString();
        return LineRuleUtils.buildAndCheckLineName(kv, line);
    }

    public int getKV() {
        String kv = mTowerLineNameKv.getText().toString();
        return Integer.parseInt(kv);
    }

    private void init() {
        View view = View.inflate(getContext(), R.layout.tower_line_name_layout, this);
        mTowerLineNameKv = view.findViewById(R.id.tower_line_name_kv);
        mTowerLineNameLine = view.findViewById(R.id.tower_line_name_line);
        ((TextView) view.findViewById(R.id.tower_line_name_kv_label)).setText(LineRuleUtils.LABEL_KV);
        ((TextView) view.findViewById(R.id.tower_line_name_line_label)).setText(LineRuleUtils.LABEL_LINE);
    }
}
