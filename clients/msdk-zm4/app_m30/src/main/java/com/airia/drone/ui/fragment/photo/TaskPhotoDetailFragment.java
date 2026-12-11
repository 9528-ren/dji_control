package com.airia.drone.ui.fragment.photo;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.application.App;
import com.airia.drone.databinding.FragmentTaskPhotoDetailBinding;
import com.airia.drone.ui.activity.ImgPreviewAc;
import com.airia.drone.ui.adapter.TaskPhotoDetailTitleAdapter;
import com.airia.drone.ui.fragment.BaseFragment;
import com.fczw.aipatrol.data.ImageFolderData;
import com.fczw.aipatrol.data.LineTowerPhotoInfo;
import com.fczw.aipatrol.data.TowerPhotoListData;
import com.fczw.aipatrol.util.FileUtil;
import com.fczw.aipatrol.util.GsonUtil;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 任务照片详情
 */
public class TaskPhotoDetailFragment extends BaseFragment {

    private static final String TAG = "Patrol@TaskPhoto@DetailFragment";
    private FragmentTaskPhotoDetailBinding binding;

    private ImageFolderData imageFolderData;
    List<TowerPhotoListData> towerPhotoListDataList;

    public static TaskPhotoDetailFragment newInstance(ImageFolderData data) {
        TaskPhotoDetailFragment fragment = new TaskPhotoDetailFragment();
        fragment.setImageFolderData(data);
        return fragment;
    }

    public void setImageFolderData(ImageFolderData imageFolderData) {
        this.imageFolderData = imageFolderData;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentTaskPhotoDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initData();
    }

    private void initData() {
        String photoInfo = imageFolderData.folderName;
        //有任务名称显示 任务名称（时间戳）
        if (!TextUtils.isEmpty(imageFolderData.getTaskName())) {
            binding.tvTaskPhotoManageBack.setText(imageFolderData.getTaskName() + "（" + photoInfo + "）");
        } else {
            //没有任务名称，显示时间戳
            binding.tvTaskPhotoManageBack.setText(photoInfo);
        }

        binding.tvTaskPhotoManageBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                getTaskParent().showTaskPhotoManageFragment();
            }
        });
        initRV();
        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }

            @Override
            public void afterTextChanged(Editable s) {
                String filterStr = s.toString();
                if (TextUtils.isEmpty(filterStr)) {
                    photoListAdapter.updateData(towerPhotoListDataList);
                } else {
                    filterListData(filterStr);
                }
            }
        });
    }

    private void filterListData(String filterStr) {
        if (towerPhotoListDataList != null) {
            List<TowerPhotoListData> filterList = new ArrayList<>();
            for (TowerPhotoListData towerPhotoListData : towerPhotoListDataList) {
                if (!TextUtils.isEmpty(towerPhotoListData.getTowerName()) && towerPhotoListData.getTowerName().contains(filterStr)) {
                    filterList.add(towerPhotoListData);
                }
            }

            photoListAdapter.updateData(filterList);

        }
    }

    private TaskPhotoDetailTitleAdapter photoListAdapter;

    private void initRV() {
        binding.rcvTaskPhotoList.setLayoutManager(
                new LinearLayoutManager(getContext(), RecyclerView.VERTICAL, false));
        photoListAdapter = new TaskPhotoDetailTitleAdapter(getContext());
        photoListAdapter.setPhotoDetailClickListener((photoList, index) -> {
            ImgPreviewAc.Companion.startAc(TaskPhotoDetailFragment.this, photoList, index);
        });
        binding.rcvTaskPhotoList.setAdapter(photoListAdapter);

        String folderName = imageFolderData.folderName;
        File file = new File(App.getInstance().getPreviewMediaFolderPath() + folderName + "/photoInfo.json");
        if (file.exists()) {
            String photoInfo = FileUtil.readContentFromFile(file);
            List<LineTowerPhotoInfo> lineTowerPhotoInfoList = GsonUtil.fromJson(photoInfo,
                    new TypeToken<List<LineTowerPhotoInfo>>() {
                    }.getType());
            towerPhotoListDataList = new ArrayList<>();
            for (LineTowerPhotoInfo lineTowerPhotoInfo : lineTowerPhotoInfoList) {
                Map<String, List<String>> towerPreviewMap = lineTowerPhotoInfo.getTowerPreviewMap();
                if (towerPreviewMap != null) {
                    for (String towerName : towerPreviewMap.keySet()) {
                        List<String> photoList = towerPreviewMap.get(towerName);
                        if (photoList == null || photoList.size() == 0) {
                            break;
                        }
                        TowerPhotoListData towerPhotoListData = new TowerPhotoListData();
                        towerPhotoListData.setPhotoList(photoList);
                        towerPhotoListData.setLineName(lineTowerPhotoInfo.getLineName());
                        towerPhotoListData.setTowerName(towerName);
                        towerPhotoListData.setPhotoTime(imageFolderData.folderName);
                        towerPhotoListDataList.add(towerPhotoListData);
                    }
                }
            }
            photoListAdapter.updateData(towerPhotoListDataList);
        }

    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden){
            initData();
        }
    }
}
