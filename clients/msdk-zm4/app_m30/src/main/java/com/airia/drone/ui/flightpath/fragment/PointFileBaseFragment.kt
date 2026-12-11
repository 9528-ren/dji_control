package com.airia.drone.ui.flightpath.fragment

import android.content.Intent
import android.os.Bundle
import com.airia.drone.R
import com.airia.drone.application.App
import com.airia.drone.ui.dialog.CustomOperationDialog
import com.airia.drone.ui.flightpath.activity.ChooseFileActivity
import com.airia.drone.ui.flightpath.data.PointFileUIChangeEvent
import com.airia.drone.ui.flightpath.dialog.CreatePointFileGroupDialog
import com.airia.drone.ui.flightpath.dialog.CreatePointFileGroupDialog.onGroupDialogButtonClickCallback
import com.airia.drone.ui.flightpath.dialog.SelectLoadGroupDialog
import com.airia.drone.ui.fragment.BaseFragment
import com.tencent.mars.xlog.Log
import org.greenrobot.eventbus.EventBus
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

open class PointFileBaseFragment : BaseFragment() {
    override var TAG = "Patrol@PointFile@" + javaClass.simpleName
    val EVENT_MSG_TYPE_SEARCH = "Search"
    val EVENT_MSG_TYPE_MODE_CHANGE = "Mode_Change"
    val EVENT_MSG_TYPE_CREATE_GROUP = "Create_Group"
    val EVENT_MSG_TYPE_SHOW_GROUP = "Show_Group"
    val EVENT_MSG_TYPE_SHOW_ROUTE = "Show_Route"
    val EVENT_MSG_TYPE_SHOW_TOWER = "Show_Tower"
    val EVENT_MSG_TYPE_DELETE = "Delete"
    val KEY_GROUP_NAME = "key_group_name"
    val KEY_ROUTE_NAME = "key_route_name"
    var currentGroupName: String? = null
    var currentRouteName: String? = null
    var isTowerFragment: Boolean = false
    var isRouteFragment: Boolean = false
    val CHOOSE_FILE_REQUEST_CODE = 1001
    val isUpdatingFile = AtomicBoolean(false)
    private var selectLoadGroupDialog: SelectLoadGroupDialog? = null
    private var createPointFileGroupDialog: CreatePointFileGroupDialog? = null
    val groupDirectoryNames: List<String> = ArrayList()
    private var deleteDialog: CustomOperationDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EventBus.getDefault().register(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        EventBus.getDefault().unregister(this)
    }

    open fun showSelectGroupDialog() {
        if (selectLoadGroupDialog == null) {
            selectLoadGroupDialog = SelectLoadGroupDialog(
                context,
                800,
                400,
                groupDirectoryNames.toTypedArray(),
                object : SelectLoadGroupDialog.onSelectGroupDialogButtonClickCallback {
                    override fun onLoadClick() {
                        currentGroupName = selectLoadGroupDialog?.groupName
                        startActivityForResult(
                            Intent(context, ChooseFileActivity::class.java),
                            CHOOSE_FILE_REQUEST_CODE
                        )
                    }

                    override fun onCreateClick() {
                        showCreateGroupDialog()
                    }

                    override fun onNegativeClick() {

                    }

                })
        }
        if (selectLoadGroupDialog?.isShowing == true) {
            selectLoadGroupDialog?.dismiss()
        }
        selectLoadGroupDialog?.show()
    }

    open fun showCreateGroupDialog() {
        if (createPointFileGroupDialog == null) {
            createPointFileGroupDialog = CreatePointFileGroupDialog(
                context,
                800,
                400,
                object : onGroupDialogButtonClickCallback {
                    override fun onCreateLoadClick() {
                        val groupName: String? = createPointFileGroupDialog?.groupName
                        if (groupName != null) {
                            createGroup(groupName)
                        }
                        startActivityForResult(
                            Intent(context, ChooseFileActivity::class.java),
                            CHOOSE_FILE_REQUEST_CODE
                        )
                    }

                    override fun onCreateClick() {
                        val groupName: String? = createPointFileGroupDialog?.groupName
                        if (groupName != null) {
                            createGroup(groupName)
                        }
                    }

                    override fun onNegativeClick() {}
                })
        }
        if (createPointFileGroupDialog?.isShowing == true) {
            createPointFileGroupDialog?.dismiss()
        }
        createPointFileGroupDialog?.show()
    }

    open fun createGroup(groupName: String) {
        Log.i(TAG, "createGroup :$groupName")
        val newGroupFile = File(App.getInstance().pointFolderPath + groupName)
        if (!newGroupFile.exists()) {
            newGroupFile.mkdirs()
        }
        val pointFileUIChangeEvent = PointFileUIChangeEvent()
        pointFileUIChangeEvent.type = EVENT_MSG_TYPE_CREATE_GROUP
        EventBus.getDefault().post(pointFileUIChangeEvent)
    }

    open fun showDeleteDialog(msg: String, pointFileUIChangeEvent: PointFileUIChangeEvent) {
        if (deleteDialog == null) {
            deleteDialog = CustomOperationDialog(
                context,
                resources.getDimension(R.dimen.dp_400).toInt(),
                resources.getDimension(R.dimen.uxsdk_150_dp).toInt(),
                "确定删除",
                msg,
                "确定",
                "取消",
                "",
                object : CustomOperationDialog.onDialogButtonClickCallback {
                    override fun onPositiveClick() {
                        EventBus.getDefault().post(pointFileUIChangeEvent)
                    }

                    override fun onNeutralClick() {

                    }

                    override fun onNegativeClick() {

                    }
                })
        }
        if (deleteDialog?.isShowing == true) {
            deleteDialog?.dismiss()
        }
        deleteDialog?.show()
    }
}