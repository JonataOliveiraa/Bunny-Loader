#pragma once

namespace bl::runtime {

// Install once, after il2cpp is ready; a missing method disables only its path.
bool installTextTags();

}
