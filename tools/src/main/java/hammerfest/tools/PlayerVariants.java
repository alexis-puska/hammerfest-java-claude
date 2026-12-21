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
    static final String SANDETTE = "sandette";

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
                if (name.startsWith(SANDETTE)) addFlower(out);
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
