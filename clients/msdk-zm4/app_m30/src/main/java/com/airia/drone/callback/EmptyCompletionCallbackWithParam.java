package com.airia.drone.callback;

import androidx.annotation.NonNull;

import dji.v5.common.callback.CommonCallbacks;
import dji.v5.common.error.IDJIError;

public class EmptyCompletionCallbackWithParam<T> implements CommonCallbacks.CompletionCallbackWithParam<T> {
    @Override
    public void onSuccess(T t) {}

    @Override
    public void onFailure(@NonNull IDJIError error) {}
}
