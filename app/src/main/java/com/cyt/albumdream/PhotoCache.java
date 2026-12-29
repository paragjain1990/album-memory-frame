package com.cyt.albumdream;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * A handful of pictures on the TV, not whole albums: the next few to play, fetched ahead, and the last few shown,
 * kept so an offline TV still has something to play. At most KEEP files; the least recently used go first.
 */
final class PhotoCache {
    static final int KEEP = 10;
    static final int AHEAD = 5;

    private final File dir;
    private final int w, h;

    PhotoCache(File dir, int w, int h) {
        this.dir = dir;
        this.w = w;
        this.h = h;
        dir.mkdirs();
    }

    File fileFor(String base) {
        return new File(dir, Config.key(base) + "_" + w + ".jpg");
    }

    boolean has(String base) {
        File f = fileFor(base);
        return f.isFile() && f.length() > 0;
    }

    /** The picture's file, downloaded first when it is not cached. */
    File get(String base) throws Exception {
        File f = fileFor(base);
        if (!has(base)) Net.picture(AlbumParser.sized(base, w, h), f, 25L * 1024 * 1024);
        return f;
    }

    /** Marks a picture as just used, so it is the last to be dropped. */
    void touch(File f) {
        f.setLastModified(System.currentTimeMillis());
    }

    /** Deletes the least recently used files beyond KEEP, never the protected names (the ones about to play). */
    synchronized void trim(Set<String> protectedNames) {
        File[] fs = dir.listFiles((d, n) -> n.endsWith(".jpg"));
        if (fs == null) return;
        Arrays.sort(fs, Comparator.comparingLong(File::lastModified).reversed());
        int kept = 0;
        for (File f : fs) {
            if (protectedNames.contains(f.getName()) || kept < KEEP) { kept++; continue; }
            f.delete();
        }
        File[] parts = dir.listFiles((d, n) -> n.endsWith(".part"));
        if (parts != null) for (File p : parts) if (System.currentTimeMillis() - p.lastModified() > 600000) p.delete();
    }

    /** Whatever is on disk: the offline playlist. */
    List<File> cached() {
        List<File> out = new ArrayList<>();
        File[] fs = dir.listFiles((d, n) -> n.endsWith(".jpg"));
        if (fs != null) for (File f : fs) if (f.length() > 0) out.add(f);
        return out;
    }

    File dir() { return dir; }
}
