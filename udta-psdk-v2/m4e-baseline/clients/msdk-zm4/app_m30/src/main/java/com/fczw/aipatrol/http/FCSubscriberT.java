package com.fczw.aipatrol.http;

import androidx.annotation.NonNull;

import com.fczw.aipatrol.data.ResponseTResult;
import com.tencent.mars.xlog.Log;

import rx.Subscriber;

public abstract class FCSubscriberT<T> extends Subscriber<ResponseTResult<T>> {

    String des = "通信接口";
    String tag = "FCSubscriber";

    public FCSubscriberT(String tag, String descp) {
        super();
        des = descp;
        this.tag = tag;
    }

    @Override
    public void onCompleted() {
        unsubscribe();
    }

    @Override
    public void onError(Throwable e) {
        String error = des + "失败";
        Log.printErrStackTrace(tag, e, error);
//        ToastUtils.setResultToToast(error);
        unsubscribe();
    }

    @Override
    public void onNext(ResponseTResult<T> t) {
        unsubscribe();
        if (t == null||t.getData()==null) {
            onError(new Exception("结果为null"));
            return;
        }
        onSucceed(t.getData());
    }

    public abstract void onSucceed(@NonNull T t);
}
