package com.airia.drone.update.data;

import java.io.Serializable;

public class CategoryBean implements Serializable {
    public int id;
    public String name;
    public String code;
    public String description;
    public int sort_order;
    public boolean is_active;
    public String created_at;

    @Override
    public String toString() {
        return "CategoryBean{" +
                "id=" + id +
                ", name='" + name + '\'' +
                ", code='" + code + '\'' +
                ", description='" + description + '\'' +
                ", sort_order=" + sort_order +
                ", is_active=" + is_active +
                ", created_at='" + created_at + '\'' +
                '}';
    }
}
