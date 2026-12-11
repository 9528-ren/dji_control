#include <jni.h>
#include "pcd/include/ztgeographycoordinatetransform.h"

#ifdef __cplusplus
extern "C" {
#endif

JNIEXPORT jlong JNICALL
Java_com_airia_drone_payload_jni_ZtGeographyCoordinateTransform_createNativeObject(
        JNIEnv *env, jobject /* this */, jchar type) {
    return (jlong) new ZtGeographyCoordinateTransform(static_cast<char>(type));
}

JNIEXPORT void JNICALL
Java_com_airia_drone_payload_jni_ZtGeographyCoordinateTransform_destroyNativeObject(
        JNIEnv *env, jobject /* this */, jlong nativePtr) {
    if (nativePtr != 0) {
        delete (ZtGeographyCoordinateTransform *) nativePtr;
    }
}

JNIEXPORT jboolean JNICALL
Java_com_airia_drone_payload_jni_ZtGeographyCoordinateTransform_xy2bl(
        JNIEnv *env, jobject /* this */, jlong nativePtr,
        jdouble x, jdouble y, jdoubleArray result) {
    auto *transform = (ZtGeographyCoordinateTransform *) nativePtr;
    if (transform == nullptr) return JNI_FALSE;

    double lat, lon;
    bool success = transform->XY2BL(x, y, lat, lon);

    if (success) {
        jdouble values[] = {lat, lon};
        env->SetDoubleArrayRegion(result, 0, 2, values);
    }

    return success ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_airia_drone_payload_jni_ZtGeographyCoordinateTransform_bl2xy(
        JNIEnv *env, jobject /* this */, jlong nativePtr,
        jdouble lat, jdouble lon, jdoubleArray result) {
    auto *transform = (ZtGeographyCoordinateTransform *) nativePtr;
    if (transform == nullptr) return JNI_FALSE;

    double x, y;
    bool success = transform->BL2XY(lat, lon, x, y);

    if (success) {
        jdouble values[] = {x, y};
        env->SetDoubleArrayRegion(result, 0, 2, values);
    }

    return success ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_airia_drone_payload_jni_ZtGeographyCoordinateTransform_xyz2blh(
        JNIEnv *env, jobject /* this */, jlong nativePtr,
        jdouble x, jdouble y, jdouble z, jdoubleArray result) {
    auto *transform = (ZtGeographyCoordinateTransform *) nativePtr;
    if (transform == nullptr) return JNI_FALSE;

    double lat, lon, ht;
    bool success = transform->XYZ2BLH(x, y, z, lat, lon, ht);

    if (success) {
        jdouble values[] = {lat, lon, ht};
        env->SetDoubleArrayRegion(result, 0, 3, values);
    }

    return success ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_airia_drone_payload_jni_ZtGeographyCoordinateTransform_blh2xyz(
        JNIEnv *env, jobject /* this */, jlong nativePtr,
        jdouble lat, jdouble lon, jdouble ht, jdoubleArray result) {
    auto *transform = (ZtGeographyCoordinateTransform *) nativePtr;
    if (transform == nullptr) return JNI_FALSE;

    double x, y, z;
    bool success = transform->BLH2XYZ(lat, lon, ht, x, y, z);

    if (success) {
        jdouble values[] = {x, y, z};
        env->SetDoubleArrayRegion(result, 0, 3, values);
    }

    return success ? JNI_TRUE : JNI_FALSE;
}

#ifdef __cplusplus
}
#endif