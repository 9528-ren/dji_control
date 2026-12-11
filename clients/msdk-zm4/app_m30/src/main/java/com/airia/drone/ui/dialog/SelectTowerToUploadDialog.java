package com.airia.drone.ui.dialog;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.airia.drone.ui.adapter.TowerUploadAdapter;
import com.fczw.aipatrol.data.TowerPointData;
import com.fczw.aipatrol.util.ToastUtils;

import java.util.List;
import java.util.Objects;

public class SelectTowerToUploadDialog extends Dialog {
    private TextView tv_cancel, tv_sure, tv_add;
    private RecyclerView recyclerView;
    private TowerUploadAdapter adapter;
    private SelectTowerUpload selectTowerUpload;
    private List<TowerPointData> list;

    private CheckBox cb_select_all;

    public SelectTowerToUploadDialog(@NonNull Context context, SelectTowerUpload selectTowerUpload, List<TowerPointData> list) {
        super(context);
        this.selectTowerUpload = selectTowerUpload;
        this.list = list;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dialog_choose_tower_upload);
        setCancelable(false);
        setCanceledOnTouchOutside(false);
        Objects.requireNonNull(getWindow()).setBackgroundDrawableResource(android.R.color.transparent);
        initView();
    }

    private void initView() {
        recyclerView = findViewById(R.id.rv_name);
        recyclerView.addItemDecoration(new SpacesItemDecoration(10));
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.VERTICAL, false));
        adapter = new TowerUploadAdapter(getContext());
        recyclerView.setAdapter(adapter);
        adapter.setDataList(list);
        cb_select_all = findViewById(R.id.cb_select_all);
        cb_select_all.setOnCheckedChangeListener((compoundButton, isChecked) -> {
            if (adapter != null) {
                adapter.setChooseArrayAll(isChecked);
                adapter.notifyDataSetChanged();
            }
        });
        tv_add = findViewById(R.id.tv_add);
        tv_add.setText("请选择需要上传的杆塔");
        tv_cancel = findViewById(R.id.tv_cancel);
        tv_sure = findViewById(R.id.tv_sure);
        tv_cancel.setOnClickListener(view -> dismiss());
        tv_sure.setOnClickListener(view -> {
            List<TowerPointData> list = adapter.getChosenTowerPointDataList();
            if (list == null || list.size() == 0) {
                ToastUtils.setResultToToast("请至少选择一个杆塔");
                return;
            }
            if (selectTowerUpload != null) {
                selectTowerUpload.result(list);
            }
            dismiss();
        });
    }

    public interface SelectTowerUpload {
        void result(List<TowerPointData> list);
    }
}

