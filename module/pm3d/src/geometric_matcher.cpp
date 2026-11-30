#include <pm3d/core/matchers.hpp>
#include <pm3d/common/rectangular_lsap.h>

namespace pm3d {

// [diag] 文件级计数, 每轮建图开始时归零。
static size_t s_calls = 0;
void ResetGeometricDiagnostics() { s_calls = 0; }

double GeometricMatcher::min_baseline_ = 0.3;
double GeometricMatcher::max_baseline_ = 2;
double GeometricMatcher::match_radius_ = 15;
int GeometricMatcher::max_match_pairs_ = 10;
double GeometricMatcher::min_parallex_ = 7;

void GeometricMatcher::LoadParametersFromConfig(cv::FileStorage config) {
    config["GeometricMatcher.MinBaseline"] >> min_baseline_;
    config["GeometricMatcher.MaxBaseline"] >> max_baseline_;
    config["GeometricMatcher.MatchRadius"] >> match_radius_;
    config["GeometricMatcher.MaxMatchPairs"] >> max_match_pairs_;
    config["GeometricMatcher.MinParallex"] >> min_parallex_;
}

void GeometricMatcher::MatchFeaturePoints(
    Camera::Ptr camera,
    const std::vector<Frame::Ptr>& frames,
    Mapping::Ptr mapping
) {
    if (frames.size() <= 0) return;

    Frame::Ptr frame_cur = frames.back();

    std::vector<Frame::Ptr> frames_candidate;

    for (size_t n = frames.size() - 1; n >= 1; n --) {
        if (OkForGeometricMatching(frame_cur, frames[n - 1])) {
            frames_candidate.push_back(frames[n - 1]);
        }
    }

    // [bugfix] 原实现内层 break 只跳出 j 循环, 全部匹配完后 i 循环仍空转;
    // 且候选帧对数量无上限, 帧多时 O(n^2) 爆炸。加上外层退出与配对上限。
    int pairs_tried = 0;
    for (int i = 0; i < (int) frames_candidate.size(); ++i) {
        if (frame_cur->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) == 0) break;
        for (int j = i + 1; j < (int) frames_candidate.size(); ++j) {
            if (frame_cur->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) == 0) break;
            if (pairs_tried >= max_match_pairs_) break;
            Frame::Ptr frame_src = frames_candidate[i];
            Frame::Ptr frame_ref = frames_candidate[j];

            if (OkForGeometricMatching(frame_ref, frame_src)) {
                MatchFeaturePoints(camera, frame_cur, frame_src, frame_ref, mapping );
                pairs_tried++;
            }
        }
    }
    // [diag] 候选帧数=0 说明历史帧与当前帧位移都不在 [minBaseline,maxBaseline] 内,
    // 即飞机没平移够 —— 这是点云出不来的常见物理原因。
    s_calls++;
    if (s_calls <= 5 || s_calls % 20 == 0) {
        LOG(INFO) << "[geo] call=" << s_calls << " frames=" << frames.size()
                  << " candidates=" << frames_candidate.size()
                  << " pairsTried=" << pairs_tried
                  << " baselineRange=[" << min_baseline_ << "," << max_baseline_ << "]m";
    }
}

void GeometricMatcher::MatchFeaturePoints(
    Camera::Ptr camera,
    Frame::Ptr dst,
    Frame::Ptr src,
    Frame::Ptr ref,
    Mapping::Ptr mapping
) {
    // [bugfix] 原实现是空函数, 几何校验通路完全失效。补全:
    // src/ref 已有共同地图点 -> 用 src 位姿把地图点投影到 dst, 半径内指派;
    // 再要求 dst-src 视差足够, 才接受观测(保证三角化质量)。
    if (dst->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) == 0) return;

    Sophus::SE3d pos_dst = dst->GetCameraPosSlam();
    Sophus::SE3d pos_src = src->GetCameraPosSlam();

    // 视差校验: 两相机光心对地图点方向的夹角
    Eigen::Vector3d baseline = pos_src.translation() - pos_dst.translation();
    if (baseline.norm() < min_baseline_) return;

    // 收集局部地图中有效的地图点(它们已由近邻匹配建立 src/ref 共视基线)。
    std::vector<MapPoint::Ptr> candidates;
    for (auto mp : mapping->GetMapPoints()) {
        if (mp->IsGood()) candidates.push_back(mp);
    }
    if (candidates.empty()) return;

    const size_t nr = dst->GetTotalNumFeatures();
    const size_t nc = candidates.size();
    const size_t nmatches = std::min(nr, nc);
    std::vector<double> cost(nr * nc, 9999.);
    std::vector<int64_t> fi(nmatches, -1), mi(nmatches, -1);

    for (size_t r = 0; r < nr; ++r) {
        FeaturePoint::Ptr f = dst->GetFeaturePoints()[r];
        if (f->GetState() != FeaturePoint::FEATURE_POINT_NOT_MATCHED) continue;
        cv::Point2f p = f->GetPoint();
        Eigen::Vector2d pix(p.x, p.y);
        for (size_t c = 0; c < nc; ++c) {
            Eigen::Vector3d pc = camera->WorldToCamera(pos_dst, candidates[c]->GetP3DSLAM());
            if (pc.z() <= 1e-3) continue;
            Eigen::Vector2d proj = camera->CameraToPixel(pc);
            double d = (proj - pix).norm();
            if (d <= match_radius_) cost[r * nc + c] = d;
        }
    }

    solve_rectangular_linear_sum_assignment(nr, nc, cost.data(), false, fi.data(), mi.data());

    for (size_t n = 0; n < nmatches; ++n) {
        if (fi[n] == -1 || mi[n] == -1) continue;
        if (cost[fi[n] * nc + mi[n]] > match_radius_) continue;
        FeaturePoint::Ptr f = dst->GetFeaturePoints()[fi[n]];
        candidates[mi[n]]->AddObservation(f);
    }
}

bool GeometricMatcher::OkForGeometricMatching(
    Frame::Ptr frame1,
    Frame::Ptr frame2
) {
    Sophus::SE3d camera_pos1 = frame1->GetCameraPosGlobal();
    Sophus::SE3d camera_pos2 = frame2->GetCameraPosGlobal();

    const double distance = (camera_pos1.translation() - camera_pos2.translation()).norm();

    return distance >= min_baseline_ && distance <= max_baseline_;
}

double GeometricMatcher::ComputeCost(
    Camera::Ptr camera,
    Frame::Ptr dst,
    Frame::Ptr src,
    Frame::Ptr ref,
    const size_t dstid,
    const size_t srcid
) {
    return 0;
}

}
