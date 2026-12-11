package com.airia.drone.m3

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.util.Log
import android.widget.*
import dji.sdk.keyvalue.key.CameraKey
import dji.sdk.keyvalue.key.DJIKey
import dji.sdk.keyvalue.key.KeyTools
import dji.sdk.keyvalue.value.camera.*
import dji.sdk.keyvalue.value.common.CameraLensType
import dji.sdk.keyvalue.value.common.ComponentIndexType
import dji.sdk.keyvalue.value.file.FileListRequestTimeOrderType
import dji.v5.common.callback.CommonCallbacks
import dji.v5.common.error.IDJIError
import dji.v5.manager.KeyManager
import dji.v5.manager.datacenter.media.*

/** Real camera files only. Album mode is entered after motion ends, and always restored. */
internal class RoutePhotoPanel(
    private val activity:Activity,
    private val canSync:()->Boolean,
    private val changed:()->Unit,
    private val report:(String)->Unit,
    private val showModal:(AlertDialog.Builder)->Unit
) {
    private val main=Handler(Looper.getMainLooper())
    private val session=RoutePhotoSession()
    private var source=ComponentIndexType.LEFT_OR_MAIN
    private var storage=CameraStorageLocation.SDCARD
    private var key:DJIKey<GeneratedMediaFileInfo>?=null
    private var closed=false
    private var paused=false
    private var expanded=false
    fun setExpanded(value:Boolean){expanded=value;if(!value && isBusy)cancelSync()}
    private val lease=PhotoAlbumGate()
    private val restoring:Boolean get()=lease.phase==PhotoAlbumGate.Phase.RESTORING
    private var listStarted=false
    private var listDelivered=false
    private var autoRun=""
    private var pendingAutoAt=0L
    private var manager:MediaManager?=null
    private var sourceTouched=false
    private var listener:MediaFileListStateListener?=null
    private var activeFile:MediaFile?=null
    private var selectedPreview:Bitmap?=null
    private var selectedFile:MediaFile?=null
    private var allFiles=emptyList<MediaFile>()
    private var showAll=false
    private var visibleLimit=24
    private val checked=LinkedHashSet<PhotoIdentity>()
    private var deleteIntent:List<PhotoIdentity>?=null
    private var deferredRestore:String?=null
    private var deletionMessage=""
    private var previewIdentity:PhotoIdentity?=null
    private val thumbs=LinkedHashMap<Int,Bitmap>()
    private var files=emptyList<MediaFile>()
    private var syncedRun=""
    val isBusy:Boolean get()=lease.busy
    private fun dp(v:Int)=(v*activity.resources.displayMetrics.density+.5f).toInt()
    private fun text(s:String,size:Float=11f)=TextView(activity).apply{setTextColor(Color.WHITE);text=s;textSize=size;setPadding(dp(4),dp(1),dp(4),dp(1))}
    val view=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.rgb(20,40,60))}
    private val info=text("真实照片：航线结束或停止后同步；飞行中保持图传")
    private val image=ImageView(activity).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setBackgroundColor(Color.BLACK)}
    private val strip=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL}
    private val restoreButton=Button(activity).apply{text="恢复图传";textSize=11f;visibility=View.GONE;setOnClickListener{restore("手动恢复图传")}}
    private val sourceButton=Button(activity).apply{text="SD卡";textSize=11f;setOnClickListener{chooseStorage()}}
    private val syncButton=Button(activity).apply{text="同步真照片";textSize=11f;setOnClickListener{sync(true)}}
    private val scopeButton=Button(activity).apply{text="全部照片";textSize=11f;setOnClickListener{if(!isBusy && canSync()){showAll=!showAll;visibleLimit=24;checked.clear();scopeButtonText();sync(true)}}}
    private val moreButton=Button(activity).apply{text="加载更多";textSize=11f;setOnClickListener{if(!isBusy){visibleLimit+=24;displayFiles(true);rebuildCells()}}}
    private val selectButton=Button(activity).apply{text="全选当前页";textSize=11f;setOnClickListener{if(!isBusy){val ids=files.map(::fileIdentity);if(ids.all{it in checked})checked.clear()else checked.addAll(ids);rebuildCells()}}}
    private val deleteButton=Button(activity).apply{text="删除当前";textSize=11f;setOnClickListener{confirmDelete()}}
    private fun scopeButtonText(){scopeButton.text=if(showAll)"仅本轮照片" else "全部照片"}
    init {
        val heading=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;addView(info,LinearLayout.LayoutParams(0,-2,1f));addView(sourceButton,LinearLayout.LayoutParams(dp(62),dp(36)));addView(syncButton,LinearLayout.LayoutParams(dp(112),dp(36)));addView(restoreButton,LinearLayout.LayoutParams(dp(112),dp(36)))}
        view.addView(heading)
        val actions=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL}
        for(button in listOf(scopeButton,moreButton,selectButton,deleteButton))actions.addView(button,LinearLayout.LayoutParams(0,dp(36),1f))
        view.addView(actions)
        val body=LinearLayout(activity).apply{orientation=LinearLayout.HORIZONTAL;addView(image,LinearLayout.LayoutParams(dp(156),-1));val scrolling=HorizontalScrollView(activity);scrolling.addView(strip);addView(scrolling,LinearLayout.LayoutParams(0,-1,1f))}
        view.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        image.setOnClickListener{selectedPreview?.let(::enlarge)}
    }
    fun setCamera(camera:ComponentIndexType) {
        if(camera==source && key!=null)return
        if(camera!=source) {
            if(isBusy)cancel("相机变化，恢复图传")
            source=camera;clearSelection();allFiles=emptyList();session.clear();autoRun="";files=emptyList();thumbs.clear();image.setImageDrawable(null);selectedPreview=null;strip.removeAllViews()
        }
        KeyManager.getInstance().cancelListen(this)
        try {
            val k=KeyTools.createCameraKey(CameraKey.KeyNewlyGeneratedMediaFile,camera,CameraLensType.CAMERA_LENS_DEFAULT);key=k
            KeyManager.getInstance().getValue(k)?.let{value->value.index?.let{session.baseline(it,identity(value))}}
            KeyManager.getInstance().listen(k,this,false,CommonCallbacks.KeyListener<GeneratedMediaFileInfo>{_,value->
                if(value!=null)main.post{if(!closed && camera==source)observe(value)}
            })
        }catch(e:Throwable){key=null;info.text="照片文件通知暂不可用，可在飞完后手动同步"}
    }
    private fun identity(v:GeneratedMediaFileInfo)="${v.dir_no}_${v.file_no}_${v.createTime}"
    private fun observe(value:GeneratedMediaFileInfo) {
        if(value.type !in setOf(MediaFileType.JPEG,MediaFileType.DNG,MediaFileType.TIFF))return
        val id=value.index ?: return
        session.generated(id,value.dcf_type?.name ?: "相机",SystemClock.elapsedRealtime(),identity(value))
        Log.i("RoutePhotoReview","camera_file source=${source.name} index=$id run=${session.runId} point=${session.observed[id]?.point}")
    }
    fun event(e:M3TrackProtocol.TrackEvent) {
        val previous=session.runId
        session.event(e,SystemClock.elapsedRealtime())
        if(previous!=session.runId){clearSelection();allFiles=emptyList();files=emptyList();thumbs.clear();selectedPreview=null;image.setImageDrawable(null);strip.removeAllViews();info.text="本次航线执行中，结束或停止后同步真实照片"}
        if(e.state in listOf("RUN","RETURN") && isBusy)cancel("飞行动作开始，恢复图传")
        if(e.detail=="photo_complete" || e.state in listOf("DONE","ABORT","ERR","LANDED"))pendingAutoAt=SystemClock.elapsedRealtime()+1800
    }
    fun tick(st:M3TrackProtocol.TrackStatus?,stopConfirmed:Boolean) {
        val enabled=!isBusy && canSync()
        syncButton.isEnabled=enabled;sourceButton.isEnabled=enabled;scopeButton.isEnabled=enabled
        moreButton.isEnabled=enabled && files.size<displayPool(true).size
        selectButton.isEnabled=enabled && files.isNotEmpty()
        deleteButton.isEnabled=enabled && (checked.isNotEmpty() || selectedFile!=null)
        deleteButton.text=if(checked.isNotEmpty())"删除所选(${checked.size})" else "删除当前"
        if(st?.state in listOf("RUN","RETURN") && isBusy)cancel("任务执行中，停止相册读取")
        if(expanded && !paused && !isBusy && session.reviewPending && session.runId!=autoRun &&
            PhotoReviewPolicy.automatic(st?.state,stopConfirmed,expanded) && canSync() && SystemClock.elapsedRealtime()>=pendingAutoAt) {
            autoRun=session.runId;sync(false)
        }
    }
    fun onResume(){paused=false}
    fun onPause(){paused=true;if(isBusy)cancel("离开页面，恢复相机") else resetSource()}
    fun cancelSync(){if(isBusy)cancel("已取消同步并恢复图传")}
    private fun resetSource(){if(sourceTouched)try{manager?.setMediaFileDataSource(MediaFileListDataSource.Builder().build());sourceTouched=false}catch(e:Throwable){}}
    private fun chooseStorage() {
        if(!canSync() || isBusy)return
        AlertDialog.Builder(activity).setTitle("照片存储位置")
            .setItems(arrayOf("相机SD卡","相机内置存储")){_,which->if(!isBusy){clearSelection();allFiles=emptyList();session.clear();autoRun="";storage=if(which==0)CameraStorageLocation.SDCARD else CameraStorageLocation.INTERNAL;sourceButton.text=if(which==0)"SD卡" else "内置";files=emptyList();thumbs.clear();strip.removeAllViews();selectedPreview=null;image.setImageDrawable(null)}}.let(showModal)
    }
    fun sync(manual:Boolean,index:Int?=null,deleting:List<PhotoIdentity>?=null) {
        if(closed || paused || isBusy)return
        if(!canSync()){info.text="请等待航线完成或停止并确认状态后再同步真照片";return}
        val m=try{MediaManager.getInstance()}catch(e:Throwable){null}
        if(m==null){info.text="相机媒体模块尚未就绪";return}
        Log.i("RoutePhotoReview","sync_begin camera=${source.name} storage=${storage.name} run=${session.runId} observed=${session.observed.size} manual=$manual index=$index")
        manager=m;val token=lease.begin() ?: return;listStarted=false;listDelivered=false
        deleteIntent=deleting;deferredRestore=null
        if(deleting==null)deletionMessage=""
        restoreButton.visibility=View.GONE;changed();session.attempted()
        info.text="正在同步相机真照片，图传暂缓；完成后自动恢复"
        val deadline=Runnable{if(valid(token) && !restoring)restore("照片同步超时，已取回的预览保留")}
        main.postDelayed(deadline,60_000)
        try {
            m.setMediaFileDataSource(MediaFileListDataSource.Builder().setIndexType(source).setLocation(storage).build());sourceTouched=true
            m.enable(object:CommonCallbacks.CompletionCallback {
                override fun onFailure(error:IDJIError){main.post{if(valid(token))restore("进入相册失败：${error.description()}")}}
                override fun onSuccess(){main.post{
                    // A late enable must also be paired with disable; closing never leaves album mode active.
                    if(!valid(token) || paused){if(lease.phase!=PhotoAlbumGate.Phase.READING || paused || closed)restore("已取消照片同步");return@post}
                    try {
                    listStarted=false
                    val watch=MediaFileListStateListener{state->main.post{if(valid(token) && state==MediaFileListState.UP_TO_DATE)listReady(token,index,manual)}}
                    listener=watch;m.addMediaFileListStateListener(watch)
                    m.pullMediaFileListFromCamera(PullMediaFileListParam.Builder().filter(MediaFileFilter.PHOTO).orderType(FileListRequestTimeOrderType.NEW_FIRST).build(),object:CommonCallbacks.CompletionCallback {
                        override fun onFailure(error:IDJIError){main.post{if(valid(token))restore("读取照片目录失败：${error.description()}")}}
                        override fun onSuccess(){main.post{if(valid(token)){listStarted=true;if(m.mediaFileListState==MediaFileListState.UP_TO_DATE)listReady(token,index,manual)}}}
                    })
                    }catch(error:Throwable){restore("读取照片目录异常：${error.message}")}
                }}
            })
        }catch(e:Throwable){restore("照片同步异常：${e.message}")}
    }
    private fun valid(token:Long)=!closed && lease.accepts(token)
    private fun flatten(input:List<MediaFile>):List<MediaFile> {
        val result=ArrayList<MediaFile>()
        for(f in input)if(f.fileType==MediaFileType.PHOTO_FOLDER)result.addAll(flatten(f.subMediaFile ?: emptyList()))
        else if(f.fileType in setOf(MediaFileType.JPEG,MediaFileType.DNG,MediaFileType.TIFF))result.add(f)
        return result
    }
    private fun listReady(token:Long,wanted:Int?,manual:Boolean) {
        if(!valid(token) || !listStarted || listDelivered)return
        listDelivered=true
        val all=flatten(manager?.mediaFileListData?.data ?: emptyList())
        val oldIdentities=allFiles.associate{it.fileIndex to fileIdentity(it)}
        for(file in all)if(oldIdentities[file.fileIndex]!=fileIdentity(file))thumbs.remove(file.fileIndex)
        allFiles=all
        if(selectedFile?.let{old->all.none{fileIdentity(it)==fileIdentity(old)}}==true){selectedFile=null;selectedPreview=null;image.setImageDrawable(null)}
        deleteIntent?.let{requested->
            deleteIntent=null
            if(!PhotoDeletePlan.matches(requested,all.map(::fileIdentity))){restore("照片或存储卡已变化，未执行删除；请重新选择");return}
            performDelete(token,all.filter{fileIdentity(it) in requested});return
        }
        val observed=session.observed.keys
        val selected=if(wanted!=null)all.filter{it.fileIndex==wanted} else all.filter{it.fileIndex in observed}
        if(wanted!=null) {
            val file=selected.singleOrNull()?.takeIf{previewIdentity==null || fileIdentity(it)==previewIdentity}
            if(file==null)restore("该照片已变化或未找到，请重新同步") else preview(token,file)
            return
        }
        displayFiles(manual)
        syncedRun=if(!showAll && selected.isNotEmpty())session.runId else ""
        Log.i("RoutePhotoReview","directory files=${all.size} matched=${selected.size} shown=${files.size} run=$syncedRun")
        if(files.isEmpty()){restore(if(observed.isNotEmpty())"本次照片尚未出现在目录中，可稍后点同步" else "没有收到本次照片文件通知；可点同步查看相机近期真照片");return}
        // Keep all file identities; download at most 12 thumbnails per automatic sync.
        // Remaining cells load on demand, without downloading full-resolution originals.
        fun thumbnail(i:Int) {
            if(!valid(token))return
            if(i>=minOf(12,files.size)) {preview(token,files.firstOrNull{it.fileType==MediaFileType.JPEG} ?: files.first());return}
            val file=files[i]
            if(thumbs.containsKey(file.fileIndex)){thumbnail(i+1);return}
            activeFile=file
            try { file.pullThumbnailFromCamera(object:CommonCallbacks.CompletionCallbackWithParam<Bitmap> {
                override fun onFailure(error:IDJIError){main.post{if(valid(token))thumbnail(i+1)}}
                override fun onSuccess(value:Bitmap){main.post{if(valid(token)){copy(value)?.let{thumbs[file.fileIndex]=it};rebuildCells();thumbnail(i+1)}}}
            }) }catch(error:Throwable){thumbnail(i+1)}
        }
        thumbnail(0)
    }
    private fun copy(value:Bitmap):Bitmap?=try{if(value.isRecycled)null else value.copy(Bitmap.Config.ARGB_8888,false)}catch(e:Throwable){null}
    private fun preview(token:Long,file:MediaFile) {
        if(!valid(token))return
        activeFile=file
        try { file.pullPreviewFromCamera(object:CommonCallbacks.CompletionCallbackWithParam<Bitmap> {
            override fun onFailure(error:IDJIError){main.post{if(valid(token)){val fallback=thumbs[file.fileIndex];if(fallback!=null)show(file,fallback)else{selectedPreview=null;image.setImageDrawable(null)};restore("清晰预览未取得，可再次点击照片读取")}}}
            override fun onSuccess(value:Bitmap){main.post{if(valid(token)){val bitmap=copy(value);if(bitmap!=null){Log.i("RoutePhotoReview","camera_preview index=${file.fileIndex} name=${file.fileName} size=${bitmap.width}x${bitmap.height}");show(file,bitmap);restore(caption(file)+" · 清晰预览已同步，点大图放大")}else restore("照片预览未解码成功，可手动重试")}}}
        }) }catch(error:Throwable){restore("读取照片预览异常：${error.message}")}
    }
    private fun caption(file:MediaFile):String {
        val observation=if(syncedRun==session.runId)session.observed[file.fileIndex] else null
        val point=observation?.point?.let{"P${it}拍摄时段 · "} ?: "未自动关联航点 · "
        return point+file.fileName
    }
    private fun show(file:MediaFile,bitmap:Bitmap) {selectedFile=file;selectedPreview=bitmap;image.setImageBitmap(bitmap);info.text=caption(file)+" · 相机真照片，点图放大"}
    private fun rebuildCells() {
        strip.removeAllViews()
        for(file in files) {
            val column=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(3),0,dp(3),0)}
            val thumb=ImageView(activity).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setBackgroundColor(Color.BLACK);thumbs[file.fileIndex]?.let{setImageBitmap(it)}}
            column.addView(thumb,LinearLayout.LayoutParams(dp(104),dp(64)))
            val check=CheckBox(activity).apply{
                text=caption(file);textSize=9f;setTextColor(Color.WHITE);isChecked=fileIdentity(file) in checked
                isEnabled=!isBusy
                setOnCheckedChangeListener{_,value->if(!isBusy){if(value)checked.add(fileIdentity(file))else checked.remove(fileIdentity(file));deleteButton.text=if(checked.isEmpty())"删除当前" else "删除所选(${checked.size})";deleteButton.isEnabled=checked.isNotEmpty() || selectedFile!=null}}
            }
            column.addView(check)
            column.setOnClickListener {if(!isBusy){selectedFile=file;previewIdentity=fileIdentity(file);thumbs[file.fileIndex]?.let{show(file,it)};sync(true,file.fileIndex)}}
            strip.addView(column)
        }
    }
    private fun enlarge(bitmap:Bitmap) {
        if(bitmap.isRecycled)return
        val large=ImageView(activity).apply{setImageBitmap(bitmap);scaleType=ImageView.ScaleType.FIT_CENTER;adjustViewBounds=true;minimumHeight=dp(260)}
        AlertDialog.Builder(activity).setTitle("相机照片预览").setView(large).setPositiveButton("关闭",null).let(showModal)
    }
    private fun fileIdentity(file:MediaFile):PhotoIdentity {
        val date=file.date
        val stamp=if(date==null)"" else listOf(date.year,date.month,date.day,date.hour,date.minute,date.second).joinToString("-")
        return PhotoIdentity("${source.name}/${storage.name}",file.fileIndex,file.fileName ?: "",file.fileSize,stamp)
    }
    private fun clearSelection(){checked.clear();selectedFile=null;previewIdentity=null;deletionMessage=""}
    private fun displayPool(manual:Boolean):List<MediaFile>{
        val matched=allFiles.filter{it.fileIndex in session.observed.keys}
        return if(showAll)allFiles else if(matched.isNotEmpty())matched else if(manual)allFiles else emptyList()
    }
    private fun displayFiles(manual:Boolean){
        val pool=displayPool(manual)
        files=pool.take(visibleLimit)
        checked.retainAll(allFiles.map(::fileIdentity).toSet())
        moreButton.isEnabled=!isBusy && files.size<pool.size
    }
    private fun confirmDelete(){
        if(isBusy || !canSync())return
        val targets=if(checked.isNotEmpty())checked.toList() else listOfNotNull(selectedFile?.let(::fileIdentity))
        if(targets.isEmpty())return
        val tag="${source.name}/${storage.name}"
        val names=targets.take(4).joinToString("\n"){it.name}
        showModal(AlertDialog.Builder(activity).setTitle("删除${targets.size}张相机原照片")
            .setMessage("位置：$tag\n$names${if(targets.size>4)"\n…" else ""}\n将删除相机中的原文件，不能通过本APP撤销。")
            .setNegativeButton("取消",null).setPositiveButton("确认删除"){_,_->main.post{
                if(!closed && !paused && !isBusy && canSync() && tag=="${source.name}/${storage.name}")sync(true,deleting=targets)
                else report("状态已变化，未发送删除请求")
            }})
    }
    private fun performDelete(token:Long,targets:List<MediaFile>){
        if(!valid(token) || !lease.beginDelete(token))return
        listStarted=false;listDelivered=false
        info.text="正在删除${targets.size}张相机原照片…";changed()
        main.postDelayed({if(lease.accepts(token) && lease.phase==PhotoAlbumGate.Phase.DELETING)
            restore("删除结果未确认，请重新同步核对；未重复发送删除")},30_000)
        try{manager?.deleteMediaFiles(targets,object:CommonCallbacks.CompletionCallback{
            override fun onFailure(error:IDJIError){main.post{
                if(lease.endDelete(token))restore("删除未确认：${error.description()}；请重新同步核对")
            }}
            override fun onSuccess(){main.post{
                if(!lease.endDelete(token))return@post
                for(file in targets)thumbs.remove(file.fileIndex)
                clearSelection();selectedPreview=null;image.setImageDrawable(null)
                deletionMessage="已删除${targets.size}张相机原照片"
                if(closed || paused || deferredRestore!=null){restore(deferredRestore ?: "照片删除完成");return@post}
                listStarted=true;listDelivered=false
                // SDK updates its list as part of deleteMediaFiles. Wait for
                // UP_TO_DATE or consume it now if that event preceded the ACK.
                if(manager?.mediaFileListState==MediaFileListState.UP_TO_DATE)listReady(token,null,true)
            }}
        }) ?: restore("媒体模块不可用，删除未发送")}catch(e:Throwable){if(lease.endDelete(token))restore("删除请求异常：${e.message}；请重新同步核对")}
    }
    private fun stopReads(){try{listener?.let{manager?.removeMediaFileListStateListener(it)};listener=null;manager?.stopPullMediaFileListFromCamera();activeFile?.stopPullPreviewFromCamera(object:CommonCallbacks.CompletionCallback{override fun onSuccess(){};override fun onFailure(error:IDJIError){}})}catch(e:Throwable){}}
    private fun cancel(reason:String){
        if(lease.phase==PhotoAlbumGate.Phase.DELETING){deferredRestore=reason;info.text="删除请求已提交，等待结果后恢复图传"}
        else restore(reason)
    }
    private fun restore(reason:String) {
        Log.i("RoutePhotoReview","restore_camera reason=$reason phase=${lease.phase}")
        val token=lease.beginRestore() ?: return
        stopReads();if(!closed)changed()
        val m=manager
        if(m==null){lease.restored(token);if(!closed)changed();return}
        val fail={message:String->if(lease.restoreFailed(token) && !closed){info.text="图传恢复未确认：$message";restoreButton.visibility=View.VISIBLE;changed();report("相册模式退出未确认：$message；先点恢复图传")}}
        main.postDelayed({if(lease.awaitingRestore(token))fail("等待退出相册超时")},10_000)
        try {m.disable(object:CommonCallbacks.CompletionCallback {
            override fun onFailure(error:IDJIError){main.post{fail(error.description())}}
            override fun onSuccess(){main.post{if(lease.restored(token)){if(closed || paused)resetSource();restoreButton.visibility=View.GONE;if(!closed){info.text=(if(deletionMessage.isNotEmpty())deletionMessage+" · " else "")+reason+" · 已退出相册，恢复图传";rebuildCells();changed();report(reason)}}}}
        })}catch(e:Throwable){fail(e.message ?: "相机异常")}
    }
    fun close() {
        paused=true
        KeyManager.getInstance().cancelListen(this)
        if(isBusy)cancel("页面关闭，恢复相机") else resetSource()
        closed=true
        // Do not release the global MediaManager or remove another page's listeners.
    }
}
