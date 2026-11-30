package hammerfest.data;

import hammerfest.json.Jsons;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tailles de collision (_width / _height du clip affiché, SpriteLibrary.clipSize) mesurées sur le SWF d'origine :
 * Igor immobile 27-33 × 37-38 px, fraise qui marche 35-41 × 34-44, scie 47 × 47, Igor assommé avec ses étoiles.
 */
class ClipSizeTest {

    static SpriteLibrary anims;

    @BeforeAll
    static void load() throws Exception {
        anims = Jsons.read(new String(Files.readAllBytes(Path.of("sprites/anims.json")), StandardCharsets.UTF_8),
                SpriteLibrary.class);
    }

    static double[] size(String linkage, int anim, int sub) {
        double[] out = new double[2];
        assertTrue(anims.clipSize(linkage, anim, sub, 1, 1, 0, out), linkage + " : taille connue");
        return out;
    }

    @Test
    void igorStandingIsWiderAndTallerThanTheOldFixedBox() {
        for (int sub = 1; sub <= 28; sub++) {
            double[] s = size("hammer_player", 0, sub);
            assertTrue(s[0] >= 26 && s[0] <= 34, "Igor immobile, image " + sub + " : largeur " + s[0]);
            assertTrue(s[1] >= 36 && s[1] <= 39, "Igor immobile, image " + sub + " : hauteur " + s[1]);
        }
    }

    @Test
    void sizesFollowTheShownImage() {
        double[] walk = size("hammer_bad_fraise", 0, 1);
        assertTrue(walk[0] >= 34 && walk[0] <= 42, "fraise : " + walk[0]);
        double[] saw = size("hammer_bad_saw", 0, 1);
        assertEquals(47, saw[0], 1.5, "scie");
        assertEquals(47, saw[1], 1.5, "scie");
        double[] kick = size("hammer_player", 6, 4); // coup de pied : la jambe tendue élargit Igor
        double[] stand = size("hammer_player", 0, 1);
        assertTrue(kick[0] > stand[0] + 5, "coup de pied " + kick[0] + " contre " + stand[0]);
        double[] knock = size("hammer_bad_pomme", 3, 1); // assommée : les étoiles comptent
        assertTrue(knock[1] > size("hammer_bad_pomme", 0, 1)[1], "pomme assommée plus haute (étoiles)");
    }

    @Test
    void subClipDeformationChangesTheSize() {
        double[] base = size("hammer_bad_crawler", 0, 1);
        double[] out = new double[2];
        assertTrue(anims.clipSize("hammer_bad_crawler", 0, 1, 3, 1, 0, out)); // sub._xscale = 300 (tir du blob)
        assertEquals(base[0] * 3, out[0], 0.5);
        assertEquals(base[1], out[1], 0.5);
    }

    @Test
    void unknownClipHasNoSize() {
        assertFalse(anims.clipSize("hammer_inconnu", 0, 1, 1, 1, 0, new double[2]));
    }
}
