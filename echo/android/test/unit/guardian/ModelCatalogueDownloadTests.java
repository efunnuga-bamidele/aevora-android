package org.aevora.pocket;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;

import org.aevora.pocket.guardian.ModelDownloadTool;

public final class ModelCatalogueDownloadTests {
    public static void explicitReasoningUsesAnEnabledModel() {
        EnumSet<ChatModel> models = EnumSet.of(ChatModel.LLAMA, ChatModel.QWEN_4B, ChatModel.DEEPSEEK);
        if (ChatModel.route(ChatModel.LLAMA, models, false, false, "Think harder: explain the trade-offs") != ChatModel.QWEN_4B
                || ChatModel.route(ChatModel.LLAMA, models, false, true, "Reason through this question") != ChatModel.QWEN_4B
                || ChatModel.route(ChatModel.LLAMA, models, false, false, "Think harder today.") != ChatModel.QWEN_4B
                || ChatModel.route(ChatModel.LLAMA, models, false, false, "Think harder") != ChatModel.LLAMA
                || ChatModel.route(ChatModel.LLAMA, models, false, false, "Think harderbait") != ChatModel.LLAMA)
            throw new AssertionError("Explicit reasoning did not keep its command boundary or select the enabled reasoning model");
        models.remove(ChatModel.QWEN_4B);
        models.remove(ChatModel.DEEPSEEK);
        if (ChatModel.route(ChatModel.LLAMA, models, false, false, "Think harder: explain") != ChatModel.LLAMA)
            throw new AssertionError("Explicit reasoning did not retain the default when no reasoning model was enabled");
    }

    public static void explicitReasoningReceivesABoundedLongerReply() {
        if (ChatModel.QWEN_4B.textOutputLimit("Think harder:compare both options") != 320
                || ChatModel.LLAMA.textOutputLimit("Reason through the options") != 320
                || ChatModel.QWEN_4B.textOutputLimit("Think harder :") != 96
                || ChatModel.QWEN_4B.textOutputLimit("Ordinary chat") != 96
                || ChatModel.LFM25.textOutputLimit("Ordinary chat") != 320)
            throw new AssertionError("The local reasoning turn did not get the expected output limit");
    }
    public static void acceptsTheWholePinnedCatalogue() {
        for (DownloadAsset asset : DownloadAsset.ALL) {
            try {
                new ModelDownloadTool(asset.label, asset.url, asset.file, asset.bytes, asset.sha256, () -> true,
                    (url, filename) -> { throw new AssertionError("Review preparation started a download"); });
            } catch (IllegalArgumentException error) {
                throw new AssertionError("Catalogue download was rejected for " + asset.label, error);
            }
        }
    }
    public static void recognisesOllamaBlobNames() {
        DownloadAsset asset = DownloadAsset.model(ChatModel.QWEN_4B);
        String blob = "sha256-" + asset.sha256;
        if (!DownloadAsset.fitsFolderEntry(blob, asset.bytes, asset.bytes, asset.sha256)
            || !DownloadAsset.fitsFolderEntry(blob, -1, asset.bytes, asset.sha256)
            || !DownloadAsset.fitsFolderEntry("renamed.GGUF", asset.bytes, asset.bytes, asset.sha256))
            throw new AssertionError("Known model file was omitted from folder candidates");
        if (DownloadAsset.fitsFolderEntry(blob, asset.bytes - 1, asset.bytes, asset.sha256)
            || DownloadAsset.fitsFolderEntry("sha256-" + ChatModel.LLAMA.sha256, asset.bytes, asset.bytes, asset.sha256)
            || DownloadAsset.fitsFolderEntry("random.bin", asset.bytes, asset.bytes, asset.sha256))
            throw new AssertionError("An unrecognised model file passed metadata selection");
    }

    public static void routesMediaOnlyToCapableEnabledModels() throws IOException {
        Path folder = Files.createTempDirectory("echo-media-routing-");
        Path qwen = folder.resolve(MediaProjector.QWEN.file);
        Path gemma = folder.resolve(MediaProjector.GEMMA_E2B.file);
        try {
            try (RandomAccessFile component = new RandomAccessFile(qwen.toFile(), "rw")) {
                component.setLength(MediaProjector.QWEN.bytes);
            }
            EnumSet<ChatModel> enabled = EnumSet.of(ChatModel.QWEN_4B, ChatModel.GEMMA4_E2B);
            if (MediaProjector.choose(enabled, ChatModel.QWEN_4B, folder.toFile(), false) != MediaProjector.QWEN
                    || MediaProjector.choose(enabled, ChatModel.QWEN_4B, folder.toFile(), true) != null)
                throw new AssertionError("Qwen photos were unavailable or its projector was offered for audio");
            try (RandomAccessFile component = new RandomAccessFile(gemma.toFile(), "rw")) {
                component.setLength(MediaProjector.GEMMA_E2B.bytes);
            }
            if (MediaProjector.choose(enabled, ChatModel.QWEN_4B, folder.toFile(), true) != MediaProjector.GEMMA_E2B)
                throw new AssertionError("Audio did not route to the enabled Gemma component");
            enabled.remove(ChatModel.GEMMA4_E2B);
            if (MediaProjector.choose(enabled, ChatModel.QWEN_4B, folder.toFile(), true) != null)
                throw new AssertionError("Audio was routed to a deactivated model");
        } finally {
            Files.deleteIfExists(qwen);
            Files.deleteIfExists(gemma);
            Files.delete(folder);
        }
    }
}
