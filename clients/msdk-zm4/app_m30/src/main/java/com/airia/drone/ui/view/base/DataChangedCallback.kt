package com.airia.drone.ui.view.base

interface DataChangedCallback<T> {
    fun onDataChanged(data: T)
}