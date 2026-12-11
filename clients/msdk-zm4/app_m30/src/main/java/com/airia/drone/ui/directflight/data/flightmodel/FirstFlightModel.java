package com.airia.drone.ui.directflight.data.flightmodel;


import java.util.List;


public class FirstFlightModel {
    private boolean isCheck;
    private String title;
    private List<SecondFlightModel> listSecondModel;

    public FirstFlightModel() {
    }

    public boolean isCheck() {

        return isCheck;
    }

    public void setCheck(boolean check) {
        isCheck = check;
    }

    public List<SecondFlightModel> getListSecondModel() {
        return listSecondModel;
    }

    public void setListSecondModel(List<SecondFlightModel> listSecondModel) {
        this.listSecondModel = listSecondModel;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public FirstFlightModel(boolean isCheck, String title, List<SecondFlightModel> listSecondModel) {

        this.isCheck = isCheck;
        this.title = title;
        this.listSecondModel = listSecondModel;
    }

    @Override
    public String toString() {
        return "FirstFlightModel{" +
                "isCheck=" + isCheck +
                ", title='" + title + '\'' +
                ", listSecondModel=" + listSecondModel +
                '}';
    }
}

