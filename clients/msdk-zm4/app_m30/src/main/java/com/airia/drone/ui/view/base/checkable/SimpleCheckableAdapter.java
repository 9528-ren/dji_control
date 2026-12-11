package com.airia.drone.ui.view.base.checkable;

import android.content.Context;
import android.view.View;

import com.airia.drone.ui.view.base.util.ViewUtil;

import java.util.List;

public class SimpleCheckableAdapter<T> extends CheckableAdapter<T> {
    public SimpleCheckableAdapter(Context context, List<T> dataList) {
        super(context, dataList);
    }

    public SimpleCheckableAdapter(Context context, T[] dataArray) {
        super(context, dataArray);
    }

    @Override
    public View createView(int position) {
        CheckableItemWidget item = new CheckableItemWidget(mContext);
        item.setTitle(ViewUtil.nullToEmpty(parseT(getItem(position))));
        item.setMultiChoice(mItemStyle.isMultiChoice());
        item.setDarkMode(mItemStyle.isDarkMode());
        return item;
    }

    protected String parseT(T raw) {
        return String.valueOf(raw);
    }
}
