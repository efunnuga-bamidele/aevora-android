package org.aevora.pocket.tools;

import java.util.Map;

/** Implemented by the Guardian. Throws when the grant does not authorise exactly this tool and these arguments. */
public interface GrantRedeemer {
    void redeem(Object grant, String tool, Map<String, Object> args) throws ToolException;
}
