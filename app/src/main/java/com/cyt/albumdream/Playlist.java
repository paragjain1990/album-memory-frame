package com.cyt.albumdream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Which pictures play, and in what order. Pure logic, so it is unit-tested. */
final class Playlist {
    static final class Item {
        final String albumId, base, key;
        Item(String albumId, String base) {
            this.albumId = albumId;
            this.base = base;
            this.key = Config.key(base);
        }
    }

    private Playlist() {}

    /** Enabled albums in saved order, each album's pictures in album order, skipping pictures switched off. */
    static List<Item> build(Config cfg, Map<String, List<String>> itemsByAlbum) {
        List<Item> out = new ArrayList<>();
        for (Config.Album a : cfg.albums) {
            if (!a.enabled) continue;
            List<String> bases = itemsByAlbum.get(a.id);
            if (bases == null) continue;
            for (String b : bases) {
                Item it = new Item(a.id, b);
                if (!a.excluded.contains(it.key)) out.add(it);
            }
        }
        return out;
    }

    /** Album order, or a random order that never starts with the picture the last round ended on. */
    static List<Item> order(List<Item> in, boolean shuffle, Random rnd, Item lastShown) {
        List<Item> out = new ArrayList<>(in);
        if (!shuffle) return out;
        Collections.shuffle(out, rnd);
        if (lastShown != null && out.size() > 1 && out.get(0).key.equals(lastShown.key)) Collections.swap(out, 0, out.size() - 1);
        return out;
    }
}
