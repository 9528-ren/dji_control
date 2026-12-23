#include "manifold_application.h"

#include <dji_error.h>

int main() {
    udta::ManifoldApplication standalone;
    // Link the real initialization path. Empty provisioning must be rejected
    // locally before DJI Core or USB hardware can be accessed.
    return standalone.start({}) == DJI_RETURN_CODE_ERR_PARAM ? 0 : 1;
}
