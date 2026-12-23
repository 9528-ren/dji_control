package com.airia.drone.ui.flightpath.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.airia.drone.application.App;
import com.airia.drone.databinding.FragmentPointFileManageStructureBinding;
import com.airia.drone.ui.directflight.adapter.ExpandListViewFlightAdapter;
import com.airia.drone.ui.flightpath.data.PointFileUIChangeEvent;
import com.tencent.mars.xlog.Log;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class PointFileManageStructureFragment extends PointFileBaseFragment {
    private FragmentPointFileManageStructureBinding binding;
    private ExpandListViewFlightAdapter mAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentPointFileManageStructureBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initView();
    }

    private void initView() {
        mAdapter = new ExpandListViewFlightAdapter(App.getInstance().getCurrentFlightPointDatas(), getContext(), false);
        binding.elvSelectFlight.setAdapter(mAdapter);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDataReceived(PointFileUIChangeEvent pointFileUIChangeEvent) {
        Log.d(getTAG(), "onDataReceived :" + pointFileUIChangeEvent);
    }
}
