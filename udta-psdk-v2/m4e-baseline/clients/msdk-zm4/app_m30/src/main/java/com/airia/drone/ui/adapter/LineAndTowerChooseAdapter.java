package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseExpandableListAdapter;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.data.LineAndTowerNamesBean;

import java.util.List;

public class LineAndTowerChooseAdapter extends BaseExpandableListAdapter {
    private Context mContext;

    public LineAndTowerChooseAdapter(List<LineAndTowerNamesBean> datas, Context context) {
        this.datas = datas;
        this.mContext = context;
    }

    private List<LineAndTowerNamesBean> datas;

    @Override
    public int getGroupCount() {
        return datas == null ? 0 : datas.size();
    }

    @Override
    public int getChildrenCount(int groupPosition) {

        return datas.get(groupPosition).towers == null ? 0 : datas.get(groupPosition).towers.size();
    }

    @Override
    public LineAndTowerNamesBean getGroup(int groupPosition) {
        return datas.get(groupPosition);
    }

    @Override
    public String getChild(int groupPosition, int childPosition) {
        return getGroup(groupPosition).towers.get(childPosition);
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
        return true;
    }

    @Override
    public View getGroupView(int groupPosition, boolean isExpanded, View convertView, ViewGroup parent) {
        GroupHolder groupHolder;
        if (convertView == null) {
            convertView = LayoutInflater.from(mContext).inflate(R.layout.item_line_name_chose_adapter, null);
            groupHolder = new GroupHolder(convertView);
            convertView.setTag(groupHolder);
        } else {
            groupHolder = (GroupHolder) convertView.getTag();
        }
        groupHolder.tv_lineName.setText(getGroup(groupPosition).lineName);
//        int chosenCount = getGroup(groupPosition).getChosenCount();
//        groupHolder.tv_chosenTowerCount.setText(chosenCount > 0 ? "已选" + chosenCount + "基塔" : "");
        return convertView;
    }

    @Override
    public View getChildView(int groupPosition, int childPosition, boolean isLastChild, View convertView, ViewGroup parent) {
        ChildHodler childHodler;
        if (convertView == null) {
            convertView = LayoutInflater.from(mContext).inflate(R.layout.item_tower_chose_adapter, null);
            childHodler = new ChildHodler(convertView);
            convertView.setTag(childHodler);
        } else {
            childHodler = (ChildHodler) convertView.getTag();
        }
        childHodler.tv_towerName.setText(getChild(groupPosition, childPosition));
        childHodler.cb_chosenTower.setChecked(getGroup(groupPosition).isChosen(childPosition));
        childHodler.cb_chosenTower.setOnClickListener(null);
        childHodler.cb_chosenTower.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                getGroup(groupPosition).setCheck(childPosition, isChecked);
            }
        });
        return convertView;
    }

    @Override
    public boolean isChildSelectable(int groupPosition, int childPosition) {
        return true;
    }

    class GroupHolder {
        TextView tv_lineName;
        TextView tv_chosenTowerCount;

        public GroupHolder(View view) {
            tv_lineName = view.findViewById(R.id.tv_lineName);
            tv_chosenTowerCount = view.findViewById(R.id.tv_towerCount);
        }
    }

    class ChildHodler {
        CheckBox cb_chosenTower;
        TextView tv_towerName;

        public ChildHodler(View view) {
            cb_chosenTower = view.findViewById(R.id.cb_tower_chose);
            tv_towerName = view.findViewById(R.id.tv_tower_name);

        }
    }
}
