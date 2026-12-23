package com.airia.drone.payload.page.manage;

import android.app.AlertDialog;
import com.airia.drone.payload.view.rcv.deco.GridDividerItemDecoration;
import com.airia.drone.payload.data.PlReqLineInfo;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import com.airia.drone.payload.page.manage.PointRecordSettingActivity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.scwang.smart.refresh.layout.api.RefreshLayout;
import com.scwang.smart.refresh.layout.listener.OnRefreshLoadMoreListener;
import androidx.annotation.Nullable;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.payload.core.PlManager;
import com.airia.drone.payload.core.PlReader;
import com.airia.drone.payload.core.PlRwControlInterface;
import com.airia.drone.payload.data.AiriaCMDType;
import com.airia.drone.payload.data.PlError;
import com.airia.drone.payload.data.PlRespReportListInfo;
import com.airia.drone.payload.page.manage.adapter.PlFileAdapter;
import com.airia.drone.payload.page.manage.adapter.RcFileAdapter;
import com.airia.drone.payload.page.manage.adapter.NewSpacesItemDecoration;
import com.airia.drone.ui.activity.BaseActivity;
import com.alibaba.fastjson.JSON;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import com.airia.drone.payload.data.PlReqFileControl;
import com.airia.drone.payload.util.PlUtil;
import com.scwang.smart.refresh.layout.SmartRefreshLayout;

import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import kotlin.text.Charsets;

public class PointRecordActivity extends BaseActivity {
    private static final String TAG = "PointRecordActivity";

    /**
     * 是否启用分页
     */
    private static final boolean ENABLE_PAGE = true;

    private RecyclerView lv_detail_rc, lv_detail_pl;
    private SmartRefreshLayout refresh_layout_pl;
    private PlFileAdapter mAdapterPl;
    private RcFileAdapter mAdapterRc;

    private View iv_return;

    private boolean isRc = true;
    private boolean pointCloudMode = true;
    private View pl_data_manage_action_delete, tv_select, tv_generate, tv_setting;
    private View point_record_manage_on_container, point_record_manage_off_container;
    private TextView pl_data_manage_action;
    private TextView tv_record_count;
    private View pl_data_manage_bottom_action_container;
    private View local_tab, airborne_tab, point_cloud_tab, report_tab;

    private final PlReqLineInfo mPointCloudReqLineInfo = PlReqLineInfo.buildDef(PlReqLineInfo.TYPE_POINT_CLOUD);
    private final PlReqLineInfo mReportReqLineInfo = PlReqLineInfo.buildDef(PlReqLineInfo.TYPE_REPORT);
    private final List<PlRespReportListInfo.PlRespReportItem> mPointCloudDataList = new ArrayList<>();
    private final List<PlRespReportListInfo.PlRespReportItem> mReportDataList = new ArrayList<>();
    private boolean pointCloudDataLoaded;
    private boolean reportDataLoaded;
    private boolean pointCloudNoMoreData;
    private boolean reportNoMoreData;

    public static void start(Context context) {
        context.startActivity(new Intent(context, PointRecordActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_point_record);
        lv_detail_rc = findViewById(R.id.lv_detail_rc);
        lv_detail_pl = findViewById(R.id.lv_detail_pl);
        refresh_layout_pl = findViewById(R.id.refresh_layout_pl);

        iv_return = findViewById(R.id.iv_return);
        tv_select = findViewById(R.id.tv_select);
        tv_generate = findViewById(R.id.tv_generate);

        local_tab = findViewById(R.id.local_tab);
        airborne_tab = findViewById(R.id.airborne_tab);
        point_cloud_tab = findViewById(R.id.point_cloud_tab);
        report_tab = findViewById(R.id.report_tab);

        pl_data_manage_action = findViewById(R.id.pl_data_manage_action);
        tv_record_count = findViewById(R.id.tv_record_count);
        pl_data_manage_bottom_action_container = findViewById(R.id.pl_data_manage_bottom_action_container);
        pl_data_manage_action_delete = findViewById(R.id.pl_data_manage_action_delete);
        point_record_manage_on_container = findViewById(R.id.point_record_manage_on_container);
        point_record_manage_off_container = findViewById(R.id.point_record_manage_off_container);
        tv_setting = findViewById(R.id.tv_setting);

        pl_data_manage_action.setOnClickListener(v -> {
            setManageMode(!manageModeNow());
        });

        pl_data_manage_action_delete.setOnClickListener(v -> {
            boolean canDelete = false;
            if (isRc) {
                canDelete = mAdapterRc.delete(true);
            } else {
                canDelete = mAdapterPl.delete(true);
            }
            if (canDelete) {
                new AlertDialog.Builder(this)
                        .setTitle("确认删除?")
                        .setPositiveButton("确认", (dialog, which) -> {
                            if (isRc) {
                                mAdapterRc.delete(false);
                            } else {
                                mAdapterPl.delete(false);
                            }
                            updateRecordCountUi();
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });

        iv_return.setOnClickListener(view -> onBackPressed());

        tv_select.setOnClickListener(view -> {
            if (isRc) {
                mAdapterRc.selectAll();
            } else {
                mAdapterPl.selectAll();
            }
        });

        tv_generate.setOnClickListener(view -> {
            if (!isRc) {
                mAdapterPl.generate();
            }
        });

        tv_setting.setOnClickListener(view -> {
            PointRecordSettingActivity.Companion.start(this);
        });

        GridLayoutManager gridLayoutManagerRc = new GridLayoutManager(this, 1);
        lv_detail_rc.setLayoutManager(gridLayoutManagerRc);
        lv_detail_rc.addItemDecoration(new GridDividerItemDecoration(this, 2));

        GridLayoutManager gridLayoutManagerPl = new GridLayoutManager(this, 1);
        lv_detail_pl.setLayoutManager(gridLayoutManagerPl);
        lv_detail_pl.addItemDecoration(new GridDividerItemDecoration(this, 2));

        mAdapterRc = new RcFileAdapter();
        lv_detail_rc.setAdapter(mAdapterRc);

        mAdapterPl = new PlFileAdapter();
        lv_detail_pl.setAdapter(mAdapterPl);
        local_tab.setOnClickListener(v -> {
            //lv_detail.setAdapter(mAdapterRc);
            mAdapterRc.updateData();
            isRc = true;
            onTabChanged();
            updateRecordCountUi();
        });

        airborne_tab.setOnClickListener(v -> {
            if (!PlManager.getInstance().connected()) {
                ToastUtils.setResultToToast("盒子未连接");
                return;
            }
            isRc = false;
            onTabChanged();
            updateRecordCountUi();
        });
        point_cloud_tab.setOnClickListener(v -> onPointCloudReportTabChanged(true));
        report_tab.setOnClickListener(v -> onPointCloudReportTabChanged(false));

        refresh_layout_pl.setEnableLoadMore(ENABLE_PAGE);
        refresh_layout_pl.setOnRefreshListener(refreshLayout -> {
            fetchDataFromPl(true, pointCloudMode);
        });
        refresh_layout_pl.setOnLoadMoreListener(refreshLayout -> {
            fetchDataFromPl(false, pointCloudMode);
        });
        onPointCloudReportTabChanged(true);
        onTabChanged();
        updateRecordCountUi();
        if (PlManager.getInstance().connected()) {
            refresh_layout_pl.autoRefresh(300);
        }

        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, true);
        PlManager.getInstance().registerFileDownloadCallback(mFileDownloadCallback, true);
    }

    @Override
    protected void onDestroy() {
        PlManager.getInstance().registerFileDownloadCallback(mFileDownloadCallback, false);
        PlManager.getInstance().registerConnectionCallbackSticky(mConnectionCallback, false);
        super.onDestroy();
    }

    private PlManager.PlConnectionCallback mConnectionCallback = (connected, error) -> {
        if (connected) {
            ToastUtils.setResultToToast("盒子已连接");
            Log.i(TAG, "PL connected, autoRefresh");
            refresh_layout_pl.autoRefresh(300);
        } else {
            if (!isRc) {
                runOnUiThread(() -> {
                    ToastUtils.setResultToToast("盒子连接已断开");
                    local_tab.performClick();
                });
            }
        }
    };

    /**
     * 功能说明：
     * 1) 请求时写入 type：1=点云列表，2=报告列表；
     * 2) 回包时优先以接口返回的 type 为准进行分发（避免异步回包串到当前 UI 模式）；
     * 3) 点云/报告维护各自独立的分页状态(page_num/noMoreData)与缓存列表。
     */
    private void fetchDataFromPl(boolean refresh, boolean pointCloudSelected) {
        final int requestType = pointCloudSelected ? PlReqLineInfo.TYPE_POINT_CLOUD : PlReqLineInfo.TYPE_REPORT;
        final PlReqLineInfo plReqLineInfo = getPlReqLineInfoByType(requestType);
        final String reqContent;
        if (ENABLE_PAGE) {
            if (refresh) {
                plReqLineInfo.setPage_num(0);
                setNoMoreDataByType(requestType, false);
            }
            plReqLineInfo.setType(requestType);
            reqContent = JSON.toJSONString(plReqLineInfo);
        } else {
            reqContent = "EMPTY";
        }
        Log.i(TAG, "fetchDataFromPl send refresh=" + refresh
                + " requestType=" + typeName(requestType) + "(" + requestType + ")"
                + " page_num=" + plReqLineInfo.getPage_num()
                + " page_size=" + plReqLineInfo.getPage_size()
                + " isRc=" + isRc
                + " uiMode=" + (pointCloudMode ? "POINT_CLOUD" : "REPORT"));
        PlManager.getInstance().send(AiriaCMDType.CMD_203.CMDType, reqContent.getBytes(Charsets.UTF_8),
                plError -> {
                    if (plError != PlError.SUC) {
                        Log.w(TAG, "fetchDataFromPl failed plError=" + plError
                                + " requestType=" + typeName(requestType) + "(" + requestType + ")"
                                + " refresh=" + refresh);
                        runOnUiThread(() -> {
                            refresh_layout_pl.finishLoadMore();
                            refresh_layout_pl.finishRefresh();
                        });
                    }
                    return null;
                }, s -> {
                    runOnUiThread(() -> {
                        refresh_layout_pl.finishLoadMore();
                        refresh_layout_pl.finishRefresh();
                    });
                    PlRespReportListInfo plRespReportList = JSON.parseObject(s, PlRespReportListInfo.class);
                    if (plRespReportList != null && plRespReportList.getReports() != null) {
                        runOnUiThread(() -> {
                            int responseType = resolveResponseType(plRespReportList.getType(), requestType);
                            boolean responsePointCloudSelected = isPointCloudType(responseType);
                            PlReqLineInfo responseReqLineInfo = getPlReqLineInfoByType(responseType);
                            List<PlRespReportListInfo.PlRespReportItem> reports = plRespReportList.getReports();
                            Log.i(TAG, "fetchDataFromPl resp requestType=" + typeName(requestType) + "(" + requestType + ")"
                                    + " responseType=" + typeName(responseType) + "(" + responseType + ")"
                                    + " refresh=" + refresh
                                    + " err_code=" + plRespReportList.getErr_code()
                                    + " count=" + plRespReportList.getCount()
                                    + " page_num=" + plRespReportList.getPage_num()
                                    + " reports=" + reports.size());
                            if (responseType != requestType) {
                                Log.w(TAG, "fetchDataFromPl type mismatch, requestType="
                                        + typeName(requestType) + "(" + requestType + ")"
                                        + " responseType=" + typeName(responseType) + "(" + responseType + ")");
                            }
                            if (!reports.isEmpty()) {
                                responseReqLineInfo.increasePageNum();
                            }
                            List<PlRespReportListInfo.PlRespReportItem> dataSource = getPlDataSource(responsePointCloudSelected);
                            if (refresh) {
                                dataSource.clear();
                            }
                            dataSource.addAll(reports);
                            setDataLoaded(responsePointCloudSelected, true);

                            boolean noMoreData = reports.size() < responseReqLineInfo.getPage_size();
                            setNoMoreData(responsePointCloudSelected, noMoreData);
                            if (!isRc && pointCloudMode == responsePointCloudSelected) {
                                applyCurrentPlDataSource();
                            }
                            updateRecordCountUi();
                        });
                    } else {
                        Log.w(TAG, "fetchDataFromPl resp invalid, requestType="
                                + typeName(requestType) + "(" + requestType + ")"
                                + " rawLen=" + (s == null ? -1 : s.length()));
                    }
                    return null;
                });            
    }

    private PlReader.PlFileDownloadCallback mFileDownloadCallback = new PlReader.PlFileDownloadCallback() {
        @Override
        public void onDownloadEventChanged(String fileName, int event) {
            if (!isRc && !isFinishing() && !isDestroyed()) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        mAdapterPl.updateDownloadEvent(fileName, event);
                        updateRecordCountUi();
                    }
                });
            }
        }

        @Override
        public void onDownloadProgressChanged(String fileName, int progress) {
            if (!isRc && !isFinishing() && !isDestroyed()) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        mAdapterPl.updateDownloadProgress(fileName, progress);
                        if (progress >= 99) {
                            updateRecordCountUi();
                        }
                    }
                });
            }
        }
    };

    private void setManageMode(boolean manageModePreferred) {
        setManageMode(manageModePreferred, true);
    }

    private void setManageMode(boolean manageModePreferred, boolean tabReady) {
        pl_data_manage_action.setTag(manageModePreferred);
        if (manageModePreferred) {
            pl_data_manage_action.setText("取消");
            pl_data_manage_action_delete.setVisibility(View.VISIBLE);
            point_record_manage_on_container.setVisibility(View.VISIBLE);
            point_record_manage_off_container.setVisibility(View.GONE);
            tv_select.setVisibility(View.VISIBLE);
            if (!isRc) {
                tv_generate.setVisibility(View.VISIBLE);
            }
            pl_data_manage_bottom_action_container.setVisibility(View.VISIBLE);
        } else {
            pl_data_manage_action.setText("管理");
            pl_data_manage_action_delete.setVisibility(View.GONE);
            point_record_manage_on_container.setVisibility(View.GONE);
            point_record_manage_off_container.setVisibility(View.VISIBLE);
            tv_select.setVisibility(View.GONE);
            tv_generate.setVisibility(View.GONE);
            pl_data_manage_bottom_action_container.setVisibility(View.GONE);
        }
        if (tabReady) {
            if (isRc) {
                mAdapterRc.setEdit(manageModePreferred);
            } else {
                mAdapterPl.setEdit(manageModePreferred);
            }
        } else {
            if (isRc) {
                mAdapterPl.setEdit(manageModePreferred);
            } else {
                mAdapterRc.setEdit(manageModePreferred);
            }
        }
    }

    private boolean manageModeNow() {
        Boolean manageNowTag = (Boolean) pl_data_manage_action.getTag();
        return manageNowTag == null ? false : manageNowTag;
    }

    private void onTabChanged() {
        if (isRc) {
            lv_detail_rc.setVisibility(View.VISIBLE);
            refresh_layout_pl.setVisibility(View.GONE);
            local_tab.setSelected(true);
            airborne_tab.setSelected(false);
        } else {
            lv_detail_rc.setVisibility(View.GONE);
            refresh_layout_pl.setVisibility(View.VISIBLE);
            local_tab.setSelected(false);
            airborne_tab.setSelected(true);
            applyCurrentPlDataSource();
            if (!isPlDataLoaded(pointCloudMode) && PlManager.getInstance().connected()) {
                refresh_layout_pl.autoRefresh();
            }
        }
        Log.i(TAG, "onTabChanged isRc=" + isRc + " uiMode=" + (pointCloudMode ? "POINT_CLOUD" : "REPORT")
                + " pcSize=" + mPointCloudDataList.size() + " rptSize=" + mReportDataList.size()
                + " pcPage=" + mPointCloudReqLineInfo.getPage_num() + " rptPage=" + mReportReqLineInfo.getPage_num());
        if (manageModeNow()) {
            setManageMode(false, false);
        }
        updateRecordCountUi();
    }

    private void onPointCloudReportTabChanged(boolean pointCloudSelected) {
        pointCloudMode = pointCloudSelected;
        point_cloud_tab.setSelected(pointCloudSelected);
        report_tab.setSelected(!pointCloudSelected);
        mAdapterRc.setPointCloudMode(pointCloudSelected);
        mAdapterPl.setPointCloudMode(pointCloudSelected);
        Log.i(TAG, "onPointCloudReportTabChanged uiMode=" + (pointCloudMode ? "POINT_CLOUD" : "REPORT")
                + " isRc=" + isRc
                + " loaded=" + isPlDataLoaded(pointCloudSelected)
                + " noMoreData=" + getNoMoreData(pointCloudSelected));
        if (!isRc) {
            applyCurrentPlDataSource();
            if (!isPlDataLoaded(pointCloudSelected) && PlManager.getInstance().connected()) {
                refresh_layout_pl.autoRefresh();
            }
        }
        updateRecordCountUi();
    }

    private PlReqLineInfo getPlReqLineInfo(boolean pointCloudSelected) {
        return pointCloudSelected ? mPointCloudReqLineInfo : mReportReqLineInfo;
    }

    private PlReqLineInfo getPlReqLineInfoByType(int type) {
        return isPointCloudType(type) ? mPointCloudReqLineInfo : mReportReqLineInfo;
    }

    private List<PlRespReportListInfo.PlRespReportItem> getPlDataSource(boolean pointCloudSelected) {
        return pointCloudSelected ? mPointCloudDataList : mReportDataList;
    }

    private boolean isPlDataLoaded(boolean pointCloudSelected) {
        return pointCloudSelected ? pointCloudDataLoaded : reportDataLoaded;
    }

    private void setDataLoaded(boolean pointCloudSelected, boolean loaded) {
        if (pointCloudSelected) {
            pointCloudDataLoaded = loaded;
        } else {
            reportDataLoaded = loaded;
        }
    }

    private boolean getNoMoreData(boolean pointCloudSelected) {
        return pointCloudSelected ? pointCloudNoMoreData : reportNoMoreData;
    }

    private void setNoMoreDataByType(int type, boolean noMoreData) {
        setNoMoreData(isPointCloudType(type), noMoreData);
        Log.i(TAG, "setNoMoreDataByType type=" + typeName(type) + "(" + type + ")" + " noMoreData=" + noMoreData);
    }

    private void setNoMoreData(boolean pointCloudSelected, boolean noMoreData) {
        if (pointCloudSelected) {
            pointCloudNoMoreData = noMoreData;
        } else {
            reportNoMoreData = noMoreData;
        }
    }

    private void applyCurrentPlDataSource() {
        mAdapterPl.addOrRefreshData(true, getPlDataSource(pointCloudMode));
        refresh_layout_pl.setNoMoreData(getNoMoreData(pointCloudMode));
        Log.i(TAG, "applyCurrentPlDataSource uiMode=" + (pointCloudMode ? "POINT_CLOUD" : "REPORT")
                + " size=" + getPlDataSource(pointCloudMode).size()
                + " noMoreData=" + getNoMoreData(pointCloudMode));
    }

    private boolean isPointCloudType(int type) {
        return type == PlReqLineInfo.TYPE_POINT_CLOUD;
    }

    private int resolveResponseType(Integer responseType, int fallbackType) {
        if (responseType == null) {
            return fallbackType;
        }
        return responseType == PlReqLineInfo.TYPE_REPORT ? PlReqLineInfo.TYPE_REPORT : PlReqLineInfo.TYPE_POINT_CLOUD;
    }

    private String typeName(int type) {
        return isPointCloudType(type) ? "POINT_CLOUD" : "REPORT";
    }

    private void updateRecordCountUi() {
        if (tv_record_count == null) {
            return;
        }
        final int total = isRc ? mAdapterRc.getTotalCount() : mAdapterPl.getTotalCount();
        final int downloaded = isRc ? mAdapterRc.getDownloadedCount(pointCloudMode) : mAdapterPl.getDownloadedCount(pointCloudMode);
        tv_record_count.setText("共" + total + "条，已下载" + downloaded + "条");
    }
}
