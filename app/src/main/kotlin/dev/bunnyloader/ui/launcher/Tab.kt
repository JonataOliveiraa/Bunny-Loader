package dev.bunnyloader.ui.launcher

import dev.bunnyloader.R

internal enum class Tab(val icon: Int, val label: String) {
    HOME(R.drawable.ic_tab_inicio, "Home"),
    EXPLORE(R.drawable.ic_tab_explorar, "Explore"),
    PACKAGES(R.drawable.ic_tab_pacotes, "Packages"),
    SETTINGS(R.drawable.ic_config, "Settings"),
}
