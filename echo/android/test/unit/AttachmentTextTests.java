package org.aevora.pocket;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

public final class AttachmentTextTests {
    public static void main(String[] args) throws Exception {
        String contents = "city,value\nLisboa,9\nÉvora,7";
        check(read(contents.getBytes(StandardCharsets.UTF_8)).equals(contents), "UTF-8 text");
        check(read(encoded(contents, StandardCharsets.UTF_8, 0xef, 0xbb, 0xbf)).equals(contents), "UTF-8 marker");
        check(read(encoded(contents, StandardCharsets.UTF_16LE, 0xff, 0xfe)).equals(contents), "UTF-16 LE marker");
        check(read(encoded(contents, StandardCharsets.UTF_16BE, 0xfe, 0xff)).equals(contents), "UTF-16 BE marker");
        rejects(new byte[]{(byte)0xc3}, "malformed UTF-8");
        rejects(new byte[]{(byte)0xff, (byte)0xfe, 42}, "malformed UTF-16");
        rejects(new byte[8193], "oversized attachment");
        System.out.println("7 text attachment checks passed");
    }

    private static byte[] encoded(String text, Charset charset, int... marker) {
        byte[] contents = text.getBytes(charset);
        byte[] output = new byte[marker.length + contents.length];
        for (int index = 0; index < marker.length; index++) output[index] = (byte)marker[index];
        System.arraycopy(contents, 0, output, marker.length, contents.length);
        return output;
    }

    private static String read(byte[] contents) throws IOException {
        return AttachmentText.read(new ByteArrayInputStream(contents));
    }

    private static void rejects(byte[] contents, String description) throws IOException {
        try {
            read(contents);
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError(description + " was accepted");
    }

    private static void check(boolean passed, String description) {
        if (!passed) throw new AssertionError(description + " produced the wrong text");
    }
}
