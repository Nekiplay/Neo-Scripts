package com.nekiplay.neoscripts.client.features.lua.objects.misc

import cn.enaium.fabric.imgui.DefaultImGui
import cn.enaium.fabric.imgui.blaze3d.ImGuiImplBlaze3D
import cn.enaium.fabric.imgui.mixin.GlDeviceMixin
import cn.enaium.fabric.imgui.mixin.GpuDeviceMixin
import com.mojang.blaze3d.opengl.FrameBufferAttachment
import com.mojang.blaze3d.opengl.GlStateManager
import com.mojang.blaze3d.opengl.GlTexture
import com.mojang.blaze3d.systems.RenderSystem
import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript
import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.ImDrawCommandQueue
import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.ImGuiFont
import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.ImGuiTexture
import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.ImGuiGuard
import com.nekiplay.neoscripts.client.features.lua.objects.misc.imgui.ScriptAssets
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects
import org.joml.Vector4f
import org.luaj.vm2.LuaError
import imgui.ImFontConfig
import imgui.ImFontGlyphRangesBuilder
import imgui.ImGui
import imgui.internal.ImGuiContext
import imgui.flag.*
import imgui.gl3.ImGuiImplGl3
import imgui.glfw.ImGuiImplGlfw
import imgui.type.*
import net.minecraft.client.Minecraft
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.GL11C
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GL30C
import java.util.Optional
import java.util.concurrent.atomic.AtomicLong
import java.util.function.Supplier


class ImGuiLib(val script: LuaClientScript) : LuaValue() {
    public val queue: ImDrawCommandQueue = ImDrawCommandQueue()

    var imGuiImplGlfw: ImGuiImplGlfw = ImGuiImplGlfw()
    var imGuiImplGl3: ImGuiImplGl3? = null // зачем ты их оба за раз инициализировал
    var imGuiImplBlaze3D: ImGuiImplBlaze3D? = null

    override fun typename(): String = "imgui"
    override fun tojstring(): String = "ImGuiObject"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }

    internal val guard = ImGuiGuard()
    private val fonts = mutableListOf<ImGuiFont>()

    val constants = LuaTable()
    val dl = LuaTable()

    init {
        constants.set("WindowFlags_None", ImGuiWindowFlags.None.toInt())
        constants.set("WindowFlags_NoTitleBar", ImGuiWindowFlags.NoTitleBar.toInt())
        constants.set("WindowFlags_NoResize", ImGuiWindowFlags.NoResize.toInt())
        constants.set("WindowFlags_NoMove", ImGuiWindowFlags.NoMove.toInt())
        constants.set("WindowFlags_NoScrollbar", ImGuiWindowFlags.NoScrollbar.toInt())
        constants.set("WindowFlags_NoCollapse", ImGuiWindowFlags.NoCollapse.toInt())

        constants.set("Cond_Always", ImGuiCond.Always.toInt())
        constants.set("Cond_Once", ImGuiCond.Once.toInt())
        constants.set("Cond_FirstUseEver", ImGuiCond.FirstUseEver.toInt())

        constants.set("ColorEditFlags_None", ImGuiColorEditFlags.None.toInt())
        constants.set("ColorEditFlags_NoAlpha", ImGuiColorEditFlags.NoAlpha.toInt())
        constants.set("ColorEditFlags_NoPicker", ImGuiColorEditFlags.NoPicker.toInt())

        constants.set("Col_Text", ImGuiCol.Text.toInt())
        constants.set("Col_TextDisabled", ImGuiCol.TextDisabled.toInt())
        constants.set("Col_WindowBg", ImGuiCol.WindowBg.toInt())
        constants.set("Col_ChildBg", ImGuiCol.ChildBg.toInt())
        constants.set("Col_PopupBg", ImGuiCol.PopupBg.toInt())
        constants.set("Col_Border", ImGuiCol.Border.toInt())
        constants.set("Col_BorderShadow", ImGuiCol.BorderShadow.toInt())
        constants.set("Col_FrameBg", ImGuiCol.FrameBg.toInt())
        constants.set("Col_FrameBgHovered", ImGuiCol.FrameBgHovered.toInt())
        constants.set("Col_FrameBgActive", ImGuiCol.FrameBgActive.toInt())
        constants.set("Col_TitleBg", ImGuiCol.TitleBg.toInt())
        constants.set("Col_TitleBgActive", ImGuiCol.TitleBgActive.toInt())
        constants.set("Col_TitleBgCollapsed", ImGuiCol.TitleBgCollapsed.toInt())
        constants.set("Col_MenuBarBg", ImGuiCol.MenuBarBg.toInt())
        constants.set("Col_ScrollbarBg", ImGuiCol.ScrollbarBg.toInt())
        constants.set("Col_ScrollbarGrab", ImGuiCol.ScrollbarGrab.toInt())
        constants.set("Col_ScrollbarGrabHovered", ImGuiCol.ScrollbarGrabHovered.toInt())
        constants.set("Col_ScrollbarGrabActive", ImGuiCol.ScrollbarGrabActive.toInt())
        constants.set("Col_CheckMark", ImGuiCol.CheckMark.toInt())
        constants.set("Col_SliderGrab", ImGuiCol.SliderGrab.toInt())
        constants.set("Col_SliderGrabActive", ImGuiCol.SliderGrabActive.toInt())
        constants.set("Col_Button", ImGuiCol.Button.toInt())
        constants.set("Col_ButtonHovered", ImGuiCol.ButtonHovered.toInt())
        constants.set("Col_ButtonActive", ImGuiCol.ButtonActive.toInt())
        constants.set("Col_Header", ImGuiCol.Header.toInt())
        constants.set("Col_HeaderHovered", ImGuiCol.HeaderHovered.toInt())
        constants.set("Col_HeaderActive", ImGuiCol.HeaderActive.toInt())
        constants.set("Col_Separator", ImGuiCol.Separator.toInt())
        constants.set("Col_SeparatorHovered", ImGuiCol.SeparatorHovered.toInt())
        constants.set("Col_SeparatorActive", ImGuiCol.SeparatorActive.toInt())
        constants.set("Col_ResizeGrip", ImGuiCol.ResizeGrip.toInt())
        constants.set("Col_ResizeGripHovered", ImGuiCol.ResizeGripHovered.toInt())
        constants.set("Col_ResizeGripActive", ImGuiCol.ResizeGripActive.toInt())
        constants.set("Col_Tab", ImGuiCol.Tab.toInt())
        constants.set("Col_TabHovered", ImGuiCol.TabHovered.toInt())
        constants.set("Col_TabActive", ImGuiCol.TabActive.toInt())
        constants.set("Col_TabUnfocused", ImGuiCol.TabUnfocused.toInt())
        constants.set("Col_TabUnfocusedActive", ImGuiCol.TabUnfocusedActive.toInt())
        constants.set("Col_PlotLines", ImGuiCol.PlotLines.toInt())
        constants.set("Col_PlotLinesHovered", ImGuiCol.PlotLinesHovered.toInt())
        constants.set("Col_PlotHistogram", ImGuiCol.PlotHistogram.toInt())
        constants.set("Col_PlotHistogramHovered", ImGuiCol.PlotHistogramHovered.toInt())
        constants.set("Col_TableHeaderBg", ImGuiCol.TableHeaderBg.toInt())
        constants.set("Col_TableBorderStrong", ImGuiCol.TableBorderStrong.toInt())
        constants.set("Col_TableBorderLight", ImGuiCol.TableBorderLight.toInt())
        constants.set("Col_TableRowBg", ImGuiCol.TableRowBg.toInt())
        constants.set("Col_TableRowBgAlt", ImGuiCol.TableRowBgAlt.toInt())
        constants.set("Col_TextSelectedBg", ImGuiCol.TextSelectedBg.toInt())
        constants.set("Col_DragDropTarget", ImGuiCol.DragDropTarget.toInt())
        constants.set("Col_NavHighlight", ImGuiCol.NavHighlight.toInt())
        constants.set("Col_NavWindowingHighlight", ImGuiCol.NavWindowingHighlight.toInt())
        constants.set("Col_NavWindowingDimBg", ImGuiCol.NavWindowingDimBg.toInt())
        constants.set("Col_ModalWindowDimBg", ImGuiCol.ModalWindowDimBg.toInt())

        // Style vars
        constants.set("StyleVar_Alpha", ImGuiStyleVar.Alpha.toInt())
        constants.set("StyleVar_DisabledAlpha", ImGuiStyleVar.DisabledAlpha.toInt())
        constants.set("StyleVar_WindowPadding", ImGuiStyleVar.WindowPadding.toInt())
        constants.set("StyleVar_WindowRounding", ImGuiStyleVar.WindowRounding.toInt())
        constants.set("StyleVar_WindowBorderSize", ImGuiStyleVar.WindowBorderSize.toInt())
        constants.set("StyleVar_WindowMinSize", ImGuiStyleVar.WindowMinSize.toInt())
        constants.set("StyleVar_WindowTitleAlign", ImGuiStyleVar.WindowTitleAlign.toInt())
        constants.set("StyleVar_ChildRounding", ImGuiStyleVar.ChildRounding.toInt())
        constants.set("StyleVar_ChildBorderSize", ImGuiStyleVar.ChildBorderSize.toInt())
        constants.set("StyleVar_PopupRounding", ImGuiStyleVar.PopupRounding.toInt())
        constants.set("StyleVar_PopupBorderSize", ImGuiStyleVar.PopupBorderSize.toInt())
        constants.set("StyleVar_FramePadding", ImGuiStyleVar.FramePadding.toInt())
        constants.set("StyleVar_FrameRounding", ImGuiStyleVar.FrameRounding.toInt())
        constants.set("StyleVar_FrameBorderSize", ImGuiStyleVar.FrameBorderSize.toInt())
        constants.set("StyleVar_ItemSpacing", ImGuiStyleVar.ItemSpacing.toInt())
        constants.set("StyleVar_ItemInnerSpacing", ImGuiStyleVar.ItemInnerSpacing.toInt())
        constants.set("StyleVar_IndentSpacing", ImGuiStyleVar.IndentSpacing.toInt())
        constants.set("StyleVar_CellPadding", ImGuiStyleVar.CellPadding.toInt())
        constants.set("StyleVar_ScrollbarSize", ImGuiStyleVar.ScrollbarSize.toInt())
        constants.set("StyleVar_ScrollbarRounding", ImGuiStyleVar.ScrollbarRounding.toInt())
        constants.set("StyleVar_GrabMinSize", ImGuiStyleVar.GrabMinSize.toInt())
        constants.set("StyleVar_GrabRounding", ImGuiStyleVar.GrabRounding.toInt())
        constants.set("StyleVar_TabRounding", ImGuiStyleVar.TabRounding.toInt())
        constants.set("StyleVar_ButtonTextAlign", ImGuiStyleVar.ButtonTextAlign.toInt())
        constants.set("StyleVar_SelectableTextAlign", ImGuiStyleVar.SelectableTextAlign.toInt())

        constants.set("TableFlags_BordersInner", ImGuiTableFlags.BordersInner.toInt())
        constants.set("TableFlags_BordersInnerH", ImGuiTableFlags.BordersInnerH.toInt())
        constants.set("TableFlags_BordersInnerV", ImGuiTableFlags.BordersInnerV.toInt())
        constants.set("TableFlags_Resizable", ImGuiTableFlags.Resizable.toInt())
        constants.set("TableFlags_BordersOuter", ImGuiTableFlags.BordersOuter.toInt())
        constants.set("TableFlags_BordersOuterH", ImGuiTableFlags.BordersOuterH.toInt())
        constants.set("TableFlags_BordersOuterV", ImGuiTableFlags.BordersOuterV.toInt())
        constants.set("TableFlags_Borders", ImGuiTableFlags.Borders.toInt())
        constants.set("TableFlags_RowBg", ImGuiTableFlags.RowBg.toInt())
        constants.set("TableFlags_ScrollX", ImGuiTableFlags.ScrollX.toInt())
        constants.set("TableFlags_ScrollY", ImGuiTableFlags.ScrollY.toInt())
        constants.set("TableFlags_SizingFixedFit", ImGuiTableFlags.SizingFixedFit.toInt())
        constants.set("TableFlags_SizingStretchSame", ImGuiTableFlags.SizingStretchSame.toInt())
        constants.set("TableFlags_NoHostExtendX", ImGuiTableFlags.NoHostExtendX.toInt())

        // Флаги InputText
        constants.set("InputTextFlags_None", ImGuiInputTextFlags.None.toInt())
        constants.set("InputTextFlags_CharsDecimal", ImGuiInputTextFlags.CharsDecimal.toInt())
        constants.set("InputTextFlags_CharsHexadecimal", ImGuiInputTextFlags.CharsHexadecimal.toInt())
        constants.set("InputTextFlags_CharsUppercase", ImGuiInputTextFlags.CharsUppercase.toInt())
        constants.set("InputTextFlags_CharsNoBlank", ImGuiInputTextFlags.CharsNoBlank.toInt())
        constants.set("InputTextFlags_AutoSelectAll", ImGuiInputTextFlags.AutoSelectAll.toInt())
        constants.set("InputTextFlags_EnterReturnsTrue", ImGuiInputTextFlags.EnterReturnsTrue.toInt())
        constants.set("InputTextFlags_Password", ImGuiInputTextFlags.Password.toInt())
        constants.set("InputTextFlags_ReadOnly", ImGuiInputTextFlags.ReadOnly.toInt())
        constants.set("InputTextFlags_NoHorizontalScroll", ImGuiInputTextFlags.NoHorizontalScroll.toInt())

        // Флаги TreeNode
        constants.set("TreeNodeFlags_None", ImGuiTreeNodeFlags.None.toInt())
        constants.set("TreeNodeFlags_Selected", ImGuiTreeNodeFlags.Selected.toInt())
        constants.set("TreeNodeFlags_Framed", ImGuiTreeNodeFlags.Framed.toInt())
        constants.set("TreeNodeFlags_AllowItemOverlap", ImGuiTreeNodeFlags.AllowOverlap.toInt())
        constants.set("TreeNodeFlags_NoTreePushOnOpen", ImGuiTreeNodeFlags.NoTreePushOnOpen.toInt())
        constants.set("TreeNodeFlags_NoAutoOpenOnLog", ImGuiTreeNodeFlags.NoAutoOpenOnLog.toInt())
        constants.set("TreeNodeFlags_DefaultOpen", ImGuiTreeNodeFlags.DefaultOpen.toInt())
        constants.set("TreeNodeFlags_OpenOnDoubleClick", ImGuiTreeNodeFlags.OpenOnDoubleClick.toInt())
        constants.set("TreeNodeFlags_OpenOnArrow", ImGuiTreeNodeFlags.OpenOnArrow.toInt())
        constants.set("TreeNodeFlags_Leaf", ImGuiTreeNodeFlags.Leaf.toInt())
        constants.set("TreeNodeFlags_Bullet", ImGuiTreeNodeFlags.Bullet.toInt())
        constants.set("TreeNodeFlags_CollapsingHeader", ImGuiTreeNodeFlags.CollapsingHeader.toInt())

        // Флаги Selectable
        constants.set("SelectableFlags_None", ImGuiSelectableFlags.None.toInt())
        constants.set("SelectableFlags_DontClosePopups", ImGuiSelectableFlags.DontClosePopups.toInt())
        constants.set("SelectableFlags_SpanAllColumns", ImGuiSelectableFlags.SpanAllColumns.toInt())
        constants.set("SelectableFlags_AllowDoubleClick", ImGuiSelectableFlags.AllowDoubleClick.toInt())
        constants.set("SelectableFlags_Disabled", ImGuiSelectableFlags.Disabled.toInt())
        constants.set("SelectableFlags_AllowItemOverlap", ImGuiSelectableFlags.AllowOverlap.toInt())

        // Флаги Slider
        constants.set("SliderFlags_None", ImGuiSliderFlags.None.toInt())
        constants.set("SliderFlags_AlwaysClamp", ImGuiSliderFlags.AlwaysClamp.toInt())
        constants.set("SliderFlags_Logarithmic", ImGuiSliderFlags.Logarithmic.toInt())
        constants.set("SliderFlags_NoRoundToFormat", ImGuiSliderFlags.NoRoundToFormat.toInt())
        constants.set("SliderFlags_NoInput", ImGuiSliderFlags.NoInput.toInt())

        // Флаги WindowFlags (дополнительные)
        constants.set("WindowFlags_NoScrollWithMouse", ImGuiWindowFlags.NoScrollWithMouse.toInt())
        constants.set("WindowFlags_NoBackground", ImGuiWindowFlags.NoBackground.toInt())
        constants.set("WindowFlags_NoSavedSettings", ImGuiWindowFlags.NoSavedSettings.toInt())
        constants.set("WindowFlags_MenuBar", ImGuiWindowFlags.MenuBar.toInt())
        constants.set("WindowFlags_HorizontalScrollbar", ImGuiWindowFlags.HorizontalScrollbar.toInt())
        constants.set("WindowFlags_NoFocusOnAppearing", ImGuiWindowFlags.NoFocusOnAppearing.toInt())
        constants.set("WindowFlags_AlwaysAutoResize", ImGuiWindowFlags.AlwaysAutoResize.toInt())
        constants.set("WindowFlags_AlwaysVerticalScrollbar", ImGuiWindowFlags.AlwaysVerticalScrollbar.toInt())
        constants.set("WindowFlags_AlwaysHorizontalScrollbar", ImGuiWindowFlags.AlwaysHorizontalScrollbar.toInt())
        constants.set("WindowFlags_NoNav", ImGuiWindowFlags.NoNav.toInt())
        constants.set("WindowFlags_NoDecoration", ImGuiWindowFlags.NoDecoration.toInt())
        constants.set("WindowFlags_NoInputs", ImGuiWindowFlags.NoInputs.toInt())

        // Флаги ColorEdit / ColorPicker
        constants.set("ColorEditFlags_AlphaBar", ImGuiColorEditFlags.AlphaBar.toInt())
        constants.set("ColorEditFlags_AlphaPreview", ImGuiColorEditFlags.AlphaPreview.toInt())
        constants.set("ColorEditFlags_AlphaPreviewHalf", ImGuiColorEditFlags.AlphaPreviewHalf.toInt())
        constants.set("ColorEditFlags_HDR", ImGuiColorEditFlags.HDR.toInt())
        constants.set("ColorEditFlags_DisplayRGB", ImGuiColorEditFlags.DisplayRGB.toInt())
        constants.set("ColorEditFlags_DisplayHSV", ImGuiColorEditFlags.DisplayHSV.toInt())
        constants.set("ColorEditFlags_DisplayHex", ImGuiColorEditFlags.DisplayHex.toInt())
        constants.set("ColorEditFlags_Uint8", ImGuiColorEditFlags.Uint8.toInt())
        constants.set("ColorEditFlags_Float", ImGuiColorEditFlags.Float.toInt())
        constants.set("ColorEditFlags_PickerHueBar", ImGuiColorEditFlags.PickerHueBar.toInt())
        constants.set("ColorEditFlags_PickerHueWheel", ImGuiColorEditFlags.PickerHueWheel.toInt())
        constants.set("ColorEditFlags_InputRGB", ImGuiColorEditFlags.InputRGB.toInt())
        constants.set("ColorEditFlags_InputHSV", ImGuiColorEditFlags.InputHSV.toInt())
        constants.set("ColorEditFlags_NoSidePreview", ImGuiColorEditFlags.NoSidePreview.toInt())
        constants.set("ColorEditFlags_NoLabel", ImGuiColorEditFlags.NoLabel.toInt())
        constants.set("ColorEditFlags_NoTooltip", ImGuiColorEditFlags.NoTooltip.toInt())
        constants.set("ColorEditFlags_NoOptions", ImGuiColorEditFlags.NoOptions.toInt())
        constants.set("ColorEditFlags_NoInputs", ImGuiColorEditFlags.NoInputs.toInt())
        constants.set("ColorEditFlags_NoDragDrop", ImGuiColorEditFlags.NoDragDrop.toInt())
        constants.set("ColorEditFlags_NoBorder", ImGuiColorEditFlags.NoBorder.toInt())
        constants.set("ColorEditFlags_NoSmallPreview", ImGuiColorEditFlags.NoSmallPreview.toInt())

        // Направления (Dir) — используется в arrowButton и т.п.
        constants.set("Dir_None", ImGuiDir.None.toInt())
        constants.set("Dir_Left", ImGuiDir.Left.toInt())
        constants.set("Dir_Right", ImGuiDir.Right.toInt())
        constants.set("Dir_Up", ImGuiDir.Up.toInt())
        constants.set("Dir_Down", ImGuiDir.Down.toInt())

        // Кнопки мыши
        constants.set("MouseButton_Left", ImGuiMouseButton.Left.toInt())
        constants.set("MouseButton_Right", ImGuiMouseButton.Right.toInt())
        constants.set("MouseButton_Middle", ImGuiMouseButton.Middle.toInt())

        // Флаги Hovered / Focused
        constants.set("HoveredFlags_None", ImGuiHoveredFlags.None.toInt())
        constants.set("HoveredFlags_ChildWindows", ImGuiHoveredFlags.ChildWindows.toInt())
        constants.set("HoveredFlags_RootWindow", ImGuiHoveredFlags.RootWindow.toInt())
        constants.set("HoveredFlags_AnyWindow", ImGuiHoveredFlags.AnyWindow.toInt())
        constants.set("HoveredFlags_AllowWhenBlockedByPopup", ImGuiHoveredFlags.AllowWhenBlockedByPopup.toInt())
        constants.set("HoveredFlags_AllowWhenBlockedByActiveItem", ImGuiHoveredFlags.AllowWhenBlockedByActiveItem.toInt())
        constants.set("HoveredFlags_AllowWhenOverlapped", ImGuiHoveredFlags.AllowWhenOverlapped.toInt())
        constants.set("HoveredFlags_AllowWhenDisabled", ImGuiHoveredFlags.AllowWhenDisabled.toInt())
        constants.set("FocusedFlags_None", ImGuiFocusedFlags.None.toInt())
        constants.set("FocusedFlags_ChildWindows", ImGuiFocusedFlags.ChildWindows.toInt())
        constants.set("FocusedFlags_RootWindow", ImGuiFocusedFlags.RootWindow.toInt())
        constants.set("FocusedFlags_AnyWindow", ImGuiFocusedFlags.AnyWindow.toInt())

        // Флаги DrawList (для polyline и т.п.)
        constants.set("DrawFlags_None", ImDrawFlags.None.toInt())
        constants.set("DrawFlags_Closed", ImDrawFlags.Closed.toInt())
        constants.set("DrawFlags_RoundCornersTopLeft", ImDrawFlags.RoundCornersTopLeft.toInt())
        constants.set("DrawFlags_RoundCornersTopRight", ImDrawFlags.RoundCornersTopRight.toInt())
        constants.set("DrawFlags_RoundCornersBottomLeft", ImDrawFlags.RoundCornersBottomLeft.toInt())
        constants.set("DrawFlags_RoundCornersBottomRight", ImDrawFlags.RoundCornersBottomRight.toInt())
        constants.set("DrawFlags_RoundCornersNone", ImDrawFlags.RoundCornersNone.toInt())
        constants.set("DrawFlags_RoundCornersTop", ImDrawFlags.RoundCornersTop.toInt())
        constants.set("DrawFlags_RoundCornersBottom", ImDrawFlags.RoundCornersBottom.toInt())
        constants.set("DrawFlags_RoundCornersLeft", ImDrawFlags.RoundCornersLeft.toInt())
        constants.set("DrawFlags_RoundCornersRight", ImDrawFlags.RoundCornersRight.toInt())
        constants.set("DrawFlags_RoundCornersAll", ImDrawFlags.RoundCornersAll.toInt())

        // Флаги TabBar / TabItem
        constants.set("TabBarFlags_None", ImGuiTabBarFlags.None.toInt())
        constants.set("TabBarFlags_Reorderable", ImGuiTabBarFlags.Reorderable.toInt())
        constants.set("TabBarFlags_AutoSelectNewTabs", ImGuiTabBarFlags.AutoSelectNewTabs.toInt())
        constants.set("TabBarFlags_TabListPopupButton", ImGuiTabBarFlags.TabListPopupButton.toInt())
        constants.set("TabBarFlags_NoCloseWithMiddleMouseButton", ImGuiTabBarFlags.NoCloseWithMiddleMouseButton.toInt())
        constants.set("TabBarFlags_NoTabListScrollingButtons", ImGuiTabBarFlags.NoTabListScrollingButtons.toInt())
        constants.set("TabBarFlags_NoTooltip", ImGuiTabBarFlags.NoTooltip.toInt())
        constants.set("TabBarFlags_FittingPolicyResizeDown", ImGuiTabBarFlags.FittingPolicyResizeDown.toInt())
        constants.set("TabBarFlags_FittingPolicyScroll", ImGuiTabBarFlags.FittingPolicyScroll.toInt())
        constants.set("TabItemFlags_None", ImGuiTabItemFlags.None.toInt())
        constants.set("TabItemFlags_UnsavedDocument", ImGuiTabItemFlags.UnsavedDocument.toInt())
        constants.set("TabItemFlags_SetSelected", ImGuiTabItemFlags.SetSelected.toInt())
        constants.set("TabItemFlags_NoCloseWithMiddleMouseButton", ImGuiTabItemFlags.NoCloseWithMiddleMouseButton.toInt())
        constants.set("TabItemFlags_NoPushId", ImGuiTabItemFlags.NoPushId.toInt())
        constants.set("TabItemFlags_NoTooltip", ImGuiTabItemFlags.NoTooltip.toInt())

        dl.set("renderLine", RenderDLLineFunction())
        dl.set("renderPolygon", RenderDLPolygonFunction())
        dl.set("renderImage", RenderDLImageFunction())
        dl.set("renderImageQuad", RenderDLImageQuadFunction())
        dl.set("renderText", RenderDLTextFunction())
        dl.set("renderFilledRect", RenderDLFilledRectFunction())
        dl.set("renderRect", RenderDLRectFunction())
        dl.set("renderFilledRectMultiColor", RenderDLFilledRectMultiColorFunction())
        dl.set("renderQuad", RenderDLQuadFunction())
        dl.set("renderFilledQuad", RenderDLFilledQuadFunction())
        dl.set("renderTriangle", RenderDLTriangleFunction())
        dl.set("renderFilledTriangle", RenderDLFilledTriangleFunction())
        dl.set("renderCircle", RenderDLCircleFunction())
        dl.set("renderFilledCircle", RenderDLFilledCircleFunction())
        dl.set("renderNgon", RenderDLNgonFunction())
        dl.set("renderFilledNgon", RenderDLFilledNgonFunction())
        dl.set("renderEllipse", RenderDLEllipseFunction())
        dl.set("renderFilledEllipse", RenderDLFilledEllipseFunction())
        dl.set("renderBezierCubic", RenderDLBezierCubicFunction())
        dl.set("renderBezierQuadratic", RenderDLBezierQuadraticFunction())
        dl.set("renderPolyline", RenderDLPolylineFunction())
        dl.set("renderFilledConvexPolygon", RenderDLFilledConvexPolygonFunction())
        dl.set("pushClipRect", DLPushClipRectFunction())
        dl.set("pushClipRectFullScreen", DLPushClipRectFullScreenFunction())
        dl.set("popClipRect", DLPopClipRectFunction())
        dl.set("pushTextureID", DLPushTextureIDFunction())
        dl.set("popTextureID", DLPopTextureIDFunction())
        dl.set("renderShader", RenderDLShaderFunction())
        for (key in dl.keys()) dl.set(key, guard.wrap(key.tojstring(), dl.get(key)))
    }

    override fun get(key: LuaValue): LuaValue {
        if (key.type() == TSTRING) {
            functions[key]?.let { return it }
        }
        return super.get(key)
    }

    private val functions: Map<LuaValue, LuaValue> by lazy {
        hashMapOf(
            LuaValue.valueOf("begin") to begin(),
            LuaValue.valueOf("endBegin") to endFunc(),
            LuaValue.valueOf("newFrame") to newFrame(),
            LuaValue.valueOf("render") to render(),
            LuaValue.valueOf("text") to text(),
            LuaValue.valueOf("textColored") to textColored(),
            LuaValue.valueOf("textDisabled") to textDisabled(),
            LuaValue.valueOf("bulletText") to bulletText(),
            LuaValue.valueOf("calcTextSize") to calcTextSize(),
            LuaValue.valueOf("createImageObject") to createImageObject(),
            LuaValue.valueOf("image") to image(),
            LuaValue.valueOf("button") to button(),
            LuaValue.valueOf("smallButton") to smallButton(),
            LuaValue.valueOf("arrowButton") to arrowButton(),
            LuaValue.valueOf("checkbox") to checkbox(),
            LuaValue.valueOf("inputText") to inputText(),
            LuaValue.valueOf("inputTextMultiline") to inputTextMultiline(),
            LuaValue.valueOf("inputInt") to inputInt(),
            LuaValue.valueOf("inputFloat") to inputFloat(),
            LuaValue.valueOf("inputDouble") to inputDouble(),
            LuaValue.valueOf("sameLine") to sameLine(),
            LuaValue.valueOf("newLine") to newLine(),
            LuaValue.valueOf("spacing") to spacing(),
            LuaValue.valueOf("separator") to separator(),
            LuaValue.valueOf("beginGroup") to beginGroup(),
            LuaValue.valueOf("endGroup") to endGroup(),
            LuaValue.valueOf("indent") to indent(),
            LuaValue.valueOf("unindent") to unindent(),
            LuaValue.valueOf("setCursorPos") to setCursorPos(),
            LuaValue.valueOf("getCursorPos") to getCursorPos(),
            LuaValue.valueOf("getCursorScreenPos") to getCursorScreenPos(),
            LuaValue.valueOf("treeNode") to treeNode(),
            LuaValue.valueOf("treeNodeEx") to treeNodeEx(),
            LuaValue.valueOf("treePop") to treePop(),
            LuaValue.valueOf("collapsingHeader") to collapsingHeader(),
            LuaValue.valueOf("selectable") to selectable(),
            LuaValue.valueOf("listBox") to listBox(),
            LuaValue.valueOf("setTooltip") to setTooltip(),
            LuaValue.valueOf("beginTooltip") to beginTooltip(),
            LuaValue.valueOf("endTooltip") to endTooltip(),
            LuaValue.valueOf("beginPopup") to beginPopup(),
            LuaValue.valueOf("beginPopupModal") to beginPopupModal(),
            LuaValue.valueOf("openPopup") to openPopup(),
            LuaValue.valueOf("endPopup") to endPopup(),
            LuaValue.valueOf("closeCurrentPopup") to closeCurrentPopup(),
            LuaValue.valueOf("beginMenuBar") to beginMenuBar(),
            LuaValue.valueOf("endMenuBar") to endMenuBar(),
            LuaValue.valueOf("beginMainMenuBar") to beginMainMenuBar(),
            LuaValue.valueOf("endMainMenuBar") to endMainMenuBar(),
            LuaValue.valueOf("beginMenu") to beginMenu(),
            LuaValue.valueOf("endMenu") to endMenu(),
            LuaValue.valueOf("menuItem") to menuItem(),
            LuaValue.valueOf("beginTabBar") to beginTabBar(),
            LuaValue.valueOf("endTabBar") to endTabBar(),
            LuaValue.valueOf("beginTabItem") to beginTabItem(),
            LuaValue.valueOf("endTabItem") to endTabItem(),
            LuaValue.valueOf("beginChild") to beginChild(),
            LuaValue.valueOf("endChild") to endChild(),
            LuaValue.valueOf("pushStyleColor") to pushStyleColor(),
            LuaValue.valueOf("popStyleColor") to popStyleColor(),
            LuaValue.valueOf("pushStyleVar") to pushStyleVar(),
            LuaValue.valueOf("popStyleVar") to popStyleVar(),
            LuaValue.valueOf("createFontObject") to LoadFont(),
            LuaValue.valueOf("renderShader") to RenderShaderFunction(),
            LuaValue.valueOf("pushFont") to pushFont(),
            LuaValue.valueOf("popFont") to popFont(),
            LuaValue.valueOf("pushID") to pushID(),
            LuaValue.valueOf("popID") to popID(),
            LuaValue.valueOf("setNextItemWidth") to setNextItemWidth(),
            LuaValue.valueOf("isItemHovered") to isItemHovered(),
            LuaValue.valueOf("isItemClicked") to isItemClicked(),
            LuaValue.valueOf("isItemActive") to isItemActive(),
            LuaValue.valueOf("isWindowAppearing") to isWindowAppearing(),
            LuaValue.valueOf("isWindowCollapsed") to isWindowCollapsed(),
            LuaValue.valueOf("isWindowFocused") to isWindowFocused(),
            LuaValue.valueOf("isWindowHovered") to isWindowHovered(),
            LuaValue.valueOf("setNextWindowSize") to setNextWindowSize(),
            LuaValue.valueOf("setNextWindowPos") to setNextWindowPos(),
            LuaValue.valueOf("setNextWindowCollapsed") to setNextWindowCollapsed(),
            LuaValue.valueOf("setNextWindowFocus") to setNextWindowFocus(),
            LuaValue.valueOf("getWindowSize") to getWindowSize(),
            LuaValue.valueOf("getWindowPos") to getWindowPos(),
            LuaValue.valueOf("getWindowWidth") to getWindowWidth(),
            LuaValue.valueOf("getWindowHeight") to getWindowHeight(),
            LuaValue.valueOf("beginTable") to beginTable(),
            LuaValue.valueOf("tableSetupColumn") to tableSetupColumn(),
            LuaValue.valueOf("tableHeadersRow") to tableHeadersRow(),
            LuaValue.valueOf("tableNextRow") to tableNextRow(),
            LuaValue.valueOf("tableSetColumnIndex") to tableSetColumnIndex(),
            LuaValue.valueOf("endTable") to endTable(),
            LuaValue.valueOf("sliderFloat") to sliderFloat(),
            LuaValue.valueOf("sliderInt") to sliderInt(),
            LuaValue.valueOf("sliderAngle") to sliderAngle(),
            LuaValue.valueOf("vSliderFloat") to vSliderFloat(),
            LuaValue.valueOf("vSliderInt") to vSliderInt(),
            LuaValue.valueOf("dragFloat") to dragFloat(),
            LuaValue.valueOf("dragInt") to dragInt(),
            LuaValue.valueOf("colorEdit3") to colorEdit3(),
            LuaValue.valueOf("colorEdit4") to colorEdit4(),
            LuaValue.valueOf("colorPicker3") to colorPicker3(),
            LuaValue.valueOf("colorPicker4") to colorPicker4(),
            LuaValue.valueOf("colorButton") to colorButton(),
            LuaValue.valueOf("combo") to combo(),
            LuaValue.valueOf("beginCombo") to beginCombo(),
            LuaValue.valueOf("endCombo") to endCombo(),
            LuaValue.valueOf("radioButton") to radioButton(),
            LuaValue.valueOf("progressBar") to progressBar(),
            LuaValue.valueOf("textWrapped") to textWrapped(),
            LuaValue.valueOf("labelText") to labelText(),
            LuaValue.valueOf("separatorText") to separatorText(),
            LuaValue.valueOf("plotLines") to plotLines(),
            LuaValue.valueOf("plotHistogram") to plotHistogram(),
            LuaValue.valueOf("setScrollHereY") to setScrollHereY(),
            LuaValue.valueOf("setScrollHereX") to setScrollHereX(),
            LuaValue.valueOf("getScrollY") to getScrollY(),
            LuaValue.valueOf("getScrollX") to getScrollX(),
            LuaValue.valueOf("getScrollMaxY") to getScrollMaxY(),
            LuaValue.valueOf("getScrollMaxX") to getScrollMaxX(),
            LuaValue.valueOf("setScrollY") to setScrollY(),
            LuaValue.valueOf("setScrollX") to setScrollX(),
            LuaValue.valueOf("isKeyDown") to isKeyDown(),
            LuaValue.valueOf("isKeyPressed") to isKeyPressed(),
            LuaValue.valueOf("isKeyReleased") to isKeyReleased(),
            LuaValue.valueOf("isMouseDown") to isMouseDown(),
            LuaValue.valueOf("isMouseClicked") to isMouseClicked(),
            LuaValue.valueOf("isMouseReleased") to isMouseReleased(),
            LuaValue.valueOf("isMouseDoubleClicked") to isMouseDoubleClicked(),
            LuaValue.valueOf("isMouseDragging") to isMouseDragging(),
            LuaValue.valueOf("getMousePos") to getMousePos(),
            LuaValue.valueOf("getMouseDragDelta") to getMouseDragDelta(),
            LuaValue.valueOf("isAnyMouseDown") to isAnyMouseDown(),
            LuaValue.valueOf("isItemVisible") to isItemVisible(),
            LuaValue.valueOf("isItemEdited") to isItemEdited(),
            LuaValue.valueOf("isItemDeactivated") to isItemDeactivated(),
            LuaValue.valueOf("isItemDeactivatedAfterEdit") to isItemDeactivatedAfterEdit(),
            LuaValue.valueOf("isItemFocused") to isItemFocused(),
            LuaValue.valueOf("getItemRectMin") to getItemRectMin(),
            LuaValue.valueOf("getItemRectMax") to getItemRectMax(),
            LuaValue.valueOf("getItemRectSize") to getItemRectSize(),
            LuaValue.valueOf("dummy") to dummy(),
            LuaValue.valueOf("alignTextToFramePadding") to alignTextToFramePadding(),
            LuaValue.valueOf("getContentRegionAvail") to getContentRegionAvail(),
            LuaValue.valueOf("getDisplaySize") to getDisplaySize(),
            LuaValue.valueOf("getFrameCount") to getFrameCount(),
            LuaValue.valueOf("getTime") to getTime(),
            LuaValue.valueOf("getFontSize") to getFontSize(),
            LuaValue.valueOf("getTextLineHeight") to getTextLineHeight(),
            LuaValue.valueOf("getTextLineHeightWithSpacing") to getTextLineHeightWithSpacing(),
            LuaValue.valueOf("getFrameHeight") to getFrameHeight(),
            LuaValue.valueOf("getFrameHeightWithSpacing") to getFrameHeightWithSpacing(),
            LuaValue.valueOf("setNextWindowBgAlpha") to setNextWindowBgAlpha(),
            LuaValue.valueOf("setNextWindowContentSize") to setNextWindowContentSize(),
            LuaValue.valueOf("setWindowFocus") to setWindowFocus(),
            LuaValue.valueOf("setWindowSize") to setWindowSize(),
            LuaValue.valueOf("setWindowPos") to setWindowPos(),
            LuaValue.valueOf("setWindowCollapsed") to setWindowCollapsed(),
            LuaValue.valueOf("isPopupOpen") to isPopupOpen(),
            LuaValue.valueOf("openPopupOnItemClick") to openPopupOnItemClick(),
            LuaValue.valueOf("pathClear") to pathClear(),
            LuaValue.valueOf("pathLineTo") to pathLineTo(),
            LuaValue.valueOf("pathStroke") to pathStroke(),
            LuaValue.valueOf("constants") to constants,
            LuaValue.valueOf("dl") to dl,
            LuaValue.valueOf("DL") to dl
        ).mapValues { (key, fn) -> guard.wrap(key.tojstring(), fn) }
    }

    private var context: ImGuiContext? = null
    private var glfwReady = false

    companion object {
        private val activeContexts = mutableListOf<ImGuiContext>()
        private var gameContext: ImGuiContext? = null
        private val reportedShaderErrors = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        private val shaderSamplerName = Regex("[A-Za-z_][A-Za-z0-9_]*")
        private val shaderTargets2D = setOf("2d", "ui", "imgui", "hud")
    }

    fun onGlfwInit() {
        if (context != null) return
        check(RenderSystem.isOnRenderThread()) { "Load ImGui scripts on the render thread" }
        val previous = ImGui.getCurrentContext()
        val created = ImGui.createContext()
        ImGui.setCurrentContext(created)
        try {
            val io = ImGui.getIO()
            io.setConfigErrorRecovery(true)
            io.setConfigErrorRecoveryEnableDebugLog(true)
            io.setConfigErrorRecoveryEnableAssert(false)
            io.iniFilename = null
            io.configFlags = ImGuiConfigFlags.NavEnableKeyboard
            io.addConfigFlags(ImGuiConfigFlags.DockingEnable)
            io.backendFlags = ImGuiBackendFlags.HasMouseCursors

            script.onImGuiInitEvent()
            // Fabric GUI ImGui already installed callbacks for this window. Chaining
            // another set on each reload would leave callbacks into unloaded scripts.
            check(imGuiImplGlfw.init(ClientMain.mc.window.handle(), !previous.isValidPtr))
            glfwReady = true
            if (!DefaultImGui.usesVulkan()) {
                imGuiImplGl3 = ImGuiImplGl3()
                imGuiImplGl3?.init()
            } else {
                imGuiImplBlaze3D = ImGuiImplBlaze3D()
            }
            if (activeContexts.isEmpty()) gameContext = previous
            activeContexts.add(created)
            context = created
        } catch (failure: Throwable) {
            try {
                disposeContext(created)
            } finally {
                ImGui.setCurrentContext(previous)
            }
            throw failure
        }
    }

    fun onFrameRender() {
        val current = context ?: return
        val previous = ImGui.getCurrentContext()
        ImGui.setCurrentContext(current)
        try {
            val framebuffer = Minecraft.getInstance().gameRenderer.mainRenderTarget()
            if (framebuffer != null) {
                if (imGuiImplGl3 != null) {
                    // OpenGL path: bind FBO, render ImGui, unbind FBO
                    val backend = (RenderSystem.getDevice() as GpuDeviceMixin).backend
                    val directStateAccess = (backend as GlDeviceMixin).directStateAccess
                    val frameBufferCache = (backend as GlDeviceMixin).frameBufferCache
                    val colorTextures =
                        mutableListOf<FrameBufferAttachment?>(framebuffer.getColorTexture() as GlTexture?)
                    GlStateManager._glBindFramebuffer(
                        GL30C.GL_FRAMEBUFFER,
                        frameBufferCache.getFbo(directStateAccess, colorTextures, null)
                    )
                    GL11C.glViewport(0, 0, framebuffer.width, framebuffer.height)

                    imGuiImplGl3?.newFrame()
                    imGuiImplGlfw.newFrame()
                    ImGui.newFrame()
                    LuaPostEffects.clear2D()

                    script.onImGuiRenderEvent()

                    ImGui.render()
                    val drawData = ImGui.getDrawData()
                    if (LuaPostEffects.has2D() && drawData.cmdListsCount > 0 && drawData.totalVtxCount > 0) {
                        val canvas = LuaPostEffects.prepare2D(framebuffer.width, framebuffer.height)
                        val canvasTextures =
                            mutableListOf<FrameBufferAttachment?>(canvas.getColorTexture() as GlTexture?)
                        GlStateManager._glBindFramebuffer(
                            GL30C.GL_FRAMEBUFFER,
                            frameBufferCache.getFbo(directStateAccess, canvasTextures, null)
                        )
                        GL11C.glViewport(0, 0, canvas.width, canvas.height)
                        GL11C.glDisable(GL11C.GL_SCISSOR_TEST)
                        GL11C.glColorMask(true, true, true, true)
                        GL11C.glClearColor(0f, 0f, 0f, 0f)
                        GL11C.glClear(GL11C.GL_COLOR_BUFFER_BIT)
                        imGuiImplGl3?.renderDrawData(drawData)
                        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0)
                        LuaPostEffects.draw2D(framebuffer)
                    } else {
                        imGuiImplGl3?.renderDrawData(drawData)
                        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0)
                    }
                } else {
                    val textureView = framebuffer.getColorTextureView()
                    if (textureView != null) {
                        // Blaze3D path: use CommandEncoder and RenderPass for GPU-agnostic rendering
                        imGuiImplBlaze3D?.newFrame()
                        imGuiImplGlfw.newFrame()
                        ImGui.newFrame()
                        LuaPostEffects.clear2D()

                        script.onImGuiRenderEvent()

                        ImGui.render()

                        val drawData = ImGui.getDrawData()
                        if (drawData.cmdListsCount <= 0 || drawData.totalVtxCount <= 0) return
                        val device = RenderSystem.getDevice()
                        val encoder = device.createCommandEncoder()

                        // Upload vertex, index, and uniform data before creating the render pass
                        imGuiImplBlaze3D?.uploadDrawData(drawData, encoder)

                        if (LuaPostEffects.has2D()) {
                            val canvas = LuaPostEffects.prepare2D(framebuffer.width, framebuffer.height)
                            encoder.createRenderPass(
                                Supplier { "ImGui 2D" },
                                canvas.getColorTextureView()!!,
                                Optional.of(Vector4f(0f))
                            ).use { renderPass ->
                                imGuiImplBlaze3D?.renderDrawData(drawData, renderPass)
                            }
                            encoder.submit()
                            LuaPostEffects.draw2D(framebuffer)
                        } else {
                            encoder.createRenderPass(
                                Supplier { "ImGui" },
                                textureView,
                                Optional.empty()
                            ).use { renderPass ->
                                imGuiImplBlaze3D?.renderDrawData(drawData, renderPass)
                            }
                            encoder.submit()
                        }
                    }
                }

                if (ImGui.getIO().hasConfigFlags(ImGuiConfigFlags.ViewportsEnable)) {
                    val pointer = GLFW.glfwGetCurrentContext()
                    ImGui.updatePlatformWindows()
                    ImGui.renderPlatformWindowsDefault()

                    GLFW.glfwMakeContextCurrent(pointer)
                }
            }
        } finally {
            LuaPostEffects.clear2D()
            ImGui.setCurrentContext(previous)
        }
    }

    private val images = mutableSetOf<ImGuiTexture>()

    private fun disposeContext(current: ImGuiContext) {
        try {
            imGuiImplGl3?.shutdown()
            imGuiImplBlaze3D?.dispose()
            if (glfwReady) imGuiImplGlfw.shutdown()
        } finally {
            fonts.clear()
            ImGui.destroyContext(current)
        }
    }

    fun cleanup() {
        images.toList().forEach { it.releaseTexture() }
        val current = context ?: return
        context = null
        ClientMain.mc.execute {
            val previous = ImGui.getCurrentContext()
            activeContexts.remove(current)
            val restore = if (previous.ptr == current.ptr) activeContexts.lastOrNull() ?: gameContext else previous
            ImGui.setCurrentContext(current)
            try {
                disposeContext(current)
            } finally {
                if (restore != null) ImGui.setCurrentContext(restore)
            }
        }
    }

    override fun call(modname: LuaValue, env: LuaValue): LuaValue {
        return this
    }

    private inner class RenderDLTextFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x = args.optdouble(1, 0.0).toFloat()
            val y = args.optdouble(2, 0.0).toFloat()
            val text = args.optjstring(3, "")
            val red = args.optint(4, 255)
            val green = args.optint(5, 255)
            val blue = args.optint(6, 255)
            val alpha = args.optint(7, 255)

            // Вызов напрямую
            queue.renderText(x, y, text, red, green, blue, alpha)
            return TRUE
        }
    }

    private fun textureId(value: LuaValue): Long = when {
        value.isnumber() -> value.tolong()
        value is Textures.ItemTexture -> value.gpuId()
        value is ImGuiTexture -> (value.touserdata() as AtomicLong).get()
        else -> 0L
    }

    // A player portrait is the 8x8 face followed by its translucent hat layer.
    private inline fun imageLayers(args: Varargs, uvStart: Int,
                                   draw: (Float, Float, Float, Float) -> Unit) {
        val u0 = args.optdouble(uvStart, 0.0).toFloat()
        val v0 = args.optdouble(uvStart + 1, 0.0).toFloat()
        val u1 = args.optdouble(uvStart + 2, 1.0).toFloat()
        val v1 = args.optdouble(uvStart + 3, 1.0).toFloat()
        if ((args.arg(1) as? Textures.ItemTexture)?.head == true) {
            for (column in 1..5 step 4) {
                draw((column + u0) / 8f, (1 + v0) / 8f, (column + u1) / 8f, (1 + v1) / 8f)
            }
        } else {
            draw(u0, v0, u1, v1)
        }
    }

    private inner class RenderDLImageFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val textureID = textureId(args.arg(1))
            if (textureID <= 0) return FALSE
            val x = args.optdouble(2, 0.0).toFloat()
            val y = args.optdouble(3, 0.0).toFloat()
            val width = args.optdouble(4, 0.0).toFloat()
            val height = args.optdouble(5, 0.0).toFloat()
            imageLayers(args, 6) { u0, v0, u1, v1 ->
                queue.renderImage(textureID, x, y, width, height, u0, v0, u1, v1)
            }
            return TRUE
        }
    }

    private inner class RenderDLImageQuadFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val textureID = textureId(args.arg(1))
            if (textureID <= 0) return FALSE
            
            // 4 corner points (table with {x, y})
            val p1 = args.arg(2)
            val p2 = args.arg(3)
            val p3 = args.arg(4)
            val p4 = args.arg(5)
            
            val p1x = p1.get("x").optdouble(0.0).toFloat()
            val p1y = p1.get("y").optdouble(0.0).toFloat()
            val p2x = p2.get("x").optdouble(0.0).toFloat()
            val p2y = p2.get("y").optdouble(0.0).toFloat()
            val p3x = p3.get("x").optdouble(0.0).toFloat()
            val p3y = p3.get("y").optdouble(0.0).toFloat()
            val p4x = p4.get("x").optdouble(0.0).toFloat()
            val p4y = p4.get("y").optdouble(0.0).toFloat()
            
            // Color (optional, default to white)
            val red = args.optint(10, 255)
            val green = args.optint(11, 255)
            val blue = args.optint(12, 255)
            val alpha = args.optint(13, 255)
            val color = queue.makeImGuiColor(red, green, blue, alpha)

            imageLayers(args, 6) { u0, v0, u1, v1 ->
                queue.renderImageQuad(textureID, p1x, p1y, p2x, p2y, p3x, p3y, p4x, p4y, u0, v0, u1, v1, color)
            }
            return TRUE
        }
    }

    private inner class RenderDLLineFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x1 = args.optdouble(1, 0.0).toFloat()
            val y1 = args.optdouble(2, 0.0).toFloat()
            val x2 = args.optdouble(3, 0.0).toFloat()
            val y2 = args.optdouble(4, 0.0).toFloat()
            val red = args.optint(5, 255)
            val green = args.optint(6, 255)
            val blue = args.optint(7, 255)
            val alpha = args.optint(8, 255)
            val thickness = args.optdouble(9, 1.0).toFloat()

            queue.renderLine(x1, y1, x2, y2, red, green, blue, alpha, thickness)
            return TRUE
        }
    }

    private inner class RenderDLRectFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x1 = args.optdouble(1, 0.0).toFloat()
            val y1 = args.optdouble(2, 0.0).toFloat()
            val x2 = args.optdouble(3, 0.0).toFloat()
            val y2 = args.optdouble(4, 0.0).toFloat()
            val red = args.optint(5, 255)
            val green = args.optint(6, 255)
            val blue = args.optint(7, 255)
            val alpha = args.optint(8, 255)
            val roudning = args.optdouble(9, 0.0).toFloat()

            queue.renderRect(x1, y1, x2, y2, red, green, blue, alpha, roudning)
            return TRUE
        }
    }

    private inner class RenderDLFilledRectFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x1 = args.optdouble(1, 0.0).toFloat()
            val y1 = args.optdouble(2, 0.0).toFloat()
            val x2 = args.optdouble(3, 0.0).toFloat()
            val y2 = args.optdouble(4, 0.0).toFloat()
            val red = args.optint(5, 255)
            val green = args.optint(6, 255)
            val blue = args.optint(7, 255)
            val alpha = args.optint(8, 255)
            val roudning = args.optdouble(9, 0.0).toFloat()

            queue.renderFilledRect(x1, y1, x2, y2, red, green, blue, alpha, roudning)
            return TRUE
        }
    }

    private inner class RenderDLPolygonFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val pointsTable = args.arg(1)
            if (!pointsTable.istable()) return NIL

            val red = args.optint(2, 255)
            val green = args.optint(3, 255)
            val blue = args.optint(4, 255)
            val alpha = args.optint(5, 255)

            val points = mutableListOf<Pair<Float, Float>>()
            var i = 1
            while (true) {
                val pointTable = pointsTable.get(i)
                if (pointTable.istable()) {
                    val px = pointTable.get("x").optdouble(0.0).toFloat()
                    val py = pointTable.get("y").optdouble(0.0).toFloat()
                    points.add(px to py)
                    i++
                } else break
            }

            if (points.size >= 3) {
                queue.renderPolygon(points, red, green, blue, alpha)
                return TRUE
            }
            return FALSE
        }
    }

    inner class calcTextSize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val text = args.checkjstring(1)
            // Дополнительные параметры (опционально)
            val hideTextAfterDoubleHash = if (args.narg() > 1) args.checkboolean(2) else false
            val wrapWidth = if (args.narg() > 2) args.checkdouble(3).toFloat() else -1.0f

            val size = ImGui.calcTextSize(text, hideTextAfterDoubleHash, wrapWidth)

            return varargsOf(
                valueOf(size.x.toDouble()),
                valueOf(size.y.toDouble())
            )
        }
    }

    inner class sliderFloat : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val value = floatArrayOf(args.checkdouble(2).toFloat())
            val min = args.checkdouble(3).toFloat()
            val max = args.checkdouble(4).toFloat()
            val format = if (args.narg() > 4) args.checkjstring(5) else "%.3f"
            val flags = if (args.narg() > 5) args.checkint(6) else 0
            val changed = ImGui.sliderFloat(label, value, min, max, format, flags)
            return varargsOf(valueOf(changed), valueOf(value[0].toDouble()))
        }
    }

    inner class sliderInt : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val value = intArrayOf(args.checkint(2))
            val min = args.checkint(3)
            val max = args.checkint(4)
            val format = if (args.narg() > 4) args.checkjstring(5) else "%d"
            val flags = if (args.narg() > 5) args.checkint(6) else 0
            val changed = ImGui.sliderInt(label, value, min, max, format, flags)
            return varargsOf(valueOf(changed), valueOf(value[0]))
        }
    }

    inner class vSliderFloat : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val sizeX = args.checkdouble(2).toFloat()
            val sizeY = args.checkdouble(3).toFloat()
            val value = floatArrayOf(args.checkdouble(4).toFloat())
            val min = args.checkdouble(5).toFloat()
            val max = args.checkdouble(6).toFloat()
            val format = if (args.narg() > 6) args.checkjstring(7) else "%.3f"
            val flags = if (args.narg() > 7) args.checkint(8) else 0
            val changed = ImGui.vSliderFloat(label, sizeX, sizeY, value, min, max, format, flags)
            return varargsOf(valueOf(changed), valueOf(value[0].toDouble()))
        }
    }

    inner class vSliderInt : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val sizeX = args.checkdouble(2).toFloat()
            val sizeY = args.checkdouble(3).toFloat()
            val value = intArrayOf(args.checkint(4))
            val min = args.checkint(5)
            val max = args.checkint(6)
            val format = if (args.narg() > 6) args.checkjstring(7) else "%d"
            val flags = if (args.narg() > 7) args.checkint(8) else 0
            val changed = ImGui.vSliderInt(label, sizeX, sizeY, value, min, max, format, flags)
            return varargsOf(valueOf(changed), valueOf(value[0]))
        }
    }

    inner class beginTable : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val name = args.checkjstring(1)
            val column = args.checkint(2)
            val flags = args.optint(3, 0)
            val opened = ImGui.beginTable(name, column, flags)
            return valueOf(opened)
        }
    }

    inner class endTable : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            ImGui.endTable()
            return NIL
        }
    }

    inner class tableSetColumnIndex : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val index = args.checkint(1)
            ImGui.tableSetColumnIndex(index)
            return NIL
        }
    }

    inner class tableNextRow : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val flags = args.optint(1, 0)
            val minRowHeight = args.optdouble(2, 0.0).toFloat()
            ImGui.tableNextRow(flags, minRowHeight)
            return NIL
        }
    }

    inner class tableHeadersRow : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            ImGui.tableHeadersRow()
            return NIL
        }
    }

    inner class tableSetupColumn : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val name = args.checkjstring(1)
            val flags = args.optint(2, 0)
            val initWidthOrWeight = args.optdouble(3, 0.0).toFloat()
            ImGui.tableSetupColumn(name, flags, initWidthOrWeight)
            return NIL
        }
    }

    inner class setNextItemWidth : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val width = args.checkdouble(1).toFloat()

            return NIL
        }
    }

    private inner class LoadFont : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs? {
            // === Аргументы ===
            val filename = args.checkjstring(1)
            val mergeMode = args.optboolean(2, false)
            val pixelSnapH = args.optboolean(3, true)
            val fontSize = args.checkdouble(4).toFloat()
            val customRangesTable = args.arg(5) // Опциональная таблица

            val file = ScriptAssets.font(filename, fontSize)
            if (mergeMode && fonts.isEmpty()) throw LuaError("Load a base font before merging glyphs")

            val builder = ImFontGlyphRangesBuilder()

            // Базовые диапазоны
            builder.addRanges(ImGui.getIO().fonts.glyphRangesDefault)
            builder.addRanges(ImGui.getIO().fonts.glyphRangesCyrillic)
            builder.addRanges(ImGui.getIO().fonts.glyphRangesJapanese)
            builder.addRanges(ImGui.getIO().fonts.glyphRangesChineseFull)
            builder.addRanges(ImGui.getIO().fonts.glyphRangesThai)
            builder.addRanges(ImGui.getIO().fonts.glyphRangesVietnamese)

            // Логика выбора диапазонов
            val rangesToUse = if (!customRangesTable.isnil()) {
                ScriptAssets.ranges(customRangesTable)
            } else {
                // Стандартные расширенные диапазоны (если таблица не передана)
                shortArrayOf(
                    0x2500.toShort(), 0x25FF.toShort(),  // Box + Geometric
                    0x2600.toShort(), 0x26FF.toShort(),  // Misc Symbols
                    0x2700.toShort(), 0x27BF.toShort(),  // Dingbats
                    0x2190.toShort(), 0x21FF.toShort(),  // Arrows
                    0x2000.toShort(), 0x206F.toShort(),  // Punctuation
                    0xE0A0.toShort(), 0xE0A3.toShort(),  // Nerd Font
                    0xE0B0.toShort(), 0xE0B3.toShort(),
                    0xF000.toShort(), 0xF2E0.toShort(),
                    0xE700.toShort(), 0xE7C5.toShort(),
                    0.toShort()
                )
            }

            builder.addRanges(rangesToUse)
            val glyphRanges = builder.buildRanges()

            val config = ImFontConfig()
            try {
                config.setMergeMode(mergeMode)
                config.setPixelSnapH(pixelSnapH)
                val font = ImGui.getIO().fonts.addFontFromFileTTF(file.path, fontSize, config, glyphRanges)
                if (!font.isValidPtr) throw LuaError("ImGui could not load $file")
                return ImGuiFont(font).also { fonts.add(it) }
            } finally {
                config.destroy()
            }
        }
    }

    inner class createImageObject : ZeroArgFunction() {
        override fun call(): LuaValue {
            return ImGuiTexture(images)
        }
    }

    inner class image : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (args.isvalue(1) && args.isvalue(2) && args.isvalue(3)) {
                val image = textureId(args.arg(1))
                if (image > 0) {
                    var overlay = false
                    imageLayers(args, 4) { u0, v0, u1, v1 ->
                        if (!overlay) {
                            ImGui.image(image, args.arg(2).tofloat(), args.arg(3).tofloat(), u0, v0, u1, v1)
                        } else if (ImGui.isItemVisible()) {
                            ImGui.getWindowDrawList().addImage(image,
                                ImGui.getItemRectMinX(), ImGui.getItemRectMinY(),
                                ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY(), u0, v0, u1, v1)
                        }
                        overlay = true
                    }
                    return TRUE
                }
            }
            return FALSE
        }
    }

    private inner class RenderShaderFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            return try {
                val first = args.arg(1)
                val offset = if (first.isstring() && first.tojstring().lowercase() in shaderTargets2D &&
                    args.narg() >= 2) 2 else 1
                val input = args.arg(offset)
                val option = args.arg(offset + 1)
                val request = if (input.istable() && !input.rawget("source").isnil()) input else null
                require(request == null || args.narg() == offset) {
                    "Put all renderShader options in the source table"
                }
                val source = request?.rawget("source") ?: input
                val options = when {
                    request != null -> request
                    option.istable() -> option
                    else -> NIL
                }
                val condition = (if (options.isnil()) NIL else options.rawget("condition")).let {
                    if (it.isnil() && option.isfunction()) option else it
                }
                require(condition.isnil() || condition.isfunction()) {
                    "Expected a shader condition function"
                }
                if (condition.isfunction() && !condition.call().toboolean()) return TRUE
                val images = shaderImages(if (options.isnil()) NIL else options.rawget("textures"))
                val params = shaderVec4(if (options.isnil()) NIL else options.rawget("params"), 0f,
                    listOf("x", "y", "z", "w"))
                val color = shaderVec4(if (options.isnil()) NIL else options.rawget("color"), 1f,
                    listOf("r", "g", "b", "a"))
                val resolved = script.serverAssets?.shaderSource(source) ?: source
                LuaPostEffects.use2D(resolved, images, params, color)
                TRUE
            } catch (e: Exception) {
                val message = e.message ?: "Shader load failed"
                reportShaderError("2d", message, e)
                varargsOf(FALSE, valueOf(message))
            }
        }
    }

    private inner class RenderDLShaderFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            return try {
                val input = args.arg(1)
                val request = if (input.istable() && !input.rawget("source").isnil()) input else null
                val source = request?.rawget("source") ?: input
                val option = args.arg(6)
                val options = when {
                    request != null -> request
                    option.istable() -> option
                    else -> NIL
                }
                val condition = (if (options.isnil()) NIL else options.rawget("condition")).let {
                    if (it.isnil() && option.isfunction()) option else it
                }
                require(condition.isnil() || condition.isfunction()) {
                    "Expected a shader condition function"
                }
                if (condition.isfunction() && !condition.call().toboolean()) return TRUE
                val x = args.checkdouble(2)
                val y = args.checkdouble(3)
                val width = args.checkdouble(4)
                val height = args.checkdouble(5)
                require(x.isFinite() && y.isFinite() && width.isFinite() && height.isFinite()) {
                    "Expected a finite rect"
                }
                require(width > 0.0 && height > 0.0) { "Expected a positive width and height" }
                val radius = (if (options.isnil()) NIL else options.rawget("radius")).optdouble(0.0)
                require(radius.isFinite() && radius >= 0.0) { "Expected a non-negative radius" }
                val margin = (if (options.isnil()) NIL else options.rawget("margin")).optdouble(32.0)
                require(margin.isFinite() && margin >= 0.0) { "Expected a non-negative margin" }
                val under = if (options.isnil()) false else options.rawget("under").optboolean(false)
                val params = shaderVec4(if (options.isnil()) NIL else options.rawget("params"), 0f,
                    listOf("x", "y", "z", "w"))
                val color = shaderVec4(if (options.isnil()) NIL else options.rawget("color"), 1f,
                    listOf("r", "g", "b", "a"))
                val images = shaderImages(if (options.isnil()) NIL else options.rawget("textures"))
                val resolved = script.serverAssets?.shaderSource(source) ?: source
                val io = ImGui.getIO()
                val target = Minecraft.getInstance().gameRenderer.mainRenderTarget()
                val framebufferWidth = target?.width?.toDouble() ?: (io.displaySizeX * io.displayFramebufferScaleX).toDouble()
                val framebufferHeight = target?.height?.toDouble() ?: (io.displaySizeY * io.displayFramebufferScaleY).toDouble()
                val scaleX = if (io.displaySizeX > 0f) framebufferWidth / io.displaySizeX else io.displayFramebufferScaleX.toDouble()
                val scaleY = if (io.displaySizeY > 0f) framebufferHeight / io.displaySizeY else io.displayFramebufferScaleY.toDouble()
                val rect = floatArrayOf(
                    (x * scaleX).toFloat(),
                    (framebufferHeight - (y + height) * scaleY).toFloat(),
                    (width * scaleX).toFloat(),
                    (height * scaleY).toFloat()
                )
                val pixelRadius = (radius * ((scaleX + scaleY) * 0.5)).toFloat()
                val pixelMargin = (margin * ((scaleX + scaleY) * 0.5)).toFloat()
                LuaPostEffects.add2DEffect(resolved, images, rect, pixelRadius, pixelMargin, params, color, under)
                TRUE
            } catch (e: Exception) {
                val message = e.message ?: "Shader load failed"
                reportShaderError("2d_effect", message, e)
                varargsOf(FALSE, valueOf(message))
            }
        }
    }

    private fun reportShaderError(target: String, message: String, failure: Exception) {
        if (!message.startsWith("GLSL compilation/link failed") &&
            reportedShaderErrors.add("${script.scriptName}:$message")) {
            com.mojang.logging.LogUtils.getLogger().error(
                "renderShader failed for target '{}' in '{}': {}", target, script.scriptName, message, failure
            )
        }
    }

    private fun shaderVec4(value: LuaValue, default: Float, keys: List<String>): FloatArray {
        val result = floatArrayOf(default, default, default, default)
        if (value.isnil()) return result
        val table = value.checktable()
        for (i in 0 until 4) {
            val indexed = table.get(i + 1)
            val named = table.get(keys[i])
            val number = when {
                indexed.isnumber() -> indexed
                named.isnumber() -> named
                else -> null
            }
            if (number != null) {
                val f = number.tofloat()
                require(f.isFinite()) { "Shader uniform value must be finite" }
                result[i] = f
            }
        }
        return result
    }

    private fun shaderImages(value: LuaValue): Map<String, String> {
        if (value.isnil()) return emptyMap()
        val table = value.checktable()
        val keys = table.keys()
        require(keys.size <= 8) { "Expected at most 8 named textures" }
        return keys.associate { key ->
            val name = key.checkjstring()
            require(shaderSamplerName.matches(name) && !name.startsWith("gl_") &&
                name != "InSampler" && name != "DepthSampler" && name != "SceneSampler") {
                "Invalid or reserved sampler: $name"
            }
            val path = table.rawget(key).checkjstring()
            name to (script.serverAssets?.shaderImage(path) ?: path)
        }
    }

    inner class pathClear : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            queue.pathClear()
            return TRUE
        }
    }

    inner class pathLineTo : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x = args.checkdouble(1).toFloat()
            val y = args.checkdouble(2).toFloat()
            queue.pathLineTo(x, y)
            return TRUE
        }
    }

    inner class pathStroke : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val color = args.checkint(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val thickness = if (args.narg() > 2) args.checkdouble(3).toFloat() else 1.0f
            queue.pathStroke(color, flags, thickness)
            return TRUE
        }
    }

    inner class newFrame : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.newFrame()
            return TRUE
        }
    }

    inner class render : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.render()
            return TRUE
        }
    }

    inner class begin : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val name = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val opened = ImGui.begin(name, flags)
            return valueOf(opened)
        }
    }

    inner class endFunc : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.end()
            return TRUE
        }
    }

    inner class text : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.text(args.checkjstring(1))
            return NIL
        }
    }

    inner class textColored : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val r = args.checkdouble(1).toFloat()
            val g = args.checkdouble(2).toFloat()
            val b = args.checkdouble(3).toFloat()
            val a = if (args.narg() > 3) args.checkdouble(4).toFloat() else 1.0f
            ImGui.textColored(r, g, b, a, args.checkjstring(5))
            return NIL
        }
    }

    inner class textDisabled : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.textDisabled(args.checkjstring(1))
            return NIL
        }
    }

    inner class bulletText : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.bulletText(args.checkjstring(1))
            return NIL
        }
    }

    inner class button : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val width = if (args.narg() > 1) args.checkdouble(2).toFloat() else 0f
            val height = if (args.narg() > 2) args.checkdouble(3).toFloat() else 0f
            val clicked = ImGui.button(label, width, height)
            return valueOf(clicked)
        }
    }

    inner class smallButton : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val clicked = ImGui.smallButton(args.checkjstring(1))
            return valueOf(clicked)
        }
    }

    inner class arrowButton : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val strId = args.checkjstring(1)
            val dir = args.checkint(2)
            val clicked = ImGui.arrowButton(strId, dir)
            return valueOf(clicked)
        }
    }

    inner class checkbox : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val value = ImBoolean(args.checkboolean(2))
            val changed = ImGui.checkbox(label, value)
            return varargsOf(valueOf(changed), valueOf(value.get()))
        }
    }

    inner class inputText : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val text = ImString(args.checkjstring(2), 256)
            val flags = if (args.narg() > 2) args.checkint(3) else 0
            val changed = ImGui.inputText(label, text, flags)
            return varargsOf(valueOf(changed), valueOf(text.get()))
        }
    }

    inner class inputTextMultiline : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val text = ImString(args.checkjstring(2), 1024)
            val width = if (args.narg() > 2) args.checkdouble(3).toFloat() else 0f
            val height = if (args.narg() > 3) args.checkdouble(4).toFloat() else 0f
            val flags = if (args.narg() > 4) args.checkint(5) else 0
            val changed = ImGui.inputTextMultiline(label, text, width, height, flags)
            return varargsOf(valueOf(changed), valueOf(text.get()))
        }
    }

    inner class inputInt : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val value = ImInt(args.checkint(2))
            val step = if (args.narg() > 2) args.checkint(3) else 1
            val stepFast = if (args.narg() > 3) args.checkint(4) else 100
            val flags = if (args.narg() > 4) args.checkint(5) else 0
            val changed = ImGui.inputInt(label, value, step, stepFast, flags)
            return varargsOf(valueOf(changed), valueOf(value.get()))
        }
    }

    inner class inputFloat : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val value = ImFloat(args.checkdouble(2).toFloat())
            val step = if (args.narg() > 2) args.checkdouble(3).toFloat() else 0.0f
            val stepFast = if (args.narg() > 3) args.checkdouble(4).toFloat() else 0.0f
            val format = if (args.narg() > 4) args.checkjstring(5) else "%.3f"
            val flags = if (args.narg() > 5) args.checkint(6) else 0
            val changed = ImGui.inputFloat(label, value, step, stepFast, format, flags)
            return varargsOf(valueOf(changed), valueOf(value.get().toDouble()))
        }
    }

    inner class inputDouble : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val value = ImDouble(args.checkdouble(2))
            val step = if (args.narg() > 2) args.checkdouble(3) else 0.0
            val stepFast = if (args.narg() > 3) args.checkdouble(4) else 0.0
            val format = if (args.narg() > 4) args.checkjstring(5) else "%.6f"
            val flags = if (args.narg() > 5) args.checkint(6) else 0
            val changed = ImGui.inputDouble(label, value, step, stepFast, format, flags)
            return varargsOf(valueOf(changed), valueOf(value.get()))
        }
    }

    inner class sameLine : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val offsetFromStartX = if (args.narg() > 0) args.checkdouble(1).toFloat() else 0.0f
            val spacing = if (args.narg() > 1) args.checkdouble(2).toFloat() else -1.0f
            ImGui.sameLine(offsetFromStartX, spacing)
            return NIL
        }
    }

    inner class newLine : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.newLine()
            return NIL
        }
    }

    inner class spacing : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.spacing()
            return NIL
        }
    }

    inner class separator : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.separator()
            return NIL
        }
    }

    inner class beginGroup : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.beginGroup()
            return NIL
        }
    }

    inner class endGroup : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endGroup()
            return NIL
        }
    }

    inner class indent : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val indentWidth = if (args.narg() > 0) args.checkdouble(1).toFloat() else 0.0f
            ImGui.indent(indentWidth)
            return NIL
        }
    }

    inner class unindent : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val indentWidth = if (args.narg() > 0) args.checkdouble(1).toFloat() else 0.0f
            ImGui.unindent(indentWidth)
            return NIL
        }
    }

    inner class setCursorPos : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x = args.checkdouble(1).toFloat()
            val y = args.checkdouble(2).toFloat()
            ImGui.setCursorPos(x, y)
            return NIL
        }
    }

    inner class getCursorPos : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val pos = ImGui.getCursorPos()
            return varargsOf(valueOf(pos.x.toDouble()), valueOf(pos.y.toDouble()))
        }
    }

    inner class getCursorScreenPos : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val pos = ImGui.getCursorScreenPos()
            return varargsOf(valueOf(pos.x.toDouble()), valueOf(pos.y.toDouble()))
        }
    }

    inner class treeNode : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val opened = ImGui.treeNode(args.checkjstring(1))
            return valueOf(opened)
        }
    }

    inner class treeNodeEx : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val opened = ImGui.treeNodeEx(label, flags)
            return valueOf(opened)
        }
    }

    inner class treePop : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.treePop()
            return NIL
        }
    }

    inner class collapsingHeader : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val opened = ImGui.collapsingHeader(label, flags)
            return valueOf(opened)
        }
    }

    inner class selectable : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val selected = if (args.narg() > 1) args.checkboolean(2) else false
            val flags = if (args.narg() > 2) args.checkint(3) else 0
            val width = if (args.narg() > 3) args.checkdouble(4).toFloat() else 0f
            val height = if (args.narg() > 4) args.checkdouble(5).toFloat() else 0f
            val clicked = ImGui.selectable(label, selected, flags, width, height)
            return varargsOf(valueOf(clicked), valueOf(selected))
        }
    }

    inner class listBox : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val currentItemRef = ImInt(args.checkint(2))
            val items = args.checktable(3)
            val itemsCount = items.length().toInt()
            val itemsArray = Array(itemsCount) { i -> items.get(i + 1).checkjstring() }
            val heightInItems = if (args.narg() > 3) args.checkint(4) else -1
            ImGui.listBox(label, currentItemRef, itemsArray, heightInItems)
            return valueOf(currentItemRef.get())
        }
    }

    inner class setTooltip : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.setTooltip(args.checkjstring(1))
            return NIL
        }
    }

    inner class beginTooltip : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.beginTooltip()
            return NIL
        }
    }

    inner class endTooltip : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endTooltip()
            return NIL
        }
    }

    inner class beginPopup : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val strId = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val opened = ImGui.beginPopup(strId, flags)
            return valueOf(opened)
        }
    }

    inner class beginPopupModal : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val name = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val opened = ImGui.beginPopupModal(name, flags)
            return valueOf(opened)
        }
    }

    inner class endPopup : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endPopup()
            return NIL
        }
    }

    inner class openPopup : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val strId = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            ImGui.openPopup(strId, flags)
            return NIL
        }
    }

    inner class closeCurrentPopup : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.closeCurrentPopup()
            return NIL
        }
    }

    inner class beginMenuBar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val opened = ImGui.beginMenuBar()
            return valueOf(opened)
        }
    }

    inner class endMenuBar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endMenuBar()
            return NIL
        }
    }

    inner class beginMainMenuBar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val opened = ImGui.beginMainMenuBar()
            return valueOf(opened)
        }
    }

    inner class endMainMenuBar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endMainMenuBar()
            return NIL
        }
    }

    inner class beginMenu : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val enabled = if (args.narg() > 1) args.checkboolean(2) else true
            val opened = ImGui.beginMenu(label, enabled)
            return valueOf(opened)
        }
    }

    inner class endMenu : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endMenu()
            return NIL
        }
    }

    inner class menuItem : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val shortcut = if (args.narg() > 1) args.optjstring(2, "") else ""
            val selected = if (args.narg() > 2) args.checkboolean(3) else false
            val enabled = if (args.narg() > 3) args.checkboolean(4) else true
            val clicked = ImGui.menuItem(label, shortcut, selected, enabled)
            return varargsOf(valueOf(clicked), valueOf(selected))
        }
    }

    inner class beginTabBar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val strId = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val opened = ImGui.beginTabBar(strId, flags)
            return valueOf(opened)
        }
    }

    inner class endTabBar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endTabBar()
            return NIL
        }
    }

    inner class beginTabItem : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            val opened = ImGui.beginTabItem(label, flags)
            return valueOf(opened)
        }
    }

    inner class endTabItem : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endTabItem()
            return NIL
        }
    }

    inner class beginChild : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val strId = args.checkjstring(1)
            val width = if (args.narg() > 1) args.checkdouble(2).toFloat() else 0f
            val height = if (args.narg() > 2) args.checkdouble(3).toFloat() else 0f
            val border = if (args.narg() > 3) args.checkboolean(4) else false
            val flags = if (args.narg() > 4) args.checkint(5) else 0
            val opened = ImGui.beginChild(strId, width, height, border, flags)
            return valueOf(opened)
        }
    }

    inner class endChild : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.endChild()
            return NIL
        }
    }

    inner class pushStyleColor : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val idx = args.checkint(1)
            val r = args.checkdouble(2).toFloat()
            val g = args.checkdouble(3).toFloat()
            val b = args.checkdouble(4).toFloat()
            val a = if (args.narg() > 4) args.checkdouble(5).toFloat() else 1.0f
            ImGui.pushStyleColor(idx, r, g, b, a)
            return NIL
        }
    }

    inner class popStyleColor : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val count = if (args.narg() > 0) args.checkint(1) else 1
            ImGui.popStyleColor(count)
            return NIL
        }
    }

    inner class pushStyleVar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val idx = args.checkint(1)
            val x = args.checkdouble(2).toFloat()
            if (args.narg() > 2){
                val y = args.checkdouble(3).toFloat() 
                ImGui.pushStyleVar(idx, x, y)
            }else{
                ImGui.pushStyleVar(idx, x)
            }

            return NIL
        }
    }

    inner class popStyleVar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val count = if (args.narg() > 0) args.checkint(1) else 1
            ImGui.popStyleVar(count)
            return NIL
        }
    }

    inner class pushFont : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val handle = args.arg(1) as? ImGuiFont ?: throw LuaError("pushFont expects a loaded font")
            if (fonts.none { it === handle }) throw LuaError("Font belongs to a different script or load")
            ImGui.pushFont(handle.font, handle.font.legacySize)
            return NIL
        }
    }

    inner class popFont : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.popFont()
            return NIL
        }
    }

    inner class pushID : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val strId = args.checkjstring(1)
            ImGui.pushID(strId)
            return NIL
        }
    }

    inner class popID : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.popID()
            return NIL
        }
    }

    inner class isItemHovered : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val flags = if (args.narg() > 0) args.checkint(1) else 0
            val hovered = ImGui.isItemHovered(flags)
            return valueOf(hovered)
        }
    }

    inner class isItemClicked : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val mouseButton = if (args.narg() > 0) args.checkint(1) else 0
            val clicked = ImGui.isItemClicked(mouseButton)
            return valueOf(clicked)
        }
    }

    inner class isItemActive : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val active = ImGui.isItemActive()
            return valueOf(active)
        }
    }

    inner class isWindowAppearing : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val appearing = ImGui.isWindowAppearing()
            return valueOf(appearing)
        }
    }

    inner class isWindowCollapsed : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val collapsed = ImGui.isWindowCollapsed()
            return valueOf(collapsed)
        }
    }

    inner class isWindowFocused : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val flags = if (args.narg() > 0) args.checkint(1) else 0
            val focused = ImGui.isWindowFocused(flags)
            return valueOf(focused)
        }
    }

    inner class isWindowHovered : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val flags = if (args.narg() > 0) args.checkint(1) else 0
            val hovered = ImGui.isWindowHovered(flags)
            return valueOf(hovered)
        }
    }

    inner class setNextWindowSize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val width = args.checkdouble(1).toFloat()
            val height = args.checkdouble(2).toFloat()
            val cond = if (args.narg() > 2) args.checkint(3) else 0
            ImGui.setNextWindowSize(width, height, cond)
            return NIL
        }
    }

    inner class setNextWindowPos : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x = args.checkdouble(1).toFloat()
            val y = args.checkdouble(2).toFloat()
            val cond = if (args.narg() > 2) args.checkint(3) else 0
            val pivotX = if (args.narg() > 3) args.checkdouble(4).toFloat() else 0f
            val pivotY = if (args.narg() > 4) args.checkdouble(5).toFloat() else 0f
            ImGui.setNextWindowPos(x, y, cond, pivotX, pivotY)
            return NIL
        }
    }

    inner class setNextWindowCollapsed : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val collapsed = args.checkboolean(1)
            val cond = if (args.narg() > 1) args.checkint(2) else 0
            ImGui.setNextWindowCollapsed(collapsed, cond)
            return NIL
        }
    }

    inner class setNextWindowFocus : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.setNextWindowFocus()
            return NIL
        }
    }

    inner class getWindowSize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val size = ImGui.getWindowSize()
            return varargsOf(valueOf(size.x.toDouble()), valueOf(size.y.toDouble()))
        }
    }

    inner class getWindowPos : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val pos = ImGui.getWindowPos()
            return varargsOf(valueOf(pos.x.toDouble()), valueOf(pos.y.toDouble()))
        }
    }

    inner class getWindowWidth : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val width = ImGui.getWindowWidth()
            return valueOf(width.toDouble())
        }
    }

    inner class getWindowHeight : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val height = ImGui.getWindowHeight()
            return valueOf(height.toDouble())
        }
    }

    inner class sliderAngle : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val vRad = floatArrayOf(args.checkdouble(2).toFloat())
            val degreesMin = if (args.narg() > 2) args.checkdouble(3).toFloat() else -360f
            val degreesMax = if (args.narg() > 3) args.checkdouble(4).toFloat() else 360f
            val changed = ImGui.sliderAngle(label, vRad, degreesMin, degreesMax)
            return varargsOf(valueOf(changed), valueOf(vRad[0].toDouble()))
        }
    }

    inner class dragFloat : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val v = floatArrayOf(args.checkdouble(2).toFloat())
            val speed = if (args.narg() > 2) args.checkdouble(3).toFloat() else 1f
            val min = if (args.narg() > 3) args.checkdouble(4).toFloat() else 0f
            val max = if (args.narg() > 4) args.checkdouble(5).toFloat() else 0f
            val format = if (args.narg() > 5) args.checkjstring(6) else "%.3f"
            val changed = ImGui.dragFloat(label, v, speed, min, max, format)
            return varargsOf(valueOf(changed), valueOf(v[0].toDouble()))
        }
    }

    inner class dragInt : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val v = intArrayOf(args.checkint(2))
            val speed = if (args.narg() > 2) args.checkdouble(3).toFloat() else 1f
            val min = if (args.narg() > 3) args.checkint(4) else 0
            val max = if (args.narg() > 4) args.checkint(5) else 0
            val changed = ImGui.dragInt(label, v, speed, min, max)
            return varargsOf(valueOf(changed), valueOf(v[0]))
        }
    }

    /** Редактор RGB-цвета. Возвращает (changed, r, g, b) в диапазоне 0.0–1.0 */
    inner class colorEdit3 : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val col = floatArrayOf(args.checkdouble(2).toFloat(), args.checkdouble(3).toFloat(), args.checkdouble(4).toFloat())
            val flags = if (args.narg() > 4) args.checkint(5) else 0
            val changed = ImGui.colorEdit3(label, col, flags)
            return varargsOf(arrayOf(valueOf(changed), valueOf(col[0].toDouble()), valueOf(col[1].toDouble()), valueOf(col[2].toDouble())))
        }
    }

    /** Редактор RGBA-цвета. Возвращает (changed, r, g, b, a) в диапазоне 0.0–1.0 */
    inner class colorEdit4 : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val col = floatArrayOf(args.checkdouble(2).toFloat(), args.checkdouble(3).toFloat(), args.checkdouble(4).toFloat(), args.checkdouble(5).toFloat())
            val flags = if (args.narg() > 5) args.checkint(6) else 0
            val changed = ImGui.colorEdit4(label, col, flags)
            return varargsOf(arrayOf(valueOf(changed), valueOf(col[0].toDouble()), valueOf(col[1].toDouble()), valueOf(col[2].toDouble()), valueOf(col[3].toDouble())))
        }
    }

    /** Полноразмерный пикер RGB. Возвращает (changed, r, g, b) в диапазоне 0.0–1.0 */
    inner class colorPicker3 : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val col = floatArrayOf(args.checkdouble(2).toFloat(), args.checkdouble(3).toFloat(), args.checkdouble(4).toFloat())
            val flags = if (args.narg() > 4) args.checkint(5) else 0
            val changed = ImGui.colorPicker3(label, col, flags)
            return varargsOf(arrayOf(valueOf(changed), valueOf(col[0].toDouble()), valueOf(col[1].toDouble()), valueOf(col[2].toDouble())))
        }
    }

    /** Полноразмерный пикер RGBA. Возвращает (changed, r, g, b, a) в диапазоне 0.0–1.0 */
    inner class colorPicker4 : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val col = floatArrayOf(args.checkdouble(2).toFloat(), args.checkdouble(3).toFloat(), args.checkdouble(4).toFloat(), args.checkdouble(5).toFloat())
            val flags = if (args.narg() > 5) args.checkint(6) else 0
            val changed = ImGui.colorPicker4(label, col, flags)
            return varargsOf(arrayOf(valueOf(changed), valueOf(col[0].toDouble()), valueOf(col[1].toDouble()), valueOf(col[2].toDouble()), valueOf(col[3].toDouble())))
        }
    }

    /** Кнопка-квадрат с цветом. Открывает пикер при клике. Возвращает true при нажатии */
    inner class colorButton : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val descId = args.checkjstring(1)
            val r = args.checkdouble(2).toFloat(); val g = args.checkdouble(3).toFloat()
            val b = args.checkdouble(4).toFloat()
            val a = if (args.narg() > 4) args.checkdouble(5).toFloat() else 1f
            val flags = if (args.narg() > 5) args.checkint(6) else 0
            return valueOf(ImGui.colorButton(descId, r, g, b, a, flags))
        }
    }

    /**
     * Простой Combo-виджет с массивом строк.
     * Возвращает (changed, currentIndex).
     */
    inner class combo : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val currentItem = ImInt(args.checkint(2))
            val items = args.checktable(3)
            val count = items.length()
            val itemsArray = Array(count) { i -> items.get(i + 1).checkjstring() }
            val heightInItems = if (args.narg() > 3) args.checkint(4) else -1
            val changed = ImGui.combo(label, currentItem, itemsArray, heightInItems)
            return varargsOf(valueOf(changed), valueOf(currentItem.get()))
        }
    }

    /**
     * Начало расширяемого Combo-блока (ручной контент внутри).
     * Возвращает true, если блок раскрыт — нужно вызвать endCombo().
     */
    inner class beginCombo : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val previewValue = args.checkjstring(2)
            val flags = if (args.narg() > 2) args.checkint(3) else 0
            return valueOf(ImGui.beginCombo(label, previewValue, flags))
        }
    }

    inner class endCombo : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { ImGui.endCombo(); return NIL }
    }

    /**
     * Радиокнопка. Возвращает true при нажатии.
     * Использование: radioButton("label", activeValue == thisValue)
     */
    inner class radioButton : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val active = args.checkboolean(2)
            return valueOf(ImGui.radioButton(label, active))
        }
    }

    /**
     * Полоса прогресса.
     * fraction — заполнение от 0.0 до 1.0.
     * sizeX, sizeY — размер (-1 = авто).
     * overlay — необязательная строка поверх полосы.
     */
    inner class progressBar : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val fraction = args.checkdouble(1).toFloat()
            val sizeX = if (args.narg() > 1) args.checkdouble(2).toFloat() else -1f
            val sizeY = if (args.narg() > 2) args.checkdouble(3).toFloat() else 0f
            val overlay = if (args.narg() > 3) args.checkjstring(4) else ""
            ImGui.progressBar(fraction, sizeX, sizeY, overlay)
            return NIL
        }
    }

    /** Текст с автоматическим переносом по ширине окна */
    inner class textWrapped : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { ImGui.textWrapped(args.checkjstring(1)); return NIL }
    }

    /** Метка слева + значение справа в одну строку */
    inner class labelText : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.labelText(args.checkjstring(1), args.checkjstring(2)); return NIL
        }
    }

    /** Горизонтальный разделитель с текстовой подписью */
    inner class separatorText : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { ImGui.separatorText(args.checkjstring(1)); return NIL }
    }

    /**
     * Линейный график из Lua-таблицы чисел.
     * overlayText — необязательная подпись поверх графика.
     */
    inner class plotLines : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val table = args.checktable(2)
            val count = table.length()
            val values = FloatArray(count) { i -> table.get(i + 1).tofloat() }
            val overlayText = args.optjstring(3, "")
            val scaleMin = if (args.narg() > 3) args.checkdouble(4).toFloat() else Float.MAX_VALUE
            val scaleMax = if (args.narg() > 4) args.checkdouble(5).toFloat() else Float.MAX_VALUE
            val graphW = if (args.narg() > 5) args.checkdouble(6).toFloat() else 0f
            val graphH = if (args.narg() > 6) args.checkdouble(7).toFloat() else 0f
            ImGui.plotLines(label, values, count, 0, overlayText, scaleMin, scaleMax, graphW, graphH)
            return NIL
        }
    }

    /**
     * Гистограмма из Lua-таблицы чисел.
     */
    inner class plotHistogram : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val label = args.checkjstring(1)
            val table = args.checktable(2)
            val count = table.length()
            val values = FloatArray(count) { i -> table.get(i + 1).tofloat() }
            val overlayText = args.optjstring(3, "")
            val scaleMin = if (args.narg() > 3) args.checkdouble(4).toFloat() else Float.MAX_VALUE
            val scaleMax = if (args.narg() > 4) args.checkdouble(5).toFloat() else Float.MAX_VALUE
            val graphW = if (args.narg() > 5) args.checkdouble(6).toFloat() else 0f
            val graphH = if (args.narg() > 6) args.checkdouble(7).toFloat() else 0f
            ImGui.plotHistogram(label, values, count, 0, overlayText, scaleMin, scaleMax, graphW, graphH)
            return NIL
        }
    }

    /** Прокрутить до конца по Y. centerYRatio: 0 = вверх, 0.5 = середина, 1 = низ */
    inner class setScrollHereY : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.setScrollHereY(if (args.narg() > 0) args.checkdouble(1).toFloat() else 0.5f); return NIL
        }
    }

    inner class setScrollHereX : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.setScrollHereX(if (args.narg() > 0) args.checkdouble(1).toFloat() else 0.5f); return NIL
        }
    }

    inner class getScrollY : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getScrollY().toDouble())
    }
    inner class getScrollX : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getScrollX().toDouble())
    }
    inner class getScrollMaxY : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getScrollMaxY().toDouble())
    }
    inner class getScrollMaxX : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getScrollMaxX().toDouble())
    }
    inner class setScrollY : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { ImGui.setScrollY(args.checkdouble(1).toFloat()); return NIL }
    }
    inner class setScrollX : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { ImGui.setScrollX(args.checkdouble(1).toFloat()); return NIL }
    }


    /** Клавиша удерживается прямо сейчас */
    inner class isKeyDown : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isKeyDown(args.checkint(1)))
    }

    /** Клавиша только что нажата (один кадр). repeat — автоповтор при удержании */
    inner class isKeyPressed : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val key = args.checkint(1)
            val repeat = if (args.narg() > 1) args.checkboolean(2) else true
            return valueOf(ImGui.isKeyPressed(key, repeat))
        }
    }

    inner class isKeyReleased : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isKeyReleased(args.checkint(1)))
    }

    /** Кнопка мыши удерживается. button: 0=левая, 1=правая, 2=средняя */
    inner class isMouseDown : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isMouseDown(if (args.narg() > 0) args.checkint(1) else 0))
    }

    inner class isMouseClicked : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val button = if (args.narg() > 0) args.checkint(1) else 0
            val repeat = if (args.narg() > 1) args.checkboolean(2) else false
            return valueOf(ImGui.isMouseClicked(button, repeat))
        }
    }

    inner class isMouseReleased : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isMouseReleased(if (args.narg() > 0) args.checkint(1) else 0))
    }

    inner class isMouseDoubleClicked : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isMouseDoubleClicked(if (args.narg() > 0) args.checkint(1) else 0))
    }

    /** Мышь перетаскивается (зажата и сдвинута дальше lockThreshold) */
    inner class isMouseDragging : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val button = if (args.narg() > 0) args.checkint(1) else 0
            val lockThreshold = if (args.narg() > 1) args.checkdouble(2).toFloat() else -1f
            return valueOf(ImGui.isMouseDragging(button, lockThreshold))
        }
    }

    inner class isAnyMouseDown : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isAnyMouseDown())
    }

    /** Позиция курсора мыши в экранных координатах */
    inner class getMousePos : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val pos = ImGui.getMousePos()
            return varargsOf(valueOf(pos.x.toDouble()), valueOf(pos.y.toDouble()))
        }
    }


    /** Суммарное смещение с момента начала перетаскивания */
    inner class getMouseDragDelta : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val button = if (args.narg() > 0) args.checkint(1) else 0
            val lockThreshold = if (args.narg() > 1) args.checkdouble(2).toFloat() else -1f
            val delta = ImGui.getMouseDragDelta(button, lockThreshold)
            return varargsOf(valueOf(delta.x.toDouble()), valueOf(delta.y.toDouble()))
        }
    }

    inner class isItemVisible : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isItemVisible())
    }
    inner class isItemEdited : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isItemEdited())
    }
    inner class isItemDeactivated : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isItemDeactivated())
    }
    inner class isItemDeactivatedAfterEdit : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isItemDeactivatedAfterEdit())
    }
    inner class isItemFocused : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.isItemFocused())
    }

    /** Верхний-левый угол последнего элемента в экранных координатах */
    inner class getItemRectMin : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val v = ImGui.getItemRectMin(); return varargsOf(valueOf(v.x.toDouble()), valueOf(v.y.toDouble()))
        }
    }

    /** Нижний-правый угол последнего элемента в экранных координатах */
    inner class getItemRectMax : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val v = ImGui.getItemRectMax(); return varargsOf(valueOf(v.x.toDouble()), valueOf(v.y.toDouble()))
        }
    }

    inner class getItemRectSize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val v = ImGui.getItemRectSize(); return varargsOf(valueOf(v.x.toDouble()), valueOf(v.y.toDouble()))
        }
    }

    /** Пустой элемент заданного размера (занимает место в лэйауте) */
    inner class dummy : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.dummy(args.checkdouble(1).toFloat(), args.checkdouble(2).toFloat()); return NIL
        }
    }

    /** Выровнять курсор так, чтобы следующий текст был на высоте рамки виджета */
    inner class alignTextToFramePadding : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { ImGui.alignTextToFramePadding(); return NIL }
    }

    /** Доступная область содержимого текущего окна (w, h) */
    inner class getContentRegionAvail : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val v = ImGui.getContentRegionAvail(); return varargsOf(valueOf(v.x.toDouble()), valueOf(v.y.toDouble()))
        }
    }

    /** Размер дисплея (w, h) */
    inner class getDisplaySize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val io = ImGui.getIO()
            return varargsOf(valueOf(io.displaySizeX.toDouble()), valueOf(io.displaySizeY.toDouble()))
        }
    }

    /** Номер текущего кадра с момента старта */
    inner class getFrameCount : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getFrameCount())
    }

    /** Время в секундах с момента старта */
    inner class getTime : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getTime())
    }

    inner class getFontSize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getFontSize().toDouble())
    }
    inner class getTextLineHeight : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getTextLineHeight().toDouble())
    }
    inner class getTextLineHeightWithSpacing : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getTextLineHeightWithSpacing().toDouble())
    }
    inner class getFrameHeight : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getFrameHeight().toDouble())
    }
    inner class getFrameHeightWithSpacing : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = valueOf(ImGui.getFrameHeightWithSpacing().toDouble())
    }

    /** Установить прозрачность фона следующего окна (0 = полностью прозрачный, 1 = непрозрачный) */
    inner class setNextWindowBgAlpha : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { ImGui.setNextWindowBgAlpha(args.checkdouble(1).toFloat()); return NIL }
    }

    /** Задать размер прокручиваемой области содержимого следующего окна */
    inner class setNextWindowContentSize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            ImGui.setNextWindowContentSize(args.checkdouble(1).toFloat(), args.checkdouble(2).toFloat()); return NIL
        }
    }

    /** Переключить фокус на окно (без аргументов — текущее, со строкой — по имени) */
    inner class setWindowFocus : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            if (args.narg() > 0) ImGui.setWindowFocus(args.checkjstring(1)) else ImGui.setWindowFocus(); return NIL
        }
    }

    /** Задать размер текущего окна (вызывать внутри Begin/End) */
    inner class setWindowSize : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cond = if (args.narg() > 2) args.checkint(3) else 0
            ImGui.setWindowSize(args.checkdouble(1).toFloat(), args.checkdouble(2).toFloat(), cond); return NIL
        }
    }

    inner class setWindowPos : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cond = if (args.narg() > 2) args.checkint(3) else 0
            ImGui.setWindowPos(args.checkdouble(1).toFloat(), args.checkdouble(2).toFloat(), cond); return NIL
        }
    }

    inner class setWindowCollapsed : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cond = if (args.narg() > 1) args.checkint(2) else 0
            ImGui.setWindowCollapsed(args.checkboolean(1), cond); return NIL
        }
    }

    /** Проверить, открыт ли указанный попап */
    inner class isPopupOpen : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val flags = if (args.narg() > 1) args.checkint(2) else 0
            return valueOf(ImGui.isPopupOpen(args.checkjstring(1), flags))
        }
    }

    /** Открыть попап при клике на последний элемент (по умолчанию ПКМ) */
    inner class openPopupOnItemClick : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val strId = if (args.narg() > 0) args.checkjstring(1) else ""
            val mouseButton = if (args.narg() > 1) args.checkint(2) else 1
            ImGui.openPopupOnItemClick(strId, mouseButton); return NIL
        }
    }

    /** Закрашенный прямоугольник с разным цветом в каждом углу (градиент) */
    private inner class RenderDLFilledRectMultiColorFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val x1 = args.optdouble(1, 0.0).toFloat(); val y1 = args.optdouble(2, 0.0).toFloat()
            val x2 = args.optdouble(3, 0.0).toFloat(); val y2 = args.optdouble(4, 0.0).toFloat()
            val rUL = args.optint(5,  255); val gUL = args.optint(6,  255); val bUL = args.optint(7,  255); val aUL = args.optint(8,  255)
            val rUR = args.optint(9,  255); val gUR = args.optint(10, 255); val bUR = args.optint(11, 255); val aUR = args.optint(12, 255)
            val rBR = args.optint(13, 255); val gBR = args.optint(14, 255); val bBR = args.optint(15, 255); val aBR = args.optint(16, 255)
            val rBL = args.optint(17, 255); val gBL = args.optint(18, 255); val bBL = args.optint(19, 255); val aBL = args.optint(20, 255)
            queue.renderFilledRectMultiColor(x1, y1, x2, y2, rUL, gUL, bUL, aUL, rUR, gUR, bUR, aUR, rBR, gBR, bBR, aBR, rBL, gBL, bBL, aBL)
            return TRUE
        }
    }

    /** Четырёхугольник (контур) по 4 произвольным точкам */
    private inner class RenderDLQuadFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val p1x = args.optdouble(1, 0.0).toFloat(); val p1y = args.optdouble(2, 0.0).toFloat()
            val p2x = args.optdouble(3, 0.0).toFloat(); val p2y = args.optdouble(4, 0.0).toFloat()
            val p3x = args.optdouble(5, 0.0).toFloat(); val p3y = args.optdouble(6, 0.0).toFloat()
            val p4x = args.optdouble(7, 0.0).toFloat(); val p4y = args.optdouble(8, 0.0).toFloat()
            val red = args.optint(9, 255); val green = args.optint(10, 255); val blue = args.optint(11, 255); val alpha = args.optint(12, 255)
            val thickness = args.optdouble(13, 1.0).toFloat()
            queue.renderQuad(p1x, p1y, p2x, p2y, p3x, p3y, p4x, p4y, red, green, blue, alpha, thickness)
            return TRUE
        }
    }

    /** Закрашенный четырёхугольник по 4 произвольным точкам */
    private inner class RenderDLFilledQuadFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val p1x = args.optdouble(1, 0.0).toFloat(); val p1y = args.optdouble(2, 0.0).toFloat()
            val p2x = args.optdouble(3, 0.0).toFloat(); val p2y = args.optdouble(4, 0.0).toFloat()
            val p3x = args.optdouble(5, 0.0).toFloat(); val p3y = args.optdouble(6, 0.0).toFloat()
            val p4x = args.optdouble(7, 0.0).toFloat(); val p4y = args.optdouble(8, 0.0).toFloat()
            val red = args.optint(9, 255); val green = args.optint(10, 255); val blue = args.optint(11, 255); val alpha = args.optint(12, 255)
            queue.renderFilledQuad(p1x, p1y, p2x, p2y, p3x, p3y, p4x, p4y, red, green, blue, alpha)
            return TRUE
        }
    }

    /** Треугольник (контур) */
    private inner class RenderDLTriangleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val p1x = args.optdouble(1, 0.0).toFloat(); val p1y = args.optdouble(2, 0.0).toFloat()
            val p2x = args.optdouble(3, 0.0).toFloat(); val p2y = args.optdouble(4, 0.0).toFloat()
            val p3x = args.optdouble(5, 0.0).toFloat(); val p3y = args.optdouble(6, 0.0).toFloat()
            val red = args.optint(7, 255); val green = args.optint(8, 255); val blue = args.optint(9, 255); val alpha = args.optint(10, 255)
            val thickness = args.optdouble(11, 1.0).toFloat()
            queue.renderTriangle(p1x, p1y, p2x, p2y, p3x, p3y, red, green, blue, alpha, thickness)
            return TRUE
        }
    }

    /** Закрашенный треугольник */
    private inner class RenderDLFilledTriangleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val p1x = args.optdouble(1, 0.0).toFloat(); val p1y = args.optdouble(2, 0.0).toFloat()
            val p2x = args.optdouble(3, 0.0).toFloat(); val p2y = args.optdouble(4, 0.0).toFloat()
            val p3x = args.optdouble(5, 0.0).toFloat(); val p3y = args.optdouble(6, 0.0).toFloat()
            val red = args.optint(7, 255); val green = args.optint(8, 255); val blue = args.optint(9, 255); val alpha = args.optint(10, 255)
            queue.renderFilledTriangle(p1x, p1y, p2x, p2y, p3x, p3y, red, green, blue, alpha)
            return TRUE
        }
    }

    /**
     * Окружность (контур).
     * numSegments = 0 — автоматическая тесселяция (рекомендуется).
     */
    private inner class RenderDLCircleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cx = args.optdouble(1, 0.0).toFloat(); val cy = args.optdouble(2, 0.0).toFloat()
            val radius = args.optdouble(3, 1.0).toFloat()
            val red = args.optint(4, 255); val green = args.optint(5, 255); val blue = args.optint(6, 255); val alpha = args.optint(7, 255)
            val numSegments = args.optint(8, 0); val thickness = args.optdouble(9, 1.0).toFloat()
            queue.renderCircle(cx, cy, radius, red, green, blue, alpha, numSegments, thickness)
            return TRUE
        }
    }

    /** Закрашенная окружность */
    private inner class RenderDLFilledCircleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cx = args.optdouble(1, 0.0).toFloat(); val cy = args.optdouble(2, 0.0).toFloat()
            val radius = args.optdouble(3, 1.0).toFloat()
            val red = args.optint(4, 255); val green = args.optint(5, 255); val blue = args.optint(6, 255); val alpha = args.optint(7, 255)
            val numSegments = args.optint(8, 0)
            queue.renderFilledCircle(cx, cy, radius, red, green, blue, alpha, numSegments)
            return TRUE
        }
    }

    /** Правильный n-угольник (контур) с гарантированным числом сторон */
    private inner class RenderDLNgonFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cx = args.optdouble(1, 0.0).toFloat(); val cy = args.optdouble(2, 0.0).toFloat()
            val radius = args.optdouble(3, 1.0).toFloat(); val numSegments = args.checkint(4)
            val red = args.optint(5, 255); val green = args.optint(6, 255); val blue = args.optint(7, 255); val alpha = args.optint(8, 255)
            val thickness = args.optdouble(9, 1.0).toFloat()
            queue.renderNgon(cx, cy, radius, numSegments, red, green, blue, alpha, thickness)
            return TRUE
        }
    }

    /** Закрашенный правильный n-угольник */
    private inner class RenderDLFilledNgonFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cx = args.optdouble(1, 0.0).toFloat(); val cy = args.optdouble(2, 0.0).toFloat()
            val radius = args.optdouble(3, 1.0).toFloat(); val numSegments = args.checkint(4)
            val red = args.optint(5, 255); val green = args.optint(6, 255); val blue = args.optint(7, 255); val alpha = args.optint(8, 255)
            queue.renderFilledNgon(cx, cy, radius, numSegments, red, green, blue, alpha)
            return TRUE
        }
    }

    /** Эллипс (контур). rot — поворот в радианах */
    private inner class RenderDLEllipseFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cx = args.optdouble(1, 0.0).toFloat(); val cy = args.optdouble(2, 0.0).toFloat()
            val rx = args.optdouble(3, 1.0).toFloat(); val ry = args.optdouble(4, 1.0).toFloat()
            val red = args.optint(5, 255); val green = args.optint(6, 255); val blue = args.optint(7, 255); val alpha = args.optint(8, 255)
            val rot = args.optdouble(9, 0.0).toFloat(); val numSegments = args.optint(10, 0); val thickness = args.optdouble(11, 1.0).toFloat()
            queue.renderEllipse(cx, cy, rx, ry, red, green, blue, alpha, rot, numSegments, thickness)
            return TRUE
        }
    }

    /** Закрашенный эллипс */
    private inner class RenderDLFilledEllipseFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val cx = args.optdouble(1, 0.0).toFloat(); val cy = args.optdouble(2, 0.0).toFloat()
            val rx = args.optdouble(3, 1.0).toFloat(); val ry = args.optdouble(4, 1.0).toFloat()
            val red = args.optint(5, 255); val green = args.optint(6, 255); val blue = args.optint(7, 255); val alpha = args.optint(8, 255)
            val rot = args.optdouble(9, 0.0).toFloat(); val numSegments = args.optint(10, 0)
            queue.renderFilledEllipse(cx, cy, rx, ry, red, green, blue, alpha, rot, numSegments)
            return TRUE
        }
    }

    /**
     * Кубическая кривая Безье (4 точки управления).
     * numSegments = 0 — автоматически.
     */
    private inner class RenderDLBezierCubicFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val p1x = args.optdouble(1, 0.0).toFloat(); val p1y = args.optdouble(2, 0.0).toFloat()
            val p2x = args.optdouble(3, 0.0).toFloat(); val p2y = args.optdouble(4, 0.0).toFloat()
            val p3x = args.optdouble(5, 0.0).toFloat(); val p3y = args.optdouble(6, 0.0).toFloat()
            val p4x = args.optdouble(7, 0.0).toFloat(); val p4y = args.optdouble(8, 0.0).toFloat()
            val red = args.optint(9, 255); val green = args.optint(10, 255); val blue = args.optint(11, 255); val alpha = args.optint(12, 255)
            val thickness = args.optdouble(13, 1.0).toFloat(); val numSegments = args.optint(14, 0)
            queue.renderBezierCubic(p1x, p1y, p2x, p2y, p3x, p3y, p4x, p4y, red, green, blue, alpha, thickness, numSegments)
            return TRUE
        }
    }

    /**
     * Квадратичная кривая Безье (3 точки управления).
     * numSegments = 0 — автоматически.
     */
    private inner class RenderDLBezierQuadraticFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val p1x = args.optdouble(1, 0.0).toFloat(); val p1y = args.optdouble(2, 0.0).toFloat()
            val p2x = args.optdouble(3, 0.0).toFloat(); val p2y = args.optdouble(4, 0.0).toFloat()
            val p3x = args.optdouble(5, 0.0).toFloat(); val p3y = args.optdouble(6, 0.0).toFloat()
            val red = args.optint(7, 255); val green = args.optint(8, 255); val blue = args.optint(9, 255); val alpha = args.optint(10, 255)
            val thickness = args.optdouble(11, 1.0).toFloat(); val numSegments = args.optint(12, 0)
            queue.renderBezierQuadratic(p1x, p1y, p2x, p2y, p3x, p3y, red, green, blue, alpha, thickness, numSegments)
            return TRUE
        }
    }

    /**
     * Ломаная линия через массив точек.
     * flags — DrawFlags (например DrawFlags_Closed для замкнутого контура).
     */
    private inner class RenderDLPolylineFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val pointsTable = args.arg(1)
            if (!pointsTable.istable()) return NIL
            val red = args.optint(2, 255); val green = args.optint(3, 255); val blue = args.optint(4, 255); val alpha = args.optint(5, 255)
            val flags = args.optint(6, 0); val thickness = args.optdouble(7, 1.0).toFloat()
            val points = mutableListOf<Pair<Float, Float>>()
            var i = 1
            while (true) {
                val pt = pointsTable.get(i)
                if (pt.istable()) { points.add(pt.get("x").optdouble(0.0).toFloat() to pt.get("y").optdouble(0.0).toFloat()); i++ }
                else break
            }
            if (points.size >= 2) { queue.renderPolyline(points, red, green, blue, alpha, flags, thickness); return TRUE }
            return FALSE
        }
    }

    /** Закрашенный выпуклый многоугольник (точки по часовой стрелке) */
    private inner class RenderDLFilledConvexPolygonFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val pointsTable = args.arg(1)
            if (!pointsTable.istable()) return NIL
            val red = args.optint(2, 255); val green = args.optint(3, 255); val blue = args.optint(4, 255); val alpha = args.optint(5, 255)
            val points = mutableListOf<Pair<Float, Float>>()
            var i = 1
            while (true) {
                val pt = pointsTable.get(i)
                if (pt.istable()) { points.add(pt.get("x").optdouble(0.0).toFloat() to pt.get("y").optdouble(0.0).toFloat()); i++ }
                else break
            }
            if (points.size >= 3) { queue.renderFilledConvexPolygon(points, red, green, blue, alpha); return TRUE }
            return FALSE
        }
    }

    /** Установить прямоугольник отсечения (scissor). intersect = true — пересечение с текущим */
    private inner class DLPushClipRectFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            queue.pushClipRect(
                args.optdouble(1, 0.0).toFloat(), args.optdouble(2, 0.0).toFloat(),
                args.optdouble(3, 0.0).toFloat(), args.optdouble(4, 0.0).toFloat(),
                args.optboolean(5, false)
            ); return NIL
        }
    }

    /** Установить прямоугольник отсечения на весь экран */
    private inner class DLPushClipRectFullScreenFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { queue.pushClipRectFullScreen(); return NIL }
    }

    private inner class DLPopClipRectFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { queue.popClipRect(); return NIL }
    }

    /** Принудительно использовать указанную текстуру для следующих примитивов DrawList */
    private inner class DLPushTextureIDFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { queue.pushTextureID(args.checklong(1)); return NIL }
    }

    private inner class DLPopTextureIDFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs { queue.popTextureID(); return NIL }
    }
}