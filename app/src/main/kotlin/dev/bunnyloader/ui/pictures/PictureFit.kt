package dev.bunnyloader.ui.pictures

sealed interface PictureFit {
    data object Crop : PictureFit
    data object Fit : PictureFit
    data object Fill : PictureFit
    data class Tile(val pixel: Float) : PictureFit
}
