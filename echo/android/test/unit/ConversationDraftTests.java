package org.aevora.pocket;

final class ConversationDraftTests {
    public static void main(String[] args) {
        ConversationDrafts drafts = new ConversationDrafts();
        drafts.remember("first", "  Preserve this\nmessage. ");
        drafts.remember("second", "Different chat");
        if (!"second".equals(drafts.newestFirst().get(0).getKey()))
            throw new AssertionError("The latest draft was not listed first");
        if (!"  Preserve this\nmessage. ".equals(drafts.take("first")) || !drafts.take("first").isEmpty())
            throw new AssertionError("A draft changed or remained saved after reopening its chat");
        drafts.remember("second", "  ");
        if (!drafts.newestFirst().isEmpty()) throw new AssertionError("An empty edit did not clear the draft");
        for (int i = 0; i <= 20; i++) drafts.remember("chat-" + i, "text");
        if (drafts.newestFirst().size() != 20 || !drafts.take("chat-0").isEmpty()
                || !"text".equals(drafts.take("chat-20")))
            throw new AssertionError("The cache did not retain the most recent drafts");
        System.out.println("Conversation draft isolation, recovery, removal and retention passed");
    }
}
