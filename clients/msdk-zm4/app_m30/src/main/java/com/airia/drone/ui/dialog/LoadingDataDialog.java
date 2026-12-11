package com.airia.drone.ui.dialog;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.airia.drone.R;

import java.util.Objects;

public class LoadingDataDialog extends Dialog {
    private TextView tipTextView;

    public LoadingDataDialog(@NonNull Context context) {
        super(context);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.loading_data);
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        Objects.requireNonNull(getWindow()).setBackgroundDrawableResource(android.R.color.transparent);
        initView();
    }

    private void initView() {
        tipTextView = findViewById(R.id.tipTextView);
    }

    public void setContent(String content) {
        tipTextView.setText(content);
    }


}

