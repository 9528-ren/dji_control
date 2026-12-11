package com.airia.drone.ui.flightpath.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentTransaction;

import com.airia.drone.R;
import com.airia.drone.databinding.FragmentPointFileManageSquaredBinding;
import com.airia.drone.ui.flightpath.data.PointFileUIChangeEvent;
import com.tencent.mars.xlog.Log;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.List;

public class PointFileManageSquaredFragment extends PointFileBaseFragment {
    private FragmentPointFileManageSquaredBinding binding;
    private List<PointFileBaseFragment> mFragmentList;
    private PointFileGroupFragment pointFileGroupFragment;
    private PointFileRouteFragment pointFileRouteFragment;
    private PointFileTowerFragment pointFileTowerFragment;


    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileManageSquaredBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initData();
        initView();
    }

    private void initView() {

    }

    private void initData() {
        pointFileGroupFragment = new PointFileGroupFragment();
        pointFileRouteFragment = new PointFileRouteFragment();
        pointFileTowerFragment = new PointFileTowerFragment();
        mFragmentList = new ArrayList<>();
        showCurrentFragment(pointFileGroupFragment);
    }


    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDataReceived(PointFileUIChangeEvent pointFileUIChangeEvent) {
        Log.d(getTAG(), "onDataReceived :" + pointFileUIChangeEvent);
        if (getEVENT_MSG_TYPE_SHOW_GROUP().equals(pointFileUIChangeEvent.getType())) {
            showCurrentFragment(pointFileGroupFragment);
        } else if (getEVENT_MSG_TYPE_SHOW_ROUTE().equals(pointFileUIChangeEvent.getType())) {
            showCurrentFragment(pointFileRouteFragment);
        } else if (getEVENT_MSG_TYPE_SHOW_TOWER().equals(pointFileUIChangeEvent.getType())) {
            showCurrentFragment(pointFileTowerFragment);
        }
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
            ft.add(R.id.squared_fragment_container, currentFragment);
            mFragmentList.add(currentFragment);
        }
        ft.commitAllowingStateLoss();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
