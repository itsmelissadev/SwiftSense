package io.github.itsmelissadev.swiftsense.utils

import android.content.Context
import io.github.itsmelissadev.swiftsense.R
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

object LocaleUtils {
    private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

    fun getSupportedLocales(context: Context): List<Pair<String, String>> {
        val locales = mutableListOf<Pair<String, String>>()
        val parser = context.resources.getXml(R.xml.locales_config)
        parser.use { xml ->
            var eventType = xml.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && xml.name == "locale") {
                    val tag = xml.getAttributeValue(ANDROID_NAMESPACE, "name")
                    if (!tag.isNullOrBlank()) {
                        locales.add(tag to formatLocaleDisplayName(tag))
                    }
                }
                eventType = xml.next()
            }
        }
        return locales
    }

    private fun formatLocaleDisplayName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        val displayName = locale.getDisplayName(locale).ifBlank { tag }
        return displayName.replaceFirstChar { char ->
            if (char.isLowerCase()) char.titlecase(locale) else char.toString()
        }
    }
}
