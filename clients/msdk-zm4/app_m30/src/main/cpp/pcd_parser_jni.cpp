#include <jni.h>
#include <vector>
#include <string>
#include "pcd/include/pcd_parser.h"

#ifdef __cplusplus
extern "C" {
#endif

JNIEXPORT jlong JNICALL
Java_com_airia_drone_payload_jni_PCDParser_createNativeObject(
        JNIEnv *env, jobject /* this */) {
    return (jlong) new PCDParser();
}

JNIEXPORT void JNICALL
Java_com_airia_drone_payload_jni_PCDParser_destroyNativeObject(
        JNIEnv *env, jobject /* this */, jlong nativePtr) {
    if (nativePtr != 0) {
        delete (PCDParser *) nativePtr;
    }
}

JNIEXPORT jboolean JNICALL
Java_com_airia_drone_payload_jni_PCDParser_nativeLoadFromFile(
        JNIEnv *env, jobject /* this */, jlong nativePtr,
        jstring filePath, jobject pointList) {
    auto *parser = (PCDParser *) nativePtr;
    if (parser == nullptr) {
        return JNI_FALSE;
    }

    const char *filePathStr = env->GetStringUTFChars(filePath, nullptr);
    if (filePathStr == nullptr) {
        return JNI_FALSE;
    }

    std::vector<PointXYZRGB> points;
    bool success = parser->loadFromFile(filePathStr, points);
    env->ReleaseStringUTFChars(filePath, filePathStr);

    if (!success) {
        return JNI_FALSE;
    }

    // Get the List class and its methods
    jclass listClass = env->GetObjectClass(pointList);
    jmethodID addMethod = env->GetMethodID(listClass, "add", "(Ljava/lang/Object;)Z");
    jclass pointClass = env->FindClass("com/airia/drone/payload/jni/PointXYZRGB");
    jmethodID pointConstructor = env->GetMethodID(pointClass, "<init>", "(FFFCCC)V");

    // Add all points to the Java list
    for (const auto &point : points) {
        jobject jPoint = env->NewObject(pointClass, pointConstructor,
                                      point.x, point.y, point.z, point.r, point.g, point.b);
        env->CallBooleanMethod(pointList, addMethod, jPoint);
        env->DeleteLocalRef(jPoint);
    }

    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_airia_drone_payload_jni_PCDParser_nativeLoadFromFileWithTransform(
        JNIEnv *env, jobject /* this */, jlong nativePtr,
        jstring filePath, jobject pointList) {
    auto *parser = (PCDParser *) nativePtr;
    if (parser == nullptr) {
        return JNI_FALSE;
    }

    const char *filePathStr = env->GetStringUTFChars(filePath, nullptr);
    if (filePathStr == nullptr) {
        return JNI_FALSE;
    }

    std::vector<PointXYZRGB> points;
    bool success = parser->loadFromFileWithTransform(filePathStr, points);
    env->ReleaseStringUTFChars(filePath, filePathStr);

    if (!success) {
        return JNI_FALSE;
    }

    // Get the List class and its methods
    jclass listClass = env->GetObjectClass(pointList);
    jmethodID addMethod = env->GetMethodID(listClass, "add", "(Ljava/lang/Object;)Z");
    jclass pointClass = env->FindClass("com/airia/drone/payload/jni/PointXYZRGB");
    jmethodID pointConstructor = env->GetMethodID(pointClass, "<init>", "(FFFCCC)V");

    // Add all points to the Java list
    for (const auto &point : points) {
        jobject jPoint = env->NewObject(pointClass, pointConstructor,
                                      point.x, point.y, point.z, point.r, point.g, point.b);
        env->CallBooleanMethod(pointList, addMethod, jPoint);
        env->DeleteLocalRef(jPoint);
    }

    return JNI_TRUE;
}



#ifdef __cplusplus
}
#endif