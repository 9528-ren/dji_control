package com.fczw.aipatrol.autopilot.peiwang.view;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

import com.airia.drone.R;

public class PeiwangDirectionItemView extends AppCompatImageView {
    public PeiwangDirectionItemView(@NonNull Context context) {
        super(context);
        init();
    }

    public PeiwangDirectionItemView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public PeiwangDirectionItemView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setScaleType(ScaleType.FIT_XY);
        setAlpha(1F);
        setImageResource(R.drawable.ic_direction);
    }

    public void setDirection(float direction) {
        setRotation(direction);
    }
}
