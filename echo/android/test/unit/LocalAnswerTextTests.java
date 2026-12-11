package org.aevora.pocket;

final class LocalAnswerTextTests {
    public static void main(String[] args) {
        for (String block : new String[]{"<think>Hidden</think>", "<|channel>thoughtHidden<channel|>"}) {
            for (int size = 0; size <= block.length(); size++)
                expect("", block.substring(0, size), true);
            String footer = "[end of text]";
            for (int size = 0; size <= footer.length(); size++)
                expect("The answer.", block + " The answer.\n" + footer.substring(0, size), true);
            expect("The answer.", block + " The answer.\n" + footer, false);
        }
        expect("<table> is HTML", "<table> is HTML", true);
        expect("Use [x] here", "Use [x] here", true);
        expect("A literal [", "A literal [", false);
        System.out.println("Local answer tags stay hidden across every split point");
    }

    private static void expect(String expected, String raw, boolean streaming) {
        String visible = LocalAnswerText.visible(raw, streaming);
        if (!expected.equals(visible)) throw new AssertionError("Expected " + expected + ", got " + visible);
    }
}
