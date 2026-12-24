package com.porhuatdev.trashtime

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

// The language button in the app. Until it is used, the app follows the phone.
object Language {
    private fun prefs(context: Context) =
        context.getSharedPreferences("language", Context.MODE_PRIVATE)

    // Asks the texts themselves, because they decide what the screen shows.
    fun isChinese(context: Context): Boolean = context.getString(R.string.language) == "zh"

    fun switch(context: Context) {
        prefs(context).edit().putString("tag", if (isChinese(context)) "en" else "zh-TW").apply()
    }

    fun apply(context: Context): Context {
        val tag = prefs(context).getString("tag", null) ?: return context
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(config)
    }
}
