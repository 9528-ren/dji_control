package com.airia.drone.ui.view.base.checkable;

import androidx.annotation.NonNull;

public interface CheckableItemInterface<T> extends CheckableItemStyleInterface {
    void onCheckChanged(boolean checkedNow);

    /**
     * 当选中时会通过{@link OnItemCheckedListener#onItemChecked(int, Object)}将数据回调给上层
     *
     * @return
     */
    @NonNull
    T getCheckedData();
}
