package com.fczw.aipatrol.util;

import com.airia.drone.application.App;
import com.tencent.mars.xlog.Log;

import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import io.reactivex.Observable;
import io.reactivex.ObservableSource;
import io.reactivex.functions.Function;


/**
 * @author chengzhen
 */
public class RetryWithDelay implements Function<Observable<Throwable>, ObservableSource<?>> {
    private int mRetryCount = 0;
    public int[] waitTimeArrayInMs = null;
    public String desc = "";
    public int tryCount = 0;

    /**
     * @param desc              补充描述文字
     * @param waitTimeArrayInMs 等待时间队列
     */
    public RetryWithDelay(String desc, int... waitTimeArrayInMs) {
        if (waitTimeArrayInMs != null && waitTimeArrayInMs.length > 0) {
            this.mRetryCount = waitTimeArrayInMs.length;
            this.waitTimeArrayInMs = waitTimeArrayInMs;
        }
        this.desc = desc;
    }


    /**
     * @param mRetryCount  重试次数，实际执行次数=重试次数+1
     * @param desc         补充描述文字
     * @param waitTimeInMs 每次重试的固定的等待时间
     */
    public RetryWithDelay(int mRetryCount, String desc, int waitTimeInMs) {
        this.mRetryCount = mRetryCount;
        if (mRetryCount > 0) {
            Arrays.fill(waitTimeArrayInMs, waitTimeInMs);
        }
        this.desc = desc;

    }


    @Override
    public ObservableSource<?> apply(Observable<Throwable> throwableObservable) throws Exception {
        return throwableObservable.flatMap(new Function<Throwable, ObservableSource<?>>() {

            @Override
            public ObservableSource<?> apply(Throwable throwable) throws Exception {

                long waitTime = waitTimeArrayInMs != null && waitTimeArrayInMs.length > tryCount ? waitTimeArrayInMs[tryCount] : -1;

                tryCount++;

                if (waitTime >= 0 && tryCount <= mRetryCount) {
                    Log.w(App.TAG, "等待" + waitTime + "秒后开始重试" + desc + ",当前重试次数=" + tryCount);
                    return Observable.timer(waitTime, TimeUnit.MILLISECONDS);
                } else {
                    return Observable.error(throwable);
                }
            }
        });
    }

}

