package hammerfest.render;

import hammerfest.data.SpriteLibrary;
import hammerfest.json.Jsons;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Couches jouées une seule fois : elles commencent à l'image où l'animation les pose, pas à la naissance de l'entité. */
class PlayOnceLayerTest {

    static SpriteLibrary anims;

    @BeforeAll
    static void load() throws Exception {
        anims = Jsons.read(new String(Files.readAllBytes(Path.of("sprites/anims.json")), StandardCharsets.UTF_8),
                SpriteLibrary.class);
    }

    /** Image (1..n) de la couche {@code layerId} à l'image {@code n} (1..n) de l'état {@code anim} du symbole. */
    static int shown(String linkage, int anim, int n, int layerId) {
        SpriteLibrary.Clip image = anims.clips.get(anims.clips.get(anims.symbols.get(linkage)).subs.get(anim).id);
        for (SpriteLibrary.Placement p : image.layers.get(n - 1)) {
            if (p.id != layerId) continue;
            SpriteLibrary.Clip layer = anims.clips.get(layerId);
            int age = Sprites.layerAge(image, n - 1, p, layer);
            return age < 0 ? -1 : Sprites.clipFrame(layer, age);
        }
        return fail("couche " + layerId + " absente de l'image " + n);
    }

    @Test
    void bossSparksConvergeWhileItAppears() {
        for (int n = 68; n <= 98; n++) assertEquals(n - 67, shown("hammer_boss_human", 7, n, 2372), "image " + n);
    }

    @Test
    void idleIgorSpins() {
        for (int n = 42; n <= 46; n++) assertEquals(n - 41, shown("hammer_player", 9, n, 607), "image " + n);
    }

    /** Couches en boucle (étoiles, larmes…) et couches encore là à la dernière image : toujours sur l'horloge. */
    @Test
    void otherLayersKeepFollowingTheClock() {
        int checked = 0;
        for (SpriteLibrary.Clip image : anims.clips.values()) {
            if (image.layers == null) continue;
            for (int i = 0; i < image.layers.size(); i++) {
                List<SpriteLibrary.Placement> layers = image.layers.get(i);
                if (layers == null) continue;
                for (SpriteLibrary.Placement p : layers) {
                    SpriteLibrary.Clip layer = anims.clips.get(p.id);
                    if (layer == null || layer.stopFrame > 1) continue;
                    assertEquals(-1, Sprites.layerAge(image, i, p, layer));
                    checked++;
                }
            }
        }
        assertTrue(checked > 0);
    }

    /** Abricot qui réfléchit : la grimace suit l'âge de l'état, même longtemps après l'apparition. */
    @Test
    void apricotFaceStartsWithItsState() {
        SpriteLibrary.Clip face = anims.clips.get(1911);
        Sprites s = new Sprites();
        s.animClock = 5000;
        s.stateClock = 0;
        assertEquals(1, s.loopFrame(face));
        s.stateClock = 100;
        assertEquals(5, s.loopFrame(face));
        s.stateClock = -1;
        assertEquals(5, s.loopFrame(face), "sans état : horloge de l'entité");
    }
}
