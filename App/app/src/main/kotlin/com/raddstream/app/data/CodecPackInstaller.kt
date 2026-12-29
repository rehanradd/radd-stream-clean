package com.raddstream.app.data

import java.io.File
import java.math.BigInteger
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Codec pack install primitives (Lane1 23 Dec 2026): safe unzip of
 * the verified pack .zip plus Ed25519 verification that also works
 * on phones older than Android 13 (java.security Ed25519 is API 33+,
 * minSdk is 24 — without this, a signed pack could never install on
 * an old phone and the checker would retry forever).
 *
 * Pure JVM (no Android types) so unit tests prove it on CI.
 */
object CodecPackInstaller {

    /**
     * The 7 NextLib FFmpeg libraries, in System.load dependency
     * order (DT_NEEDED truth from the pack .so files: avutil first,
     * media3ext last because it needs all the others).
     */
    val LIBS = listOf(
        "libavutil.so", "libswresample.so", "libswscale.so",
        "libavcodec.so", "libavformat.so", "libass.so",
        "libmedia3ext.so",
    )
    private const val MAX_LIB_BYTES = 32L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Unzip a verified pack into [stagingDir]. Only the 7 known
     * libraries (as `<abi>/<lib>` or `<lib>`) plus an optional
     * pack.json whose abi must match are accepted; any other entry,
     * duplicate, path traversal, wrong ABI, missing library or size
     * over the caps fails the whole install (returns null) and the
     * staging dir is left for the caller to delete. On success
     * returns lib name -> exact byte size (the install manifest).
     */
    fun extract(zip: File, abi: String, stagingDir: File):
        Map<String, Long>? = runCatching {
        stagingDir.mkdirs()
        val sizes = mutableMapOf<String, Long>()
        var total = 0L
        ZipFile(zip).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name.replace('\\', '/')
                if (name == "pack.json") {
                    if (entry.size > 64 * 1024) return null
                    val bytes = zf.getInputStream(entry).use { it.readBytes() }
                    if (bytes.size > 64 * 1024) return null
                    val text = bytes.decodeToString()
                    val packAbi = Regex("\"abi\"\\s*:\\s*\"([^\"]+)\"")
                        .find(text)?.groupValues?.get(1)
                    if (packAbi != null && packAbi != abi) return null
                    continue
                }
                val lib = when {
                    name.startsWith("$abi/") -> name.removePrefix("$abi/")
                    '/' !in name -> name
                    else -> return null // other ABI / nested path
                }
                if (lib !in LIBS || lib in sizes) return null
                if (entry.size > MAX_LIB_BYTES) return null
                val out = File(stagingDir, lib)
                var written = 0L
                zf.getInputStream(entry).use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            written += n
                            total += n
                            if (written > MAX_LIB_BYTES ||
                                total > MAX_TOTAL_BYTES
                            ) return null
                            o.write(buf, 0, n)
                        }
                    }
                }
                if (written == 0L) return null
                out.setReadable(true, true)
                out.setExecutable(true, true)
                sizes[lib] = written
            }
        }
        if (sizes.keys != LIBS.toSet()) null else sizes
    }.getOrNull()

    /** Manifest text: one `lib=size` line per library, load order. */
    fun manifestText(sizes: Map<String, Long>): String =
        LIBS.joinToString("\n") { "$it=${sizes[it] ?: 0L}" }

    fun parseManifest(raw: String): Map<String, Long> =
        raw.lineSequence().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null
            else line.substring(0, i).trim() to
                (line.substring(i + 1).trim().toLongOrNull() ?: 0L)
        }.toMap()

    /** Installed libs are whole only if every manifest size matches. */
    fun libsWhole(dir: File, manifest: Map<String, Long>): Boolean =
        LIBS.all { lib ->
            val f = File(dir, lib)
            f.isFile && f.length() > 0L &&
                f.length() == (manifest[lib] ?: -1L)
        }

    /**
     * Write [text] to [file] only when its current contents differ
     * (Scope B): the panel config and install markers were rewritten
     * byte-for-byte on every start/check, paying a file write (and
     * an mtime bump) for no change. Returns true when a write
     * happened. A file that cannot be read is treated as different
     * and written, exactly as the unconditional write behaved.
     * Callers run this off the main thread.
     */
    fun writeTextIfChanged(file: File, text: String): Boolean {
        val current = runCatching {
            if (file.isFile) file.readText() else null
        }.getOrNull()
        if (current == text) return false
        file.parentFile?.mkdirs()
        file.writeText(text)
        return true
    }
}

/**
 * Ed25519 verification (RFC 8032) with BigInteger affine math.
 * Verify-only, once per pack install, so speed is not critical.
 * Message here is the pack SHA-256 hex text, signature and public
 * key are the raw 64/32 bytes (caller strips X.509 wrapping).
 */
object Ed25519Verify {
    private val P: BigInteger =
        BigInteger.valueOf(2).pow(255).subtract(BigInteger.valueOf(19))
    private val Q: BigInteger = BigInteger.valueOf(2).pow(252).add(
        BigInteger("27742317777372353535851937790883648493"))
    private val D: BigInteger = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P)
    private val I: BigInteger =
        BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE)
            .divide(BigInteger.valueOf(4)), P)
    // Base point derived, never a typed constant: By = 4/5 mod p,
    // Bx = the even x on the curve for that y (RFC 8032 section 5.1).
    private val BY: BigInteger = BigInteger.valueOf(4)
        .multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
    private val BX: BigInteger = run {
        val y2 = BY.multiply(BY).mod(P)
        val u = y2.subtract(BigInteger.ONE).mod(P)
        val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
        var x = u.multiply(v.modInverse(P)).mod(P)
            .modPow(P.add(BigInteger.valueOf(3))
                .divide(BigInteger.valueOf(8)), P)
        if (v.multiply(x).multiply(x).mod(P) == u.negate().mod(P)) {
            x = x.multiply(I).mod(P)
        }
        if (x.testBit(0)) P.subtract(x) else x
    }

    private data class Pt(val x: BigInteger, val y: BigInteger)

    private fun add(a: Pt, b: Pt): Pt {
        val t = D.multiply(a.x).multiply(b.x)
            .multiply(a.y).multiply(b.y).mod(P)
        val x = a.x.multiply(b.y).add(b.x.multiply(a.y)).mod(P)
            .multiply(BigInteger.ONE.add(t).modInverse(P)).mod(P)
        val y = a.y.multiply(b.y).add(a.x.multiply(b.x)).mod(P)
            .multiply(BigInteger.ONE.subtract(t).mod(P)
                .modInverse(P)).mod(P)
        return Pt(x, y)
    }

    private fun mul(scalar: BigInteger, point: Pt): Pt {
        var result = Pt(BigInteger.ZERO, BigInteger.ONE)
        var addend = point
        var s = scalar
        while (s.signum() > 0) {
            if (s.testBit(0)) result = add(result, addend)
            addend = add(addend, addend)
            s = s.shiftRight(1)
        }
        return result
    }

    private fun decodePoint(bytes: ByteArray): Pt? {
        if (bytes.size != 32) return null
        val bits = bytes.reversedArray()
        val signX = (bits[0].toInt() shr 7) and 1
        bits[0] = (bits[0].toInt() and 0x7f).toByte()
        val y = BigInteger(1, bits)
        if (y >= P) return null
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(BigInteger.ONE).mod(P)
        val v = D.multiply(y2).add(BigInteger.ONE).mod(P)
        var x = u.multiply(v.modInverse(P)).mod(P)
            .modPow(P.add(BigInteger.valueOf(3))
                .divide(BigInteger.valueOf(8)), P)
        val vx2 = v.multiply(x).multiply(x).mod(P)
        when {
            vx2 == u -> Unit
            vx2 == u.negate().mod(P) -> x = x.multiply(I).mod(P)
            else -> return null
        }
        if (x.signum() == 0 && signX == 1) return null
        if ((if (x.testBit(0)) 1 else 0) != signX) {
            x = P.subtract(x)
        }
        return Pt(x, y)
    }

    fun verify(
        publicKey: ByteArray,
        message: ByteArray,
        signature: ByteArray,
    ): Boolean = runCatching {
        if (publicKey.size != 32 || signature.size != 64) {
            return false
        }
        val a = decodePoint(publicKey) ?: return false
        val rBytes = signature.copyOfRange(0, 32)
        val r = decodePoint(rBytes) ?: return false
        val sBytes = signature.copyOfRange(32, 64).reversedArray()
        val s = BigInteger(1, sBytes)
        if (s >= Q) return false
        val h = MessageDigest.getInstance("SHA-512").run {
            update(rBytes); update(publicKey); update(message)
            BigInteger(1, digest().reversedArray())
        }
        val left = mul(s, Pt(BX, BY))
        val right = add(r, mul(h, a))
        left.x == right.x && left.y == right.y
    }.getOrDefault(false)
}
