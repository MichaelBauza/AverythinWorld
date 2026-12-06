package android.media;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/** Streams 16-bit mono sound to the computer's default output. */
public class AudioTrack {
    public static final int MODE_STREAM = 1;
    private final SourceDataLine line;
    private byte[] buf = new byte[0];
    private AudioTrack(int rate, int size) throws Exception {
        javax.sound.sampled.AudioFormat f = new javax.sound.sampled.AudioFormat(rate, 16, 1, true, false);
        line = AudioSystem.getSourceDataLine(f);
        line.open(f, size);
    }
    public static int getMinBufferSize(int rate, int ch, int enc) { return 8192; }
    public void play() { line.start(); }
    public int write(short[] d, int off, int n) {
        if (buf.length < n * 2) buf = new byte[n * 2];
        for (int i = 0; i < n; i++) { short v = d[off + i]; buf[i * 2] = (byte) v; buf[i * 2 + 1] = (byte) (v >> 8); }
        line.write(buf, 0, n * 2);
        return n;
    }
    public void stop() { line.stop(); }
    public void release() { line.close(); }
    public static class Builder {
        private int rate = 22050, size = 8192;
        public Builder setAudioAttributes(AudioAttributes a) { return this; }
        public Builder setAudioFormat(AudioFormat f) { rate = f.rate; return this; }
        public Builder setBufferSizeInBytes(int b) { size = b; return this; }
        public Builder setTransferMode(int m) { return this; }
        public AudioTrack build() throws Exception { try { return new AudioTrack(rate, size); } catch (Throwable t) { throw new UnsupportedOperationException("No sound output", t); } }
    }
}
