package hammerfest;

/**
 * Taille de la fenêtre du jeu, fournie par le lanceur de la plateforme (bureau : GLFW). Sert aux boutons « Fenêtre ×1 /
 * ×2 » des Options : remettre la fenêtre à une taille exacte (affichage net) sans relancer le jeu après un plein écran
 * ou un redimensionnement.
 */
public interface WindowControl {

    /** Plus grande échelle entière (×1, ×2…) de la zone de jeu qui tient dans l'écran de la fenêtre ; 0 = impossible. */
    int maxScale();

    /** Fenêtre (sortie du plein écran ou de l'agrandissement) de la taille exacte de la zone de jeu × {@code scale}. */
    void setScale(int scale);

    /** Plateforme sans fenêtre réglable. */
    WindowControl NONE = new WindowControl() {
        @Override
        public int maxScale() {
            return 0;
        }

        @Override
        public void setScale(int scale) {
        }
    };
}
