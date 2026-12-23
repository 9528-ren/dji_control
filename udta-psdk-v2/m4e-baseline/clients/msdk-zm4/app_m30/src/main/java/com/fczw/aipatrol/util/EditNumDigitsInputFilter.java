package com.fczw.aipatrol.util;

import android.text.InputFilter;
import android.text.Spanned;

/**
 * Copyright：   Airia
 * Author:      JonXhnChn
 * Description: EditText 数字类InputFilter
 * History:     2024/7/8
 */
public class EditNumDigitsInputFilter implements InputFilter {
    //    private final int decimalDigits;
    private final int maxInteger;

    public EditNumDigitsInputFilter(int maxInteger) {
        this.maxInteger = maxInteger;
//        this.decimalDigits = decimalDigits;
    }

    @Override
    public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int dstart, int dend) {
        StringBuilder builder = new StringBuilder(dest);
        builder.replace(dstart, dend, source.subSequence(start, end).toString());
        String input = builder.toString();
        if (dstart == 0 && dend == 1) {
           /* if ((input.isEmpty() || input.equals("0.0") || input.equals("00") || input.equals(".00"))) {
                return "0.00";
            } else if (input.split("\\.")[0].isEmpty() || input.split("\\.")[0] == null || input.split("\\.")[0].equals("")) {
                return "0";
            }*/
            if (input.split("\\.")[0].isEmpty() || input.split("\\.")[0] == null || input.split("\\.")[0].equals(""))
                return "";
        }
        if (input.matches("^\\d{0,3}(\\.\\d{0,2})?$") && (Integer.parseInt(input.split("\\.")[0]) <= maxInteger)) {
            return null;
        } else {
            return "";
        }
    }
}