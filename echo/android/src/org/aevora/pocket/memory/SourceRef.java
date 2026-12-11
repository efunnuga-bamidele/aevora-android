package org.aevora.pocket.memory;

/** Where a memory came from (CONTRACTS.md section 2.3): enough to open the source at the spot. */
public final class SourceRef {
    public final String sourceId;
    public final SourceKind kind;
    public final String title;
    public final String locator;
    public final String excerpt;

    public SourceRef(String sourceId, SourceKind kind, String title, String locator, String excerpt) {
        this.sourceId = Values.required(sourceId, "Source id");
        if (kind == null) throw new IllegalArgumentException("Source kind is required");
        this.kind = kind;
        this.title = title == null ? "" : title;
        this.locator = locator == null ? "" : locator;
        this.excerpt = excerpt == null ? "" : excerpt;
    }
}
