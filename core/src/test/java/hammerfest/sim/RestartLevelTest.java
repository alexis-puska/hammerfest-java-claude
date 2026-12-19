package hammerfest.sim;

import hammerfest.data.LevelData;
import hammerfest.data.LevelSet;
import hammerfest.sim.entity.Bad;
import hammerfest.sim.entity.Entity;
import hammerfest.sim.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Touche 7 : le niveau en cours repart du début (Game.restartLevel). */
class RestartLevelTest {

    static Game game(int players) {
        LevelSet set = new LevelSet("test");
        for (int i = 0; i < 3; i++) {
            LevelData l = GameTest.level(15, 3, 14);
            l.badList.add(new LevelData.Bad(Const.BAD_CERISE, 10, 14));
            l.badList.add(new LevelData.Bad(Const.BAD_LITCHI, 14, 14));
            set.levels.add(l);
        }
        Game g = new Game(set, FrameSource.DEFAULT, 3L, Set.of(), Set.of());
        g.start(0, players);
        return g;
    }

    /** Position et type de chaque ennemi. */
    static List<String> bads(Game g) {
        List<String> out = new ArrayList<>();
        for (Entity e : g.getList(Const.BAD)) out.add(e.getClass().getSimpleName() + " " + e.x + " " + e.y + " " + ((Bad) e).anger);
        return out;
    }

    @Test
    void everythingComesBackAsAtTheStartOfTheLevel() {
        Game g = game(1);
        Player p = g.players().get(0);
        p.getExtend(2);
        p.getExtend(0);
        p.getScoreHidden(500);
        g.pickUp(1001);
        g.goTo(1);
        int lives = p.lives;
        List<String> start = bads(g);
        assertEquals(2, start.size());
        assertEquals(1, g.perfectOrder.indexOf(g.getList(Const.BAD).get(1).uniqId));

        p.shield(Const.SECOND * 60);
        GameTest.run(g, 100, InputFrame.RIGHT);
        ((Bad) g.getList(Const.BAD).get(1)).freeze(100); // litchi sans carapace
        ((Bad) g.getList(Const.BAD).get(0)).killHit(1);
        g.world.forceCase(5, 10, Const.GROUND);
        int version = g.world.version;
        p.lives += 3;
        p.getExtend(4);
        p.getScoreHidden(2000);
        g.pickUp(1001);
        g.pickUp(7);
        GameTest.run(g, 30, 0);
        assertNotEquals(start, bads(g));

        assertTrue(g.restartLevel());
        assertEquals(1, g.levelId);
        assertEquals(start, bads(g), "ennemis à leur point de départ, litchi avec sa carapace");
        assertEquals(2, g.perfectOrder.size(), "ordre du niveau parfait remis à zéro");
        assertEquals(2, g.perfectCount);
        assertEquals(lives, p.lives);
        assertEquals(1 | 1 << 2, p.extendMask(), "lettres de l'entrée du niveau");
        assertEquals(500, p.score);
        assertEquals(java.util.Map.of(1001, 1), g.picks(), "objets ramassés dans le niveau rendus");
        assertEquals(Entity.xCtr(3), p.x, 1e-9, "point d'apparition");
        assertEquals(Entity.yCtr(14) - 1, p.y, 1e-9); // moveTo : 1 px au-dessus du sol
        assertTrue(p.fl_shield);
        assertFalse(g.isVisited());
        assertFalse(g.fl_clear);
        assertEquals(0, g.levelCycle);
        assertEquals(0, g.world.getCase(5, 10), "dalle ajoutée pendant le niveau retirée");
        assertTrue(g.world.version > version, "grille renvoyée au rendu");

        double x = p.x;
        GameTest.run(g, 60, InputFrame.RIGHT);
        assertTrue(p.x > x, "Igor répond aux touches après son apparition");
    }

    @Test
    void worksWhileDyingAndAfterLosingLives() {
        for (int players = 1; players <= 2; players++) {
            Game g = game(players);
            GameTest.run(g, 60, 0);
            Player p = g.players().get(0);
            p.lives = 2;
            g.goTo(1);
            p.forceKill(1);
            for (int i = 0; i < 400 && p.lives == 2; i++) tick(g);
            assertEquals(1, p.lives, "une vie perdue");
            p.forceKill(1);
            tick(g);
            assertTrue(p.fl_kill, "en train de mourir");
            assertTrue(g.restartLevel());
            assertFalse(p.fl_kill);
            assertEquals(2, p.lives);
            assertEquals(0, g.mapEvents.size(), "mort retirée de la carte");
            for (int i = 0; i < 60; i++) tick(g);
            assertFalse(p.fl_lockControls);
            assertEquals(players, g.players().size());
        }
    }

    static void tick(Game g) {
        InputFrame[] in = new InputFrame[g.players().size()];
        for (int i = 0; i < in.length; i++) in[i] = new InputFrame(g.cycle, 0);
        g.tick(in);
    }

    /** Bonus permanents : ceux de l'entrée du niveau reviennent (même perdus en mourant), les autres partent. */
    @Test
    void permanentBonusesOfTheEntranceAreRestored() {
        Game g = game(1);
        Player p = g.players().get(0);
        p.specialMan.execute(hammerfest.sim.entity.SpecialItem.attach(g, 50, 50, 5, -1)); // quatre bombes de plus
        int bombs = p.maxBombs;
        assertEquals(p.initialMaxBombs + 4, bombs);
        g.goTo(1);
        p.specialMan.execute(hammerfest.sim.entity.SpecialItem.attach(g, 50, 50, 7, -1)); // vitesse
        assertEquals(1.5, p.speedFactor, 1e-9);
        p.specialMan.clearPerm(); // comme en mourant
        assertEquals(p.initialMaxBombs, p.maxBombs);
        assertTrue(g.restartLevel());
        assertEquals(bombs, p.maxBombs);
        assertTrue(p.specialMan.active(5));
        assertFalse(p.specialMan.active(7));
        assertEquals(1.0, p.speedFactor, 1e-9);
        assertTrue(g.restartLevel(), "plusieurs fois de suite");
        assertEquals(bombs, p.maxBombs);
    }

    @Test
    void aFinishedLevelCanBeReplayedAndTheNextOneFollows() {
        Game g = game(1);
        for (Entity e : new ArrayList<>(g.getList(Const.BAD))) e.destroy();
        GameTest.run(g, 2, 0);
        assertTrue(g.checkLevelClear());
        assertTrue(g.restartLevel());
        assertEquals(2, g.countList(Const.BAD_CLEAR));
        assertFalse(g.checkLevelClear());
        g.goTo(1);
        g.goTo(0);
        assertTrue(g.isVisited());
        assertTrue(g.restartLevel());
        assertTrue(g.isVisited(), "niveau déjà fini en y entrant : reste vide");
        assertEquals(0, g.countList(Const.BAD));
    }

    static int[] dirs(Game g) {
        return g.getList(Const.BAD).stream().filter(e -> e instanceof hammerfest.sim.entity.bad.Walker)
                .mapToInt(e -> ((hammerfest.sim.entity.bad.Walker) e).dir).toArray();
    }

    /** Ennemis et objets apparus, cycle par cycle, avec les mêmes touches. */
    static List<String> play(Game g, int ticks) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < ticks; i++) {
            GameTest.run(g, 1, i % 50 < 25 ? InputFrame.RIGHT : InputFrame.LEFT);
            StringBuilder s = new StringBuilder().append(bads(g));
            for (Entity e : g.getList(Const.ITEM)) s.append(" objet ").append(((hammerfest.sim.entity.Item) e).id).append(' ').append(e.x);
            out.add(s.toString());
        }
        return out;
    }

    /** Vrais niveaux, avec et sans défilement : mêmes sens de départ qu'à l'entrée, relances identiques. */
    @Test
    void restartsUseTheSameRandomnessAsTheEntrance() throws Exception {
        int left = 0, right = 0;
        for (boolean scroll : new boolean[]{false, true}) {
            Game g = new Game(DimensionTest.load("adventure"), FrameSource.DEFAULT, 5L, Set.of(), Set.of());
            g.scrollTransitions = scroll;
            g.start(10, 1);
            for (int lid = 11; lid <= 29; lid++) {
                g.nextLevel();
                while (g.scrolling()) GameTest.run(g, 1, 0);
                assertEquals(lid, g.levelId);
                // sans défilement, les ennemis du niveau viennent d'être placés ; avec, un cycle de jeu a eu lieu
                int[] first = dirs(g);
                assertTrue(g.restartLevel());
                if (scroll) GameTest.run(g, 1, 0);
                assertArrayEquals(first, dirs(g), "niveau " + lid + (scroll ? " (défilement)" : ""));
                for (int d : first) if (d < 0) left++; else right++;
                assertTrue(g.restartLevel());
                g.players().get(0).lives = 9;
                g.players().get(0).shield(Const.SECOND * 100);
                List<String> a = play(g, 200);
                assertTrue(g.restartLevel());
                g.players().get(0).lives = 9;
                g.players().get(0).shield(Const.SECOND * 100);
                assertEquals(a, play(g, 200), "mêmes touches, même déroulement, niveau " + lid);
            }
        }
        assertTrue(left > 10 && right > 10, "les deux sens existent : " + left + " / " + right);
    }

    @Test
    void theSimulationRandomnessIsUnchanged() {
        java.util.Random a = new java.util.Random(1234567890123L);
        SimRandom b = new SimRandom(1234567890123L);
        for (int i = 1; i < 2000; i++) assertEquals(a.nextInt(i), b.nextInt(i));
        long state = b.state();
        int n = b.nextInt(1000000);
        b.nextInt(5);
        b.restore(state);
        assertEquals(n, b.nextInt(1000000));
    }

    /** TimeAttack : fl_static = true, même départ à chaque course (marcheurs à droite, volants à gauche). */
    @Test
    void timeAttackStartsAreAlwaysTheSame() throws Exception {
        int walkers = 0;
        for (long seed = 1; seed <= 5; seed++) {
            for (int lid = 0; lid < 9; lid++) {
                Game g = new Game(DimensionTest.load("timeAttack"), FrameSource.DEFAULT, seed, Set.of(), Set.of());
                g.setTimeAttack(0);
                g.start(lid, 1);
                for (Entity e : g.getList(Const.BAD)) {
                    if (e instanceof hammerfest.sim.entity.bad.Fruits.Abricot) continue; // toujours à gauche
                    if (e instanceof hammerfest.sim.entity.bad.Walker) {
                        walkers++;
                        assertEquals(1, ((hammerfest.sim.entity.bad.Walker) e).dir, "niveau " + lid);
                    } else if (e instanceof hammerfest.sim.entity.bad.Flyer) {
                        assertEquals(-1, ((hammerfest.sim.entity.bad.Flyer) e).dir, "niveau " + lid);
                    }
                }
            }
        }
        assertTrue(walkers > 0);
    }

    @Test
    void timedModesCannotRestart() {
        LevelSet set = new LevelSet("test");
        set.levels.add(GameTest.level(15, 3, 14));
        Game g = new Game(set, FrameSource.DEFAULT, 3L, Set.of(), Set.of());
        g.setBossRush();
        g.start(0, 1);
        assertFalse(g.restartLevel());
    }

    /** Tous les niveaux de l'Aventure : relancés à tout moment sans erreur, avec les mêmes ennemis. */
    @Test
    void everyAdventureLevelRestarts() throws Exception {
        Game g = new Game(DimensionTest.load("adventure"), FrameSource.DEFAULT, 5L, Set.of(), Set.of());
        g.start(0, 1);
        for (int lid = 0; lid <= 101; lid++) {
            if (lid > 0) g.goTo(lid);
            assertEquals(lid, g.levelId);
            g.players().get(0).lives = 5;
            int lives = g.players().get(0).lives;
            g.players().get(0).saveLevelStart();
            for (int i = 0; i < 3; i++) GameTest.run(g, 1, 0);
            int n = g.countList(Const.BAD);
            GameTest.run(g, 150, InputFrame.LEFT);
            if (g.levelId != lid) continue; // sorti tout seul (téléporteur, portail)
            assertTrue(g.restartLevel(), "niveau " + lid);
            for (int i = 0; i < 3; i++) GameTest.run(g, 1, 0);
            assertEquals(n, g.countList(Const.BAD), "ennemis du niveau " + lid);
            assertEquals(lives, g.players().get(0).lives);
        }
    }
}
