#include "Common.h"

namespace nigun {

static const ParamInfo kTrackInfo[] = {
#define P(name, def, mn, mx) {def, mn, mx},
#include "TrackParams.def"
#undef P
};
static const ParamInfo kMasterInfo[] = {
#define M(name, def, mn, mx) {def, mn, mx},
#include "MasterParams.def"
#undef M
};

const ParamInfo& trackParamInfo(int id) { return kTrackInfo[id]; }
const ParamInfo& masterParamInfo(int id) { return kMasterInfo[id]; }

}  // namespace nigun
