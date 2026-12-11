package com.airia.drone.ui.adapter;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.bumptech.glide.Glide;
import com.fczw.aipatrol.data.PointSimpleData;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PointDetailListAdapter extends RecyclerView.Adapter<PointDetailListAdapter.PointViewHolder> {


    private List<PointSimpleData> dataList;

    private List<TextWatcher> watchers = new ArrayList<>();


    private Context mContext;

    private boolean chooseMode = false;

    private boolean[] chooseArray;

    private AlertDialog alertDialog;

    private boolean isPd = true;

    private int towerType = 0, pointType = 0;

    public PointDetailListAdapter(List<PointSimpleData> dataList, Context mContext, boolean isPd, int towerType, int pointType) {
        this.dataList = dataList;
        this.mContext = mContext;
        if (dataList != null && !dataList.isEmpty()) {
            chooseArray = new boolean[dataList.size()];
        }
        this.isPd = isPd;
        this.towerType = towerType;
        this.pointType = pointType;
    }

    public void refreshTowerType(int towerType) {
        this.towerType = towerType;
        notifyDataSetChanged();
    }


    @NonNull
    @NotNull
    @Override
    public PointViewHolder onCreateViewHolder(@NonNull @NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.item_tower_point_detail, parent, false);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                view.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return new PointViewHolder(view);
    }

    @Override
    public void onViewRecycled(@NonNull @NotNull PointViewHolder holder) {
        super.onViewRecycled(holder);
        for (TextWatcher textWatcher : watchers) {
            holder.edittext_point_name.removeTextChangedListener(textWatcher);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull @NotNull PointViewHolder holder, @SuppressLint("RecyclerView") int position) {
        if (dataList.get(position).getShoot()) {
            String preViewPath = dataList.get(position).getRecordPhotoPreviewPath() != null ? dataList.get(position).getRecordPhotoPreviewPath() : (dataList.get(position).getShotPointPack() != null ? dataList.get(position).getShotPointPack().ApreviewFile : null);
            Glide.with(mContext)
                    .load(preViewPath)
                    .error(mContext.getDrawable((R.mipmap.ic_no_photo)))
                    .centerCrop()
                    .placeholder(R.color.bg_blue)
                    .into(holder.imageview_point_photo);
            holder.imageview_point_photo.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mPhotoDetailClickListener != null && preViewPath != null) {
                        mPhotoDetailClickListener.onPhotoDetailClick(buildPhotoList(preViewPath), position);
                    }
                }
            });
            holder.tv_name_choose.setVisibility(View.VISIBLE);
            holder.tv_name_choose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        if (alertDialog != null && alertDialog.isShowing()) {
                            alertDialog.dismiss();
                        }
                        String[] deviceNames = mContext.getResources().getStringArray(isPd ? (pointType == 1 ? R.array.settings_list_seven_point_names : R.array.settings_list_six_point_names)
                                : (towerType == 1 ? R.array.settings_list_shudian_zx_point_names :
                                (towerType == 2 ? R.array.settings_list_shudian_nzwtx_point_names :
                                        (towerType == 3 ? R.array.settings_list_shudian_nzdtx_point_names :
                                                R.array.settings_list_shudian_point_names))));
                        int choiceId = -1;
                        for (int i = 0; i < deviceNames.length; i++) {
                            if (deviceNames[i].equals(dataList.get(position).getDevicePartName())) {
                                choiceId = i;
                                break;
                            }
                        }
                        alertDialog = new AlertDialog.Builder(mContext)
                                .setSingleChoiceItems(deviceNames, choiceId,
                                        new DialogInterface.OnClickListener() {
                                            @Override
                                            public void onClick(DialogInterface dialog, int which) {
                                                holder.edittext_point_name.setText(deviceNames[which]);
                                                dataList.get(position).setDevicePartName(deviceNames[which]);
                                                alertDialog.dismiss();
                                            }
                                        }).setCancelable(true).show();
                    } catch (Exception e) {
                        e.printStackTrace();
                        Log.printErrStackTrace("PointRecorder", e, "从列表中修改设备名称失败");
                    }
                }
            });
            holder.edittext_point_name.setVisibility(View.VISIBLE);
            holder.edittext_point_name.setText(dataList.get(position).getDevicePartName());
            TextWatcher textWatcher = new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {

                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {

                }

                @Override
                public void afterTextChanged(Editable s) {
                    if (TextUtils.isEmpty(s.toString())) {
                        return;
                    }
                    dataList.get(position).setDevicePartName(s.toString());
                }
            };
            watchers.add(textWatcher);
            holder.edittext_point_name.addTextChangedListener(textWatcher);
            holder.textview_safe_point.setVisibility(View.INVISIBLE);
        } else {
            Glide.with(mContext)
                    .load(R.mipmap.ic_no_photo)
                    .centerCrop()
                    .placeholder(R.color.bg_blue)
                    .into(holder.imageview_point_photo);
            holder.edittext_point_name.setVisibility(View.GONE);
            holder.tv_name_choose.setVisibility(View.GONE);
            holder.textview_safe_point.setVisibility(View.VISIBLE);
            holder.textview_safe_point.setText("安全点");
        }

        holder.tv_point_number.setText(Integer.toString(position + 1));
        holder.tv_point_alt.setText(String.format(Locale.CHINESE, "%.2f", dataList.get(position).getAlt()));
        holder.tv_point_lat.setText(String.format(Locale.CHINESE, "%.7f", dataList.get(position).getLat()));
        holder.tv_point_lon.setText(String.format(Locale.CHINESE, "%.7f", dataList.get(position).getLon()));
        holder.tv_point_delete.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Log.e("PointRecorder", "onLongClick: 删除了点位"
                        + GsonUtil.getJsonString(dataList.get(position)));
                dataList.remove(position);
                notifyDataSetChanged();
                return false;
            }
        });
        holder.tv_point_delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ToastUtils.setResultToToast("请长按删除按钮来删除这个记录航点");
            }
        });
    }

    private PhotoDetailClickListener mPhotoDetailClickListener;

    public interface PhotoDetailClickListener {
        void onPhotoDetailClick(ArrayList<String> photoList, int index);
    }

    public void setPhotoDetailClickListener(PhotoDetailClickListener listener) {
        this.mPhotoDetailClickListener = listener;
    }

    private ArrayList<String> buildPhotoList(String preViewPath) {
        ArrayList<String> resList = new ArrayList<>();
        resList.add(preViewPath);
        return resList;
    }

    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    public void onDestroy() {
        if (dataList != null) {
            dataList.clear();
        }
        watchers.clear();
        mContext = null;
        if (alertDialog != null && alertDialog.isShowing()) {
            alertDialog.dismiss();
        }
    }


    class PointViewHolder extends RecyclerView.ViewHolder {

        ImageView imageview_point_photo;
        TextView tv_point_number, tv_point_lat, tv_point_lon, tv_point_alt,
                textview_safe_point, tv_point_delete, tv_name_choose;
        EditText edittext_point_name;


        public PointViewHolder(@NonNull View itemView) {
            super(itemView);
            imageview_point_photo = itemView.findViewById(R.id.imageview_point_photo);
            tv_point_number = itemView.findViewById(R.id.tv_point_number);
            tv_point_lat = itemView.findViewById(R.id.tv_point_lat);
            tv_point_lon = itemView.findViewById(R.id.tv_point_lon);
            tv_point_alt = itemView.findViewById(R.id.tv_point_alt);
            textview_safe_point = itemView.findViewById(R.id.textview_safe_point);
            tv_point_delete = itemView.findViewById(R.id.tv_point_delete);
            edittext_point_name = itemView.findViewById(R.id.edittext_point_name);
            tv_name_choose = itemView.findViewById(R.id.tv_name_choose);
        }
    }

}
