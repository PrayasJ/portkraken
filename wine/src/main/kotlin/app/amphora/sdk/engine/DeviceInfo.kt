package app.amphora.sdk.engine

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.StatFs
import android.system.Os
import android.system.OsConstants
import androidx.annotation.StringRes
import app.amphora.sdk.R
import java.io.File

/** What the SDK knows about the device, for the support check and bug reports. */
public data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    /** SoC model ("SM8750"), when the platform reports it. */
    val soc: String?,
    /** GL_RENDERER, e.g. "Adreno (TM) 830". */
    val gpu: String?,
    /** Adreno model number parsed from [gpu]. */
    val adreno: Int?,
    val android: String,
    val sdk: Int,
    val kernel: String,
    val pageSize: Long,
    val totalRam: Long,
    val storageFree: Long,
    val storageTotal: Long,
    val abis: List<String>,
) {
    /** One line for a session's log, so that a shared log says what it ran on. */
    public fun logLine(): String = "$manufacturer $model · ${soc ?: "unknown chip"} · ${gpu ?: "unknown GPU"} · " +
        "Android $android (API $sdk) · kernel $kernel · ${pageSize / 1024} KB pages · " +
        "${totalRam shr 20} MB RAM · ${storageFree shr 30} GB free"

    /**
     * Whether games run on the phone's own graphics driver: the one that comes with the engine is for Adreno 6xx
     * and newer. What such a device can run is limited.
     */
    val systemDriver: Boolean
        get() = gpu != null && (adreno == null || adreno < 600)

    /** Whether Direct3D up to 11 goes through Wine's own translation: DXVK asks more than these drivers have. */
    val plainDirect3d: Boolean
        get() = systemDriver && gpu?.contains("Xclipse", ignoreCase = true) != true

    /** Whether the chip can't read the textures PC games come with: Mali and PowerVR. */
    val lacksPcTextures: Boolean
        get() = plainDirect3d && adreno == null

    /** Adreno 6xx and newer; only 8xx and device-verified 7xx (730/735/740/750) are Supported, the rest are untried. */
    val support: Support
        get() =
            when {
                "arm64-v8a" !in abis ->
                    Support.Unsupported(
                        reason = "Requires 64-bit ARM (arm64-v8a)",
                        reasonRes = R.string.amphora_device_need_arm64,
                    )
                gpu == null && adreno == null ->
                    Support.Unsupported(
                        reason = "The graphics chip could not be read",
                        reasonRes = R.string.amphora_device_no_gpu,
                    )
                systemDriver ->
                    Support.Untested(
                        reason = "$gpu runs on its own driver, which runs only some games",
                        reasonRes = R.string.amphora_device_own_driver,
                    )
                adreno in 800..899 || adreno in VERIFIED_ADRENO_7XX -> Support.Supported
                // The driver has 6xx too. A weak chip still runs the games light enough for it.
                else ->
                    Support.Untested(
                        reason = "Adreno $adreno is supported in principle, but not yet device-verified",
                        reasonRes = R.string.amphora_device_adreno_7xx_untested,
                    )
            }

    private companion object {
        val VERIFIED_ADRENO_7XX = setOf(730, 735, 740, 750)
    }
}

public sealed interface Support {
    public data object Supported : Support

    public data class Untested(
        val reason: String,
        @get:StringRes val reasonRes: Int = R.string.amphora_device_adreno_7xx_untested,
    ) : Support {
        public fun reason(context: Context): String = context.getString(reasonRes)
    }

    public data class Unsupported(
        val reason: String,
        @get:StringRes val reasonRes: Int,
        val reasonArgs: List<Any> = emptyList(),
    ) : Support {
        @SuppressLint("StringFormatInvalid")
        public fun reason(context: Context): String = if (reasonArgs.isEmpty()) {
            context.getString(reasonRes)
        } else {
            context.getString(reasonRes, *reasonArgs.toTypedArray())
        }
    }
}

/** Collects [DeviceInfo]. Creates a throwaway EGL context; call off the main thread. */
internal object DeviceProbe {
    fun probe(context: Context, storage: File): DeviceInfo {
        val gpu = runCatching { glRenderer() }.getOrNull()
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        val stat = StatFs(storage.path)
        return DeviceInfo(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            soc = Build.SOC_MODEL.takeIf { it != Build.UNKNOWN },
            gpu = gpu,
            adreno = gpu?.let(::parseAdreno),
            android = Build.VERSION.RELEASE,
            sdk = Build.VERSION.SDK_INT,
            kernel = System.getProperty("os.version").orEmpty(),
            pageSize = Os.sysconf(OsConstants._SC_PAGESIZE),
            totalRam = memory.totalMem,
            storageFree = stat.availableBytes,
            storageTotal = stat.totalBytes,
            abis = Build.SUPPORTED_ABIS.toList(),
        )
    }

    /** "Adreno (TM) 830" → 830. */
    fun parseAdreno(renderer: String): Int? = Regex("""Adreno\D*(\d{3})""").find(renderer)?.groupValues?.get(1)?.toInt()

    private fun glRenderer(): String? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) return null
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
        try {
            val attribs =
                intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE,
                    EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE,
                    EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_NONE,
                )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) return null
            val config = configs[0]
            val ctx = EGL14.eglCreateContext(
                display,
                config,
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
                0,
            )
            val surface = EGL14.eglCreatePbufferSurface(
                display,
                config,
                intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
                0,
            )
            try {
                if (!EGL14.eglMakeCurrent(display, surface, surface, ctx)) return null
                return GLES20.glGetString(GLES20.GL_RENDERER)
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, ctx)
            }
        } finally {
            EGL14.eglTerminate(display)
        }
    }
}
