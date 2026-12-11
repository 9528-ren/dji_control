import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.RecyclerView.ItemDecoration
import com.airia.drone.R
import kotlin.math.ceil

/**
 * 通用gridItemDecoration
 *
 * @constructor
 *
 * @param context
 * @param drawableId
 */
class GridItemDecoration(context: Context?, drawableId: Int = R.drawable.shape_rectangle_solid_gray_aaa) : ItemDecoration() {
    private val mDivider: Drawable?

    init {
        mDivider = ContextCompat.getDrawable(context!!, drawableId)
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        drawHorizontalDividers(canvas, parent)
        drawVerticalDividers(canvas, parent)
    }

    /**
     * 水平线绘制
     *
     * @param canvas
     * @param parent
     */
    private fun drawHorizontalDividers(canvas: Canvas, parent: RecyclerView) {
        val childCount = parent.childCount
        for (i in 0 until childCount) {
            val child = parent.getChildAt(i)
            val params = child.layoutParams as RecyclerView.LayoutParams
            val left = child.left - params.leftMargin
            val right = child.right + params.rightMargin + mDivider!!.intrinsicWidth
            val top = child.bottom + params.bottomMargin
            val bottom = top + mDivider.intrinsicHeight
            mDivider.setBounds(left, top, right, bottom)
            mDivider.draw(canvas)
        }
    }

    /**
     * 垂直线绘制
     *
     * @param canvas
     * @param parent
     */
    private fun drawVerticalDividers(canvas: Canvas, parent: RecyclerView) {
        val childCount = parent.childCount
        for (i in 0 until childCount) {
            val child = parent.getChildAt(i)
            val params = child.layoutParams as RecyclerView.LayoutParams
            val top = child.top - params.topMargin
            val bottom = child.bottom + params.bottomMargin + mDivider!!.intrinsicHeight
            val left = child.right + params.rightMargin
            val right = left + mDivider.intrinsicWidth
            mDivider.setBounds(left, top, right, bottom)
            mDivider.draw(canvas)
        }
    }

    override fun getItemOffsets(
        outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State
    ) {
        val position = parent.getChildAdapterPosition(view)
        val spanCount = getSpanCount(parent)
        val column = position % spanCount
        val itemCount = parent.adapter!!.itemCount
        outRect.left = column * mDivider!!.intrinsicWidth / spanCount
        outRect.right = mDivider.intrinsicWidth - (column + 1) * mDivider.intrinsicWidth / spanCount
        if (position >= spanCount) {
            outRect.top = mDivider.intrinsicHeight
        }
        if (isLastRow(position, itemCount, spanCount)) {
            outRect.bottom = 0
        } else {
            outRect.bottom = mDivider.intrinsicHeight
        }
    }

    /**
     * 获取列数
     *
     * @param parent
     * @return
     */
    private fun getSpanCount(parent: RecyclerView): Int {
        val layoutManager = parent.layoutManager
        return if (layoutManager is GridLayoutManager) {
            layoutManager.spanCount
        } else {
            throw IllegalStateException("GridItemDecoration can only be used with a GridLayoutManager.")
        }
    }

    /**
     * 判断是否为最后一行
     *
     * @param position
     * @param itemCount
     * @param spanCount
     * @return
     */
    private fun isLastRow(position: Int, itemCount: Int, spanCount: Int): Boolean {
        val rows = ceil(itemCount.toDouble() / spanCount).toInt()
        return position >= (rows - 1) * spanCount
    }
}
