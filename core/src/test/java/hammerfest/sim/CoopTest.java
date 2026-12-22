package hammerfest.sim;

import hammerfest.data.LevelData;
import hammerfest.data.LevelSet;
import hammerfest.sim.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CoopTest {

    static Game game(Set<String> options) {
        return game(options, 2);
    }

    static Game game(Set<String> options, int players) {
        LevelSet set = new LevelSet("test");
        set.levels.add(GameTest.level(15, 3, 14));
        set.levels.add(GameTest.level(15, 3, 14));
        Game g = new Game(set, FrameSource.DEFAULT, 4L, Set.of(102, 103, 104), options);
        g.start(0, players);
        GameTest.run(g, 40, 0);
        return g;
    }

    @Test
    void twoPlayersWithTheirOwnControls() {
        Game g = game(Set.of());
        assertTrue(g.fl_multi);
        Player igor = g.players().get(0), sandy = g.players().get(1);
        assertEquals(Const.HEAD_SANDY, sandy.head);
        assertEquals("Sandy", sandy.name);
        assertEquals(2, igor.lives, "vies divisées par deux (4 → 2)");
        assertTrue(sandy.x > igor.x, "Sandy part à droite");
        double ix = igor.x, sx = sandy.x;
        for (int i = 0; i < 20; i++) {
            g.tick(new InputFrame(g.cycle, 0), new InputFrame(g.cycle, InputFrame.LEFT));
        }
        assertEquals(ix, igor.x, 1e-6, "Igor immobile");
        assertTrue(sandy.x < sx, "Sandy va à gauche avec ses propres touches");
    }

    @Test
    void gameEndsWhenOnePlayerHasNoLivesUnlessLifeSharing() {
        Game g = game(Set.of());
        Player igor = g.players().get(0);
        igor.lives = 0;
        igor.killPlayer();
        assertTrue(g.fl_gameOver, "sans partage de vies : fin de partie");

        Game shared = game(Set.of("lifesharing"));
        Player i2 = shared.players().get(0), s2 = shared.players().get(1);
        i2.lives = 0;
        int sandyLives = s2.lives;
        i2.killPlayer();
        assertFalse(shared.fl_gameOver, "partage : Igor prend une vie à Sandy");
        assertEquals(sandyLives - 1, s2.lives);
    }

    /** Coop en ligne à 4 : Igor, Sandy, Igorette, Sandette ; Igorette part avec Igor, Sandette avec Sandy. */
    @Test
    void fourPlayersAreIgorSandyIgoretteSandette() {
        Game g = game(Set.of(), 4);
        assertEquals(4, g.players().size());
        Player igor = g.players().get(0), sandy = g.players().get(1), igorette = g.players().get(2), sandette = g.players().get(3);
        assertEquals("Sandy", sandy.name);
        assertEquals("Igorette", igorette.name);
        assertEquals(1, igorette.skin);
        assertEquals(Const.HEAD_IGORETTE, igorette.head);
        assertEquals("Sandette", sandette.name);
        assertEquals(2, sandette.skin);
        assertEquals(Const.HEAD_SANDETTE, sandette.head);
        assertEquals(igor.x + 2 * Const.CASE_WIDTH, igorette.x, 1e-6, "Igorette part à côté d'Igor, vers le centre");
        assertEquals(sandy.x - 2 * Const.CASE_WIDTH, sandette.x, 1e-6, "Sandette part à côté de Sandy, vers le centre");
        for (Player p : g.players()) assertEquals(2, p.lives, "même nombre de vies pour chacun");
        // chacun ses commandes
        double ex = sandette.x, sx = sandy.x;
        for (int i = 0; i < 20; i++) {
            g.tick(new InputFrame(g.cycle, 0), new InputFrame(g.cycle, 0), new InputFrame(g.cycle, 0),
                    new InputFrame(g.cycle, InputFrame.LEFT));
        }
        assertTrue(sandette.x < ex, "Sandette va à gauche avec ses propres touches");
        assertEquals(sx, sandy.x, 1e-6, "Sandy immobile");
    }

    /** Partage de vies : la vie est prise au joueur qui en a le plus, jusqu'à ce que l'équipe n'en ait plus. */
    @Test
    void lifeSharingTakesFromTheRichestPlayer() {
        Game g = game(Set.of("lifesharing"), 4);
        Player igor = g.players().get(0), sandy = g.players().get(1), igorette = g.players().get(2), sandette = g.players().get(3);
        sandy.lives = 1;
        igorette.lives = 3;
        sandette.lives = 2;
        igor.lives = 0;
        igor.killPlayer();
        assertFalse(g.fl_gameOver);
        assertEquals(2, igorette.lives, "Igorette, la plus riche, donne une vie");
        assertEquals(1, sandy.lives);
        assertEquals(2, sandette.lives);

        for (Player p : g.players()) p.lives = 0;
        sandette.lives = 1;
        igor.killPlayer();
        assertFalse(g.fl_gameOver, "Sandette a encore une vie à donner");
        assertEquals(0, sandette.lives);
        igor.killPlayer();
        assertTrue(g.fl_gameOver, "plus aucune vie dans l'équipe : fin de partie");
    }
}
