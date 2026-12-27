package com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui

import imgui.flag.*
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

/** Validate at invocation, including functions Lua saved outside a callback. */
internal class ImGuiGuard {
    private data class Scope(val end: String, val columns: Int = 0, var setup: Int = 0, var started: Boolean = false)
    private val scopes = ArrayDeque<Scope>()
    private val closers = mutableMapOf<String, LuaValue>()
    private var thread: Thread? = null
    private var initializing = false

    fun callback(init: Boolean, run: () -> Unit) {
        if (inCallback) throw LuaError("Nested ImGui callback")
        thread = Thread.currentThread()
        inside.set(true)
        initializing = init
        try {
            run()
            if (scopes.isNotEmpty()) throw LuaError("Missing imgui.${scopes.last().end}()")
        } finally {
            thread = null
            inside.remove()
            // Unwind only calls that actually entered a native scope in this callback.
            while (scopes.isNotEmpty()) closers.getValue(scopes.removeLast().end).call()
        }
    }

    fun wrap(name: String, target: LuaValue): LuaValue {
        if (!target.isfunction()) return target
        if (name in ends) closers[name] = target
        return object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs {
                if (name == "createImageObject") return target.invoke(args)
                if (name == "newFrame" || name == "render") fail(name, "Neo-Scripts controls the frame")
                if (thread !== Thread.currentThread() || initializing != (name == "createFontObject")) {
                    val hook = if (name == "createFontObject") "registerImGuiInitEvent" else "registerImGuiRenderEvent"
                    fail(name, "call inside $hook")
                }
                checkArguments(name, args)
                if (name in ends) {
                    val count = if (name == "popStyleVar" || name == "popStyleColor") args.optint(1, 1) else 1
                    if (count < 0 || count > scopes.size ||
                        (0 until count).any { scopes[scopes.lastIndex - it].end != name }) {
                        fail(name, "unmatched close or pop (expected ${scopes.lastOrNull()?.end ?: "an opening call"})")
                    }
                    val result = target.invoke(args)
                    repeat(count) { scopes.removeLast() }
                    return result
                }
                val result = target.invoke(args)
                val end = pairs[name] ?: return result
                if (name in conditional && !result.arg1().toboolean()) return result
                if (name == "treeNodeEx" && args.optint(2, 0) and ImGuiTreeNodeFlags.NoTreePushOnOpen != 0) return result
                scopes.addLast(Scope(end, if (name == "beginTable") args.checkint(2) else 0))
                return result
            }
        }
    }

    private fun checkArguments(name: String, args: Varargs) {
        for (i in 1..args.narg()) {
            val arg = args.arg(i)
            if (arg.isnumber() && !arg.tofloat().isFinite()) fail(name, "argument $i must be finite")
        }
        when (name) {
            "begin", "beginChild", "beginTabBar", "beginPopup", "beginPopupModal",
            "openPopup" -> if (args.checkjstring(1).isEmpty()) fail(name, "empty identifier")
            "beginCombo" -> {
                if (args.checkjstring(1).isEmpty()) fail(name, "empty identifier")
                val flags = args.optint(3, 0)
                if (Integer.bitCount(flags and ImGuiComboFlags.HeightMask_) > 1 ||
                    (flags and ImGuiComboFlags.NoPreview != 0 &&
                        flags and (ImGuiComboFlags.NoArrowButton or ImGuiComboFlags.WidthFitPreview) != 0))
                    fail(name, "incompatible combo flags")
            }
            "inputTextMultiline" -> if (args.optint(5, 0) and ImGuiInputTextFlags.ElideLeft != 0)
                fail(name, "multiline text cannot elide left")
            "beginTable" -> {
                if (args.checkjstring(1).isEmpty()) fail(name, "empty table identifier")
                if (args.checkint(2) !in 1..512) fail(name, "column count must be 1..512")
            }
            "tableSetupColumn", "tableHeadersRow", "tableSetColumnIndex", "tableNextRow" -> {
                val table = scopes.lastOrNull { it.end == "endTable" } ?: fail(name, "no open table")
                if (name == "tableSetupColumn") {
                    if (table.started || table.setup >= table.columns) fail(name, "invalid column setup")
                    args.checkjstring(1)
                    table.setup++
                } else {
                    if (name == "tableSetColumnIndex" && !table.started) fail(name, "call tableNextRow first")
                    if (name == "tableSetColumnIndex" && args.checkint(1) !in 0 until table.columns)
                        fail(name, "column index must be 0..${table.columns-1}")
                    table.started = true
                }
            }
            "beginTabItem" -> if (scopes.none { it.end == "endTabBar" }) fail(name, "no open tab bar")
            "pushStyleColor" -> if (args.checkint(1) !in 0 until ImGuiCol.COUNT) fail(name, "invalid color index")
            "pushStyleVar" -> {
                val index = args.checkint(1)
                if (index !in 0 until ImGuiStyleVar.COUNT) fail(name, "invalid style index")
                if ((index in vectorStyles) != (args.narg() >= 3)) fail(name, "wrong number of style components")
            }
            "arrowButton" -> if (args.checkint(2) !in 0..3) fail(name, "invalid direction")
            "isKeyDown", "isKeyPressed", "isKeyReleased" ->
                if (args.checkint(1) !in ImGuiKey.Tab until ImGuiKey.NamedKey_END) fail(name, "expected an ImGui key")
            "isMouseDown", "isMouseClicked", "isMouseReleased", "isMouseDoubleClicked", "isMouseDragging",
            "getMouseDragDelta", "isItemClicked" -> if (args.optint(1, 0) !in 0..4) fail(name, "mouse button must be 0..4")
            "renderNgon", "renderFilledNgon" -> if (args.checkint(4) !in 3..4096) fail(name, "segments must be 3..4096")
            "pushTextureID" -> if (args.checklong(1) <= 0) fail(name, "expected a positive texture ID")
            "plotLines", "plotHistogram" -> {
                val data = args.checktable(2)
                if (data.length() == 0) fail(name, "plot requires values")
                for (i in 1..data.length()) if (!data.get(i).checkdouble().toFloat().isFinite()) fail(name, "invalid plot value")
            }
        }
        val cond = conditions[name]
        if (cond != null && args.optint(cond, 0) !in validConditions) fail(name, "invalid window condition")
        val segment = segmentArgs[name]
        if (segment != null && args.optint(segment, 0) !in 0..4096) fail(name, "segments must be 0..4096")
        val input = inputFlags[name]
        if (input != null && args.optint(input, 0) and callbackFlags != 0) fail(name, "native input callbacks are unsupported")
        val slider = sliderFlags[name]
        if (slider != null) {
            if (args.optint(slider, 0) and ImGuiSliderFlags.InvalidMask_ != 0) fail(name, "invalid slider flags")
            // Dear ImGui reserves half the numeric range for intermediate arithmetic.
            val limit = if (name.endsWith("Int")) Int.MAX_VALUE.toDouble() / 2 else Float.MAX_VALUE.toDouble() / 2
            for (i in slider - 3..slider - 2) {
                if (kotlin.math.abs(args.checkdouble(i)) > limit) fail(name, "slider bound outside supported range")
            }
        }
        val formatIndex = formats[name]
        if (formatIndex != null && args.narg() >= formatIndex) {
            val format = args.checkjstring(formatIndex).replace("%%", "")
            val pattern = if (name.endsWith("Int")) intFormat else floatFormat
            if (format.contains('%') && !pattern.matches(format)) fail(name, "invalid numeric format")
        }
    }

    companion object {
        private val inside = ThreadLocal<Boolean>()
        val inCallback get() = inside.get() == true
        private fun fail(name: String, reason: String): Nothing = throw LuaError("imgui.$name: $reason")
        private val pairs = mapOf(
            "begin" to "endBegin", "beginChild" to "endChild", "beginGroup" to "endGroup",
            "beginTooltip" to "endTooltip", "beginTable" to "endTable", "beginPopup" to "endPopup",
            "beginPopupModal" to "endPopup", "beginTabBar" to "endTabBar", "beginTabItem" to "endTabItem",
            "beginMenuBar" to "endMenuBar", "beginMainMenuBar" to "endMainMenuBar", "beginMenu" to "endMenu",
            "beginCombo" to "endCombo", "treeNode" to "treePop", "treeNodeEx" to "treePop",
            "pushStyleColor" to "popStyleColor", "pushStyleVar" to "popStyleVar", "pushFont" to "popFont",
            "pushID" to "popID", "pushClipRect" to "popClipRect", "pushClipRectFullScreen" to "popClipRect",
            "pushTextureID" to "popTextureID"
        )
        private val ends = pairs.values.toSet()
        private val conditional = setOf("beginTable", "beginPopup", "beginPopupModal", "beginTabBar", "beginTabItem",
            "beginMenuBar", "beginMainMenuBar", "beginMenu", "beginCombo", "treeNode", "treeNodeEx")
        private val vectorStyles =
            setOf(ImGuiStyleVar.WindowPadding, ImGuiStyleVar.WindowMinSize, ImGuiStyleVar.WindowTitleAlign,
                ImGuiStyleVar.FramePadding, ImGuiStyleVar.ItemSpacing, ImGuiStyleVar.ItemInnerSpacing,
                ImGuiStyleVar.CellPadding, ImGuiStyleVar.TableAngledHeadersTextAlign, ImGuiStyleVar.ButtonTextAlign,
                ImGuiStyleVar.SelectableTextAlign, ImGuiStyleVar.SeparatorTextAlign, ImGuiStyleVar.SeparatorTextPadding)
        private val segmentArgs = mapOf("renderCircle" to 8, "renderFilledCircle" to 8, "renderEllipse" to 10,
            "renderFilledEllipse" to 10, "renderBezierCubic" to 14, "renderBezierQuadratic" to 12)
        private val validConditions = setOf(0, 1, 2, 4, 8)
        private val conditions = mapOf("setNextWindowSize" to 3, "setNextWindowPos" to 3, "setNextWindowCollapsed" to 2,
            "setWindowSize" to 3, "setWindowPos" to 3, "setWindowCollapsed" to 2)
        private val inputFlags = mapOf("inputText" to 3, "inputTextMultiline" to 5, "inputFloat" to 6, "inputDouble" to 6, "inputInt" to 5)
        private val callbackFlags = ImGuiInputTextFlags.CallbackCompletion or ImGuiInputTextFlags.CallbackHistory or
            ImGuiInputTextFlags.CallbackAlways or ImGuiInputTextFlags.CallbackCharFilter or
            ImGuiInputTextFlags.CallbackResize or ImGuiInputTextFlags.CallbackEdit
        private val sliderFlags = mapOf("sliderFloat" to 6, "sliderInt" to 6, "vSliderFloat" to 8, "vSliderInt" to 8)
        private val formats = mapOf("sliderFloat" to 5, "sliderInt" to 5, "vSliderFloat" to 7, "vSliderInt" to 7,
            "inputFloat" to 5, "inputDouble" to 5, "dragFloat" to 6)
        private val intFormat = Regex("""[^%]*%[-+ #0]*[0-9]{0,2}(?:\.[0-9]{1,2})?[diouxX][^%]*""")
        private val floatFormat = Regex("""[^%]*%[-+ #0]*[0-9]{0,2}(?:\.[0-9]{1,2})?[eEfFgG][^%]*""")
    }
}
