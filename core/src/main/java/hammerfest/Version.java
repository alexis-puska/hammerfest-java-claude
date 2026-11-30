package hammerfest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Numéro de version du jeu : projectVersion de gradle.properties, écrit à la compilation dans la ressource
 * hammerfest/version.txt (tâche core:writeVersion). Affiché sur l'écran titre et dans le titre de la fenêtre ; « dev »
 * si la ressource manque. À distinguer de Net.PROTOCOL_VERSION (compatibilité du jeu en ligne).
 */
public final class Version {

    public static final String NAME = read();

    static String read() {
        try (InputStream in = Version.class.getResourceAsStream("/hammerfest/version.txt")) {
            if (in == null) return "dev";
            String v = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
            return v.isEmpty() ? "dev" : v;
        } catch (IOException e) {
            return "dev";
        }
    }

    private Version() {
    }
}
