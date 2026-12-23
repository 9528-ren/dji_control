#include "uav_verification.h"

#include <algorithm>
#include <cmath>
#include <numeric>
#include <stdexcept>

namespace udta {

std::vector<UavCandidate> UavVerification::verify(const cv::Mat& bgr, cv::Rect content,
                                                  const std::vector<Detection>& proposals) {
    if (content.empty() || (content & cv::Rect(0,0,bgr.cols,bgr.rows))!=content)
        throw std::invalid_argument("Invalid UAV verification content rectangle");

    std::vector<UavCandidate> result;
    result.reserve(proposals.size());
    for (const auto& proposal:proposals) {
        if (!std::isfinite(proposal.confidence) || !std::isfinite(proposal.box.x) ||
            !std::isfinite(proposal.box.y) || !std::isfinite(proposal.box.width) ||
            !std::isfinite(proposal.box.height) || proposal.box.width<=0 || proposal.box.height<=0)
            throw std::invalid_argument("Invalid UAV proposal");
        result.push_back({proposal});
    }

    std::vector<std::size_t> ranked(proposals.size());
    std::iota(ranked.begin(),ranked.end(),0);
    std::stable_sort(ranked.begin(),ranked.end(),[&](auto a,auto b){
        return proposals[a].confidence>proposals[b].confidence;
    });
    const auto budget=std::min<std::size_t>(4,ranked.size());
    for (std::size_t i=0; i<budget; ++i) {
        auto& candidate=result[ranked[i]];
        candidate.checked=true;
        const auto& box=candidate.detection.box;
        const auto max_side=std::min(content.width,content.height);
        for (const int minimum:{256,512}) {
            const int side=static_cast<int>(std::min<double>(max_side,
                std::max<double>(minimum,std::nearbyint(4*std::max(box.width,box.height)))));
            const int x=static_cast<int>(std::clamp(std::nearbyint(box.x+(box.width-side)/2),
                                                  double(content.x),double(content.br().x-side)));
            const int y=static_cast<int>(std::clamp(std::nearbyint(box.y+(box.height-side)/2),
                                                  double(content.y),double(content.br().y-side)));
            for (auto support:detector_.detect(bgr(cv::Rect(x,y,side,side)))) {
                if (support.confidence<.25f) continue;
                support.box.x+=x;
                support.box.y+=y;
                const auto intersection=(support.box & box).area();
                const auto iou=intersection/std::max(1e-9,support.box.area()+box.area()-intersection);
                if (iou>=.35) {candidate.verified=true;break;}
            }
            if (candidate.verified) break;
        }
    }
    return result;
}
}  // namespace udta
