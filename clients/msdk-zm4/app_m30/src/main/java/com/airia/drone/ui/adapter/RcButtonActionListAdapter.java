package com.airia.drone.ui.adapter;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.airia.drone.R;
import com.airia.drone.core.AiriaRcButtonActionData;

import org.jetbrains.annotations.NotNull;

import java.util.List;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

public class RcButtonActionListAdapter extends
        RecyclerView.Adapter<RcButtonActionListAdapter.ButtonActionViewHolder> {

    public OnActionClickListener onActionClickListener;
    private List<AiriaRcButtonActionData.ActionData> dataList;
    private Context mContext;
    private int selectPosition;

    public RcButtonActionListAdapter(List<AiriaRcButtonActionData.ActionData> dataList, Context mContext) {
        this.dataList = dataList;
        this.mContext = mContext;
        this.selectPosition = -1;
    }

    @SuppressLint("NotifyDataSetChanged")
    public void refreshData(List<AiriaRcButtonActionData.ActionData> data, int selectPosition) {
        this.dataList = data;
        this.selectPosition = selectPosition;
        notifyDataSetChanged();
    }

    @NotNull
    @Override
    public ButtonActionViewHolder onCreateViewHolder(@NotNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext)
                .inflate(R.layout.item_rc_action_detail, parent, false);
        return new ButtonActionViewHolder(view);
    }

    @Override
    public void onViewRecycled(@NonNull @NotNull ButtonActionViewHolder holder) {
        super.onViewRecycled(holder);
    }

    @SuppressLint("SetTextI18n")
    @Override
    public void onBindViewHolder(@NonNull @NotNull ButtonActionViewHolder holder, @SuppressLint("RecyclerView") int position) {
        holder.tv_action_describe.setText(dataList.get(position).getActionDescribe());
        if (position == selectPosition) {
            holder.tv_action_describe.setTextColor(mContext.getResources().getColor(R.color.light_blue_A400));
        } else {
            holder.tv_action_describe.setTextColor(mContext.getResources().getColor(R.color.white));
        }
        holder.tv_action_describe.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onActionClickListener != null) {
                    onActionClickListener.onActionClick(dataList.get(position));
                }
            }
        });
    }

    @Override
    public int getItemCount() {
        return dataList == null ? 0 : dataList.size();
    }

    public void onDestroy() {
        if (dataList != null) {
            dataList.clear();
        }
        mContext = null;
    }

    public interface OnActionClickListener {
        void onActionClick(AiriaRcButtonActionData.ActionData actionData);
    }

    static class ButtonActionViewHolder extends RecyclerView.ViewHolder {

        TextView tv_action_describe;

        public ButtonActionViewHolder(@NonNull View itemView) {
            super(itemView);
            tv_action_describe = itemView.findViewById(R.id.tv_action_describe);
        }
    }

}
