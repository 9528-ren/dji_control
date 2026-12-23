package com.airia.drone.ui.adapter;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Point;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.TextViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;

import java.util.ArrayList;
import java.util.List;

/**
 * 杆塔名称网格列表数据适配器：自适应巡检启动任务前选择需要巡检的杆塔及确定杆塔巡检顺序
 *
 * @author 蒋庆意
 * @time 2024/7/1 13:52
 */
public class TowerGridListAdapter extends RecyclerView.Adapter<TowerGridListAdapter.CusViewHolder> {
    private static final String TAG = TowerGridListAdapter.class.getName();
    private static final int COLUMN_COUNT = 3;// 列数
    private Context context;
    private List<TowerItemBean> towerNames;// 杆塔名称列表

    private OnItemClickListener onItemClickListener;// 列表项点击监听器

    public TowerGridListAdapter(Context context, List<TowerItemBean> towerNames, OnItemClickListener onItemClickListener) {
        this.context = context;
        this.towerNames = towerNames;
        this.onItemClickListener = onItemClickListener;
    }

    @NonNull
    @Override
    public CusViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(context).inflate(R.layout.item_tower_select, parent, false);
        return new CusViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull CusViewHolder holder, int position) {
        // 数据加载
        holder.tvTowerName.setText(towerNames.get(position).towerName);
        // 多行显示时文本截取处理
        holder.tvTowerName.post(new Runnable() {
            @Override
            public void run() {
                ellipsize(holder.tvTowerName, holder.tvTowerName.getText().toString());
            }
        });
        if (towerNames.get(position).towerTaskIndex > 0) {
            holder.tvTowerIndex.setText(String.valueOf(towerNames.get(position).towerTaskIndex));
        } else {
            holder.tvTowerIndex.setText("");
        }
        /*分隔线显示控制*/
        dividerShow(holder, position);

        // 设置杆塔状态显示
        if (!towerNames.get(position).hasPoint) {
            // 无有效航点
            holder.itemView.setEnabled(false);
            holder.itemView.setAlpha(0.5f);
            holder.tvTowerName.setTextColor(context.getResources().getColor(R.color.grey_cfd0d3));
            holder.tvTowerName.setText(towerNames.get(position).towerName + " (无有效航点)");
        } else {
            // 有有效航点
            holder.itemView.setEnabled(true);
            holder.itemView.setAlpha(1.0f);
            if (towerNames.get(position).hasTakePhoto) {
                // 已巡检
                holder.tvTowerName.setTextColor(context.getResources().getColor(R.color.uxsdk_green_material_400));
            } else {
                // 未巡检
                holder.tvTowerName.setTextColor(Color.BLACK);
            }
            holder.tvTowerIndex.setTextColor(Color.BLACK);
        }

        // 点击响应
        holder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onItemClickListener != null && towerNames.get(position).hasPoint) {
                    onItemClickListener.onItemClick(v, holder.getAdapterPosition());
                }
            }
        });

    }

    /**
     * 分隔线显示控制
     *
     * @param holder
     * @param position
     */
    private void dividerShow(CusViewHolder holder, int position) {
        // 每行非最后一列都需要显示上分隔线+右分隔线
        if ((position + 1) % COLUMN_COUNT != 0) {
            holder.viewDividerTop.setVisibility(View.VISIBLE);
            holder.viewDividerRight.setVisibility(View.VISIBLE);
        } else {// 每行最后一列需要显示上分隔线、不显示右分隔线
            holder.viewDividerTop.setVisibility(View.VISIBLE);
            holder.viewDividerRight.setVisibility(View.INVISIBLE);
        }
        // 最后一行所有列需要显示下分隔线
        if ((position + COLUMN_COUNT) / getItemCount() >= 1) {
            holder.viewDividerBottom.setVisibility(View.VISIBLE);
        } else {
            holder.viewDividerBottom.setVisibility(View.INVISIBLE);
        }
        // 左分隔线默认不用显示
        holder.viewDividerLeft.setVisibility(View.INVISIBLE);
    }

    @Override
    public int getItemCount() {
        return towerNames == null ? 0 : towerNames.size();
    }

    public class CusViewHolder extends RecyclerView.ViewHolder {
        private TextView tvTowerName;// 杆塔名称
        private TextView tvTowerIndex;// 杆塔选中后的序号
        /*上下左右分隔线*/
        private View viewDividerTop, viewDividerBottom, viewDividerLeft, viewDividerRight;

        public CusViewHolder(@NonNull View itemView) {
            super(itemView);
            tvTowerName = itemView.findViewById(R.id.item_towerSelect_tv_towerName);
            tvTowerIndex = itemView.findViewById(R.id.item_towerSelect_tv_towerIndex);
            viewDividerTop = itemView.findViewById(R.id.item_towerSelect_view_divider_top);
            viewDividerBottom = itemView.findViewById(R.id.item_towerSelect_view_divider_bottom);
            viewDividerLeft = itemView.findViewById(R.id.item_towerSelect_view_divider_left);
            viewDividerRight = itemView.findViewById(R.id.item_towerSelect_view_divider_right);
        }
    }

    /**
     * 杆塔选项数据
     */
    public static class TowerItemBean {
        public String towerName;// 杆塔名称
        public String towerId;// 杆塔id
        /**
         * 杆塔类型：
         * 1——直线塔
         * 2——耐张塔（无开关）
         * 3——耐张塔（有开关）
         * 4——台区
         */
        public Integer towerType;
        public int towerTaskIndex;// 杆塔在工单任务中的执行序号
        public boolean hasTakePhoto;// 是否巡检过
        public boolean hasPoint = true;// 是否有有效航点


        public TowerItemBean(String towerName) {
            this.towerName = towerName;
            this.towerTaskIndex = 0;
        }

        public TowerItemBean(String towerName,boolean hasPoint) {
            this.towerName = towerName;
            this.towerTaskIndex = 0;
            this.hasPoint = hasPoint;
        }

        public TowerItemBean(String towerName, int towerTaskIndex) {
            this.towerName = towerName;
            this.towerTaskIndex = towerTaskIndex;
        }

        public TowerItemBean(String towerName, Integer towerType) {
            this.towerName = towerName;
            this.towerType = towerType;
        }

        public TowerItemBean(String towerName, String towerId, Integer towerType) {
            this.towerName = towerName;
            this.towerId = towerId;
            this.towerType = towerType;
        }
    }

    /**
     * 列表项点击监听器
     */
    public interface OnItemClickListener {
        void onItemClick(View view, int position);
    }

    private static final String ELLIPSIS_NORMAL = "\u2026"; // HORIZONTAL ELLIPSIS (…)

    /**
     * 文本多行的缩略显示控制
     *
     * @param textView
     * @param content
     */
    public static void ellipsize(TextView textView, String content) {
        TextUtils.TruncateAt ellipsize = textView.getEllipsize();
        if (ellipsize != TextUtils.TruncateAt.START && ellipsize != TextUtils.TruncateAt.MIDDLE) { // 只处理start和middle的截断
            textView.setText(content);
            return;
        }

        int maxLine = TextViewCompat.getMaxLines(textView);
        int availableWidth = textView.getWidth() - textView.getPaddingLeft() - textView.getPaddingRight();
        if (maxLine < 2) { // 单行，或没做行数限制
            textView.setText(content);
        } else {
            List<Point> linesStart = getLineStartAndEnd(textView.getPaint(), content, availableWidth);
            if (linesStart.size() <= maxLine) { // 行数没有超过限制，不做处理
                textView.setText(content);
                return;
            }

            if (ellipsize == TextUtils.TruncateAt.START) {
                int start = linesStart.get(linesStart.size() - maxLine).x;
                start = Math.max(start + ELLIPSIS_NORMAL.length(), 0);
                String substring = content.substring(start);
                // 裁剪文字，直到在行数范围内可显示
                while (getLayout(textView.getPaint(), ELLIPSIS_NORMAL + substring, availableWidth).getLineCount() > maxLine) {
                    int firstSpace = substring.indexOf(' '); // 空白字符
                    if (firstSpace == -1) {
                        substring = substring.substring(1);
                    } else {
                        substring = substring.substring(firstSpace + 1);
                    }
                }
                textView.setText(ELLIPSIS_NORMAL + substring);
            } else { // middle
                int middleLineStart = (maxLine - 1) / 2;
                Point point = linesStart.get(middleLineStart);
                int startEllipsize = point.y - ELLIPSIS_NORMAL.length();// 在中间行的末尾追加省略号
                final String substringStart = content.substring(0, startEllipsize); // 省略号前面的文字

                int middleLineEnd = linesStart.size() - (maxLine - (maxLine - 1) / 2 - 1);
                Point pointEnd = linesStart.get(middleLineEnd);
                String substringEnd = content.substring(pointEnd.x);
                // 裁剪省略号后面的文字，直到整体在行数范围内可显示
                while (getLayout(textView.getPaint(), substringStart + ELLIPSIS_NORMAL + substringEnd, availableWidth).getLineCount() > maxLine) {
                    int firstSpace = substringEnd.indexOf(' '); // 空白字符
                    if (firstSpace == -1) {
                        substringEnd = substringEnd.substring(1);
                    } else {
                        substringEnd = substringEnd.substring(firstSpace + 1);
                    }
                }
                textView.setText(substringStart + ELLIPSIS_NORMAL + substringEnd);
            }
        }
    }

    /**
     * 计算每一行的开始字符位置和结束字符位置
     *
     * @return List.size()为总行数．point.x 为当前行的开始字符位置， point.y 为当前行的结束字符位置
     */
    private static List<Point> getLineStartAndEnd(TextPaint tp, CharSequence cs, int lineWidth) {
        // StaticLayout是android中处理文字换行的一个工具类，StaticLayout已经实现了文本绘制换行处理
        StaticLayout layout = new StaticLayout(cs, tp, lineWidth, Layout.Alignment.ALIGN_NORMAL,
                1.0f, 0.0f, true);
        int count = layout.getLineCount();
        List<Point> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new Point(layout.getLineStart(i), layout.getLineEnd(i)));
        }
        return list;
    }

    private static Layout getLayout(TextPaint tp, CharSequence cs, int lineWidth) {
        StaticLayout layout = new StaticLayout(cs, tp, lineWidth, Layout.Alignment.ALIGN_NORMAL,
                1.0f, 0.0f, true);
        return layout;
    }

}
