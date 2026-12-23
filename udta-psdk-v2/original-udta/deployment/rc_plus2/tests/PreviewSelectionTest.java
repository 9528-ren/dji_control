package org.udta.fieldvision;

public final class PreviewSelectionTest {
    public static void main(String[] args) {
        check(choose(false, true, true, false, false, 700), "late discovery uses paired frame for selection");
        check(!choose(false, true, true, false, false, 250), "fresh discovery remains native");
        check(choose(true, false, true, false, false, 100), "do not oscillate before a confirmed lock");
        check(choose(true, false, true, false, true, 500), "late lock cannot trigger a native return");
        check(!choose(true, false, true, false, true, 200), "fresh selected person restores native preview");
        check(!choose(true, false, false, false, true, 200), "manual synchronous preference remains authoritative");
        check(!choose(false, true, true, true, false, 700), "do not change preview selection policy during flight");
        check(!choose(false, true, true, false, true, 700), "keep existing tracking freshness policy");
        check(choose(false, true, true, false, false, Double.NaN), "unknown age is not fresh");
        check(choose(true, false, true, false, true, -1), "negative age cannot restore native");
        int[] ids = {5,0,127};
        PreviewSelection.Review review = new PreviewSelection.Review("session",31,1000,ids);
        ids[0] = 42;
        check(review.current()==5 && review.wireId()==-6, "freeze original ID");
        check(review.valid("session",1000) && !review.valid("session",999), "clock boundary");
        check(!review.valid("other",1001), "session restart");
        review.next();
        check(review.current()==0 && review.wireId()==-1, "first original slot");
        review.next();
        check(review.current()==127 && review.wireId()==-128, "last original slot");
        review.next();
        check(review.current()==5 && review.seq==31, "cycle on the same packet");
        check(review.valid("session",6999) && !review.valid("session",7000), "fixed expiry");
        for (int[] invalid : new int[][] {{}, {-1}, {128}, {1,1}}) {
            try {
                new PreviewSelection.Review("session",31,1000,invalid);
                throw new AssertionError("invalid candidate set accepted");
            } catch (IllegalArgumentException expected) { }
        }
        System.out.println("10 preview selection checks and 11 review checks passed");
    }

    private static boolean choose(boolean current, boolean direct, boolean prefer, boolean flying,
                                  boolean locked, double age) {
        return PreviewSelection.synchronizedSelection(current, direct, prefer, flying, locked, age);
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
