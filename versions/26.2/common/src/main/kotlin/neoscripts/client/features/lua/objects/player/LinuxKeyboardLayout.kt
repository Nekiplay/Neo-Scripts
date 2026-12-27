package com.nekiplay.neoscripts.client.features.lua.objects.player

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.platform.unix.X11
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.NativeLongByReference
import com.sun.jna.ptr.PointerByReference
import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWNativeX11

internal object LinuxKeyboardLayout {
    private interface Xkb : Library {
        fun XkbGetState(display: X11.Display, device: Int, state: ByteArray): Int
    }

    private val xkb by lazy { Native.load("X11", Xkb::class.java) }

    fun current(): Pair<String?, String?>? {
        val platform = GLFW.glfwGetPlatform()
        if (platform == GLFW.GLFW_PLATFORM_WAYLAND || !System.getenv("WAYLAND_DISPLAY").isNullOrEmpty()) {
            WaylandInputMethod.current()?.let { return it }
        }
        if (platform == GLFW.GLFW_PLATFORM_X11) {
            try {
                val handle = GLFWNativeX11.glfwGetX11Display()
                if (handle != 0L) readX11(X11.Display().apply { pointer = Pointer(handle) })?.let { return it }
            } catch (_: LinkageError) {
                // Some installations provide GLFW without a system libX11.
            }
        }
        // Native Wayland exposes key labels through GLFW but no layout ID.
        val keys = "QWERTYUIOPASDFGHJKLZXCVBNM"
        val labels = keys.map { GLFW.glfwGetKeyName(it.code, 0) ?: return null }.joinToString("").lowercase()
        val language = when (labels) {
            "йцукенгшщзфывапролдячсмить" -> "ru"
            "qwertyuiopasdfghjklzxcvbnm" -> "en"
            else -> return null
        }
        return language to null
    }

    fun readX11(display: X11.Display): Pair<String?, String?>? {
        val x = X11.INSTANCE
        val atom = x.XInternAtom(display, "_XKB_RULES_NAMES", true) ?: return null
        // XkbStateRec starts with the effective group. 0x100 selects the core keyboard.
        val state = ByteArray(32)
        if (xkb.XkbGetState(display, 0x100, state) != 0) return null
        val data = PointerByReference()
        val size = NativeLongByReference()
        val remaining = NativeLongByReference()
        val format = IntByReference()
        val status = x.XGetWindowProperty(display, x.XDefaultRootWindow(display), atom,
            NativeLong(0), NativeLong(1024), false, X11.XA_STRING, X11.AtomByReference(),
            format, size, remaining, data)
        val buffer = data.value ?: return null
        try {
            if (status != 0 || format.value != 8 || remaining.value.toLong() != 0L) return null
            val names = buffer.getByteArray(0, size.value.toInt()).decodeToString()
            return parse(names, state[0].toInt())
        } finally {
            x.XFree(buffer)
        }
    }

    fun parse(names: String, group: Int): Pair<String?, String?>? {
        // rules, model, comma-separated layouts, variants, options
        val fields = names.split('\u0000')
        val layout = fields.getOrNull(2)?.split(',')?.getOrNull(group)?.ifBlank { null } ?: return null
        val variant = fields.getOrNull(3)?.split(',')?.getOrNull(group)
        val id = if (variant.isNullOrBlank()) layout else "$layout($variant)"
        val language = when (layout) {
            "us", "gb", "au", "nz" -> "en"
            "cn", "tw" -> "zh"
            "ua" -> "uk"
            "gr" -> "el"
            "jp" -> "ja"
            "br" -> "pt"
            "cz" -> "cs"
            "se" -> "sv"
            "ru", "fr", "de", "es", "it", "pl", "pt", "tr", "nl", "fi", "no", "hu" -> layout
            else -> null
        }
        return language to id
    }
}
