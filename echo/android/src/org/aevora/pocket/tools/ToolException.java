package org.aevora.pocket.tools;

/** A refusal or failure carrying a contract error code (for example GRANT_INVALID or INVALID_INPUT). */
public class ToolException extends Exception {
    public static final String INVALID_INPUT = "INVALID_INPUT";
    public static final String APP_NOT_INSTALLED = "APP_NOT_INSTALLED";
    public static final String PERMISSION_MISSING = "PERMISSION_MISSING";
    public static final String GRANT_INVALID = "GRANT_INVALID";

    public final String code;

    public ToolException(String code, String message) {
        super(message);
        this.code = code;
    }
}
