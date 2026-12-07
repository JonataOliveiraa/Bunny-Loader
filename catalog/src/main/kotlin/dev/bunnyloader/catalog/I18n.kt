package dev.bunnyloader.catalog

object I18n {
    @Volatile
    var english = false

    fun tr(pt: String, en: String) = if (english) en else pt
}
