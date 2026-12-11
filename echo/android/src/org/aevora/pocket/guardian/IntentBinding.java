package org.aevora.pocket.guardian;

import org.erdtman.jcs.JsonCanonicalizer;
import org.aevora.pocket.tools.Json;
import org.aevora.pocket.tools.ToolArguments;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Hashes the exact tool arguments, app and target identities shown for approval. */
final class IntentBinding {
    static byte[] digest(String tool, Map<String, Object> args, String app, Set<Target> targets)
            throws IOException, GeneralSecurityException {
        if (tool == null || tool.isEmpty() || args == null || targets == null) {
            throw new IllegalArgumentException("Incomplete grant scope");
        }
        List<Target> ordered = new ArrayList<>(targets);
        ordered.sort(java.util.Comparator.comparing((Target target) -> target.kind.name())
            .thenComparing(target -> target.id));
        List<Object> identities = new ArrayList<>();
        for (Target target : ordered) identities.add(Arrays.asList(target.kind.name(), target.id));
        Map<String, Object> binding = new LinkedHashMap<>();
        binding.put("tool", tool);
        binding.put("args", args);
        binding.put("app", app);
        binding.put("targets", identities);
        String json = Json.write(ToolArguments.snapshot(binding));
        return MessageDigest.getInstance("SHA-256").digest(new JsonCanonicalizer(json).getEncodedUTF8());
    }

}
