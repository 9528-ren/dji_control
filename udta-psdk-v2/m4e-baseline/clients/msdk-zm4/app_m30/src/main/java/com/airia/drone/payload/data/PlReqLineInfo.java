package com.airia.drone.payload.data;

public class PlReqLineInfo {
    public static final int PAGE_SIZE = 10;
    public static final int TYPE_POINT_CLOUD = 1;
    public static final int TYPE_REPORT = 2;

    private Integer page_num;
    private Integer page_size;
    private Integer type;

    public PlReqLineInfo() {}

    public static PlReqLineInfo buildDef() {
        PlReqLineInfo item = new PlReqLineInfo();
        item.setPage_num(0);
        item.setPage_size(PAGE_SIZE);
        return item;
    }

    public static PlReqLineInfo buildDef(int type) {
        PlReqLineInfo item = buildDef();
        item.setType(type);
        return item;
    }

    public void increasePageNum() {
        page_num++;
    }

    public Integer getPage_num() {
        return page_num;
    }

    public void setPage_num(Integer page_num) {
        this.page_num = page_num;
    }

    public Integer getPage_size() {
        return page_size;
    }

    public void setPage_size(Integer page_size) {
        this.page_size = page_size;
    }

    public Integer getType() {
        return type;
    }

    public void setType(Integer type) {
        this.type = type;
    }
    
    @Override
    public String toString() {
        return "PlReqLineInfo{" +
                "page_num=" + page_num +
                ", page_size=" + page_size +
                ", type=" + type +
                '}';
    }
}
