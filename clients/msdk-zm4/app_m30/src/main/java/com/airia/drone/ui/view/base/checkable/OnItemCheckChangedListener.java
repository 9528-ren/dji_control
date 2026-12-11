package com.airia.drone.ui.view.base.checkable;

public interface OnItemCheckChangedListener<T> {
    void onItemCheckChanged(int index, T item, boolean check);
}
