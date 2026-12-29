package io.github.eugeniusz_gienek.swarmui.swarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Files built by hand, just big enough to have a prompt in the right place. The same was tried with real ones from ffmpeg. */
public class StripTest {
    private static final String SECRET = "{\"sui_image_params\": {\"prompt\": \"a secret valley\"}}";
    private static final byte[] FRAMES = "Frames that have to stay as they are".getBytes(StandardCharsets.ISO_8859_1);
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static byte[] join(Object... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Object part : parts) {
            byte[] bytes = part instanceof byte[] ? (byte[]) part : part instanceof Integer ? new byte[]{(byte) (int) (Integer) part} : ((String) part).getBytes(StandardCharsets.ISO_8859_1);
            out.write(bytes, 0, bytes.length);
        }
        return out.toByteArray();
    }

    private static byte[] big(int size) {
        return ByteBuffer.allocate(4).putInt(size).array();
    }

    private static byte[] little(int size) {
        return big(Integer.reverseBytes(size));
    }

    private static byte[] box(String name, Object... inside) {
        byte[] all = join(inside);
        return join(big(all.length + 8), name, all);
    }

    private static byte[] chunk(String name, Object... inside) {
        byte[] all = join(inside);
        return join(name, little(all.length), all, all.length % 2 == 0 ? "" : "\0");
    }

    /** With a size of eight bytes. */
    private static byte[] element(int id, Object... inside) {
        byte[] all = join(inside);
        byte[] name = big(id);
        int start = id > 0xffffff ? 0 : id > 0xffff ? 1 : id > 0xff ? 2 : 3;
        return join(java.util.Arrays.copyOfRange(name, start, 4), new byte[]{1, 0, 0, 0}, big(all.length), all);
    }

    private byte[] clean(byte[] before) throws IOException {
        File from = folder.newFile(), to = new File(folder.getRoot(), "clean");
        Files.write(from.toPath(), before);
        assertTrue(Strip.knows(from));
        Strip.clean(from, to);
        byte[] after = Files.readAllBytes(to.toPath());
        String text = new String(after, StandardCharsets.ISO_8859_1);
        assertFalse(text.contains("secret"));
        assertTrue(text.contains(new String(FRAMES, StandardCharsets.ISO_8859_1)));
        return after;
    }

    private void same(byte[] before) throws IOException {
        byte[] after = clean(before);
        assertEquals(before.length, after.length);
        assertEquals(new String(before, StandardCharsets.ISO_8859_1).indexOf("Frames"), new String(after, StandardCharsets.ISO_8859_1).indexOf("Frames"));
    }

    @Test
    public void videos() throws IOException {
        byte[] words = box("udta", box("meta", big(0), box("ilst", box("\u00a9cmt", box("data", SECRET)))));
        same(join(box("ftyp", "isom"), box("moov", box("mvhd", "times"), box("trak", box("tkhd", "one"), box("udta", SECRET)), words), box("mdat", FRAMES)));
        same(join(box("ftyp", "qt  "), box("mdat", FRAMES), box("moov", words), box("uuid", SECRET)));
        // Makers of cameras have boxes of their own
        same(join(box("ftyp", "qt  "), box("moov", box("gps ", "secret place"), box("mvhd", big(0))), box("mdat", FRAMES), box("sefd", "secret phone")));
        // The last box may go on until the end
        same(join(box("ftyp", "isom"), box("moov", words), big(0), "mdat", FRAMES));
        byte[] tags = element(0x1254C367, element(0x7373, element(0x67C8, SECRET)));
        same(join(element(0x1A45DFA3, "webm"), element(0x18538067, element(0x1549A966, element(0x2AD7B1, "x"), element(0x7BA9, "secret")), tags, element(0x1F43B675, FRAMES))));
        // Written live, so nobody knew how long it gets
        same(join(element(0x1A45DFA3, "webm"), big(0x18538067), new byte[]{1, -1, -1, -1, -1, -1, -1, -1}, tags, element(0x1F43B675, FRAMES)));
    }

    @Test
    public void whenItWasRecorded() throws IOException {
        byte[] when = "12345678".getBytes(StandardCharsets.ISO_8859_1), nothing = new byte[8];
        byte[][] both = {when, nothing};
        byte[][] files = new byte[2][];
        for (int i = 0; i < 2; i++) {
            files[i] = join(box("ftyp", "isom"), box("moov", box("mvhd", big(0), both[i], "how long"), box("trak", box("tkhd", big(7), both[i], "one"),
                    box("mdia", box("mdhd", big(1 << 24), both[i], both[i], "how long"), box("hdlr", big(0), "mhlrvide", i == 0 ? "secret camera" : new byte[13])))), box("mdat", FRAMES));
        }
        org.junit.Assert.assertArrayEquals(files[1], clean(files[0]));
        same(join(element(0x1A45DFA3, "webm"), element(0x18538067, element(0x1549A966, element(0x4461, "secret d")), element(0x1F43B675, FRAMES))));
    }

    // ---- Photos ----

    private static byte[] part(int kind, Object... inside) {
        byte[] all = join(inside);
        return join(0xff, kind, new byte[]{(byte) (all.length + 2 >> 8), (byte) (all.length + 2)}, all);
    }

    private static byte[] piece(String name, Object... inside) {
        byte[] all = join(inside);
        return join(big(all.length), name, all, "sum!");
    }

    private static void photo(byte[] before, byte[] wanted) throws IOException {
        org.junit.Assert.assertArrayEquals(wanted, Strip.photo(before));
        // Nothing left to do
        assertTrue(wanted == Strip.photo(wanted));
    }

    @Test
    public void photos() throws IOException {
        byte[] start = {-1, -40}, end = {-1, -39};
        byte[] jfif = part(0xe0, "JFIF\0", new byte[9]), icc = part(0xe2, "ICC_PROFILE\0", 1, 1, "colours"), adobe = part(0xee, "Adobe", new byte[7]);
        byte[] table = part(0xdb, new byte[65]), size = part(0xc2, "size"), huffman = part(0xc4, "codes"), scan = part(0xda, "one"), other = part(0xda, "two");
        // Bytes with 255 in the picture itself, and marks for starting anew
        byte[] first = join(FRAMES, 0xff, 0, 0xff, 0xd0, FRAMES, 0xff, 0xd7), second = join(FRAMES, 0xff, 0);
        photo(join(start, jfif, part(0xe1, "Exif\0\0", "secret place"), part(0xe1, "http://ns.adobe.com/xap/1.0/\0", "secret"), icc, part(0xe2, "MPF\0", "secret"), adobe,
                        part(0xed, "Photoshop 3.0\0"), part(0xfe, "secret"), table, size, huffman, scan, first, 0xff, huffman, part(0xfe, "secret"), other, second, end, "secret video"),
                join(start, jfif, icc, adobe, table, size, huffman, scan, first, huffman, other, second, end));

        byte[] png = {-119, 'P', 'N', 'G', 13, 10, 26, 10};
        byte[] head = piece("IHDR", "size"), gamma = piece("gAMA", "x"), data = piece("IDAT", FRAMES), last = piece("IEND");
        photo(join(png, head, gamma, piece("eXIf", "secret"), piece("tEXt", "parameters\0", SECRET), piece("tIME", "secret"), data, data, piece("vpAg", "secret"), last, "secret"),
                join(png, head, gamma, data, data, last));

        byte[] seen = join(chunk("ICCP", "col"), chunk("VP8 ", FRAMES)), all = join(new byte[]{'W', 'E', 'B', 'P'}, chunk("VP8X", new byte[]{32 | 8 | 4, 0, 0, 0, 1, 0, 0, 1, 0, 0}), seen, chunk("EXIF", "secret"), chunk("XMP ", "secret!"));
        byte[] bare = join("WEBP", chunk("VP8X", new byte[]{32, 0, 0, 0, 1, 0, 0, 1, 0, 0}), seen);
        photo(join("RIFF", little(all.length), all, "secret behind it"), join("RIFF", little(bare.length), bare));
    }

    @Test
    public void brokenPhotosDontGetThrough() {
        for (byte[] file : new byte[][]{join(0xff, 0xd8, part(0xe1, "Exif")), join(0xff, 0xd8, 0xff, 0xe1, 0x70, 0, "Exif"), join(0xff, 0xd8, part(0xda, "x"), FRAMES), join("GIF89a", FRAMES), join(0xff, 0xd8, "?!"),
                join(0x89, "PNG\r\n", 0x1a, "\n", big(-1), "IDAT", FRAMES), join("RIFF", little(5000), "WEBP", "VP8 ", little(4000), FRAMES), new byte[0]}) {
            try {
                Strip.photo(file);
                fail();
            } catch (IOException e) {
                // As it should be. The app paints such a picture anew then
            }
        }
    }

    @Test
    public void sounds() throws IOException {
        byte[] wave = join("WAVE", chunk("fmt ", "how it is"), chunk("data", FRAMES), chunk("LIST", "INFO", chunk("ICMT", SECRET)), chunk("id3 ", SECRET));
        same(join("RIFF", little(wave.length), wave));
        same(join("fLaC", 0, new byte[]{0, 0, 4}, "info", 4, new byte[]{0, 0, (byte) SECRET.length()}, SECRET, 0x81, new byte[]{0, 0, 2}, "zz", FRAMES));
        byte[] old = join("TAG", "secret", new byte[119]);
        byte[] mp3 = join("ID3", new byte[]{4, 0, 0, 0, 0, 0, (byte) SECRET.length()}, SECRET, new byte[]{-1, -5}, FRAMES, old);
        assertEquals(FRAMES.length + 2, clean(mp3).length);
    }

    @Test
    public void animations() throws IOException {
        byte[] webp = join("WEBP", chunk("VP8X", new byte[]{2 | 8, 0, 0, 0, 1, 0, 0, 1, 0, 0}), chunk("ANIM", "loops!"), chunk("ANMF", FRAMES), chunk("EXIF", SECRET));
        byte[] after = clean(join("RIFF", little(webp.length), webp));
        assertEquals(2, after[20]);
        same(join("GIF89a", new byte[]{1, 0, 1, 0, 0, 0, 0}, new byte[]{0x21, -7, 4, 0, 1, 0, 0, 0}, new byte[]{0x21, -2, (byte) SECRET.length()}, SECRET, 0,
                new byte[]{0x2c, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, (byte) FRAMES.length}, FRAMES, 0, 0x3b));
    }

    @Test
    public void ratherNothingThanHalfOfIt() throws IOException {
        for (byte[] file : new byte[][]{
                join("OggS", SECRET, FRAMES),
                join(box("ftyp", "isom"), box("moov", box("trak", box("odd ", SECRET))), box("mdat", FRAMES)),
                // The way of a camera, written down between the pictures
                join(box("ftyp", "isom"), box("moov", box("trak", box("mdia", box("hdlr", big(0), "mhlrmeta", "GPS ")))), box("mdat", FRAMES)),
                join(box("ftyp", "isom"), big(5000), "moov", FRAMES)}) {
            File from = folder.newFile(), to = new File(folder.getRoot(), "clean");
            Files.write(from.toPath(), file);
            assertTrue(Strip.knows(from));
            try {
                Strip.clean(from, to);
                fail();
            } catch (IOException e) {
                assertFalse(to.exists());
            }
        }
    }

    @Test
    public void picturesArePaintedAnew() throws IOException {
        for (byte[] file : new byte[][]{join(0x89, "PNG\r\n"), join(0xff, 0xd8, 0xff, 0xe0, "JFIF"), join("RIFF", little(40), "WEBP", chunk("VP8 ", FRAMES))}) {
            File from = folder.newFile();
            Files.write(from.toPath(), file);
            assertFalse(Strip.knows(from));
        }
    }
}
