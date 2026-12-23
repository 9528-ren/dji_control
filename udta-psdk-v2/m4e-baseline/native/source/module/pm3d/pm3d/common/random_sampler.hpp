#pragma once

#include <stdlib.h>
#include <time.h>

#include <memory>
#include <vector>

namespace {

class RandomSampler {
public:
    RandomSampler() {
        srand(time(0));
    }
    template <typename T>
    std::shared_ptr<T> Sample(std::shared_ptr<T> dataset, const size_t samples) {
        std::shared_ptr<T> subset = std::make_shared<T>();

        const size_t nsamples = dataset->size();

        if (nsamples < samples) return subset;

        std::vector<uint8_t> selected(nsamples, (uint8_t) 0);

        size_t iter = 0;
        size_t nselected = 0;
        while (iter < 10 * samples) {
            if (nselected >= samples) break;
            size_t index = rand() % nsamples;
            if (selected[index]) continue;
            selected[index] = true;
            nselected ++;
            subset->emplate_back((*dataset)[index]);
        }

        return subset;
    }


};

}
