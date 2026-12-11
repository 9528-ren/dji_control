package dji.v5.ux.cameracore.widget.fpvinteraction;

/** [STUB] 补全：原工程定制 UXSDK 中的图传触摸交互回调。签名取自调用方。当前版本不会触发任何回调。 */
public interface TouchTargetListener {
    void onTouchTarget(float xProportion, float yProportion);
    void onRectDraw(float startXp, float startYp, float endXp, float endYp, float slopDegree);
    void onSectionLocked(double startXp, double startYp, double endXp, double endYp);
    void onDrawTargetPath(double pathLength, double slopDegree);
    void onTouchStart();
}
