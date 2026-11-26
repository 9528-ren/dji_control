#pragma once

#include <memory>
#include <vector>

namespace pm3d {

template <typename Model, typename Sampler>
class RANSAC {
public:
    typedef typename Model::DatasetType DatasetType;
    typedef typename Model::Ptr ModelPtr;
    typedef typename std::shared_ptr<DatasetType> DatasetPtr;
    typedef typename Sampler::Ptr SamplerPtr;
    RANSAC(const size_t max_iterations,
           const float min_inliers_ratio,
           const float max_inliers_ratio,
           const float inlier_thr
           ){
        max_iterations_ = max_iterations;
        min_inliers_ratio_ = min_inliers_ratio;
        max_inliers_ratio_ = max_inliers_ratio_;
        inlier_thr_ = inlier_thr;
    }

    bool Run(DatasetPtr dataset,
             SamplerPtr sampler,
             ModelPtr model,
             std::vector<uint8_t>& status,
             std::vector<float>& costs,
             bool refine) {
        size_t iter = 0;
        bool success = false;
        const size_t num_samples = dataset->size(); 
        const size_t min_samples = model->MinSamples();
        if (num_samples < min_samples) return false;
        costs.resize(num_samples);
        status.resize(num_samples);
        std::vector<uint8_t> best_status;
        std::vector<double> best_costs;
        double best_inliers_ratio = min_inliers_ratio_ - 0.000001;
        while (iter < max_iterations_) {
            iter ++;
            // 从数据集中抽取一部分数据进行模型拟合
            DatasetPtr subset = sampler->Sample(dataset, min_samples);
            if (subset->size() < min_samples) continue;
            model->Fit(subset);

            // 根据每一个数据点计算内点率
            size_t num_inliers = 0;
            for (size_t i = 0; i < num_samples; ++i) {
                float cost = Model->Evaluate((*dataset)[i]);
                if (cost <= inliner_thr_) {
                    num_inliers ++;
                    status[i] = true;
                }else status[i] = false;

                costs[i] = cost;
            }

            const double inlier_ratio = (double) num_inliers / num_samples;

            if (inlier_ratio < min_inliers_ratio_) continue;

            // 内点
            if (inlier_ratio > best_inliers_ratio) {
                success = true;
                best_inliers_ratio = inlier_ratio;
                best_status = status;
                best_costs = costs;
            }

            // 内点率大于一定值，直接认为优化成功返回
            if (inlier_ratio >= max_inliers_ratio_) break;
        }

        // 根据新计算得到的内点重新进行模型拟合
        if (success) { 
            model->Fit(dataset, best_status);
            // 新的模型拟合完成后，可能出现更多内点
            if (refine) {
                for (size_t i = 0; i < num_samples; ++i) {
                    float cost = Model->Evaluate((*dataset)[i]);
                    status[i] = cost <= inlier_thr_;
                    costs[i] = cost;
                }
                model->Fit(dataset, status);
            }else{
                status = best_status;
                costs = best_costs;
            }

        }

        return success;
    }
private:
    size_t max_iterations_;
    float min_inliers_ratio_;
    float max_inliers_ratio_;
    float inlier_thr_;
};

}
