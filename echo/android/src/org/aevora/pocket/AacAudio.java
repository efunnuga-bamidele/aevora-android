package org.aevora.pocket;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;

/** Converts an AAC recording in an MP4 container to the PCM WAV used by the local model. */
final class AacAudio {
    private static final int HEADER_BYTES = 44;
    private static final long MAX_SECONDS = 30;

    private AacAudio() {}

    static void toWav(File source, File destination) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(source.getPath());
            MediaFormat track = aacTrack(extractor);
            MediaCodec decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            try (RandomAccessFile wav = new RandomAccessFile(destination, "rw")) {
                track.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
                decoder.configure(track, null, null, 0);
                decoder.start();
                decode(extractor, decoder, wav);
            } finally { decoder.release(); }
        } finally { extractor.release(); }
    }

    private static MediaFormat aacTrack(MediaExtractor extractor) throws IOException {
        int index = -1;
        MediaFormat audio = null;
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat track = extractor.getTrackFormat(i);
            String mime = track.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("video/")) throw new IOException("Choose an M4A audio recording.");
            if (index == -1 && MediaFormat.MIMETYPE_AUDIO_AAC.equals(mime)) {
                index = i;
                audio = track;
            }
        }
        if (audio == null) throw new IOException("This M4A file does not contain AAC audio.");
        extractor.selectTrack(index);
        return audio;
    }

    private static void decode(MediaExtractor source, MediaCodec decoder, RandomAccessFile wav) throws IOException {
        long deadline = SystemClock.elapsedRealtime() + 20_000;
        boolean submittedAll = false;
        int sampleRate = 0, channels = 0, bytes = 0;
        byte[] scratch = new byte[16_384];
        wav.write(new byte[HEADER_BYTES]);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (SystemClock.elapsedRealtime() < deadline && !Thread.currentThread().isInterrupted()) {
            if (!submittedAll) submittedAll = feed(source, decoder);
            int slot = decoder.dequeueOutputBuffer(info, 10_000);
            if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat format = decoder.getOutputFormat();
                int nextRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                int nextChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                if (nextRate < 8_000 || nextRate > 96_000 || nextChannels < 1 || nextChannels > 2
                        || format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) != AudioFormat.ENCODING_PCM_16BIT
                        || (bytes > 0 && (nextRate != sampleRate || nextChannels != channels)))
                    throw new IOException("Unsupported decoded audio format.");
                sampleRate = nextRate;
                channels = nextChannels;
            } else if (slot >= 0) {
                try {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        if (sampleRate == 0 || info.size > MAX_SECONDS * sampleRate * channels * 2 - bytes)
                            throw new IOException("Choose an audio clip up to 30 seconds.");
                        writePcm(decoder.getOutputBuffer(slot), info, wav, scratch);
                        bytes += info.size;
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        if (bytes == 0 || bytes % (channels * 2) != 0) throw new IOException("Audio recording is empty or incomplete.");
                        writeHeader(wav, sampleRate, channels, bytes);
                        return;
                    }
                } finally { decoder.releaseOutputBuffer(slot, false); }
            }
        }
        throw new IOException("Android could not finish decoding this recording.");
    }

    private static boolean feed(MediaExtractor source, MediaCodec decoder) throws IOException {
        int slot = decoder.dequeueInputBuffer(10_000);
        if (slot < 0) return false;
        ByteBuffer input = decoder.getInputBuffer(slot);
        if (input == null) throw new IOException("Decoder input is unavailable.");
        int size = source.readSampleData(input, 0);
        if (size < 0) {
            decoder.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            return true;
        }
        decoder.queueInputBuffer(slot, 0, size, source.getSampleTime(), 0);
        source.advance();
        return false;
    }

    private static void writePcm(ByteBuffer pcm, MediaCodec.BufferInfo info, RandomAccessFile wav, byte[] scratch) throws IOException {
        if (pcm == null) throw new IOException("Decoded audio is unavailable.");
        pcm.position(info.offset);
        pcm.limit(info.offset + info.size);
        while (pcm.hasRemaining()) {
            int count = Math.min(pcm.remaining(), scratch.length);
            pcm.get(scratch, 0, count);
            wav.write(scratch, 0, count);
        }
    }

    private static void writeHeader(RandomAccessFile wav, int rate, int channels, int bytes) throws IOException {
        int frameBytes = channels * 2;
        wav.seek(0);
        wav.writeBytes("RIFF");
        wav.writeInt(Integer.reverseBytes(bytes + 36));
        wav.writeBytes("WAVEfmt ");
        wav.writeInt(Integer.reverseBytes(16));
        wav.writeShort(Short.reverseBytes((short) 1));
        wav.writeShort(Short.reverseBytes((short) channels));
        wav.writeInt(Integer.reverseBytes(rate));
        wav.writeInt(Integer.reverseBytes(rate * frameBytes));
        wav.writeShort(Short.reverseBytes((short) frameBytes));
        wav.writeShort(Short.reverseBytes((short) 16));
        wav.writeBytes("data");
        wav.writeInt(Integer.reverseBytes(bytes));
    }
}
