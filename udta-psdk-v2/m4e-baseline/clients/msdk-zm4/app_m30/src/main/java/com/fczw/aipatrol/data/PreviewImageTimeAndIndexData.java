package com.fczw.aipatrol.data;

import com.tencent.mars.xlog.Log;

import java.util.ArrayList;
import java.util.List;

public class PreviewImageTimeAndIndexData {
    private String folder;
    private List<Integer> photoIndex = new ArrayList<>();

    public String getFolder() {
        return folder;
    }

    public void setFolder(String folder) {
        this.folder = folder;
    }

    public List<Integer> getPhotoIndex() {
        return photoIndex;
    }

    public void setPhotoIndex(List<Integer> photoIndex) {
        this.photoIndex = photoIndex;
    }

    public void addPhotoIndex(int index) {
        if (!photoIndex.contains(index)) {
            photoIndex.add(index);
            Log.i("PITI", " addPhotoIndex " + index);
        }
    }

    public int getLastPhotoIndex() {
        if (photoIndex == null || photoIndex.isEmpty()) {
            return 0;
        }
        return photoIndex.get(photoIndex.size() - 1);
    }

    public PreviewImageTimeAndIndexData() {
    }

    public PreviewImageTimeAndIndexData(String folder) {
        Log.i("PITI", " created at " + folder);
        this.folder = folder;
    }
}
