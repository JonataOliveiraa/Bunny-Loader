package dev.bunnyloader.ui.launcher

import dev.bunnyloader.R

internal enum class Tab(val icon: Int, val label: String) {
    INICIO(R.drawable.ic_tab_inicio, "Home"),
    EXPLORAR(R.drawable.ic_tab_explorar, "Explore"),
    PACOTES(R.drawable.ic_tab_pacotes, "Packages"),
    CONFIG(R.drawable.ic_config, "Settings"),
}
