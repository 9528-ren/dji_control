package org.udta.fieldvision;

import org.json.JSONArray;
import org.json.JSONObject;

public final class ZoomControlStreamTest {
    public static void main(String[] args) {
        ZoomControlStream stream=new ZoomControlStream();
        check(!stream.useMetadata(100,true),"always start from a paired image");
        stream.observeJpeg(frame(1),100,true);
        check(stream.useMetadata(120,true),"prefer metadata while the image anchor is current");
        check(stream.observeMetadata(frame(2),true),"accept same-board, same-track and same-geometry frame");
        check(!stream.useMetadata(750,true),"periodically refresh the displayed JPEG");
        check(!stream.observeMetadata(frame(2),true),"duplicate sequence invalidates the anchor");
        stream.observeJpeg(frame(1),750,true);
        check(stream.observeMetadata(frame(4),true),"accept increasing short stream");
        check(!stream.observeMetadata(frame(3),true),"reject out-of-order compact frame");
        stream.observeJpeg(frame(3),750,true);
        check(!stream.observeMetadata(frame(4).put("state","unconfirmed"),true),"unconfirmed target cannot control");
        check(!stream.useMetadata(800,true),"on loss return to the candidate review image");
        stream.observeJpeg(frame(5),900,true);
        check(!stream.observeMetadata(frame(6).put("board_id","other"),true),"restart requires a new paired image");
        stream.observeJpeg(frame(7),950,true);
        check(!stream.observeMetadata(frame(8).put("track_id","other"),true),"cannot follow another target");
        stream.observeJpeg(frame(9),1000,true);
        check(!stream.observeMetadata(frame(10).put("control_profile","uav_recovery_sweep_v1"),true),
            "global search is not a control observation");
        stream.observeJpeg(frame(11),1100,true);
        check(!stream.observeMetadata(frame(12).put("content_box",new JSONArray("[10,0,1270,960]")),true),
            "changed active frame invalidates the anchor");
        stream.observeJpeg(frame(13),1200,true);
        check(!stream.useMetadata(1250,false),"lens switch clears the anchor");
        check(!stream.useMetadata(1300,true),"switching back needs a new paired image");
        System.out.println("ZoomControlStreamTest passed");
    }

    private static JSONObject frame(long seq) {
        return new JSONObject().put("seq",seq).put("board_id","board").put("track_id","target")
            .put("source_size",new JSONArray("[1280,960]")).put("content_box",new JSONArray("[0,0,1280,960]"))
            .put("protocol",3).put("mode","live").put("state","tracking")
            .put("control_profile","uav_roi_v1").put("detector_profile","r3_guard_border").put("selected_kind","uav")
            .put("locked",new JSONObject().put("flight_qualified",true));
    }

    private static void check(boolean value,String message) {
        if (!value) throw new AssertionError(message);
    }
}
