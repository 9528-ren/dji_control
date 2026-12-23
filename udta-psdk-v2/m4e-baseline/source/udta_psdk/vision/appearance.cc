#include "appearance.h"

#include <opencv2/calib3d.hpp>
#include <opencv2/imgproc.hpp>

#include <algorithm>
#include <cmath>
#include <set>
#include <stdexcept>

namespace udta {
namespace {

cv::Mat crop(const cv::Mat& image, int x, int y, int right, int bottom) {
    if (image.type() != CV_8UC3 || image.empty()) throw std::invalid_argument("Expected BGR image");
    x=std::clamp(x,0,image.cols);
    y=std::clamp(y,0,image.rows);
    right=std::clamp(right,0,image.cols);
    bottom=std::clamp(bottom,0,image.rows);
    if (right<=x || bottom<=y) throw std::invalid_argument("Empty appearance sample");
    return image(cv::Rect(x,y,right-x,bottom-y));
}

int round_pixel(double value) {
    return static_cast<int>(std::nearbyint(value));
}

void check_box(const cv::Mat& image, cv::Rect2d b) {
    if (!(b.x>=0 && b.y>=0 && b.width>0 && b.height>0 &&
          b.x+b.width<=image.cols+1e-6 && b.y+b.height<=image.rows+1e-6))
        throw std::invalid_argument("Invalid appearance rectangle");
}

cv::Mat histogram(const cv::Mat& patch, bool chroma_only) {
    cv::Mat hsv,result;
    cv::cvtColor(patch,hsv,cv::COLOR_BGR2HSV);
    const int channels[]{0,1,2}, bins[]{12,8,8};
    const float hue[]{0,180},byte[]{0,256};
    const float* ranges[]{hue,byte,byte};
    cv::calcHist(&hsv,1,channels,cv::Mat(),result,chroma_only?2:3,bins,ranges);
    cv::normalize(result,result,1,0,cv::NORM_L1);
    return result;
}
}  // namespace

cv::Mat appearance_histogram(const cv::Mat& bgr, cv::Rect2d box, AppearanceKind kind) {
    check_box(bgr,box);
    const bool person=kind==AppearanceKind::Person;
    const auto inset=person?.24:.12;
    const int left=static_cast<int>(box.x+box.width*inset);
    const int top=static_cast<int>(box.y+box.height*(person?.19:.10));
    const int right=std::max(left+1,round_pixel(box.x+box.width*(1-inset)));
    const int bottom=std::max(top+1,round_pixel(box.y+box.height*(person?.58:.88)));
    return histogram(crop(bgr,left,top,right,bottom),false);
}

cv::Mat vehicle_chroma(const cv::Mat& bgr, cv::Rect2d box) {
    check_box(bgr,box);
    const int left=round_pixel(box.x+.12*box.width),top=round_pixel(box.y+.13*box.height);
    const int right=std::max(left+1,round_pixel(box.x+.88*box.width));
    const int bottom=std::max(top+1,round_pixel(box.y+.83*box.height));
    return histogram(crop(bgr,left,top,right,bottom),true);
}

Texture target_texture(const cv::Mat& bgr, cv::Rect2d box, AppearanceKind kind, cv::ORB& detector) {
    check_box(bgr,box);
    const cv::Rect pixels(box.x,box.y,box.width,box.height);
    if (std::min(pixels.width,pixels.height)<24) return {};
    cv::Mat resized,gray,mask;
    cv::resize(crop(bgr,pixels.x,pixels.y,pixels.br().x,pixels.br().y),resized,{96,128});
    cv::cvtColor(resized,gray,cv::COLOR_BGR2GRAY);
    if(kind==AppearanceKind::Uav) {
        mask=cv::Mat::zeros(gray.size(),CV_8U);
        cv::ellipse(mask,{48,64},{36,44},0,0,360,cv::Scalar(255),-1);
    }
    Texture result;
    detector.detectAndCompute(gray,mask,result.points,result.descriptors);
    return result;
}

TextureMatch compare_texture(const Texture& reference, const Texture& candidate) {
    if (std::min(reference.descriptors.rows,candidate.descriptors.rows)<8) return {};
    std::vector<std::vector<cv::DMatch>> pairs;
    cv::BFMatcher(cv::NORM_HAMMING).knnMatch(reference.descriptors,candidate.descriptors,pairs,2);
    std::set<int> unique;
    std::vector<cv::Point2f> first,second;
    for(const auto& pair:pairs) {
        if(pair.size()!=2 || !(pair[0].distance<.72*pair[1].distance)) continue;
        const auto& match=pair.front();
        unique.insert(match.trainIdx);
        first.push_back(reference.points.at(match.queryIdx).pt);
        second.push_back(candidate.points.at(match.trainIdx).pt);
    }
    TextureMatch result{static_cast<int>(unique.size())};
    if(result.unique_matches<8) return result;
    cv::Mat mask;
    cv::estimateAffinePartial2D(first,second,mask,cv::RANSAC,3.);
    result.inliers=mask.empty()?0:cv::countNonZero(mask);
    result.accepted=result.inliers>=std::max(8.,.7*first.size());
    return result;
}
}  // namespace udta
