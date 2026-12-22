package hammerfest.tools;

import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Variantes du joueur pour les personnages autres qu'Igor : le clip hammer_player est le même, seuls ses clips
 * imbriqués de tête (gotoAndStop(head)) et de costume (gotoAndStop(skin)) changent d'image.
 *
 * <p>Pour chaque variante, écrit {@code <lib>-<variante>.xml} (clips figés sur la tête et le costume du personnage)
 * et affiche les commandes FFDec qui en tirent les images du joueur seulement ({@code -selectid}).</p>
 *
 * <p>Usage : PlayerVariants &lt;anims.xml&gt; &lt;dossierExport&gt; [variante…] (sans variante : toutes)</p>
 */
public final class PlayerVariants {

    /** Nom, tête (Data.HEAD_*), costume (skin) : Sandy (MultiCoop), Igor et Sandy en tenue de foot (Soccer). */
    static final Object[][] VARIANTS = {
            {"igor", 1, 1},
            {"sandy", 10, 2},
            {"soccer1", 1, 3},
            {"soccer2", 10, 4},
            // déguisements d'Igor (touche D) : afro, Cerbère, Piou, Mario, cape de Tuberculoz
            {"head2", 2, 1},
            {"head3", 3, 1},
            {"head4", 4, 1},
            {"head5", 5, 1},
            {"head6", 6, 1},
            // avec le collier de Poils de Chourou (objet 99) ; les autres variantes le cachent
            {"igor-chourou", 1, 1},
            {"sandy-chourou", 10, 2},
            {"head2-chourou", 2, 1},
            {"head3-chourou", 3, 1},
            {"head4-chourou", 4, 1},
            {"head5-chourou", 5, 1},
            {"head6-chourou", 6, 1},
            // sans arme (rayon qui interdit les bombes) : écharpe grise et cadenas (image 11 des clips 436 / 477)
            {"igor-lock", 1, 1, 11},
            {"sandy-lock", 10, 2, 11},
            {"head2-lock", 2, 1, 11},
            {"head3-lock", 3, 1, 11},
            {"head4-lock", 4, 1, 11},
            {"head5-lock", 5, 1, 11},
            {"head6-lock", 6, 1, 11},
            // SoccerFest : couronne du buteur (9 Igor, 12 Sandy), tête basse contre son camp (8, 11)
            {"soccer1-crown", 9, 3},
            {"soccer1-lose", 8, 3},
            {"soccer2-crown", 12, 4},
            {"soccer2-lose", 11, 4},
            // coop en ligne à 3 et 4 joueurs : Igorette (chapeau 7 du SWF, jamais utilisé par l'original) et Sandette
            // (chapeau de Sandy et fleur d'Igorette, ajoutée par addFlower)
            {"igorette", 7, 1},
            {"igorette-chourou", 7, 1},
            {"igorette-lock", 7, 1, 11},
            {"sandette", 10, 2},
            {"sandette-chourou", 10, 2},
            {"sandette-lock", 10, 2, 11},
    };

    /** Clip des chapeaux du joueur (gotoAndStop(head)) et forme du chapeau d'Igorette (cône et fleur, image 7). */
    static final int HAT_CLIP = 429, IGORETTE_HAT = 423;
    /** Forme ajoutée aux variantes Sandette : la fleur seule, copiée du chapeau d'Igorette (identifiant libre du SWF). */
    static final int FLOWER_SHAPE = 9001;
    /** Position de la fleur sur la capuche de Sandy (twips, 20 par pixel) : en haut, vers l'arrière, hors du visage. */
    static final int FLOWER_X = 50, FLOWER_Y = -100;
    static final String SANDETTE = "sandette", IGORETTE = "igorette";
    /** Capuche de Sandy (image 10 du clip des chapeaux) : bleu très clair pour Sandette. */
    static final int SANDY_HOOD = 426;

    /** Collier de Poils de Chourou : clip dont le script fait _visible = _parent._parent.fl_chourou. */
    static final int CHOUROU_CLIP = 483;
    /**
     * Carotte d'Igor (famille 108 ou objet 102) : clip dont le script fait _visible = _parent._parent.fl_carot,
     * gardée seulement dans les variantes {@code <v>-carot} (une par entrée de {@link #VARIANTS}).
     */
    static final int CAROT_CLIP = 479;
    static final String CAROT = "-carot";

    static final String SYMBOL = "hammer_player";

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: PlayerVariants <anims.xml> <dossierExport> [variante...]");
            System.exit(2);
        }
        Path xml = Path.of(args[0]);
        Path dir = Path.of(args[1]);
        Set<String> only = new java.util.HashSet<>(java.util.Arrays.asList(args).subList(2, args.length));
        SwfLayout layout = new SwfLayout();
        try (InputStream in = new FileInputStream(xml.toFile())) {
            layout.parse(in);
        }
        Set<Integer> ids = layout.clipsOf(SYMBOL);
        // corps d'Igorette : formes du joueur, sauf celles du clip des chapeaux (cône doré et fleur gardés)
        Set<Integer> body = layout.shapesUnder(ids, Set.of(HAT_CLIP));
        StringJoiner sel = new StringJoiner(",");
        for (int id : ids) sel.add(String.valueOf(id));

        System.out.println("Commandes FFDec (depuis la racine du projet) :");
        for (Object[] v : VARIANTS) {
            if (!only.isEmpty() && !only.contains((String) v[0])) continue;
            Map<Integer, Integer> frames = layout.frozenFrames((Integer) v[1], (Integer) v[2], v.length > 3 ? (Integer) v[3] : 1);
            for (String name : new String[] {(String) v[0], v[0] + CAROT}) {
                Set<Integer> hidden = new java.util.TreeSet<>();
                if (!name.contains("-chourou")) hidden.add(CHOUROU_CLIP);
                if (!name.endsWith(CAROT)) hidden.add(CAROT_CLIP);
                Path out = dir.resolve("anims-" + name + ".xml");
                FreezeNested.rewrite(xml, out, frames, hidden);
                if (name.startsWith(SANDETTE)) {
                    addFlower(out);
                    recolor(out, Set.of(SANDY_HOOD), PlayerVariants::lightBlue);
                }
                if (name.startsWith(IGORETTE)) recolor(out, body, PlayerVariants::rosy);
                String swf = "build/swf-export/_anims-" + name + ".swf";
                System.out.println("java -jar .tools/ffdec/ffdec-cli.jar -xml2swf build/swf-export/anims-" + name + ".xml " + swf
                        + " && java -jar .tools/ffdec/ffdec-cli.jar -selectid " + sel
                        + " -format sprite:png -export sprite build/swf-export/anims-" + name + " " + swf);
            }
        }
    }

    /**
     * Sandette : ajoute la fleur d'Igorette au chapeau de Sandy, en vectoriel. La forme du chapeau d'Igorette dessine
     * d'abord le cône (4 couleurs dorées), puis la fleur avec de nouveaux styles (contour, rose, blanc, jaunes) : la
     * fleur seule est une copie de cette forme sans les tracés d'avant le premier changement de styles. Elle est
     * placée au-dessus du chapeau (profondeur 3, comme dans l'image 7) dans le clip des chapeaux, figé sur l'image 10.
     */
    static void addFlower(Path file) throws Exception {
        List<String> in = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<String> out = new ArrayList<>(in.size() + 400);
        String shapeStart = "<item type=\"DefineShape2Tag\" forceWriteAsLong=\"true\" shapeId=\"" + IGORETTE_HAT + "\">";
        String hatStart = "spriteId=\"" + HAT_CLIP + "\">";
        int shapes = 0, places = 0;
        for (int i = 0; i < in.size(); i++) {
            String line = in.get(i);
            if (line.trim().equals(shapeStart)) {
                String indent = line.substring(0, line.indexOf('<'));
                int end = i;
                while (!in.get(end).equals(indent + "</item>")) end++;
                for (int k = i; k <= end; k++) out.add(in.get(k)); // forme d'origine, inchangée
                boolean records = false, skipping = false;
                for (int k = i; k <= end; k++) { // copie : la fleur seule
                    String l = in.get(k);
                    if (k == i) l = l.replace("shapeId=\"" + IGORETTE_HAT + "\"", "shapeId=\"" + FLOWER_SHAPE + "\"");
                    if (l.trim().equals("<shapeRecords>")) {
                        records = true;
                        skipping = true;
                    } else if (records && skipping && l.contains("stateNewStyles=\"true\"")) {
                        skipping = false;
                    } else if (records && skipping) {
                        continue; // tracés du cône
                    }
                    out.add(l);
                }
                if (skipping) throw new IllegalStateException("fleur introuvable dans la forme " + IGORETTE_HAT);
                shapes++;
                i = end;
                continue;
            }
            out.add(line);
            if (line.contains("type=\"DefineSpriteTag\"") && line.endsWith(hatStart)) {
                String indent = line.substring(0, line.indexOf('<')) + "    ";
                int k = i + 1;
                while (!in.get(k).contains("type=\"ShowFrameTag\"")) out.add(in.get(k++));
                out.add(indent + "<item type=\"PlaceObject2Tag\" characterId=\"" + FLOWER_SHAPE + "\" depth=\"3\" forceWriteAsLong=\"false\""
                        + " placeFlagHasCharacter=\"true\" placeFlagHasClipActions=\"false\" placeFlagHasClipDepth=\"false\""
                        + " placeFlagHasColorTransform=\"false\" placeFlagHasMatrix=\"true\" placeFlagHasName=\"false\""
                        + " placeFlagHasRatio=\"false\" placeFlagMove=\"false\">");
                out.add(indent + "  <matrix type=\"MATRIX\" hasRotate=\"false\" hasScale=\"false\" nRotateBits=\"0\" nScaleBits=\"0\""
                        + " nTranslateBits=\"" + translateBits(FLOWER_X, FLOWER_Y) + "\" translateX=\"" + FLOWER_X + "\" translateY=\"" + FLOWER_Y + "\"/>");
                out.add(indent + "</item>");
                places++;
                i = k - 1;
            }
        }
        if (shapes != 1 || places != 1) {
            throw new IllegalStateException(file + " : forme " + IGORETTE_HAT + " trouvée " + shapes + " fois, clip " + HAT_CLIP + " " + places + " fois");
        }
        Files.write(file, out, StandardCharsets.UTF_8);
    }

    private static final java.util.regex.Pattern COLOR = java.util.regex.Pattern.compile(
            "blue=\"(\\d+)\" green=\"(\\d+)\" red=\"(\\d+)\"");

    /**
     * Change les couleurs (remplissages, contours, dégradés) des formes {@code shapes} du XML ; {@code map} reçoit et
     * rend une couleur 0xRRGGBB. Renvoie le nombre de couleurs changées (erreur si aucune forme trouvée).
     */
    static int recolor(Path file, Set<Integer> shapes, java.util.function.IntUnaryOperator map) throws Exception {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        java.util.regex.Pattern start = java.util.regex.Pattern.compile("<item type=\"DefineShape\\d*Tag\" [^>]*shapeId=\"(\\d+)\">");
        String end = null;
        int found = 0, changed = 0;
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if (end == null) {
                java.util.regex.Matcher m = start.matcher(l.trim());
                if (m.matches() && shapes.contains(Integer.parseInt(m.group(1)))) {
                    end = l.substring(0, l.indexOf('<')) + "</item>";
                    found++;
                }
                continue;
            }
            if (l.equals(end)) {
                end = null;
                continue;
            }
            if (!l.contains("<color ")) continue;
            java.util.regex.Matcher c = COLOR.matcher(l);
            StringBuilder sb = new StringBuilder();
            while (c.find()) {
                int rgb = Integer.parseInt(c.group(3)) << 16 | Integer.parseInt(c.group(2)) << 8 | Integer.parseInt(c.group(1));
                int to = map.applyAsInt(rgb);
                if (to != rgb) changed++;
                c.appendReplacement(sb, "blue=\"" + (to & 0xff) + "\" green=\"" + (to >> 8 & 0xff) + "\" red=\"" + (to >> 16 & 0xff) + "\"");
            }
            c.appendTail(sb);
            lines.set(i, sb.toString());
        }
        if (found == 0) throw new IllegalStateException(file + " : aucune des formes " + shapes);
        Files.write(file, lines, StandardCharsets.UTF_8);
        return changed;
    }

    /** Igorette : blancs et gris clairs du corps (couleurs sans teinte) tirés vers le rose. */
    static int rosy(int rgb) {
        int r = rgb >> 16 & 0xff, g = rgb >> 8 & 0xff, b = rgb & 0xff;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        if (max - min > 24 || max < 130) return rgb; // couleurs franches (yeux, joues, écharpe, carotte) et contours gardés
        return r << 16 | Math.round(g * ROSY_G) << 8 | Math.round(b * ROSY_B);
    }

    /** Rose moyen (choisi après le test en ligne : le rose pâle se distinguait mal du blanc d'Igor). */
    static final float ROSY_G = 0.72f, ROSY_B = 0.84f;

    /**
     * Sandette : rouges et orangés de la capuche (teinte 345° à 25°) passés au bleu très clair (195°), éclaircis
     * (clarté rapprochée du blanc de {@link #BLUE_LIGHTEN}) : bien distincte de la capuche rouge de Sandy.
     */
    static int lightBlue(int rgb) {
        float[] hsl = hsl(rgb);
        if (hsl[1] < 0.35f || (hsl[0] > 25 && hsl[0] < 345)) return rgb;
        return rgbOf(BLUE_HUE, hsl[1], hsl[2] * (1 - BLUE_LIGHTEN) + BLUE_LIGHTEN);
    }

    static final float BLUE_HUE = 195, BLUE_LIGHTEN = 0.45f;

    static float[] hsl(int rgb) {
        float r = (rgb >> 16 & 0xff) / 255f, g = (rgb >> 8 & 0xff) / 255f, b = (rgb & 0xff) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), l = (max + min) / 2, d = max - min;
        if (d == 0) return new float[] {0, 0, l};
        float s = d / (1 - Math.abs(2 * l - 1));
        float h = max == r ? 60 * (((g - b) / d) % 6) : max == g ? 60 * ((b - r) / d + 2) : 60 * ((r - g) / d + 4);
        return new float[] {h < 0 ? h + 360 : h, s, l};
    }

    static int rgbOf(float h, float s, float l) {
        float c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = l - c / 2;
        float[] p = h < 60 ? new float[] {c, x, 0} : h < 120 ? new float[] {x, c, 0} : h < 180 ? new float[] {0, c, x}
                : h < 240 ? new float[] {0, x, c} : h < 300 ? new float[] {x, 0, c} : new float[] {c, 0, x};
        int r = Math.round((p[0] + m) * 255), g = Math.round((p[1] + m) * 255), b = Math.round((p[2] + m) * 255);
        return Math.max(0, Math.min(255, r)) << 16 | Math.max(0, Math.min(255, g)) << 8 | Math.max(0, Math.min(255, b));
    }

    /** Bits signés nécessaires pour écrire les deux translations d'une matrice SWF. */
    static int translateBits(int x, int y) {
        int bits = 0;
        for (int v : new int[] {x, y}) {
            if (v != 0) bits = Math.max(bits, 33 - Integer.numberOfLeadingZeros(Math.abs(v)));
        }
        return bits;
    }

    private PlayerVariants() {
    }
}
