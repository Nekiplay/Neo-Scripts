package com.nekiplay.neoscripts.common.features.lua.objects.misc

import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import org.luaj.vm2.LuaNumber
import org.luaj.vm2.LuaString
import com.sun.jna.Function as JnaFunction
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.ThreeArgFunction
import org.luaj.vm2.lib.TwoArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.LuaError
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.lang.foreign.Linker
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.ref.Reference
import java.lang.ref.Cleaner
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.collections.iterator
import kotlin.text.iterator

private typealias NativeCallback = java.util.function.Function<Array<Any>, Any?>

class FFILib : LuaTable() {

    private val declarations = CDeclarations()
    private val typeRegistry = declarations.types
    private val loadedLibraries = ConcurrentHashMap<String, NativeLibrary>()
    private val gcEntries = ConcurrentHashMap<Long, Pair<Pointer, LuaValue>>()
    private val metatypeRegistry = ConcurrentHashMap<String, LuaTable>()
    private var debugMode = AtomicBoolean(false)
    private val cleaner = Cleaner.create()

    init {
        set("cdef", CDefFunction())
        set("load", LoadFunction())
        set("new", NewFunction())
        set("cast", CastFunction())
        set("sizeof", SizeOfFunction())
        set("string", StringFunction())
        set("callback", CallbackFunction())
        set("gc", GcFunction())
        val osName = System.getProperty("os.name").lowercase()
        val osType = when {
            osName.contains("win") -> "Windows"
            osName.contains("mac") -> "OSX"
            osName.contains("bsd") -> "BSD"
            else -> "Linux"
        }
        set("os", valueOf(osType))

        set("copy", CopyFunction())
        set("fill", FillFunction())
        set("typeof", TypeOfFunction())
        set("metatype", MetatypeFunction())
        set("C", NativeLibWrapper(NativeLibrary.getProcess(), "C"))
    }

    inner class CDefFunction : TwoArgFunction() {
        override fun call(arg: LuaValue, config: LuaValue?): LuaValue = try {
            define(arg, config)
        } catch (e: IllegalArgumentException) {
            error("ffi.cdef: ${e.message}")
        } catch (e: ArithmeticException) {
            error("ffi.cdef: type size overflow")
        }

        private fun define(arg: LuaValue, config: LuaValue?): LuaValue {
            if (config != null && !config.isnil()) {
                val name = config.get("name").checkjstring()
                val layout = config.get("layout").checktable()

                val fields = (1..layout.length()).map { i ->
                    val entry = layout.get(i).checktable()
                    entry.get(1).checkjstring() to declarations.resolve(entry.get(2).checkjstring())
                }
                declarations.define(name, fields, config.get("packed").toboolean(), config.get("union").toboolean())
                return valueOf(name)
            }

            val cdefString = arg.checkjstring()
            val cleanCdef = cdefString
                .replace(Regex("//.*"), "")
                .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

            val statements = mutableListOf<String>()
            val sb = StringBuilder()
            var depth = 0

            // Умное разделение: игнорируем точки с запятой внутри структур
            for (char in cleanCdef) {
                when (char) {
                    '{' -> depth++
                    '}' -> depth--
                    ';' -> if (depth == 0) {
                        statements.add(sb.toString().trim())
                        sb.setLength(0)
                        continue
                    }
                }
                sb.append(char)
            }
            if (sb.isNotBlank()) statements.add(sb.toString().trim())

            for (stmt in statements) {
                if (stmt.isEmpty()) continue
                declarations.parse(stmt)
            }
            return NIL
        }
    }

    inner class NewFunction : TwoArgFunction() {
        override fun call(typeArg: LuaValue, count: LuaValue): LuaValue {
            val typeName = typeArg.checkjstring()
            val cType = typeRegistry[typeName] ?: return error("FFI: Type $typeName not found")
            
            val n = if (count.isnil()) 1 else count.checkint()

            if (n <= 0 || cType.size == 0) return error("FFI: invalid allocation size")
            val mem = Memory(cType.size.toLong() * n)
            mem.clear()
            return CData(mem, cType, this@FFILib)
        }
    }

    inner class CastFunction : TwoArgFunction() {
        override fun call(typeArg: LuaValue, ptr: LuaValue): LuaValue {
            val typeName = typeArg.checkjstring()
            val cType = typeRegistry[typeName] ?: return error("FFI: Type $typeName not found")

            val p: Pointer = when (ptr) {
                is CData -> ptr.peer
                is LuaNumber -> Pointer(ptr.tolong())
                is LuaUserdata -> ptr.touserdata() as Pointer
                else -> return error("FFI: expected a pointer or address")
            }
            return CData(p, cType, this@FFILib)
        }
    }

    // The pointer owns the stub and the Lua closure. The native stub must not
    // retain the Lua environment through a cycle back to its own automatic arena.
    private class CallbackPointer(
        val stub: MemorySegment,
        val target: NativeCallback
    ) : Pointer(stub.address())

    private class CallbackBridge(target: NativeCallback, type: CType) : NativeCallback {
        private val reference = WeakReference(target)
        private val zero: Any? = when (val layout = type.layout) {
            null -> null
            ValueLayout.ADDRESS -> MemorySegment.NULL
            ValueLayout.JAVA_BOOLEAN -> false
            ValueLayout.JAVA_BYTE -> 0.toByte()
            ValueLayout.JAVA_SHORT -> 0.toShort()
            ValueLayout.JAVA_INT -> 0
            ValueLayout.JAVA_LONG -> 0L
            ValueLayout.JAVA_FLOAT -> 0f
            ValueLayout.JAVA_DOUBLE -> 0.0
            else -> Arena.ofAuto().allocate(layout)
        }

        // An exception escaping a Java upcall can terminate the JVM.
        override fun apply(args: Array<Any>): Any? {
            val target = reference.get() ?: return zero
            return try {
                target.apply(args)
            } catch (failure: Throwable) {
                System.err.println("[FFI] Callback failed: ${failure.message}")
                zero
            }
        }
    }

    inner class CallbackFunction : ThreeArgFunction() {
        private fun extraTypes(sig: CFunctionSignature, types: LuaValue): List<CType> {
            if (!sig.variadic) {
                require(types.isnil()) { "Extra types require a trailing ... in the prototype" }
                return emptyList()
            }
            require(types.istable()) { "Provide the types of ... as the third argument, e.g. {'int', 'double'}" }
            // FFM upcalls have a fixed descriptor. On x64 the promoted arguments
            // occupy the same input locations in fixed and variadic calls.
            require(System.getProperty("os.arch").lowercase() in setOf("amd64", "x86_64")) {
                "Variadic callbacks require x86-64"
            }
            val list = types.checktable()
            return List(list.keys().size) { index ->
                val item = list.rawget(index + 1)
                require(item is LuaString) { "Expected a dense list of C types at index ${index + 1}" }
                declarations.callbackExtra(item.tojstring())
            }
        }

        override fun call(proto: LuaValue, func: LuaValue, types: LuaValue): LuaValue {
            val lua = func.checkfunction()
            return try {
                val sig = declarations.callback(proto.checkjstring())
                val extra = extraTypes(sig, types)
                val parameters = sig.argTypes + extra
                val descriptor = sig.descriptor(extra.map(declarations::promoted))
                val target = NativeCallback { args ->
                    val values = Array(args.size) { i -> fromNative(parameters[i], args[i]) }
                    val result = lua.invoke(varargsOf(values)).arg1()
                    if (sig.returnType.layout == null) null
                    else toNative(null, sig.returnType, result, "callback result")
                }
                val bridge = CallbackBridge(target, sig.returnType)
                val handle = MethodHandles.lookup().findVirtual(
                    java.util.function.Function::class.java, "apply",
                    MethodType.methodType(Any::class.java, Any::class.java)
                ).bindTo(bridge)
                    .asCollector(Array<Any>::class.java, parameters.size)
                    .asType(descriptor.toMethodType())
                val stub = Linker.nativeLinker().upcallStub(handle, descriptor, Arena.ofAuto())
                CData(CallbackPointer(stub, target), typeRegistry.getValue("ptr"), this@FFILib)
            } catch (e: Exception) {
                error("ffi.callback: ${e.message}")
            }
        }
    }

    inner class GcFunction : TwoArgFunction() {
        override fun call(cdata: LuaValue, finalizer: LuaValue): LuaValue {
            if (cdata !is CData) return error("ffi.gc: expected cdata as first argument")

            if (finalizer.isnil()) {
                return cdata
            }

            if (!finalizer.isfunction()) return error("ffi.gc: expected function as second argument")

            // Данные, необходимые для финализатора
            val pointerCopy = cdata.peer
            val typeCopy = cdata.cType
            val ffiRef = this@FFILib

            cleaner.register(cdata, GcAction(finalizer, pointerCopy, typeCopy, ffiRef))

            return cdata
        }
    }

    private class GcAction(
        private val finalizer: LuaValue,
        private val peer: Pointer,
        private val type: CType,
        private val ffi: FFILib
    ) : Runnable {
        override fun run() {
            try {
                val tempCData = CData(peer, type, ffi)
                finalizer.call(tempCData)
            } catch (e: Exception) {
                println("[FFI] Error in ffi.gc finalizer: ${e.message}")
            }
        }
    }

    inner class CopyFunction : ThreeArgFunction() {
        override fun call(dest: LuaValue, src: LuaValue, len: LuaValue): LuaValue {
            val destPtr = when (dest) {
                is CData -> dest.peer
                is LuaNumber -> Pointer(dest.tolong())
                else -> return NIL
            }
            
            when (src) {
                is LuaString -> {
                    val srcStr = src.tojstring()
                    val srcBytes = srcStr.toByteArray()
                    val copyLen = if (len.isnil()) srcBytes.size else minOf(len.checkint(), srcBytes.size)
                    destPtr.write(0, srcBytes, 0, copyLen)
                    destPtr.setByte(copyLen.toLong(), 0.toByte())
                    return NIL
                }
                is CData -> {
                    val srcPtr = src.peer
                    val length = if (len.isnil()) 1024 else len.checkint()
                    val srcArray = srcPtr.getByteArray(0, length)
                    destPtr.write(0, srcArray, 0, length)
                }
                is LuaNumber -> {
                    val srcPtr = Pointer(src.tolong())
                    val length = if (len.isnil()) 1024 else len.checkint()
                    val srcArray = srcPtr.getByteArray(0, length)
                    destPtr.write(0, srcArray, 0, length)
                }
                else -> return NIL
            }
            
            return NIL
        }
    }

    inner class FillFunction : ThreeArgFunction() {
        override fun call(dest: LuaValue, len: LuaValue, value: LuaValue): LuaValue {
            val destPtr = when (dest) {
                is CData -> dest.peer
                is LuaNumber -> Pointer(dest.tolong())
                else -> return NIL
            }
            val length = len.checkint()
            val fillByte = if (value.isnil()) 0 else value.checkint().toByte()

            for (i in 0 until length) {
                destPtr.setByte(i.toLong(), fillByte)
            }
            return NIL
        }
    }

    inner class TypeOfFunction : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val cType = when (arg) {
                is CData -> arg.cType
                is LuaString -> typeRegistry[arg.tojstring()]
                else -> null
            } ?: return NIL
            
            return LuaCType(cType, this@FFILib)
        }
    }

    inner class MetatypeFunction : TwoArgFunction() {
        override fun call(cdata: LuaValue, mt: LuaValue): LuaValue {
            val cType = when (cdata) {
                is LuaString -> typeRegistry[cdata.tojstring()]
                is LuaCType -> cdata.cType
                else -> null
            } ?: return error("metatype: expected ctype")
            
            metatypeRegistry[cType.name] = mt.checktable()
            return valueOf(cType.name)
        }
    }

    class LuaCType(val cType: CType, val ffi: FFILib) : LuaValue() {
        override fun type(): Int = TTABLE
        override fun typename(): String = "ctype"

        override fun get(key: LuaValue): LuaValue {
            return when (key.tojstring()) {
                "size" -> valueOf(cType.size)
                "name" -> valueOf(cType.name)
                "alignment" -> valueOf(cType.alignment)
                else -> super.get(key)
            }
        }
    }

    class CData(
        val peer: Pointer,
        val cType: CType,
        val ffi: FFILib
    ) : LuaValue() {
        override fun type(): Int = TUSERDATA
        override fun typename(): String = "cdata"

        private fun indexedOffset(index: Int): Long {
            val element = cType.element ?: cType
            if (index < 0 || (cType.element != null && index >= cType.size / element.size)) {
                error("Array index out of bounds")
            }
            return index.toLong() * element.size
        }

        override fun get(key: LuaValue): LuaValue {
            if (key.isint()) return getValueAt(indexedOffset(key.toint()), cType.element ?: cType)
            val field = cType.fields?.get(key.tojstring())
            if (field != null) return getValueAt(field.offset.toLong(), field.type)
            val method = ffi.metatypeRegistry[cType.name]?.get(key)
            return if (method != null && !method.isnil()) method else super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            if (key.isint()) {
                setValueAt(indexedOffset(key.toint()), cType.element ?: cType, value)
            } else {
                val field = cType.fields?.get(key.tojstring()) ?: return
                setValueAt(field.offset.toLong(), field.type, value)
            }
        }

        override fun add(value: LuaValue): LuaValue {
            val element = cType.element ?: cType
            return CData(peer.share(value.checklong() * element.size), element, ffi)
        }

        override fun tojstring(): String = peer.toString()

        private fun getValueAt(offset: Long, t: CType): LuaValue = when (t.layout) {
            ValueLayout.ADDRESS -> peer.getPointer(offset)?.let { CData(it, t, ffi) } ?: NIL
            ValueLayout.JAVA_BOOLEAN -> valueOf(peer.getByte(offset).toInt() != 0)
            ValueLayout.JAVA_BYTE -> ffi.number(t, peer.getByte(offset))
            ValueLayout.JAVA_SHORT -> ffi.number(t, peer.getShort(offset))
            ValueLayout.JAVA_INT -> ffi.number(t, peer.getInt(offset))
            ValueLayout.JAVA_LONG -> ffi.number(t, peer.getLong(offset))
            ValueLayout.JAVA_FLOAT -> valueOf(peer.getFloat(offset).toDouble())
            ValueLayout.JAVA_DOUBLE -> valueOf(peer.getDouble(offset))
            else -> CData(peer.share(offset, t.size.toLong()), t, ffi)
        }

        private fun setValueAt(offset: Long, t: CType, v: LuaValue) {
            when (t.layout) {
                ValueLayout.ADDRESS -> peer.setPointer(offset, when {
                    v.isnil() -> null
                    v is CData -> v.peer
                    else -> throw LuaError("Expected cdata or nil")
                })
                ValueLayout.JAVA_BOOLEAN -> peer.setByte(offset, if (v.checkboolean()) 1 else 0)
                ValueLayout.JAVA_BYTE -> peer.setByte(offset, v.checkint().toByte())
                ValueLayout.JAVA_SHORT -> peer.setShort(offset, v.checkint().toShort())
                ValueLayout.JAVA_INT -> peer.setInt(offset, v.checklong().toInt())
                ValueLayout.JAVA_LONG -> peer.setLong(offset, v.checklong())
                ValueLayout.JAVA_FLOAT -> peer.setFloat(offset, v.checkdouble().toFloat())
                ValueLayout.JAVA_DOUBLE -> peer.setDouble(offset, v.checkdouble())
                else -> {
                    if (v !is CData || v.cType !== t) {
                        error("Expected ${t.name} cdata")
                        return
                    }
                    peer.write(offset, v.peer.getByteArray(0, t.size), 0, t.size)
                }
            }
        }
    }

    private fun number(type: CType, n: Number): LuaValue {
        if (type.unsigned) return valueOf(when (n) {
            is Byte -> n.toUByte().toDouble()
            is Short -> n.toUShort().toDouble()
            is Int -> n.toUInt().toDouble()
            else -> n.toLong().toULong().toDouble()
        })
        return if (n is Int || n is Short || n is Byte) valueOf(n.toInt()) else valueOf(n.toDouble())
    }

    inner class SizeOfFunction : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val t = when (arg) {
                is LuaString -> typeRegistry.get(arg.tojstring())
                is LuaCType -> arg.cType
                is CData -> arg.cType
                else -> null
            } ?: return valueOf(0)
            return valueOf(t.size)
        }
    }

    inner class LoadFunction : OneArgFunction() {
        override fun call(arg: LuaValue): LuaValue {
            val name = arg.checkjstring()
            val lib = loadedLibraries.getOrPut(name) { NativeLibrary.getInstance(name) }
            return NativeLibWrapper(lib, name)
        }
    }

    inner class StringFunction : TwoArgFunction() {
        override fun call(ptr: LuaValue, len: LuaValue): LuaValue {
            log("StringFunction: ptr type=${ptr.typename()}")
            val p = (ptr as? CData)?.peer
            log("StringFunction: peer=$p, cType=${(ptr as? CData)?.cType?.name}")
            if (p == null || p == Pointer.NULL) return NIL
            val result = if (len.isnil()) p.getString(0) else String(p.getByteArray(0, len.checkint()))
            log("StringFunction: result='$result'")
            return valueOf(result)
        }
    }

    inner class NativeLibWrapper(val lib: NativeLibrary, val libName: String) : LuaTable() {
        override fun get(key: LuaValue): LuaValue {
            val name = key.tojstring()

            return try {
                val func = lib.getFunction(name)
                NativeFunction(func)
            } catch (e: Exception) {
                super.get(key)
            }
        }
    }

    private fun fromNative(ret: CType, result: Any?): LuaValue = when {
        result == null -> NIL
        result is Boolean -> valueOf(result)
        result is Int && ret.layout == ValueLayout.JAVA_BOOLEAN -> valueOf(result != 0)
        result is Number -> number(ret, result)
        result is MemorySegment && ret.fields != null -> {
            // Copy both call results and callback arguments before their native scope ends.
            val memory = Memory(ret.size.toLong())
            memory.write(0, result.toArray(ValueLayout.JAVA_BYTE), 0, ret.size)
            CData(memory, ret, this)
        }
        result is MemorySegment && result.address() != 0L ->
            CData(Pointer(result.address()), ret, this)
        else -> NIL
    }

    private fun toNative(arena: Arena?, type: CType, v: LuaValue, context: String): Any = when (type.layout) {
        ValueLayout.ADDRESS -> when {
            v.isnil() -> MemorySegment.NULL
            v is CData -> MemorySegment.ofAddress(Pointer.nativeValue(v.peer))
            v is LuaString && arena != null -> arena.allocateFrom(v.tojstring())
            v is LuaNumber -> MemorySegment.ofAddress(v.checklong())
            else -> throw LuaError("Expected pointer for $context")
        }
        ValueLayout.JAVA_BOOLEAN -> if (v.isboolean()) v.checkboolean() else v.checkint() != 0
        ValueLayout.JAVA_BYTE -> v.checkint().toByte()
        ValueLayout.JAVA_SHORT -> v.checkint().toShort()
        ValueLayout.JAVA_INT -> if (v.isboolean()) (if (v.toboolean()) 1 else 0) else v.checklong().toInt()
        ValueLayout.JAVA_LONG -> v.checklong()
        ValueLayout.JAVA_FLOAT -> v.checkdouble().toFloat()
        ValueLayout.JAVA_DOUBLE -> v.checkdouble()
        else -> {
            require(v is CData && v.cType === type) { "Expected ${type.name} cdata for $context" }
            // The linker reads a returned struct after the Lua callback exits.
            (arena ?: Arena.ofAuto()).allocate(type.callLayout()).copyFrom(MemorySegment.ofArray(v.peer.getByteArray(0, type.size)))
        }
    }

    inner class NativeFunction(val jnaFunc: JnaFunction) : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val sig = declarations.functions[jnaFunc.name]
            return try {
                if (sig == null) return undeclared(args)
                val count = args.narg()
                val fixed = sig.argTypes.size
                require(count == fixed || (sig.variadic && count > fixed)) {
                    "Expected ${if (sig.variadic) "at least " else ""}$fixed arguments, got $count"
                }
                val extra = (fixed until count).map { infer(args.arg(it + 1)) }
                val handle = sig.handle(extra)
                Arena.ofConfined().use { arena ->
                    val inputs = ArrayList<Any>(count + 2)
                    inputs.add(MemorySegment.ofAddress(Pointer.nativeValue(jnaFunc)))
                    val ret = sig.returnType
                    if (ret.fields != null) inputs.add(arena)
                    for (i in 0 until count) {
                        val type = if (i < fixed) sig.argTypes[i] else extra[i - fixed]
                        inputs.add(toNative(arena, type, args.arg(i + 1), "argument ${i + 1}"))
                    }
                    val result = handle.invokeWithArguments(inputs)
                    fromNative(ret, result)
                }
            } catch (e: Exception) {
                error("FFI Call Error [${jnaFunc.name}]: ${e.message}")
            } finally {
                // Raw addresses passed to the linker do not retain their JNA Memory.
                Reference.reachabilityFence(args)
            }
        }

        private fun infer(value: LuaValue): CType = when {
            value is CData && value.cType.fields != null -> value.cType
            value is CData || value is LuaString || value.isnil() -> typeRegistry.getValue("ptr")
            value.isboolean() || value.isint() -> typeRegistry.getValue("int")
            value is LuaNumber -> typeRegistry.getValue("double")
            else -> throw LuaError("Unsupported variadic argument")
        }

        // Without a prototype preserve the legacy JNA pointer ABI.
        private fun undeclared(args: Varargs): LuaValue {
            val values = Array<Any?>(args.narg()) { i ->
                when (val v = args.arg(i + 1)) {
                    is CData -> v.peer
                    is LuaNumber -> if (v.isint()) v.toint() else v.todouble()
                    is LuaString -> v.tojstring()
                    else -> null
                }
            }
            val result = jnaFunc.invokePointer(values) ?: return NIL
            return CData(result, typeRegistry.getValue("ptr"), this@FFILib)
        }
    }

    private fun log(msg: String) {
        println("[FFI] $msg")
    }

    fun setDebugMode(enabled: Boolean) {
        debugMode.set(enabled)
    }

    fun disposeLoadedLibraries() {
        loadedLibraries.forEach { it.value.close() }
        loadedLibraries.clear()
        declarations.functions.clear()
    }
}
