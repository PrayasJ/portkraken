package io.github.prayasj.portkraken.core.library

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * PortKraken's own small Windows programs, which are not in the app: virus scanners take them for the app itself. Each is
 * downloaded when it is first needed, and only the exact file built from `tools/` is used. A changed one goes into a new
 * release ([RELEASE]), so that older versions of the app still find theirs.
 */
class Helpers(private val store: File, private val client: OkHttpClient, private val from: String = RELEASE) {
    enum class Program(val file: String, val sha256: String) {
        STEAM("helper.exe", "9250a0954020e51bdd90502e84e9c65975ee0bde929d9f11bd50d7717dd6af61"),
        STARTER("starter.exe", "68306f5cd45b84a15d359f9f1979960fb734fa6defa8a13c0f117bbc101b265f"),
        LINK("link.dll", "624231408b85f01f4d692dbe7eaafc4636545e69f72377529a4841cc34f421c0"),
    }

    /** [program], downloaded now if it isn't here. */
    @Synchronized
    @Throws(IOException::class)
    fun get(program: Program): File {
        val file = File(store, "${program.sha256.take(16)}/${program.file}")
        if (file.isFile && good(program, file.readBytes())) return file
        val bytes = client.newCall(Request.Builder().url("$from/${program.file}").build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("the server answered ${response.code}")
            val source = response.body?.source() ?: throw IOException("nothing came")
            if (source.request(MOST + 1)) throw IOException("too long to be ${program.file}")
            source.readByteArray()
        }
        if (!good(program, bytes)) throw IOException("not the ${program.file} that was expected")
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeBytes(bytes)
        if (!part.renameTo(file)) throw IOException("${program.file} can't be kept")
        return file
    }

    private fun good(program: Program, bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == program.sha256

    companion object {
        const val RELEASE = "https://github.com/PrayasJ/portkraken/releases/download/helpers-2"
        private const val MOST = 1L shl 20
    }
}
