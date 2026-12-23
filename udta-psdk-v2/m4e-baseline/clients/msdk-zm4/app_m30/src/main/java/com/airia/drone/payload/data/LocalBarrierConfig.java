package com.airia.drone.payload.data;

public class LocalBarrierConfig {
    private int level1MaxOffset;
    private int level1MinOffset;
    private int level2MaxOffset;
    private int level2MinOffset;
    private int level3MaxOffset;
    private int level3MinOffset;

    public static LocalBarrierConfig buildDef() {
        LocalBarrierConfig item = new LocalBarrierConfig();
        item.level1MaxOffset = 200;
        item.level1MinOffset = 200;
        return item;
    }

    public static LocalBarrierConfig buildLevel1(int offset) {
        LocalBarrierConfig item = new LocalBarrierConfig();
        item.level1MaxOffset = offset;
        item.level1MinOffset = offset;
        return item;
    }

    public LocalBarrierConfig() {}

    public int getLevel1MaxOffset() {
        return level1MaxOffset;
    }

    public int getLevel1MinOffset() {
        return level1MinOffset;
    }

    public int getLevel2MaxOffset() {
        return level2MaxOffset;
    }

    public int getLevel2MinOffset() {
        return level2MinOffset;
    }

    public int getLevel3MaxOffset() {
        return level3MaxOffset;
    }

    public int getLevel3MinOffset() {
        return level3MinOffset;
    }

    public void setLevel1MaxOffset(int level1MaxOffset) {
        this.level1MaxOffset = level1MaxOffset;
    }

    public void setLevel1MinOffset(int level1MinOffset) {
        this.level1MinOffset = level1MinOffset;
    }

    public void setLevel2MaxOffset(int level2MaxOffset) {
        this.level2MaxOffset = level2MaxOffset;
    }

    public void setLevel2MinOffset(int level2MinOffset) {
        this.level2MinOffset = level2MinOffset;
    }

    public void setLevel3MaxOffset(int level3MaxOffset) {
        this.level3MaxOffset = level3MaxOffset;
    }

    public void setLevel3MinOffset(int level3MinOffset) {
        this.level3MinOffset = level3MinOffset;
    }

    @Override
    public String toString() {
        return "LocalBarrierConfig{" +
                "level1MaxOffset=" + level1MaxOffset +
                ", level1MinOffset=" + level1MinOffset +
                ", level2MaxOffset=" + level2MaxOffset +
                ", level2MinOffset=" + level2MinOffset +
                ", level3MaxOffset=" + level3MaxOffset +
                ", level3MinOffset=" + level3MinOffset +
                '}';
    }
}
