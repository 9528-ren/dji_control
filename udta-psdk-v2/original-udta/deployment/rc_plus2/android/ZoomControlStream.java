package org.udta.fieldvision;

import org.json.JSONArray;
import org.json.JSONObject;

/** Uses the 3x paired JPEG as the source and geometry reference for compact observations. */
final class ZoomControlStream {
    private static final long JPEG_INTERVAL_MS=650;
    private JSONObject reference;
    private long jpegAt;

    boolean useMetadata(long now, boolean fixedThreeX) {
        if (!fixedThreeX) reference=null;
        return reference!=null && now>=jpegAt && now-jpegAt<JPEG_INTERVAL_MS;
    }

    void observeJpeg(JSONObject frame,long now,boolean pairedGeometry) {
        reference=pairedGeometry && isQualified(frame) ? frame : null;
        jpegAt=now;
    }

    boolean observeMetadata(JSONObject frame,boolean pairedGeometry) {
        boolean accepted=reference!=null && pairedGeometry && isQualified(frame)
            && frame.optLong("seq",-1)>reference.optLong("seq",-1)
            && sameNonempty(frame,reference,"board_id")
            && sameNonempty(frame,reference,"track_id")
            && sameArray(frame,reference,"source_size")
            && sameArray(frame,reference,"content_box");
        // Advance the sequence watermark without extending the JPEG lifetime.
        reference=accepted ? frame : null;
        return accepted;
    }

    void reset() { reference=null; }

    private static boolean isQualified(JSONObject frame) {
        JSONObject locked=frame.optJSONObject("locked");
        return frame.optInt("protocol")>=3 && "live".equals(frame.optString("mode"))
            && "tracking".equals(frame.optString("state"))
            && "uav_roi_v1".equals(frame.optString("control_profile"))
            && "r3_guard_border".equals(frame.optString("detector_profile"))
            && "uav".equals(frame.optString("selected_kind"))
            && !frame.optString("board_id").isEmpty() && !frame.optString("track_id").isEmpty()
            && locked!=null && locked.optBoolean("flight_qualified",false);
    }

    private static boolean sameNonempty(JSONObject a,JSONObject b,String key) {
        String value=a.optString(key,"");
        return !value.isEmpty() && value.equals(b.optString(key,""));
    }

    private static boolean sameArray(JSONObject a,JSONObject b,String key) {
        JSONArray first=a.optJSONArray(key),second=b.optJSONArray(key);
        return first!=null && second!=null && first.toString().equals(second.toString());
    }
}
