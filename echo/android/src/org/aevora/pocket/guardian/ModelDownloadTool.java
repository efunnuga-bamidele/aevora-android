package org.aevora.pocket.guardian;

import java.util.ArrayList;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.aevora.pocket.tools.Category;
import org.aevora.pocket.tools.HandOff;
import org.aevora.pocket.tools.NetworkUse;
import org.aevora.pocket.tools.Schema;
import org.aevora.pocket.tools.SideEffect;
import org.aevora.pocket.tools.Tool;
import org.aevora.pocket.tools.ToolException;
import org.aevora.pocket.tools.ToolResult;
import org.aevora.pocket.tools.ToolSpec;

/** Queues one exact, verified catalogue request through the Android download service. */
public final class ModelDownloadTool extends Tool {
    public interface Queue { void enqueue(String url, String stagingFile) throws ToolException; }

    final String label, destination;
    final Map<String, Object> arguments;
    private final NetGate.DownloadPacket packet;
    private final BooleanSupplier allowed;
    private final Queue queue;

    public ModelDownloadTool(String label, String url, String file, long bytes, String sha256,
                             BooleanSupplier allowed, Queue queue) {
        this(label, NetGate.prepareDownload(url, file, bytes, sha256), allowed, queue);
    }

    private ModelDownloadTool(String label, NetGate.DownloadPacket packet, BooleanSupplier allowed, Queue queue) {
        super(new ToolSpec("model.download", "Download a catalogue model or component",
            Schema.object(new ArrayList<>(packet.scope.keySet()), "method", Schema.oneOf("GET"),
                "url", Schema.string(1, 512), "stagingFile", Schema.string(1, 160), "asset", Schema.string(1, 108),
                "bytes", Schema.integer(1, Long.MAX_VALUE), "sha256", Schema.pattern("[a-f0-9]{64}", 64),
                "network", Schema.oneOf("wifi"), "roaming", Schema.bool(), "label", Schema.oneOf("PUBLIC")),
            SideEffect.REVERSIBLE, Category.WEB, HandOff.TO_APP, NetworkUse.SENDS_DATA, true,
            args -> "Download " + label + " from " + packet.host + ".", null));
        this.label = label;
        this.packet = packet;
        this.destination = packet.host;
        this.arguments = packet.scope;
        this.allowed = allowed;
        this.queue = queue;
    }

    @Override protected ToolResult perform(Map<String, Object> args) {
        try {
            packet.enqueue(args, allowed, queue);
            return ToolResult.success("Download queued.", args);
        } catch (ToolException error) { return ToolResult.failure(error.code, error.getMessage()); }
    }
}
