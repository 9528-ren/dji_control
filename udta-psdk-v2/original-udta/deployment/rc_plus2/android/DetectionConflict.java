package org.udta.fieldvision;

import org.json.JSONArray;

final class DetectionConflict {
    private DetectionConflict() {}

    static double overlapOfSmaller(JSONArray a,JSONArray b) {
        if (a==null || b==null || a.length()!=4 || b.length()!=4) return 0;
        double smaller=Math.min(area(a),area(b));
        if (!(smaller>0)) return 0;
        double width=Math.min(a.optDouble(2),b.optDouble(2))-Math.max(a.optDouble(0),b.optDouble(0));
        double height=Math.min(a.optDouble(3),b.optDouble(3))-Math.max(a.optDouble(1),b.optDouble(1));
        return width>0 && height>0 ? width*height/smaller : 0;
    }

    private static double area(JSONArray box) {
        return Math.max(0,box.optDouble(2)-box.optDouble(0))*Math.max(0,box.optDouble(3)-box.optDouble(1));
    }
}
