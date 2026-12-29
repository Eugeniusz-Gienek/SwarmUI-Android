package io.github.eugeniusz_gienek.swarmui.swarm;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Takes the prompt out of videos, sounds and animations. SwarmUI writes it into the place for comments. What's seen and heard stays bit
 * for bit as it is: the comments are only overwritten with nothing, so everything else keeps its place in the file.
 *
 * In the end the file is searched for what SwarmUI always writes. If it's still there, or the file isn't understood, there's an
 * exception instead of a file that only seems to be clean.
 */
public final class Strip {
    /** The name of the part with the prompt, in every file from SwarmUI. */
    private static final String MARK = "sui_image_params";
    private static final Set<String> WAVE = new HashSet<>(Arrays.asList("fmt ", "data", "fact", "JUNK")),
            WEBP = new HashSet<>(Arrays.asList("VP8X", "ANIM", "ANMF", "VP8 ", "VP8L", "ALPH", "ICCP")),
            MP4_INSIDE = new HashSet<>(Arrays.asList("moov", "trak", "mdia", "minf")), MP4_AWAY = new HashSet<>(Arrays.asList("udta", "meta", "uuid"));

    private Strip() {
    }

    /** Whether this has a way of its own here. Still pictures don't, they're painted anew. */
    public static boolean knows(File file) throws IOException {
        byte[] head = head(file);
        return is(head, 0, "GIF8") || is(head, 0, "RIFF") && is(head, 8, "WAVE") || is(head, 0, "RIFF") && is(head, 8, "WEBP") && (head[20] & 2) != 0 && is(head, 12, "VP8X")
                || is(head, 4, "ftyp") || is(head, 4, "moov") || is(head, 4, "mdat") || is(head, 4, "wide") || is(head, 4, "free")
                || is(head, 0, "\u001aEß£") || is(head, 0, "fLaC") || is(head, 0, "ID3") || is(head, 0, "OggS") || (head[0] & 255) == 255 && (head[1] & 224) == 224 && !((head[1] & 255) == 0xd8);
    }

    /** Copies the file and takes everything out that isn't picture or sound. */
    public static void clean(File from, File to) throws IOException {
        byte[] head = head(from);
        try {
            if (is(head, 0, "ID3") || (head[0] & 255) == 255) {
                frames(from, to);
            } else {
                Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
                try (RandomAccessFile file = new RandomAccessFile(to, "rw")) {
                    if (is(head, 0, "GIF8")) gif(file);
                    else if (is(head, 0, "RIFF")) riff(file, is(head, 8, "WEBP"));
                    else if (is(head, 0, "fLaC")) flac(file);
                    else if (is(head, 0, "\u001aEß£")) matroska(file);
                    else if (is(head, 0, "OggS")) throw new IOException("Ogg");
                    else mp4(file, 0, file.length());
                }
            }
            if (contains(to, MARK)) throw new IOException("Still in there");
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(to.toPath());
            throw e;
        }
    }

    private static byte[] head(File file) throws IOException {
        byte[] head = new byte[32];
        try (InputStream in = new FileInputStream(file)) {
            for (int at = 0, n; at < head.length && (n = in.read(head, at, head.length - at)) > 0; at += n) ;
        }
        return head;
    }

    private static boolean is(byte[] bytes, int at, String text) {
        byte[] wanted = text.getBytes(StandardCharsets.ISO_8859_1);
        return bytes.length >= at + wanted.length && Arrays.equals(Arrays.copyOfRange(bytes, at, at + wanted.length), wanted);
    }

    private static String name(RandomAccessFile file) throws IOException {
        byte[] name = new byte[4];
        file.readFully(name);
        return new String(name, StandardCharsets.ISO_8859_1);
    }

    private static void nothing(RandomAccessFile file, long from, long to) throws IOException {
        byte[] zeros = new byte[(int) Math.min(64 * 1024, Math.max(0, to - from))];
        file.seek(from);
        for (long left = to - from; left > 0; left -= zeros.length) file.write(zeros, 0, (int) Math.min(zeros.length, left));
    }

    private static void inside(long end, long limit) throws IOException {
        if (end > limit) throw new IOException("Cut off");
    }

    // ---- MP4 and MOV: boxes in boxes ----

    private static void mp4(RandomAccessFile file, long from, long to) throws IOException {
        for (long at = from; at + 8 <= to; ) {
            file.seek(at);
            long size = file.readInt() & 0xffffffffL, head = 8;
            String name = name(file);
            if (size == 1) {
                size = file.readLong();
                head = 16;
            } else if (size == 0) {
                size = to - at;
            }
            if (size < head) throw new IOException("Not a box");
            inside(at + size, to);
            if (MP4_AWAY.contains(name)) {
                file.seek(at + 4);
                file.write("free".getBytes(StandardCharsets.ISO_8859_1));
                nothing(file, at + head, at + size);
            } else if (name.equals("free") || name.equals("skip")) {
                nothing(file, at + head, at + size);
            } else if (MP4_INSIDE.contains(name)) {
                mp4(file, at + head, at + size);
            }
            at += size;
        }
    }

    // ---- WebM and Matroska: elements with sizes of any length ----

    private static final long SEGMENT = 0x18538067L, TAGS = 0x1254C367L, INFO = 0x1549A966L, TITLE = 0x7BA9L, ATTACHMENTS = 0x1941A469L, VOID = 0xECL, UNKNOWN = -1;

    private static long number(RandomAccessFile file, boolean keepMark) throws IOException {
        int first = file.readUnsignedByte(), length = Integer.numberOfLeadingZeros(first) - 23;
        if (length > 8) throw new IOException("Not a number");
        long value = keepMark ? first : first & (0xff >> length);
        boolean full = (first & (0xff >> length)) == 0xff >> length;
        for (int i = 1; i < length; i++) {
            int next = file.readUnsignedByte();
            full &= next == 255;
            value = value << 8 | next;
        }
        return !keepMark && full ? UNKNOWN : value;
    }

    private static void matroska(RandomAccessFile file) throws IOException {
        for (long at = 0; at < file.length(); ) {
            file.seek(at);
            long id = number(file, true), size = number(file, false), start = file.getFilePointer();
            long end = size == UNKNOWN ? file.length() : start + size;
            inside(end, file.length());
            if (id == SEGMENT) elements(file, start, end);
            at = end;
        }
    }

    private static void elements(RandomAccessFile file, long from, long to) throws IOException {
        for (long at = from; at < to; ) {
            file.seek(at);
            long id = number(file, true), size = number(file, false), start = file.getFilePointer();
            if (size == UNKNOWN) throw new IOException("Endless element");
            long end = start + size;
            inside(end, to);
            if (id == TAGS || id == TITLE || id == ATTACHMENTS || id == VOID) emptied(file, at, end);
            else if (id == INFO) elements(file, start, end);
            at = end;
        }
    }

    /** Puts one element that means nothing in the place of another one. */
    private static void emptied(RandomAccessFile file, long from, long to) throws IOException {
        long whole = to - from;
        if (whole < 2) throw new IOException("Too small");
        file.seek(from);
        file.write(0xEC);
        if (whole >= 9) {
            file.writeLong(1L << 56 | whole - 9);
            nothing(file, from + 9, to);
        } else {
            file.write(0x80 | (int) (whole - 2));
            nothing(file, from + 2, to);
        }
    }

    // ---- WAV and animated WebP: chunks ----

    private static int little(RandomAccessFile file) throws IOException {
        return Integer.reverseBytes(file.readInt());
    }

    private static void riff(RandomAccessFile file, boolean webp) throws IOException {
        for (long at = 12; at + 8 <= file.length(); ) {
            file.seek(at);
            String name = name(file);
            long size = little(file) & 0xffffffffL, end = at + 8 + size + (size & 1);
            // Some leave out the last filling byte
            if (at + 8 + size == file.length()) end = file.length();
            inside(end, file.length());
            if (!(webp ? WEBP : WAVE).contains(name)) {
                file.seek(at);
                file.write((webp ? "XXXX" : "JUNK").getBytes(StandardCharsets.ISO_8859_1));
                nothing(file, at + 8, end);
            } else if (name.equals("VP8X")) {
                // Says that there's EXIF and XMP
                file.seek(at + 8);
                int flags = file.read();
                file.seek(at + 8);
                file.write(flags & ~(8 | 4));
            } else if (name.equals("JUNK")) {
                nothing(file, at + 8, end);
            }
            at = end;
        }
    }

    // ---- GIF: blocks ----

    private static void gif(RandomAccessFile file) throws IOException {
        file.seek(10);
        int flags = file.read();
        long at = 13 + ((flags & 128) != 0 ? 3L << (flags & 7) + 1 : 0);
        while (at < file.length()) {
            file.seek(at);
            int kind = file.read();
            if (kind == 0x3b) return;
            boolean words = false;
            if (kind == 0x2c) {
                file.seek(at + 9);
                int local = file.read();
                at += 10 + ((local & 128) != 0 ? 3L << (local & 7) + 1 : 0) + 1;
            } else if (kind == 0x21) {
                int label = file.read();
                if (label == 0xff) {
                    byte[] who = new byte[file.read()];
                    file.readFully(who);
                    words = !new String(who, StandardCharsets.ISO_8859_1).startsWith("NETSCAPE") && !new String(who, StandardCharsets.ISO_8859_1).startsWith("ANIMEXTS");
                    at = file.getFilePointer();
                } else {
                    words = label == 0xfe || label == 1;
                    at += 2;
                }
            } else {
                throw new IOException("Not a block");
            }
            for (int size; ; at += size + 1) {
                file.seek(at);
                size = file.read();
                if (size < 0) throw new IOException("Cut off");
                if (size == 0) break;
                if (words) nothing(file, at + 1, at + 1 + size);
            }
            at++;
        }
    }

    // ---- FLAC: blocks before the sound ----

    private static void flac(RandomAccessFile file) throws IOException {
        for (long at = 4; ; ) {
            file.seek(at);
            int kind = file.readUnsignedByte(), size = file.readUnsignedByte() << 16 | file.readUnsignedShort();
            inside(at + 4 + size, file.length());
            // 0 is about the sound itself, 3 is for jumping around in it. 1 is a filling
            if ((kind & 127) != 0 && (kind & 127) != 3) {
                file.seek(at);
                file.write(kind & 128 | 1);
                nothing(file, at + 4, at + 4 + size);
            }
            if ((kind & 128) != 0) return;
            at += 4 + size;
        }
    }

    // ---- MP3 and AAC: the sound in the middle, words before and after ----

    private static void frames(File from, File to) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(from, "r")) {
            long start = 0, end = file.length();
            byte[] head = new byte[10];
            while (end - start > 10) {
                file.seek(start);
                file.readFully(head);
                if (!is(head, 0, "ID3")) break;
                start += 10 + ((head[6] & 127) << 21 | (head[7] & 127) << 14 | (head[8] & 127) << 7 | head[9] & 127) + ((head[5] & 16) != 0 ? 10 : 0);
            }
            for (boolean more = true; more; ) {
                more = false;
                if (end - start > 128) {
                    file.seek(end - 128);
                    if (name(file).startsWith("TAG")) {
                        end -= 128;
                        more = true;
                    }
                }
                byte[] foot = new byte[32];
                if (end - start > 32) {
                    file.seek(end - 32);
                    file.readFully(foot);
                    if (is(foot, 0, "APETAGEX")) {
                        long size = (foot[12] & 255) | (foot[13] & 255) << 8 | (foot[14] & 255) << 16 | (long) (foot[15] & 255) << 24;
                        end -= size + ((foot[23] & 128) != 0 ? 32 : 0);
                        more = true;
                    }
                }
            }
            if (end <= start) throw new IOException("Nothing left");
            file.seek(start);
            try (java.io.OutputStream out = Files.newOutputStream(to.toPath())) {
                byte[] buffer = new byte[64 * 1024];
                for (long left = end - start; left > 0; ) {
                    int n = file.read(buffer, 0, (int) Math.min(buffer.length, left));
                    if (n < 0) throw new IOException("Cut off");
                    out.write(buffer, 0, n);
                    left -= n;
                }
            }
        }
    }

    // ---- Looking if it's really gone ----

    /** Looks for the text the way it's written in all the usual ways: one byte per letter, or two. */
    static boolean contains(File file, String text) throws IOException {
        byte[][] wanted = {text.getBytes(StandardCharsets.UTF_8), text.getBytes(StandardCharsets.UTF_16LE), text.getBytes(StandardCharsets.UTF_16BE)};
        int longest = Collections.max(Arrays.asList(wanted[0].length, wanted[1].length, wanted[2].length));
        byte[] buffer = new byte[256 * 1024];
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            int kept = 0;
            for (int n; (n = in.read(buffer, kept, buffer.length - kept)) > 0; ) {
                int full = kept + n;
                for (byte[] one : wanted) if (find(buffer, full, one)) return true;
                kept = Math.min(longest - 1, full);
                System.arraycopy(buffer, full - kept, buffer, 0, kept);
            }
        }
        return false;
    }

    private static boolean find(byte[] in, int length, byte[] wanted) {
        for (int at = 0; at <= length - wanted.length; at++) {
            if (in[at] != wanted[0]) continue;
            int i = 1;
            while (i < wanted.length && in[at + i] == wanted[i]) i++;
            if (i == wanted.length) return true;
        }
        return false;
    }
}
