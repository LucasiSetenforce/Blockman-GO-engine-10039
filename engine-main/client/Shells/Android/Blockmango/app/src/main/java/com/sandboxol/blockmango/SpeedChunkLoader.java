package com.sandboxol.blockmango;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Stages bundled map chunks before the native server starts. */
final class SpeedChunkLoader {
    private static final String TAG = "SpeedChunkLoader";
    private static final int BUFFER_SIZE = 256 * 1024;
    private static final String[] BEDWAR_REGIONS = {
            "r.0.0.mca", "r.0.1.mca", "r.1.0.mca", "r.1.1.mca",
            "r.2.0.mca", "r.2.1.mca", "r.3.0.mca", "r.4.0.mca", "r.5.0.mca"
    };

    private SpeedChunkLoader() { }

    static void stageArchive(Context context, String assetPath, File destination,
                             boolean requireBedWarRegions) throws IOException {
        if (!destination.isDirectory() && !destination.mkdirs()) {
            throw new IOException("Could not create map directory: " + destination);
        }
        String root = destination.getCanonicalPath() + File.separator;
        Set<String> stagedRegions = new HashSet<String>();
        byte[] buffer = new byte[BUFFER_SIZE];
        InputStream source = context.getAssets().open(assetPath);
        ZipInputStream zip = new ZipInputStream(source);
        try {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                File output = new File(destination, entry.getName());
                String outputPath = output.getCanonicalPath();
                if (!outputPath.startsWith(root)) {
                    throw new IOException("Unsafe map entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    if (!output.isDirectory() && !output.mkdirs()) {
                        throw new IOException("Could not create map directory: " + output);
                    }
                } else {
                    File parent = output.getParentFile();
                    if (!parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("Could not create map directory: " + parent);
                    }
                    FileOutputStream stream = new FileOutputStream(output);
                    try {
                        int count;
                        while ((count = zip.read(buffer)) != -1) {
                            stream.write(buffer, 0, count);
                        }
                    } finally {
                        stream.close();
                    }
                    if (entry.getName().matches("r\\.\\d+\\.\\d+\\.mca")) {
                        if (output.length() <= 8192) {
                            throw new IOException("Map region is empty or truncated: " + entry.getName());
                        }
                        stagedRegions.add(entry.getName());
                    }
                }
                zip.closeEntry();
            }
        } finally {
            zip.close();
        }

        if (requireBedWarRegions) {
            for (String region : BEDWAR_REGIONS) {
                if (!stagedRegions.contains(region)) {
                    throw new IOException("BedWars map archive is missing region " + region);
                }
            }
        }
        Log.i(TAG, "Staged map archive " + assetPath + "; regions=" + stagedRegions.size());
    }
}
