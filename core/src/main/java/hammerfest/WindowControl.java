package hammerfest;

/**
 * Fenêtre du jeu, fournie par le lanceur de la plateforme (bureau : GLFW) : plein écran (touche F11, Options) et boutons
 * « Fenêtre ×1 / ×2 » des Options, qui remettent la fenêtre à une taille exacte (affichage net) sans relancer le jeu
 * après un plein écran ou un redimensionnement.
 */
public interface WindowControl {

    /** Plus grande échelle entière (×1, ×2…) de la zone de jeu qui tient dans l'écran de la fenêtre ; 0 = impossible. */
    int maxScale();

    /** Fenêtre (sortie du plein écran ou de l'agrandissement) de la taille exacte de la zone de jeu × {@code scale}. */
    void setScale(int scale);

    /** La plateforme sait passer du plein écran à la fenêtre. */
    boolean canFullscreen();

    boolean isFullscreen();

    /**
     * Plein écran exclusif sur l'écran où se trouve la fenêtre, à la résolution du bureau ; ou retour à la fenêtre
     * d'avant (taille, position, agrandissement). À appeler hors du rendu ({@link HammerfestGame#setFullscreen}) :
     * libGDX redessine le jeu pendant le changement de taille.
     */
    void setFullscreen(boolean on);

    /** Plateforme sans fenêtre réglable. */
    WindowControl NONE = new WindowControl() {
        @Override
        public int maxScale() {
            return 0;
        }

        @Override
        public void setScale(int scale) {
        }

        @Override
        public boolean canFullscreen() {
            return false;
        }

        @Override
        public boolean isFullscreen() {
            return false;
        }

        @Override
        public void setFullscreen(boolean on) {
        }
    };
}
