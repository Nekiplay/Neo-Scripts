package com.nekiplay.neoscripts.common.features.lua.objects.misc

import com.sun.jna.Native
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.util.concurrent.ConcurrentHashMap

data class CField(val type: CType, val offset: Int)

class CType(
    val name: String,
    val layout: MemoryLayout?,
    val unsigned: Boolean = false,
    val fields: Map<String, CField>? = null,
    val element: CType? = null,
    val packed: Boolean = false
) {
    val size = Math.toIntExact(layout?.byteSize() ?: 0)
    val alignment = layout?.byteAlignment()?.toInt() ?: 1

    fun callLayout(): MemoryLayout {
        require(!packed) { "Pass packed $name by pointer" }
        return requireNotNull(layout) { "Invalid void argument" }
    }
}

class CFunctionSignature(
    val name: String,
    val returnType: CType,
    val argTypes: List<CType>,
    val variadic: Boolean
) {
    // An unbound handle can be shared by all libraries exporting this symbol.
    private val fixedHandle by lazy { link(emptyList()) }

    fun handle(extra: List<CType>): MethodHandle =
        if (extra.isEmpty()) fixedHandle else link(extra)

    fun descriptor(extra: List<CType> = emptyList()): FunctionDescriptor {
        val params = (argTypes + extra).map { it.callLayout() }.toTypedArray()
        return if (returnType.layout == null) FunctionDescriptor.ofVoid(*params)
            else FunctionDescriptor.of(returnType.callLayout(), *params)
    }

    private fun link(extra: List<CType>): MethodHandle {
        val descriptor = descriptor(extra)
        val linker = Linker.nativeLinker()
        return if (variadic) linker.downcallHandle(descriptor, Linker.Option.firstVariadicArg(argTypes.size))
            else linker.downcallHandle(descriptor)
    }
}

internal class CDeclarations {
    val types = ConcurrentHashMap<String, CType>()
    val functions = ConcurrentHashMap<String, CFunctionSignature>()

    init {
        fun register(layout: MemoryLayout?, vararg names: String, unsigned: Boolean = false) {
            for (name in names) types[name] = CType(name, layout, unsigned)
        }
        register(null, "void")
        register(ValueLayout.ADDRESS, "ptr", "uintptr_t")
        register(ValueLayout.JAVA_BOOLEAN, "bool", "_Bool")
        register(ValueLayout.JAVA_BYTE, "char", "signed char", "int8_t")
        register(ValueLayout.JAVA_BYTE, "unsigned char", "uint8_t", unsigned = true)
        register(ValueLayout.JAVA_SHORT, "short", "short int", "int16_t")
        register(ValueLayout.JAVA_SHORT, "unsigned short", "unsigned short int", "uint16_t", unsigned = true)
        register(ValueLayout.JAVA_INT, "int", "signed int", "int32_t")
        register(ValueLayout.JAVA_INT, "unsigned", "unsigned int", "uint32_t", unsigned = true)
        val cLong = if (Native.LONG_SIZE == 4) ValueLayout.JAVA_INT else ValueLayout.JAVA_LONG
        register(cLong, "long", "long int")
        register(cLong, "unsigned long", "unsigned long int", unsigned = true)
        register(ValueLayout.JAVA_LONG, "long long", "long long int", "int64_t")
        register(ValueLayout.JAVA_LONG, "unsigned long long", "unsigned long long int", "uint64_t", unsigned = true)
        register(if (Native.SIZE_T_SIZE == 4) ValueLayout.JAVA_INT else ValueLayout.JAVA_LONG, "size_t", unsigned = true)
        register(ValueLayout.JAVA_FLOAT, "float")
        register(ValueLayout.JAVA_DOUBLE, "double")
    }

    private val record = Regex("""(typedef\s+)?(struct|union)\s*(\w*)\s*\{([^{}]*)}\s*(__attribute__\(\(packed\)\))?\s*(\w*)""")
    private val declarator = Regex("""(.+[\s*])([a-zA-Z_]\w*)\s*(?:\[\s*(\d+)\s*])?""")
    private val prototype = Regex("""(.+[\s*])([a-zA-Z_]\w*)\s*\(([^()]*)\)""")

    fun resolve(raw: String): CType {
        val name = raw.trim()
        if (name.endsWith('*')) return types.getValue("ptr")
        return requireNotNull(types[name]) { "Unknown C type '$raw'" }
    }

    private fun parameter(raw: String): CType {
        val arg = raw.trim()
        if (arg.endsWith(']')) return types.getValue("ptr")
        if (arg in types.keys || arg.endsWith('*')) return resolve(arg)
        val rawType = declarator.matchEntire(arg)?.groupValues?.get(1) ?: arg
        return resolve(rawType)
    }

    fun parse(statement: String) {
        val stmt = normalize(statement)
        record.matchEntire(stmt)?.let {
            val (typedef, kind, tag, body, attribute, alias) = it.destructured
            require(tag.isNotEmpty() || alias.isNotEmpty()) { "Missing record name" }
            require(typedef.isEmpty() == alias.isEmpty()) { "Invalid typedef: $stmt" }
            val members = body.split(';').filter { field -> field.isNotBlank() }.flatMap { field ->
                var base = ""
                field.split(',').mapIndexed { index, part ->
                    val declaration = if (index == 0) part.trim() else "$base ${part.trim()}"
                    val match = requireNotNull(declarator.matchEntire(declaration)) { "Invalid field '$field'" }
                    val (raw, name, count) = match.destructured
                    base = raw.substringBefore('*').trim()
                    val type = resolve(raw)
                    val member = if (count.isEmpty()) type else {
                        val n = count.toLong()
                        require(n > 0) { "Invalid array size" }
                        CType("${type.name}[$n]", MemoryLayout.sequenceLayout(n, requireNotNull(type.layout)),
                            element = type, packed = type.packed)
                    }
                    name to member
                }
            }
            val type = define(tag.ifEmpty { alias }, members, attribute.isNotEmpty(), kind == "union")
            if (alias.isNotEmpty()) types[alias] = type
            return
        }
        if (stmt.startsWith("typedef ")) {
            val match = requireNotNull(declarator.matchEntire(stmt.removePrefix("typedef "))) { "Invalid typedef: $stmt" }
            val (raw, name, count) = match.destructured
            require(count.isEmpty()) { "Array typedefs are unsupported" }
            types[name] = resolve(raw)
            return
        }
        val match = requireNotNull(prototype.matchEntire(stmt)) { "Unsupported C declaration: $stmt" }
        val (ret, name, args) = match.destructured
        functions[name] = signature(name, ret, args)
    }

    private fun normalize(raw: String) = raw.replace(Regex("""\b(const|volatile|restrict|extern)\b"""), " ")
        .replace(Regex("""\s+"""), " ").trim()

    fun callback(raw: String): CFunctionSignature {
        val match = requireNotNull(Regex("""([^()]+)\(([^()]*)\)""").matchEntire(normalize(raw))) {
            "Expected a callback prototype such as int(int, ptr)"
        }
        val (ret, args) = match.destructured
        return signature("callback", ret, args)
    }

    fun callbackExtra(raw: String): CType = resolve(normalize(raw)).also {
        require(it.layout != null) { "Invalid void argument in callback ..." }
    }

    // C default argument promotions apply only to the unnamed arguments.
    fun promoted(type: CType): CType = when (type.layout) {
        ValueLayout.JAVA_FLOAT -> types.getValue("double")
        ValueLayout.JAVA_BOOLEAN, ValueLayout.JAVA_BYTE, ValueLayout.JAVA_SHORT -> types.getValue("int")
        else -> type
    }

    private fun signature(name: String, ret: String, args: String): CFunctionSignature {
        val params = args.trim().takeUnless { it.isEmpty() || it == "void" }
            ?.split(',')?.map { it.trim() }.orEmpty()
        val variadic = params.lastOrNull() == "..."
        val fixed = (if (variadic) params.dropLast(1) else params).map { parameter(it) }
        require(fixed.none { it.layout == null }) { "Invalid void parameter in $name" }
        return CFunctionSignature(name, resolve(ret), fixed, variadic)
    }

    // Use the same offsets for Lua field access and native calls, including tail padding.
    fun define(name: String, members: List<Pair<String, CType>>, packed: Boolean, union: Boolean): CType {
        require(members.isNotEmpty()) { "Empty record $name" }
        val fields = linkedMapOf<String, CField>()
        val layouts = mutableListOf<MemoryLayout>()
        var size = 0L
        var alignment = 1L
        fun pad(boundary: Long) {
            val padding = (boundary - size % boundary) % boundary
            if (padding > 0) {
                layouts.add(MemoryLayout.paddingLayout(if (union) size + padding else padding))
                size += padding
            }
        }
        for ((key, type) in members) {
            require(key !in fields) { "Duplicate field $key" }
            val layout = requireNotNull(type.layout) { "Invalid void field $key" }
            val member = if (packed) layout.withByteAlignment(1) else layout
            alignment = maxOf(alignment, member.byteAlignment())
            if (!union) pad(member.byteAlignment())
            fields[key] = CField(type, if (union) 0 else Math.toIntExact(size))
            layouts.add(member)
            size = if (union) maxOf(size, member.byteSize()) else size + member.byteSize()
        }
        pad(alignment)
        val layout = if (union) MemoryLayout.unionLayout(*layouts.toTypedArray())
            else MemoryLayout.structLayout(*layouts.toTypedArray())
        val result = CType(name, layout, fields = fields, packed = packed || members.any { it.second.packed })
        types[name] = result
        types[if (union) "union $name" else "struct $name"] = result
        return result
    }
}
