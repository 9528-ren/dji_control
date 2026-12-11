package dji.v5.ux.thermalCamera;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import dji.sdk.keyvalue.value.common.CameraLensType;
import dji.sdk.keyvalue.value.common.ComponentIndexType;
import dji.v5.ux.thermaldata.CameraThermalData;

/** [STUB] 补全：原工程定制 UXSDK 中的热成像设置面板。空视图，不显示任何内容。 */
public class CameraThermalPanelWidget extends FrameLayout {
    public CameraThermalPanelWidget(Context context) { this(context, null); }
    public CameraThermalPanelWidget(Context context, AttributeSet attrs) { this(context, attrs, 0); }
    public CameraThermalPanelWidget(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

    public void updateCameraSource(ComponentIndexType devicePosition, CameraLensType lensType) { }
    public void updateStatus(CameraThermalData data) { }
}
