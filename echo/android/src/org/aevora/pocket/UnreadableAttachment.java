package org.aevora.pocket;

/** Android-free wording for an attachment the active model cannot read. */
final class UnreadableAttachment {
    private UnreadableAttachment() {}

    static String capability(boolean audio) {
        return audio ? "audio input" : "image input";
    }

    /**
     * Names the missing capability first, then the fix: an installed model that can read it, a missing
     * media component, or a model still to install.
     */
    static String message(boolean audio, String readyModel, String modelMissingComponent) {
        String kind = audio ? "audio" : "image";
        String opening = "The active model cannot read this " + kind + ". It needs a model with "
            + capability(audio) + ".";
        if (readyModel != null)
            return opening + " " + readyModel + " on this phone can read it. Your message and attachment are kept.";
        if (modelMissingComponent != null)
            return opening + " Add the " + kind + " component for " + modelMissingComponent + " in Model settings.";
        return opening + " Install a model with " + capability(audio) + " in Model settings.";
    }
}
