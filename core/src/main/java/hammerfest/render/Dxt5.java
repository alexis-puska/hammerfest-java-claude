package hammerfest.render;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Compression de textures DXT5 (S3TC, BC3) : 16 octets par bloc de 4 × 4 pixels, soit 4 fois moins que RGBA8888.
 * La carte graphique garde la texture compressée (toutes les cartes de PC, Mac et Linux). Encodeur des outils
 * (tools:compressSprites), décodeur de secours quand la carte ne la gère pas, et fichiers .zktx (KTX 1.1 zippé, comme
 * libGDX : longueur sur 4 octets puis le KTX, le tout en gzip). Sans dépendance à libGDX.
 */
public final class Dxt5 {

    /** GL_COMPRESSED_RGBA_S3TC_DXT5_EXT. */
    public static final int GL_COMPRESSED_RGBA_S3TC_DXT5 = 0x83F3;
    private static final int GL_RGBA = 0x1908;
    private static final byte[] KTX_ID = {(byte) 0xAB, 'K', 'T', 'X', ' ', '1', '1', (byte) 0xBB, '\r', '\n', 0x1A, '\n'};

    private Dxt5() {
    }

    /** Taille des données compressées d'une image (blocs entamés compris). */
    public static int size(int w, int h) {
        return ((w + 3) / 4) * ((h + 3) / 4) * 16;
    }

    // ------------------------------------------------------------------ encodage

    /**
     * Compresse une image ARGB (0xAARRGGBB, alpha non prémultiplié, ligne par ligne). Les pixels hors de l'image d'un
     * bloc entamé répètent le bord.
     */
    public static byte[] encode(int[] argb, int w, int h) {
        int bw = (w + 3) / 4, bh = (h + 3) / 4;
        byte[] out = new byte[bw * bh * 16];
        int[] blk = new int[16];
        int[] idx = new int[16];
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                for (int i = 0; i < 16; i++) {
                    int x = Math.min(w - 1, bx * 4 + (i & 3)), y = Math.min(h - 1, by * 4 + (i >> 2));
                    blk[i] = argb[y * w + x];
                }
                encodeBlock(blk, out, (by * bw + bx) * 16, idx);
            }
        }
        return out;
    }

    static void encodeBlock(int[] p, byte[] out, int o, int[] idx) {
        encodeAlpha(p, out, o, idx);
        encodeColor(p, out, o + 8, idx);
    }

    private static int a(int c) { return c >>> 24; }
    private static int r(int c) { return (c >> 16) & 255; }
    private static int g(int c) { return (c >> 8) & 255; }
    private static int b(int c) { return c & 255; }
    private static int clamp(int v) { return v < 0 ? 0 : Math.min(v, 255); }

    /** Palette alpha du bloc (8 valeurs) : 8 niveaux si a0 > a1, sinon 6 niveaux + 0 et 255. */
    static void alphaPalette(int a0, int a1, int[] pal) {
        pal[0] = a0;
        pal[1] = a1;
        if (a0 > a1) {
            for (int i = 1; i < 7; i++) pal[i + 1] = ((7 - i) * a0 + i * a1) / 7;
        } else {
            for (int i = 1; i < 5; i++) pal[i + 1] = ((5 - i) * a0 + i * a1) / 5;
            pal[6] = 0;
            pal[7] = 255;
        }
    }

    /** Alpha : on garde le meilleur des deux modes (8 niveaux entre min et max, ou 6 niveaux + 0 et 255). */
    private static void encodeAlpha(int[] p, byte[] out, int o, int[] idx) {
        int mn = 255, mx = 0, mn6 = 255, mx6 = 0;
        for (int c : p) {
            int al = a(c);
            mn = Math.min(mn, al);
            mx = Math.max(mx, al);
            if (al != 0 && al != 255) {
                mn6 = Math.min(mn6, al);
                mx6 = Math.max(mx6, al);
            }
        }
        if (mn6 > mx6) { // que des 0 et 255
            mn6 = mn;
            mx6 = mx;
        }
        int[][] modes = {{mx, mn}, {mn6, mx6}};
        int[] pal = new int[8];
        long bestErr = Long.MAX_VALUE;
        int bestA0 = mx, bestA1 = mn;
        int[] bestIdx = new int[16];
        int[] cur = new int[16];
        for (int[] m : modes) {
            alphaPalette(m[0], m[1], pal);
            long err = 0;
            for (int i = 0; i < 16; i++) {
                int al = a(p[i]), bi = 0, be = Integer.MAX_VALUE;
                for (int k = 0; k < 8; k++) {
                    int e = Math.abs(pal[k] - al);
                    if (e < be) {
                        be = e;
                        bi = k;
                    }
                }
                cur[i] = bi;
                err += (long) be * be;
            }
            if (err < bestErr) {
                bestErr = err;
                bestA0 = m[0];
                bestA1 = m[1];
                System.arraycopy(cur, 0, bestIdx, 0, 16);
            }
        }
        out[o] = (byte) bestA0;
        out[o + 1] = (byte) bestA1;
        long bits = 0;
        for (int i = 0; i < 16; i++) bits |= (long) bestIdx[i] << (3 * i);
        for (int i = 0; i < 6; i++) out[o + 2 + i] = (byte) (bits >>> (8 * i));
    }

    static int to565(int rr, int gg, int bb) {
        return ((rr * 31 + 127) / 255 << 11) | ((gg * 63 + 127) / 255 << 5) | ((bb * 31 + 127) / 255);
    }

    /** Couleur 565 → 0xRRGGBB (bits de poids fort recopiés dans les bits bas). */
    static int from565(int c) {
        int rr = (c >> 11) & 31, gg = (c >> 5) & 63, bb = c & 31;
        return (((rr << 3) | (rr >> 2)) << 16) | (((gg << 2) | (gg >> 4)) << 8) | ((bb << 3) | (bb >> 2));
    }

    /** Les 4 couleurs du bloc (mode 4 couleurs, le seul de DXT5). */
    static void colorPalette(int c0, int c1, int[] pal) {
        int p0 = from565(c0), p1 = from565(c1);
        pal[0] = p0;
        pal[1] = p1;
        pal[2] = mix(p0, p1, 2, 1);
        pal[3] = mix(p0, p1, 1, 2);
    }

    private static int mix(int x, int y, int wx, int wy) {
        return (((wx * r(x) + wy * r(y)) / 3) << 16) | (((wx * g(x) + wy * g(y)) / 3) << 8) | ((wx * b(x) + wy * b(y)) / 3);
    }

    /**
     * Couleur : extrémités sur l'axe principal des couleurs du bloc (pixels pondérés par leur opacité ; les transparents
     * gardent un petit poids, leur couleur sert au filtrage des bords), puis affinées pas à pas.
     */
    private static void encodeColor(int[] p, byte[] out, int o, int[] idx) {
        double[] w = new double[16];
        double sw = 0, mr = 0, mg = 0, mb = 0;
        for (int i = 0; i < 16; i++) {
            w[i] = a(p[i]) == 0 ? 0.02 : 0.05 + a(p[i]) / 255.0;
            sw += w[i];
            mr += w[i] * r(p[i]);
            mg += w[i] * g(p[i]);
            mb += w[i] * b(p[i]);
        }
        mr /= sw;
        mg /= sw;
        mb /= sw;
        double[][] cv = new double[3][3];
        for (int i = 0; i < 16; i++) {
            double[] d = {r(p[i]) - mr, g(p[i]) - mg, b(p[i]) - mb};
            for (int u = 0; u < 3; u++) for (int v = 0; v < 3; v++) cv[u][v] += w[i] * d[u] * d[v];
        }
        double[] ax = {0.577, 0.577, 0.577};
        for (int it = 0; it < 8; it++) {
            double[] n = new double[3];
            for (int u = 0; u < 3; u++) for (int v = 0; v < 3; v++) n[u] += cv[u][v] * ax[v];
            double l = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (l < 1e-9) break;
            for (int u = 0; u < 3; u++) ax[u] = n[u] / l;
        }
        double tmin = Double.MAX_VALUE, tmax = -Double.MAX_VALUE;
        for (int i = 0; i < 16; i++) {
            double t = (r(p[i]) - mr) * ax[0] + (g(p[i]) - mg) * ax[1] + (b(p[i]) - mb) * ax[2];
            tmin = Math.min(tmin, t);
            tmax = Math.max(tmax, t);
        }
        int[] e = {
                to565(clamp((int) Math.round(mr + ax[0] * tmax)), clamp((int) Math.round(mg + ax[1] * tmax)), clamp((int) Math.round(mb + ax[2] * tmax))),
                to565(clamp((int) Math.round(mr + ax[0] * tmin)), clamp((int) Math.round(mg + ax[1] * tmin)), clamp((int) Math.round(mb + ax[2] * tmin)))};
        int[] pal = new int[4];
        long bestErr = colorError(p, w, e[0], e[1], pal, null);
        boolean improved = true;
        for (int pass = 0; pass < 4 && improved; pass++) {
            improved = false;
            for (int k = 0; k < 2; k++) {
                for (int sh : new int[]{11, 5, 0}) {
                    for (int d = -1; d <= 1; d += 2) {
                        int mask = sh == 5 ? 63 : 31, v = ((e[k] >> sh) & mask) + d;
                        if (v < 0 || v > mask) continue;
                        int[] c = e.clone();
                        c[k] = (c[k] & ~(mask << sh)) | (v << sh);
                        long err = colorError(p, w, c[0], c[1], pal, null);
                        if (err < bestErr) {
                            bestErr = err;
                            e = c;
                            improved = true;
                        }
                    }
                }
            }
        }
        int c0 = e[0], c1 = e[1];
        if (c0 < c1) { // mode 4 couleurs : c0 > c1 (sinon les décodeurs DXT1 passent en 3 couleurs)
            int t = c0;
            c0 = c1;
            c1 = t;
        }
        if (c0 == c1) {
            java.util.Arrays.fill(idx, 0);
        } else {
            colorError(p, w, c0, c1, pal, idx);
        }
        out[o] = (byte) c0;
        out[o + 1] = (byte) (c0 >> 8);
        out[o + 2] = (byte) c1;
        out[o + 3] = (byte) (c1 >> 8);
        int bits = 0;
        for (int i = 0; i < 16; i++) bits |= idx[i] << (2 * i);
        for (int i = 0; i < 4; i++) out[o + 4 + i] = (byte) (bits >>> (8 * i));
    }

    private static long colorError(int[] p, double[] w, int c0, int c1, int[] pal, int[] idx) {
        colorPalette(c0, c1, pal);
        double err = 0;
        for (int i = 0; i < 16; i++) {
            int bi = 0;
            long be = Long.MAX_VALUE;
            for (int k = 0; k < 4; k++) {
                long dr = r(p[i]) - r(pal[k]), dg = g(p[i]) - g(pal[k]), db = b(p[i]) - b(pal[k]);
                long ee = dr * dr + dg * dg + db * db;
                if (ee < be) {
                    be = ee;
                    bi = k;
                }
            }
            err += be * w[i];
            if (idx != null) idx[i] = bi;
        }
        return (long) (err * 64);
    }

    // ------------------------------------------------------------------ décodage (secours)

    /** Décompresse en RGBA8888 (octets R, G, B, A ligne par ligne), dans {@code rgba} (w × h × 4 octets). */
    public static void decode(ByteBuffer data, int w, int h, ByteBuffer rgba) {
        int bw = (w + 3) / 4, bh = (h + 3) / 4;
        int[] apal = new int[8], cpal = new int[4];
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                int o = data.position() + (by * bw + bx) * 16;
                int a0 = data.get(o) & 255, a1 = data.get(o + 1) & 255;
                long abits = 0;
                for (int i = 0; i < 6; i++) abits |= (long) (data.get(o + 2 + i) & 255) << (8 * i);
                int c0 = (data.get(o + 8) & 255) | (data.get(o + 9) & 255) << 8;
                int c1 = (data.get(o + 10) & 255) | (data.get(o + 11) & 255) << 8;
                int cbits = 0;
                for (int i = 0; i < 4; i++) cbits |= (data.get(o + 12 + i) & 255) << (8 * i);
                alphaPalette(a0, a1, apal);
                colorPalette(c0, c1, cpal);
                for (int i = 0; i < 16; i++) {
                    int x = bx * 4 + (i & 3), y = by * 4 + (i >> 2);
                    if (x >= w || y >= h) continue;
                    int c = cpal[(cbits >>> (2 * i)) & 3], al = apal[(int) (abits >>> (3 * i)) & 7];
                    int q = (y * w + x) * 4;
                    rgba.put(q, (byte) r(c));
                    rgba.put(q + 1, (byte) g(c));
                    rgba.put(q + 2, (byte) b(c));
                    rgba.put(q + 3, (byte) al);
                }
            }
        }
    }

    // ------------------------------------------------------------------ fichiers .zktx

    /** Image compressée lue d'un .zktx : dimensions et blocs DXT5 (tampon direct, prêt pour OpenGL). */
    public static final class Image {
        public final int width, height;
        public final ByteBuffer data;

        Image(int width, int height, ByteBuffer data) {
            this.width = width;
            this.height = height;
            this.data = data;
        }
    }

    /** Écrit un .zktx : gzip( longueur du KTX sur 4 octets, puis KTX 1.1 DXT5 à un niveau ). */
    public static void writeZktx(OutputStream os, byte[] blocks, int w, int h) throws IOException {
        ByteBuffer ktx = ByteBuffer.allocate(64 + 4 + blocks.length).order(ByteOrder.LITTLE_ENDIAN);
        ktx.put(KTX_ID);
        ktx.putInt(0x04030201); // ordre des octets
        ktx.putInt(0); // glType : 0 = compressé
        ktx.putInt(1); // glTypeSize
        ktx.putInt(0); // glFormat
        ktx.putInt(GL_COMPRESSED_RGBA_S3TC_DXT5);
        ktx.putInt(GL_RGBA); // glBaseInternalFormat
        ktx.putInt(w);
        ktx.putInt(h);
        ktx.putInt(0); // profondeur
        ktx.putInt(0); // éléments de tableau
        ktx.putInt(1); // faces
        ktx.putInt(1); // niveaux de mipmap
        ktx.putInt(0); // clés / valeurs
        ktx.putInt(blocks.length);
        ktx.put(blocks);
        GZIPOutputStream gz = new GZIPOutputStream(os, 1 << 16);
        int len = ktx.position();
        gz.write(new byte[]{(byte) (len >>> 24), (byte) (len >>> 16), (byte) (len >>> 8), (byte) len});
        gz.write(ktx.array(), 0, len);
        gz.finish();
    }

    /** Lit un .zktx écrit par {@link #writeZktx} (DXT5, un seul niveau). */
    public static Image readZktx(InputStream is) throws IOException {
        DataInputStream in = new DataInputStream(new GZIPInputStream(is, 1 << 16));
        int len = in.readInt();
        byte[] head = new byte[64];
        in.readFully(head);
        ByteBuffer hb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < KTX_ID.length; i++) {
            if (hb.get(i) != KTX_ID[i]) throw new IOException("pas un fichier KTX");
        }
        if (hb.getInt(12) != 0x04030201) hb.order(ByteOrder.BIG_ENDIAN);
        int format = hb.getInt(28), w = hb.getInt(36), h = hb.getInt(40), kv = hb.getInt(60);
        if (format != GL_COMPRESSED_RGBA_S3TC_DXT5) throw new IOException("KTX non DXT5 : 0x" + Integer.toHexString(format));
        in.skipBytes(kv);
        byte[] sz = new byte[4];
        in.readFully(sz);
        int size = ByteBuffer.wrap(sz).order(hb.order()).getInt();
        if (size != size(w, h) || size > len) throw new IOException("taille DXT5 inattendue : " + size);
        ByteBuffer data = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
        byte[] chunk = new byte[1 << 16];
        int left = size;
        while (left > 0) {
            int n = in.read(chunk, 0, Math.min(chunk.length, left));
            if (n < 0) throw new IOException("fichier KTX tronqué");
            data.put(chunk, 0, n);
            left -= n;
        }
        data.flip();
        return new Image(w, h, data);
    }
}
