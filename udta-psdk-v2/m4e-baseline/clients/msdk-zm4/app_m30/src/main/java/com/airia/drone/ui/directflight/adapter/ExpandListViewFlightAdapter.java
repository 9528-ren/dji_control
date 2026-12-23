package com.airia.drone.ui.directflight.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseExpandableListAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.ui.directflight.data.flightmodel.SecondFlightModel;
import com.airia.drone.ui.directflight.data.flightmodel.ThirdFlightModel;
import com.fczw.aipatrol.data.FilePointData;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;


public class ExpandListViewFlightAdapter extends BaseExpandableListAdapter {
    private final String TAG = "Patrol@ExpandListViewFlightAdapter";
    private List<SecondFlightModel> mListData;
    private LayoutInflater mInflate;
    private Context context;
    private boolean isCbShow;

    public ExpandListViewFlightAdapter(List<SecondFlightModel> mListData, Context context, boolean isCbShow) {
        this.mListData = mListData;
        this.context = context;
        this.mInflate = LayoutInflater.from(context);
        this.isCbShow = isCbShow;
    }

    @Override
    public int getGroupCount() {
        return mListData.size();
    }

    @Override
    public int getChildrenCount(int groupPosition) {
        return mListData.get(groupPosition).getListThirdModel().size();
    }

    @Override
    public Object getGroup(int groupPosition) {
        return mListData.get(groupPosition);
    }

    @Override
    public Object getChild(int groupPosition, int childPosition) {
        return mListData.get(groupPosition).getListThirdModel().get(childPosition);
    }

    @Override
    public long getGroupId(int groupPosition) {
        return groupPosition;
    }

    @Override
    public long getChildId(int groupPosition, int childPosition) {
        return childPosition;
    }

    @Override
    public boolean hasStableIds() {
        return false;
    }

    @Override
    public View getGroupView(final int groupPosition, boolean isExpanded, View convertView, ViewGroup parent) {
        SecondHolder holder;
        if (convertView == null) {
            holder = new SecondHolder();
            convertView = mInflate.inflate(R.layout.item_expand_lv_second, parent, false);
            holder.tv = convertView.findViewById(R.id.tv);
            holder.cb = convertView.findViewById(R.id.cb);
            holder.size = convertView.findViewById(R.id.size);
            holder.expand = convertView.findViewById(R.id.iv_expand);
            convertView.setTag(holder);
        } else {
            holder = (SecondHolder) convertView.getTag();
        }
        holder.tv.setText(mListData.get(groupPosition).getTitle());
        holder.size.setText(Integer.toString(mListData.get(groupPosition).getListThirdModel().size()));
        final SecondHolder finalHolder = holder;
        finalHolder.cb.setVisibility(isCbShow ? View.VISIBLE : View.GONE);
        finalHolder.cb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean isChecked = finalHolder.cb.isChecked();
                Log.d(TAG, "onclick: first:" + groupPosition + "," + isChecked);
                mListData.get(groupPosition).setCheck(isChecked);
                for (int i = 0; i < mListData.get(groupPosition).getListThirdModel().size(); i++) {
                    ThirdFlightModel thirdFlightModel = mListData.get(groupPosition).getListThirdModel().get(i);
                    thirdFlightModel.setCheck(isChecked);
                }
                notifyDataSetChanged();
            }
        });
        finalHolder.cb.setChecked(mListData.get(groupPosition).isCheck());
        finalHolder.expand.setSelected(isExpanded);
        return convertView;
    }

    @Override
    public View getChildView(final int groupPosition, final int childPosition, boolean isLastChild, View convertView, ViewGroup parent) {
        ThirdHolder holder;
        if (convertView == null) {
            holder = new ThirdHolder();
            convertView = mInflate.inflate(R.layout.item_expand_lv_third, parent, false);
            holder.tv = convertView.findViewById(R.id.tv);
            holder.cb = convertView.findViewById(R.id.cb);
            convertView.setTag(holder);
        } else {
            holder = (ThirdHolder) convertView.getTag();
        }
        holder.tv.setText(mListData.get(groupPosition).getListThirdModel().get(childPosition).getFilePointData().getNamesDescription());
        final ThirdHolder thirdHolder = holder;
        thirdHolder.cb.setVisibility(isCbShow ? View.VISIBLE : View.GONE);
        thirdHolder.cb.setOnClickListener(v -> {
            boolean isChecked = thirdHolder.cb.isChecked();
            Log.d(TAG, "onCheckedChanged: third:" + groupPosition + "," + isChecked);
            mListData.get(groupPosition).getListThirdModel().get(childPosition).setCheck(isChecked);
        });
        thirdHolder.cb.setChecked(mListData.get(groupPosition).getListThirdModel().get(childPosition).isCheck());
        return convertView;
    }

    @Override
    public boolean isChildSelectable(int groupPosition, int childPosition) {
        return true;
    }

    public void updateDatas(List<SecondFlightModel> datas) {
        Log.i(TAG, "updateDatas:" + datas.toString());
        mListData.clear();
        mListData.addAll(datas);
        notifyDataSetChanged();
    }

    public List<String> getChosenFilePath() {
        List<String> filePathList = new ArrayList<>();
        for (int i = 0; i < mListData.size(); i++) {
            List<ThirdFlightModel> thirdFlightModels = mListData.get(i).getListThirdModel();
            for (int i2 = 0; i2 < thirdFlightModels.size(); i2++) {
                if (thirdFlightModels.get(i2).isCheck()) {
                    filePathList.add(thirdFlightModels.get(i2).getFilePointData().pointFilePath);
                }
            }
        }
        Log.i(TAG, "getChosenFilePath:" + filePathList);
        return filePathList;
    }

    public List<FilePointData> getChosenFilePointData() {
        List<FilePointData> filePointDataList = new ArrayList<>();
        for (int i = 0; i < mListData.size(); i++) {
            List<ThirdFlightModel> thirdFlightModels = mListData.get(i).getListThirdModel();
            for (int i2 = 0; i2 < thirdFlightModels.size(); i2++) {
                if (thirdFlightModels.get(i2).isCheck()) {
                    filePointDataList.add(thirdFlightModels.get(i2).getFilePointData());
                }
            }
        }
        Log.i(TAG, "getChosenFilePointData :" + filePointDataList);
        return filePointDataList;
    }


    class FirstHolder {
        TextView tv;
        CheckBox cb;
        TextView size;
        ImageView expand;
    }

    class SecondHolder {
        TextView tv;
        CheckBox cb;
        TextView size;
        ImageView expand;
    }

    class ThirdHolder {
        TextView tv;
        CheckBox cb;
    }
}
