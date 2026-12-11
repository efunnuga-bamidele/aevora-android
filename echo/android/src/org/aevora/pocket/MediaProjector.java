package org.aevora.pocket;

import java.io.File;
import java.util.Set;

enum MediaProjector {
    QWEN(ChatModel.QWEN_4B, "qwen35-vision.gguf", 675_569_120L,
        "e56a899b1540860385465756dd308c84417410b94dbc1c380adffd20a921ca60", "Ollama",
        "https://registry.ollama.ai/v2/library/qwen3.5/blobs/sha256:e56a899b1540860385465756dd308c84417410b94dbc1c380adffd20a921ca60", false),
    GEMMA_E2B(ChatModel.GEMMA4_E2B, "gemma4-e2b-projector.gguf", 557_368_096L,
        "042cc2561806cd3b5cb5efb25cab76911e3100c43cc09d854904f921924b1429", "Hugging Face",
        "https://huggingface.co/ggml-org/gemma-4-E2B-it-GGUF/resolve/2a8538c2e2d4687953a86c422c7c623cfd022880/mmproj-gemma-4-E2B-it-Q8_0.gguf", true),
    GEMMA_E4B(ChatModel.GEMMA4_E4B, "gemma4-e4b-projector.gguf", 559_874_848L,
        "9257f21a0f5358204b4a612cff83fad2e56412f4f607f0049331ce60c0cf9d34", "Hugging Face",
        "https://huggingface.co/ggml-org/gemma-4-E4B-it-GGUF/resolve/8903cb408c7df39cde2ed15fac397e6d7be92951/mmproj-gemma-4-E4B-it-Q8_0.gguf", true);

    final ChatModel model;
    final String file, sha256, source, download;
    final long bytes;
    final boolean audio;

    MediaProjector(ChatModel model, String file, long bytes, String sha256, String source, String download, boolean audio) {
        this.model = model;
        this.file = file;
        this.bytes = bytes;
        this.sha256 = sha256;
        this.source = source;
        this.download = download;
        this.audio = audio;
    }

    boolean installed(File directory) {
        return new File(directory, file).length() == bytes;
    }

    String label() { return model.label + (audio ? " photo and audio component" : " photo component"); }

    static MediaProjector choose(Set<ChatModel> enabled, ChatModel active, File directory, boolean requireAudio) {
        MediaProjector fallback = null;
        for (MediaProjector item : values()) {
            if (requireAudio && !item.audio || !enabled.contains(item.model) || !item.installed(directory)) continue;
            if (item.model == active) return item;
            if (fallback == null) fallback = item;
        }
        return fallback;
    }
}
