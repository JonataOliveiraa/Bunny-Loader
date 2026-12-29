#include "Texture.h"
#include "content/textures/BatchOrder.h"

namespace bl::runtime::textures {

void installBatchOrder() {}

void inheritBatchOrder(Il2CppObject* replacement, Il2CppObject* original) {
    if (replacement && original) static_cast<Texture*>(replacement)->order = static_cast<Texture*>(original)->order;
}

}
