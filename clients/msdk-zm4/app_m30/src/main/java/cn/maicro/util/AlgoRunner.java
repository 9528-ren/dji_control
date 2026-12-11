package cn.maicro.util;

import android.graphics.Bitmap;

import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;

import cn.maicro.ai.AlgoRunnerJNI;
import cn.maicro.ai.WrappedByteArray;
import cn.maicro.fb.AiResults;

public class AlgoRunner extends AlgoRunnerJNI {

    public AlgoRunner(@NotNull String libPath, @NotNull byte[] modelData) {
        int ret = Init(algoHdl, libPath, modelData);
        if (ret != 0) {
            algoHdl[0] = 0;
        }
    }

    @Override
    protected void finalize() throws Throwable {
        super.finalize();
        if (algoHdl[0] == 0) {
            return;
        }
        Release(algoHdl[0]);
        algoHdl[0] = 0;
    }

    public boolean IsAvailable() {
        return algoHdl[0] != 0;
    }

    /**
     * @param aiResultsFb
     * @param img
     * @param inferFlag   针对不同的lib，flag的配置输出有所不同
     * @return -1为失败，>=0为成功
     *
     * @implSpec libpower_transmission_35kv_impl: 输电35kV通用检测库
     * bit0:启用塔头分类
     * bit1：启用塔顶、悬挂绝缘子旋转框分类 【【【【!!!!!!!建议需要这个功能时inferFlag设为6，效率更高!!!!!!!】】】】
     * bit2：禁用部件检测，由于不再检测塔头，所以也禁用了塔头分类，主要是配合bit1使用，提高旋转框检测效率
     *
     * @implSpec libpower_transmission_110kv_impl: 输电110kV以上的通用检测库
     * bit0:启用塔头分类
     * bit1：启用塔顶、悬挂绝缘子旋转框分类 【【【【!!!!!!!建议需要这个功能时inferFlag设为6，效率更高!!!!!!!】】】】
     * bit2：禁用部件检测，由于不再检测塔头，所以也禁用了塔头分类，主要是配合bit1使用，提高旋转框检测效率
     *
     * @implSpec libdistribution_network_impl：配网通用检测库
     * bit0：启用绝缘子缺陷分类
     * bit1：启用悬式绝缘子（横串）关键点检测，也就是耐张线的导线识别，准确性较高
     * bit2：启用其他绝缘子（一般指支撑绝缘子）关键点检测，准确性不高
     *
     * @implSpec libwind_turbine_impl：风机检测库
     * bit0：启用风机叶片关键点检测，用以确定风机叶片方向
     */
    public int Inference(@NotNull WrappedByteArray aiResultsFb, @NotNull Bitmap img, long inferFlag) {
        assert IsAvailable();
        if (algoHdl[0] == 0) {
            return -1;
        }
        return Inference(algoHdl[0], aiResultsFb, img, inferFlag);
    }

    public String AlgoVersion() {
        if (algoHdl[0] == 0) {
            return null;
        }
        return AlgoVersion(algoHdl[0]);
    }

    public static AiResults GetAiResults(@NotNull WrappedByteArray ai_result) {
        ByteBuffer byteBuffer = ByteBuffer.wrap(ai_result.data, 0, ai_result.size);
        assert AiResults.AiResultsBufferHasIdentifier(byteBuffer);
        return AiResults.getRootAsAiResults(byteBuffer);
    }

    private final long[] algoHdl = {0};
}
