package org.aevora.pocket;

/** Android-free rule for what the floating avatar shows during a voice conversation. */
final class VoiceAvatar {
    enum State { IDLE, LISTENING, PREPARING, SPEAKING, MUTED }

    private VoiceAvatar() {}

    /**
     * The avatar state for a voice panel status line and the microphone switch. Speech that is already
     * playing and a reply being prepared outrank a muted microphone; otherwise a muted microphone wins.
     */
    static State state(String status, boolean muted) {
        if ("Speaking".equals(status)) return State.SPEAKING;
        if (status != null && !"Listening".equals(status)) return State.PREPARING;
        if (muted) return State.MUTED;
        return "Listening".equals(status) ? State.LISTENING : State.IDLE;
    }
}
