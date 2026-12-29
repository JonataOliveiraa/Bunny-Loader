package dev.bunnyloader.ui.pixel

enum class PixelCorner(internal vararg val steps: Int) {
    NONE(), SMALL(2, 1), LARGE(4, 2, 1, 1);
}
