package dev.bunnyloader.localization

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import bunny.MenuLocalization
import bunny.TranslationCatalog

object UiLocalization {
    var choice by mutableStateOf("")
        private set
    var language by mutableStateOf(TranslationCatalog.FALLBACK)
        private set

    fun initialize(context: Context) {
        MenuLocalization.initialize(context)
        choice = MenuLocalization.choice()
        language = MenuLocalization.language()
    }

    fun select(context: Context, selected: String) {
        if (MenuLocalization.select(context, selected)) {
            choice = MenuLocalization.choice()
            language = MenuLocalization.language()
        } else {
            Toast.makeText(context, tr("LanguageSaveFailed"), Toast.LENGTH_SHORT).show()
        }
    }
}

fun tr(key: String, vararg args: Any?): String {
    UiLocalization.language
    return MenuLocalization.text(key, *args)
}
