package org.udta.fieldvision;

/** Choose a paired image for selection when boxes cannot safely overlay live video. */
final class PreviewSelection {
    private PreviewSelection() { }

    /** IDs remain the original packet IDs even after filtering and cycling. */
    static final class Review {
        final long seq, requested;
        final String board;
        private final int[] ids;
        private int cursor;

        Review(String board, long seq, long requested, int[] ids) {
            if (board == null || board.isEmpty() || seq < 0 || ids.length == 0)
                throw new IllegalArgumentException("Invalid review reference");
            this.seq = seq;
            this.board = board;
            this.requested = requested;
            this.ids = ids.clone();
            boolean[] seen = new boolean[128];
            for (int id : ids) {
                if (id < 0 || id >= seen.length || seen[id]) throw new IllegalArgumentException("Invalid ID");
                seen[id] = true;
            }
        }

        boolean valid(String session, long now) {
            return board.equals(session) && now >= requested && now-requested < 6000;
        }
        int current() { return ids[cursor]; }
        int count() { return ids.length; }
        void next() { cursor = (cursor+1)%ids.length; }
        int wireId() { return -1-current(); }
    }

    static boolean synchronizedSelection(boolean current, boolean direct, boolean preferNative,
                                         boolean flightActive, boolean locked, double ageMs) {
        if (!preferNative) return false;
        if (current) return !(locked && Double.isFinite(ageMs) && ageMs >= 0 && ageMs <= 300);
        return !flightActive && direct && !locked
            && (!Double.isFinite(ageMs) || ageMs < 0 || ageMs >= 400);
    }
}
