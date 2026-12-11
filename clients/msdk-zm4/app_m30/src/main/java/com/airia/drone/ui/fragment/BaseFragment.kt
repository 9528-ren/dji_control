package com.airia.drone.ui.fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.airia.drone.ui.activity.MainActivity
import com.airia.drone.ui.activity.TaskChooseActivity
import com.tencent.mars.xlog.Log

open class BaseFragment : Fragment() {
    private var attached = false
    protected open var TAG = "Patrol@" + javaClass.simpleName
    protected fun post(runnable: Runnable?) {
        if (!attached) {
            return
        }
        try {
            requireActivity().runOnUiThread(runnable)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        Log.i(TAG, "--life-- onHiddenChanged $hidden")
    }

    override fun onAttach(context: Context) {
        Log.i(TAG, "--life-- onAttach")
        super.onAttach(context)
        attached = true
    }

    override fun onDetach() {
        Log.i(TAG, "--life-- onDetach")
        attached = false
        super.onDetach()
    }

    override fun onPause() {
        Log.i(TAG, "--life-- onPause")
        super.onPause()
    }

    override fun onResume() {
        Log.i(TAG, "--life-- onResume")
        super.onResume()
    }

    override fun onStart() {
        Log.i(TAG, "--life-- onResume")
        super.onStart()
    }

    override fun onStop() {
        Log.i(TAG, "--life-- onResume")
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Log.i(TAG, "--life-- onCreate")
        super.onCreate(savedInstanceState)
    }

    override fun onDestroy() {
        Log.i(TAG, "--life-- onDestroy ")
        super.onDestroy()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        Log.i(TAG, "--life-- onCreateView ")
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        Log.i(TAG, "--life-- onViewCreated ")
        super.onViewCreated(view, savedInstanceState)
    }

    override fun onDestroyView() {
        Log.i(TAG, "--life-- onDestroyView ")
        super.onDestroyView()
    }


    fun checkMainParent(): Boolean {
        return requireActivity() is MainActivity
    }

    val mainParent: MainActivity
        get() = requireActivity() as MainActivity

    fun checkTaskParent(): Boolean {
        return requireActivity() is TaskChooseActivity
    }

    val taskParent: TaskChooseActivity
        get() = requireActivity() as TaskChooseActivity
}