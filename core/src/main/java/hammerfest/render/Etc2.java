package hammerfest.render;

import java.nio.ByteBuffer;

/**
 * Compression de textures ETC2 RGBA8 (GL_COMPRESSED_RGBA8_ETC2_EAC) : 16 octets par bloc de 4 × 4 pixels (8 octets
 * d'alpha EAC puis 8 octets de couleur ETC2), soit 4 fois moins que RGBA8888, comme DXT5. Format d'OpenGL ES 3.0, géré
 * par la carte graphique des Raspberry Pi 4 et 5 (DXT5 ne l'est pas). Encodeur des outils (tools:compressSpritesEtc2)
 * et décodeur de secours quand la carte ne le gère pas. Sans dépendance à libGDX.
 * <p>La couleur n'utilise que les modes « individuel » et « différentiel » (ceux d'ETC1, sans débordement en
 * différentiel) : le décodeur de secours ne gère qu'eux.</p>
 */
public final class Etc2 {

    /** GL_COMPRESSED_RGBA8_ETC2_EAC. */
    public static final int GL_COMPRESSED_RGBA8_ETC2_EAC = 0x9278;

    /** Modificateurs de luminance des 8 tables de couleur (petit, grand ; appliqués en +petit, +grand, -petit, -grand). */
    static final int[][] COLOR_TABLES = {{2, 8}, {5, 17}, {9, 29}, {13, 42}, {18, 60}, {24, 80}, {33, 106}, {47, 183}};

    /** Modificateurs des 16 tables d'alpha EAC (multipliés par le multiplicateur du bloc). */
    static final int[][] ALPHA_TABLES = {
            {-3, -6, -9, -15, 2, 5, 8, 14}, {-3, -7, -10, -13, 2, 6, 9, 12}, {-2, -5, -8, -13, 1, 4, 7, 12},
            {-2, -4, -6, -13, 1, 3, 5, 12}, {-3, -6, -8, -12, 2, 5, 7, 11}, {-3, -7, -9, -11, 2, 6, 8, 10},
            {-4, -7, -8, -11, 3, 6, 7, 10}, {-3, -5, -8, -11, 2, 4, 7, 10}, {-2, -6, -8, -10, 1, 5, 7, 9},
            {-2, -5, -8, -10, 1, 4, 7, 9}, {-2, -4, -8, -10, 1, 3, 7, 9}, {-2, -5, -7, -10, 1, 4, 6, 9},
            {-3, -4, -7, -10, 2, 3, 6, 9}, {-1, -2, -3, -10, 0, 1, 2, 9}, {-4, -6, -8, -9, 3, 5, 7, 8},
            {-3, -5, -7, -9, 2, 4, 6, 8}};

    private Etc2() {
    }

    /** Taille des données compressées d'une image (blocs entamés compris). */
    public static int size(int w, int h) {
        return ((w + 3) / 4) * ((h + 3) / 4) * 16;
    }

    private static int a(int c) { return c >>> 24; }
    private static int r(int c) { return (c >> 16) & 255; }
    private static int g(int c) { return (c >> 8) & 255; }
    private static int b(int c) { return c & 255; }
    private static int clamp(int v) { return v < 0 ? 0 : Math.min(v, 255); }

    // ------------------------------------------------------------------ encodage

    /**
     * Compresse une image ARGB (0xAARRGGBB, alpha non prémultiplié, ligne par ligne). Les pixels hors de l'image d'un
     * bloc entamé répètent le bord.
     */
    public static byte[] encode(int[] argb, int w, int h) {
        int bw = (w + 3) / 4, bh = (h + 3) / 4;
        byte[] out = new byte[bw * bh * 16];
        Encoder enc = new Encoder();
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                for (int i = 0; i < 16; i++) {
                    int x = Math.min(w - 1, bx * 4 + (i & 3)), y = Math.min(h - 1, by * 4 + (i >> 2));
                    enc.px[i] = argb[y * w + x];
                }
                enc.encodeBlock(out, (by * bw + bx) * 16);
            }
        }
        return out;
    }

    /** Rang d'un pixel (x, y) du bloc dans les données ETC : colonne par colonne. */
    private static int etcIndex(int x, int y) {
        return x * 4 + y;
    }

    /** Tampons d'un encodage (un par fil). Pixels du bloc ligne par ligne : i = y * 4 + x. */
    private static final class Encoder {
        final int[] px = new int[16];
        final int[] w = new int[16];
        final int[] subPx = new int[8];
        final int[] subW = new int[8];
        final int[] subIdx = new int[8];
        final int[] tmpIdx = new int[8];

        // meilleur résultat d'une sous-zone pour une couleur de base (rempli par bestTable)
        long subErr;
        int subTable;
        final int[] subBestIdx = new int[8];

        void encodeBlock(byte[] out, int o) {
            boolean anyVisible = false;
            for (int i = 0; i < 16; i++) {
                int al = a(px[i]);
                // poids : les pixels transparents ne comptent presque pas (leur couleur ne sert qu'au filtrage des bords)
                w[i] = al == 0 ? 1 : 3 + (al * 50 + 127) / 255;
                if (al != 0) anyVisible = true;
            }
            encodeAlpha(out, o);
            if (anyVisible) encodeColor(out, o + 8);
            // bloc entièrement transparent : couleur sans importance, 8 octets à zéro (mode individuel, noir)
        }

        // -------------------------------------------------------------- alpha EAC

        void encodeAlpha(byte[] out, int o) {
            int mn = 255, mx = 0;
            for (int c : px) {
                mn = Math.min(mn, a(c));
                mx = Math.max(mx, a(c));
            }
            int bestBase, bestMul = 1, bestTable = 13;
            int[] bestIdx = new int[16];
            if (mn == mx) {
                bestBase = mn; // table 13, rang 4 : modificateur 0, valeur exacte
                java.util.Arrays.fill(bestIdx, 4);
            } else {
                long bestErr = Long.MAX_VALUE;
                bestBase = (mn + mx) / 2;
                int[] cur = new int[16];
                for (int t = 0; t < 16 && bestErr > 0; t++) {
                    int[] tab = ALPHA_TABLES[t];
                    int tmin = tab[3], tmax = tab[7];
                    int m0 = Math.round((float) (mx - mn) / (tmax - tmin));
                    for (int m = Math.max(1, m0 - 1); m <= Math.min(15, m0 + 1); m++) {
                        int[] bases = {mn - tmin * m, mx - tmax * m, Math.round((mn + mx) / 2f - (tmin + tmax) * m / 2f)};
                        for (int base0 : bases) {
                            int base = clamp(base0);
                            long err = 0;
                            for (int i = 0; i < 16 && err < bestErr; i++) {
                                int al = a(px[i]), bk = 0, be = Integer.MAX_VALUE;
                                for (int k = 0; k < 8; k++) {
                                    int e = clamp(base + tab[k] * m) - al;
                                    e *= e;
                                    if (e < be) {
                                        be = e;
                                        bk = k;
                                    }
                                }
                                cur[i] = bk;
                                err += be;
                            }
                            if (err < bestErr) {
                                bestErr = err;
                                bestBase = base;
                                bestMul = m;
                                bestTable = t;
                                System.arraycopy(cur, 0, bestIdx, 0, 16);
                            }
                        }
                    }
                }
            }
            long bits = ((long) bestBase << 56) | ((long) bestMul << 52) | ((long) bestTable << 48);
            for (int i = 0; i < 16; i++) {
                bits |= (long) bestIdx[i] << (45 - 3 * etcIndex(i & 3, i >> 2));
            }
            for (int k = 0; k < 8; k++) out[o + k] = (byte) (bits >>> (56 - 8 * k));
        }

        // -------------------------------------------------------------- couleur (modes individuel et différentiel)

        /** Pixels de la sous-zone {@code sub} (0 ou 1) pour l'orientation {@code flip} dans subPx / subW. */
        void gather(boolean flip, int sub) {
            int n = 0;
            for (int i = 0; i < 16; i++) {
                int x = i & 3, y = i >> 2;
                if ((flip ? y >> 1 : x >> 1) != sub) continue;
                subPx[n] = px[i];
                subW[n] = w[i];
                n++;
            }
        }

        /**
         * Meilleure table pour une couleur de base (composantes 0..255) sur la sous-zone courante : subErr, subTable,
         * subBestIdx. Arrête une table dès qu'elle dépasse {@code limit}.
         */
        void bestTable(int br, int bg, int bb, long limit) {
            subErr = Long.MAX_VALUE;
            for (int t = 0; t < 8; t++) {
                int[] tab = COLOR_TABLES[t];
                long err = 0;
                for (int i = 0; i < 8 && err < subErr && err < limit; i++) {
                    int c = subPx[i], bk = 0;
                    int be = Integer.MAX_VALUE;
                    for (int k = 0; k < 4; k++) {
                        int mod = (k & 1) == 0 ? tab[0] : tab[1];
                        if (k >= 2) mod = -mod;
                        int dr = clamp(br + mod) - r(c), dg = clamp(bg + mod) - g(c), db = clamp(bb + mod) - b(c);
                        int e = dr * dr + dg * dg + db * db;
                        if (e < be) {
                            be = e;
                            bk = k;
                        }
                    }
                    tmpIdx[i] = bk;
                    err += (long) be * subW[i];
                }
                if (err < subErr) {
                    subErr = err;
                    subTable = t;
                    System.arraycopy(tmpIdx, 0, subBestIdx, 0, 8);
                }
            }
        }

        /** Couleurs de base candidates (bits bas : quantification à {@code bits} bits, arrondis bas et haut). */
        int[][] candidates(int bits) {
            long sw = 0, sr = 0, sg = 0, sb = 0;
            for (int i = 0; i < 8; i++) {
                sw += subW[i];
                sr += (long) subW[i] * r(subPx[i]);
                sg += (long) subW[i] * g(subPx[i]);
                sb += (long) subW[i] * b(subPx[i]);
            }
            int max = (1 << bits) - 1;
            double[] avg = {(double) sr / sw, (double) sg / sw, (double) sb / sw};
            int[][] lohi = new int[3][2];
            for (int c = 0; c < 3; c++) {
                double q = avg[c] * max / 255.0;
                lohi[c][0] = Math.max(0, Math.min(max, (int) Math.floor(q)));
                lohi[c][1] = Math.max(0, Math.min(max, (int) Math.ceil(q)));
            }
            int[][] out = new int[8][];
            int n = 0;
            for (int i = 0; i < 8; i++) {
                int[] q = {lohi[0][i & 1], lohi[1][(i >> 1) & 1], lohi[2][(i >> 2) & 1]};
                boolean dup = false;
                for (int k = 0; k < n && !dup; k++) dup = out[k][0] == q[0] && out[k][1] == q[1] && out[k][2] == q[2];
                if (!dup) out[n++] = q;
            }
            return java.util.Arrays.copyOf(out, n);
        }

        static int expand4(int v) { return v * 17; }
        static int expand5(int v) { return (v << 3) | (v >> 2); }

        void encodeColor(byte[] out, int o) {
            long bestErr = Long.MAX_VALUE;
            int bestB0 = 0, bestB1 = 0, bestB2 = 0, bestB3 = 0, bestLo = 0;
            int[] idx0 = new int[8], idx1 = new int[8];
            for (int f = 0; f < 2; f++) {
                boolean flip = f == 1;
                // ---- mode individuel : deux couleurs 4 bits
                int[][] q4 = new int[2][];
                int[] t4 = new int[2];
                long err4 = 0;
                for (int sub = 0; sub < 2; sub++) {
                    gather(flip, sub);
                    long best = Long.MAX_VALUE;
                    for (int[] q : candidates(4)) {
                        bestTable(expand4(q[0]), expand4(q[1]), expand4(q[2]), best);
                        if (subErr < best) {
                            best = subErr;
                            q4[sub] = q;
                            t4[sub] = subTable;
                            System.arraycopy(subBestIdx, 0, sub == 0 ? idx0 : idx1, 0, 8);
                        }
                    }
                    err4 += best;
                }
                if (err4 < bestErr) {
                    bestErr = err4;
                    bestB0 = (q4[0][0] << 4) | q4[1][0];
                    bestB1 = (q4[0][1] << 4) | q4[1][1];
                    bestB2 = (q4[0][2] << 4) | q4[1][2];
                    bestB3 = (t4[0] << 5) | (t4[1] << 2) | (flip ? 1 : 0);
                    bestLo = indexBits(flip, idx0, idx1);
                }
                // ---- mode différentiel : couleur 5 bits + écart de -4 à +3 par composante
                int[][][] q5 = new int[2][][];
                long[][] e5 = new long[2][];
                int[][] tab5 = new int[2][];
                int[][][] ix5 = new int[2][][];
                for (int sub = 0; sub < 2; sub++) {
                    gather(flip, sub);
                    q5[sub] = candidates(5);
                    int n = q5[sub].length;
                    e5[sub] = new long[n];
                    tab5[sub] = new int[n];
                    ix5[sub] = new int[n][8];
                    for (int k = 0; k < n; k++) {
                        int[] q = q5[sub][k];
                        bestTable(expand5(q[0]), expand5(q[1]), expand5(q[2]), Long.MAX_VALUE);
                        e5[sub][k] = subErr;
                        tab5[sub][k] = subTable;
                        System.arraycopy(subBestIdx, 0, ix5[sub][k], 0, 8);
                    }
                }
                for (int i = 0; i < q5[0].length; i++) {
                    for (int j = 0; j < q5[1].length; j++) {
                        long e = e5[0][i] + e5[1][j];
                        if (e >= bestErr) continue;
                        int[] c0 = q5[0][i], c1 = q5[1][j];
                        int dr = c1[0] - c0[0], dg = c1[1] - c0[1], db = c1[2] - c0[2];
                        if (dr < -4 || dr > 3 || dg < -4 || dg > 3 || db < -4 || db > 3) continue;
                        bestErr = e;
                        bestB0 = (c0[0] << 3) | (dr & 7);
                        bestB1 = (c0[1] << 3) | (dg & 7);
                        bestB2 = (c0[2] << 3) | (db & 7);
                        bestB3 = (tab5[0][i] << 5) | (tab5[1][j] << 2) | 2 | (flip ? 1 : 0);
                        bestLo = indexBits(flip, ix5[0][i], ix5[1][j]);
                    }
                }
            }
            out[o] = (byte) bestB0;
            out[o + 1] = (byte) bestB1;
            out[o + 2] = (byte) bestB2;
            out[o + 3] = (byte) bestB3;
            for (int k = 0; k < 4; k++) out[o + 4 + k] = (byte) (bestLo >>> (24 - 8 * k));
        }

        /** 32 bits bas du bloc : bits de poids fort des 16 rangs (bits 16 à 31) puis bits de poids faible (0 à 15). */
        static int indexBits(boolean flip, int[] idx0, int[] idx1) {
            int bits = 0;
            int n0 = 0, n1 = 0;
            for (int i = 0; i < 16; i++) { // même ordre que gather : ligne par ligne
                int x = i & 3, y = i >> 2;
                int sub = flip ? y >> 1 : x >> 1;
                int v = sub == 0 ? idx0[n0++] : idx1[n1++];
                int j = etcIndex(x, y);
                bits |= ((v >> 1) & 1) << (16 + j);
                bits |= (v & 1) << j;
            }
            return bits;
        }
    }

    // ------------------------------------------------------------------ décodage (secours)

    /**
     * Décompresse en RGBA8888 (octets R, G, B, A ligne par ligne), dans {@code rgba} (w × h × 4 octets). Couleur : modes
     * individuel et différentiel seulement (ceux de l'encodeur).
     */
    public static void decode(ByteBuffer data, int w, int h, ByteBuffer rgba) {
        int bw = (w + 3) / 4, bh = (h + 3) / 4;
        int[] base = new int[6], tables = new int[2];
        for (int by = 0; by < bh; by++) {
            for (int bx = 0; bx < bw; bx++) {
                int o = data.position() + (by * bw + bx) * 16;
                long al = 0;
                for (int k = 0; k < 8; k++) al = (al << 8) | (data.get(o + k) & 255);
                int aBase = (int) (al >>> 56) & 255, aMul = (int) (al >>> 52) & 15;
                int[] aTab = ALPHA_TABLES[(int) (al >>> 48) & 15];
                int c0 = data.get(o + 8) & 255, c1 = data.get(o + 9) & 255, c2 = data.get(o + 10) & 255;
                int c3 = data.get(o + 11) & 255;
                int lo = 0;
                for (int k = 0; k < 4; k++) lo = (lo << 8) | (data.get(o + 12 + k) & 255);
                boolean flip = (c3 & 1) != 0;
                if ((c3 & 2) == 0) {
                    int[] v = {c0 >> 4, c1 >> 4, c2 >> 4, c0 & 15, c1 & 15, c2 & 15};
                    for (int k = 0; k < 6; k++) base[k] = v[k] * 17;
                } else {
                    int[] b5 = {c0 >> 3, c1 >> 3, c2 >> 3};
                    int[] d = {c0 & 7, c1 & 7, c2 & 7};
                    for (int k = 0; k < 3; k++) {
                        int second = b5[k] + (d[k] >= 4 ? d[k] - 8 : d[k]);
                        if (second < 0 || second > 31) second = b5[k]; // modes T, H, plan : jamais produits ici
                        base[k] = (b5[k] << 3) | (b5[k] >> 2);
                        base[k + 3] = (second << 3) | (second >> 2);
                    }
                }
                tables[0] = c3 >> 5;
                tables[1] = (c3 >> 2) & 7;
                for (int i = 0; i < 16; i++) {
                    int x = bx * 4 + (i & 3), y = by * 4 + (i >> 2);
                    if (x >= w || y >= h) continue;
                    int px = i & 3, py = i >> 2, j = etcIndex(px, py);
                    int sub = flip ? py >> 1 : px >> 1;
                    int v = (((lo >>> (16 + j)) & 1) << 1) | ((lo >>> j) & 1);
                    int[] tab = COLOR_TABLES[tables[sub]];
                    int mod = (v & 1) == 0 ? tab[0] : tab[1];
                    if (v >= 2) mod = -mod;
                    int aIdx = (int) (al >>> (45 - 3 * j)) & 7;
                    int q = (y * w + x) * 4;
                    rgba.put(q, (byte) clamp(base[sub * 3] + mod));
                    rgba.put(q + 1, (byte) clamp(base[sub * 3 + 1] + mod));
                    rgba.put(q + 2, (byte) clamp(base[sub * 3 + 2] + mod));
                    rgba.put(q + 3, (byte) clamp(aBase + aTab[aIdx] * aMul));
                }
            }
        }
    }
}
