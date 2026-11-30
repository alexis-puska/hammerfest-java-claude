package hammerfest.data;

import java.util.Map;
import java.util.TreeMap;

/**
 * Index des images agrandies par IA ({@code assets/images/hd/hd.json}), écrit par {@code tools/UpscaleGfx} : fonds
 * du clip {@code hammer_bg} et dalles, que le SWF d'origine ne contient qu'en bitmap à leur taille d'affichage.
 * Fichiers : {@code images/hd/bg/<image>.png} (partie visible de l'image n du clip) et
 * {@code images/hd/tiles/tile_NN.png}, {@code end_NN.png}.
 */
public class HdImages {

    /** Texels par pixel Flash des images agrandies. */
    public float res = 2;

    /** Image du clip hammer_bg (1..n) → cadre de sa partie visible. */
    public Map<Integer, Rect> backgrounds = new TreeMap<>();

    /** Cadre en pixels Flash, dans le repère du clip (y vers le bas). */
    public static class Rect {
        public float x;
        public float y;
        public float w;
        public float h;
    }
}
