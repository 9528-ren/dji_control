package org.udta.fieldvision;

import org.json.JSONArray;

public final class DetectionConflictTest {
    public static void main(String[] args) {
        // 15:20:00.893, seq 8971. COCO's smaller box is enclosed by the UAV proposal.
        JSONArray drone=new JSONArray("[0.334207,0.701192,0.490772,0.827149]");
        JSONArray hydrant=new JSONArray("[0.389971,0.727151,0.466136,0.814751]");
        if (DetectionConflict.overlapOfSmaller(drone,hydrant)!=1.)
            throw new AssertionError("overlapping label must be reviewed as a conflict");
        JSONArray independent=new JSONArray("[0.52,0.72,0.59,0.81]");
        if (DetectionConflict.overlapOfSmaller(drone,independent)!=0.)
            throw new AssertionError("unrelated hydrant label must remain visible");
        if (DetectionConflict.overlapOfSmaller(drone,null)!=0.)
            throw new AssertionError("invalid detection cannot produce a conflict");
        System.out.println("DetectionConflictTest passed for flight sequence 8971 and independent background");
    }
}
