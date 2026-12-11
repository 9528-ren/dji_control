package com.airia.drone.payload.obs

import com.airia.drone.payload.obs.data.ObsData
import java.util.ArrayList

interface PlObsDataCallback {
    fun onObsDataChanged(dataRaw: ArrayList<ObsData>, dataAdjusted: ArrayList<ObsData>, removedIndexSet: HashSet<Int>)
    fun onObsControlPointChanged(daoXianMaxH: Double, daoXianMaxV: Double, obsMaxH: Double, obsMaxV: Double, slope: Double) {}
}