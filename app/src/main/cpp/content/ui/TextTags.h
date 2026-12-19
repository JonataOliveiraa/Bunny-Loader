#pragma once

namespace bl::runtime {

// Color/gradient text tags ([c/RRGGBB:...], [g/RRGGBB/RRGGBB...:...]) in
// every in-game text path the loader controls. Install once, after il2cpp
// is ready; missing methods only disable their own path (named in the log).
bool installTextTags();

}  // namespace bl::runtime
