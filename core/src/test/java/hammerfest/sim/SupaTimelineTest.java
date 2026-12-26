package hammerfest.sim;

import hammerfest.sim.entity.Supa;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Super-objets dont le clip joue sa timeline tout seul (nuage du Tournelune…) : l'image avance en boucle ; le gros
 * cristal reste sur l'image de son rang (gotoAndStop).
 */
class SupaTimelineTest {

    @Test
    void smokePlaysItsTimeline() {
        Game g = ScriptEngineTest.game("");
        Supa.Smoke smoke = Supa.Smoke.attach(g);
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            GameTest.run(g, 1, 0);
            assertTrue(smoke.subFrame >= 1 && smoke.subFrame <= smoke.subTotal());
            seen.add(smoke.subFrame);
        }
        // 40 images/s du clip sur 32 cycles/s : une image sur cinq sautée à chaque cycle (rendu interpolé entre deux)
        assertTrue(seen.size() >= smoke.subTotal() * 4 / 5, "images jouées en boucle : " + seen);
    }

    @Test
    void supaItemStaysOnItsFrame() {
        Game g = ScriptEngineTest.game("");
        Supa.SupaItem item = Supa.SupaItem.attach(g, 3);
        for (int i = 0; i < 10; i++) {
            GameTest.run(g, 1, 0);
            if (item.fl_kill) break;
            assertEquals(4, item.subFrame);
        }
    }
}
