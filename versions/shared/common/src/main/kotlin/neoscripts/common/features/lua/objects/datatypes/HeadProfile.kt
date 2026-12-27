package com.nekiplay.neoscripts.common.features.lua.objects.datatypes

import com.google.common.collect.LinkedHashMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import net.minecraft.world.item.component.ResolvableProfile
import org.luaj.vm2.LuaValue
import java.util.UUID

internal fun readHeadProfile(value: LuaValue): ResolvableProfile? {
    val table = if (value.istable()) value.checktable() else null
    if (table == null && value.type() != LuaValue.TSTRING) return null
    val name = (table?.get("name") ?: value).optjstring("").trim()
    val id = table?.get("id")
    val uuid = if (id != null && id.istable() && id.length() == 4) {
        fun half(i: Int) = (id.get(i).toint().toLong() shl 32) or
            (id.get(i + 1).toint().toLong() and 0xffffffffL)
        UUID(half(1), half(3))
    } else null

    val properties = LinkedHashMultimap.create<String, Property>()
    val entries = table?.get("properties")
    if (entries != null && entries.istable()) {
        for (i in 1..entries.length()) {
            val entry = entries.get(i)
            val key = entry.get("name").optjstring("")
            val data = entry.get("value").optjstring("")
            val signature = entry.get("signature").optjstring("").ifEmpty { null }
            if (key.isNotEmpty() && data.isNotEmpty()) {
                properties.put(key, Property(key, data, signature))
            }
        }
    }

    // Only a dynamic profile lets Minecraft's skin cache resolve a name or UUID.
    if (!properties.containsKey("textures")) {
        if (name.isNotEmpty()) return ResolvableProfile.createUnresolved(name)
        if (uuid != null) return ResolvableProfile.createUnresolved(uuid)
    }
    if (table == null) return null
    return ResolvableProfile.createResolved(GameProfile(uuid ?: UUID.randomUUID(), name, PropertyMap(properties)))
}
