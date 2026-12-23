package com.fczw.aipatrol.util;

import android.annotation.SuppressLint;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

public class TimeUtil {
    public static final String TIME_FORMAT = "yyyy-MM-dd HH:mm:ss";
    public static final String TIME_FORMAT2 = "yyyy/MM/dd HH:mm:ss";
    public static final String TIME_FORMAT3 = "yyyy/MM/dd HH:mm";
    public static final String TIME_FORMAT4 = "yyyy-MM-dd";
    public static final String TIME_FORMAT5 = "yyyyMMddHHmmss";
    public static final String TIME_FORMAT6 = "yyyyMMdd";

    //yyyy-MM-dd HH:mm:ss
    public static String timeFormat(long time) {
        @SuppressLint("SimpleDateFormat") SimpleDateFormat simpleDateFormat = new SimpleDateFormat(TIME_FORMAT);
        Date date = new Date(time);
        return simpleDateFormat.format(date);
    }

    public static String timeFormat(long time, String format) {
        @SuppressLint("SimpleDateFormat") SimpleDateFormat simpleDateFormat = new SimpleDateFormat(format);
        Date date = new Date(time);
        return simpleDateFormat.format(date);
    }

    public static long getEndTime() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.SECOND, 59);
        calendar.set(Calendar.MINUTE, 59);
        calendar.set(Calendar.HOUR_OF_DAY, 23);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    public static long getStartTime(long time) {
        Date date = new Date(time);
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    public static String secToTime(int seconds) {
        int hour = seconds / 3600;
        int minute = (seconds - hour * 3600) / 60;
        int second = (seconds - hour * 3600 - minute * 60);

        StringBuffer sb = new StringBuffer();
        if (hour >= 10) {
            sb.append(hour + ":");
        } else if (hour > 0) {
            sb.append("0" + hour + ":");
        }

        if (minute >= 10) {
            sb.append(minute + "");
        } else {
            sb.append("0" + minute);
        }
        sb.append(":");

        if (second >= 10) {
            sb.append(second + "");
        } else if (second >= 0) {
            sb.append("0" + second);
        }
        return sb.toString();
    }

    @SuppressLint("SimpleDateFormat")
    public static long getStringToDate(String time) {
        SimpleDateFormat sf = new SimpleDateFormat(TIME_FORMAT);
        Date date = new Date();
        try {
            date = sf.parse(time);
        } catch (ParseException e) {
            e.printStackTrace();
        }
        return date.getTime();
    }
}
