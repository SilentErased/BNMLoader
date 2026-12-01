package dev.bnmloader

import android.content.Context
import android.content.pm.ApplicationInfo
import com.android.apksig.ApkSigner
import org.jf.dexlib2.AccessFlags
import org.jf.dexlib2.Opcode
import org.jf.dexlib2.Opcodes
import org.jf.dexlib2.builder.MutableMethodImplementation
import org.jf.dexlib2.builder.instruction.BuilderInstruction10x
import org.jf.dexlib2.builder.instruction.BuilderInstruction21c
import org.jf.dexlib2.builder.instruction.BuilderInstruction35c
import org.jf.dexlib2.dexbacked.DexBackedDexFile
import org.jf.dexlib2.iface.ClassDef
import org.jf.dexlib2.iface.Method
import org.jf.dexlib2.iface.instruction.ReferenceInstruction
import org.jf.dexlib2.iface.reference.StringReference
import org.jf.dexlib2.immutable.ImmutableClassDef
import org.jf.dexlib2.immutable.ImmutableMethod
import org.jf.dexlib2.immutable.reference.ImmutableMethodReference
import org.jf.dexlib2.immutable.reference.ImmutableStringReference
import org.jf.dexlib2.writer.io.FileDataStore
import org.jf.dexlib2.writer.pool.DexPool
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class scan_result(val unity: Boolean, val il2cpp: Boolean, val patched: Boolean)

class CountingStream(o: OutputStream) : FilterOutputStream(o) {
    var count = 0L

    override fun write(b: Int) {
        out.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
        count += len
    }
}

object Patcher {
    private const val lib_entry = "lib/arm64-v8a/libBNMExplorer.so"
    private const val unity_entry = "lib/arm64-v8a/libunity.so"
    private const val il2cpp_entry = "lib/arm64-v8a/libil2cpp.so"
    private const val lib_string = "BNMExplorer"
    private val target_classes = setOf(
        "Lcom/unity3d/player/UnityPlayerActivity;",
        "Lcom/unity3d/player/UnityPlayerGameActivity;",
        "Lcom/unity3d/player/UnityPlayer;"
    )
    private val dex_name = Regex("classes\\d*\\.dex")
    private val sign_name = Regex("META-INF/.*\\.(SF|RSA|DSA|EC)|META-INF/MANIFEST\\.MF")

    fun scan(ai: ApplicationInfo): scan_result {
        var unity = false
        var il2cpp = false
        var patched = false
        val paths = listOf(ai.sourceDir) + (ai.splitSourceDirs ?: emptyArray())
        for (p in paths) {
            try {
                ZipFile(p).use { z ->
                    if (z.getEntry(unity_entry) != null) unity = true
                    if (z.getEntry(il2cpp_entry) != null) il2cpp = true
                    if (z.getEntry(lib_entry) != null) patched = true
                }
            } catch (e: IOException) {
            }
        }
        return scan_result(unity, il2cpp, patched)
    }

    fun patch(ctx: Context, ai: ApplicationInfo, lib: File, log: (String) -> Unit): List<File> {
        val work = File(ctx.cacheDir, "work").apply {
            deleteRecursively()
            mkdirs()
        }
        val sources = listOf(ai.sourceDir) + (ai.splitSourceDirs ?: emptyArray())
        log("apk parts: ${sources.joinToString { File(it).name }}")
        val signer = Signing.signer(ctx, log)
        var dex_done = false
        var lib_done = false
        val result = ArrayList<File>()
        for ((idx, path) in sources.withIndex()) {
            val src = File(path)
            val raw = File(work, "raw_$idx.apk")
            val signed = File(work, src.name)
            log("[${idx + 1}/${sources.size}] rewriting ${src.name} (${Github.format_size(src.length())})")
            val (dex_ok, lib_ok) = rewrite(src, raw, lib, !dex_done, log)
            if (dex_ok) dex_done = true
            if (lib_ok) lib_done = true
            log("[${idx + 1}/${sources.size}] signing ${src.name} (v1 + v2 + v3)")
            ApkSigner.Builder(listOf(signer))
                .setInputApk(raw)
                .setOutputApk(signed)
                .setV1SigningEnabled(true)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .build()
                .sign()
            raw.delete()
            log("[${idx + 1}/${sources.size}] signed ${src.name} -> ${Github.format_size(signed.length())}")
            result.add(signed)
        }
        if (!dex_done) throw IllegalStateException("unity player class not found in any dex")
        if (!lib_done) throw IllegalStateException("libunity.so not found - arm64-v8a build required")
        return result
    }

    private fun rewrite(src: File, dst: File, lib: File, need_dex: Boolean, log: (String) -> Unit): Pair<Boolean, Boolean> {
        var dex_ok = false
        var lib_part = false
        var entries = 0
        ZipFile(src).use { zin ->
            lib_part = zin.getEntry(unity_entry) != null
            if (zin.getEntry(lib_entry) != null) log("removing old libBNMExplorer.so entry from ${src.name}")
            val cs = CountingStream(dst.outputStream().buffered())
            ZipOutputStream(cs).use { zo ->
                for (e in zin.entries()) {
                    entries++
                    val n = e.name
                    if (sign_name.matches(n)) continue
                    if (lib_part && n == lib_entry) continue
                    if (need_dex && !dex_ok && dex_name.matches(n)) {
                        log("checking dex ${n} (${Github.format_size(e.size)})...")
                        val orig = zin.getInputStream(e).readBytes()
                        val patched = patch_dex(orig, log)
                        if (patched != null) dex_ok = true
                        val data = patched ?: orig
                        begin(zo, cs, n, e.method == ZipEntry.STORED, data.size.toLong(), crc_of(data))
                        zo.write(data)
                    } else {
                        begin(zo, cs, n, e.method == ZipEntry.STORED, e.size, e.crc)
                        zin.getInputStream(e).use { it.copyTo(zo) }
                    }
                    zo.closeEntry()
                }
                if (lib_part) {
                    val data = lib.readBytes()
                    begin(zo, cs, lib_entry, true, data.size.toLong(), crc_of(data))
                    zo.write(data)
                    zo.closeEntry()
                    log("added $lib_entry (${Github.format_size(data.size.toLong())})")
                }
            }
            log("${src.name}: $entries entries processed")
        }
        return Pair(dex_ok, lib_part)
    }

    private fun crc_of(data: ByteArray): Long = CRC32().apply { update(data) }.value

    private fun begin(zo: ZipOutputStream, cs: CountingStream, name: String, stored: Boolean, size: Long, crc: Long) {
        val e = ZipEntry(name)
        if (stored) {
            e.method = ZipEntry.STORED
            e.size = size
            e.compressedSize = size
            e.crc = crc
            val align = if (name.endsWith(".so")) 4096 else 4
            var pad = ((align - (cs.count + 30 + name.toByteArray().size) % align) % align).toInt()
            if (pad in 1..3) pad += align
            if (pad > 0) {
                e.extra = ByteBuffer.allocate(pad).order(ByteOrder.LITTLE_ENDIAN)
                    .putShort(0xD935.toShort())
                    .putShort((pad - 4).toShort())
                    .array()
            }
        }
        zo.putNextEntry(e)
    }

    private fun patch_dex(bytes: ByteArray, log: (String) -> Unit): ByteArray? {
        val opcodes = Opcodes.getDefault()
        val dex = DexBackedDexFile(opcodes, bytes)
        val target = dex.classes.firstOrNull { it.type in target_classes } ?: return null
        log("target class found: ${target.type}")
        val pool = DexPool(opcodes)
        for (c in dex.classes) pool.internClass(if (c.type == target.type) hook_class(c, log) else c)
        val tmp = File.createTempFile("dex", ".tmp")
        try {
            pool.writeTo(FileDataStore(tmp))
            return tmp.readBytes()
        } finally {
            tmp.delete()
        }
    }

    private fun hook_class(c: ClassDef, log: (String) -> Unit): ClassDef {
        val direct = c.directMethods.toList()
        val clinit = direct.firstOrNull { it.name == "<clinit>" }
        if (clinit != null && clinit.implementation != null && already_hooked(clinit)) {
            log("${c.type}: loadLibrary hook already present, keeping dex as is")
            return c
        }
        val methods: List<Method> = if (clinit != null) {
            log("${c.type}: injecting loadLibrary into existing <clinit>")
            direct.map { if (it.name == "<clinit>") with_load(it) else it }
        } else {
            log("${c.type}: no <clinit> found, creating one with loadLibrary")
            direct + new_clinit(c.type)
        }
        return ImmutableClassDef(
            c.type, c.accessFlags, c.superclass, c.interfaces, c.sourceFile, c.annotations,
            c.staticFields, c.instanceFields, methods, c.virtualMethods
        )
    }

    private fun already_hooked(m: Method): Boolean {
        val impl = m.implementation ?: return false
        return impl.instructions.any { ins ->
            ins.opcode == Opcode.CONST_STRING &&
                ((ins as? ReferenceInstruction)?.reference as? StringReference)?.string == lib_string
        }
    }

    private fun load_ref() = ImmutableMethodReference("Ljava/lang/System;", "loadLibrary", listOf("Ljava/lang/String;"), "V")

    private fun with_load(m: Method): Method {
        val impl = m.implementation ?: throw IllegalStateException("<clinit> has no code")
        if (impl.registerCount < 1) throw IllegalStateException("<clinit> has no free registers")
        val mi = MutableMethodImplementation(impl)
        mi.addInstruction(0, BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0, load_ref()))
        mi.addInstruction(0, BuilderInstruction21c(Opcode.CONST_STRING, 0, ImmutableStringReference(lib_string)))
        return ImmutableMethod(m.definingClass, m.name, m.parameters, m.returnType, m.accessFlags, m.annotations, m.hiddenApiRestrictions, mi)
    }

    private fun new_clinit(type: String): Method {
        val mi = MutableMethodImplementation(1)
        mi.addInstruction(BuilderInstruction21c(Opcode.CONST_STRING, 0, ImmutableStringReference(lib_string)))
        mi.addInstruction(BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0, load_ref()))
        mi.addInstruction(BuilderInstruction10x(Opcode.RETURN_VOID))
        return ImmutableMethod(type, "<clinit>", emptyList(), "V", AccessFlags.STATIC.value or AccessFlags.CONSTRUCTOR.value, null, null, mi)
    }
}
