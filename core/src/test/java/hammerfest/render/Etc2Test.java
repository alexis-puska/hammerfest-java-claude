package hammerfest.render;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class Etc2Test {

    /** Aller-retour encodage / décodage : écart moyen par composante (0..255) entre l'image et sa version ETC2. */
    static double roundTripError(int[] argb, int w, int h, boolean alphaOnly) {
        byte[] blocks = Etc2.encode(argb, w, h);
        assertEquals(Etc2.size(w, h), blocks.length);
        ByteBuffer rgba = ByteBuffer.allocate(w * h * 4);
        Etc2.decode(ByteBuffer.wrap(blocks), w, h, rgba);
        double err = 0;
        int n = 0;
        for (int i = 0; i < w * h; i++) {
            int c = argb[i];
            int[] want = {(c >> 16) & 255, (c >> 8) & 255, c & 255, c >>> 24};
            for (int k = alphaOnly ? 3 : 0; k < 4; k++) {
                if (k < 3 && want[3] == 0) continue; // couleur des pixels transparents : sans importance
                err += Math.abs(want[k] - (rgba.get(i * 4 + k) & 255));
                n++;
            }
        }
        return err / Math.max(1, n);
    }

    @Test
    void flatBlocksKeepExactAlphaAndCloseColors() {
        int w = 8, h = 8;
        int[] img = new int[w * h];
        for (int i = 0; i < img.length; i++) {
            int x = i % w, y = i / w;
            // 4 blocs : opaque, transparent, opaque d'une autre couleur, demi-transparent
            img[i] = x < 4 && y < 4 ? 0xFFFF0000 : x >= 4 && y < 4 ? 0x00000000 : x < 4 ? 0xFF0000FF : 0x8000FF00;
        }
        assertEquals(0, roundTripError(img, w, h, true), 1e-9, "alpha uniforme exact (0, 128, 255)");
        // une couleur unie : base 4 ou 5 bits et un modificateur de luminance de ±2 au plus près
        assertTrue(roundTripError(img, w, h, false) < 2);
    }

    @Test
    void gradientsStayClose() {
        int w = 64, h = 32;
        int[] img = new int[w * h];
        Random rnd = new Random(1);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int r = x * 4, g = y * 8, b = 128 + rnd.nextInt(8), a = Math.min(255, x * 5 + y);
                img[y * w + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        assertTrue(roundTripError(img, w, h, true) < 2, "alpha EAC : 8 niveaux par bloc");
        assertTrue(roundTripError(img, w, h, false) < 7, "couleurs et alpha d'un dégradé");
    }

    @Test
    void spriteEdgesKeepTheirShape() {
        // disque opaque antialiasé sur fond transparent, comme un bord de sprite
        int w = 32, h = 32;
        int[] img = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double d = Math.hypot(x - 15.5, y - 15.5);
                int a = (int) Math.round(255 * Math.max(0, Math.min(1, 12 - d)));
                img[y * w + x] = (a << 24) | 0x40A0E0;
            }
        }
        assertTrue(roundTripError(img, w, h, true) < 2);
        assertTrue(roundTripError(img, w, h, false) < 4);
    }

    @Test
    void partialBlocksRepeatTheEdge() {
        int w = 5, h = 3; // blocs entamés à droite et en bas
        int[] img = new int[w * h];
        java.util.Arrays.fill(img, 0xFF336699);
        assertEquals(Etc2.size(8, 4), Etc2.encode(img, w, h).length);
        assertTrue(roundTripError(img, w, h, false) < 3);
    }

    @Test
    void twoColorsSplitAcrossSubBlocks() {
        // bloc 4 × 4 : moitié gauche rouge, moitié droite bleue (deux sous-blocs verticaux), puis haut / bas
        int[] lr = new int[16], tb = new int[16];
        for (int i = 0; i < 16; i++) {
            lr[i] = (i & 3) < 2 ? 0xFFE02020 : 0xFF2020E0;
            tb[i] = (i >> 2) < 2 ? 0xFFE02020 : 0xFF2020E0;
        }
        assertTrue(roundTripError(lr, 4, 4, false) < 3);
        assertTrue(roundTripError(tb, 4, 4, false) < 3);
    }

    @Test
    void zktxRoundTrip() throws Exception {
        int w = 16, h = 8;
        int[] img = new int[w * h];
        for (int i = 0; i < img.length; i++) img[i] = 0xFF000000 | i * 977;
        byte[] blocks = Etc2.encode(img, w, h);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        Zktx.write(bo, Etc2.GL_COMPRESSED_RGBA8_ETC2_EAC, blocks, w, h);
        Zktx.Image im = Zktx.read(new ByteArrayInputStream(bo.toByteArray()));
        assertEquals(Etc2.GL_COMPRESSED_RGBA8_ETC2_EAC, im.format);
        assertEquals(w, im.width);
        assertEquals(h, im.height);
        byte[] back = new byte[im.data.remaining()];
        im.data.get(back);
        assertArrayEquals(blocks, back);
    }
}
