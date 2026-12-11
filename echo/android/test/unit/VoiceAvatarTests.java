package org.aevora.pocket;

/** PC tests for the voice status to avatar state rule in {@link VoiceAvatar}. */
public final class VoiceAvatarTests {
    private static int passed;

    public static void main(String[] args) {
        activeMicrophoneFollowsStatus();
        mutedMicrophoneShowsMutedWhenNothingElseIsHappening();
        speechAndPreparationOutrankMute();
        System.out.println(passed + " voice avatar checks passed");
    }

    private static void activeMicrophoneFollowsStatus() {
        equal(VoiceAvatar.State.IDLE, VoiceAvatar.state(null, false), "getting ready is idle");
        equal(VoiceAvatar.State.LISTENING, VoiceAvatar.state("Listening", false), "listening");
        equal(VoiceAvatar.State.SPEAKING, VoiceAvatar.state("Speaking", false), "speaking");
        equal(VoiceAvatar.State.PREPARING, VoiceAvatar.state("Thinking", false), "thinking prepares a reply");
        equal(VoiceAvatar.State.PREPARING, VoiceAvatar.state("Writing reply", false), "writing prepares a reply");
    }

    private static void mutedMicrophoneShowsMutedWhenNothingElseIsHappening() {
        equal(VoiceAvatar.State.MUTED, VoiceAvatar.state(null, true), "muted while waiting");
        equal(VoiceAvatar.State.MUTED, VoiceAvatar.state("Listening", true), "muted never shows listening");
    }

    private static void speechAndPreparationOutrankMute() {
        equal(VoiceAvatar.State.SPEAKING, VoiceAvatar.state("Speaking", true), "muted mic still shows speech");
        equal(VoiceAvatar.State.PREPARING, VoiceAvatar.state("Thinking", true), "muted mic still shows preparation");
    }

    private static void equal(Object expected, Object actual, String name) {
        if (!expected.equals(actual)) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
        passed++;
    }
}
