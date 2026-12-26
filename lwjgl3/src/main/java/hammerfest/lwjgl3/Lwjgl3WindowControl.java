package hammerfest.lwjgl3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import hammerfest.WindowControl;
import org.lwjgl.glfw.GLFW;

/**
 * Fenêtre sur le bureau (GLFW). Taille : zone de jeu 420 × 544 × N, sortie du plein écran ou de l'agrandissement
 * d'abord (une fenêtre agrandie ignorerait la nouvelle taille), puis centrée par libGDX. Plein écran exclusif à la
 * résolution du bureau (l'écran ne change pas de mode), avec retour à la fenêtre d'avant ; ou, avec
 * {@code --borderless} (Raspberry Pi), fenêtre sans bords de la taille de l'écran.
 */
final class Lwjgl3WindowControl implements WindowControl {

    /** Place réservée à la barre de titre et aux bords de la fenêtre. */
    static final int DECORATION_MARGIN = 80;

    /** Plein écran = fenêtre sans bords qui couvre l'écran (jamais le plein écran exclusif). */
    private final boolean borderless;
    /** Fenêtre sans bords en cours (mode {@link #borderless}). */
    private boolean borderlessOn;
    /** Fenêtre d'avant le plein écran ; largeur 0 si le jeu a été lancé en plein écran (--fullscreen). */
    private int windowedWidth, windowedHeight, windowedX, windowedY;
    private boolean wasMaximized;

    Lwjgl3WindowControl(boolean borderless, boolean startFullscreen) {
        this.borderless = borderless;
        this.borderlessOn = borderless && startFullscreen;
    }

    @Override
    public boolean canFullscreen() {
        return true;
    }

    @Override
    public boolean isFullscreen() {
        return borderless ? borderlessOn : Gdx.graphics.isFullscreen();
    }

    @Override
    public void setFullscreen(boolean on) {
        if (on == isFullscreen()) return;
        Lwjgl3Window window = ((Lwjgl3Graphics) Gdx.graphics).getWindow();
        long handle = window.getWindowHandle();
        if (on) {
            // fenêtre agrandie : rétablie d'abord, pour retenir sa vraie taille et sa position
            wasMaximized = isMaximized(window);
            if (wasMaximized) window.restoreWindow();
            int[] w = new int[1], h = new int[1];
            GLFW.glfwGetWindowSize(handle, w, h);
            windowedWidth = w[0];
            windowedHeight = h[0];
            GLFW.glfwGetWindowPos(handle, w, h);
            windowedX = w[0];
            windowedY = h[0];
            if (borderless) {
                int[] s = screenBounds(monitor());
                if (s == null) return;
                GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
                GLFW.glfwSetWindowPos(handle, s[0], s[1]);
                GLFW.glfwSetWindowSize(handle, s[2], s[3]);
                borderlessOn = true;
            } else {
                Gdx.graphics.setFullscreenMode(Gdx.graphics.getDisplayMode(Gdx.graphics.getMonitor()));
            }
            return;
        }
        if (borderless) leaveBorderless(handle);
        if (windowedWidth > 0) {
            Gdx.graphics.setWindowedMode(windowedWidth, windowedHeight);
            if (borderless) GLFW.glfwSetWindowPos(handle, windowedX, windowedY);
            if (wasMaximized) window.maximizeWindow();
        } else {
            float scale = Lwjgl3Launcher.windowScale();
            Gdx.graphics.setWindowedMode(Math.round(Lwjgl3Launcher.GAME_WIDTH * scale),
                    Math.round(Lwjgl3Launcher.GAME_HEIGHT * scale));
        }
    }

    /** Fenêtre sans bords : bords rendus, avant tout changement de taille. */
    private void leaveBorderless(long handle) {
        if (!borderlessOn) return;
        GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
        borderlessOn = false;
    }

    /**
     * Position et taille ({x, y, largeur, hauteur}) de l'écran {@code monitor} à sa résolution actuelle (0 = écran
     * principal) ; null si inconnues.
     */
    static int[] screenBounds(long monitor) {
        try {
            Lwjgl3ApplicationConfiguration.getDisplayMode(); // initialise GLFW
            long m = monitor != 0 ? monitor : GLFW.glfwGetPrimaryMonitor();
            if (m == 0) return null;
            org.lwjgl.glfw.GLFWVidMode mode = GLFW.glfwGetVideoMode(m);
            if (mode == null || mode.width() <= 0 || mode.height() <= 0) return null;
            int[] x = new int[1], y = new int[1];
            GLFW.glfwGetMonitorPos(m, x, y);
            return new int[]{x[0], y[0], mode.width(), mode.height()};
        } catch (Throwable e) {
            return null;
        }
    }

    private static boolean isMaximized(Lwjgl3Window window) {
        return GLFW.glfwGetWindowAttrib(window.getWindowHandle(), GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_TRUE;
    }

    @Override
    public int maxScale() {
        float fit = fit(monitor());
        return fit < 1 ? 0 : (int) Math.floor(fit);
    }

    @Override
    public void setScale(int scale) {
        if (scale < 1) return;
        Lwjgl3Window window = ((Lwjgl3Graphics) Gdx.graphics).getWindow();
        if (borderless) leaveBorderless(window.getWindowHandle());
        if (!Gdx.graphics.isFullscreen() && isMaximized(window)) {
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
