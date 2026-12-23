package com.fczw.aipatrol.util;

import android.util.SparseArray;

import com.airia.drone.application.App;
import com.tencent.mars.xlog.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.reactivex.Observable;
import io.reactivex.ObservableOnSubscribe;
import io.reactivex.Observer;
import io.reactivex.annotations.NonNull;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

public class TestApiUtil {


    private final static SparseArray<Disposable> disposableSparseArray = new SparseArray<>();

    public static final String SUCCEED="Succeed";

    public static String doDjiCommand(ObservableOnSubscribe<String> stringObservableOnSubscribe,
                                      int totalTimeOutInS, @NonNull String desc) {
        StringBuilder stringBuilder = new StringBuilder();
        CountDownLatch countDownLatch = new CountDownLatch(1);
        // desc maybe the same if method invoke twice or more
        final int key = (desc + System.currentTimeMillis() % 1000).hashCode();
        Observable.create(stringObservableOnSubscribe)
                .retryWhen(new RetryWithDelay(desc,
                        2000, 3000, 4000))
                .subscribeOn(Schedulers.io())
                .observeOn(Schedulers.io())
                .subscribe(
                        new Observer<String>() {
                            @Override
                            public void onSubscribe(Disposable d) {
                                Log.i(App.TAG, "add disposable with key=" + key + "," + d.isDisposed());
                                disposableSparseArray.append(key, d);
                            }

                            @Override
                            public void onNext(String error) {
                                stringBuilder.setLength(0);
                                if (SUCCEED.equals(error)) {
                                    countDownLatch.countDown();
                                } else {
                                    stringBuilder.append(desc).append("失败，").append(error);
                                    Log.w(App.TAG, stringBuilder.toString());
                                }
                            }

                            @Override
                            public void onError(Throwable e) {
                                stringBuilder.setLength(0);
                                stringBuilder.append(desc).append("失败，").append(e.getMessage());
                                Log.e(App.TAG, stringBuilder.toString());
                            }

                            @Override
                            public void onComplete() {
                                Log.w(App.TAG, "onComplete()");
                                countDownLatch.countDown();
                            }
                        }
                );
        try {
            countDownLatch.await(totalTimeOutInS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            stringBuilder.setLength(0);
            stringBuilder.append(desc).append("被中断");
        }
        releaseDisposable(key);
        if (stringBuilder.length() == 0) {
            return null;
        } else {
            return stringBuilder.toString();
        }
    }

    private static void releaseDisposable(int key) {
        if (disposableSparseArray.get(key) != null) {
            if (!disposableSparseArray.get(key).isDisposed()) {
                disposableSparseArray.get(key).dispose();
                Log.d(App.TAG, "release Disposable with key= " + key);
            } else {
                Log.d(App.TAG, "already release Disposable with key= " + key);
            }
        }
    }


    public static void doDjiCommandAsync(ObservableOnSubscribe<String> stringObservableOnSubscribe,
                                         String desc, int totalTimeOutInS) {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                doDjiCommand(stringObservableOnSubscribe, totalTimeOutInS, desc);
            }
        });
    }

}
