package hammerfest.lwjgl3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import hammerfest.WindowControl;
import org.lwjgl.glfw.GLFW;

/**
 * Taille de la fenêtre sur le bureau (GLFW) : zone de jeu 420 × 544 × N, sortie du plein écran ou de l'agrandissement
 * d'abord (une fenêtre agrandie ignorerait la nouvelle taille), puis centrée par libGDX.
 */
final class Lwjgl3WindowControl implements WindowControl {

    /** Place réservée à la barre de titre et aux bords de la fenêtre. */
    static final int DECORATION_MARGIN = 80;

    @Override
    public int maxScale() {
        float fit = fit(monitor());
        return fit < 1 ? 0 : (int) Math.floor(fit);
    }

    @Override
    public void setScale(int scale) {
        if (scale < 1) return;
        Lwjgl3Window window = ((Lwjgl3Graphics) Gdx.graphics).getWindow();
        if (!Gdx.graphics.isFullscreen() && GLFW.glfwGetWindowAttrib(window.getWindowHandle(), GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE) {
            window.restoreWindow();
        }
        Gdx.graphics.setWindowedMode(Lwjgl3Launcher.GAME_WIDTH * scale, Lwjgl3Launcher.GAME_HEIGHT * scale);
    }

    /** Écran où se trouve la fenêtre (l'écran principal avant sa création). */
    static long monitor() {
        if (Gdx.graphics instanceof Lwjgl3Graphics) {
            com.badlogic.gdx.Graphics.Monitor m = Gdx.graphics.getMonitor();
            if (m instanceof com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics.Lwjgl3Monitor) {
                return ((Lwjgl3Graphics.Lwjgl3Monitor) m).getMonitorHandle();
            }
        }
        return GLFW.glfwGetPrimaryMonitor();
    }

    /**
     * Échelle de la zone de jeu qui tient dans la zone utile de l'écran (hors barre des tâches et bords de la
     * fenêtre) ; 0 si inconnue.
     */
    static float fit(long monitor) {
        if (monitor == 0) return 0;
        int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
        GLFW.glfwGetMonitorWorkarea(monitor, x, y, w, h);
        if (w[0] <= 0 || h[0] <= 0) return 0;
        return Math.min((float) (w[0] - DECORATION_MARGIN) / Lwjgl3Launcher.GAME_WIDTH,
                (float) (h[0] - DECORATION_MARGIN) / Lwjgl3Launcher.GAME_HEIGHT);
    }
}
