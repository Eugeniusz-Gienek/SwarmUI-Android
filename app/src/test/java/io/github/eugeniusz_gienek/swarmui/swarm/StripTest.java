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
        // The last box may go on until the end
        same(join(box("ftyp", "isom"), box("moov", words), big(0), "mdat", FRAMES));
        byte[] tags = element(0x1254C367, element(0x7373, element(0x67C8, SECRET)));
        same(join(element(0x1A45DFA3, "webm"), element(0x18538067, element(0x1549A966, element(0x2AD7B1, "x"), element(0x7BA9, "secret")), tags, element(0x1F43B675, FRAMES))));
        // Written live, so nobody knew how long it gets
        same(join(element(0x1A45DFA3, "webm"), big(0x18538067), new byte[]{1, -1, -1, -1, -1, -1, -1, -1}, tags, element(0x1F43B675, FRAMES)));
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
                join(box("ftyp", "isom"), box("moov", box("odd ", SECRET)), box("mdat", FRAMES)),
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
