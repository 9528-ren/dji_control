package org.udta.fieldvision;

/** One attachment, at most one retry. SDK callbacks can run off the main thread. */
final class PreviewSession {
    private long generation;
    private boolean attached, retried;
    private volatile int[] size;

    synchronized long attach() {
        attached = true;
        retried = false;
        size = null;
        return ++generation;
    }

    synchronized void detach() {
        attached = false;
        size = null;
        ++generation;
    }

    synchronized boolean current(long token) {
        return attached && token == generation;
    }

    synchronized long retry(long token, boolean busy) {
        if (!current(token) || busy || retried || size != null) return 0;
        retried = true;
        return ++generation;
    }

    synchronized boolean update(long token, int w, int h) {
        if (!current(token) || w <= 0 || h <= 0) return false;
        if (size != null && size[0] == w && size[1] == h) return false;
        size = new int[]{w, h};
        return true;
    }

    int[] size() { return size; }
}
