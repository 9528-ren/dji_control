package com.airia.drone.ui.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.LineTowerDataPack;
import com.fczw.aipatrol.data.TowerPointData;

import java.util.ArrayList;
import java.util.List;

public class ManualRecordTowerDataAdapter extends RecyclerView.Adapter<ManualRecordTowerDataAdapter.LineViewHolder> {

    private List<LineTowerDataPack> dataList;
    private final Context mContext;
    private LineOperation lineOperation;

    public ManualRecordTowerDataAdapter(List<LineTowerDataPack> dataList, Context mContext, LineOperation lineOperation) {
        this.dataList = dataList;
        this.mContext = mContext;
        this.lineOperation = lineOperation;
    }


    @NonNull
    @Override
    public ManualRecordTowerDataAdapter.LineViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.adapter_line_title, parent, false);
        return new LineViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ManualRecordTowerDataAdapter.LineViewHolder holder, int position) {
        LineTowerDataPack lineTowerDataPack = dataList.get(position);
        holder.tv_line_name_adapter_line_title.setText(lineTowerDataPack.lineName);
        holder.tv_line_description_adapter_line_title.setText(lineTowerDataPack.getTowersDescription() + " " + lineTowerDataPack.getSizeDescription());
        TowerMessageAdapter adapter = new TowerMessageAdapter(mContext, new TowerMessageAdapter.UpdateMessage() {
            @Override
            public void updateMessage(int position, TowerPointData towerPointData) {
                lineTowerDataPack.getChosenTowerPointDataList().set(position, towerPointData);
                dataList.set(holder.getAdapterPosition(), lineTowerDataPack);
            }

            @Override
            public void updateLineList(List<LineTowerDataPack> templist) {
                dataList = new ArrayList<>(templist);
                notifyDataSetChanged();
            }

            @Override
            public void deleteHangjiFile(List<TowerPointData> tmpList) {
                if (tmpList.size() == 0) {
                    dataList.remove(holder.getAdapterPosition());
                    notifyDataSetChanged();
                } else {
                    lineTowerDataPack.towerPointDataList.clear();
                    lineTowerDataPack.towerPointDataList.addAll(tmpList);
                    dataList.set(holder.getAdapterPosition(), lineTowerDataPack);
                    notifyItemChanged(holder.getAdapterPosition());
                }
            }
        });
        holder.rv_tower_message.setLayoutManager(new LinearLayoutManager(mContext, LinearLayoutManager.VERTICAL, false));
        holder.rv_tower_message.setAdapter(adapter);
        adapter.setData(lineTowerDataPack.towerPointDataList);
        holder.itemView.setOnClickListener(new View.OnClickListener() {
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
                lineOperation.export(lineTowerDataPack);
                /*holder.btn_upload_photo_adapter_line_title.setEnabled(true);*/
            }
        });

        holder.btn_upload_photo_adapter_line_title.setEnabled(lineTowerDataPack.haveExportData);
        holder.btn_upload_photo_adapter_line_title.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                lineOperation.uploadData(lineTowerDataPack);
            }
        });
        holder.checkbox_tower_uncheck_only_adapter_line_title.setChecked(lineTowerDataPack.showOnlyUnCheckedTowers);
        holder.checkbox_tower_uncheck_only_adapter_line_title.setOnClickListener(view -> {
            boolean isChecked = lineTowerDataPack.showOnlyUnCheckedTowers;
            lineTowerDataPack.setShowOnlyUnCheckedTowers(!isChecked);
            dataList.set(holder.getAdapterPosition(), lineTowerDataPack);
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
            holder.rv_tower_message.setVisibility(View.VISIBLE);
        });
    }

    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    static class LineViewHolder extends RecyclerView.ViewHolder {
        ImageView iv_line_name_to_detail;
        ImageView iv_point_file_expand;
        TextView tv_line_name_adapter_line_title;
        TextView tv_line_description_adapter_line_title;
        CheckBox checkbox_tower_uncheck_only_adapter_line_title;
        Button btn_export_photos_adapter_line_title;
        Button btn_upload_photo_adapter_line_title;
        RecyclerView rv_tower_message;

        public LineViewHolder(@NonNull View itemView) {
            super(itemView);
            iv_line_name_to_detail = itemView.findViewById(R.id.iv_line_name_to_detail);
            iv_point_file_expand = itemView.findViewById(R.id.iv_point_file_expand);
            tv_line_name_adapter_line_title = itemView.findViewById(R.id.tv_line_name_adapter_line_title);
            tv_line_description_adapter_line_title = itemView.findViewById(R.id.tv_line_description_adapter_line_title);
            checkbox_tower_uncheck_only_adapter_line_title = itemView.findViewById(R.id.checkbox_tower_uncheck_only_adapter_line_title);
            btn_export_photos_adapter_line_title = itemView.findViewById(R.id.btn_export_photos_adapter_line_title);
            btn_upload_photo_adapter_line_title = itemView.findViewById(R.id.btn_upload_photo_adapter_line_title);
            rv_tower_message = itemView.findViewById(R.id.rv_tower_message);
        }
    }

    public interface LineOperation {
        void export(LineTowerDataPack dataPack);

        void uploadData(LineTowerDataPack dataPack);
    }
}
