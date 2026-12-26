package hammerfest.lwjgl3;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import hammerfest.HammerfestGame;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.time.LocalDateTime;

/**
 * Lanceur desktop. Lancé depuis le jar (double-clic sur Hammerfest.jar), la sauvegarde {@code save.json} et
 * l'éventuel journal d'erreur sont écrits à côté du jar ; lancé par Gradle ({@code lwjgl3:run}), dans le
 * dossier de travail ({@code assets/}).
 * <p>Options : {@code --gles} ouvre OpenGL ES au lieu d'OpenGL (Raspberry Pi : textures ETC2 gérées par la carte),
 * {@code --fullscreen} lance en plein écran (borne d'arcade), {@code --borderless} fait de tout plein écran (lancement,
 * F11, Options) une fenêtre sans bords de la taille de l'écran au lieu du plein écran exclusif (Raspberry Pi : écran
 * noir en plein écran exclusif sous X). Le script {@code hammerfest.sh} du paquet Raspberry Pi passe {@code --gles
 * --borderless}, et {@code --fullscreen} sauf avec {@code --fenetre}.</p>
 */
public class Lwjgl3Launcher {

    public static void main(String[] args) {
        java.util.List<String> options = java.util.Arrays.asList(args);
        boolean gles = options.contains("--gles");
        boolean fullscreen = options.contains("--fullscreen");
        boolean borderless = options.contains("--borderless");
        File dir = jarDirectory();
        if (dir != null) System.setProperty(HammerfestGame.SAVE_DIR_PROPERTY, dir.getAbsolutePath());
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> logCrash(dir, e));
        preferHighPerformanceGpu();
        try {
            Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
            config.setTitle("Hammerfest " + hammerfest.Version.NAME);
            if (gles) {
                // OpenGL ES de la bibliothèque du système (Mesa sur Raspberry Pi 4 et 5) : réglage « ANGLE » de libGDX ;
                // le jar Pi (piJar) a Lwjgl3GLES20 de gdx-lwjgl3-angle mais pas son chargeur ANGLE, que libGDX ignore
                // alors ; GLFW ouvre un contexte EGL OpenGL ES 2.0 (3.x en pratique, compatible), lu par lwjgl-opengles.
                // Seulement dans le jar Pi : le jar ordinaire et le paquet Windows n'ont pas ces bibliothèques.
                config.setOpenGLEmulation(Lwjgl3ApplicationConfiguration.GLEmulation.ANGLE_GLES20, 0, 0);
            }
            float scale = windowScale();
            config.setWindowedMode(Math.round(GAME_WIDTH * scale), Math.round(GAME_HEIGHT * scale));
            int[] screen = fullscreen && borderless ? Lwjgl3WindowControl.screenBounds(0) : null;
            if (screen != null) { // fenêtre sans bords qui couvre l'écran principal
                config.setDecorated(false);
                config.setWindowedMode(screen[2], screen[3]);
                config.setWindowPosition(screen[0], screen[1]);
            } else if (fullscreen) {
                config.setFullscreenMode(Lwjgl3ApplicationConfiguration.getDisplayMode());
            }
            config.setResizable(true);
            // tampon de stencil (8 bits) : masques des clips de l'introduction (IntroScreen)
            config.setBackBufferConfig(8, 8, 8, 8, 16, 8, 0);
            // rendu à la fréquence de l'écran (60, 120, 144 Hz…) : la simulation reste à 32 cycles/s et l'image est
            // interpolée entre deux cycles (GameScreen). Synchronisation verticale demandée, et plafond à la fréquence
            // de l'écran : le pilote peut l'ignorer (portable Optimus : 1500 à 3000 images/s, carte graphique à fond)
            config.useVsync(true);
            config.setForegroundFPS(refreshRate());
            // icône de la fenêtre et de la barre des tâches : Igor (assets/icons)
            config.setWindowIcon(com.badlogic.gdx.Files.FileType.Internal,
                    "icons/igor-128.png", "icons/igor-64.png", "icons/igor-32.png", "icons/igor-16.png");
            // touches désignées par leur lettre (A de Sandy…) : disposition du clavier lue par GLFW (AZERTY, QWERTZ…)
            hammerfest.input.Keyboard.layout = new Lwjgl3KeyboardLayout();
            Lwjgl3WindowControl window = new Lwjgl3WindowControl(borderless, screen != null);
            new Lwjgl3Application(new HammerfestGame(new UpnpPortService(), window), config);
        } catch (Throwable e) {
            logCrash(dir, e);
            throw e;
        }
    }

    /** Préférences graphiques par application de Windows (Paramètres > Affichage > Paramètres graphiques). */
    static final String GPU_PREFS_KEY = "HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences";

    /**
     * PC hybride (carte intégrée + carte dédiée) : demande à Windows la carte « Hautes performances » pour
     * Hammerfest.exe (paquet jpackage, la JVM tourne dans ce processus). Windows lit la préférence au démarrage du
     * processus : elle vaut à partir du lancement suivant. Rien n'est écrit si une préférence existe déjà (choix de
     * l'utilisateur, même « Économie d'énergie »), ni pour java.exe / javaw.exe (toutes les applications Java du
     * poste seraient touchées). Les symboles NvOptimusEnablement / AmdPowerXpressRequestHighPerformance ne sont pas
     * possibles : l'exe est le lanceur natif généré par jpackage.
     */
    static void preferHighPerformanceGpu() {
        try {
            if (!System.getProperty("os.name", "").toLowerCase().startsWith("windows")) return;
            String exe = ProcessHandle.current().info().command().orElse(null);
            if (exe == null) return;
            String name = new File(exe).getName().toLowerCase();
            if (name.equals("java.exe") || name.equals("javaw.exe")) return;
            if (runReg("query", GPU_PREFS_KEY, "/v", exe) == 0) return;
            runReg("add", GPU_PREFS_KEY, "/v", exe, "/t", "REG_SZ", "/d", "GpuPreference=2;", "/f");
        } catch (Throwable ignored) {
            // jamais bloquant : le jeu tourne aussi sur la carte intégrée
        }
    }

    /** Lance reg.exe (sans fenêtre de console visible, sortie ignorée) ; code de sortie, -1 si trop long. */
    static int runReg(String... args) throws Exception {
        String[] cmd = new String[args.length + 1];
        cmd[0] = "reg";
        System.arraycopy(args, 0, cmd, 1, args.length);
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
            p.destroy();
            return -1;
        }
        return p.exitValue();
    }

    /** Fréquence de l'écran principal (Hz), 60 si elle est inconnue. */
    static int refreshRate() {
        try {
            int hz = Lwjgl3ApplicationConfiguration.getDisplayMode().refreshRate;
            return hz >= 30 && hz <= 500 ? hz : 60;
        } catch (Throwable e) {
            return 60;
        }
    }

    /** Zone de jeu en pixels du document : 420 × (520 + second bandeau). */
    static final int GAME_WIDTH = hammerfest.render.LevelRenderer.DOC_WIDTH;
    static final int GAME_HEIGHT = hammerfest.render.LevelRenderer.DOC_HEIGHT + hammerfest.screen.GameView.BAND_HEIGHT;
    /** Échelle de la fenêtre au lancement : ×2, la résolution exacte des atlas (export-x2.sh), donc le plus net. */
    static final float WINDOW_SCALE = 2;

    /**
     * ×2 si la fenêtre tient dans la zone utile de l'écran principal (hors barre des tâches) ; sinon la plus grande
     * échelle qui tient, au moins ×1.
     */
    static float windowScale() {
        try {
            Lwjgl3ApplicationConfiguration.getDisplayMode(); // initialise GLFW
            float fit = Lwjgl3WindowControl.fit(org.lwjgl.glfw.GLFW.glfwGetPrimaryMonitor());
            return fit <= 0 ? WINDOW_SCALE : Math.max(1, Math.min(WINDOW_SCALE, fit));
        } catch (Throwable e) {
            return WINDOW_SCALE;
        }
    }

    /** Dossier du jar exécutable, ou null hors d'un jar (lancement par Gradle ou l'IDE). */
    static File jarDirectory() {
        try {
            File f = new File(Lwjgl3Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return f.isFile() && f.getName().toLowerCase().endsWith(".jar") ? f.getParentFile() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Sans console (double-clic), les erreurs sont écrites dans hammerfest-erreur.log. */
    static void logCrash(File dir, Throwable e) {
        File log = new File(dir != null ? dir : new File("."), "hammerfest-erreur.log");
        try (PrintWriter w = new PrintWriter(new FileWriter(log, true))) {
            w.println("=== " + LocalDateTime.now() + " ===");
            e.printStackTrace(w);
        } catch (Exception ignored) {
            // rien d'autre à faire
        }
        e.printStackTrace();
    }
}
