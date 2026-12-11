package com.fczw.aipatrol.util;


import com.fczw.aipatrol.data.PointSimpleData;

import java.util.List;

import dji.v5.common.utils.GpsUtils;

public class PointDistanceUtil {

    public static double distanceBetween(PointSimpleData p1, PointSimpleData p2){
        float distanceInMiles = GpsUtils.distanceBetween(p1.getLat(), p1.getLon(), p2.getLat(), p2.getLon());
        return distanceInMiles;

    }


    public static double getTotalDistance(List<PointSimpleData> pointSimpleDataList){
        double result=0.0;
        for (int i = 0; i < pointSimpleDataList.size()-1; i++) {
            PointSimpleData pointSimpleData = pointSimpleDataList.get(i);

            result =+ distanceBetween(pointSimpleData, pointSimpleDataList.get(i + 1));
        }
        return result;
    }


}
