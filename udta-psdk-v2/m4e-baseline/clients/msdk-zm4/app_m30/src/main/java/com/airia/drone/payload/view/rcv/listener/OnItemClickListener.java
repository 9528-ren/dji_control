package com.airia.drone.payload.view.rcv.listener;

public interface OnItemClickListener<T> {
    void onItemClicked(T item, int position);
}