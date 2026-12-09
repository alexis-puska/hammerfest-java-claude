package hammerfest.render;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class Dxt5Test {

    /** Aller-retour encodage / décodage : écart moyen par composante (0..255) entre l'image et sa version DXT5. */
    static double roundTripError(int[] argb, int w, int h, boolean alphaOnly) {
        byte[] blocks = Dxt5.encode(argb, w, h);
        assertEquals(Dxt5.size(w, h), blocks.length);
        ByteBuffer rgba = ByteBuffer.allocate(w * h * 4);
        Dxt5.decode(ByteBuffer.wrap(blocks), w, h, rgba);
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
    void flatColorsAndFullAlphaAreExact() {
        int w = 8, h = 8;
        int[] img = new int[w * h];
        for (int i = 0; i < img.length; i++) {
            int x = i % w, y = i / w;
            // 4 blocs : opaque, transparent, opaque d'une autre couleur, demi-transparent
            img[i] = x < 4 && y < 4 ? 0xFFFF0000 : x >= 4 && y < 4 ? 0x00000000 : x < 4 ? 0xFF0000FF : 0x8000FF00;
        }
        // 565 : rouge et bleu purs exacts ; vert pur exact aussi (63 → 255)
        assertEquals(0, roundTripError(img, w, h, false), 1e-9);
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
        assertTrue(roundTripError(img, w, h, true) < 3, "alpha : 8 niveaux par bloc");
        assertTrue(roundTripError(img, w, h, false) < 6, "couleurs et alpha d'un dégradé");
    }

    @Test
    void partialBlocksRepeatTheEdge() {
        int w = 5, h = 3; // blocs entamés à droite et en bas
        int[] img = new int[w * h];
        java.util.Arrays.fill(img, 0xFF336699);
        assertEquals(Dxt5.size(8, 4), Dxt5.encode(img, w, h).length);
        assertTrue(roundTripError(img, w, h, false) < 3);
    }

    @Test
    void colorEndpointsUseTheFourColorMode() {
        int[] img = new int[16];
        for (int i = 0; i < 16; i++) img[i] = 0xFF000000 | (i * 16 << 16) | (i * 16 << 8) | (i * 16);
        byte[] b = Dxt5.encode(img, 4, 4);
        int c0 = (b[8] & 255) | (b[9] & 255) << 8, c1 = (b[10] & 255) | (b[11] & 255) << 8;
        assertTrue(c0 > c1, "c0 > c1, sinon une carte peut décoder le bloc en mode 3 couleurs");
    }

    @Test
    void zktxRoundTrip() throws Exception {
        int w = 16, h = 8;
        int[] img = new int[w * h];
        for (int i = 0; i < img.length; i++) img[i] = 0xFF000000 | i * 977;
        byte[] blocks = Dxt5.encode(img, w, h);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        Zktx.write(bo, Dxt5.GL_COMPRESSED_RGBA_S3TC_DXT5, blocks, w, h);
        Zktx.Image im = Zktx.read(new ByteArrayInputStream(bo.toByteArray()));
        assertEquals(Dxt5.GL_COMPRESSED_RGBA_S3TC_DXT5, im.format);
        assertEquals(w, im.width);
        assertEquals(h, im.height);
        byte[] back = new byte[im.data.remaining()];
        im.data.get(back);
        assertArrayEquals(blocks, back);
    }
}
