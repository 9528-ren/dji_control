package com.airia.drone.ui.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.fczw.aipatrol.autopilot.LineParamData;

import java.util.ArrayList;
import java.util.List;

public class ChooseLineListView extends RecyclerView {
    private ChooseLineAdapter mAdapter;

    public ChooseLineListView(Context context) {
        super(context);
        init();
    }

    public ChooseLineListView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ChooseLineListView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    public void setData(List<LineParamData.LineTowerData> dataList) {
        mAdapter.updateData(dataList);
    }

    public @NonNull List<LineParamData.LineTowerData> getSelectedData() {
        return mAdapter.getSelectData();
    }

    private void init() {
        setLayoutManager(new LinearLayoutManager(getContext()));
        mAdapter = new ChooseLineAdapter(getContext(), R.layout.item_choose_line);
        setAdapter(mAdapter);
    }

    public static class ChooseLineAdapter extends Adapter<ChooseLineAdapter.ViewHolder> {
        private List<LineParamData.LineTowerData> data;
        private Context context;
        private int layoutId;

        private List<LineParamData.LineTowerData> selectData;

        public ChooseLineAdapter(Context context, int layoutId) {
            this.context = context;
            this.data = new ArrayList<>();
            this.selectData = new ArrayList<>();
            this.layoutId = layoutId;
        }

        public void updateData(List<LineParamData.LineTowerData> data) {
            this.data.clear();
            this.data.addAll(data);
            notifyDataSetChanged();
        }

        public List<LineParamData.LineTowerData> getSelectData() {
            return selectData;
        }

        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(context).inflate(layoutId, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(final ViewHolder holder, final int position) {
            LineParamData.LineTowerData item = data.get(position);
            String lineName = item.getLineName() + item.getTowerName();
            holder.itemChooseLineName.setText(lineName);
            holder.itemChooseTowerAlt.setText(item.getTowerAbsolutAlt());

            boolean checked = proNoUi(holder, item);
            holder.itemChooseLineCheckBox.setChecked(checked);

            holder.item.setOnClickListener(v -> {
                boolean checkedNow = holder.itemChooseLineCheckBox.isChecked();
                if (checkedNow) {
                    // 重新排序
                    if (removeItem(item)) {
                        notifyDataSetChanged();
                    }
                } else {
                    // 显示序号
                    addNext(item);
                    proNoUi(holder, item);
                }
                holder.itemChooseLineCheckBox.setChecked(!checkedNow);
            });
        }

        private boolean proNoUi(ViewHolder holder, LineParamData.LineTowerData item) {
            int no = getItemNo(item);
            if (no == -1) {
                holder.itemChooseLineNo.setVisibility(View.INVISIBLE);
                return false;
            } else {
                holder.itemChooseLineNo.setText(String.valueOf(no));
                holder.itemChooseLineNo.setVisibility(View.VISIBLE);
                return true;
            }
        }

        private boolean removeItem(LineParamData.LineTowerData item) {
            return selectData.remove(item);
        }

        private void addNext(LineParamData.LineTowerData item) {
            selectData.add(item);
        }

        private int getItemNo(LineParamData.LineTowerData item) {
            int index = selectData.indexOf(item);
            if (index != -1) {
                index++;
            }
            return index;
        }


        @Override
        public int getItemCount() {
            return data.size();
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            private CheckBox itemChooseLineCheckBox;
            private TextView itemChooseLineName;
            private TextView itemChooseTowerAlt;
            private TextView itemChooseLineNo;
            private View item;

            public ViewHolder(View view) {
                super(view);
                item = view;
                itemChooseLineCheckBox = view.findViewById(R.id.item_choose_line_checkbox);
                itemChooseLineName = view.findViewById(R.id.item_choose_line_name);
                itemChooseLineNo = view.findViewById(R.id.item_choose_line_no);
                itemChooseTowerAlt = view.findViewById(R.id.item_choose_tower_alt);
            }
        }
    }
}
