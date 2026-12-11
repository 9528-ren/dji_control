package com.airia.drone.ui.flightpath.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

@SuppressLint("NotifyDataSetChanged")
public class PointFileRouteAdapter extends RecyclerView.Adapter<PointFileRouteAdapter.PointFileRouteViewHolder> {

    private List<String> routeList = new ArrayList<>();

    private String first = null;
    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray;
    private PointFileRouteAdapterCallback pointFileRouteAdapterCallback;

    public PointFileRouteAdapter(List<String> dataList, Context mContext, PointFileRouteAdapterCallback adapterCallback) {
        this.routeList.add(first);
        if (dataList != null) {
            this.routeList.addAll(dataList);
        }
        this.mContext = mContext;
        if (routeList != null) {
            chooseArray = new boolean[routeList.size()];
        }
        pointFileRouteAdapterCallback = adapterCallback;
    }


    @NonNull
    @NotNull
    @Override
    public PointFileRouteViewHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_point_file_route, parent, false);
        return new PointFileRouteViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull @NotNull PointFileRouteViewHolder holder, int position) {
        if (routeList.get(holder.getAdapterPosition()) == null) {
            holder.iv_load_point_file.setVisibility(View.VISIBLE);
            holder.iv_point_file_folder.setVisibility(View.GONE);
            holder.tv_point_file_load.setText("文件导入");
            holder.iv_load_point_file.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (pointFileRouteAdapterCallback != null) {
                        pointFileRouteAdapterCallback.onAdd();
                    }
                }
            });
            holder.cb_file_choose.setVisibility(View.GONE);
            holder.rl_item_point_file_route_bg.setSelected(false);
        } else {
            holder.iv_load_point_file.setVisibility(View.INVISIBLE);
            holder.iv_point_file_folder.setVisibility(View.VISIBLE);
            holder.tv_point_file_load.setText(routeList.get(holder.getAdapterPosition()));
            if (chooseMode) {
                holder.cb_file_choose.setVisibility(View.VISIBLE);
                holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
                holder.rl_item_point_file_route_bg.setSelected(chooseArray[holder.getAdapterPosition()]);
                holder.cb_file_choose.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        chooseArray[holder.getAdapterPosition()] = isChecked;
                        holder.rl_item_point_file_route_bg.setSelected(isChecked);
                    }
                });
            } else {
                holder.cb_file_choose.setVisibility(View.GONE);
                holder.rl_item_point_file_route_bg.setSelected(false);
            }

            holder.rl_item_point_file_route_bg.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    chooseMode = !chooseMode;
                    if (pointFileRouteAdapterCallback != null) {
                        pointFileRouteAdapterCallback.modeChange(chooseMode);
                    }
                    chooseArray[holder.getAdapterPosition()] = chooseMode;
                    notifyDataSetChanged();
                    return false;
                }
            });
            holder.rl_item_point_file_route_bg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (chooseMode) {
                        chooseArray[holder.getAdapterPosition()] = !chooseArray[holder.getAdapterPosition()];
                    } else {
                        if (pointFileRouteAdapterCallback != null) {
                            pointFileRouteAdapterCallback.onClick(routeList.get(holder.getAdapterPosition()));
                        }
                    }
                    holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
                }
            });
        }
    }

    public List<String> getChosenRouteDatas() {
        if (chooseArray == null) {
            return null;
        }
        List<String> routeDataList = new ArrayList<>();
        for (int i = 0; i < chooseArray.length; i++) {
            if (chooseArray[i]) {
                routeDataList.add(routeList.get(i));
            }
        }
        return routeDataList;
    }

    @Override
    public int getItemCount() {
        return routeList == null ? 0 : routeList.size();
    }

    public void onDestroy() {
        if (routeList != null) {
            routeList.clear();
        }
        pointFileRouteAdapterCallback = null;
        mContext = null;
    }

    public void updateDatas(List<String> totalRouteData) {
        routeList.clear();
        routeList.add(first);
        if (totalRouteData != null) {
            this.routeList.addAll(totalRouteData);
        }
        if (routeList != null) {
            chooseArray = new boolean[routeList.size()];
        } else {
            chooseArray = null;
        }
        notifyDataSetChanged();
    }

    static class PointFileRouteViewHolder extends RecyclerView.ViewHolder {
        CheckBox cb_file_choose;
        TextView tv_point_file_load;
        ImageView iv_load_point_file;
        ImageView iv_point_file_folder;
        RelativeLayout rl_item_point_file_route_bg;

        public PointFileRouteViewHolder(@NonNull View itemView) {
            super(itemView);
            rl_item_point_file_route_bg = itemView.findViewById(R.id.rl_item_point_file_route_bg);
            cb_file_choose = itemView.findViewById(R.id.cb_file_choose);
            tv_point_file_load = itemView.findViewById(R.id.tv_point_file_load);
            iv_load_point_file = itemView.findViewById(R.id.iv_load_point_file);
            iv_point_file_folder = itemView.findViewById(R.id.iv_point_file_folder);
        }
    }

    public interface PointFileRouteAdapterCallback {
        void onAdd();

        void onClick(String name);

        void modeChange(boolean b);

    }
}
