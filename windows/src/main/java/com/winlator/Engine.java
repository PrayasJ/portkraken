package com.winlator;

import android.annotation.SuppressLint;
import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Where the engine's files are. PortKraken's app only carries the engine's code: its libraries, Wine,
 * Box64 and the drivers are a pack ("lib/" and "assets/") downloaded with the first PC game.
 */
public abstract class Engine {
    /** Set by the app: its own starting screen. */
    public static StartScreen startScreen;

    public static final boolean DEBUG = false;
    public static final byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 9;
    public static final int OPEN_FILE_REQUEST_CODE = 2;
    public static final int EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    /** The rootfs was built to live here: proot shows it at this path to everything that runs in it. */
    public static final String GUEST_ROOT = "/data/data/com.winlator/files/rootfs";
    private static File dir;

    public static void init(Context context) {
        dir = new File(context.getApplicationContext().getFilesDir(), "windows");
    }

    public static File getDir() {
        if (dir == null) throw new IllegalStateException("Engine.init");
        return dir;
    }

    public static File getLibDir() {
        return new File(getDir(), "pack/lib");
    }

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    public static void load(String name) {
        System.load(new File(getLibDir(), "lib"+name+".so").getPath());
    }

    private static File asset(String name) {
        return new File(getDir(), "pack/assets/"+name);
    }

    public static InputStream open(String name) throws IOException {
        File file = asset(name);
        if (!file.isFile()) throw new FileNotFoundException(name);
        return new FileInputStream(file);
    }

    public static String[] list(String name) throws IOException {
        String[] names = asset(name).list();
        return names != null ? names : new String[0];
    }

    /** Android only starts programs that came with the app, so proot starts them; it also shows the rootfs at its path. */
    public static String guestCommand(Context context, com.winlator.core.EnvVars envVars, String command) {
        String libs = context.getApplicationInfo().nativeLibraryDir;
        File tmp = new File(getDir(), "tmp");
        tmp.mkdirs();
        envVars.put("PROOT_TMP_DIR", tmp.getPath());
        envVars.put("PROOT_LOADER", libs+"/libproot-loader.so");
        File rootDir = new File(getDir(), "rootfs");
        return libs+"/libproot.so --kill-on-exit -b "+rootDir+":"+GUEST_ROOT+" -w "+GUEST_ROOT+" "+command;
    }
}
