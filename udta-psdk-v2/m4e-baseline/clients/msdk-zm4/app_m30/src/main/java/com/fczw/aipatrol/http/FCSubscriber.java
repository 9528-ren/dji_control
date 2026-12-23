package com.fczw.aipatrol.http;

import androidx.annotation.NonNull;

import com.fczw.aipatrol.data.ResponseResult;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.List;

import rx.Subscriber;

public abstract class FCSubscriber<T> extends Subscriber<ResponseResult<T>> {

    String des = "通信接口";
    String tag = "FCSubscriber";

    public FCSubscriber(String tag, String descp) {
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
        ToastUtils.setResultToToast(error);
        unsubscribe();
    }

    @Override
    public void onNext(ResponseResult<T> t) {
        unsubscribe();
        if (t == null || t.getData() == null) {
            onError(new Exception("结果为null"));
            return;
        }
        onSucceed(t.getData().getList());
    }

    public abstract void onSucceed(@NonNull List<T> t);
}
