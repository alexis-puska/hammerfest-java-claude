package hammerfest.screen;

import hammerfest.ui.Tr;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.ScreenAdapter;
import hammerfest.HammerfestGame;
import hammerfest.data.GameModes;
import hammerfest.data.QuestDef;
import hammerfest.input.Keyboard;
import hammerfest.game.GameResult;
import hammerfest.net.HostSession;
import hammerfest.net.Net;
import hammerfest.net.NetEvent;
import hammerfest.net.RenderFrame;
import hammerfest.sim.Const;
import hammerfest.sim.Game;
import hammerfest.sim.InputFrame;
import hammerfest.sim.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.Set;

/**
 * Écran de partie : simulation {@link Game} à pas fixe (32 cycles/s, comme Timer.wantedFPS), entrées clavier
 * et manette converties en {@link InputFrame}, dessin par {@link GameView} à partir d'un {@link RenderFrame}.
 *
 * <p>En ligne ({@code host} non nul) : cet écran est l'hôte qui fait foi. Les joueurs 2 à 4 (Sandy, Igorette,
 * Sandette) sont pilotés par les touches reçues de leur client, et un instantané est envoyé à chacun tous les
 * {@link #SEND_EVERY} cycles.</p>
 */
public class GameScreen extends ScreenAdapter {

    private static final float STEP = 1f / Const.SECOND;
    private static final int MAX_STEPS_PER_FRAME = 5;
    /** Un instantané envoyé au client tous les 2 cycles (16 par seconde). */
    static final int SEND_EVERY = 2;

    private final HammerfestGame app;
    private final GameModes.Mode mode;
    private final Game game;
    private final GameView view;
    private final HostSession host;
    private RenderFrame frame;
    /** État du cycle précédent : l'image affichée est interpolée entre lui et {@link #frame}. */
    private RenderFrame previousFrame;
    private float accumulator;
    private boolean finished;
    /** TEMPORAIRE (touche 4) : ordre d'élimination du niveau parfait affiché sous les ennemis. */
    private boolean showOrder;

    /** Grille déjà dessinée localement / envoyée au client (niveau et version). */
    private String localGridKey, sentGridKey;
    private final List<Game.Event> pendingRemote = new ArrayList<>();
    /** Touches de chaque invité (par numéro de joueur) : état tenu (dernier reçu) et appuis brefs accumulés. */
    private final int[] remoteHeld = new int[Game.MAX_PLAYERS], remoteLatched = new int[Game.MAX_PLAYERS];
    /** Invités partis (leur personnage reste immobile) ; dernier tick de touches reçu de chacun. */
    private final boolean[] remoteGone = new boolean[Game.MAX_PLAYERS];
    private final int[] lastRemoteTick = {-1, -1, -1, -1};
    /** En ligne : lancement envoyé à chaque invité (renvoyé à celui qui revient), noms des joueurs par numéro. */
    private Set<String> startOptions;
    private long startSeed;
    private String[] playerNames;

    public GameScreen(HammerfestGame app, GameModes.Mode mode, Set<String> options) {
        this(app, mode, options, System.nanoTime(), null);
    }

    public GameScreen(HammerfestGame app, GameModes.Mode mode, Set<String> options, long seed, HostSession host) {
        this.app = app;
        this.mode = mode;
        this.host = host;
        this.view = new GameView(app, mode);
        Set<String> opts = new java.util.HashSet<>(options);
        // Seule option passive : Tornade, active dès qu'elle est débloquée ; les autres sont cochées dans Jouer.
        if (app.save.unlockedOptions.contains(GameModes.PASSIVE_BOOST)) opts.add(GameModes.PASSIVE_BOOST);
        this.game = new Game(app.data.levels(mode.levelSet), view.sprites(), seed, app.save.unlockedFamilies, opts);
        game.setItemFamilies(app.data.families);
        game.scrollTransitions = true; // défilement entre deux niveaux (ViewManager)
        if ("adventure".equals(mode.levelSet)) {
            game.setDimensions(hammerfest.data.GameData.ADVENTURE_DIMENSIONS, app.data::levels, app.data.portals);
        }
        // en ligne : l'hôte et ses invités (2 à 4 joueurs, numérotés dans leur ordre d'arrivée)
        int players = host != null ? host.beginGame() : mode.players;
        game.start(startLevel(mode, opts, game), players);
        if (host != null) {
            StringJoiner with = new StringJoiner(", ");
            playerNames = new String[players];
            playerNames[0] = app.save.playerName;
            for (int pid = 1; pid < players; pid++) {
                playerNames[pid] = host.guestName(pid);
                with.add(playerNames[pid]);
            }
            view.onlineWith = with.toString();
            view.ping = host::ping; // le plus long des invités
            view.playerNames = playerNames;
            startOptions = opts;
            startSeed = seed;
            for (int pid = 1; pid < players; pid++) host.send(pid, startMessage(pid));
        }
        frame = capture(new ArrayList<>());
        view.advance(frame, 0);
    }

    /** Lancement de la partie pour l'invité {@code pid} (au départ, ou à son retour après une coupure). */
    private Net.StartGame startMessage(int pid) {
        Net.StartGame start = new Net.StartGame();
        start.modeId = mode.id;
        start.options = startOptions.toArray(new String[0]);
        start.seed = startSeed;
        start.clientPid = pid;
        start.playerNames = playerNames;
        return start;
    }

    /** Réglages propres au mode (Apprentissage, Tubercourse, Time Attack, SoccerFest) et niveau de départ. */
    static int startLevel(GameModes.Mode mode, Set<String> opts, Game game) {
        if ("tutorial".equals(mode.id)) game.setTutorial();
        if ("bossrush".equals(mode.id)) game.setBossRush();
        if ("timeattackmulti".equals(mode.id)) game.setTimeAttack(0);
        if ("timeattack".equals(mode.id)) game.setTimeAttack(opts.contains("set_ta_1") ? 1 : 0);
        int start = game.fl_timeAttack ? game.taFirstLevel : 0;
        if ("soccer".equals(mode.id)) { // SoccerFest : terrain choisi (set_soc_0..3) ou tiré au sort
            game.setSoccer();
            start = new java.util.Random().nextInt(4);
            for (int i = 0; i < 4; i++) if (opts.contains("set_soc_" + i)) start = i;
        }
        return start;
    }

    private RenderFrame capture(List<Game.Event> events) {
        String key = game.set.name + "/" + game.currentDim + "/" + game.levelId + "/" + game.world.version;
        boolean withGrid = !key.equals(localGridKey);
        localGridKey = key;
        return RenderFrame.capture(game, events, withGrid);
    }

    @Override
    public void show() {
        app.menuAudio.stopMusic(); // la musique des menus se coupe pendant la partie
        refreshKeys(); // lettres (A de Sandy, P, C, D) selon la disposition du clavier
        Gdx.input.setInputProcessor(new InputAdapter() {
            // Musique coupée / rétablie : caractère tapé (m), qui suit la disposition du clavier (AZERTY, QWERTY…),
            // et non la position physique de la touche (Input.Keys.M = touche « , » sur un AZERTY)
            @Override
            public boolean keyTyped(char character) {
                if (character != 'm' && character != 'M') return false;
                view.toggleMusic();
                app.persist();
                return true;
            }

            @Override
            public boolean keyDown(int keycode) {
                for (int pid = 0; pid < pendingBits.length; pid++) pendingBits[pid] |= bitFor(pid, keycode);
                if (keycode == Input.Keys.ESCAPE) {
                    finish();
                    return true;
                }
                if (keycode == Keyboard.letter('p')) { // pause et aide (GameMode.onPause), P ou C pour reprendre
                    togglePause();
                    return true;
                }
                if (keycode == Keyboard.letter('c') && view.hasMap()) { // carte (GameMode.onMap)
                    toggleMap();
                    return true;
                }
                // Déguisements (GameMode, touche D) : joueur 1, en partie à un joueur (D sert aussi à Sandy)
                if (keycode == Keyboard.letter('d') && game.players().size() == 1 && host == null && !finished) {
                    game.disguise();
                    return true;
                }
                // TEMPORAIRE (tests manuels) : 1 = niveau suivant, comme le parapluie. À retirer.
                if (keycode == Input.Keys.NUM_1 || keycode == Input.Keys.NUMPAD_1) {
                    if (!finished) game.debugSkipLevel();
                    return true;
                }
                // TEMPORAIRE (tests manuels) : 2 = une vie de plus pour chaque joueur. À retirer.
                if (keycode == Input.Keys.NUM_2 || keycode == Input.Keys.NUMPAD_2) {
                    if (!finished) game.debugAddLife();
                    return true;
                }
                // TEMPORAIRE (tests manuels) : 3 = une lettre CRISTAL au hasard pour chaque joueur, 5 = la suivante dans
                // l'ordre (bonus PARFAIT au mot complet). À retirer.
                if (keycode == Input.Keys.NUM_3 || keycode == Input.Keys.NUMPAD_3) {
                    if (!finished) game.debugAddLetter(false);
                    return true;
                }
                if (keycode == Input.Keys.NUM_5 || keycode == Input.Keys.NUMPAD_5) {
                    if (!finished) game.debugAddLetter(true);
                    return true;
                }
                // TEMPORAIRE (tests manuels) : 6 = bouclier de 2 minutes pour chaque joueur. À retirer.
                if (keycode == Input.Keys.NUM_6 || keycode == Input.Keys.NUMPAD_6) {
                    if (!finished) game.debugShield();
                    return true;
                }
                // Entraînement : 7 = relance le niveau en cours (en local seulement)
                if (keycode == Input.Keys.NUM_7 || keycode == Input.Keys.NUMPAD_7) {
                    restartLevel();
                    return true;
                }
                // TEMPORAIRE (tests manuels) : 4 = affiche / masque l'ordre d'élimination du niveau parfait. À retirer.
                if (keycode == Input.Keys.NUM_4 || keycode == Input.Keys.NUMPAD_4) {
                    showOrder = !showOrder;
                    return true;
                }
                return false;
            }
        });
    }

    /** Touche 7 ou bouton « Relancer le niveau » : sans effet en pause et en ligne. */
    private void restartLevel() {
        if (!finished && !view.paused && host == null && game.restartLevel()) view.restartLevel();
    }

    private final Rumble rumble = new Rumble();

    /** Manettes de jeu (Start = pause, ○/B = carte), en plus du clavier. */
    private final hammerfest.input.Gamepads gamepads = new hammerfest.input.Gamepads();

    private void togglePause() {
        if (view.paused) {
            view.paused = false;
            view.mapOpen = false;
        } else {
            view.paused = true;
            view.tipIndex++;
        }
        sendPauseState();
    }

    private void toggleMap() {
        if (view.paused) {
            view.paused = false;
            view.mapOpen = false;
        } else {
            view.paused = true;
            view.mapOpen = true;
        }
        sendPauseState();
    }

    /** En ligne : la pause et la carte valent pour les deux joueurs, le client reçoit le nouvel état. */
    private void sendPauseState() {
        if (host == null) return;
        Net.PauseMsg m = new Net.PauseMsg();
        m.paused = view.paused;
        m.map = view.mapOpen;
        host.send(m);
    }

    /** Touches enfoncées depuis le dernier cycle, par joueur (un appui bref entre deux cycles n'est pas perdu). */
    private final int[] pendingBits = new int[2];

    /** Touches surveillées pour chaque joueur ; lettres selon la disposition du clavier ({@link #refreshKeys}). */
    static int[] KEYS = keys();

    private static int[] keys() {
        return new int[]{Input.Keys.LEFT, Input.Keys.RIGHT, Input.Keys.UP, Input.Keys.DOWN,
                Input.Keys.SPACE, Input.Keys.CONTROL_LEFT, Input.Keys.CONTROL_RIGHT, Input.Keys.ENTER,
                Keyboard.letter('d'), Keyboard.letter('g'), Keyboard.letter('r'), Keyboard.letter('f'), Keyboard.letter('a')};
    }

    /** Relit la disposition du clavier (ouverture d'une partie) : touches des lettres de {@link #bitFor}. */
    static void refreshKeys() {
        Keyboard.refresh();
        KEYS = keys();
    }

    /**
     * Touches comme dans le jeu d'origine. Joueur 1 : flèches + Espace, Ctrl ou Entrée (MultiCoop : Entrée).
     * Joueur 2 (Sandy, MultiCoop) : R haut, F bas, D gauche, G droite, A bombe, lettres marquées sur les touches
     * (AZERTY : A à la place du Q d'un QWERTY ; voir {@link Keyboard}).
     */
    static int bitFor(int pid, int keycode) {
        if (pid == 0) {
            switch (keycode) {
                case Input.Keys.LEFT: return InputFrame.LEFT;
                case Input.Keys.RIGHT: return InputFrame.RIGHT;
                case Input.Keys.UP: return InputFrame.UP;
                case Input.Keys.DOWN: return InputFrame.DOWN;
                case Input.Keys.SPACE:
                case Input.Keys.CONTROL_LEFT:
                case Input.Keys.CONTROL_RIGHT: // Key.CONTROL d'origine : les deux touches Ctrl
                case Input.Keys.ENTER: return InputFrame.BOMB;
                default: return 0;
            }
        }
        if (keycode == Keyboard.letter('d')) return InputFrame.LEFT;
        if (keycode == Keyboard.letter('g')) return InputFrame.RIGHT;
        if (keycode == Keyboard.letter('r')) return InputFrame.UP;
        if (keycode == Keyboard.letter('f')) return InputFrame.DOWN;
        if (keycode == Keyboard.letter('a')) return InputFrame.BOMB;
        return 0;
    }

    private InputFrame[] readInput() {
        InputFrame[] out = new InputFrame[game.players().size()];
        for (int pid = 0; pid < out.length; pid++) {
            int bits;
            if (host != null && pid > 0) { // joueur distant
                bits = remoteHeld[pid] | remoteLatched[pid];
                remoteLatched[pid] = 0;
            } else if (host == null && pid >= pendingBits.length) {
                bits = 0; // sur un même PC, deux joueurs au plus (clavier) : pas de commandes au-delà
            } else {
                int local = host != null ? 0 : pid; // en ligne, toutes les commandes locales pilotent le joueur 1
                bits = pendingBits[local];
                pendingBits[local] = 0;
                for (int key : KEYS) {
                    if (Gdx.input.isKeyPressed(key)) bits |= bitFor(local, key);
                }
                bits |= gamepads.bits(local, host != null ? 1 : out.length);
            }
            out[pid] = new InputFrame(game.cycle, bits);
        }
        return out;
    }

    private void pollNetwork() {
        if (host == null) return;
        for (NetEvent e = host.poll(); e != null; e = host.poll()) {
            int pid = e.pid;
            if (pid <= 0 || pid >= Game.MAX_PLAYERS) continue;
            if (e.type == NetEvent.Type.MESSAGE && e.message instanceof Net.InputMsg) {
                Net.InputMsg in = (Net.InputMsg) e.message;
                remoteHeld[pid] = in.bits;
                lastRemoteTick[pid] = Math.max(lastRemoteTick[pid], in.tick);
                remoteLatched[pid] |= in.bits;
            } else if (e.type == NetEvent.Type.MESSAGE && e.message instanceof Net.PauseMsg) {
                if (finished) continue; // le joueur distant met en pause, ouvre la carte, ou reprend
                if (((Net.PauseMsg) e.message).map && view.hasMap()) toggleMap();
                else togglePause();
            } else if (e.type == NetEvent.Type.REJOINED) {
                // retour d'un invité sur son personnage : lancement renvoyé, touches et ticks repartis de zéro,
                // grille complète au prochain instantané, état de la pause
                remoteGone[pid] = false;
                remoteHeld[pid] = 0;
                remoteLatched[pid] = 0;
                lastRemoteTick[pid] = -1;
                if (pid < playerNames.length) playerNames[pid] = e.name;
                host.send(pid, startMessage(pid));
                sentGridKey = null;
                if (view.paused) sendPauseState();
                view.alert(e.name + Tr.t(" est revenu dans la partie"));
            } else if (e.type == NetEvent.Type.DISCONNECTED && !remoteGone[pid]) {
                remoteGone[pid] = true; // son personnage reste en jeu, immobile
                remoteHeld[pid] = 0;
                view.alert((e.name != null ? e.name : Tr.t("L'autre joueur")) + Tr.t(" a quitté la partie"));
            }
        }
    }

    @Override
    public void render(float delta) {
        pollNetwork();
        if (gamepads.consumePause() && !finished) togglePause();
        if (gamepads.consumeMap() && !finished && view.hasMap()) toggleMap();
        if (gamepads.consumeRestart()) restartLevel(); // bouton réglé sur « Relancer le niveau » : comme la touche 7
        if (gamepads.consumeQuit() && !finished) finish(); // bouton réglé sur « Quitter la partie » : comme Échap
        if (!view.paused && !finished) {
            accumulator += Math.min(delta, 0.25f);
            int steps = 0;
            while (accumulator >= STEP && steps < MAX_STEPS_PER_FRAME) {
                game.tick(readInput());
                if (game.script != null) game.script.tickDecors(view.sprites()::playInfo);
                List<Game.Event> events = game.drainEvents();
                if (host != null) pendingRemote.addAll(events);
                previousFrame = frame;
                frame = capture(events);
                view.advance(frame, 1);
                // vibrations : en ligne seul le joueur 1 est sur ce poste ; en local, chacun sa manette
                int local = host != null ? 1 : game.players().size();
                rumble.update(frame, gamepads, local > 1 ? new int[]{0, 1} : new int[]{0}, local);
                if (host != null && (game.cycle % SEND_EVERY == 0 || game.fl_gameOver)) sendFrame();
                accumulator -= STEP;
                steps++;
            }
            if (game.fl_gameOver) finish();
        }
        // F tenue (GameMode.getControls, touche 70) : FPS en haut à droite ; F est le bas de Sandy à deux sur le poste
        view.showFps = Gdx.input.isKeyPressed(Keyboard.letter('f')) && (game.players().size() == 1 || host != null);
        // rendu à la fréquence de l'écran : positions interpolées entre les deux derniers cycles (1/32 s)
        // TEMPORAIRE (touche 4) : ordre d'élimination du niveau parfait sous les ennemis
        view.debugOrder = showOrder ? new java.util.ArrayList<>(game.perfectOrder) : null;
        view.debugOrderPossible = showOrder && game.debugPerfectPossible();
        RenderFrame shown = RenderFrame.interpolate(previousFrame, frame, accumulator / STEP);
        if (shown != frame) RenderFrame.attach(frame, shown);
        view.render(shown);
    }

    /** Instantané pour le client : événements accumulés, grille si elle a changé depuis le dernier envoi. */
    private void sendFrame() {
        String key = game.set.name + "/" + game.currentDim + "/" + game.levelId + "/" + game.world.version;
        boolean withGrid = !key.equals(sentGridKey);
        sentGridKey = key;
        RenderFrame f = RenderFrame.capture(game, pendingRemote, withGrid);
        pendingRemote.clear();
        for (int pid = 1; pid < game.players().size() && pid < Game.MAX_PLAYERS; pid++) {
            if (remoteGone[pid]) continue;
            f.ackTick = lastRemoteTick[pid]; // prédiction de ce client : ses touches prises en compte jusqu'à ce tick
            host.send(pid, f); // KryoNet sérialise à l'envoi : chacun reçoit son ackTick
        }
    }

    /** Fin de partie (game over, fin du set ou abandon) : frigo/stats/quêtes puis récapitulatif. */
    private void finish() {
        if (finished) return;
        finished = true;
        long score = 0;
        for (Player p : game.allPlayers()) score += p.score; // joueurs morts compris (fin de partie faute de vies)
        GameResult result = new GameResult(mode.id, score, game.maxLevel, game.picks());
        result.victory = game.fl_victory;
        if (game.fl_timeAttack) result.timeMs = game.fl_gameOver ? game.totalTime : Game.TA_INFINITY;
        if (game.fl_bossRush) result.scoreText = Tr.t("Score : ") + score + Tr.t("   Temps : ") + Game.formatTime(game.chronoMs());
        if (game.fl_soccer) {
            result.victory = false;
            result.scoreText = Tr.t("Igor ") + game.soccerScores[0] + " - " + game.soccerScores[1] + Tr.t(" Sandy");
        }
        if (host != null) {
            if (!game.fl_gameOver) { // abandon de l'hôte : le client est prévenu
                game.onGameOver();
            }
            sendFrame();
        }
        List<QuestDef> completed = app.finishGame(result);
        app.show(new RecapScreen(app, result, completed));
    }

    @Override
    public void resize(int width, int height) {
        view.resize(width, height);
    }

    @Override
    public void dispose() {
        view.dispose();
        gamepads.dispose();
        if (host != null) {
            host.close();
            app.ports.close();
        }
    }
}
