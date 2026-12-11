package org.aevora.pocket.tools;

/** Per-call context: the opaque grant issued by the Guardian and the Guardian's redeemer. */
public final class ToolContext {
    public final Object grant;
    public final GrantRedeemer redeemer;

    public ToolContext(Object grant, GrantRedeemer redeemer) {
        if (grant == null || redeemer == null) throw new IllegalArgumentException("A grant and a redeemer are required");
        this.grant = grant;
        this.redeemer = redeemer;
    }
}
