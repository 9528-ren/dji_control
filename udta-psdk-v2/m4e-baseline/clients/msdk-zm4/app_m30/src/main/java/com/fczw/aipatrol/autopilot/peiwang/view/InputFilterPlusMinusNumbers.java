package com.fczw.aipatrol.autopilot.peiwang.view;

import android.text.InputFilter;
import android.text.Spanned;


public class InputFilterPlusMinusNumbers implements InputFilter {
    @Override
    public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int dstart, int dend) {
        String regex = "^[\\+\\-\\d#]+$";
        if (source.toString().matches(regex)) {
            return null;
        }
        return "";
    }
}