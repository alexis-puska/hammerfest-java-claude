package hammerfest.input;

import com.badlogic.gdx.Input;

/**
 * Touches désignées par une lettre (A, D, G, R, F de Sandy, P, C, D du joueur 1), comme dans le jeu d'origine : Flash
 * donnait le code de la lettre marquée sur la touche, selon la disposition du clavier. libGDX donne au contraire la
 * position physique sur un clavier QWERTY ({@code Input.Keys.A} = touche Q d'un AZERTY) : le lanceur de la plateforme
 * (bureau : GLFW) fournit la touche qui tape chaque lettre ({@link #layout}), relue par {@link #refresh} à l'ouverture
 * d'une partie (disposition changée entre-temps).
 */
public final class Keyboard {

    /** Disposition du clavier, fournie par le lanceur de la plateforme. */
    public interface Layout {
        /** Code libGDX de la touche qui tape cette lettre minuscule ; -1 si inconnue. */
        int keyFor(char letter);
    }

    /** Sans disposition connue : positions QWERTY de libGDX. */
    public static Layout layout = letter -> -1;

    /** Code libGDX de chaque lettre a..z (Input.Keys.A..Z se suivent). */
    private static final int[] LETTERS = new int[26];

    static {
        for (int i = 0; i < 26; i++) LETTERS[i] = Input.Keys.A + i;
    }

    private Keyboard() {
    }

    /** Relit la disposition du clavier (à l'ouverture d'une partie). */
    public static void refresh() {
        for (int i = 0; i < 26; i++) {
            int k;
            try {
                k = layout.keyFor((char) ('a' + i));
            } catch (RuntimeException e) {
                k = -1; // plateforme sans disposition lisible : position QWERTY
            }
            LETTERS[i] = k > 0 ? k : Input.Keys.A + i;
        }
    }

    /** Code libGDX de la touche qui tape cette lettre (AZERTY : 'a' -> Input.Keys.Q). */
    public static int letter(char c) {
        return LETTERS[Character.toLowerCase(c) - 'a'];
    }
}
