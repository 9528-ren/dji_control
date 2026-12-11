package com.fczw.aipatrol.autopilot;

import androidx.annotation.Nullable;

import java.util.List;

public interface DirectionControlUxCallback {
    void onGetNextTowerDirection(@Nullable List<Double> preferDirectionList);

    void notifyClearTowerDirection();
}
