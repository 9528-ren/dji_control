package com.airia.drone.ui.flightpath.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.data.TowerPointData;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import dji.sdk.wpmz.jni.JNIWPMZManager;
import dji.sdk.wpmz.value.mission.WPMLParseError;
import dji.sdk.wpmz.value.mission.WaylineActionGroup;
import dji.sdk.wpmz.value.mission.WaylineActionInfo;
import dji.sdk.wpmz.value.mission.WaylineActionType;
import dji.sdk.wpmz.value.mission.WaylineLocationCoordinate2D;
import dji.sdk.wpmz.value.mission.WaylineTemplate;
import dji.sdk.wpmz.value.mission.WaylineTemplatesParseInfo;

public class KmzFileManageAdapter extends RecyclerView.Adapter<KmzFileManageAdapter.KmzFileManageHolder> {

    private final String TAG = "Patrol@PointFile@KmzFileManageAdapter";
    private List<File> KmzFileList = new ArrayList<>();
    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray;

    private int expandIndex = 0;

    private KmzFileCallback kmzFileCallback;

    public KmzFileManageAdapter(List<File> dataList, Context mContext, KmzFileCallback adapterCallback) {
        if (dataList != null) {
            this.KmzFileList.addAll(dataList);
        }
        this.mContext = mContext;
        if (KmzFileList != null) {
            chooseArray = new boolean[KmzFileList.size()];
        }
        kmzFileCallback = adapterCallback;
    }


    @NonNull
    @NotNull
    @Override
    public KmzFileManageHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_point_file_detail, parent, false);
        return new KmzFileManageHolder(view);
    }

    @SuppressLint("SetTextI18n")
    @Override
    public void onBindViewHolder(@NonNull @NotNull KmzFileManageHolder holder, int position) {
        holder.tv_point_file_name.setText(KmzFileList.get(position).getName());

        if (expandIndex == position) {
            holder.iv_point_file_expand.setImageResource(R.mipmap.ic_point_file_detail_shrink);
            holder.ly_point_detail.setVisibility(View.VISIBLE);

            String path = KmzFileList.get(position).getAbsolutePath();

            WaylineTemplatesParseInfo templates = JNIWPMZManager.getWaylineTemplates("1.0.4", path);

            if (templates.getError().getValue() == WPMLParseError.NO_ERROR && !templates.getTemplates().isEmpty()) {
                WaylineTemplate temp = templates.getTemplates().get(0);
                holder.tv_tower_name.setText(getTemplateName(temp));
                holder.tv_point_count.setText(String.valueOf(temp.getWaypointInfo().getWaypoints().size()));
                int photo = 0;

                for (WaylineActionGroup actionGroup : temp.getWaypointInfo().getActionGroups()) {
                    for (WaylineActionInfo action : actionGroup.getActions()) {
                        if (action.getActionType() == WaylineActionType.TAKE_PHOTO) {
                            photo++;
                            break;
                        }
                    }
                }
                holder.tv_shoot_point_count.setText(String.valueOf(photo));


                WaylineLocationCoordinate2D location = temp.getWaypointInfo().getWaypoints().get(0).getLocation();

                String name = KmzFileList.get(position).getName();
                TowerPointData towerPointData = new TowerPointData();
                towerPointData.setLineName(name.substring(0, name.lastIndexOf(".")));
                towerPointData.setTowerName("");
                towerPointData.setTowerLon(String.valueOf(location.getLongitude()));
                towerPointData.setTowerLat(String.valueOf(location.getLatitude()));

                kmzFileCallback.showMap(Collections.singletonList(towerPointData));

            } else {
                holder.tv_tower_name.setText("Template错误：" + templates.getError().getValue().value());
                holder.tv_point_count.setText("WayLines错误：" + templates.getError().getValue().value());
                holder.tv_shoot_point_count.setText("WayLines错误：" + templates.getError().getValue().value());
            }

        } else {
            holder.iv_point_file_expand.setImageResource(R.mipmap.ic_point_file_detail_expand);
            holder.ly_point_detail.setVisibility(View.GONE);
        }

        holder.cb_file_choose.setChecked(chooseArray[position]);
        holder.rl_item_point_file_detail.setSelected(chooseArray[position]);

        if (chooseMode) {
            holder.cb_file_choose.setVisibility(View.VISIBLE);
            holder.cb_file_choose.setOnCheckedChangeListener((buttonView, isChecked) -> {
                chooseArray[holder.getAdapterPosition()] = isChecked;
                holder.rl_item_point_file_detail.setSelected(isChecked);
            });
        } else {
            holder.cb_file_choose.setVisibility(View.GONE);
        }


        holder.iv_point_file_expand.setOnClickListener(v -> {
            expandIndex = expandIndex == holder.getAdapterPosition() ? -1 : holder.getAdapterPosition();
            if (expandIndex == -1) {
                kmzFileCallback.showMap(null);
            }
            notifyDataSetChanged();
        });

        holder.rl_item_point_file_detail.setOnLongClickListener(v -> {
            chooseMode = !chooseMode;
            if (kmzFileCallback != null) {
                kmzFileCallback.modeChange(chooseMode);
            }

            if (!chooseMode) {
                Arrays.fill(chooseArray, false);
            } else {
                chooseArray[holder.getAdapterPosition()] = chooseMode;
            }

            notifyDataSetChanged();
            return false;
        });
        holder.rl_item_point_file_detail.setOnClickListener(v -> {
            if (chooseMode) {
                holder.cb_file_choose.setChecked(!chooseArray[holder.getAdapterPosition()]);
            } else {
                holder.iv_point_file_expand.performClick();
            }
        });
    }

//    public List<FilePointData> getChosenFilePointDataList() {
//        if (chooseArray == null) {
//            return null;
//        }
//        List<FilePointData> FilePointDataList = new ArrayList<>();
//        for (int i = 0; i < chooseArray.length; i++) {
//            if (chooseArray[i]) {
//                FilePointDataList.addAll(filePointFolderDataList.get(i).dataList);
//            }
//        }
//        return FilePointDataList;
//    }

    @Override
    public int getItemCount() {
        return KmzFileList == null ? 0 : KmzFileList.size();
    }

    public void onDestroy() {
        if (KmzFileList != null) {
            KmzFileList.clear();
        }
        chooseArray = null;
        kmzFileCallback = null;
        mContext = null;
    }

    public void updateDatas(List<File> totalPointFileData) {
        KmzFileList.clear();
        if (totalPointFileData != null) {
            this.KmzFileList.addAll(totalPointFileData);
        }
        if (KmzFileList != null) {
            chooseArray = new boolean[KmzFileList.size()];
        } else {
            chooseArray = null;
        }
        expandIndex = 0;
        notifyDataSetChanged();
    }

    static class KmzFileManageHolder extends RecyclerView.ViewHolder {
        TextView tv_point_file_name;
        TextView tv_tower_name;
        TextView tv_point_count;
        ImageView iv_point_file_expand;
        LinearLayout ly_point_detail;
        TextView tv_shoot_point_count;
        LinearLayout rl_item_point_file_detail;
        CheckBox cb_file_choose;

        public KmzFileManageHolder(@NonNull View itemView) {
            super(itemView);
            ((TextView) itemView.findViewById(R.id.tv_file_title)).setText("航迹类型：");
            tv_point_file_name = itemView.findViewById(R.id.tv_point_file_name);
            tv_tower_name = itemView.findViewById(R.id.tv_tower_name);
            tv_point_count = itemView.findViewById(R.id.tv_point_count);
            iv_point_file_expand = itemView.findViewById(R.id.iv_point_file_expand);
            ly_point_detail = itemView.findViewById(R.id.ly_point_detail);
            tv_shoot_point_count = itemView.findViewById(R.id.tv_shoot_point_count);
            rl_item_point_file_detail = itemView.findViewById(R.id.rl_item_point_file_detail);
            cb_file_choose = itemView.findViewById(R.id.cb_file_choose);
        }
    }

    public interface KmzFileCallback {

        void showMap(List<TowerPointData> towerPointData);

        void modeChange(boolean b);

    }


    private String getTemplateName(WaylineTemplate template) {
        switch (template.getTemplateType()) {
            case WAYPOINT:
                return "自由航点";
            case MAPPING2D:
                return "建图航拍";
            case MAPPING3D:
                return "倾斜摄影";
            case MAPPINGSTRIP:
                return "航带";
            default:
                return "未知类型";
        }
    }

}
