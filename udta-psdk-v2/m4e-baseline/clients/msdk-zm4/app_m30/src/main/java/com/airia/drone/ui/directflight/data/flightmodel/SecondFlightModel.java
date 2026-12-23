package com.airia.drone.ui.directflight.data.flightmodel;

import java.util.List;


public class SecondFlightModel {
    private boolean isCheck;
    private String title;
    private List<ThirdFlightModel> listThirdModel;

    public boolean isCheck() {
        return isCheck;
    }

    public void setCheck(boolean check) {
        isCheck = check;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public List<ThirdFlightModel> getListThirdModel() {
        return listThirdModel;
    }

    public void setListThirdModel(List<ThirdFlightModel> listThirdModel) {
        this.listThirdModel = listThirdModel;
    }

    public SecondFlightModel(boolean isCheck, String title, List<ThirdFlightModel> listThirdModel) {

        this.isCheck = isCheck;
        this.title = title;
        this.listThirdModel = listThirdModel;
    }

    public SecondFlightModel() {
    }

    @Override
    public String toString() {
        return "SecondFlightModel{" +
                "isCheck=" + isCheck +
                ", title='" + title + '\'' +
                ", listThirdModel=" + listThirdModel +
                '}';
    }
}
