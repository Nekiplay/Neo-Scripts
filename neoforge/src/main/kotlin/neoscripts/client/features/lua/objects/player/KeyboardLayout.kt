package com.nekiplay.neoscripts.client.features.lua.objects.player

import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.platform.win32.User32
import com.sun.jna.win32.StdCallLibrary

internal object KeyboardLayout {
    private const val LOCALE_SISO639LANGNAME = 0x59

    private interface LocaleApi : StdCallLibrary {
        fun GetLocaleInfoW(locale: Int, field: Int, buffer: CharArray, length: Int): Int
    }

    private val localeApi by lazy { Native.load("kernel32", LocaleApi::class.java) }

    // Windows keyboard layouts are thread-local. Call on the window thread.
    fun current(): Pair<String?, String?>? {
        if (Platform.isLinux()) return LinuxKeyboardLayout.current()
        if (!Platform.isWindows()) return null
        val user = User32.INSTANCE
        val locale = user.GetKeyboardLayout(0)?.languageIdentifier ?: return null
        val language = CharArray(16)
        val id = CharArray(9)
        val code = if (localeApi.GetLocaleInfoW(locale, LOCALE_SISO639LANGNAME, language, language.size) > 1)
            Native.toString(language) else null
        val layout = if (user.GetKeyboardLayoutName(id)) Native.toString(id) else null
        return code to layout
    }
}
