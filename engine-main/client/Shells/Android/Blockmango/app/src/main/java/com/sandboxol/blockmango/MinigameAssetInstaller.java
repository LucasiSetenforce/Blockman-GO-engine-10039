package com.sandboxol.blockmango;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Installs the selected bundled minigame package into the native server's game directory. */
public final class MinigameAssetInstaller {
    private static final String TAG = "MinigameAssetInstaller";
    private static final String CATALOG = "minigames/catalog.json";
    private static final String INSTALLER_VERSION = "2";
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final Pattern GAME_ID = Pattern.compile("g[0-9]{3,5}");
    private static final Pattern ANVIL_REGION =
            Pattern.compile("r\\.-?[0-9]+\\.-?[0-9]+\\.mca", Pattern.CASE_INSENSITIVE);

    private MinigameAssetInstaller() { }

    public static Result install(Context context, String resourceRootPath, String gameId) throws IOException {
        if (context == null) throw new IOException("Android context is unavailable.");
        if (gameId == null || !GAME_ID.matcher(gameId).matches()) {
            throw new IOException("Invalid minigame ID: " + gameId);
        }

        final String packageName = findPackageName(context.getAssets(), gameId);
        final String variant = packageName.substring(0, packageName.length() - 4).replace(' ', '_');
        final String assetPath = "minigames/" + gameId + "/" + variant;

        final File resourceRoot = new File(resourceRootPath).getCanonicalFile();
        final File gameDirectory = new File(resourceRoot, gameId).getCanonicalFile();
        ensureDirectory(resourceRoot);
        ensureChildOf(resourceRoot, gameDirectory);
        ensureDirectory(gameDirectory);

        final File packageRoot = new File(new File(gameDirectory, "package"), variant).getCanonicalFile();
        ensureChildOf(gameDirectory, packageRoot);
        final File installMarker = new File(gameDirectory, ".bmg-package-installed");
        final String markerValue = INSTALLER_VERSION + "\n" + variant + "\n";
        final String existingMarker = readText(installMarker);
        boolean copied = false;
        int packagedFiles;
        long packagedBytes;

        if (!markerValue.equals(existingMarker) || !packageRoot.isDirectory()) {
            deleteTree(packageRoot);
            ensureDirectory(packageRoot);
            String[] children = context.getAssets().list(assetPath);
            Stats stats;
            if (children != null && children.length > 0) {
                // Development builds may keep the expanded asset tree.
                stats = copyAssetTree(context.getAssets(), assetPath, packageRoot, packageRoot);
            } else {
                // Release builds bundle thousands of game files into one ZIP to
                // avoid exhausting the legacy Gradle asset merger's heap.
                stats = copyPackedAssetTree(context.getAssets(), assetPath, packageRoot);
            }
            packagedFiles = stats.files;
            packagedBytes = stats.bytes;
            if (packagedFiles == 0) {
                throw new IOException("The selected game package is empty: " + packageName);
            }
            writeText(installMarker, markerValue);
            copied = true;
        } else {
            Stats stats = countFiles(packageRoot);
            packagedFiles = stats.files;
            packagedBytes = stats.bytes;
        }

        int regionFiles = stageAnvilRegions(packageRoot, gameDirectory);
        File scriptMain = findScriptMain(packageRoot);
        if (scriptMain == null) {
            scriptMain = findTaggedScriptMain(new File(resourceRoot, "Script"), gameId);
        }

        String scriptRelative = "";
        File scriptMarker = new File(gameDirectory, ".bmg-server-script-dir");
        if (scriptMain != null) {
            scriptRelative = relativePath(resourceRoot, scriptMain.getParentFile());
            if (scriptRelative.length() > 0) writeText(scriptMarker, scriptRelative + "\n");
        } else {
            deleteTree(scriptMarker);
        }

        Log.i(TAG, "Installed " + gameId + " from " + packageName + "; files=" + packagedFiles
                + ", bytes=" + packagedBytes + ", Anvil regions=" + regionFiles
                + ", ScriptMain=" + (scriptRelative.length() > 0 ? scriptRelative : "not found"));
        return new Result(gameId, packageName, packagedFiles, packagedBytes, regionFiles, scriptRelative, copied);
    }

    private static String findPackageName(AssetManager assets, String gameId) throws IOException {
        InputStream input = null;
        try {
            input = assets.open(CATALOG);
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            JSONObject root = new JSONObject(new String(output.toByteArray(), "UTF-8"));
            JSONArray families = root.optJSONArray("families");
            if (families != null) {
                for (int i = 0; i < families.length(); i++) {
                    JSONObject family = families.optJSONObject(i);
                    if (family == null) continue;
                    JSONArray modes = family.optJSONArray("modes");
                    if (modes == null) continue;
                    for (int j = 0; j < modes.length(); j++) {
                        JSONObject mode = modes.optJSONObject(j);
                        if (mode == null || !gameId.equals(mode.optString("id"))) continue;
                        String packageName = mode.optString("package", "");
                        if (packageName.matches("[A-Za-z0-9 ._()-]{1,160}\\.zip")) return packageName;
                    }
                }
            }
        } catch (org.json.JSONException error) {
            throw new IOException("The bundled minigame catalog is invalid.", error);
        } finally {
            if (input != null) try { input.close(); } catch (IOException ignored) { }
        }
        throw new IOException("No package is registered for " + gameId + " in " + CATALOG + ".");
    }

    /**
     * Copies one game package out of minigames-pack.zip. Only entries below the
     * requested asset path are extracted, and canonical-path checks prevent ZIP
     * entries from escaping the destination directory.
     */
    private static Stats copyPackedAssetTree(AssetManager assets, String assetPath, File destination)
            throws IOException {
        final String prefix = assetPath.endsWith("/") ? assetPath : assetPath + "/";
        InputStream raw = null;
        ZipInputStream zip = null;
        Stats result = new Stats();
        try {
            raw = assets.open("minigames-pack.zip");
            zip = new ZipInputStream(new BufferedInputStream(raw, BUFFER_SIZE));
            ZipEntry entry;
            byte[] buffer = new byte[BUFFER_SIZE];
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || name == null || !name.startsWith(prefix)) {
                    zip.closeEntry();
                    continue;
                }
                String relative = name.substring(prefix.length());
                if (relative.length() == 0 || relative.startsWith("/") || relative.indexOf('\\\\') >= 0) {
                    throw new IOException("Unsafe minigame ZIP entry: " + name);
                }
                String[] parts = relative.split("/");
                for (String part : parts) {
                    if (part.length() == 0 || ".".equals(part) || "..".equals(part)) {
                        throw new IOException("Unsafe minigame ZIP entry: " + name);
                    }
                }
                File target = new File(destination, relative).getCanonicalFile();
                ensureChildOf(destination, target);
                ensureDirectory(target.getParentFile());
                OutputStream output = null;
                long bytes = 0L;
                try {
                    output = new BufferedOutputStream(new FileOutputStream(target, false), BUFFER_SIZE);
                    int read;
                    while ((read = zip.read(buffer)) != -1) {
                        output.write(buffer, 0, read);
                        bytes += read;
                    }
                    output.flush();
                } finally {
                    closeQuietly(output);
                }
                result.files++;
                result.bytes += bytes;
                zip.closeEntry();
            }
        } catch (java.io.FileNotFoundException error) {
            throw new IOException("The APK does not contain minigames-pack.zip. Rebuild with minigame archive import enabled.", error);
        } finally {
            closeQuietly(zip);
            if (zip == null) closeQuietly(raw);
        }
        if (result.files == 0) {
            throw new IOException("The APK does not contain package files below " + assetPath
                    + " in minigames-pack.zip. Rebuild with the matching minigame archive imported.");
        }
        return result;
    }

    private static Stats copyAssetTree(AssetManager assets, String assetPath, File destination, File root)
            throws IOException {
        ensureChildOf(root, destination);
        String[] children = assets.list(assetPath);
        if (children != null && children.length > 0) {
            ensureDirectory(destination);
            Stats result = new Stats();
            for (String child : children) {
                if (child == null || child.length() == 0 || child.contains("/") || child.contains("\\")
                        || ".".equals(child) || "..".equals(child)) {
                    throw new IOException("Unsafe APK asset path component: " + child);
                }
                Stats nested = copyAssetTree(assets, assetPath + "/" + child,
                        new File(destination, child), root);
                result.files += nested.files;
                result.bytes += nested.bytes;
            }
            return result;
        }

        InputStream input = null;
        OutputStream output = null;
        long bytes = 0L;
        try {
            input = new BufferedInputStream(assets.open(assetPath), BUFFER_SIZE);
            ensureDirectory(destination.getParentFile());
            output = new BufferedOutputStream(new FileOutputStream(destination, false), BUFFER_SIZE);
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
                bytes += read;
            }
            output.flush();
        } finally {
            closeQuietly(input);
            closeQuietly(output);
        }
        return new Stats(1, bytes);
    }

    private static int stageAnvilRegions(File source, File gameRoot) throws IOException {
        File[] children = source.listFiles();
        if (children == null) throw new IOException("Could not inspect staged package: " + source);
        int count = 0;
        for (File child : children) {
            if (child.isDirectory()) {
                count += stageAnvilRegions(child, gameRoot);
            } else if (ANVIL_REGION.matcher(child.getName()).matches()) {
                File target = new File(gameRoot, child.getName());
                if (!target.exists()) {
                    copyFile(child, target);
                    count++;
                }
            }
        }
        return count;
    }

    private static File findScriptMain(File root) {
        File[] children = root.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (child.isFile() && "ScriptMain.lua".equalsIgnoreCase(child.getName())) return child;
            if (child.isDirectory()) {
                File match = findScriptMain(child);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static File findTaggedScriptMain(File root, String gameId) {
        if (!root.isDirectory()) return null;
        File[] children = root.listFiles();
        if (children == null) return null;
        for (File child : children) {
            if (child.isDirectory()) {
                File match = findTaggedScriptMain(child, gameId);
                if (match != null) return match;
            } else if ("ScriptMain.lua".equalsIgnoreCase(child.getName())) {
                try {
                    String path = child.getCanonicalPath().toLowerCase(Locale.US);
                    if (path.contains(gameId.toLowerCase(Locale.US))) return child;
                } catch (IOException ignored) { }
            }
        }
        return null;
    }

    private static String relativePath(File root, File child) throws IOException {
        String rootPath = root.getCanonicalPath();
        String childPath = child.getCanonicalPath();
        String prefix = rootPath + File.separator;
        if (!childPath.startsWith(prefix)) {
            throw new IOException("Script path is outside the resource directory.");
        }
        return childPath.substring(prefix.length()).replace(File.separatorChar, '/');
    }

    private static Stats countFiles(File root) throws IOException {
        File[] children = root.listFiles();
        if (children == null) throw new IOException("Could not count installed files: " + root);
        Stats result = new Stats();
        for (File child : children) {
            if (child.isDirectory()) {
                Stats nested = countFiles(child);
                result.files += nested.files;
                result.bytes += nested.bytes;
            } else {
                result.files++;
                result.bytes += child.length();
            }
        }
        return result;
    }

    private static void copyFile(File source, File destination) throws IOException {
        ensureDirectory(destination.getParentFile());
        InputStream input = null;
        OutputStream output = null;
        try {
            input = new BufferedInputStream(new FileInputStream(source), BUFFER_SIZE);
            output = new BufferedOutputStream(new FileOutputStream(destination, false), BUFFER_SIZE);
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            output.flush();
        } finally {
            closeQuietly(input);
            closeQuietly(output);
        }
    }

    private static void writeText(File target, String value) throws IOException {
        ensureDirectory(target.getParentFile());
        OutputStream output = null;
        try {
            output = new FileOutputStream(target, false);
            output.write(value.getBytes("UTF-8"));
            output.flush();
        } finally {
            closeQuietly(output);
        }
    }

    private static String readText(File file) throws IOException {
        if (!file.isFile()) return "";
        InputStream input = null;
        try {
            input = new FileInputStream(file);
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return new String(output.toByteArray(), "UTF-8");
        } finally {
            closeQuietly(input);
        }
    }

    private static void ensureDirectory(File directory) throws IOException {
        if (directory == null) throw new IOException("A required directory path is null.");
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Could not create directory: " + directory.getAbsolutePath());
        }
        if (!directory.isDirectory()) throw new IOException("Not a directory: " + directory.getAbsolutePath());
    }

    private static void ensureChildOf(File root, File child) throws IOException {
        String rootPath = root.getCanonicalPath();
        String childPath = child.getCanonicalPath();
        if (!childPath.equals(rootPath) && !childPath.startsWith(rootPath + File.separator)) {
            throw new IOException("Resolved package path escapes its destination directory.");
        }
    }

    private static void deleteTree(File file) throws IOException {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("Could not list directory for cleanup: " + file);
            for (File child : children) deleteTree(child);
        }
        if (!file.delete() && file.exists()) throw new IOException("Could not remove stale package file: " + file);
    }

    private static void closeQuietly(InputStream stream) {
        if (stream != null) try { stream.close(); } catch (IOException ignored) { }
    }

    private static void closeQuietly(OutputStream stream) {
        if (stream != null) try { stream.close(); } catch (IOException ignored) { }
    }

    private static final class Stats {
        int files;
        long bytes;
        Stats() { }
        Stats(int files, long bytes) { this.files = files; this.bytes = bytes; }
        }

    public static final class Result {
        public final String gameId;
        public final String packageName;
        public final int files;
        public final long bytes;
        public final int anvilRegionFiles;
        public final String scriptDirectory;
        public final boolean packageCopied;

        Result(String gameId, String packageName, int files, long bytes, int anvilRegionFiles,
               String scriptDirectory, boolean packageCopied) {
            this.gameId = gameId;
            this.packageName = packageName;
            this.files = files;
            this.bytes = bytes;
            this.anvilRegionFiles = anvilRegionFiles;
            this.scriptDirectory = scriptDirectory;
            this.packageCopied = packageCopied;
        }

        public String describe() {
            return "Package " + packageName + " installed for " + gameId + ": " + files
                    + " files, " + bytes + " bytes; Anvil regions staged=" + anvilRegionFiles
                    + "; Lua ScriptMain=" + (scriptDirectory.length() > 0 ? scriptDirectory : "not present")
                    + (packageCopied ? " (copied)" : " (already installed)") + ".";
        }
    }
}
