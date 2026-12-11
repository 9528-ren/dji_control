package com.airia.drone.data;

import java.util.List;

public class LineAndTowerNamesBean {
    public String lineName;
    public List<String> towers;
    public boolean[] chooseArray;

    public LineAndTowerNamesBean(String lineName, List<String> towers) {
        this.lineName = lineName;
        this.towers = towers;
        chooseArray = new boolean[chooseArray.length];
    }

    public int getChosenCount() {
        int count = 0;
        if (chooseArray != null && chooseArray.length > 0) {
            for (boolean b : chooseArray) {
                if (b) {
                    count++;
                }
            }
        }
        return count;
    }

    public boolean isChosen(int childPosition) {
        if (chooseArray != null && chooseArray.length > childPosition && childPosition >= 0) {
            return chooseArray[childPosition];
        }
        return false;
    }

    public void setCheck(int childPosition, boolean isChecked) {
        if (chooseArray != null && chooseArray.length > childPosition && childPosition >= 0) {
            chooseArray[childPosition] = isChecked;
        }
    }
}
