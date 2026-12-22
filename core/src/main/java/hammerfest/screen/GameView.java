package hammerfest.screen;

import hammerfest.ui.Tr;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.scenes.scene2d.utils.ScissorStack;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.viewport.FitViewport;
import hammerfest.HammerfestGame;
import hammerfest.data.GameModes;
import hammerfest.data.LevelData;
import hammerfest.net.RenderFrame;
import hammerfest.render.LevelRenderer;
import hammerfest.render.Sprites;
import hammerfest.sim.Const;
import hammerfest.sim.Game;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Dessin d'une partie à partir d'un {@link RenderFrame} seulement (aucun accès à la simulation) : niveau,
 * entités, décors, effets, particules, obscurité, interface, pause et carte. Sert en solo comme pour le
 * client d'une partie en ligne, qui ne reçoit que ces instantanés.
 */
public final class GameView implements Disposable {

    private final HammerfestGame app;
    private final GameModes.Mode mode;
    final SpriteBatch batch = new SpriteBatch();
    /** Second bandeau (sous celui d'origine) : niveau, joueurs, aide. Hauteur en px du document. */
    public static final int BAND_HEIGHT = 24;
    /**
     * Vue : document 420 × 520 d'origine, prolongé de BAND_HEIGHT vers le bas (y monde de -BAND_HEIGHT à 520), à
     * l'échelle de la fenêtre (×2 au lancement : résolution exacte des atlas ; Options : fenêtre ×1 / ×2).
     */
    final FitViewport viewport = new FitViewport(LevelRenderer.DOC_WIDTH, LevelRenderer.DOC_HEIGHT + BAND_HEIGHT);
    /** Hauteur de la barre de score à deux joueurs (image 2 du clip hammer_interf_game : 21,5 px au-dessus du bas). */
    static final int SCORE_BAR = 22;
    /**
     * Barres de score : 1 (celle d'origine, Igor et Sandy), 2 à partir de 3 joueurs (coop en ligne) : Igorette et
     * Sandette dans une seconde barre, à la place du second bandeau (noms, ping), sans réduire la vue du jeu.
     */
    private int scoreBars = 1;

    /** Hauteur sous le document : le second bandeau, ou la seconde barre de score qui le remplace. */
    private int belowDoc() {
        return BAND_HEIGHT;
    }

    /** Une seconde barre de score dès 3 joueurs (à la place du second bandeau). */
    private void fitScoreBars(RenderFrame f) {
        int np = f.names == null ? 0 : f.names.length;
        scoreBars = np > 2 && !f.soccer && !f.timeAttack ? 2 : 1;
    }
    private LevelRenderer levelRenderer = new LevelRenderer();
    /**
     * Niveau quitté pendant le défilement (ViewManager.cloneView : vue clonée « fake » qui monte) ; échangé avec
     * {@link #levelRenderer} au changement de niveau, ce qui garde ses textures chargées.
     */
    private LevelRenderer prevRenderer = new LevelRenderer();
    /** Décors du niveau quitté (dernier instantané avant le défilement) : seuls les champs decor* servent. */
    private RenderFrame prevDecors, lastDecors;
    final Sprites sprites;
    /** Première image dessinée : atlas demandés chargés sans attendre ({@link Sprites#syncLoad}). */
    private boolean firstFrame = true;
    /** Dernière variante dessinée de chaque joueur (identifiant d'entité) : repli pendant le chargement d'une autre. */
    private final java.util.Map<Integer, String> lastPlayerLink = new java.util.HashMap<>();
    private final hammerfest.render.FxPlayer fx;
    /** Effets attachés au bandeau (GameInterface : lettre CRISTAL qui s'allume), dessinés par-dessus lui. */
    private final hammerfest.render.FxPlayer hudFx;
    private final hammerfest.render.ParticleSystem particles;
    private final java.util.Random rng = new java.util.Random();
    private final hammerfest.render.Audio audio = new hammerfest.render.Audio();
    private final hammerfest.render.DarknessRenderer darknessRenderer = new hammerfest.render.DarknessRenderer();
    private final BitmapFont font = gameFont();
    /** Texte du parchemin (champ Verdana 12 px : police du système, comme le lecteur Flash), couleurs par balises. */
    private final BitmapFont popFont = loadFont(hammerfest.render.Fonts.verdana(), 12, true);
    /** En-tête « Apprentissage » du parchemin (police Satans 19 px du SWF). */
    private final BitmapFont headerFont = loadFont(Gdx.files.internal("fonts/satans.ttf"), 19, false);
    /** Libellé gris au-dessus du nom de la contrée (Franklin Gothic 12 px). */
    private final BitmapFont smallFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 12, false);

    /**
     * Police du jeu : Franklin Gothic Heavy exportée du SWF (assets/fonts/hammerfest.ttf, voir export-gfx.sh),
     * 16 px comme les champs du bandeau ; police par défaut de libGDX si le fichier manque.
     */
    static BitmapFont gameFont() {
        return loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 16, false);
    }

    /**
     * Polices du jeu générées à 3 fois leur taille (dessinées en pixels Flash, agrandies avec la fenêtre : floues
     * sinon) ; leur échelle se change par {@link hammerfest.render.Fonts#setScale}.
     */
    static final int FONT_OVERSAMPLE = 3;

    static BitmapFont loadFont(com.badlogic.gdx.files.FileHandle ttf, int size, boolean markup) {
        return hammerfest.render.Fonts.load(ttf, size, markup, FONT_OVERSAMPLE);
    }
    private final Texture white;

    /** Niveau affiché (nom du set, dimension, niveau) et grille reçue. */
    private String shownKey;
    private int[] grid;
    private int shownGridVersion = -1;

    /** Pause et carte (état local de l'écran, pas de la partie). */
    public boolean paused, mapOpen;
    public int tipIndex = -1;

    public GameView(HammerfestGame app, GameModes.Mode mode) {
        this.app = app;
        this.mode = mode;
        // anims et gfx tout de suite ; variantes du joueur et ending à la demande (playerLinkage, décors de la fin)
        this.sprites = new Sprites(new String[]{"anims", "gfx"}, lazySpriteLibs());
        this.fx = new hammerfest.render.FxPlayer(sprites);
        this.hudFx = new hammerfest.render.FxPlayer(sprites);
        this.particles = new hammerfest.render.ParticleSystem(sprites);
        // Particle.onHitGround : goutte d'eau à 10-59 %, retournée au hasard
        particles.onRainDrop = (x, y) -> fx.attach("hammer_fx_water_drop", x, y, rng.nextBoolean() ? 1 : -1, 1, 0,
                (rng.nextInt(50) + 10) / 100f);
        levelRenderer.setSprites(sprites);
        prevRenderer.setSprites(sprites);
        Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        p.setColor(Color.WHITE);
        p.fill();
        white = new Texture(p);
        p.dispose();
    }

    /** Niveau relancé (touche 7) : effets, particules et messages du niveau retirés, comme à un changement de niveau. */
    void restartLevel() {
        shownKey = null;
        popups.clear();
        perfects.clear();
        alertText = null;
    }

    /** Images des clips, pour l'animation des décors côté simulation (ScriptEngine.tickDecors). */
    public Sprites sprites() {
        return sprites;
    }

    /** GameMode.fl_map : carte disponible en Aventure et en coopératif. */
    public boolean hasMap() {
        return "adventure".equals(mode.id) || "multicoop".equals(mode.id);
    }

    // ------------------------------------------------------------------ cycles et événements

    /**
     * Applique un nouvel instantané : niveau et grille, puis {@code cycles} cycles d'animation des effets et
     * particules, puis les événements (sons, effets, particules, messages).
     */
    public void advance(RenderFrame f, int cycles) {
        String key = f.setName + "/" + f.currentDim + "/" + f.levelId;
        if (!key.equals(shownKey)) {
            fx.clear();
            extendSeqs.clear(); // FxManager.clear : séquence CRISTAL retirée au changement de niveau
            particles.clear();
        }
        if (f.grid != null) grid = f.grid;
        if (!key.equals(shownKey) || f.gridVersion != shownGridVersion) {
            if (grid != null) {
                if (shownKey != null && !key.equals(shownKey) && f.scroll >= 0) { // défilement : l'ancien niveau reste affiché
                    LevelRenderer old = levelRenderer;
                    levelRenderer = prevRenderer;
                    prevRenderer = old;
                    prevRenderer.specialBg = null;
                    prevRenderer.teleportersOn = null;
                    prevDecors = lastDecors;
                }
                LevelData data = app.data.levels(f.setName).level(f.levelId);
                int[][] g2 = new int[Const.LEVEL_WIDTH][Const.LEVEL_HEIGHT];
                for (int x = 0; x < Const.LEVEL_WIDTH; x++)
                    for (int y = 0; y < Const.LEVEL_HEIGHT; y++) g2[x][y] = RenderFrame.caseAt(grid, x, y);
                levelRenderer.setLevel(data, g2);
                shownKey = key;
                shownGridVersion = f.gridVersion;
            }
        }
        levelRenderer.mirror = f.mirror;
        levelRenderer.hideTiles = f.hideTiles;
        levelRenderer.hideBorders = f.hideBorders;
        levelRenderer.teleportersOn = f.teleportersOn;
        levelRenderer.shadows = !f.tutorial;
        if (f.scroll < 0) {
            lastDecors = f;
            prevDecors = null;
        }
        for (int i = 0; i < cycles; i++) tickVisual(f);
        events(f);
        audio.playMusic(MUSICS[Math.max(0, Math.min(MUSICS.length - 1, f.music))]);
    }

    /**
     * Un cycle d'animation de l'affichage seul (effets, particules, points, alertes, flèches, étoiles des portails), sur
     * l'instantané {@code f}. En ligne, le client l'étale au fil du temps entre deux instantanés de l'hôte (envoyés
     * tous les 2 cycles) au lieu de jouer 2 cycles d'un coup à leur réception.
     */
    public void tickVisual(RenderFrame f) {
        if (f.scroll < 0) portalStars(f); // GameMechanics : pas d'étoiles pendant le verrou
        exitAge = f.exitArrow ? exitAge + 1 : -1;
        pointerAge = f.pointer != null ? pointerAge + 1 : -1;
        tickKeyMessage();
        tickGuuClouds(f);
        fx.tick();
        hudFx.tick();
        tickExtendSeqs();
        tickPopups();
        if (alertText != null) alertCycles++; // clips joués seuls à 40 images/s, au rythme de la partie
        for (PerfectPop p : perfects) p.cycles++;
        particles.tick((cx, cy) -> RenderFrame.caseAt(grid, cx, cy));
        aquaBubbles(f);
    }

    private void events(RenderFrame f) {
        if (f.eventNames == null) return;
        for (int i = 0; i < f.eventNames.length; i++) {
            String name = f.eventNames[i];
            float ex = f.eventXs[i], ey = f.eventYs[i];
            if (f.eventSounds[i]) {
                audio.play(name);
            } else if (name.startsWith("letterPop:")) { // GameInterface.getExtend : lettre allumée dans le bandeau
                String[] p = name.substring(10).split("\\|");
                int np = f.names == null ? 1 : f.names.length;
                if (!f.timeAttack) {
                    // joueurs 3 et 4 : mêmes places que 1 et 2, dans la seconde barre (plus bas)
                    int pid = Integer.parseInt(p[0]);
                    float[] box = sprites.partBox("hammer_interf_game", "letter" + (pid % 2) + "_" + p[1] + (np > 1 ? "#2" : ""));
                    if (box != null) hudFx.attach("hammer_fx_letter_pop", box[0] + box[2] * 0.5f,
                            LevelRenderer.DOC_HEIGHT + (pid / 2) * SCORE_BAR + box[1]);
                }
            } else if (name.startsWith("perfect:")) {
                perfects.add(new PerfectPop(ex, ey, name.substring(8)));
            } else if (name.startsWith("score:")) {
                String[] p = name.substring(6).split("\\|");
                popups.add(new ScorePop(ex, ey, formatNumber(Integer.parseInt(p[0])),
                        p.length > 1 ? Integer.parseInt(p[1]) : 0xffffff, p.length > 2 ? Integer.parseInt(p[2]) : 0x70658d));
            } else if (name.startsWith("part:")) {
                String[] p = name.substring(5).split("\\|");
                int rand = Integer.parseInt(p[2]);
                int n = Integer.parseInt(p[1]) + (rand > 0 ? rng.nextInt(rand) : 0);
                particles.spawn(Integer.parseInt(p[0]), ex, ey, n, Double.parseDouble(p[3]));
            } else if (name.startsWith("levelpop:")) {
                String[] parts = name.substring(9).split("\\|");
                if (app.data.lang.has(parts[0])) {
                    levelPopName = app.data.lang.plain(parts[0]);
                    levelPopLabel = parts.length > 1 && parts[1].equals("1") ? app.data.lang.plain("static.13") : "";
                    levelPopTime = 0;
                }
            } else if (name.startsWith("alert:")) {
                String[] parts = name.substring(6).split("\\|", 3);
                alertText = (parts.length > 2 ? parts[2] : "") + app.data.lang.get(parts[0]) + (parts.length > 1 ? parts[1] : "");
                alertCycles = 0;
            } else if (name.startsWith("explodeZone|")) { // attachExplosion / attachExplodeZone : taille et fusion d'origine
                String[] p = name.split("\\|");
                float w = sprites.clipRect("explodeZone", clipBox) ? clipBox[2] : 100;
                float s = 2 * Float.parseFloat(p[1]) / Math.max(1, w);
                float a = p.length > 3 ? Float.parseFloat(p[3]) / 100f : 1;
                if (a < 1) fx.attach("explodeZone", ex, ey, s, s, 0, a);
                else fx.attach("explodeZone", ex, ey, s, "1".equals(p[2]));
            } else if (name.startsWith("tf|")) { // attachFx retouché : nom|rotation|xscale|yscale|alpha (pourcentages)
                String[] p = name.split("\\|");
                fx.attach(p[1], ex, ey, Float.parseFloat(p[3]) / 100f, Float.parseFloat(p[4]) / 100f,
                        Float.parseFloat(p[2]), Float.parseFloat(p[5]) / 100f);
            } else if (name.startsWith("dust:")) { // FxManager.dust : 7 grains, largeur de la dalle
                int wid = Math.max(1, Integer.parseInt(name.substring(5)));
                for (int k = 0; k < 7; k++) {
                    float xs = (rng.nextInt(50) + 50 * (rng.nextInt(2) * 2 - 1)) / 100f; // priorité d'origine
                    fx.attach("hammer_fx_dust", ex + rng.nextInt(wid), ey, xs, (rng.nextInt(80) + 10) / 100f, 0,
                            (rng.nextInt(50) + 50) / 100f, rng.nextInt(5) + 5);
                }
            } else if (name.startsWith("keyMsg:")) { // FxManager.keyRequired / keyUsed
                String[] p = name.substring(7).split("\\|");
                keyMsgLabel = app.data.lang.plain(p[0]);
                keyMsgField = app.data.lang.has(p[1]) ? app.data.lang.plain(p[1]) : "";
                keyMsgTimer = Integer.parseInt(p[2]) * Const.SECOND;
                keyMsgAlpha = 1;
            } else {
                if (name.startsWith("hurryUp")) { // FxManager.attachHurryUp : alerte « VITE ! » (Lang 4)
                    alert(app.data.lang.plain("static.4"));
                    continue;
                }
                if (name.equals("extendSequence") && sprites.partBox("extendSequence", "@5") != null) {
                    extendSeqs.add(new ExtendSeq(ex, ey)); // mot CRISTAL complété : séquence pilotée par ses scripts
                    continue;
                }
                fx.attach(name, ex, ey);
            }
        }
    }

    /**
     * Mot CRISTAL complété (SpecialManager.executeExtend : attachFx « extendSequence ») ; ses scripts pilotent ses
     * enfants, dessinés en parties (SwfLayout.PARTS) :
     * <ul>
     *   <li>le clip avance d'une image par cycle (Animation.update, nextFrame) jusqu'à 57, où il boucle (image 58 :
     *   gotoAndPlay(57)) en faisant tourner les boules (balls._rotation++ à chaque passage par 57) ;</li>
     *   <li>bandeau « fondCrys » (profondeur 1) : joue seul de 1 à 11 (stop) ; relancé à 12 par les boules, jusqu'à 24 ;</li>
     *   <li>boules (profondeur 5, stop en image 1) : lancées à l'image 51 du clip (balls.gotoAndPlay(2)), elles jouent
     *   seules ; à leur image 76 elles relancent le bandeau, à l'image 110 elles retirent toute la séquence.</li>
     * </ul>
     */
    private static final class ExtendSeq {
        final float x, y;
        int cycles, fadeStart = -1;

        ExtendSeq(float x, float y) {
            this.x = x;
            this.y = y;
        }

        int parentFrame() {
            return Math.min(1 + cycles, 57);
        }

        int ballsFrame() {
            return cycles < 50 ? 1 : 2 + (int) Const.clipAge(cycles - 50);
        }

        int bandFrame() {
            if (fadeStart < 0) return (int) Math.min(11, 1 + Const.clipAge(cycles));
            return (int) Math.min(24, 12 + Const.clipAge(cycles - fadeStart));
        }
    }

    private final List<ExtendSeq> extendSeqs = new ArrayList<>();
    private final com.badlogic.gdx.math.Rectangle maskScissor = new com.badlogic.gdx.math.Rectangle();

    private void tickExtendSeqs() {
        for (Iterator<ExtendSeq> it = extendSeqs.iterator(); it.hasNext(); ) {
            ExtendSeq s = it.next();
            s.cycles++;
            int balls = s.ballsFrame();
            if (s.fadeStart < 0 && balls >= 76) s.fadeStart = s.cycles; // _parent.fondCrys.gotoAndPlay(12)
            if (balls >= 110) it.remove(); // _parent.removeMovieClip()
        }
    }

    private void drawExtendSeqs() {
        for (ExtendSeq s : extendSeqs) {
            int k = s.parentFrame();
            String suffix = k == 1 ? "" : "#" + k;
            float x = LevelRenderer.X_OFFSET + s.x;
            float spin = s.cycles >= 56 ? (float) Const.clipAge(s.cycles - 56) : Float.NaN; // balls._rotation++
            sprites.drawPart(batch, "extendSequence", "@1" + suffix, s.bandFrame(), x, s.y, 1, 1, Float.NaN, LevelRenderer.DOC_HEIGHT);
            // profondeur 3 : masque (clipDepth 64) qui s'élargit vers la droite et découvre les boules et les lettres
            // (profondeurs 5 et 51) ; il n'est pas dessiné, on découpe à son rectangle
            float[] m = sprites.partRect("extendSequence", "@3" + suffix);
            boolean clipped = false;
            if (m != null) {
                batch.flush();
                com.badlogic.gdx.math.Rectangle area = new com.badlogic.gdx.math.Rectangle(x + m[0],
                        LevelRenderer.DOC_HEIGHT - (s.y + m[3]), m[2] - m[0], m[3] - m[1]);
                ScissorStack.calculateScissors(viewport.getCamera(), viewport.getScreenX(), viewport.getScreenY(),
                        viewport.getScreenWidth(), viewport.getScreenHeight(), batch.getTransformMatrix(), area, maskScissor);
                clipped = ScissorStack.pushScissors(maskScissor);
            }
            sprites.drawPart(batch, "extendSequence", "@5" + suffix, s.ballsFrame(), x, s.y, 1, 1, spin, LevelRenderer.DOC_HEIGHT);
            sprites.drawPart(batch, "extendSequence", "@51" + suffix, 1, x, s.y, 1, 1, Float.NaN, LevelRenderer.DOC_HEIGHT);
            if (clipped) {
                batch.flush();
                ScissorStack.popScissors();
            }
            sprites.drawPart(batch, "extendSequence", "@66" + suffix, 1, x, s.y, 1, 1, Float.NaN, LevelRenderer.DOC_HEIGHT);
        }
    }

    /** Âge (cycles) du nuage de la poupée Guu de chaque entité qui en porte un (son animation). */
    private final java.util.Map<Integer, Long> guuAges = new java.util.HashMap<>();

    private void tickGuuClouds(RenderFrame f) {
        java.util.Set<Integer> alive = new java.util.HashSet<>();
        for (int k = 0; f.stickers != null && f.stickerIds != null && k < f.stickerIds.length; k++) {
            if ((int) f.stickers[k * 3 + 2] != hammerfest.sim.entity.Entity.STICK_GUU) continue;
            alive.add(f.stickerIds[k]);
            guuAges.merge(f.stickerIds[k], 1L, Long::sum);
        }
        guuAges.keySet().retainAll(alive);
    }

    /**
     * Clips collés aux entités (Entity.stick, position élastique calculée par la simulation) : nuage de la poupée Guu
     * (hammer_fx_cloud, DP_PLAYER) ou, {@code curses}, clip « curse » (DP_FX) : malédiction du joueur, provocation de l'ananas.
     */
    private void drawStickers(RenderFrame f, boolean curses) {
        for (int k = 0; f.stickers != null && f.stickerIds != null && k < f.stickerIds.length; k++) {
            float x = LevelRenderer.X_OFFSET + f.stickers[k * 3], y = f.stickers[k * 3 + 1];
            int kind = (int) f.stickers[k * 3 + 2];
            if (kind == hammerfest.sim.entity.Entity.STICK_GUU) {
                if (curses) continue;
                long age = guuAges.getOrDefault(f.stickerIds[k], 0L);
                sprites.draw(batch, "hammer_fx_cloud", -1, sprites.playFrame("hammer_fx_cloud", age), x, y, 1, 1,
                        LevelRenderer.DOC_HEIGHT);
            } else if (curses) {
                // malédiction du joueur à 70 % (Player.curse) ; provocation de l'ananas opaque (Ananas.startAttack)
                batch.setColor(1, 1, 1, kind == hammerfest.sim.Const.CURSE_TAUNT ? 1f : 0.7f);
                sprites.draw(batch, "curse", -1, kind, x, y, 1, 1, LevelRenderer.DOC_HEIGHT);
                batch.setColor(1, 1, 1, 1);
            }
        }
    }

    /** Âge (cycles) de la flèche de sortie et du pointeur du tutoriel affichés, -1 = absents. */
    private long exitAge = -1, pointerAge = -1;

    /**
     * Flèche « niveau suivant » (hammer_fx_exit en bas au centre, DP_INTERF) : monte (images 1-6), puis rebondit en
     * boucle ; libellé Lang 3 (Verdana 12, blanc, centré) à partir de l'image 7. Pointeur du tutoriel
     * (hammer_fx_pointer) tourné vers le joueur.
     */
    private void drawExitAndPointer(RenderFrame f) {
        if (f.exitArrow && exitAge >= 0 && sprites.has("hammer_fx_exit")) {
            float x = LevelRenderer.X_OFFSET + Const.GAME_WIDTH / 2f, y = Const.GAME_HEIGHT;
            int fr = sprites.playFrame("hammer_fx_exit", exitAge);
            sprites.draw(batch, "hammer_fx_exit", -1, fr, x, y, 1, 1, LevelRenderer.DOC_HEIGHT);
            if (fr >= 7) fieldText(popFont, app.data.lang.plain("static.3"), x - 92, x + 92.05f, y - 18.5f, 2, Color.WHITE, 1, false);
        }
        if (f.pointer != null && pointerAge >= 0 && sprites.has("hammer_fx_pointer")) {
            sprites.draw(batch, "hammer_fx_pointer", -1, sprites.playFrame("hammer_fx_pointer", pointerAge),
                    LevelRenderer.X_OFFSET + f.pointer[0], f.pointer[1], 1, 1, f.pointer[2], LevelRenderer.DOC_HEIGHT);
        }
    }

    /** Message en jeu (hammer_interf_inGameMsg en haut à gauche) : clé requise ou utilisée. */
    private String keyMsgLabel, keyMsgField;
    private float keyMsgTimer, keyMsgAlpha;
    /** Champ « field » du message (Franklin Gothic 14 px). */
    private final BitmapFont msgFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 14, false);

    /** FxManager.main : minuterie, puis _alpha -= 2 par cycle. */
    private void tickKeyMessage() {
        if (keyMsgLabel == null) return;
        keyMsgTimer--;
        if (keyMsgTimer <= 0) keyMsgAlpha -= 0.02f;
        if (keyMsgAlpha <= 0) keyMsgLabel = null;
    }

    /** Libellé (12 px, gris 219) puis nom de la clé (14 px, blanc), contour noir (addGlow 0x0, 2). */
    /**
     * Numéro de niveau affiché (Player.onStartLevel, GameInterface.setLevel / hideLevel) : dans le puits, le niveau réel ;
     * dans une contrée, le compteur GameMode.fakeLevelId (0 en entrant, +1 par niveau, fixé par script) ou « ? ».
     */
    static String shownLevel(RenderFrame f) {
        if (f.mainWorld) return String.valueOf(f.levelId);
        return f.fakeLevelId >= 0 ? String.valueOf(f.fakeLevelId) : "?";
    }

    /** Nom de l'objet ramassé (Verdana 10, blanc, centré ; « hammer_interf_item_name » de GameMode.attachItemName). */
    private final BitmapFont itemNameFont = loadFont(hammerfest.render.Fonts.verdana(), 10, false);

    /**
     * Nom de l'objet ramassé en haut au centre (_x = GAME_WIDTH / 2 + 20, _y = 15), précédé de son icône à 75 %
     * (_x = -(largeur du texte / 2 + 20), _y = 10, sous-clip arrêté) ; s'efface peu à peu (GameMode.main), remplacé par
     * le prochain objet, retiré au niveau suivant.
     */
    private void drawItemName(RenderFrame f) {
        if (f.itemName < 0) return;
        String name = app.data.itemName(f.itemName);
        if (name == null || name.isEmpty()) return;
        float cx = LevelRenderer.X_OFFSET + Const.GAME_WIDTH * 0.5f + 20;
        GlyphLayout l = new GlyphLayout(itemNameFont, name);
        boolean special = f.itemName < 1000;
        batch.setColor(1, 1, 1, f.itemNameAlpha);
        sprites.draw(batch, special ? "hammer_item_special" : "hammer_item_score", special ? f.itemName : f.itemName - 1000,
                0, cx - (l.width * 0.5f + 20), 15 + 10, 0.75f, 0.75f, 0, LevelRenderer.DOC_HEIGHT);
        batch.setColor(Color.WHITE);
        fieldText(itemNameFont, name, cx - 201, cx + 202, 15 - 6, 2, Color.WHITE, f.itemNameAlpha, false);
    }

    private void drawKeyMessage() {
        if (keyMsgLabel == null) return;
        float x = LevelRenderer.X_OFFSET;
        fieldText(smallFont, keyMsgLabel, x, x + 235.45f, 0, 0, new Color(219 / 255f, 219 / 255f, 219 / 255f, 1), keyMsgAlpha, true);
        fieldText(msgFont, keyMsgField, x, x + 236.9f, 13.1f, 0, Color.WHITE, keyMsgAlpha, true);
    }

    /**
     * Champ texte d'un clip, de x0 à x1 (document), haut du champ à {@code top} ; aligné 0 gauche, 1 droite,
     * 2 centre ; contour noir facultatif.
     */
    private void fieldText(BitmapFont bf, String text, float x0, float x1, float top, int align, Color color, float alpha,
                           boolean glow) {
        if (text == null || text.isEmpty()) return;
        GlyphLayout l = new GlyphLayout(bf, text);
        float x = align == 0 ? x0 + 2 : align == 1 ? x1 - 2 - l.width : (x0 + x1 - l.width) / 2f;
        float y = LevelRenderer.DOC_HEIGHT - top - 2;
        if (glow) {
            bf.setColor(0, 0, 0, 0.85f * alpha);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) if (dx != 0 || dy != 0) bf.draw(batch, text, x + dx, y + dy);
        }
        bf.setColor(color.r, color.g, color.b, alpha);
        bf.draw(batch, text, x, y);
        bf.setColor(Color.WHITE);
    }

    /**
     * GameMode.main, mode aquatique : le clip du jeu ondule (_y = -7 + 7 cos t, _yscale = 102 - 2 cos t, t = aquaTimer).
     * En y Flash (vers le bas, origine en haut) : Y = _y + s × y ; en y libGDX : Y' = H (1 - s) - _y + s × y'.
     */
    static void aquaWave(com.badlogic.gdx.math.Matrix4 m, float t) {
        float s = (float) (1.02 - 0.02 * Math.cos(t));
        float y = (float) (-7 + 7 * Math.cos(t));
        m.translate(0, LevelRenderer.DOC_HEIGHT * (1 - s) - y, 0).scale(1, s, 1);
    }

    /**
     * Couche d'eau du mode aquatique : GameMode.main prévoyait (en commentaire) setColorHex(20, WATER_COLOR), filtre
     * de couleur sur tout le jeu (composantes × 0,8 + 20 % de bleu 0x0000ff). Un voile bleu à 20 % d'opacité donne
     * exactement le même résultat (fond × 0,8 + bleu × 0,2), par-dessus le niveau, les entités et l'obscurité.
     */
    private void drawWaterTint(com.badlogic.gdx.math.Matrix4 worldMatrix) {
        batch.setProjectionMatrix(worldMatrix);
        batch.begin();
        batch.setColor(WATER_TINT);
        batch.draw(white, 0, 0, LevelRenderer.DOC_WIDTH, LevelRenderer.DOC_HEIGHT);
        batch.setColor(Color.WHITE);
        batch.end();
    }

    /** GameMode.WATER_COLOR (0x0000ff) à 20 %. */
    private static final Color WATER_TINT = new Color(0f, 0f, 1f, 0.2f);

    /**
     * GameManager.progress : clip lifeBar centré en (GAME_WIDTH / 2, GAME_HEIGHT - 40) du document. Formes du SWF
     * (gfx, sprite 834) : fond rouge sombre 0x990000 de 46,6 × 6,8 px, barre « bar » rouge 0xff0000 partant du bord
     * gauche (_xscale = ratio), contour noir de 1 px.
     */
    private void drawProgress(float ratio) {
        float cx = LevelRenderer.GAME_WIDTH / 2f, cy = LevelRenderer.GAME_HEIGHT - 40;
        float w = 46.6f, h = 6.8f, left = cx - w / 2, top = cy - 3.4f;
        rect(left, top, w, h, PROGRESS_BG);
        rect(left, top, w * Math.max(0, Math.min(1, ratio)), h, PROGRESS_BAR);
        // contour : ligne de 1 px centrée sur le rectangle (-23,3 ; -3,35) - (23,3 ; 3,4)
        float oy = cy - 3.35f, oh = 6.75f;
        rect(left - 0.5f, oy - 0.5f, w + 1, 1, Color.BLACK);
        rect(left - 0.5f, oy + oh - 0.5f, w + 1, 1, Color.BLACK);
        rect(left - 0.5f, oy - 0.5f, 1, oh + 1, Color.BLACK);
        rect(left + w - 0.5f, oy - 0.5f, 1, oh + 1, Color.BLACK);
        batch.setColor(Color.WHITE);
    }

    private static final Color PROGRESS_BG = new Color(0x990000ff), PROGRESS_BAR = new Color(0xff0000ff);

    /** Rectangle plein en coordonnées Flash du document (y vers le bas). */
    private void rect(float x, float y, float w, float h, Color c) {
        batch.setColor(c);
        batch.draw(white, x, LevelRenderer.DOC_HEIGHT - y - h, w, h);
    }

    /** Niveaux aquatiques : bulles derrière les joueurs et ennemis qui bougent (Physics.endUpdate, 10 % par cycle). */
    private void aquaBubbles(RenderFrame f) {
        if (!f.aqua || f.ids == null) return;
        for (int i = 0; i < f.ids.length; i++) {
            if ((f.extras[i] & (1 << 8)) == 0 || rng.nextInt(100) > 10) continue;
            particles.spawn(hammerfest.render.ParticleSystem.BUBBLE,
                    f.xs[i] + rng.nextInt(Const.CASE_WIDTH) * (rng.nextBoolean() ? 1 : -1),
                    f.ys[i] - rng.nextInt(Const.CASE_HEIGHT), 1, Double.NaN);
        }
    }

    /**
     * Étoiles autour des portails (GameMechanics : champs portail, GameMode : portails flottants) : une chance
     * sur 5 par cycle et par portail, taille 30 à 99 %.
     */
    private void portalStars(RenderFrame f) {
        for (int[] p : levelRenderer.portalFields()) {
            if (rng.nextInt(5) != 0) continue;
            float s = (rng.nextInt(70) + 30) / 100f;
            fx.attach("hammer_fx_star", p[0] * Const.CASE_WIDTH + Const.CASE_WIDTH * 0.5 + rng.nextInt(15) * (rng.nextInt(2) * 2 - 1),
                    p[1] * Const.CASE_HEIGHT + Const.CASE_WIDTH * 0.5 + rng.nextInt(15) * (rng.nextInt(2) * 2 - 1), s);
        }
        for (int i = 0; f.portals != null && i + 1 < f.portals.length; i += 2) {
            if (rng.nextInt(5) != 0) continue;
            float s = (rng.nextInt(70) + 30) / 100f;
            fx.attach("hammer_fx_star", f.portals[i] + rng.nextInt(25) * (rng.nextInt(2) * 2 - 1),
                    f.portals[i + 1] + rng.nextInt(25) * (rng.nextInt(2) * 2 - 1), s);
        }
    }

    /** Pistes du Loader d'origine : music.mp3, boss.mp3, hurryUp.mp3. */
    private static final String[] MUSICS = {"music", "boss", "hurryUp"};

    // ------------------------------------------------------------------ dessin

    /** Zone de jeu retournée (objets spéciaux 30 / 31) pour l'image en cours : voir {@link #viewX} et {@link #viewY}. */
    private boolean viewFlipX, viewFlipY;

    /**
     * Abscisse du document où se voit un point de la zone de jeu (x du document), une fois la zone retournée : pour
     * les textes et effets dessinés avec l'interface (restés droits) mais accrochés à une entité.
     */
    private float viewX(float docX) {
        return viewFlipX ? LevelRenderer.DOC_WIDTH - docX : docX;
    }

    /** Ordonnée Flash (vers le bas) où se voit un point de la zone de jeu, une fois la zone retournée. */
    private float viewY(float flashY) {
        return viewFlipY ? LevelRenderer.GAME_HEIGHT - flashY : flashY;
    }

    public void render(RenderFrame f) {
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        sprites.update(); // atlas à la demande : fin d'un chargement, libération des inutilisés
        if (shownKey == null) return; // niveau pas encore reçu
        // première image : variantes des joueurs chargées sans attendre (pas de clip de repli au départ)
        sprites.syncLoad = firstFrame;
        firstFrame = false;
        sprites.animClock = f.cycle;
        fitScoreBars(f);
        viewport.apply();
        float shakeX = 0, shakeY = 0;
        // GameMode.main : le tremblement avance avec la partie (figé en pause et sur la carte) ; désactivable (Options)
        if (f.shakeTimer > 0 && f.shakeTotal > 0 && !paused && !mapOpen && app.save.screenShake) {
            float amp = f.shakePower * f.shakeTimer / f.shakeTotal;
            shakeX = (float) ((Math.random() * 2 - 1) * amp);
            shakeY = (float) ((Math.random() * 2 - 1) * amp);
        }
        // GameMode.main, mode aquatique : l'ondulation impose le _y du jeu (remplace le tremblement vertical)
        boolean wave = f.aqua && !f.flipY;
        if (wave) shakeY = 0;
        viewport.getCamera().position.add(-shakeX, shakeY, 0);
        viewport.getCamera().update();
        // zone de jeu, éventuellement en miroir (objets spéciaux 30 / 31) ; l'interface reste droite. À l'envers, seule
        // la zone de jeu (GAME_HEIGHT, au-dessus de la barre du bas) est retournée sur place : y' = 2 DOC_HEIGHT -
        // GAME_HEIGHT - y. L'original retournait tout le clip du jeu autour de GAME_HEIGHT + 20 (barre et bandeau
        // passaient en haut) : choix du portage, l'interface reste en bas.
        viewFlipX = f.flipX;
        viewFlipY = f.flipY;
        com.badlogic.gdx.math.Matrix4 worldMatrix = viewport.getCamera().combined.cpy();
        if (f.flipX) worldMatrix.translate(LevelRenderer.DOC_WIDTH, 0, 0).scale(-1, 1, 1);
        if (f.flipY) worldMatrix.translate(0, 2 * LevelRenderer.DOC_HEIGHT - LevelRenderer.GAME_HEIGHT, 0).scale(1, -1, 1);
        if (wave) aquaWave(worldMatrix, f.aquaWave);
        batch.setProjectionMatrix(worldMatrix);
        batch.begin();
        if (f.specialBgId != shownBgId) { // View.attachSpecialBg : le clip du fond repart de sa 1re image
            shownBgId = f.specialBgId;
            bgBorn = f.cycle;
        }
        if (f.specialBgId >= 0) {
            long age = Math.max(0, f.cycle - bgBorn);
            int subFrames = Math.max(1, sprites.frames("hammer_special_bg", f.specialBgId));
            int sub = f.specialBgSub >= 0 ? f.specialBgSub + 1 : (int) (age % subFrames) + 1;
            levelRenderer.specialBg = new int[]{f.specialBgId, sub};
            levelRenderer.specialBgAge = age;
        } else {
            levelRenderer.specialBg = null;
        }
        if (f.scroll >= 0) {
            drawScroll(f, worldMatrix);
        } else {
            levelRenderer.render(batch);
            drawDecors(f, true); // _sprite_back
            drawStormClouds(f, false); // talisman scorpide : DP_SPRITE_BACK_LAYER
            drawFloatingPortals(f);
            drawEntities(f);
            drawStickers(f, false);
            particles.render(batch, LevelRenderer.X_OFFSET, LevelRenderer.DOC_HEIGHT);
            fx.render(batch, LevelRenderer.X_OFFSET, LevelRenderer.DOC_HEIGHT);
            drawStickers(f, true);
            drawExtendSeqs();
            // colonnes (View._top, DP_TOP_LAYER) puis décors du dessus (_sprite_top, DP_SPRITE_TOP_LAYER) : les
            // rochers du niveau 1 recouvrent le haut des colonnes
            levelRenderer.renderSides(batch);
            drawDecors(f, false);
            drawStormClouds(f, true); // DP_SPRITE_TOP_LAYER
            drawExitAndPointer(f);
        }
        // barre du bas : interface, jamais retournée (ondule seulement avec le niveau)
        if (f.flipX || f.flipY) {
            com.badlogic.gdx.math.Matrix4 barMatrix = viewport.getCamera().combined.cpy();
            if (wave) aquaWave(barMatrix, f.aquaWave);
            batch.setProjectionMatrix(barMatrix);
        }
        levelRenderer.renderBottomBar(batch);
        batch.end();

        List<float[]> holes = new ArrayList<>();
        for (int i = 0; f.holes != null && i + 2 < f.holes.length; i += 3) {
            holes.add(new float[]{LevelRenderer.X_OFFSET + f.holes[i], f.holes[i + 1], f.holes[i + 2]});
        }
        darknessRenderer.render(batch, worldMatrix, viewport, f.darkness, holes);
        if (f.aqua) drawWaterTint(worldMatrix);

        // interface du jeu (dans le clip de GameMode : elle ondule avec le niveau)
        com.badlogic.gdx.math.Matrix4 hudMatrix = viewport.getCamera().combined.cpy();
        if (wave) aquaWave(hudMatrix, f.aquaWave);
        batch.setProjectionMatrix(hudMatrix);
        batch.begin();
        drawMessage(f);
        drawKeyMessage();
        drawItemName(f);
        drawHud(f);
        // jauge du GameManager (hors du clip du jeu : ni ondulation ni teinte)
        if (!Float.isNaN(f.progress)) {
            batch.setProjectionMatrix(viewport.getCamera().combined);
            drawProgress(f.progress);
        }
        batch.end();
        viewport.getCamera().position.add(shakeX, -shakeY, 0);
        viewport.getCamera().update();
    }

    /** Cycle d'apparition des nuages du talisman scorpide, -1 = absents. */
    private long cloudsBorn = -1;

    /**
     * SpecialManager, objet 84 : deux clips hammer_fx_clouds en (0, 0) du jeu, l'un sous les entités (speed 0,5,
     * _y + 9, flou de 4 px non reproduit), l'autre par-dessus (speed 1). Script du clip : chaque bande $ci part à
     * x = -largeur / 3, recule de speed × (1 - 0,3 i) par image (40 images/s) et avance d'un tiers de sa largeur
     * quand elle passe -2/3 (bande faite de 3 nuages identiques).
     */
    private void drawStormClouds(RenderFrame f, boolean top) {
        boolean on = false;
        for (int i = 0; f.ids != null && i < f.ids.length; i++) on |= (f.extras[i] & RenderFrame.EXTRA_CLOUDS) != 0;
        if (!on) {
            cloudsBorn = -1;
            return;
        }
        if (cloudsBorn < 0) cloudsBorn = f.cycle;
        long n = Const.clipAge(Math.max(0, f.cycle - cloudsBorn));
        float speed = top ? 1f : 0.5f, y = top ? 0 : 9;
        for (int i = 0; i < 2; i++) {
            String part = "$c" + i;
            float third = sprites.partWidth("hammer_fx_clouds", part) / 3;
            if (third <= 0) continue;
            float x = -third - (float) ((n * speed * (1 - 0.3 * i)) % third);
            sprites.drawPart(batch, "hammer_fx_clouds", part, 1, LevelRenderer.X_OFFSET + x, y, 1, 1, Float.NaN,
                    LevelRenderer.DOC_HEIGHT);
        }
    }

    /** Fond spécial affiché (-1 = aucun) et cycle de son apparition. */
    private int shownBgId = -1;
    private long bgBorn;

    private final com.badlogic.gdx.math.Rectangle scissor = new com.badlogic.gdx.math.Rectangle();
    private final com.badlogic.gdx.math.Rectangle docArea =
            new com.badlogic.gdx.math.Rectangle(0, 0, LevelRenderer.DOC_WIDTH, LevelRenderer.DOC_HEIGHT);

    /**
     * ViewManager.update (fl_scrolling) : le nouveau niveau monte du bas (y = 500 x (1 - sin a)) et la vue clonée
     * du niveau quitté (fond, dalles, décors, colonnes ; pas les champs) le précède (y = -500 x sin a), par-dessus.
     * Partie verrouillée : ni entités ni effets. Dessin limité au document (le second bandeau reste net).
     */
    private void drawScroll(RenderFrame f, com.badlogic.gdx.math.Matrix4 worldMatrix) {
        float s = (float) Math.sin(f.scroll);
        batch.flush();
        ScissorStack.calculateScissors(viewport.getCamera(), viewport.getScreenX(), viewport.getScreenY(),
                viewport.getScreenWidth(), viewport.getScreenHeight(), batch.getTransformMatrix(), docArea, scissor);
        boolean clipped = ScissorStack.pushScissors(scissor);
        // ViewManager.update : décalages de la nouvelle vue et de la vue clonée (fake) ; fondu : fake qui s'efface
        float viewX = 0, viewY = 0, fakeX = 0, fakeY = 0, fakeAlpha = 1, w = Const.GAME_WIDTH + 20;
        if (f.scrollKind == Game.TRANSITION_RIGHT) { // portail à droite : le niveau arrive par la droite
            viewX = w * (1 - s);
            fakeX = -w * s;
        } else if (f.scrollKind == Game.TRANSITION_LEFT) {
            viewX = -w * (1 - s);
            fakeX = w * s;
        } else if (f.scrollKind == Game.TRANSITION_FADE) { // fake._alpha -= FADE_SPEED (flou non reproduit)
            fakeAlpha = 1 - f.scroll / (float) (Math.PI / 2);
        } else {
            viewY = -Const.GAME_HEIGHT * (1 - s);
            fakeY = Const.GAME_HEIGHT * s;
        }
        batch.setProjectionMatrix(worldMatrix.cpy().translate(viewX, viewY, 0));
        levelRenderer.render(batch);
        drawDecors(f, true);
        levelRenderer.renderSides(batch);
        drawDecors(f, false);
        batch.setProjectionMatrix(worldMatrix.cpy().translate(fakeX, fakeY, 0));
        batch.setColor(1, 1, 1, Math.max(0, fakeAlpha));
        prevRenderer.renderSnapshot(batch);
        if (prevDecors != null) drawDecors(prevDecors, true);
        prevRenderer.renderSides(batch);
        if (prevDecors != null) drawDecors(prevDecors, false);
        batch.setColor(Color.WHITE);
        batch.flush();
        if (clipped) ScissorStack.popScissors();
        batch.setProjectionMatrix(worldMatrix);
    }

    /** Variantes du joueur exportées (PlayerVariants), chacune aussi avec la carotte d'Igor ({@code <v>-carot}). */
    private static final String[] PLAYER_LIBS = {"sandy", "soccer1", "soccer2", "igor",
            "head2", "head3", "head4", "head5", "head6", "igor-chourou", "sandy-chourou",
            "head2-chourou", "head3-chourou", "head4-chourou", "head5-chourou", "head6-chourou",
            "igor-lock", "sandy-lock", "head2-lock", "head3-lock", "head4-lock", "head5-lock", "head6-lock",
            "soccer1-crown", "soccer1-lose", "soccer2-crown", "soccer2-lose",
            "igorette", "igorette-chourou", "igorette-lock", "sandette", "sandette-chourou", "sandette-lock"};

    /**
     * Bibliothèques chargées à la demande : 66 variantes du joueur (8 Mo de texture chacune, 1 à 4 portées) et ending
     * (fin du jeu) ; avant, toutes étaient chargées au début de la partie (740 Mo de textures).
     */
    private static String[] lazySpriteLibs() {
        java.util.List<String> libs = new java.util.ArrayList<>(java.util.List.of("ending"));
        java.util.Collections.addAll(libs, PLAYER_LIBS);
        for (String v : PLAYER_LIBS) libs.add(v + "-carot");
        return libs.toArray(new String[0]);
    }

    /** Costume du joueur (skin) → variante exportée du clip (PlayerVariants), si ses images sont présentes. */
    private static final String[] PLAYER_VARIANTS = {null, null, "hammer_player_sandy", "hammer_player_soccer1", "hammer_player_soccer2"};

    /** Écharpe aux couleurs de l'arme en cours. */
    private final hammerfest.render.ScarfShader scarf = new hammerfest.render.ScarfShader();
    /** Cycle d'apparition de chaque entité (identifiant) : horloge de ses clips qui jouent tout seuls. */
    private final java.util.Map<Integer, Long> births = new java.util.HashMap<>();
    /** État affiché de chaque entité et cycle où il a commencé : départ des clips qui ne jouent qu'une fois. */
    private final java.util.Map<Integer, long[]> states = new java.util.HashMap<>();
    /** Filtre de couleur des entités (setColorHex). */
    private final hammerfest.render.TintShader tint = new hammerfest.render.TintShader();
    /**
     * Boule de feu du hurry up (FireBall.endUpdate) : corps animé tourné de l'angle de déplacement,
     * yeux à l'image round(angle / 360 × nombre d'images) + 1.
     */
    private boolean drawFireBall(RenderFrame f, int i, String link, float x) {
        if (!"hammer_bad_fireball".equals(link)) return false;
        int bodyFrames = sprites.partFrames(link, "body"), eyeFrames = sprites.partFrames(link, "eyes");
        if (bodyFrames == 0 || eyeFrames == 0) return false;
        float ang = f.subTransforms != null ? f.subTransforms[i * 5 + 4] % 360 : 270;
        float sx = f.xscales[i] * f.scales[i], sy = f.scales[i];
        sprites.drawPart(batch, link, "body", (int) (Const.clipAge(sprites.animClock) % bodyFrames) + 1, x, f.ys[i], sx, sy, ang,
                LevelRenderer.DOC_HEIGHT);
        sprites.drawPart(batch, link, "eyes", Math.round(ang / 360f * eyeFrames) + 1, x, f.ys[i], sx, sy, Float.NaN,
                LevelRenderer.DOC_HEIGHT);
        return true;
    }

    /**
     * Ballon géant de l'objet 3 (hammer_supa_ball) : script du clip b._rotation += 3 à chaque image, le ballon « b »
     * (retiré de l'image, FreezeNested.HIDDEN_CHILDREN) tourne sur lui-même (angle de la simulation, subRotation) ;
     * renvoie false pour que l'image du clip, son reflet fixe, soit dessinée par-dessus.
     */
    private boolean drawSupaBall(RenderFrame f, int i, String link, float x) {
        if (!"hammer_supa_ball".equals(link) || sprites.partFrames(link, "b") == 0) return false;
        float ang = f.subTransforms != null ? f.subTransforms[i * 5 + 4] % 360 : 0;
        float sx = f.xscales[i], sy = f.scales[i]; // xscale porte déjà scale(220) (Entity.scale)
        sprites.drawPart(batch, link, "b", 1, x, f.ys[i], sx, sy, ang, LevelRenderer.DOC_HEIGHT);
        return false;
    }

    private final float[] clipBox = new float[4];

    /** Halo des torches (clip 66, cercles blancs en mode « overlay ») : éclaircit ce qu'il recouvre. */
    private final com.badlogic.gdx.graphics.Texture torchGlow = torchGlowTexture();
    private final float[] torchBounds = new float[4];

    /**
     * Cercles du clip 66 (diamètre 118 px) : opacités 30 % (rayon 37), 15 % (52) et 10 % (59). En mode overlay
     * du blanc sur une couleur sombre la multiplie par (1 + opacité) : la texture porte cette opacité en couleur.
     */
    private static com.badlogic.gdx.graphics.Texture torchGlowTexture() {
        int size = 118;
        com.badlogic.gdx.graphics.Pixmap p = new com.badlogic.gdx.graphics.Pixmap(size, size,
                com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                double r = Math.hypot(x + 0.5 - size / 2.0, y + 0.5 - size / 2.0);
                float k = r <= 37 ? 0.30f : r <= 52 ? 0.15f : r <= 59 ? 0.10f : 0;
                p.setColor(k, k, k, 1);
                p.drawPixel(x, y);
            }
        }
        com.badlogic.gdx.graphics.Texture t = new com.badlogic.gdx.graphics.Texture(p);
        p.dispose();
        return t;
    }

    /**
     * Variante du clip du joueur : déguisement d'Igor (têtes 2 à 6), sinon selon le costume ; collier de Poils de
     * Chourou (suffixe -chourou) seulement si l'objet est actif. Les variantes exportées cachent le collier ; la
     * carotte d'Igor (Player.fl_carot, suffixe -carot) s'ajoute à la variante choisie.
     */
    private String playerLinkage(String link, int extra) {
        int skin = extra & 0xff, head = (extra >> 9) & 0x7f;
        boolean chourou = (extra & (1 << 24)) != 0;
        boolean noWeapon = ((extra >> 16) & 0xff) == 0; // arme -1 : écharpe grise et cadenas
        String v;
        if (skin <= 1 && head >= 2 && head <= 6) v = "hammer_player_head" + head;
        else if (skin <= 1 && head == Const.HEAD_IGORETTE) v = "hammer_player_igorette";
        else if (skin == 2 && head == Const.HEAD_SANDETTE) v = "hammer_player_sandette";
        else if (skin < PLAYER_VARIANTS.length && PLAYER_VARIANTS[skin] != null) v = PLAYER_VARIANTS[skin];
        else v = "hammer_player_igor";
        String mood = "";
        if (skin == 3 || skin == 4) { // SoccerFest : couronne du buteur, tête basse contre son camp
            mood = head == 9 || head == 12 ? "-crown" : head == 8 || head == 11 ? "-lose" : "";
            // ces têtes ne durent qu'un instant après un but : atlas prêts dès le début du match
            String carot = (extra & RenderFrame.EXTRA_CAROT) != 0 ? "-carot" : "";
            sprites.prefetch(v + "-crown" + carot);
            sprites.prefetch(v + "-lose" + carot);
        }
        if (!mood.isEmpty() && sprites.has(v + mood)) v += mood;
        else if (noWeapon && sprites.has(v + "-lock")) v += "-lock";
        else if (chourou && sprites.has(v + "-chourou")) v += "-chourou";
        else if (!sprites.has(v)) return link;
        if ((extra & RenderFrame.EXTRA_CAROT) != 0 && sprites.has(v + "-carot")) return v + "-carot";
        return v;
    }

    /**
     * Lueur de l'entité i (GlowFilter du bonbon fantôme : force 100, flou 2) : sa silhouette dans la couleur de la
     * lueur, décalée d'1 px dans les 4 directions, sous le dessin, d'où un contour d'environ 1 px.
     */
    private void drawGlow(RenderFrame f, int i, String link, float x, com.badlogic.gdx.graphics.glutils.ShaderProgram shader) {
        int g = f.glows[i];
        if (tint.forTint(batch, 100 << 24 | (g & 0xffffff)) == null) return;
        batch.setColor(1, 1, 1, f.alphas[i] * Math.min(100, (g >>> 24) & 0xff) / 100f);
        sprites.innerRotation = f.innerRotations != null ? f.innerRotations[i] : Float.NaN;
        for (int k = 0; k < 4; k++) {
            float ox = k == 0 ? -1 : k == 1 ? 1 : 0, oy = k == 2 ? -1 : k == 3 ? 1 : 0;
            sprites.draw(batch, link, f.anims[i], f.subs[i], x + ox, f.ys[i] + oy,
                    f.xscales[i], f.scales[i], f.rotations[i], LevelRenderer.DOC_HEIGHT, f.subTransforms, i * 5);
        }
        sprites.innerRotation = Float.NaN;
        // retour au shader de l'entité (écharpe du joueur, teinte) ou à celui par défaut
        if (shader != null) {
            if (f.tints != null && f.tints[i] != 0 && !(i >= f.backEntities && i < f.backEntities + f.playerEntities)) {
                tint.forTint(batch, f.tints[i]);
            } else {
                int weapon = ((f.extras[i] >> 16) & 0xff) - 1;
                scarf.forWeapon(batch, weapon);
            }
        } else {
            batch.setShader(null);
        }
    }

    private void drawEntities(RenderFrame f) {
        if (f.ids == null) return;
        int firstPlayer = f.backEntities, endPlayers = firstPlayer + f.playerEntities; // joueurs : [first, end)
        if (f.playerEntities == 0) drawShields(f);
        for (int i = 0; i < f.ids.length; i++) {
            if (i == f.bombEntities) drawIceAndNinja(f); // DP_BADS, sous les bombes (DP_BOMBS)
            String link = f.links[i];
            com.badlogic.gdx.graphics.glutils.ShaderProgram shader = null;
            if (i >= firstPlayer && i < endPlayers) {
                String chosen = playerLinkage(link, f.extras[i]);
                if (chosen.equals(link)) {
                    // variante voulue en cours de chargement (chapeau changé…) : la précédente en attendant
                    String prev = lastPlayerLink.get(f.ids[i]);
                    if (prev != null && sprites.has(prev)) chosen = prev;
                } else {
                    lastPlayerLink.put(f.ids[i], chosen);
                }
                link = chosen;
                int weapon = ((f.extras[i] >> 16) & 0xff) - 1;
                if (weapon != 1) shader = scarf.forWeapon(batch, weapon); // bombe classique : l'écharpe est déjà violette
            }
            float x = LevelRenderer.X_OFFSET + f.xs[i];
            // clips qui jouent tout seuls : depuis l'apparition de l'entité (pièce qui rebondit puis tourne)
            Long born = births.get(f.ids[i]);
            if (born == null) births.put(f.ids[i], born = (long) f.cycle);
            sprites.animClock = Math.max(0, f.cycle - born);
            long[] state = states.get(f.ids[i]);
            if (state == null || state[0] != f.anims[i]) {
                states.put(f.ids[i], state = new long[]{f.anims[i], state == null ? born : (long) f.cycle});
            }
            sprites.stateClock = Math.max(0, f.cycle - state[1]);
            if (shader == null && f.tints != null && f.tints[i] != 0) shader = tint.forTint(batch, f.tints[i]); // posé par forTint
            if (f.glows != null && f.glows[i] != 0) drawGlow(f, i, link, x, shader);
            batch.setColor(1, 1, 1, f.alphas[i]);
            sprites.innerRotation = f.innerRotations != null ? f.innerRotations[i] : Float.NaN;
            sprites.visibleParts.clear(); // couches à la demande : balle de la fraise, morceaux du tas de la framboise
            if ((f.extras[i] & RenderFrame.EXTRA_BALL) != 0) sprites.visibleParts.add("balle");
            if ((f.extras[i] & RenderFrame.EXTRA_O1) != 0) sprites.visibleParts.add("o1");
            if ((f.extras[i] & RenderFrame.EXTRA_O2) != 0) sprites.visibleParts.add("o2");
            boolean drawn = drawFireBall(f, i, link, x) || drawSupaBall(f, i, link, x)
                    || sprites.draw(batch, link, f.anims[i], f.subs[i], x, f.ys[i],
                    f.xscales[i], f.scales[i], f.rotations[i], LevelRenderer.DOC_HEIGHT, f.subTransforms, i * 5);
            sprites.innerRotation = Float.NaN;
            sprites.visibleParts.clear();
            if (shader != null) batch.setShader(null);
            if (!drawn) { // sprites non exportés : silhouette provisoire
                batch.setColor(0.95f, 0.95f, 1f, 1f);
                batch.draw(white, x - 10, LevelRenderer.DOC_HEIGHT - f.ys[i], 20, 20);
            }
            batch.setColor(Color.WHITE);
            if (i == endPlayers - 1 && f.playerEntities > 0) drawShields(f); // bulles juste au-dessus des joueurs
        }
        sprites.stateClock = -1;
        sprites.animClock = f.cycle;
        if (births.size() > 512) { // oubli des entités disparues
            java.util.Set<Integer> alive = new java.util.HashSet<>();
            for (int id : f.ids) alive.add(id);
            births.keySet().retainAll(alive);
            states.keySet().retainAll(alive);
        }
        if (f.bombEntities >= f.ids.length) drawIceAndNinja(f);
    }

    /** Blocs de glace et icônes ninja (Bad.freeze / Bad.mt, DP_BADS) : par-dessus les ennemis, sous les bombes. */
    private void drawIceAndNinja(RenderFrame f) {
        sprites.animClock = f.cycle;
        sprites.stateClock = -1;
        for (int i = 0; f.ice != null && i + 3 < f.ice.length; i += 4) {
            batch.setColor(1, 1, 1, 0.85f);
            sprites.draw(batch, "hammer_bad_ice", -1, 1, LevelRenderer.X_OFFSET + f.ice[i], f.ice[i + 1],
                    f.ice[i + 2], f.ice[i + 3], LevelRenderer.DOC_HEIGHT);
            batch.setColor(Color.WHITE);
        }
        for (int i = 0; f.ninja != null && i + 2 < f.ninja.length; i += 3) {
            sprites.draw(batch, "hammer_interf_ninjaIcon", -1, (int) f.ninja[i + 2], LevelRenderer.X_OFFSET + f.ninja[i],
                    f.ninja[i + 1], 1, 1, LevelRenderer.DOC_HEIGHT);
        }
    }

    /** Bulles de bouclier (hammer_player_shield en boucle). */
    private void drawShields(RenderFrame f) {
        // bulle : formation (images 1 à 18) une fois, puis boucle à partir de l'étiquette « loop »
        for (int i = 0; f.shields != null && i + 2 < f.shields.length; i += 3) {
            sprites.draw(batch, "hammer_player_shield", -1, sprites.playFrame("hammer_player_shield", (long) f.shields[i + 2]),
                    LevelRenderer.X_OFFSET + f.shields[i], f.shields[i + 1], 1, 1, LevelRenderer.DOC_HEIGHT);
        }
    }

    /** Portails flottants ouverts par script (hammer_portal), avec leur flottement. */
    private void drawFloatingPortals(RenderFrame f) {
        int frames = Math.max(1, sprites.frames("hammer_portal", -1));
        for (int i = 0; f.portals != null && i + 1 < f.portals.length; i += 2) {
            float bob = (float) (2 * Math.sin(f.cycle * 0.1));
            sprites.draw(batch, "hammer_portal", -1, 1 + f.cycle % frames,
                    LevelRenderer.X_OFFSET + f.portals[i], f.portals[i + 1] + bob, 1, 1, LevelRenderer.DOC_HEIGHT);
        }
    }

    /** levels.View.xOffset. */
    private static final float VIEW_X_OFFSET = 10;

    /** Décors posés par le script du niveau (e_mc), calques _sprite_back/_sprite_top décalés de -xOffset. */
    private void drawDecors(RenderFrame f, boolean back) {
        if (f.decorLinks == null) return;
        for (int i = 0; i < f.decorLinks.length; i++) {
            if (((f.decorFlags[i] & 1) != 0) != back) continue;
            sprites.draw(batch, f.decorLinks[i], -1, f.decorFrames[i], LevelRenderer.X_OFFSET - VIEW_X_OFFSET + f.decorXs[i],
                    f.decorYs[i], (f.decorFlags[i] & 2) != 0 ? -1 : 1, 1, LevelRenderer.DOC_HEIGHT);
            if ("torch".equals(f.decorLinks[i])) drawTorchGlow(f, i);
        }
    }

    /**
     * Halo de la torche : présent sur toutes les images jouées de la flamme (clip 72 : l'image 8, qui le retire,
     * saute aussitôt à l'image 1 ou 2).
     */
    private void drawTorchGlow(RenderFrame f, int i) {
        if (!sprites.clipRect("torch", torchBounds)) return;
        float flip = (f.decorFlags[i] & 2) != 0 ? -1 : 1;
        float cx = LevelRenderer.X_OFFSET - VIEW_X_OFFSET + f.decorXs[i] + flip * (torchBounds[0] + torchBounds[2] / 2);
        float cy = f.decorYs[i] + torchBounds[1] + torchBounds[3] / 2;
        batch.setBlendFunction(GL20.GL_DST_COLOR, GL20.GL_ONE);
        batch.draw(torchGlow, cx - 59, LevelRenderer.DOC_HEIGHT - cy - 59, 118, 118);
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    private int popVersion = -1;
    private int popFrame = 1;
    private static final Color POP_TEXT = new Color(82 / 255f, 60 / 255f, 37 / 255f, 1f);
    /** Couleur du champ du parchemin (216, 190, 169). */
    private static final Color POP_FIELD = new Color(216 / 255f, 190 / 255f, 169 / 255f, 1f);

    /** Message du script (GameMode.attachPop) : parchemin « hammer_interf_pop » qui glisse en place (10 images). */
    private void drawMessage(RenderFrame f) {
        String text = f.messageText;
        if (f.messageKey != null) text = app.data.lang.plain(f.messageKey);
        if (text == null || text.isEmpty()) return;
        if (popVersion != f.messageVersion) {
            popVersion = f.messageVersion;
            popFrame = 1;
        } else if (popFrame < 10 && !paused) {
            popFrame++;
        }
        float cx = LevelRenderer.X_OFFSET + Const.GAME_WIDTH * 0.5f;
        boolean drawn = sprites.draw(batch, "hammer_interf_pop", popFrame - 1, f.messageTuto ? 2 : 1,
                cx, 0, 1, 1, LevelRenderer.DOC_HEIGHT);
        float centerY = drawn ? sprites.subOffsetY("hammer_interf_pop", popFrame) : 40;
        // GameMode.attachPop : champ de 363 px centré, texte entre * en #f7e8d5, centré verticalement sur le sous-clip
        text = text.replaceAll("^[\\r\\n]+", "").replace("[", "[[");
        StringBuilder marked = new StringBuilder();
        boolean open = false;
        for (char c : text.toCharArray()) {
            if (c == '*') {
                marked.append(open ? "[]" : "[#F7E8D5]");
                open = !open;
            } else {
                marked.append(c);
            }
        }
        if (open) marked.append("[]");
        GlyphLayout layout = new GlyphLayout(popFont, marked, drawn ? POP_FIELD : Color.WHITE, 363,
                com.badlogic.gdx.utils.Align.center, true);
        if (!drawn) {
            batch.setColor(0.05f, 0.08f, 0.2f, 0.85f);
            batch.draw(white, 20, LevelRenderer.DOC_HEIGHT - 20 - layout.height - 16, 380, layout.height + 16);
            batch.setColor(Color.WHITE);
        }
        popFont.draw(batch, layout, cx - 179.5f, LevelRenderer.DOC_HEIGHT - centerY + layout.height * 0.5f + 2);
        if (f.messageTuto && drawn) { // en-tête : Lang 2, centré à y = sous-clip - 37
            GlyphLayout h = new GlyphLayout(headerFont, app.data.lang.plain("static.2"));
            headerFont.setColor(POP_TEXT);
            headerFont.draw(batch, h, cx - h.width / 2f, LevelRenderer.DOC_HEIGHT - (centerY - 37.3f));
            headerFont.setColor(Color.WHITE);
        }
    }

    /** Points gagnés (FxManager.attachScorePop, clip popScore) : position, texte, couleurs, cycles écoulés. */
    private static final class ScorePop {
        final float x, y;
        final String text;
        final int base, dark;
        int age;

        ScorePop(float x, float y, String text, int base, int dark) {
            this.x = x;
            this.y = y;
            this.text = text;
            this.base = base;
            this.dark = dark;
        }
    }

    private final List<ScorePop> popups = new ArrayList<>();
    /** Police des points par couleurs (texte, contour) : Franklin Gothic Heavy 11 px, GlowFilter de 2 px. */
    private final java.util.Map<Long, BitmapFont> popFonts = new java.util.HashMap<>();

    /**
     * Clip popScore (39 images à 40 images/s) : le champ « label » monte de 1,175 px par image depuis y - 11, puis
     * s'aplatit sur les 5 dernières (_yscale 81 → 7 %) ; texte centré, sans fondu.
     */
    private static final int POP_FRAMES = 39;
    private static final float[] POP_SQUASH = {0.8134f, 0.6269f, 0.4403f, 0.2537f, 0.0672f};

    private void tickPopups() {
        for (Iterator<ScorePop> it = popups.iterator(); it.hasNext(); ) {
            ScorePop p = it.next();
            if (Const.clipAge(++p.age) >= POP_FRAMES) it.remove();
        }
    }

    private void drawPopups() {
        for (ScorePop p : popups) {
            int frame = (int) Math.min(POP_FRAMES - 1, Const.clipAge(p.age)); // 0..38
            float labelY, sy = 1;
            if (frame < 34) {
                labelY = -11 - 1.175f * frame;
            } else {
                labelY = -49.8f - 0.875f * (frame - 33);
                sy = POP_SQUASH[frame - 34];
            }
            long key = ((long) p.base << 24) | p.dark;
            BitmapFont pf = popFonts.computeIfAbsent(key, k -> hammerfest.render.Fonts.load(
                    Gdx.files.internal("fonts/hammerfest.ttf"), 11, FONT_OVERSAMPLE, p.base, 1.5f, p.dark));
            hammerfest.render.Fonts.setScale(pf, 1, sy);
            // champ de -34,2 à 34,2 px, haut à -10,6 px du label (marge de 2 px), aplati vers le label
            float top = viewY(p.y) + labelY - 10.6f * sy; // zone retournée : accroche suivie, texte droit
            float cx = viewX(LevelRenderer.X_OFFSET + p.x);
            pf.draw(batch, p.text, cx - 60, LevelRenderer.DOC_HEIGHT - top, 120, com.badlogic.gdx.utils.Align.center, false);
        }
    }

    /** Data.formatNumber : chiffres groupés par 3 avec des points, sauf les nombres négatifs. */
    static String formatNumber(int n) {
        String txt = String.valueOf(n);
        if (txt.indexOf('-') < 0) {
            for (int i = txt.length() - 3; i > 0; i -= 3) txt = txt.substring(0, i) + "." + txt.substring(i);
        }
        return txt;
    }

    /** Barre de vie de Tuberculoz (verticale à gauche). */
    /**
     * Couches du clip hammer_interf_boss_bar (tools:bossBar) : socle, intérieur du tube en blanc (masque de barFade),
     * liquide rouge, bulbe et reflets ; cadrées dans le repère du clip à partir de (BAR_OX, BAR_OY), BAR_W × BAR_H px.
     */
    private final Texture[] bossBar = loadBossBar();
    private static final float BAR_OX = -143, BAR_OY = -9, BAR_W = 276, BAR_H = 27;
    /** Masque « bar » (forme 346 à x = -108,3) : de 1 à 228,7 px, mis à l'échelle bar._xscale = vies / LIVES. */
    private static final float BAR_X = -108.3f, BAR_MIN = 1, BAR_MAX = 228.7f;
    /** barFade : niveau de la barre avant le coup, et cycle du coup (éclair blanc qui s'efface en 6 images). */
    private float barShown = -1, barFadeFrom;
    private int barFadeCycle = Integer.MIN_VALUE;

    /**
     * Vies de la coop en ligne : chapeau de Sandy, Igorette et Sandette (tools:lifeIcons, 2 texels par pixel, recadrés)
     * à la place du cône d'Igor ; null si absents.
     */
    private final Texture[] lifeIcons = loadLifeIcons();
    /** Centre du cône de hammer_interf_life (image 23, repère du clip) et taille maximale d'une icône (px). */
    private static final float LIFE_CX = 10.9f, LIFE_CY = 7.65f, LIFE_MAX = 26;

    private static Texture[] loadLifeIcons() {
        String[] names = {"sandy", "igorette", "sandette"};
        Texture[] t = new Texture[names.length];
        for (int i = 0; i < names.length; i++) {
            com.badlogic.gdx.files.FileHandle fh = Gdx.files.internal("images/lives/" + names[i] + ".png");
            if (!fh.exists()) return null;
            t[i] = new Texture(fh);
            t[i].setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        }
        return t;
    }

    /** Une vie du joueur {@code pid} : chapeau de son personnage, centré sur le cône d'origine (clip posé en x, y). */
    private void drawLifeIcon(int pid, float x, float y) {
        Texture t = lifeIcons[pid - 1];
        float w = t.getWidth() / 2f, h = t.getHeight() / 2f, k = Math.min(1, Math.min(LIFE_MAX / w, LIFE_MAX / h));
        w *= k;
        h *= k;
        batch.draw(t, x + LIFE_CX - w / 2, LevelRenderer.DOC_HEIGHT - (y + LIFE_CY) - h / 2, w, h);
    }

    private static Texture[] loadBossBar() {
        String[] names = {"back", "tube", "red", "front"};
        Texture[] t = new Texture[names.length];
        for (int i = 0; i < names.length; i++) {
            com.badlogic.gdx.files.FileHandle fh = Gdx.files.internal("images/bossbar/" + names[i] + ".png");
            if (!fh.exists()) return null;
            t[i] = new Texture(fh);
            t[i].setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        }
        return t;
    }

    /**
     * Barre de vie de Tuberculoz (Tuberculoz.initBoss / updateBar) : clip tourné de -90° à (0, GAME_HEIGHT / 2), bulbe
     * en bas ; le liquide descend à chaque coup, le tube perdu flashe en blanc (barFade, son _xscale = l'ancien niveau).
     */
    private void drawBossBar(RenderFrame f) {
        if (f.bossRatio < 0) {
            barShown = -1;
            return;
        }
        if (barShown >= 0 && f.bossRatio < barShown) { // updateBar
            barFadeFrom = barShown;
            barFadeCycle = f.cycle;
        }
        barShown = f.bossRatio;
        if (bossBar == null) {
            float h = 300, bx = 2, by = LevelRenderer.DOC_HEIGHT / 2f - h / 2;
            batch.setColor(0, 0, 0, 0.6f);
            batch.draw(white, bx, by, 8, h);
            batch.setColor(1f, 0.35f, 0.1f, 1f);
            batch.draw(white, bx + 1, by + 1, 6, (h - 2) * f.bossRatio);
            batch.setColor(Color.WHITE);
            return;
        }
        com.badlogic.gdx.math.Matrix4 old = batch.getTransformMatrix().cpy();
        batch.setTransformMatrix(new com.badlogic.gdx.math.Matrix4()
                .translate(0, LevelRenderer.DOC_HEIGHT - Const.GAME_HEIGHT * 0.5f, 0).rotate(0, 0, 1, 90));
        barSlice(bossBar[0], BAR_OX, BAR_OX + BAR_W);
        long frame = Const.clipAge(f.cycle - (long) barFadeCycle) + 1; // image de barFade (gotoAndPlay("1"))
        if (frame >= 1 && frame <= 6) {
            batch.setColor(1, 1, 1, (7 - frame) / 6f);
            barSlice(bossBar[1], BAR_X + BAR_MIN, BAR_X + BAR_MAX * barFadeFrom);
            batch.setColor(Color.WHITE);
        }
        barSlice(bossBar[2], BAR_X + BAR_MIN * f.bossRatio, BAR_X + BAR_MAX * f.bossRatio);
        barSlice(bossBar[3], BAR_OX, BAR_OX + BAR_W);
        batch.setTransformMatrix(old);
    }

    /** Bande verticale du clip de la barre, de x0 à x1 (repère du clip, y Flash vers le bas → y local vers le haut). */
    private void barSlice(Texture t, float x0, float x1) {
        x0 = Math.max(x0, BAR_OX);
        x1 = Math.min(x1, BAR_OX + BAR_W);
        if (x1 <= x0) return;
        batch.draw(t, x0, -BAR_OY - BAR_H, x1 - x0, BAR_H, (x0 - BAR_OX) / BAR_W, 1, (x1 - BAR_OX) / BAR_W, 0);
    }

    /** Texte en bas à droite : « Echap : quitter » en solo, message de l'appelant en ligne. */
    public String footer = Tr.t("Echap : quitter");

    /** Touche F tenue : images par seconde en haut à droite (GameMode.getControls : Log.print). */
    public boolean showFps;
    private final BitmapFont fpsFont = loadFont(hammerfest.render.Fonts.verdana(), 11, false);

    /**
     * « N FPS » et « Performances: X% » (Timer.fps, 100 % à partir de 30 images par seconde), en blanc ombré, en
     * haut à droite de l'écran.
     */
    private void drawFps() {
        if (!showFps) return;
        int fps = Gdx.graphics.getFramesPerSecond();
        String[] lines = {fps + " FPS", Tr.t("Performances : ") + Math.min(100, Math.round(100f * fps / 30)) + "%"};
        float y = LevelRenderer.DOC_HEIGHT - 4;
        for (String l : lines) {
            GlyphLayout g = new GlyphLayout(fpsFont, l);
            float x = LevelRenderer.DOC_WIDTH - 6 - g.width;
            fpsFont.setColor(0, 0, 0, 0.8f);
            fpsFont.draw(batch, l, x + 1, y - 1);
            fpsFont.setColor(Color.WHITE);
            fpsFont.draw(batch, l, x, y);
            y -= fpsFont.getLineHeight();
        }
    }
    /** Partie en ligne : nom des autres joueurs (affiché à gauche du second bandeau), null hors ligne. */
    public String onlineWith;
    /** Partie en ligne : nom de chaque joueur par numéro, affiché au-dessus de son personnage au début de la partie. */
    public String[] playerNames;
    /** Durée de l'affichage des noms au début de la partie (cycles de jeu), dont une seconde de fondu. */
    static final int NAMES_CYCLES = Const.SECOND * 8;

    /** Partie en ligne : ping en ms (-1 pas encore mesuré ; chez l'hôte, le plus long des invités), affiché dans le second bandeau. */
    public java.util.function.IntSupplier ping;

    /** gui.GameInterface : vies (BASE_X, BASE_X_RIGHT, BASE_WIDTH), au plus 8 chapeaux puis « + ». */
    static final int MAX_LIVES = 8;
    private static final Color LEVEL_COLOR = new Color(231 / 255f, 224 / 255f, 235 / 255f, 1);
    private static final Color GLOW = new Color(0x70 / 255f, 0x65 / 255f, 0x8d / 255f, 1);

    /**
     * TEMPORAIRE (aide aux tests, touche 4 de GameScreen) : identifiants des ennemis dans l'ordre où les éliminer pour le
     * super-objet (Game.perfectOrder), null = pas d'affichage ; numéros jaunes si l'ordre est encore tenable, rouges sinon.
     */
    public java.util.List<Integer> debugOrder;
    public boolean debugOrderPossible;

    /**
     * Partie en ligne : nom de chaque joueur au-dessus de son personnage pendant les {@link #NAMES_CYCLES} premiers
     * cycles de la partie (cycles de l'hôte : pas aux niveaux suivants ni au retour d'un invité), puis fondu.
     */
    private void drawPlayerNames(RenderFrame f) {
        if (playerNames == null || f.playerIds == null || f.ids == null || f.cycle >= NAMES_CYCLES) return;
        float alpha = Math.min(1, (NAMES_CYCLES - f.cycle) / (float) Const.SECOND);
        hammerfest.render.Fonts.setScale(font, NAME_SCALE);
        float line = font.getCapHeight() + 6;
        java.util.List<float[]> placed = new java.util.ArrayList<>(); // centre, demi-largeur, haut des noms posés
        for (int pid = 0; pid < f.playerIds.length && pid < playerNames.length; pid++) {
            String name = playerNames[pid];
            if (name == null || name.isEmpty()) continue;
            for (int i = 0; i < f.ids.length; i++) {
                if (f.ids[i] != f.playerIds[pid]) continue;
                float x = viewX(LevelRenderer.X_OFFSET + f.xs[i]);
                // au-dessus du chapeau ; à l'envers, les pieds sont en haut : juste au-dessus des pieds
                float top = viewFlipY ? viewY(f.ys[i]) - 4 - line : f.ys[i] - NAME_ABOVE;
                GlyphLayout l = new GlyphLayout(font, name);
                // personnages superposés (même point d'apparition) : noms empilés
                for (boolean moved = true; moved; ) {
                    moved = false;
                    for (float[] p : placed) {
                        if (Math.abs(p[0] - x) < p[1] + l.width / 2 + 4 && Math.abs(p[2] - top) < line - 0.5f) {
                            top = p[2] - line;
                            moved = true;
                        }
                    }
                }
                placed.add(new float[] {x, l.width / 2, top});
                float tx = x - l.width / 2, ty = LevelRenderer.DOC_HEIGHT - top - 2;
                font.setColor(0, 0, 0, 0.85f * alpha);
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) if (dx != 0 || dy != 0) font.draw(batch, name, tx + dx, ty + dy);
                font.setColor(1, 1, 1, alpha);
                font.draw(batch, name, tx, ty);
                break;
            }
        }
        font.setColor(Color.WHITE);
        hammerfest.render.Fonts.setScale(font, 1f);
    }

    /** Taille des noms au-dessus des joueurs (police de l'interface). */
    private static final float NAME_SCALE = 0.8f;

    /** Hauteur du nom au-dessus des pieds du joueur (px). */
    private static final float NAME_ABOVE = 62;

    private void drawDebugOrder(RenderFrame f) {
        if (debugOrder == null || f.ids == null) return;
        Color c = debugOrderPossible ? new Color(1, 0.86f, 0.2f, 1) : new Color(1, 0.3f, 0.3f, 1);
        for (int k = 0; k < debugOrder.size(); k++) {
            int id = debugOrder.get(k);
            for (int i = 0; i < f.ids.length; i++) {
                if (f.ids[i] != id) continue;
                // dessiné avec l'interface (texte droit) : position de l'ennemi retournée comme la zone de jeu
                float x = viewX(LevelRenderer.X_OFFSET + f.xs[i]);
                // sous les pieds ; à l'envers les pieds sont en haut : texte juste au-dessus
                float top = viewFlipY ? viewY(f.ys[i]) - 3 - smallFont.getCapHeight() : f.ys[i] + 1;
                fieldText(smallFont, String.valueOf(k + 1), x - 20, x + 20, top, 2, c, 1, true);
                break;
            }
        }
    }

    private void drawHud(RenderFrame f) {
        drawDebugOrder(f);
        drawPlayerNames(f);
        drawBossBar(f);
        drawPopups();
        drawLevelPop(); // DP_INTERF : sous le bandeau (DP_TOP)
        if (!f.soccer) drawInterface(f);
        hudFx.render(batch, 0, LevelRenderer.DOC_HEIGHT); // effets du bandeau (lettres CRISTAL), par-dessus
        if (f.timeAttack) drawTimeAttack(f);
        if (f.bossRush && f.lastLevelTime >= 0 && f.levelCycle < Const.SECOND * 4) {
            font.draw(batch, app.data.lang.plain("static.39") + " +" + Game.formatTime(f.lastLevelTime), 20, 50);
        }
        if (f.soccer) {
            long t = f.matchRemainingMs / 1000;
            font.draw(batch, f.soccer0 + " - " + f.soccer1 + "    " + String.format("%d:%02d", t / 60, t % 60),
                    LevelRenderer.DOC_WIDTH / 2f - 40, 15);
        }
        drawAlert();
        drawPerfects();
        if (paused) {
            if (mapOpen) drawMap(f);
            else drawPauseHelp(f);
        }
        drawSecondBand(f);
        drawFps();
    }

    /**
     * Bandeau d'origine (gui.GameInterface) : clip hammer_interf_game en bas (image 1 solo, 2 à deux joueurs,
     * 3 Time Attack), lettres EXTEND ramassées, chapeaux des vies (8 au plus, puis « + »), score et niveau. À 3 et 4
     * joueurs (coop en ligne), une seconde barre identique dessous pour Igorette (à gauche) et Sandette (à droite).
     */
    private void drawInterface(RenderFrame f) {
        int np = f.names == null ? 0 : f.names.length;
        if (np == 0) return;
        int frame = f.timeAttack ? 3 : np > 1 ? 2 : 1;
        if (scoreBars > 1) { // fond violet (bord sombre de la barre) : pas de rangée noire entre et sous les deux barres
            fillRect(0, LevelRenderer.DOC_HEIGHT - 2, LevelRenderer.DOC_WIDTH, BAND_HEIGHT + 2, 0.506f, 0.427f, 0.576f, 1);
        }
        for (int bar = 0; bar < scoreBars; bar++) {
            float base = LevelRenderer.DOC_HEIGHT + bar * SCORE_BAR; // mc._y = DOC_HEIGHT, mc._x = -xOffset
            boolean clip = sprites.draw(batch, "hammer_interf_game", -1, frame, 0, base, 1, 1, LevelRenderer.DOC_HEIGHT);
            int h = bar == 0 ? 33 : SCORE_BAR; // sans les sprites : bandeau d'origine plein, puis la barre à deux
            if (!clip) fillRect(0, base - h, LevelRenderer.DOC_WIDTH, h, 0.18f, 0.15f, 0.25f, 1);
            drawScoreBar(f, frame, base, bar * 2, Math.min(np, bar * 2 + 2));
        }
    }

    /** Une barre de score : joueurs {@code first} (à gauche) à {@code end} exclu (à droite). */
    private void drawScoreBar(RenderFrame f, int frame, float base, int first, int end) {
        int np = f.names.length;
        // lettres EXTEND
        if (frame != 3) {
            for (int pid = first; pid < end; pid++) {
                int mask = f.extendMasks == null || pid >= f.extendMasks.length ? 0 : f.extendMasks[pid];
                for (int i = 0; i < 7; i++) {
                    if ((mask & (1 << i)) == 0) continue;
                    String part = "letter" + (pid - first) + "_" + i + (frame > 1 ? "#" + frame : "");
                    sprites.drawPart(batch, "hammer_interf_game", part, 1, 0, base, 1, 1, Float.NaN, LevelRenderer.DOC_HEIGHT);
                }
            }
        }
        // vies : chapeaux d'Igor ; en ligne, chapeau de chaque personnage (Sandy, Igorette, Sandette)
        boolean hats = onlineWith != null && lifeIcons != null && !f.soccer;
        if (!f.tutorial) {
            float baseX = frame == 3 ? 8 : 92, baseXRight = frame == 3 ? 386 : 300, baseW = frame == 3 ? 15 : 20;
            for (int pid = first; pid < end; pid++) {
                float w = np > 1 && frame != 3 ? 0.6f * baseW : baseW;
                float bx = baseX;
                boolean right = pid - first == 1;
                if (right) {
                    w = -w;
                    bx = baseXRight;
                }
                int v = Math.max(0, f.lives[pid]);
                for (int i = 0; i < Math.min(v, MAX_LIVES); i++) {
                    if (hats && pid > 0) drawLifeIcon(pid, bx + i * w, base - 19);
                    else sprites.draw(batch, "hammer_interf_life", -1, 23, bx + i * w, base - 19, 1, 1, LevelRenderer.DOC_HEIGHT);
                }
                if (v > MAX_LIVES) {
                    float mx = bx + w * MAX_LIVES - 4 - (right ? w : 0);
                    sprites.draw(batch, "hammer_interf_more", -1, 1, mx, base - 25, 1, 1, LevelRenderer.DOC_HEIGHT);
                }
            }
        }
        // textes aux champs du clip : score (et niveau en solo), temps en Time Attack
        if (frame == 1) {
            hudText(scoreText(f.scores[0]), 324.7f, 418.9f, base - 19.45f, 1, 1.15f, Color.WHITE);
            String lvl = shownLevel(f);
            hudText(lvl, 274.8f, 317.3f, base - 19.2f, 2, 1.15f, LEVEL_COLOR);
        } else if (frame == 2) {
            hudText(scoreText(f.scores[first]), 0.1f, 94.3f, base - 21.7f, 0, 0.95f, Color.WHITE);
            if (end > first + 1) hudText(scoreText(f.scores[first + 1]), 325.9f, 420.1f, base - 21.7f, 1, 0.95f, Color.WHITE);
        } else {
            hudText(Game.formatTime(f.chronoMs), 141.1f, 279.7f, base - 23.3f, 2, 1.45f, Color.WHITE);
        }
    }

    /** GameInterface.getScoreTxt : chiffres groupés par trois. */
    static String scoreText(long v) {
        String s = String.valueOf(v);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) b.append(' ');
            b.append(s.charAt(i));
        }
        return b.toString();
    }

    /** Texte d'un champ du clip, de x0 à x1, haut à {@code top} (document) ; aligné 0 gauche, 1 droite, 2 centre. */
    private void hudText(String text, float x0, float x1, float top, int align, float scale, Color color) {
        hammerfest.render.Fonts.setScale(font, scale);
        GlyphLayout l = new GlyphLayout(font, text);
        float x = align == 0 ? x0 + 2 : align == 1 ? x1 - 2 - l.width : (x0 + x1 - l.width) / 2f;
        float y = LevelRenderer.DOC_HEIGHT - top - 2;
        font.setColor(GLOW); // FxManager.addGlow
        font.draw(batch, text, x + 1, y - 1);
        font.draw(batch, text, x - 1, y + 1);
        font.setColor(color);
        font.draw(batch, text, x, y);
        font.setColor(Color.WHITE);
        hammerfest.render.Fonts.setScale(font, 1f);
    }

    /** Second bandeau, sous celui d'origine : niveau (et chrono), joueurs, aide. */
    private void drawSecondBand(RenderFrame f) {
        batch.setColor(0.08f, 0.06f, 0.12f, 1);
        if (scoreBars > 1) { // 3 et 4 joueurs : la seconde barre de score occupe le bandeau (fond violet, drawInterface)
            batch.setColor(Color.WHITE);
            return;
        }
        batch.draw(white, 0, -belowDoc(), LevelRenderer.DOC_WIDTH, BAND_HEIGHT);
        batch.setColor(Color.WHITE);
        float y = -belowDoc() + BAND_HEIGHT / 2f + 5;
        if (onlineWith != null) { // en ligne : joueur connecté à gauche, ping, comment quitter à droite
            font.setColor(LEVEL_COLOR);
            font.draw(batch, Tr.t("En ligne avec ") + onlineWith, 6, y);
            GlyphLayout q = new GlyphLayout(font, footer);
            float footerX = LevelRenderer.DOC_WIDTH - 6 - q.width;
            font.setColor(0.7f, 0.7f, 0.75f, 1);
            font.draw(batch, footer, footerX, y);
            if (ping != null) {
                int ms = ping.getAsInt();
                String text = Tr.t("Ping ") + (ms < 0 ? "..." : ms + " ms");
                // vert : fluide ; orange : léger retard ; rouge : saccades probables
                if (ms < 0) font.setColor(0.7f, 0.7f, 0.75f, 1);
                else if (ms < 80) font.setColor(0.45f, 0.9f, 0.45f, 1);
                else if (ms < 150) font.setColor(1f, 0.75f, 0.3f, 1);
                else font.setColor(1f, 0.4f, 0.35f, 1);
                GlyphLayout p = new GlyphLayout(font, text);
                font.draw(batch, text, footerX - 14 - p.width, y);
            }
            font.setColor(Color.WHITE);
            return;
        }
        String level = f.mainWorld ? Tr.t("Niveau ") + shownLevel(f) : sectorName(f.currentDim, f.levelId) + " " + shownLevel(f);
        if (f.bossRush || f.timeAttack) level += "   " + Game.formatTime(f.chronoMs);
        font.setColor(LEVEL_COLOR);
        font.draw(batch, level, 6, y);
        int np = f.names == null ? 0 : f.names.length;
        if (np > 1 || f.multi) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < np; i++) {
                if (i > 0) b.append("  /  ");
                b.append(f.names[i] == null || f.names[i].isEmpty() ? "J" + (i + 1) : f.names[i]);
            }
            GlyphLayout l = new GlyphLayout(font, b);
            font.setColor(Color.WHITE);
            font.draw(batch, b, (LevelRenderer.DOC_WIDTH - l.width) / 2f, y);
        }
        GlyphLayout fl = new GlyphLayout(font, footer);
        font.setColor(0.7f, 0.7f, 0.75f, 1);
        font.draw(batch, footer, LevelRenderer.DOC_WIDTH - 6 - fl.width, y);
        font.setColor(Color.WHITE);
    }

    // ------------------------------------------------------------------ pause et carte

    private void fillRect(float x, float yTop, float w, float h, float r, float g, float b, float a) {
        batch.setColor(r, g, b, a);
        batch.draw(white, x, LevelRenderer.DOC_HEIGHT - yTop - h, w, h);
        batch.setColor(Color.WHITE);
    }

    /** Lang.getSectorName : nom de la dernière zone nommée à ce niveau ou avant. */
    private String sectorName(int did, int lid) {
        for (int i = lid; i >= 0; i--) {
            String key = "level." + did + "." + i;
            if (app.data.lang.has(key)) return app.data.lang.plain(key);
        }
        return "";
    }

    private void centered(String text, float yTop) {
        GlyphLayout l = new GlyphLayout(font, text);
        font.draw(batch, text, (LevelRenderer.DOC_WIDTH - l.width) / 2f, LevelRenderer.DOC_HEIGHT - yTop);
    }

    /** Polices des champs de hammer_interf_instructions (Franklin Gothic Heavy, Satans, Verdana, tailles d'origine). */
    private final BitmapFont pauseTitleFont = loadFont(Gdx.files.internal("fonts/satans.ttf"), 24, false);
    private final BitmapFont pauseKeyFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 18, false);
    private final BitmapFont pauseSpaceFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 14, false);
    private final BitmapFont pauseSectorFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 15, false);
    private final BitmapFont pauseSmallFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 11, false);
    private final BitmapFont pauseTimeFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 70, false);
    private final BitmapFont pauseAvgFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 40, false);
    private final BitmapFont pauseLabelFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 16, false);
    private final BitmapFont pauseTipFont = loadFont(hammerfest.render.Fonts.verdana(), 10, false);

    /**
     * Aide de la pause : clip hammer_interf_instructions au centre du jeu, champs remplis comme GameMode.onPause et
     * ses variantes (image 1 : Aventure, Time Attack, Apprentissage ; 2 : SoccerFest ; 3 : multi coopératif ;
     * 4 : Tubercourse). Champs : position (_x, _y), cadre, police, taille, alignement et couleur d'origine.
     */
    private void drawPauseHelp(RenderFrame f) {
        int frame = f.bossRush ? 4 : f.soccer ? 2 : f.multi && !f.timeAttack ? 3 : 1;
        float cx = LevelRenderer.X_OFFSET + Const.GAME_WIDTH * 0.5f, cy = Const.GAME_HEIGHT * 0.5f;
        if (!sprites.draw(batch, "hammer_interf_instructions", -1, frame, cx, cy, 1, 1, LevelRenderer.DOC_HEIGHT)) {
            fillRect(cx - 200, cy - 240, 400, 480, 0.45f, 0.30f, 0.18f, 0.95f); // sprites absents
        }
        Color key = new Color(230 / 255f, 197 / 255f, 146 / 255f, 1);
        String tip = pauseTip();
        switch (frame) {
            case 1: {
                pauseField(pauseTitleFont, app.data.lang.plain("static.5"), cx, cy, -137, -111.4f, -2, 276.05f, -2, 2, new Color(95 / 255f, 69 / 255f, 44 / 255f, 1));
                pauseField(pauseKeyFont, app.data.lang.plain("static.7"), cx, cy, -23.2f, -69.75f, 28.95f, 154.2f, -2, 0, key);
                pauseField(pauseKeyFont, app.data.lang.plain("static.8"), cx, cy, -3, -29.85f, 8.75f, 120, -2, 0, key);
                pauseField(pauseSpaceFont, app.data.lang.plain("static.10"), cx, cy, -120.2f, -23.75f, -2, 107.95f, -2, 2, new Color(0.4f, 0.4f, 0.4f, 1));
                pauseField(pauseKeyFont, app.data.lang.plain("static.9"), cx, cy, -44.2f, 30.05f, 49.95f, 176.2f, -2, 0, key);
                String sector = f.tutorial ? app.data.lang.plain("static.16") : sectorName(f.currentDim, f.levelId);
                pauseField(pauseSectorFont, app.data.lang.plain("static.14") + "«" + sector + "»", cx, cy, -201.95f, 230.65f, -4.4f, 407.9f, -2, 2, Color.WHITE);
                pauseTipField(tip, cx - 130, cy + 62.9f, 265.95f);
                break;
            }
            case 2: { // Soccer.onPause : touches et règle du jeu à la place du conseil
                Color brown = new Color(88 / 255f, 62 / 255f, 39 / 255f, 1);
                pauseField(pauseSmallFont, app.data.lang.plain("static.29"), cx, cy, -124.9f, -109.25f, -2, 90, -2, 2, brown);
                pauseField(pauseSmallFont, app.data.lang.plain("static.30"), cx, cy, -30.5f, -109.25f, -2, 65.7f, -2, 2, brown);
                pauseField(pauseSmallFont, app.data.lang.plain("static.31"), cx, cy, 31, -109.4f, -2, 65.7f, -2, 2, brown);
                pauseTipField(app.data.lang.plain("static.32"), cx - 124.9f, cy + 27.55f, 257.85f);
                break;
            }
            case 3: { // MultiCoop.onPause : touches des deux joueurs
                Color brown = new Color(88 / 255f, 62 / 255f, 39 / 255f, 1);
                pauseField(pauseSmallFont, app.data.lang.plain("static.29"), cx, cy, -124.9f, -109.25f, -2, 90, -2, 2, brown);
                pauseField(pauseSmallFont, app.data.lang.plain("static.42"), cx, cy, -30.5f, -109.25f, -2, 65.7f, -2, 2, brown);
                pauseTipField(tip, cx - 124.9f, cy + 27.55f, 257.85f);
                break;
            }
            default: { // BossRush.onPause : chrono et moyenne par niveau
                Color brown = new Color(95 / 255f, 69 / 255f, 44 / 255f, 1);
                pauseField(pauseTitleFont, app.data.lang.plain("static.36"), cx, cy, -138.55f, -110.8f, -2, 276.05f, -2, 2, brown);
                pauseField(pauseLabelFont, app.data.lang.plain("static.37"), cx, cy, -135.55f, -66.9f, -2, 271.1f, -2, 2, key);
                pauseField(pauseTimeFont, formatTimeShort(f.chronoMs), cx, cy, -135.55f, -55.9f, -2, 271.1f, -2, 2, Color.WHITE);
                pauseField(pauseLabelFont, app.data.lang.plain("static.38"), cx, cy, -135.55f, 28.45f, -2, 271.1f, -2, 2, key);
                pauseField(pauseAvgFont, f.levelAvg > 0 ? formatTimeShort(Math.round(f.levelAvg)) : "--", cx, cy, -135.55f, 39.45f, -2, 271.1f, -2, 2, Color.WHITE);
            }
        }
    }

    /** Champ texte du clip de pause : placé en (tx, ty) dans le clip centré en (cx, cy), cadre x0..x1, haut y0. */
    private void pauseField(BitmapFont font, String text, float cx, float cy, float tx, float ty, float x0, float x1,
                            float y0, int align, Color color) {
        fieldText(font, text, cx + tx + x0, cx + tx + x1, cy + ty + y0, align, color, 1, false);
    }

    /** Conseil (Verdana 10, #e6be86, renvoyé à la ligne dans le cadre du champ « tip »). */
    private void pauseTipField(String text, float x, float top, float width) {
        if (text == null || text.isEmpty()) return;
        pauseTipFont.setColor(230 / 255f, 190 / 255f, 134 / 255f, 1);
        pauseTipFont.draw(batch, text, x + 2, LevelRenderer.DOC_HEIGHT - top - 2, width - 4, com.badlogic.gdx.utils.Align.left, true);
        pauseTipFont.setColor(Color.WHITE);
    }

    /**
     * Conseil « Conseil : … » (Lang 300 + 301…) tournant à chaque pause. Le conseil 311 cite CONTROL + SHIFT + K, le
     * raccourci du site d'origine pour abandonner : ici c'est Échap.
     */
    private String pauseTip() {
        int n = 0;
        while (app.data.lang.has("static." + (301 + n))) n++;
        if (n == 0) return "";
        String tip = app.data.lang.plain("static." + (301 + Math.floorMod(tipIndex, n)));
        tip = tip.replace("CONTROL + SHIFT + K", "fr".equals(app.save.lang) ? "Échap" : "Esc");
        return app.data.lang.plain("static.300") + tip;
    }

    /** Chrono.formatTimeShort : minutes et secondes arrondies, « 03" 07 ». */
    static String formatTimeShort(long ms) {
        long s = Math.round(ms / 1000.0);
        return String.format("%02d\" %02d", s / 60, s % 60);
    }

    /** GameMode.getMapY : hauteur d'un niveau du puits sur la carte. */
    private static float mapY(int lid) {
        return 84 + Math.min(350, lid * 3.5f);
    }

    /** Texte d'un événement : les clés de langue entre accolades sont remplacées (« 12. {level.1.0} »). */
    private String mapText(String misc) {
        if (misc == null) return "?";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{([^}]+)\\}").matcher(misc);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String key = m.group(1);
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(app.data.lang.has(key) ? app.data.lang.plain(key) : "?"));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** Noms et temps des icônes de la carte (hammer_interf_mapIcon.field : Verdana 9 px blanc). */
    private final BitmapFont mapIconFont = loadFont(hammerfest.render.Fonts.verdana(), 9, false);

    /** Carte du puits (hammer_map) : profondeur atteinte, portails empruntés, morts et mots EXTEND. */
    /**
     * Carte (GameMode.onMap) : clip hammer_map à x = -xOffset ; titre = contrée du niveau courant de la dimension
     * courante (Lang.getSectorName) ; jauge « pit » étirée selon la profondeur atteinte dans le monde principal
     * (yscale = lid %, alpha 75 %), pointeur « ptr » à getMapY(lid) (70 au niveau 0) ; icônes des événements.
     */
    private void drawMap(RenderFrame f) {
        int lid = f.mainLevelId;
        if (sprites.draw(batch, "hammer_map", -1, 1, 0, 0, 1, 1, LevelRenderer.DOC_HEIGHT)) { // jauge et pointeur retirés du clip exporté
            if (lid > 0) {
                batch.setColor(1, 1, 1, 0.75f);
                sprites.drawPart(batch, "hammer_map", "pit", 1, 0, 0, 1, 1, Float.NaN, 1, Math.min(1f, lid / 100f),
                        Float.NaN, LevelRenderer.DOC_HEIGHT);
                batch.setColor(Color.WHITE);
            }
        } else {
            fillRect(0, 0, LevelRenderer.DOC_WIDTH, LevelRenderer.GAME_HEIGHT, 0.32f, 0.17f, 0.08f, 0.96f);
        }
        // titre : champ centré de 343 px à x = 40, y = 25, police 14 px
        hammerfest.render.Fonts.setScale(font, 14f / 16f); // champ 188 : Franklin Gothic 14 px, centré sur x = 38..382
        GlyphLayout title = new GlyphLayout(font, sectorName(f.currentDim, f.levelId));
        font.setColor(Color.WHITE);
        font.draw(batch, title, 210 - title.width / 2f, LevelRenderer.DOC_HEIGHT - 27);
        hammerfest.render.Fonts.setScale(font, 1f);

        float cx = LevelRenderer.X_OFFSET + Const.GAME_WIDTH * 0.5f;
        int count = f.mapLids == null ? 0 : f.mapLids.length;
        for (int k = 0; k < count; k++) {
            int eid = f.mapEids[k], elid = f.mapLids[k];
            float x = cx;
            if (!f.mapTravel[k]) { // icônes côte à côte sur un même niveau (8 px)
                int same = 0, idx = 0;
                for (int o = 0; o < count; o++) {
                    if (f.mapTravel[o] || f.mapLids[o] != elid) continue;
                    if (o == k) idx = same;
                    same++;
                }
                x += idx * 8 - 0.5f * (same - 1) * 8;
            }
            if (eid == Const.EVENT_EXIT_LEFT || eid == Const.EVENT_BACK_LEFT) x = cx - 5;
            if (eid == Const.EVENT_EXIT_RIGHT || eid == Const.EVENT_BACK_RIGHT) x = cx + 5;
            x = (float) Math.floor(x);
            float y = (float) Math.floor(mapY(elid));
            sprites.draw(batch, "hammer_interf_mapIcon", -1, eid, x, y, 1, 1, LevelRenderer.DOC_HEIGHT);
            // champ « field » des images 1 (sortie droite), 3 (sortie gauche, aligné à droite) et 7 (temps)
            if (eid == Const.EVENT_EXIT_RIGHT || eid == Const.EVENT_EXIT_LEFT || eid == Const.EVENT_TIME) {
                String t = eid == Const.EVENT_TIME ? (f.mapMiscs[k] == null ? "?" : f.mapMiscs[k]) : mapText(f.mapMiscs[k]);
                // champ « field » : Verdana 9 px blanc, à droite de l'icône (x + 32.7, temps x + 34.4) ou, sortie à
                // gauche, aligné à droite sur x - 31.4 ; haut du champ à y - 6 (temps : y - 7)
                GlyphLayout l = new GlyphLayout(mapIconFont, t);
                float tx = eid == Const.EVENT_EXIT_LEFT ? x - 31.4f - l.width : x + (eid == Const.EVENT_TIME ? 34.4f : 32.7f);
                float top = y + (eid == Const.EVENT_TIME ? -7 : -6);
                mapIconFont.setColor(Color.WHITE);
                mapIconFont.draw(batch, t, tx, LevelRenderer.DOC_HEIGHT - top - 2);
            }
        }
        if (sprites.partFrames("hammer_map", "ptr") > 0) {
            sprites.drawPart(batch, "hammer_map", "ptr", 1, 0, 0, 1, 1, Float.NaN, 1, 1,
                    lid == 0 ? 70 : mapY(lid), LevelRenderer.DOC_HEIGHT);
        }
    }

    /** Nom de la zone (FxManager.attachLevelPop : hammer_interf_zone), 5 s puis glisse vers le bas. */
    private String levelPopName, levelPopLabel;
    private float levelPopTime;

    private void drawLevelPop() {
        if (levelPopName == null) return;
        levelPopTime += Gdx.graphics.getDeltaTime();
        float slide = Math.max(0, levelPopTime - 5f) * 0.7f * Const.SECOND;
        // hammer_interf_zone à x = -10, y = GAME_HEIGHT - 1 (racine du jeu à xOffset) : champs alignés à droite
        float y = LevelRenderer.GAME_HEIGHT - 1 + slide;
        if (y >= LevelRenderer.GAME_HEIGHT + 40) {
            levelPopName = null;
            return;
        }
        float right = 413;
        if (!levelPopLabel.isEmpty()) { // label : 12 px, gris (219), haut à y - 33
            glowText(smallFont, levelPopLabel, right, y - 33.25f, new Color(219 / 255f, 219 / 255f, 219 / 255f, 1));
        }
        glowText(font, levelPopName, right, y - 20.15f, Color.WHITE); // field : 16 px, blanc, haut à y - 20
    }

    /** Texte aligné à droite sur {@code right}, haut à {@code top} (document), avec contour noir (addGlow 0x0, 2). */
    private void glowText(BitmapFont bf, String text, float right, float top, Color color) {
        GlyphLayout l = new GlyphLayout(bf, text);
        float x = right - 2 - l.width, yy = LevelRenderer.DOC_HEIGHT - top - 2;
        bf.setColor(0, 0, 0, 0.85f);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) if (dx != 0 || dy != 0) bf.draw(batch, text, x + dx, yy + dy);
        bf.setColor(color);
        bf.draw(batch, text, x, yy);
        bf.setColor(Color.WHITE);
    }

    /** Message d'alerte au centre de l'écran (FxManager.attachAlert), 2,5 s. */
    private String alertText;
    /** Cycles de jeu écoulés depuis l'alerte (figés en pause). */
    private int alertCycles;

    /** Touche M : coupe ou rétablit la musique (réglage enregistré par l'écran appelant). */
    public void toggleMusic() {
        hammerfest.render.Audio.settings.musicMuted = !hammerfest.render.Audio.settings.musicMuted;
        audio.applySettings(); // sans message à l'écran
    }

    /** Affiche une alerte (aussi utilisé pour les messages réseau). */
    public void alert(String text) {
        alertText = text;
        alertCycles = 0;
    }

    /**
     * Clips « hurryUp » (FxManager.attachAlert) et « hammer_fx_perfect » : leur contenu glisse de la droite au centre
     * (images 1 à 9), y reste, puis repart vers la gauche (11 à 18) ; retiré à l'image 19. Position x du contenu par
     * image (0-based), relevée dans le SWF.
     */
    private static final float[] SLIDE_X = {313.95f, 196.25f, 104.7f, 39.3f, 0.1f, -13f, -8.65f, -4.35f, 0, 0, 0, 2, 8,
            -56.2f, -120.4f, -184.6f, -248.8f, -313f};

    /**
     * Image (0-based) de ces clips après {@code n} images jouées (40 images/s), -1 = retiré. Leur script pose timer à
     * l'image 8 puis, à chaque passage par l'image 10, fait timer -= _global.tmod (0,8 à 40 images/s) et revient à
     * l'image 9 tant que timer &gt; 0 : maintien de timer / 0,8 images (VITE ! : 50 → 1,6 s ; PARFAIT : 80 → 2,5 s).
     */
    static int slideFrame(int n, float timer) {
        int k = (int) Math.ceil(timer / 0.8f);
        if (n < 9) return n;
        if (n < 8 + k) return 8;
        int i = 9 + (n - 8 - k);
        return i >= SLIDE_X.length ? -1 : i;
    }

    /** Champ « label » de hurryUp : Franklin Gothic Heavy 45 px, blanc, centré, sans contour. */
    private final BitmapFont alertFont = loadFont(Gdx.files.internal("fonts/hammerfest.ttf"), 45, false);

    private void drawAlert() {
        if (alertText == null) return;
        int i = slideFrame((int) Const.clipAge(alertCycles), 50);
        if (i < 0) {
            alertText = null;
            return;
        }
        // clip au centre du jeu ; champ de -228 à 228 px, haut à -29,45 px (texte à -27,45)
        float cx = LevelRenderer.X_OFFSET + Const.GAME_WIDTH / 2f + SLIDE_X[i];
        float cy = Const.GAME_HEIGHT / 2f;
        fieldText(alertFont, alertText, cx - 228, cx + 228, cy - 29.45f, 2, Color.WHITE, 1, false);
    }

    /** « PARFAIT » (SpecialManager.onPerfect, executeExtend) : position du clip, bonus affiché, temps écoulé (s). */
    private static final class PerfectPop {
        final float x, y;
        final String bonus;
        int cycles;

        PerfectPop(float x, float y, String bonus) {
            this.x = x;
            this.y = y;
            this.bonus = bonus;
        }
    }

    private final List<PerfectPop> perfects = new ArrayList<>();
    /** Champs du clip 772 : bonus (60 px) et « PARFAIT » (26 px), Franklin Gothic Heavy #A45200, centrés. */
    private final BitmapFont perfectBonusFont = hammerfest.render.Fonts.load(Gdx.files.internal("fonts/hammerfest.ttf"),
            60, FONT_OVERSAMPLE, 0xA45200, 0, 0);
    private final BitmapFont perfectLabelFont = hammerfest.render.Fonts.load(Gdx.files.internal("fonts/hammerfest.ttf"),
            26, FONT_OVERSAMPLE, 0xA45200, 0, 0);

    private void drawPerfects() {
        for (Iterator<PerfectPop> it = perfects.iterator(); it.hasNext(); ) {
            PerfectPop p = it.next();
            int i = slideFrame((int) Const.clipAge(p.cycles), 80);
            if (i < 0) {
                it.remove();
                continue;
            }
            float cx = viewX(LevelRenderer.X_OFFSET + p.x), py = viewY(p.y); // zone retournée : accroche suivie
            sprites.draw(batch, "hammer_fx_perfect", -1, i + 1, cx, py, 1, 1, LevelRenderer.DOC_HEIGHT); // étoiles
            float x = cx + SLIDE_X[i];
            fieldText(perfectBonusFont, p.bonus, x - 115, x + 115, py - 40.8f, 2, Color.WHITE, 1, false);
            fieldText(perfectLabelFont, app.data.lang.plain("static.11"), x - 115, x + 115, py + 18.95f, 2, Color.WHITE, 1, false);
        }
    }

    /** Compte à rebours de départ (hammer_interf_starter) et temps du dernier niveau (hammer_interf_time). */
    private void drawTimeAttack(RenderFrame f) {
        if (f.starter > 0) {
            String n = String.valueOf((int) Math.ceil(f.starter / Const.SECOND));
            hammerfest.render.Fonts.setScale(font, 3f);
            font.draw(batch, n, LevelRenderer.DOC_WIDTH / 2f - 10, LevelRenderer.DOC_HEIGHT / 2f + 20);
            hammerfest.render.Fonts.setScale(font, 1f);
        }
        if (f.lastLevelTime >= 0 && f.levelCycle < Const.SECOND * 4) {
            font.draw(batch, "+ " + Game.formatTime(f.lastLevelTime), 20, 50);
        }
    }

    public void resize(int width, int height) {
        viewport.update(width, height, false);
        viewport.getCamera().position.set(LevelRenderer.DOC_WIDTH / 2f, (LevelRenderer.DOC_HEIGHT - belowDoc()) / 2f, 0);
        viewport.getCamera().update();
    }

    @Override
    public void dispose() {
        batch.dispose();
        popFont.dispose();
        for (BitmapFont pf : popFonts.values()) pf.dispose();
        alertFont.dispose();
        perfectBonusFont.dispose();
        perfectLabelFont.dispose();
        headerFont.dispose();
        smallFont.dispose();
        levelRenderer.dispose();
        prevRenderer.dispose();
        sprites.dispose();
        audio.dispose();
        darknessRenderer.dispose();
        scarf.dispose();
        tint.dispose();
        torchGlow.dispose();
        if (bossBar != null) for (Texture t : bossBar) t.dispose();
        if (lifeIcons != null) for (Texture t : lifeIcons) t.dispose();
        font.dispose();
        white.dispose();
    }
}
