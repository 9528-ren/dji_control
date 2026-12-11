package com.airia.drone.ui.flightpath.fragment;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentTransaction;

import com.airia.drone.R;
import com.airia.drone.databinding.FragmentPointFileManageBinding;
import com.airia.drone.ui.flightpath.data.PointFileUIChangeEvent;
import com.tencent.mars.xlog.Log;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.List;

public class PointFileManageFragment extends PointFileBaseFragment implements View.OnClickListener {
    private FragmentPointFileManageBinding binding;
    private List<PointFileBaseFragment> mFragmentList;
    private PointFileManageSquaredFragment pointFileManageSquaredFragment;
    private PointFileManageStructureFragment pointFileManageStructureFragment;


    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileManageBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initData();
        initView(view);
    }

    private void initView(View view) {
        binding.ivSelectSquared.setOnClickListener(this);
        binding.ivSelectStructure.setOnClickListener(this);
        binding.tvCreateGroup.setOnClickListener(this);
        binding.ivSelectStructure.setSelected(false);
        binding.ivSelectSquared.setSelected(true);
        showCurrentFragment(pointFileManageSquaredFragment);
        binding.ivBack.setVisibility(View.GONE);
        binding.ivBack.setOnClickListener(this);
        binding.titlePointFile.setOnClickListener(this);
        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {

            }

            @Override
            public void afterTextChanged(Editable s) {
                PointFileUIChangeEvent searchEvent = new PointFileUIChangeEvent();
                searchEvent.setType(getEVENT_MSG_TYPE_SEARCH());
                searchEvent.setSearchName(s.toString());
                EventBus.getDefault().post(searchEvent);
            }
        });
    }

    private void initData() {
        pointFileManageSquaredFragment = new PointFileManageSquaredFragment();
        pointFileManageStructureFragment = new PointFileManageStructureFragment();
        mFragmentList = new ArrayList<>();
    }

    public void showCurrentFragment(PointFileBaseFragment currentFragment) {
        FragmentTransaction ft = getChildFragmentManager().beginTransaction();
        if (mFragmentList.contains(currentFragment)) { //已经add
            for (PointFileBaseFragment fragment : mFragmentList) {
                if (fragment == currentFragment) {
                    ft.show(fragment);
                } else {
                    ft.hide(fragment);
                }
            }
        } else { //没有add
            for (PointFileBaseFragment fragment : mFragmentList) {
                ft.hide(fragment);
            }
            ft.add(R.id.manage_fragment_container, currentFragment);
            mFragmentList.add(currentFragment);
        }
        ft.commitAllowingStateLoss();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void onClick(View v) {
        switch (v.getId()) {
            case R.id.iv_select_structure:
                if (!binding.ivSelectStructure.isSelected()) {
                    binding.ivSelectStructure.setSelected(true);
                    binding.ivSelectSquared.setSelected(false);
                    binding.lySearchGroup.setVisibility(View.INVISIBLE);
                    showCurrentFragment(pointFileManageStructureFragment);
                }
                break;
            case R.id.iv_select_squared:
                if (!binding.ivSelectSquared.isSelected()) {
                    binding.ivSelectSquared.setSelected(true);
                    binding.ivSelectStructure.setSelected(false);
                    binding.lySearchGroup.setVisibility(View.VISIBLE);
                    showCurrentFragment(pointFileManageSquaredFragment);
                }
                break;
            case R.id.tv_create_group:
                showCreateGroupDialog();
                break;
            case R.id.title_point_file:
            case R.id.iv_back:
                PointFileUIChangeEvent pointFileUIChangeEvent = new PointFileUIChangeEvent();
                if (isRouteFragment()) {
                    pointFileUIChangeEvent.setType(getEVENT_MSG_TYPE_SHOW_GROUP());
                    EventBus.getDefault().post(pointFileUIChangeEvent);
                }
                if (isTowerFragment()) {
                    pointFileUIChangeEvent.setType(getEVENT_MSG_TYPE_SHOW_ROUTE());
                    pointFileUIChangeEvent.setGroupName(getCurrentGroupName());
                    pointFileUIChangeEvent.setRouteName(getCurrentRouteName());
                    EventBus.getDefault().post(pointFileUIChangeEvent);
                }
                break;
        }

    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDataReceived(PointFileUIChangeEvent pointFileUIChangeEvent) {
        Log.d(getTAG(), "onDataReceived :" + pointFileUIChangeEvent.toString());
        setCurrentGroupName(pointFileUIChangeEvent.getGroupName());
        setCurrentRouteName(pointFileUIChangeEvent.getRouteName());
        if (getEVENT_MSG_TYPE_SHOW_GROUP().equals(pointFileUIChangeEvent.getType())) {
            binding.tvCreateGroup.setVisibility(View.VISIBLE);
            binding.ivBack.setVisibility(View.GONE);
            binding.lyTypeChange.setVisibility(View.VISIBLE);
            binding.titlePointFile.setText("航线管理");
            binding.etSearch.setHint("请输入分组名");
            setRouteFragment(false);
            setTowerFragment(false);
        } else if (getEVENT_MSG_TYPE_SHOW_ROUTE().equals(pointFileUIChangeEvent.getType())) {
            binding.tvCreateGroup.setVisibility(View.GONE);
            binding.ivBack.setVisibility(View.VISIBLE);
            binding.lyTypeChange.setVisibility(View.GONE);
            binding.titlePointFile.setText(getCurrentGroupName());
            binding.etSearch.setHint("请输入航线名");
            setTowerFragment(false);
            setRouteFragment(true);
        } else if (getEVENT_MSG_TYPE_SHOW_TOWER().equals(pointFileUIChangeEvent.getType())) {
            binding.tvCreateGroup.setVisibility(View.GONE);
            binding.ivBack.setVisibility(View.VISIBLE);
            binding.lyTypeChange.setVisibility(View.GONE);
            binding.titlePointFile.setText(getCurrentRouteName());
            binding.etSearch.setHint("请输入航迹文件名");
            setRouteFragment(false);
            setTowerFragment(true);
        }
    }
}
