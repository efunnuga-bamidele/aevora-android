package org.aevora.pocket;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** Bounded plain-text reader for files attached to chat. */
final class AttachmentText {
    private static final int MAX_BYTES = 8192;

    private AttachmentText() {}

    static String read(InputStream input) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] block = new byte[2048];
        int count;
        while ((count = input.read(block)) != -1) {
            if (buffer.size() + count > MAX_BYTES) throw new IOException("Choose a text file up to 8 KB.");
            buffer.write(block, 0, count);
        }

        byte[] bytes = buffer.toByteArray();
        Charset charset = StandardCharsets.UTF_8;
        int offset = 0;
        if (startsWith(bytes, 0xef, 0xbb, 0xbf)) offset = 3;
        else if (startsWith(bytes, 0xff, 0xfe) || startsWith(bytes, 0xfe, 0xff)) charset = StandardCharsets.UTF_16;
        try {
            return charset.newDecoder().decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset)).toString().trim();
        } catch (CharacterCodingException error) {
            throw new IOException("Choose a UTF-8 or UTF-16 text file.", error);
        }
    }

    private static boolean startsWith(byte[] bytes, int... marker) {
        if (bytes.length < marker.length) return false;
        for (int index = 0; index < marker.length; index++)
            if ((bytes[index] & 0xff) != marker[index]) return false;
        return true;
    }
}
