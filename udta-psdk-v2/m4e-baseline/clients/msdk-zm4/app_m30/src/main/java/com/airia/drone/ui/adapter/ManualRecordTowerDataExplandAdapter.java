package com.airia.drone.ui.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseExpandableListAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.LineTowerDataPack;
import com.fczw.aipatrol.data.TowerPointData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ManualRecordTowerDataExplandAdapter extends BaseExpandableListAdapter {

    private final Context mContext;
    private LineOperation lineOperation;
    private Map<String, List<LineTowerDataPack>> dateLineMap;

    public ManualRecordTowerDataExplandAdapter(Map<String, List<LineTowerDataPack>> dateLineMap, Context mContext, LineOperation lineOperation) {
        this.dateLineMap = dateLineMap;
        this.mContext = mContext;
        this.lineOperation = lineOperation;
    }

    @Override
    public int getGroupCount() {
        return dateLineMap.size();
    }

    @Override
    public int getChildrenCount(int groupPosition) {
        String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
        if (dateLineMap.get(dateKey) == null || dateLineMap.get(dateKey).isEmpty()) {
            return 0;
        }
        return dateLineMap.get(dateKey).size();
    }

    @Override
    public Object getGroup(int groupPosition) {
        return new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
    }

    @Override
    public Object getChild(int groupPosition, int childPosition) {
        String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
        return dateLineMap.get(dateKey).get(childPosition);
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

    static class GroupHolder {
        ImageView iv_date_to_detail;
        ImageView iv_date_expand;
        TextView tv_date_adapter_title;
        Button btn_export_photos_adapter_date;
        Button btn_upload_photo_adapter_date;
    }

    @Override
    public View getGroupView(int groupPosition, boolean isExpanded, View convertView, ViewGroup parent) {
        GroupHolder holder;
        if (convertView == null) {
            holder = new GroupHolder();
            convertView = LayoutInflater.from(mContext).inflate(R.layout.item_manual_date_header, parent, false);
            holder.iv_date_to_detail = convertView.findViewById(R.id.iv_date_to_detail);
            holder.iv_date_expand = convertView.findViewById(R.id.iv_date_expand);
            holder.tv_date_adapter_title = convertView.findViewById(R.id.tv_date_adapter_title);
            holder.btn_export_photos_adapter_date = convertView.findViewById(R.id.btn_export_photos_adapter_date);
            holder.btn_upload_photo_adapter_date = convertView.findViewById(R.id.btn_upload_photo_adapter_date);
            convertView.setTag(holder);
        } else {
            holder = (GroupHolder) convertView.getTag();
        }

        String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
        holder.tv_date_adapter_title.setText(dateKey);

        // 根据展开状态设置箭头方向
        holder.iv_date_expand.setVisibility(isExpanded ? View.VISIBLE : View.GONE);
        holder.iv_date_to_detail.setVisibility(!isExpanded ? View.VISIBLE : View.GONE);

        holder.btn_export_photos_adapter_date.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                lineOperation.exportAllLinesInDate(dateKey);
            }
        });
        List<LineTowerDataPack> lineTowerDataPackList = dateLineMap.get(dateKey);
        boolean isHaveExportData = false;
        for (int i = 0; i < lineTowerDataPackList.size(); i++) {
            if (lineTowerDataPackList.get(i).haveExportData) {
                isHaveExportData = true;
            }
        }
        holder.btn_upload_photo_adapter_date.setEnabled(isHaveExportData);  
        holder.btn_upload_photo_adapter_date.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                lineOperation.uploadAllLinesInDate(dateKey);
            }
        });

        return convertView;
    }

    static class ChildHolder {
        ImageView iv_line_name_to_detail;
        ImageView iv_point_file_expand;
        TextView tv_line_name_adapter_line_title;
        TextView tv_line_description_adapter_line_title;
        CheckBox checkbox_tower_uncheck_only_adapter_line_title;
        Button btn_export_photos_adapter_line_title;
        Button btn_upload_photo_adapter_line_title;
        RecyclerView rv_tower_message;
    }

    @Override
    public View getChildView(int groupPosition, int childPosition, boolean isLastChild, View convertView, ViewGroup parent) {
        ChildHolder holder;
        if (convertView == null) {
            holder = new ChildHolder();
            convertView = LayoutInflater.from(mContext).inflate(R.layout.adapter_line_title, parent, false);
            holder.iv_line_name_to_detail = convertView.findViewById(R.id.iv_line_name_to_detail);
            holder.iv_point_file_expand = convertView.findViewById(R.id.iv_point_file_expand);
            holder.tv_line_name_adapter_line_title = convertView.findViewById(R.id.tv_line_name_adapter_line_title);
            holder.tv_line_description_adapter_line_title = convertView.findViewById(R.id.tv_line_description_adapter_line_title);
            holder.checkbox_tower_uncheck_only_adapter_line_title = convertView.findViewById(R.id.checkbox_tower_uncheck_only_adapter_line_title);
            holder.btn_export_photos_adapter_line_title = convertView.findViewById(R.id.btn_export_photos_adapter_line_title);
            holder.btn_upload_photo_adapter_line_title = convertView.findViewById(R.id.btn_upload_photo_adapter_line_title);
            holder.rv_tower_message = convertView.findViewById(R.id.rv_tower_message);
            convertView.setTag(holder);
        } else {
            holder = (ChildHolder) convertView.getTag();
        }

        LineTowerDataPack lineTowerDataPack = (LineTowerDataPack) getChild(groupPosition, childPosition);


        holder.tv_line_name_adapter_line_title.setText(lineTowerDataPack.lineName);
        holder.tv_line_description_adapter_line_title.setText(lineTowerDataPack.getTowersDescription() + " " + lineTowerDataPack.getSizeDescription());
        TowerMessageAdapter adapter = new TowerMessageAdapter(mContext, new TowerMessageAdapter.UpdateMessage() {
            @Override
            public void updateMessage(int position, TowerPointData towerPointData) {
                lineTowerDataPack.getChosenTowerPointDataList().set(position, towerPointData);
                String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
                List<LineTowerDataPack> lineTowerDataPackList = dateLineMap.get(dateKey);
                if (lineTowerDataPackList != null) {
                    lineTowerDataPackList.set(childPosition, lineTowerDataPack);
                    notifyDataSetChanged();
                }
            }

            @SuppressLint("NotifyDataSetChanged")
            @Override
            public void updateLineList(List<LineTowerDataPack> templist) {
                String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
                dateLineMap.put(dateKey, templist);
                notifyDataSetChanged();
            }

            @SuppressLint("NotifyDataSetChanged")
            @Override
            public void deleteHangjiFile(List<TowerPointData> tmpList) {
                String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
                List<LineTowerDataPack> lineTowerDataPackList = dateLineMap.get(dateKey);

                if (tmpList.size() == 0) {
                    if (lineTowerDataPackList != null && lineTowerDataPackList.size() > childPosition) {
                        lineTowerDataPackList.remove(childPosition);
                    }
                    notifyDataSetChanged();
                } else {
                    lineTowerDataPack.towerPointDataList.clear();
                    lineTowerDataPack.towerPointDataList.addAll(tmpList);
                    if (lineTowerDataPackList != null && lineTowerDataPackList.size() > childPosition) {
                        lineTowerDataPackList.set(childPosition, lineTowerDataPack);
                        notifyDataSetChanged();
                    }
                }
            }
        });
        holder.rv_tower_message.setLayoutManager(new LinearLayoutManager(mContext, LinearLayoutManager.VERTICAL, false));
        holder.rv_tower_message.setAdapter(adapter);
        adapter.setData(lineTowerDataPack.towerPointDataList);
        convertView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                holder.rv_tower_message.setVisibility(holder.rv_tower_message.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                holder.iv_line_name_to_detail.setVisibility(holder.rv_tower_message.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                holder.iv_point_file_expand.setVisibility(holder.rv_tower_message.getVisibility() == View.VISIBLE ? View.VISIBLE : View.GONE);
            }
        });

        holder.btn_export_photos_adapter_line_title.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                lineTowerDataPack.refresh();
                String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
                lineOperation.export(dateKey, lineTowerDataPack);
            }
        });

        holder.btn_upload_photo_adapter_line_title.setEnabled(lineTowerDataPack.haveExportData);
        holder.btn_upload_photo_adapter_line_title.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
                lineOperation.uploadData(dateKey, lineTowerDataPack);
            }
        });
        holder.checkbox_tower_uncheck_only_adapter_line_title.setChecked(lineTowerDataPack.showOnlyUnCheckedTowers);
        holder.checkbox_tower_uncheck_only_adapter_line_title.setOnClickListener(view -> {
            boolean isChecked = lineTowerDataPack.showOnlyUnCheckedTowers;
            lineTowerDataPack.setShowOnlyUnCheckedTowers(!isChecked);
            String dateKey = new ArrayList<>(dateLineMap.keySet()).get(groupPosition);
            List<LineTowerDataPack> lineTowerDataPackList = dateLineMap.get(dateKey);
            if (lineTowerDataPackList != null && lineTowerDataPackList.size() > childPosition) {
                lineTowerDataPackList.set(childPosition, lineTowerDataPack);
            }
            holder.checkbox_tower_uncheck_only_adapter_line_title.setChecked(!isChecked);
            if (!isChecked) {
                List<TowerPointData> list = new ArrayList<>();
                if (lineTowerDataPack.towerPointDataList.size() != 0) {
                    for (TowerPointData data : lineTowerDataPack.towerPointDataList) {
                        if (!data.areChecked()) {
                            list.add(data);
                        }
                    }
                }
                adapter.setData(list);
            } else {
                adapter.setData(lineTowerDataPack.towerPointDataList);
            }
            notifyDataSetChanged();
            holder.rv_tower_message.setVisibility(View.VISIBLE);
        });

        return convertView;
    }

    @Override
    public boolean isChildSelectable(int groupPosition, int childPosition) {
        return false;
    }

    public interface LineOperation {
        void export(String date, LineTowerDataPack dataPack);

        void uploadData(String date, LineTowerDataPack dataPack);

        void exportAllLinesInDate(String date);

        void uploadAllLinesInDate(String date);
    }
}
