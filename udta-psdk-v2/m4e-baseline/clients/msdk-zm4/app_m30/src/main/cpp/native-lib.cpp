#include <jni.h>
#include <string>
#include <vector>
#include <android/log.h>
#include "include/rtk_wrapper.h"


#define TAG "Maicro@rtk" // 这个是自定义的LOG的标识
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG,TAG ,__VA_ARGS__) // 定义LOGD类型
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,TAG ,__VA_ARGS__) // 定义LOGI类型
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR,TAG ,__VA_ARGS__) // 定义LOGI类型


extern "C" {


static jobject rtk_sdk_obj;
static JavaVM *gJavaVM;
static jclass pos_binding_clz;


JNIEnv *get_env(int *attach) {
    if (gJavaVM == nullptr) {
        return nullptr;
    }
    *attach = 0;
    JNIEnv *jniEnv = nullptr;
    int status = gJavaVM->GetEnv((void **) &jniEnv, JNI_VERSION_1_6);
    if (status == JNI_EDETACHED || jniEnv == nullptr) {
        status = gJavaVM->AttachCurrentThread(&jniEnv, nullptr);
        if (status < 0) {
            jniEnv = nullptr;
        } else {
            *attach = 1;
        }
    }
    return jniEnv;
}

void del_env() {
    gJavaVM->DetachCurrentThread();
}

jstring chartojstring(JNIEnv *env, char *pat) {
    jclass strClass = env->FindClass("java/lang/String");
    jmethodID ctorID = env->GetMethodID(strClass, "<init>", "([BLjava/lang/String;)V");
    jbyteArray bytes = env->NewByteArray(strlen(pat));
    env->SetByteArrayRegion(bytes, 0, strlen(pat), (jbyte *) pat);
    jstring encoding = env->NewStringUTF("utf-8");
    return (jstring) env->NewObject(strClass, ctorID, bytes, encoding);
}

void registerRtkEventCallback(int event, void *obj) {
    // 使用 RTK_EVENT_CB
    LOGD("registerRtkEventCallback start");

    int attach = 0;
    JNIEnv *env = get_env(&attach);

    if (!env) {
        return;
    }

    jint ret = env->PushLocalFrame(10);
    if (ret != JNI_OK) {
        return;
    }

    jclass rtkClass = env->GetObjectClass(rtk_sdk_obj);

    jmethodID method = env->GetMethodID(rtkClass, "nativeRtkEventCallback",
                                        "(I)V");
    if (!method) {
        LOGE("In %s failed to get notifyCompressStatus method ID test", __func__);
        if (attach == 1) {
            del_env();
        }
        return;
    } else {
        LOGI("In %s get notifyCompressStatus method ID test", __func__);
    }

    env->CallVoidMethod(rtk_sdk_obj, method, event);
    env->PopLocalFrame(nullptr);
    if (attach == 1) {
        del_env();
    }

}

void registerRtkDataCallback(const char *data, int len, void *obj) {
    LOGD("registerRtkDataCallback len: %d", len);
    for(int i=0; i<10; ++i)
        LOGD("%02x", data[i]);

    int attach = 0;
    JNIEnv *env = get_env(&attach);

    if (!env) {
        return;
    }

    jint ret = env->PushLocalFrame(10);
    if (ret != JNI_OK) {
        return;
    }
    jbyteArray byteArray = env->NewByteArray(len);
    // 创建中间数组
    jbyte* bytes = new jbyte[len];
    // 复制数据
    std::memcpy(bytes, data, len);
    // 将本地byte数组复制到Java的byte数组
    env->SetByteArrayRegion(byteArray, 0, len, bytes);


    jclass rtkClass = env->GetObjectClass(rtk_sdk_obj);

    jmethodID method = env->GetMethodID(rtkClass, "nativeRtkDataCallback",
                                        "([BI)V");
    if (!method) {
        LOGE("In %s failed to get notifyCompressStatus method ID test", __func__);
        if (attach == 1) {
            del_env();
        }
        return;
    } else {
        LOGI("In %s get notifyCompressStatus method ID test", __func__);
    }

    env->CallVoidMethod(rtk_sdk_obj, method, byteArray,len);


    env->PopLocalFrame(nullptr);
    if (attach == 1) {
        del_env();
    }


}

char *jstringtochar(JNIEnv *env, jstring jstr) {
    char *rtn = NULL;
    jclass clsstring = env->FindClass("java/lang/String");
    jstring strencode = env->NewStringUTF("utf-8");
    jmethodID mid = env->GetMethodID(clsstring, "getBytes", "(Ljava/lang/String;)[B");
    jbyteArray barr = (jbyteArray) env->CallObjectMethod(jstr, mid, strencode);
    jsize alen = env->GetArrayLength(barr);
    jbyte *ba = env->GetByteArrayElements(barr, JNI_FALSE);
    if (alen > 0) {
        rtn = (char *) malloc(alen + 1);
        memcpy(rtn, ba, alen);
        rtn[alen] = 0;
    }
    env->ReleaseByteArrayElements(barr, ba, 0);
    return rtn;
}

JNIEXPORT void JNICALL
Java_rtk_MaicroRtkApi_Init(JNIEnv *env, jobject thiz, jstring host, jint port, jstring usr,
                                    jstring passwd, jstring mnt) {
    char *hostC = const_cast<char *>(env->GetStringUTFChars(host, NULL));
    char *usrC = const_cast<char *>(env->GetStringUTFChars(usr, NULL));
    char *passwdC = const_cast<char *>(env->GetStringUTFChars(passwd, NULL));
    char *mntC = const_cast<char *>(env->GetStringUTFChars(mnt, NULL));

    maicroRTKInit(hostC, port, usrC, passwdC, mntC,
                  registerRtkDataCallback,
                  registerRtkEventCallback, nullptr);

    env->ReleaseStringUTFChars(host, hostC);
    env->ReleaseStringUTFChars(usr, usrC);
    env->ReleaseStringUTFChars(passwd, passwdC);
    env->ReleaseStringUTFChars(mnt, mntC);

    if (rtk_sdk_obj == nullptr) {
        rtk_sdk_obj = env->NewGlobalRef(thiz);
    }

    if (pos_binding_clz == nullptr) {
        jclass rc_clz = env->FindClass("rtk/MaicroRtkPosition");
        pos_binding_clz = (jclass) env->NewGlobalRef(rc_clz);
    }

    //registerRtkDataCallback("sda", 0, nullptr);

    LOGD("maicroRTKInit finish");

}

JNIEXPORT void JNICALL
Java_rtk_MaicroRtkApi_maicroRTKDeInit(JNIEnv *env, jobject thiz) {
    maicroRTKDeInit();
}

jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    gJavaVM = vm;
    JNIEnv *env = nullptr;
    int registerResult = vm->GetEnv((void **) &env, JNI_VERSION_1_6);
    if (registerResult != JNI_OK) {
        return -1;
    }
    LOGD("JNI loaded");
    return JNI_VERSION_1_6;
}

void JNI_OnUnload(JavaVM *vm, void *reserved) {
    JNIEnv *env;
    (void) reserved;
    if (vm->GetEnv((void **) &env, JNI_VERSION_1_6) != JNI_OK) {
        LOGE("Failed to get the environment using GetEnv()");
        return;
    }
    LOGI("JNI on unload");
    env->DeleteGlobalRef(rtk_sdk_obj);
    env->DeleteGlobalRef(pos_binding_clz);
}

JNIEXPORT void JNICALL
Java_rtk_MaicroRtkApi_maicroRTKRawDataFeed(JNIEnv *env, jobject thiz, jbyteArray bytes, jint len) {
    char* sizeStr = (char*)(*env).GetByteArrayElements(bytes,nullptr);
    maicroRTKRawDataFeed(sizeStr, len);
    jstring strencode = env->NewStringUTF("utf-8");
    LOGI("Java_rtk_MaicroRtkApi_maicroRTKRawDataFeed  %s", sizeStr);
}

JNIEXPORT jobject JNICALL
Java_rtk_MaicroRtkApi_getRTKPosition(JNIEnv *env, jobject thiz,jobject maicroRtk) {
    T_MaicroRtkPosition cpp_position = QueryMaicroRtkPos();

    jclass myClass = env->FindClass("rtk/MaicroRtkPosition");

    // 创建Java对象
//    jmethodID constructor = env->GetMethodID(pos_binding_clz, "<init>", "()V");
//    jobject java_position = env->NewObject(pos_binding_clz, constructor);

    jfieldID lonField = env->GetFieldID(myClass, "lon", "D");
    jfieldID latField = env->GetFieldID(myClass, "lat", "D");
    jfieldID altField = env->GetFieldID(myClass, "alt", "D");
    jfieldID posQualityField = env->GetFieldID(myClass, "posQuality", "I");
    jfieldID numSatellitesField = env->GetFieldID(myClass, "numSatellites", "I");
    jfieldID latStdField = env->GetFieldID(myClass, "latStd", "D");
    jfieldID lonStdField = env->GetFieldID(myClass, "lonStd", "D");
    jfieldID altStdField = env->GetFieldID(myClass, "altStd", "D");
    jfieldID timeStampField = env->GetFieldID(myClass, "timeStamp", "Ljava/lang/String;");

    jstring j_timeStamp = env->NewStringUTF(std::to_string(cpp_position.timeStamp).c_str());

    env->SetDoubleField(maicroRtk, lonField, cpp_position.lon);
    LOGD(" lonField ");
    env->SetDoubleField(maicroRtk, latField, cpp_position.lat);
    LOGD(" latField ");
    env->SetDoubleField(maicroRtk, altField, cpp_position.alt);
    LOGD(" altField ");
    env->SetIntField(maicroRtk, posQualityField, cpp_position.posQuality);
    env->SetIntField(maicroRtk, numSatellitesField, cpp_position.numSatellites);
    env->SetDoubleField(maicroRtk, lonStdField, cpp_position.latStd);
    LOGD(" lonStdField %f, %f, %f", cpp_position.lon, cpp_position.lat, cpp_position.alt);
    env->SetDoubleField(maicroRtk, latStdField, cpp_position.lonStd);
    LOGD(" latStdField ");
    env->SetDoubleField(maicroRtk, altStdField, cpp_position.altStd);
    LOGD(" altStdField ");
    env->SetObjectField(maicroRtk, timeStampField, j_timeStamp);

    return maicroRtk;
}

}
