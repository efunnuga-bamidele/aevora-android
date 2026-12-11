package org.aevora.pocket;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Catalogue identity shared by model and media-component transfers. */
final class DownloadAsset {
    static final List<DownloadAsset> ALL;
    static {
        List<DownloadAsset> assets = new ArrayList<>();
        for (ChatModel model : ChatModel.values()) assets.add(model(model));
        for (MediaProjector component : MediaProjector.values()) assets.add(projector(component));
        ALL = Collections.unmodifiableList(assets);
    }

    final String key, label, source, size, file, sha256, url;
    final long bytes;

    private DownloadAsset(String key, String label, String source, String size, String file, long bytes, String sha256, String url) {
        this.key = "download." + key;
        this.label = label;
        this.source = source;
        this.size = size;
        this.file = file;
        this.bytes = bytes;
        this.sha256 = sha256;
        this.url = url;
    }

    static DownloadAsset model(ChatModel model) {
        return new DownloadAsset(model.name(), model.label, model.source, model.size(), model.file, model.bytes, model.sha256, model.download);
    }

    static DownloadAsset projector(MediaProjector component) {
        return new DownloadAsset("projector." + component.name(), component.label(), component.source,
            Math.round(component.bytes / 1_000_000.0) + " MB", component.file, component.bytes, component.sha256, component.download);
    }

    static boolean fitsFolderEntry(String name, long length, long expectedBytes, String expectedHash) {
        if (name == null) return false;
        if (name.equalsIgnoreCase("sha256-" + expectedHash)) return length < 0 || length == expectedBytes;
        return length == expectedBytes && name.toLowerCase(java.util.Locale.ROOT).endsWith(".gguf");
    }

    boolean installed(File folder) { return new File(folder, file).length() == bytes; }
    boolean matches(long length, String hash) { return length == bytes && sha256.equals(hash); }
}
