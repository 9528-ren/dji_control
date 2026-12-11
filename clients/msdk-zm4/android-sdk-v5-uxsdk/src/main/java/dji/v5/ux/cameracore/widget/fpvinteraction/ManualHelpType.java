package dji.v5.ux.cameracore.widget.fpvinteraction;

/**
 * [STUB] 补全：原工程定制 UXSDK 中的手动辅助类型。常量名取自调用方，描述为推测值。
 */
public enum ManualHelpType {
    NONE("无"),
    DrawRect("框选目标"),
    DrawTargetPath("绘制目标路径"),
    DragTarget("拖动目标"),
    DrawDirection("绘制方向"),
    MakeSection("选择区段"),
    ManualFlyHelpStage("手动飞行辅助");

    public final String description;

    ManualHelpType(String description) {
        this.description = description;
    }

    public static final ManualHelpType[] totalManualHelpTypes = values();
}
