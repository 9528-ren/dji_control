package com.airia.drone.ui.flightpath.adapter;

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
import com.amap.api.maps.AMap;
import com.amap.api.maps.CameraUpdateFactory;
import com.amap.api.maps.TextureMapView;
import com.amap.api.maps.model.BitmapDescriptorFactory;
import com.amap.api.maps.model.LatLng;
import com.amap.api.maps.model.Marker;
import com.amap.api.maps.model.MarkerOptions;
import com.amap.api.maps.model.PolylineOptions;
import com.fczw.aipatrol.data.FilePointData;
import com.tencent.mars.xlog.Log;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class PointFileMapAdapter extends RecyclerView.Adapter<PointFileMapAdapter.PointFileMapViewHolder> {

    private List<FilePointData> filePointDataList = new ArrayList<>();
    private List<TextureMapView> mapViews = new ArrayList();

    private FilePointData first = new FilePointData(null);
    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray;
    private PointFileMapAdapterCallback pointFileMapAdapterCallback;

    public PointFileMapAdapter(List<FilePointData> dataList, Context mContext, PointFileMapAdapterCallback adapterCallback) {
        this.filePointDataList.add(first);
        if (dataList != null) {
            this.filePointDataList.addAll(dataList);
        }
        this.mContext = mContext;
        if (filePointDataList != null) {
            chooseArray = new boolean[filePointDataList.size()];
        }
        pointFileMapAdapterCallback = adapterCallback;
    }


    @NonNull
    @NotNull
    @Override
    public PointFileMapViewHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_point_file_map, parent, false);
        PointFileMapViewHolder pointFileMapViewHolder = new PointFileMapViewHolder(view);
        pointFileMapViewHolder.TextureMapView_point_file.onCreate(null);
        mapViews.add(pointFileMapViewHolder.TextureMapView_point_file);
        return pointFileMapViewHolder;
    }

    @Override
    public void onBindViewHolder(@NonNull @NotNull PointFileMapViewHolder holder, int position) {
        if (filePointDataList.get(holder.getAdapterPosition()).pointFilePath == null) {
            holder.rl_load_point_file.setVisibility(View.VISIBLE);
            holder.TextureMapView_point_file.setVisibility(View.GONE);
            holder.tv_map_hint.setVisibility(View.GONE);
            holder.tv_point_file_load.setText("文件导入");
            holder.tv_point_file_description.setText("支持trl、kml、json格式 ");
            holder.rl_load_point_file.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (pointFileMapAdapterCallback != null) {
                        pointFileMapAdapterCallback.onAdd();
                    }
                }
            });
            holder.cb_file_choose.setVisibility(View.GONE);
            holder.rl_item_point_file_map_bg.setSelected(false);
        } else {
            holder.rl_load_point_file.setVisibility(View.GONE);
            holder.TextureMapView_point_file.setVisibility(View.VISIBLE);
            holder.tv_map_hint.setVisibility(View.VISIBLE);
            holder.tv_point_file_load.setText(filePointDataList.get(holder.getAdapterPosition()).getNamesDescription());
            holder.tv_point_file_description.setText(filePointDataList.get(holder.getAdapterPosition()).createdTime);
            holder.tv_point_file_position.setText(filePointDataList.get(holder.getAdapterPosition()).towerLocation);
            try {
                AMap aMap = holder.TextureMapView_point_file.getMap();
                aMap.clear();
                addPolyline(aMap, filePointDataList.get(holder.getAdapterPosition()).towerLatLngs);
            } catch (Exception e) {
                e.printStackTrace();
            }
            if (chooseMode) {
                holder.cb_file_choose.setVisibility(View.VISIBLE);
                holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
                holder.rl_item_point_file_map_bg.setSelected(chooseArray[holder.getAdapterPosition()]);
                holder.cb_file_choose.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        chooseArray[holder.getAdapterPosition()] = isChecked;
                        holder.rl_item_point_file_map_bg.setSelected(isChecked);
                    }
                });
            } else {
                holder.cb_file_choose.setVisibility(View.GONE);
                holder.rl_item_point_file_map_bg.setSelected(false);
            }

            holder.rl_item_point_file_map_bg.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    chooseMode = !chooseMode;
                    if (pointFileMapAdapterCallback != null) {
                        pointFileMapAdapterCallback.modeChange(chooseMode);
                    }
                    chooseArray[holder.getAdapterPosition()] = chooseMode;
                    notifyDataSetChanged();
                    return false;
                }
            });
            holder.rl_item_point_file_map_bg.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (chooseMode) {
                        chooseArray[holder.getAdapterPosition()] = !chooseArray[holder.getAdapterPosition()];
                    }
                    holder.cb_file_choose.setChecked(chooseArray[holder.getAdapterPosition()]);
                }
            });
        }
    }

    private void addPolyline(AMap map, List<LatLng> polylinePoints) {
        if (polylinePoints != null && polylinePoints.size() > 0) {
            for (LatLng polylinePoint : polylinePoints) {
                Marker marker = map.addMarker(new MarkerOptions().position(polylinePoint)
                        .icon(BitmapDescriptorFactory.fromResource(R.mipmap.icon_map_tower_blue_sd)));
                marker.setVisible(true);
            }
            if (polylinePoints.size() > 1) {
                map.addPolyline((new PolylineOptions())
                        .addAll(polylinePoints)
                        .width(10));
            }
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(polylinePoints.get(0), 15));
        }
    }


    public List<FilePointData> getChosedFilePointDatas() {
        if (chooseArray == null) {
            return null;
        }
        List<FilePointData> FilePointDataList = new ArrayList<>();
        for (int i = 0; i < chooseArray.length; i++) {
            if (chooseArray[i]) {
                FilePointDataList.add(filePointDataList.get(i));
            }
        }
        return FilePointDataList;
    }

    @Override
    public int getItemCount() {
        return filePointDataList == null ? 0 : filePointDataList.size();
    }

    public void onDestroy() {
        if (filePointDataList != null) {
            filePointDataList.clear();
        }
        pointFileMapAdapterCallback = null;
        mContext = null;
        for (TextureMapView mapView : mapViews) {
            Log.i("SHIXIN", "onDestroy : 销毁地图");
            mapView.onDestroy();
        }
        mapViews.clear();
    }

    public void updateDatas(List<FilePointData> totalPointFileData) {
        filePointDataList.clear();
        filePointDataList.add(first);
        if (totalPointFileData != null) {
            this.filePointDataList.addAll(totalPointFileData);
        }
        if (filePointDataList != null) {
            chooseArray = new boolean[filePointDataList.size()];
        } else {
            chooseArray = null;
        }
        notifyDataSetChanged();
    }

    class PointFileMapViewHolder extends RecyclerView.ViewHolder {
        CheckBox cb_file_choose;
        TextView tv_point_file_description;
        TextView tv_point_file_load;
        TextView tv_map_hint;
        ImageView rl_load_point_file;
        TextureMapView TextureMapView_point_file;
        RelativeLayout rl_item_point_file_map_bg;
        TextView tv_point_file_position;


        public PointFileMapViewHolder(@NonNull View itemView) {
            super(itemView);
            rl_item_point_file_map_bg = itemView.findViewById(R.id.rl_item_point_file_map_bg);
            cb_file_choose = itemView.findViewById(R.id.cb_file_choose);
            tv_point_file_description = itemView.findViewById(R.id.tv_point_file_description);
            tv_point_file_load = itemView.findViewById(R.id.tv_point_file_load);
            tv_map_hint = itemView.findViewById(R.id.tv_map_hint);
            rl_load_point_file = itemView.findViewById(R.id.rl_load_point_file);
            TextureMapView_point_file = itemView.findViewById(R.id.TextureMapView_point_file);
            tv_point_file_position = itemView.findViewById(R.id.tv_point_file_position);
        }
    }

    public interface PointFileMapAdapterCallback {
        void onAdd();

        void modeChange(boolean b);

    }
}
