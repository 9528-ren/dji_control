package dji.v5.ux.gimbal

/** Constant-time union of route and visual-follow ownership; no SDK calls. */
object GimbalTaskPriority {
    @Volatile private var held=false
    @Volatile private var version=0L
    @Volatile private var route=false
    @Volatile private var follow=false
    private var routeToken=0L
    private var followToken=0L
    private fun changed(){val value=route||follow;if(value){held=true;version++}else{version++;held=false}}
    @JvmStatic @Synchronized fun beginTask():Long{route=true;changed();routeToken=version;return routeToken}
    @JvmStatic @Synchronized fun finishTask(token:Long){if(routeToken==token){route=false;changed();routeToken=version}}
    @JvmStatic fun isHeld()=held
    @JvmStatic fun isFollowHeld()=follow
    @JvmStatic fun isRouteHeld()=route
    @JvmStatic fun generation()=version
    @JvmStatic @Synchronized fun setHeld(value:Boolean){if(route!=value){route=value;changed();routeToken=version}}
    @JvmStatic @Synchronized fun beginFollowTask():Long{follow=true;changed();followToken=version;return followToken}
    @JvmStatic @Synchronized fun finishFollowTask(token:Long){if(followToken==token){follow=false;changed();followToken=version}}
    @JvmStatic @Synchronized fun setFollowHeld(value:Boolean){if(follow!=value){follow=value;changed();followToken=version}}
}
