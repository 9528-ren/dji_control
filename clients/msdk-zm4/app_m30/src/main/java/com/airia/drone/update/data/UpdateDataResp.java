package com.airia.drone.update.data;

import android.text.TextUtils;

import com.airia.drone.BuildConfig;
import com.airia.drone.application.App;
import com.airia.drone.update.UpdateMessage;
import com.fczw.aipatrol.util.GsonUtil;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.tencent.mars.xlog.Log;

import java.io.Serializable;

import com.google.gson.annotations.SerializedName;

public class UpdateDataResp implements Serializable {
    public int code;
    public boolean err;
    @SerializedName(value = "msg", alternate = {"message"})
    public String msg;
    public String req_id;
    public UpdateDetail data;

    @Override
    public String toString() {
        return "UpdateDataResp{" +
                "code=" + code +
                ", err=" + err +
                ", msg='" + msg + '\'' +
                ", req_id='" + req_id + '\'' +
                ", data=" + data +
                '}';
    }

    public static class UpdateDetail implements Serializable {
        public int id;
        public String version;
        public int version_code;
        public String file_name;
        public long file_size;
        public String file_hash;
        public String changelog;
        public String release_notes;
        public String min_version;
        public boolean force_upgrade;
        public boolean is_stable;
        public String download_url;
        public String published_at;

        // Legacy fields for compatibility if needed, or remove them if confirmed unused elsewhere except UpdateDialog
        // public String has_release_published;
        // public boolean force_update;
        // public String published_version;
        // public String update_desc;
        // public String size;

        public boolean canUpdate() {
            if (TextUtils.isEmpty(version)) {
                Log.i("升级处理", "无需升级");
                return false;
            }

            // Use version_code if available and local version code is available
            int localVersionCode = BuildConfig.VERSION_CODE;
            if (version_code > 0) {
                Log.i("升级处理", "版本号对比 接口返回Code=" + version_code + " 本地Code=" + localVersionCode);
                return version_code > localVersionCode;
            }

            // Fallback to semantic version comparison
            String sb_onLine = extractVersion(version);
            String sb_mine = extractVersion(BuildConfig.VERSION_NAME);

            Log.i("升级处理", "版本号对比 接口返回=" + version + ",处理后=" + sb_onLine + " 本地版本号=" + BuildConfig.VERSION_NAME + "   本地版本处理后=" + sb_mine);
            return compareVersions(sb_onLine, sb_mine) > 0;
        }

        /**
         * 比较两个版本号（仅比较下划线前部分）
         * @param version1 版本字符串1，如 "5.12.002_0321_base"
         * @param version2 版本字符串2，如 "5.9.002_0321_base"
         * @return 1: version1 > version2, -1: version1 < version2, 0: 相等
         */
        public static int compareVersions(String version1, String version2) {
            // 分割版本号
            String[] v1Parts = version1.split("\\.");
            String[] v2Parts = version2.split("\\.");

            int maxLength = Math.max(v1Parts.length, v2Parts.length);

            for (int i = 0; i < maxLength; i++) {
                // 获取当前分段数值，缺失部分补0
                int num1 = (i < v1Parts.length) ? Integer.parseInt(v1Parts[i]) : 0;
                int num2 = (i < v2Parts.length) ? Integer.parseInt(v2Parts[i]) : 0;

                // 比较当前分段
                if (num1 != num2) {
                    return Integer.compare(num1, num2);
                }
            }
            return 0; // 所有分段均相等
        }

        //提取以V到_之间的有效字符串
        public static String extractVersion(String input) {
            if (input == null || input.isEmpty()) {
                return "";
            }

            // Clean up version string if it contains common prefixes like 'v' or 'V'
            String cleaned = input.toLowerCase();
            int vIndex = cleaned.indexOf('v');
            if (vIndex != -1) {
                cleaned = cleaned.substring(vIndex + 1);
            }

            // Remove any suffix after '_' or '-'
            int underscoreIndex = cleaned.indexOf('_');
            if (underscoreIndex != -1) {
                cleaned = cleaned.substring(0, underscoreIndex);
            }
            int dashIndex = cleaned.indexOf('-');
            if (dashIndex != -1) {
                cleaned = cleaned.substring(0, dashIndex);
            }

            return cleaned;
        }

        public UpdateMessage generateMsg() {
            UpdateMessage message = new UpdateMessage();
            // download_url from new API is a full URL
            message.urlPath = download_url;
            message.version = version;
            // Convert bytes to MB string for compatibility with UpdateDialog
            double sizeInMb = file_size / (1024.0 * 1024.0);
            message.size = String.format(java.util.Locale.US, "%.2f MB", sizeInMb);
            message.tip = !TextUtils.isEmpty(release_notes) ? release_notes : changelog;
            message.isForce = force_upgrade;
            try {
                Log.i("升级处理信息详情", GsonUtil.getJsonString(message));
            } catch (Exception e) {

            }
            return message;
        }

        @Override
        public String toString() {
            return "UpdateDetail{" +
                    "id=" + id +
                    ", version='" + version + '\'' +
                    ", version_code=" + version_code +
                    ", file_name='" + file_name + '\'' +
                    ", file_size=" + file_size +
                    ", force_upgrade=" + force_upgrade +
                    ", download_url='" + download_url + '\'' +
                    ", release_notes='" + release_notes + '\'' +
                    '}';
        }
    }
}
