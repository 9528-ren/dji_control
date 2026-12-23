package com.airia.drone.ui.flightpath.data;

public class PointFileUIChangeEvent {
    String groupName;
    String routeName;
    String type;
    String searchName;

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }

    public String getRouteName() {
        return routeName;
    }

    public void setRouteName(String routeName) {
        this.routeName = routeName;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getSearchName() {
        return searchName;
    }

    public void setSearchName(String searchName) {
        this.searchName = searchName;
    }

    @Override
    public String toString() {
        return "PointFileUIChangeEvent{" +
                "groupName='" + groupName + '\'' +
                ", routeName='" + routeName + '\'' +
                ", type='" + type + '\'' +
                ", searchName='" + searchName + '\'' +
                '}';
    }
}
