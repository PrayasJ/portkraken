package com.winlator;

import android.content.Context;
import android.content.Intent;

import androidx.preference.PreferenceManager;

import com.winlator.box64.Box64Preset;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.core.FileUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.RootFSInstaller;

import org.json.JSONException;
import org.json.JSONObject;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** What PortKraken's screens use of the engine. Call from a background thread. */
public abstract class WindowsEngine {
    public static boolean isInstalled(Context context) {
        RootFS rootFS = RootFS.find(context);
        return rootFS.isValid() && rootFS.getVersion() >= RootFSInstaller.LATEST_VERSION;
    }

    /** Puts the downloaded pack's files ("pack/lib", "pack/assets") in place of the ones before. */
    public static boolean unpack(Context context, File tar) throws IOException {
        Engine.init(context);
        File dir = Engine.getDir(), next = new File(dir, "next");
        FileUtils.delete(next);
        String root = next.getCanonicalPath()+"/";
        try (TarArchiveInputStream in = new TarArchiveInputStream(new BufferedInputStream(new FileInputStream(tar)))) {
            TarArchiveEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                File file = new File(next, entry.getName());
                if (entry.isDirectory()) continue;
                if (!entry.isFile() || !file.getCanonicalPath().startsWith(root)) return false;
                file.getParentFile().mkdirs();
                try (FileOutputStream out = new FileOutputStream(file)) {
                    byte[] buffer = new byte[1 << 16];
                    for (int n; (n = in.read(buffer)) != -1; ) out.write(buffer, 0, n);
                }
                // Code that is loaded must not be writable.
                if (entry.getName().endsWith(".so")) file.setReadOnly();
            }
        }
        File pack = new File(dir, "pack");
        FileUtils.delete(pack);
        boolean moved = new File(next, "pack").renameTo(pack);
        FileUtils.delete(next);
        return moved;
    }

    /** Unpacks Wine's system from the pack; PortKraken has already checked the pack and put it in place. */
    public static boolean install(Context context) {
        RootFS rootFS = RootFS.find(context);
        File rootDir = rootFS.getRootDir();
        RootFSInstaller.clearRootDir(rootDir);
        // Parts the engine unpacks on its own once: a fresh system needs them again.
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .remove("current_box64_version").remove("current_graphics_driver").remove("inputcontrols_app_version").commit();
        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, RootFSInstaller.FILENAME, rootDir)) return false;
        rootFS.createRFSVersionFile(RootFSInstaller.LATEST_VERSION);
        RootFSInstaller.resetContainerRFSVersions(context);
        return true;
    }

    /** The one Windows setup all games share, with the game's folder as drive D. */
    private static Container container(Context context, File gameDir) throws JSONException {
        ContainerManager manager = new ContainerManager(context);
        Container container;
        if (manager.getContainers().isEmpty()) {
            JSONObject data = new JSONObject();
            data.put("name", "PortKraken");
            container = manager.createContainer(data);
            if (container == null) return null;
        }
        else container = manager.getContainers().get(0);
        container.setDrives("D:"+gameDir.getPath());
        container.setBox64Preset(isUnity(gameDir) ? Box64Preset.CONSERVATIVE : Box64Preset.INTERMEDIATE);
        container.saveData();
        return container;
    }

    /** Unity's scripts are translated while they run, on several threads: faster settings make such games end at random. */
    private static boolean isUnity(File gameDir) {
        File[] files = gameDir.listFiles();
        if (files == null) return false;
        for (File file : files) {
            if (file.getName().equalsIgnoreCase("UnityPlayer.dll") || new File(file, "UnityPlayer.dll").isFile()) return true;
            if (file.isDirectory() && file.getName().endsWith("_Data")) return true;
        }
        return false;
    }

    /** What starts the game, or null when the setup could not be made. */
    public static Intent launchIntent(Context context, String name, File gameDir, File exe) throws JSONException {
        Container container = container(context, gameDir);
        if (container == null) return null;
        return new Intent(context, XServerDisplayActivity.class)
            .putExtra("container_id", container.id)
            .putExtra("exec_path", exe.getPath())
            .putExtra("game_name", name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
}
