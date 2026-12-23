#pragma once

#include <cstdlib>
#include <stdexcept>
#include <string_view>

#include <onnxruntime_cxx_api.h>

namespace udta {
inline bool use_cpu_vision() {
    const char* provider = std::getenv("UDTA_VISION_PROVIDER");
    return !provider || std::string_view(provider) == "cpu";
}

inline Ort::SessionOptions vision_session_options() {
    Ort::SessionOptions options;
    options.SetIntraOpNumThreads(3);
    const char* provider = std::getenv("UDTA_VISION_PROVIDER");
    if (use_cpu_vision()) return options;
    if (std::string_view(provider) != "cuda")
        throw std::invalid_argument("UDTA_VISION_PROVIDER must be cpu or cuda");
    OrtCUDAProviderOptions cuda;
    cuda.cudnn_conv_algo_search = OrtCudnnConvAlgoSearchHeuristic;
    options.AppendExecutionProvider_CUDA(cuda);
    return options;
}
}  // namespace udta
