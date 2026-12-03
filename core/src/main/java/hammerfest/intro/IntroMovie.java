package hammerfest.intro;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Un SWF de l'introduction (intro.swf, introDesert.swf) réduit à ce que le portage rejoue : timelines des clips
 * (placements, déplacements et retraits par profondeur, image par image), formes (images de l'atlas {@code intro}),
 * champs de texte, zone du bouton et clips exportés. Écrit par {@code tools:packIntro} depuis l'export FFDec
 * ({@code export-intro.sh}) ; le code ActionScript des SWF est porté à la main dans {@link IntroScripts}.
 *
 * <p>Coordonnées en pixels Flash (twips / 20).</p>
 */
public class IntroMovie {

    /** Taille de la scène (px). */
    public int width, height;
    public float fps = 40;
    /** Formes (DefineShape, DefineMorphShape à son état de départ) par identifiant. */
    public Map<Integer, Shape> shapes = new HashMap<>();
    /** Clips (DefineSprite) par identifiant ; 0 = timeline principale. */
    public Map<Integer, Sprite> sprites = new HashMap<>();
    public Map<Integer, Text> texts = new HashMap<>();
    /** Boutons : zone cliquable (état « hit ») ; rien n'est dessiné. */
    public Map<Integer, Button> buttons = new HashMap<>();
    /** Clips exportés (attachMovie) : nom → identifiant. */
    public Map<String, Integer> exports = new HashMap<>();

    /** Forme : coin haut gauche de son cadre et taille (px), image {@code region} de l'atlas. */
    public static class Shape {
        public float x, y, w, h;
        public String region;
    }

    public static class Sprite {
        public int frameCount;
        /** Opérations de chaque image (indice 0 = image 1). */
        public List<List<Op>> frames = new ArrayList<>();
        /** Étiquettes : nom → image (1..n). */
        public Map<String, Integer> labels = new HashMap<>();
    }

    /** PlaceObject2 / RemoveObject2 d'une image. */
    public static class Op {
        public static final int PLACE = 0, MOVE = 1, REMOVE = 2;
        public int kind;
        public int depth;
        /** Caractère placé (PLACE, ou MOVE qui change de caractère), null sinon. */
        public Integer ch;
        /** Matrice Flash a, b, c, d, tx, ty (null : inchangée). */
        public float[] m;
        /** Transformation de couleur : multiplicateurs r, g, b, a (1 = inchangé) puis ajouts r, g, b, a (0..255). */
        public float[] cx;
        public String name;
        /** Masque : profondeur jusqu'à laquelle ce caractère découpe les suivants, null sinon. */
        public Integer clipDepth;
    }

    /** DefineEditText : cadre (px), police (taille px), couleur 0xRRGGBB, alignement (0 gauche, 1 droite, 2 centré). */
    public static class Text {
        public float x, y, w, h;
        public float size;
        public int color;
        public int align;
        public boolean multiline;
        public String variable;
        public String initialText;
    }

    public static class Button {
        public float x, y, w, h;
    }
}
