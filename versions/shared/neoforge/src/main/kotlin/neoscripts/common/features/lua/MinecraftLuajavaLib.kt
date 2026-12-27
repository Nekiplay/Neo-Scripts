package com.nekiplay.neoscripts.common.features.lua

import org.luaj.vm2.lib.jse.LuajavaLib
import java.util.LinkedHashSet

class MinecraftLuajavaLib : LuajavaLib() {

    override fun classForName(name: String): Class<*> {
        val candidates = classCandidates(name)
        val loaders = candidateClassLoaders()
        for (loader in loaders) {
            for (candidate in candidates) {
                try {
                    return if (loader == null) Class.forName(candidate) else Class.forName(candidate, true, loader)
                } catch (ignored: ClassNotFoundException) {
                }
            }
        }
        throw ClassNotFoundException(name)
    }

    private fun classCandidates(name: String): List<String> {
        // NeoForge runs with Mojang-mapped names at runtime, so the requested
        // class name is already the runtime name.
        return listOf(name)
    }

    private fun candidateClassLoaders(): List<ClassLoader?> {
        val loaders = LinkedHashSet<ClassLoader?>()
        loaders.add(Thread.currentThread().contextClassLoader)
        loaders.add(javaClass.classLoader)
        loaders.add(LuajavaLib::class.java.classLoader)
        loaders.add(ClassLoader.getSystemClassLoader())
        return loaders.toList() + listOf<ClassLoader?>(null)
    }
}