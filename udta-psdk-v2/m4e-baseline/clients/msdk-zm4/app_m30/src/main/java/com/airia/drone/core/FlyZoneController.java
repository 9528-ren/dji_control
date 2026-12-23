package com.airia.drone.core;

import android.util.Log;

import androidx.annotation.NonNull;

import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import dji.sdk.keyvalue.value.common.LocationCoordinate2D;
import dji.v5.common.callback.CommonCallbacks;
import dji.v5.common.error.IDJIError;
import dji.v5.manager.aircraft.flysafe.FlyZoneManager;
import dji.v5.manager.aircraft.flysafe.info.FlyZoneInformation;
import dji.v5.manager.aircraft.flysafe.info.FlyZoneLicenseInfo;

public class FlyZoneController {
    private static final String TAG = "FlyZoneController";
    private AtomicBoolean isUnlocking = new AtomicBoolean(false);
    private List<FlyZoneLicenseInfo> flyZoneLicenseInfoList = new ArrayList<>();


    public final void unLock(double lat, double lon) {
        if (isUnlocking.compareAndSet(false, true)) {
            CompletableFuture<String> completableFuture = new CompletableFuture<>();
            FlyZoneManager.getInstance().getFlyZoneLicensesFromLocalLicensesFile(new CommonCallbacks.CompletionCallbackWithParam<List<FlyZoneLicenseInfo>>() {
                @Override
                public void onSuccess(List<FlyZoneLicenseInfo> flyZoneLicenseInfos) {
                    Log.i(TAG, "getFlyZoneLicensesFromLocalLicensesFile： 成功");
                    flyZoneLicenseInfoList.addAll(flyZoneLicenseInfos);
                    completableFuture.complete(null);
                }

                @Override
                public void onFailure(@NonNull IDJIError error) {
                    Log.i(TAG, "getFlyZoneLicensesFromLocalLicensesFile： 失败，" + error);
                    completableFuture.complete(error.toString());
                }
            });
            String ret = null;
            try {
                ret = completableFuture.get(6, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                e.printStackTrace();
                return;
            } catch (InterruptedException e) {
                e.printStackTrace();
                return;
            } catch (TimeoutException e) {
                e.printStackTrace();
            }
            if (flyZoneLicenseInfoList.isEmpty()) {
                FlyZoneManager.getInstance().downloadFlyZoneLicensesFromServer(new CommonCallbacks.CompletionCallbackWithParam<List<FlyZoneLicenseInfo>>() {
                    @Override
                    public void onSuccess(List<FlyZoneLicenseInfo> flyZoneLicenseInfos) {
                        Log.i(TAG, "downloadFlyZoneLicensesFromServer： 成功");
                        flyZoneLicenseInfoList.addAll(flyZoneLicenseInfos);
                        for (int i = 0; i < flyZoneLicenseInfoList.size(); i++) {
                            Log.i(TAG, "fzl序号：" + i + " " + GsonUtil.getJsonString(flyZoneLicenseInfoList.get(i)));
                        }
                        FlyZoneManager.getInstance().pushFlyZoneLicensesToAircraft(new CommonCallbacks.CompletionCallback() {
                            @Override
                            public void onSuccess() {
                                Log.i(TAG, "pushFlyZoneLicensesToAircraft： 成功");
                                enableLICs(flyZoneLicenseInfoList);
                            }

                            @Override
                            public void onFailure(@NonNull IDJIError error) {
                                Log.i(TAG, "pushFlyZoneLicensesToAircraft： 失败 " + error);
                                enableLICs(flyZoneLicenseInfoList);
                            }
                        });
                    }

                    @Override
                    public void onFailure(@NonNull IDJIError error) {
                        Log.i(TAG, "downloadFlyZoneLicensesFromServer： 失败 " + error);
                    }
                });

            } else {
                FlyZoneManager.getInstance().pushFlyZoneLicensesToAircraft(new CommonCallbacks.CompletionCallback() {
                    @Override
                    public void onSuccess() {
                        Log.i(TAG, "pushFlyZoneLicensesToAircraft： 成功");
                        enableLICs(flyZoneLicenseInfoList);
                    }

                    @Override
                    public void onFailure(@NonNull IDJIError error) {
                        Log.i(TAG, "pushFlyZoneLicensesToAircraft： 失败 " + error);
                        enableLICs(flyZoneLicenseInfoList);
                    }
                });
            }

            FlyZoneManager.getInstance().getFlyZonesInSurroundingArea(new LocationCoordinate2D(lat, lon), new CommonCallbacks.CompletionCallbackWithParam<List<FlyZoneInformation>>() {
                @Override
                public void onSuccess(List<FlyZoneInformation> flyZoneInformations) {
                    Log.e(TAG, "getFlyZonesInSurroundingArea：成功 ");
                    AiriaThreadPoolManager.execute(new Runnable() {
                        @Override
                        public void run() {
                            FlyZoneManager.getInstance().unlockAllEnhancedWarningFlyZone(new CommonCallbacks.CompletionCallback() {
                                @Override
                                public void onSuccess() {
                                    Log.i(TAG, "unlockAllEnhancedWarningFlyZone ：成功");

                                }

                                @Override
                                public void onFailure(@NonNull IDJIError error) {
                                    Log.i(TAG, "unlockAllEnhancedWarningFlyZone ：失败 " + error.description());
                                }
                            });
                            try {
                                Thread.sleep(2000);
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                                return;
                            }
                            for (int i = 0; i < flyZoneInformations.size(); i++) {
                                int flyZoneId = flyZoneInformations.get(i).getFlyZoneID();
                                Log.e(TAG, "try to unlockAuthorizationFlyZone " + flyZoneId + "： " + GsonUtil.getJsonString(flyZoneInformations.get(i)));
                                FlyZoneManager.getInstance().unlockAuthorizationFlyZone(flyZoneInformations.get(i).getFlyZoneID(),
                                        new CommonCallbacks.CompletionCallback() {
                                            @Override
                                            public void onSuccess() {
                                                Log.e(TAG, "unlockAuthorizationFlyZone " + flyZoneId + "：成功 ");
                                            }

                                            @Override
                                            public void onFailure(@NonNull IDJIError error) {
                                                Log.e(TAG, "unlockAuthorizationFlyZone " + flyZoneId + "： 失败 " + error);
                                            }
                                        });
                                try {
                                    Thread.sleep(1000);
                                } catch (InterruptedException e) {
                                    e.printStackTrace();
                                    break;
                                }
                            }
                        }
                    });
                }

                @Override
                public void onFailure(@NonNull IDJIError error) {
                    Log.e(TAG, "getFlyZonesInSurroundingArea： 失败 " + error);
                }
            });
            try {
                Thread.sleep(15_000);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
            isUnlocking.set(false);
        }else{
            ToastUtils.setResultToToast("正在解禁中，请等待稍后再试");
        }
    }

    private void enableLICs(List<FlyZoneLicenseInfo> flyZoneLicenseInfoList) {
        AiriaThreadPoolManager.execute(new Runnable() {
            @Override
            public void run() {
                for (int j = 0; j < flyZoneLicenseInfoList.size(); j++) {
                    FlyZoneLicenseInfo flyZoneLicenseInfo = flyZoneLicenseInfoList.get(j);
                    FlyZoneManager.getInstance().setFlyZoneLicensesEnabled(flyZoneLicenseInfoList.get(j), true, new CommonCallbacks.CompletionCallback() {
                        @Override
                        public void onSuccess() {
                            Log.i(TAG, "setFlyZoneLicensesEnabled lid ：" + flyZoneLicenseInfo.getLicenseId() + " enable 成功");
                        }

                        @Override
                        public void onFailure(@NonNull IDJIError error) {
                            Log.i(TAG, "setFlyZoneLicensesEnabled lid ：" + flyZoneLicenseInfo.getLicenseId() + " enable 失败，" + error.description());
                        }
                    });
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                        return;
                    }
                }
            }
        });


    }
}
