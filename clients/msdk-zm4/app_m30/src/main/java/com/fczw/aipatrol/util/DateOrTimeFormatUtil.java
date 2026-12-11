package com.fczw.aipatrol.util;

import com.tencent.mars.xlog.Log;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class DateOrTimeFormatUtil {

    /**
     * hours must be HH , or could be format to pm if use hh
     */
    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss:SSS ", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_1 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_2 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_3 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.CHINA);
        }
    };
    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_4 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyyMMddHHmmssSSS", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_5 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyyMMddHHmm", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_6 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MM/dd HH:mm:ss SSS", Locale.CHINA);
        }
    };
    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_7 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyyMMddHHmmss", Locale.CHINA);
        }
    };
    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_LOG = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MMdd/HHmmss/SSS", Locale.CHINA);
        }
    };
    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_OBSTACLE = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MMdd-yy,HH:mm,ss_SSS", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_8 = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_SLAM_LINE = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MMddHHmmss", Locale.CHINA);
        }
    };

    private static final ThreadLocal<SimpleDateFormat> THREAD_LOCAL_AINav_TIME = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MMddHHmm", Locale.CHINA);
        }
    };

    public static String getTimesTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss:SSS ", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }


    public static String getDateTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_1.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getDateAndSecondTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_2.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static long getDateAndSecond(String dateStr) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_2.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.CHINA);
        }

        try {
            Date date = simpleDateFormat.parse(dateStr);
            return date.getTime();
        } catch (ParseException e) {
            Log.e("DateOrTimeFormatUtil", "parseDateAndSecond parse ERROR:" + e);
            return System.currentTimeMillis();
        }
    }

    public static String getDateAndMinuteTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_3.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getObstacleDirFormatTime(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_OBSTACLE.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("MMdd-yy,HH:mm,ss_SSS", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getTimeNameTmpIgnoreYear(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_LOG.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("MMddHHmmssSSS", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getTimeNameTmp6(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_6.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("MM/dd HH:mm:ss SSS", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getTimeNameTmp7(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_7.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyyMMddHHmmss", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getTimeNameTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_4.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyyMMddHHmmssSSS", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static long getDateTime(String time) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_1.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyyMMdd", Locale.CHINA);
        }
        Date date;
        long tmp;
        try {
            date = simpleDateFormat.parse(time);
            tmp = date.getTime();
        } catch (ParseException e) {
            Log.e("DateOrTimeFormatUtil", "getTimeDateTmp parse ERROR:" + e);
            tmp = System.currentTimeMillis();
        }
        return tmp;
    }

    public static long getDateMinuteTime(String time) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_5.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyyMMddHHmm", Locale.CHINA);
        }
        Date date;
        long tmp;
        try {
            date = simpleDateFormat.parse(time);
            tmp = date.getTime();
        } catch (ParseException e) {
            Log.e("DateOrTimeFormatUtil", "getTimeDateTmp parse ERROR:" + e);
            tmp = System.currentTimeMillis();
        }
        return tmp;
    }

    public static String getDateCHTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_8.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getSlamLineTimeTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_SLAM_LINE.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("MMddHHmmss", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }

    public static String getAINavLineTimeTmp(long tmp) {
        SimpleDateFormat simpleDateFormat = THREAD_LOCAL_AINav_TIME.get();
        if (simpleDateFormat == null) {
            simpleDateFormat = new SimpleDateFormat("MMddHHmm", Locale.CHINA);
        }
        return simpleDateFormat.format(new Date(tmp));
    }


}
