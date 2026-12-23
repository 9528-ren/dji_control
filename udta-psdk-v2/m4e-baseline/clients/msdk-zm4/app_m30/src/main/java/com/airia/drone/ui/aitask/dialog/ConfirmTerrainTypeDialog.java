package com.airia.drone.ui.aitask.dialog;

import android.content.Context;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;
import com.airia.drone.ui.dialog.CustomDialog;
import com.fczw.aipatrol.autopilot.peiwang.data.PeiWangNavSetting;

public class ConfirmTerrainTypeDialog extends CustomDialog {

    private TextView tv_positive_dialog;
    private RadioGroup rg_terrain_type;

    private int terrainType = PeiWangNavSetting.TerrainType.Flat;

    public ConfirmTerrainTypeDialog(Context context, int width, int height, @NonNull onConfirmTerrainTypeCallback clickCallback) {
        super(context, width, height, R.layout.dialog_confirm_terrain_type, R.style.myDialogTheme);
        setCancelable(false);
        tv_positive_dialog = findViewById(R.id.tv_positive_dialog);
        tv_positive_dialog.setOnClickListener(v -> {
            clickCallback.onConfirmTerrainType(terrainType);
            dismiss();
        });

        rg_terrain_type = findViewById(R.id.rg_terrain_type);
        rg_terrain_type.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                switch (checkedId) {
                    case R.id.rb_flat_ground:
                        terrainType = PeiWangNavSetting.TerrainType.Flat;
                        break;
                    case R.id.rb_steep_uphill:
                        terrainType = PeiWangNavSetting.TerrainType.Steep_Uphill;
                        break;
                    case R.id.rb_downhill:
                        terrainType = PeiWangNavSetting.TerrainType.Downhill;
                        break;
                    case R.id.rb_small_uphill:
                        terrainType = PeiWangNavSetting.TerrainType.Small_Uphill;
                        break;
                    default:
                        break;
                }
            }
        });
    }


    public interface onConfirmTerrainTypeCallback {
        void onConfirmTerrainType(int terrainType);
    }
}
