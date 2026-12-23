#include <jni.h>
#include <vector>
#include <sstream>
#include "pcd/include/compress_data.h"
#include "pcd/include/common_point_types.h"
#include <android/log.h>
#include <iomanip>
#include <fstream>

#define TAG "native@pcd_compressor" // 这个是自定义的LOG的标识
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG,TAG ,__VA_ARGS__) // 定义LOGD类型
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,TAG ,__VA_ARGS__) // 定义LOGI类型
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR,TAG ,__VA_ARGS__) // 定义LOGI类型

#ifdef __cplusplus
extern "C" {
#endif

// Helper function to convert Java List<PointXYZRGB> to std::vector<PointXYZRGB>
std::vector<PointXYZRGB> convertJavaPoints(JNIEnv *env, jobject pointList) {
    std::vector<PointXYZRGB> points;
    
    jclass listClass = env->GetObjectClass(pointList);
    jmethodID sizeMethod = env->GetMethodID(listClass, "size", "()I");
    jmethodID getMethod = env->GetMethodID(listClass, "get", "(I)Ljava/lang/Object;");
    
    jint size = env->CallIntMethod(pointList, sizeMethod);
    points.reserve(size);
    
    jclass pointClass = env->FindClass("com/airia/drone/payload/jni/PointXYZRGB");
    jfieldID xField = env->GetFieldID(pointClass, "x", "F");
    jfieldID yField = env->GetFieldID(pointClass, "y", "F");
    jfieldID zField = env->GetFieldID(pointClass, "z", "F");
    jfieldID rField = env->GetFieldID(pointClass, "r", "C");
    jfieldID gField = env->GetFieldID(pointClass, "g", "C");
    jfieldID bField = env->GetFieldID(pointClass, "b", "C");
    
    for (jint i = 0; i < size; i++) {
        jobject pointObj = env->CallObjectMethod(pointList, getMethod, i);
        PointXYZRGB point;
        point.x = env->GetFloatField(pointObj, xField);
        point.y = env->GetFloatField(pointObj, yField);
        point.z = env->GetFloatField(pointObj, zField);
        point.r = static_cast<uint8_t>(env->GetCharField(pointObj, rField));
        point.g = static_cast<uint8_t>(env->GetCharField(pointObj, gField));
        point.b = static_cast<uint8_t>(env->GetCharField(pointObj, bField));
        points.push_back(point);
        env->DeleteLocalRef(pointObj);
    }
    
    return points;
}

JNIEXPORT jlong JNICALL
Java_com_airia_drone_payload_jni_PCDCompressor_createNativeObject(
    JNIEnv *env, jobject /* this */) {
    return reinterpret_cast<jlong>(new PCDCompressor());
}

JNIEXPORT void JNICALL
Java_com_airia_drone_payload_jni_PCDCompressor_destroyNativeObject(
    JNIEnv *env, jobject /* this */, jlong nativePtr) {
    if (nativePtr != 0) {
        delete reinterpret_cast<PCDCompressor*>(nativePtr);
    }
}

JNIEXPORT jbyteArray JNICALL
Java_com_airia_drone_payload_jni_PCDCompressor_nativeCompress(
    JNIEnv *env, jobject /* this */, jlong nativePtr, jobject pointList) {
    
    auto *compressor = reinterpret_cast<PCDCompressor*>(nativePtr);
    if (compressor == nullptr || pointList == nullptr) {
        return nullptr;
    }

    try {
        // Convert Java List<PointXYZRGB> to std::vector<PointXYZRGB>
        std::vector<PointXYZRGB> points = convertJavaPoints(env, pointList);
        
        // Compress to memory stream
        std::ostringstream oss(std::ios::binary);
        compressor->compressData(points, oss);
        std::string compressedData = oss.str();
        
        // Convert to Java byte array
        jbyteArray result = env->NewByteArray(compressedData.size());
        env->SetByteArrayRegion(result, 0, compressedData.size(), 
                              reinterpret_cast<const jbyte*>(compressedData.data()));
        return result;
    } catch (...) {
        return nullptr;
    }
}

JNIEXPORT jobject JNICALL
Java_com_airia_drone_payload_jni_PCDCompressor_nativeDecompress(
    JNIEnv *env, jobject /* this */, jlong nativePtr, jbyteArray data) {
    
    auto *compressor = reinterpret_cast<PCDCompressor*>(nativePtr);
    if (compressor == nullptr || data == nullptr) {
        return nullptr;
    }

    try {
        // Get byte array data
        jsize length = env->GetArrayLength(data);
        jbyte *bytes = env->GetByteArrayElements(data, nullptr);
        
        // Create input stream from byte array
        std::vector<char> compressedData(bytes, bytes + length);
        std::istringstream iss(std::string(compressedData.begin(), compressedData.end()), std::ios::binary);


        /* std::stringstream ss;
        std::string hex;
        for(unsigned char c : compressedData)
        {
            ss << std::hex << std::setw(2) << std::setfill('0') << static_cast<int>(c);
        }
        hex = ss.str();
        LOGI("nativeDecompress: compressed data:%s", hex.c_str()); */
        
        // Create Java ArrayList to store results
        jclass arrayListClass = env->FindClass("java/util/ArrayList");
        jmethodID arrayListCtor = env->GetMethodID(arrayListClass, "<init>", "()V");
        jmethodID addMethod = env->GetMethodID(arrayListClass, "add", "(Ljava/lang/Object;)Z");
        jobject result = env->NewObject(arrayListClass, arrayListCtor);
        
        // Get PointXYZRGB class and constructor
        jclass pointClass = env->FindClass("com/airia/drone/payload/jni/PointXYZRGB");
        jmethodID pointCtor = env->GetMethodID(pointClass, "<init>", "(FFFCCC)V");
        
        // Decompress with callback
        compressor->decompressData(iss, [&](double x, double y, double z, uint8_t r, uint8_t g, uint8_t b) {
            // Create Java PointXYZRGB object
            jobject point = env->NewObject(pointClass, pointCtor,
                static_cast<jfloat>(x),
                static_cast<jfloat>(y),
                static_cast<jfloat>(z),
                r,
                g,
                b);
            
            // Add to result list
            if (point != nullptr) {
                env->CallBooleanMethod(result, addMethod, point);
                env->DeleteLocalRef(point);
            }
        });
        
        env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
        return result;
    } catch (...) {
        return nullptr;
    }
}


// Global reference to the DecompressDataCallback class and method ID
static jclass g_decompressCallbackClass = nullptr;
static jmethodID g_onDecompressDataMethod = nullptr;

// Global reference to manage the callback object
class CallbackWrapper {
public:
  CallbackWrapper(JNIEnv *env, jobject callback) {
    m_env = env;
    m_callback = env->NewGlobalRef(callback);
  }

  ~CallbackWrapper() {
    if (m_env && m_callback) {
      m_env->DeleteGlobalRef(m_callback);
    }
  }

  void onDecompressData(const float* xyz,
                        const float* rgb,
                        int xyzSize, int rgbSize) {
    if (!m_env || !m_callback || xyzSize < 1 || rgbSize < 1)
      return;

    // Create float arrays for xyz and rgb
    jfloatArray xyzArray = m_env->NewFloatArray(xyzSize);
    jfloatArray rgbArray = m_env->NewFloatArray(rgbSize);

    if (xyzArray && rgbArray) {
      // Fill xyz array
      m_env->SetFloatArrayRegion(xyzArray, 0, xyzSize, xyz);

      // Convert RGB from 0-255 to 0.0-1.0 range
      m_env->SetFloatArrayRegion(rgbArray, 0, rgbSize, rgb);

      // Call the Java callback
      m_env->CallVoidMethod(m_callback, g_onDecompressDataMethod, xyzArray,
                            rgbArray);

      // Check for exceptions
      if (m_env->ExceptionCheck()) {
        m_env->ExceptionDescribe();
        m_env->ExceptionClear();
      }
    }

    // Clean up local references
    if (xyzArray)
      m_env->DeleteLocalRef(xyzArray);
    if (rgbArray)
      m_env->DeleteLocalRef(rgbArray);
  }

private:
  JNIEnv *m_env = nullptr;
  jobject m_callback = nullptr;
};

JNIEXPORT void JNICALL
Java_com_airia_drone_payload_jni_PCDCompressor_nativeDecompressFile__JLjava_lang_String_2ILcom_airia_drone_payload_jni_DecompressDataCallback_2(
    JNIEnv *env, jobject /* this */, jlong nativePtr, jstring filePath,
    jint pointNumPerCallback, jobject callback) {
  if (pointNumPerCallback < 1) {
    LOGE("Invalid pointNumPerCallback: %d", pointNumPerCallback);
    return;
  }

  auto *compressor = reinterpret_cast<PCDCompressor *>(nativePtr);
  if (compressor == nullptr || filePath == nullptr || callback == nullptr) {
    LOGE("Invalid parameters: nativePtr=%p, filePath=%p, callback=%p",
         (void *)nativePtr, (void *)filePath, (void *)callback);
    return;
  }

  try {
    // Get the data from Java byte array
    const char *filePathStr = env->GetStringUTFChars(filePath, nullptr);
    if (filePathStr == nullptr) {
      LOGE("Failed to get file path string");
      return;
    }

    // Initialize callback class and method ID if not already done
    if (g_decompressCallbackClass == nullptr) {
      jclass localClass = env->GetObjectClass(callback);
      if (localClass == nullptr) {
        LOGE("Failed to get callback class");
        env->ReleaseStringUTFChars(filePath, filePathStr);
        return;
      }
      g_decompressCallbackClass = (jclass)env->NewGlobalRef(localClass);
      env->DeleteLocalRef(localClass);

      g_onDecompressDataMethod = env->GetMethodID(
          g_decompressCallbackClass, "onDecompressData", "([F[F)V");
      if (g_onDecompressDataMethod == nullptr) {
        LOGE("Failed to get onDecompressData method ID");
        env->ReleaseStringUTFChars(filePath, filePathStr);
        return;
      }
    }

    // Create a callback wrapper
    CallbackWrapper callbackWrapper(env, callback);

    int dataSizePerCallback = pointNumPerCallback * 3;
    std::vector<float> xyz;
    std::vector<float> rgb;
    xyz.reserve(dataSizePerCallback);
    rgb.reserve(dataSizePerCallback);

    // Create a callback function for the decompression
    auto callbackFunc = [&callbackWrapper, &xyz, &rgb, &dataSizePerCallback](double x, double y, double z,
                                           uint8_t r, uint8_t g, uint8_t b) {
      xyz.emplace_back(static_cast<float>(x));
      xyz.emplace_back(static_cast<float>(y));
      xyz.emplace_back(static_cast<float>(z));
      rgb.emplace_back(r / 255.0f);
      rgb.emplace_back(g / 255.0f);
      rgb.emplace_back(b / 255.0f);
      if (xyz.size() >= dataSizePerCallback && rgb.size() >= dataSizePerCallback) {
        callbackWrapper.onDecompressData(xyz.data(), rgb.data(), xyz.size(), rgb.size());
        xyz.clear();
        rgb.clear();
      }
    };

    // Perform decompression
    std::ifstream inFile(filePathStr, std::ios::binary);
    if (!inFile) {
      LOGE("Failed to open file: %s", filePathStr);
      env->ReleaseStringUTFChars(filePath, filePathStr);
      return;
    }
    compressor->decompressData(inFile, callbackFunc);

    if (!xyz.empty() || !rgb.empty()) {
      callbackWrapper.onDecompressData(xyz.data(), rgb.data(), xyz.size(), rgb.size());
      xyz.clear();
      rgb.clear();
    }

    // Release the byte array elements
    env->ReleaseStringUTFChars(filePath, filePathStr);

  } catch (const std::exception &e) {
    LOGE("Exception during decompression: %s", e.what());
  } catch (...) {
    LOGE("Unknown exception during decompression");
  }
}

#ifdef __cplusplus
}
#endif