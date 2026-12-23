package com.airia.drone.ui.adapter

import android.widget.EditText
import com.airia.drone.R
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.BaseViewHolder
import com.fczw.aipatrol.data.TowerPointData
import com.fczw.aipatrol.util.StringUtil


/**
 * Copyright：   Airia
 * Author:      JonXhnChn
 * Description: 出入塔高度设置apdater
 * History:     2024/7/5
 */
class TowerEnterExitSetAdapter : BaseQuickAdapter<TowerPointData, BaseViewHolder>(
    R.layout.item_tower_enter_exit_set
) {

    override fun convert(holder: BaseViewHolder, itemData: TowerPointData?) {
        val editText = holder.getView<EditText>(R.id.et_enter_exit_tower_height)
//        val maxHighest = itemData?.highestAlt ?: 0.0
        val shotPointMaxHighest = itemData?.shotPointHighestAlt ?: 0.0
        val noShotPointMaxHighest = itemData?.noShotPointHighestAlt ?: 0.0
        holder.setText(R.id.tv_tower_name, itemData?.name)
            .setText(
                R.id.tv_way_max_point_num,
                if (shotPointMaxHighest > 0) StringUtil.convertNum(shotPointMaxHighest) else "无"
            )
            .setText(
                R.id.tv_max_safe_point_num,
                if (noShotPointMaxHighest > 0) StringUtil.convertNum(noShotPointMaxHighest) else "无"
            )
        editText.setText(
            if ((itemData?.getSafeAlt()
                    ?: 0.0) > 0
            ) StringUtil.convertNum(
                itemData!!.getSafeAlt()
            ) else ""
        )
//        editText.setSelection(editText.text.toString().length)
//        val inputFilters = arrayOf(
//            EditNumDigitsInputFilter(999)
//        )
//        editText.filters = inputFilters

        editText.setOnFocusChangeListener { v, hasFocus ->
            if (!hasFocus) {

                val string = (v as EditText).text.toString()
                var last = shotPointMaxHighest

                if (string.isNotEmpty()) {
                    last = string.toDouble().coerceAtLeast(last)
                }

                itemData?.setSafeAlt(last)
                v.setText(StringUtil.convertNum(last))
            }
        }


        editText.setOnEditorActionListener { v, _, _ ->
//            if (actionId == EditorInfo.IME_ACTION_DONE) {

//                val imm =
//                    editText.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
//                imm!!.hideSoftInputFromWindow(editText.windowToken, 0)

//            }
            v.clearFocus()
            false
        }
        /* editText.addTextChangedListener(object : TextWatcher {
            var isShowTost = false
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (isShowTost) {
                    return
                }
                runCatching {
                    val input = s.toString()
                    if (input.isNotEmpty()) {
                        if (input.toDouble() < maxHighest) {
                            isShowTost = true
                            ToastUtils.setResultToToast(mContext.getString(R.string.input_limit_tips))*/
        /* editText.setText(StringUtil.convertNum(maxHighest))
                            editText.setSelection(editText.text.length)*/
        /*
                            isShowTost = false
                        }
                    }
                }
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })*/
    }
}