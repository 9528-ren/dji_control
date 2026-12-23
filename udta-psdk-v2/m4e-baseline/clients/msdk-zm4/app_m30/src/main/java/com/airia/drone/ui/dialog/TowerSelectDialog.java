package com.airia.drone.ui.dialog;

import android.content.Context;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.ui.adapter.SpinnerAdapterBlack;
import com.airia.drone.ui.adapter.TowerGridListAdapter;
import com.fczw.aipatrol.data.FilePointData;
import com.fczw.aipatrol.data.FilePointFolderData;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 自适应巡检开始任务前的需要巡检杆塔选择弹窗
 *
 * @author 蒋庆意
 * @time 2024/6/30 22:48
 */
public class TowerSelectDialog extends CustomDialog {

    private static final String TAG = TowerSelectDialog.class.getName();

    private Spinner sp_lineOptions;// 线路名称列表
    private SpinnerAdapterBlack mLineOptionsAdapter;
    private Spinner sp_modeOptions;// 拼接模式列表
    private SpinnerAdapterBlack mModeOptionsAdapter;
    private RecyclerView rvTowerList;// 杆塔列表
    private TextView tvCancel;// 取消按钮
    private TextView tvOk;// 确定按钮
    //    private List<String> towerNames;// 杆塔名称列表
    private List<TowerGridListAdapter.TowerItemBean> towerItemBeans = new ArrayList<>();// 杆塔信息列表：包含杆塔名称和杆塔序号
    private List<FilePointData> totalFilePointData2Folders;//指定线路下所有杆塔
    private List<TowerPointData> selectTowerPointData2Folders = new ArrayList<>();//选择的杆塔
    private List<FilePointFolderData> totalFilePointFolderData2Folders;//所有线路
    private List<TowerGridListAdapter.TowerItemBean> selectTowers = new ArrayList<>();// 选中的有序杆塔名称列表
    private TowerGridListAdapter adapter;// 杆塔名称列表数据适配器
    private TowerSelectCallBack clickCallback;// 按钮点击回调
    private String[] LineNames;
    private String[] EditMode = {"精细化巡检", "通道快巡", "塔顶快巡"};
    private int choseMode = 0;
    // 创建一个哈希表来存储 TowerPointData
    Map<String, TowerPointData> towerMap = new HashMap<>();
//    public TowerSelectDialog(Context context, List<String> towerNames, @NonNull onDialogButtonClickCallback clickCallback) {
//        super(context, R.layout.dialog_tower_select, R.style.myDialogTheme);
//        this.towerNames = towerNames;
//        this.clickCallback = clickCallback;
//        init();
//    }

    public TowerSelectDialog(Context context, int width, int height, List<FilePointFolderData> totalFilePointFolderData2Folders,
                             TowerSelectCallBack clickCallback) {
        super(context, width, height, R.layout.dialog_tower_select, R.style.myDialogTheme);
        this.totalFilePointFolderData2Folders = totalFilePointFolderData2Folders;
        this.clickCallback = clickCallback;
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        init();
    }

    private void init() {

        if (totalFilePointFolderData2Folders != null && !totalFilePointFolderData2Folders.isEmpty()) {
            this.totalFilePointData2Folders = totalFilePointFolderData2Folders.get(0).getDataList();
            updateTowerList();
            List<String> lineNamesTemp = new ArrayList<>();
            for (FilePointFolderData filePointFolderData : totalFilePointFolderData2Folders) {
                lineNamesTemp.add(filePointFolderData.getLineName());
            }
            LineNames = lineNamesTemp.toArray(new String[0]);
        }
        sp_lineOptions = findViewById(R.id.sp_lineOptions);
        mLineOptionsAdapter = new SpinnerAdapterBlack(getContext(), R.layout.settings_spinner_checked_text, LineNames, sp_lineOptions);
        mLineOptionsAdapter.setDropDownViewResource(R.layout.spinner_item_layout);
        sp_lineOptions.setOnItemSelectedListener(new Spinner.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (totalFilePointFolderData2Folders.size() > position) {
                    clearTowerIndex();
                    totalFilePointData2Folders = totalFilePointFolderData2Folders.get(position).getDataList();
                    updateTowerList();
                }
                adapter.notifyDataSetChanged();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });

        sp_lineOptions.setAdapter(mLineOptionsAdapter);
        sp_modeOptions = findViewById(R.id.sp_modeOptions);
        mModeOptionsAdapter = new SpinnerAdapterBlack(getContext(), R.layout.settings_spinner_checked_text, EditMode, sp_modeOptions);
        mModeOptionsAdapter.setDropDownViewResource(R.layout.spinner_item_layout);
        sp_modeOptions.setAdapter(mModeOptionsAdapter);
        sp_modeOptions.setOnItemSelectedListener(new Spinner.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Log.i(TAG, "sp_modeOptions onItemSelected: position=" + position);
                choseMode = position;
                clearTowerIndex();
                updateTowerList();
                adapter.notifyDataSetChanged();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {

            }
        });

        rvTowerList = findViewById(R.id.dialog_towerSelect_rv);
        tvCancel = findViewById(R.id.dialog_towerSelect_btn_cancel);
        tvOk = findViewById(R.id.dialog_towerSelect_btn_ok);

        if (towerItemBeans != null && !towerItemBeans.isEmpty()) {
            Log.i(TAG, "before towerItemBeans=" + GsonUtil.getJsonString(towerItemBeans));

            // 杆塔列表按巡检状态排序：未巡检的优先展示
            towerItemBeans.sort(new Comparator<TowerGridListAdapter.TowerItemBean>() {
                @Override
                public int compare(TowerGridListAdapter.TowerItemBean o1, TowerGridListAdapter.TowerItemBean o2) {
                    if (o1.hasTakePhoto == o2.hasTakePhoto) {
                        return 0;
                    }
                    return o1.hasTakePhoto ? 1 : -1;
                }
            });
            Log.i(TAG, "sorted towerItemBeans=" + GsonUtil.getJsonString(towerItemBeans));
        }

        // 数据适配器初始化
        adapter = new TowerGridListAdapter(getContext(), towerItemBeans, new TowerGridListAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(View view, int position) {
                updateTowerIndex(position);
            }
        });
        // 列表初始化
        rvTowerList.setLayoutManager(new GridLayoutManager(getContext(), 3));
        /*// 列表项分隔线
        rvTowerList.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                super.getItemOffsets(outRect, view, parent, state);
                outRect.top = dp2px(1);
                if(parent.getChildAdapterPosition(view) == adapter.getItemCount() - 1) {
                    outRect.bottom = dp2px(1);
                }
            }
        });*/
        rvTowerList.setAdapter(adapter);

        // 按钮点击响应
        tvCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.i(TAG, "selected towerItemBeans=" + GsonUtil.getJsonString(selectTowers));
                dismiss();
            }
        });
        tvOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 杆塔选择检查
                if (selectTowers == null || selectTowers.isEmpty()) {
                    ToastUtils.setResultToToast("请选择需要拼接的航线！");
                } else {
                    clickCallback.selectCallBack(getSelectTowersDate(), choseMode);
                    Log.i(TAG, "已选杆塔列表：" + GsonUtil.getJsonString(selectTowers));
                    dismiss();
                }
            }
        });
    }

    /**
     * 更新杆塔执行序号
     *
     * @param position
     */
    private void updateTowerIndex(int position) {
        if (towerItemBeans == null || towerItemBeans.size() <= position || selectTowers == null) {
            return;
        }
        // 1、更新当前点击杆塔执行序号
        if (!selectTowers.isEmpty() && towerItemBeans.get(position).towerTaskIndex > 0) {// 杆塔取消选中处理
            for (int i = 0; i < selectTowers.size(); i++) {
                if (selectTowers.get(i).towerName.equals(towerItemBeans.get(position).towerName)) {
                    selectTowers.remove(i);
                    towerItemBeans.get(position).towerTaskIndex = 0;
                    break;
                }
            }
        } else {// 杆塔选中处理
            selectTowers.add(towerItemBeans.get(position));
        }
        // 2、更新已选中杆塔执行序号
        for (int i = 0; i < selectTowers.size(); i++) {
            for (int j = 0; j < towerItemBeans.size(); j++) {
                if (selectTowers.get(i).towerName.equals(towerItemBeans.get(j).towerName)) {
                    selectTowers.get(i).towerTaskIndex = i + 1;
                    towerItemBeans.get(j).towerTaskIndex = i + 1;
                    break;
                }
            }
        }
        adapter.notifyDataSetChanged();
    }

    /**
     * 清除杆塔执行序号
     */
    private void clearTowerIndex() {
        if (towerItemBeans == null || selectTowers == null) {
            return;
        }
        for (int i = 0; i < selectTowers.size(); i++) {
            for (int j = 0; j < towerItemBeans.size(); j++) {
                if (selectTowers.get(i).towerName.equals(towerItemBeans.get(j).towerName)) {
                    towerItemBeans.get(j).towerTaskIndex = 0;
                    break;
                }
            }
        }
        selectTowers.clear();
        towerItemBeans.clear();
        adapter.notifyDataSetChanged();
    }

    /**
     * 获取选中的杆塔列表
     *
     * @return
     */
    public List<TowerGridListAdapter.TowerItemBean> getSelectTowers() {
        return selectTowers;
    }

    /**
     * 获取选中的杆塔列表
     *
     * @return
     */
    public List<TowerPointData> getSelectTowersDate() {
        selectTowerPointData2Folders.clear();
        if (selectTowers == null || selectTowers.isEmpty()) {
            return new ArrayList<>();
        }
        for (int i = 0; i < selectTowers.size(); i++) {
            selectTowerPointData2Folders.add(towerMap.get(selectTowers.get(i).towerName));
        }
        return selectTowerPointData2Folders;
    }

    /**
     * 获取拼接模型
     *
     * @return
     */
    public int getEditMode() {
        return choseMode;
    }

    private void updateTowerList() {
        towerMap.clear();
        for (FilePointData filePointData : totalFilePointData2Folders) {
            for (TowerPointData towerPointData : filePointData.getDataList()) {
                if (!towerMap.containsKey(towerPointData.getName())) {
                    towerMap.put(towerPointData.getName(), towerPointData);
                    if (choseMode != 0) {
                        for (PointSimpleData pointSimpleData : towerPointData.getWayPointList()) {
                            if (choseMode == 1) {
                                if (pointSimpleData.getDevicePartName() != null && pointSimpleData.getDevicePartName().contains("通道")) {
                                    towerItemBeans.add(new TowerGridListAdapter.TowerItemBean(towerPointData.getName()));
                                    break;
                                }
                            } else if (choseMode == 2) {
                                if (pointSimpleData.getDevicePartName() != null && (pointSimpleData.getDevicePartName().contains("塔顶") || pointSimpleData.getDevicePartName().contains("塔头上侧"))) {
                                    towerItemBeans.add(new TowerGridListAdapter.TowerItemBean(towerPointData.getName()));
                                    break;
                                }
                            }
                        }
                    } else {
                        towerItemBeans.add(new TowerGridListAdapter.TowerItemBean(towerPointData.getName()));
                    }
                }
            }
        }
    }

    public interface TowerSelectCallBack {
        void selectCallBack(List<TowerPointData> selectTowers, int choseMode);
    }

}
