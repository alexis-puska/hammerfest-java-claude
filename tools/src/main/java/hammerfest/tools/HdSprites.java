package hammerfest.tools;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Table des clips exportés en haute résolution, {@code tools/sprites-hd.txt} : lignes « lib id zoom » (# = commentaire),
 * lue par export-hd.sh (export FFDec -zoom) et par {@link PackSprites} (images de build/swf-export/&lt;lib&gt;-hd,
 * {@code Clip.res} = zoom). Pour les clips que le jeu affiche très agrandis.
 */
final class HdSprites {

    /** Chemin de la table : propriété système {@code hammerfest.spritesHd} (tâches Gradle), sinon sprites-hd.txt. */
    static File file() {
        return new File(System.getProperty("hammerfest.spritesHd", "sprites-hd.txt"));
    }

    /** Clips HD de la bibliothèque {@code lib} : identifiant → zoom (texels par pixel Flash). */
    static Map<Integer, Float> read(String lib) {
        return parse(file(), lib);
    }

    static Map<Integer, Float> parse(File f, String lib) {
        Map<Integer, Float> out = new LinkedHashMap<>();
        if (!f.isFile()) return out;
        try {
            for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                int hash = line.indexOf('#');
                String[] t = (hash >= 0 ? line.substring(0, hash) : line).trim().split("\\s+");
                if (t.length < 3 || !t[0].equals(lib)) continue;
                float zoom = Float.parseFloat(t[2]);
                if (zoom <= 0) throw new IllegalArgumentException(f + " : zoom invalide « " + line + " »");
                out.put(Integer.parseInt(t[1]), zoom);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private HdSprites() {
    }
}
