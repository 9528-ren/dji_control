package com.airia.drone.ui.jingxihua.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.ui.flightpath.data.ChooseTowerPointDataBean;
import com.fczw.aipatrol.data.TowerPointData;
import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

public class ChooseFlyWaypointsView extends RecyclerView {
    private ChooseLineAdapter mAdapter;
    private final List<Integer> selectFlyWaypoints = new ArrayList<>();
    private static final String TAG = "Patrol@ChooseFlyWaypointsView";

    public ChooseFlyWaypointsView(Context context) {
        super(context);
        init();
    }

    public ChooseFlyWaypointsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ChooseFlyWaypointsView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private float startX = 0;

    @Override
    public boolean dispatchTouchEvent(final MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                selectFlyWaypoints.clear();
                break;
            case MotionEvent.ACTION_UP:
                selectFlyWaypoints.clear();
                break;
            case MotionEvent.ACTION_MOVE:
                View moveV = findChildViewUnder(event.getX(), event.getY());
                if (moveV != null && (event.getX() - startX < moveV.getWidth() / 3f)) {
                    break;
                }
                if (moveV != null && !selectFlyWaypoints.contains((Integer) moveV.getTag())) {
                    Log.d(TAG, "ACTION_MOVE getId=" + moveV.getTag());
                    Integer index = (Integer) moveV.getTag();
                    selectFlyWaypoints.add(index);
                    mAdapter.selectedPic(null, mAdapter.data.get(index), index);
                }
                break;

        }
        return super.dispatchTouchEvent(event);
    }

    public void setData(List<ChooseTowerPointDataBean> dataList) {
        mAdapter.updateData(dataList);
    }

    public @NonNull
    List<TowerPointData> getSelectedData() {
        List<TowerPointData> towerPointDataList = new ArrayList<>(mAdapter.getSelectData());
        for (int i = 0; i < towerPointDataList.size(); i++) {
            TowerPointData towerPointData = towerPointDataList.get(i);
            Log.i(TAG, "getSelectedData :" + towerPointData.getName());
        }
        return mAdapter.getSelectData();
    }

    private void init() {
        setLayoutManager(new GridLayoutManager(getContext(), 4));
        mAdapter = new ChooseLineAdapter(getContext(), R.layout.item_choose_fly_waypoints);
        setAdapter(mAdapter);
    }

    public void setOnItemClickListener(ChooseLineAdapter.OnItemClickListener clickListener) {
        mAdapter.setOnClickListener(clickListener);
    }

    @SuppressLint("NotifyDataSetChanged")
    public void setChooseArrayAll(boolean isChecked) {
        Log.i(TAG, "setChooseArrayAll :" + isChecked);
        if (mAdapter != null) {
            mAdapter.setChooseArrayAll(isChecked);
            mAdapter.notifyDataSetChanged();
        }
    }

    public static class ChooseLineAdapter extends Adapter<ChooseLineAdapter.GridViewHolder> {
        private List<ChooseTowerPointDataBean> data;
        private Context context;
        private int layoutId;

        private List<ChooseTowerPointDataBean> selectData;
        protected OnItemClickListener mOnClickListener;

        public interface OnItemClickListener {
            void onItemClick(View view, int position);
        }

        public ChooseLineAdapter(Context context, int layoutId) {
            this.context = context;
            this.data = new ArrayList<>();
            this.selectData = new ArrayList<>();
            this.layoutId = layoutId;
        }

        @SuppressLint("NotifyDataSetChanged")
        public void updateData(List<ChooseTowerPointDataBean> data) {
            this.data.clear();
            this.data.addAll(data);
            notifyDataSetChanged();
        }

        @SuppressLint("NotifyDataSetChanged")
        public void setChooseArrayAll(boolean isChose) {
            selectData.clear();
            if (isChose) {
                for (int i = 0; i < data.size(); i++) {
                    selectData.add(data.get(i));
                    selectData.get(i).selectPosition = selectData.size();
                }
            }
            notifyDataSetChanged();
            if (mOnClickListener != null) { // 回调，页面需要展示选择的个数
                mOnClickListener.onItemClick(null, -1);
            }
        }

        public List<TowerPointData> getSelectData() {
            List<TowerPointData> towerPointDataList = new ArrayList<>();
            for (int i = 0; i < selectData.size(); i++) {
                towerPointDataList.add(selectData.get(i).towerPointData);
            }
            Log.i(TAG, "getSelectData :" + towerPointDataList.size());
            return towerPointDataList;
        }

        @NonNull
        @Override
        public GridViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(context).inflate(layoutId, parent, false);
            return new GridViewHolder(view);
        }

        @SuppressLint("NotifyDataSetChanged")
        @Override
        public void onBindViewHolder(final GridViewHolder holder, final int position) {
            ChooseTowerPointDataBean item = data.get(position);
            String prefix = item.towerPointData.getFolderPrefix();
            String distance = item.towerPointData.distanceFromDrone();
            String lineName = item.towerPointData.getName() + (TextUtils.isEmpty(prefix) ? "" : "(" + prefix + ")") + distance;
            holder.itemChooseLineTowerName.setText(lineName);
            item.position = holder.getAdapterPosition();
            holder.itemView.setTag(position);
            notifyCheckChanged(holder, item);
            /*点击监听*/
            setSelectOnClickListener(holder.selectView, item, holder.getAdapterPosition());
            setOnItemClickListener(holder.mCardView, item, holder.getAdapterPosition());
        }

        /**
         * 选择按钮更新
         *
         * @param viewHolder               GridViewHolder
         * @param chooseTowerPointDataBean ImageFolderBean
         */
        private void notifyCheckChanged(GridViewHolder viewHolder, ChooseTowerPointDataBean chooseTowerPointDataBean) {
            if (selectData.contains(chooseTowerPointDataBean)) { // 当已选列表里包括当前item时，选择状态为已选，并显示在选择列表里的位置
                viewHolder.checked.setEnabled(true);
                viewHolder.checked.setText(String.valueOf(chooseTowerPointDataBean.selectPosition));
            } else {
                viewHolder.checked.setEnabled(false);
                viewHolder.checked.setText("");
            }
        }

        /**
         * 选择按钮点击监听
         *
         * @param view                     点击view
         * @param chooseTowerPointDataBean 对应的实体类
         * @param position                 点击位置
         */
        private void setSelectOnClickListener(View view, final ChooseTowerPointDataBean chooseTowerPointDataBean, final int position) {
            View.OnClickListener listener = v -> selectedPic(v, chooseTowerPointDataBean, position);
            view.setOnClickListener(listener);
        }

        /**
         * item点击监听，多选时查看大图，单选时返回选择图片
         *
         * @param view     点击view
         * @param position 点击位置
         */
        private void setOnItemClickListener(View view, final ChooseTowerPointDataBean chooseTowerPointDataBean, final int position) {
            View.OnClickListener listener = v -> {
                selectedPic(v, chooseTowerPointDataBean, position);
                if (mOnClickListener != null) {
                    mOnClickListener.onItemClick(v, position);
                }
            };
            view.setOnClickListener(listener);
        }

        public void selectedPic(View v, ChooseTowerPointDataBean chooseTowerPointDataBean, int position) {
            if (selectData.contains(chooseTowerPointDataBean)) { // 点击的item为已选过的航迹文件时，删除
                Log.i(TAG, "selectedPic 取消勾选了:" + chooseTowerPointDataBean.towerPointData.getName());
                selectData.remove(chooseTowerPointDataBean);
                subSelectPosition();
            } else { // 不在选择列表里，添加
                Log.i(TAG, "selectedPic 增加勾选了:" + chooseTowerPointDataBean.towerPointData.getName());
                selectData.add(chooseTowerPointDataBean);
                chooseTowerPointDataBean.selectPosition = selectData.size();
            }

            // 通知点击项发生了改变
            notifyItemChanged(position);

            if (mOnClickListener != null) { // 回调，页面需要展示选择的个数
                mOnClickListener.onItemClick(v, -1);
            }
        }

        /**
         * 更新选择的顺序
         */
        private void subSelectPosition() {
            for (int index = 0, len = selectData.size(); index < len; index++) {
                ChooseTowerPointDataBean chooseTowerPointDataBean = selectData.get(index);
                chooseTowerPointDataBean.selectPosition = index + 1;
                notifyItemChanged(chooseTowerPointDataBean.position);
            }
        }

        public void setOnClickListener(OnItemClickListener onClickListener) {
            this.mOnClickListener = onClickListener;
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        private static class GridViewHolder extends RecyclerView.ViewHolder {
            public View containerView;
            public View itemView;
            public TextView checked;
            public TextView selectView;
            public CardView mCardView;
            public TextView itemChooseLineTowerName;

            public GridViewHolder(View convertView) {
                super(convertView);
                itemView = convertView;
                containerView = convertView.findViewById(R.id.main_frame_layout);
                itemChooseLineTowerName = convertView.findViewById(R.id.item_choose_line_tower_name);
                checked = convertView.findViewById(R.id.tv_select);
                mCardView = convertView.findViewById(R.id.card_view);
                selectView = convertView.findViewById(R.id.tv_select_v);
            }
        }
    }
}
