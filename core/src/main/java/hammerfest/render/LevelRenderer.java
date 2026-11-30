package hammerfest.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import hammerfest.data.HdImages;
import hammerfest.data.LevelData;
import hammerfest.json.Jsons;
import hammerfest.sim.level.TileLayout;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dessin d'un niveau à la manière de levels.View : fond répété, dalles et colonnes, champs,
 * colonnes de pierre latérales et barre du bas. Coordonnées Flash (y vers le bas) converties
 * en coordonnées libGDX dans un monde de {@link #DOC_WIDTH}x{@link #DOC_HEIGHT}.
 */
public class LevelRenderer implements Disposable {

    public static final int DOC_WIDTH = 420;
    public static final int DOC_HEIGHT = 520;
    public static final int GAME_WIDTH = 400;
    public static final int GAME_HEIGHT = 500;
    public static final int X_OFFSET = 10;
    public static final int CASE = 20;

    private final Map<String, Texture> textures = new HashMap<>();
    /** Texels par pixel Flash des textures de {@link #textures} agrandies (images/hd), absentes = 1. */
    private final Map<Texture, Float> texelScale = new HashMap<>();
    private final Texture white;

    private LevelData level;
    private List<TileLayout.Block> blocks;
    private List<TileLayout.Field> fields;
    private int[][] grid;

    public LevelRenderer() {
        Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        p.setColor(Color.WHITE);
        p.fill();
        white = new Texture(p);
        p.dispose();
    }

    /** Option Miroir : le fond est retourné (View.attachBg, _xscale *= -1). */
    public boolean mirror;

    /** Fond d'ambiance d'un objet spécial (hammer_special_bg) : {image, sous-image 1..n}, ou null. */
    public int[] specialBg;
    /**
     * Cycles depuis l'apparition du fond spécial : horloge de ses clips qui jouent seuls (orage : éclair blanc qui
     * s'assombrit en 7 images puis s'arrête).
     */
    public long specialBgAge;

    /** Masquage demandé par le script du niveau (e_hide). */
    public boolean hideTiles, hideBorders;

    /** Ombres sous les dalles (View.fl_shadow) ; retirées en Apprentissage (Tutorial : world.fl_shadow = false). */
    public boolean shadows = true;

    /**
     * Ombre « ombre » du clip tile (forme 439 : noir à 77/255) : sous la dalle, masquée comme elle par maskTile,
     * mesurée sur une capture du jeu d'origine : de x = 6 à la longueur + 3 et de y = 5 à 23 (bande de 3 px à droite
     * de l'embout et sous la dalle).
     */
    static final Color SHADOW = new Color(0, 0, 0, 77 / 255f);
    static final float SHADOW_DX = 6, SHADOW_DY = 5, SHADOW_END = 3, SHADOW_BOTTOM = 23;

    public void setLevel(LevelData level) {
        setLevel(level, level.grid());
    }

    /** Niveau avec sa grille courante (modifiable par les scripts : e_add / e_rem). */
    public void setLevel(LevelData level, int[][] grid) {
        this.level = level;
        blocks = TileLayout.blocks(grid, LevelData.WIDTH, LevelData.HEIGHT);
        fields = TileLayout.fields(grid, LevelData.WIDTH, LevelData.HEIGHT);
        this.grid = grid;
    }

    public LevelData level() {
        return level;
    }

    /** Champs portail du niveau affiché : {case x, case y} du haut / de la gauche de chaque champ. */
    public List<int[]> portalFields() {
        List<int[]> out = new java.util.ArrayList<>();
        if (fields != null) for (TileLayout.Field f : fields) if (f.id == -7) out.add(new int[]{f.x, f.y});
        return out;
    }

    /** Dessine le niveau ; le batch doit être projeté sur un monde DOC_WIDTH x DOC_HEIGHT. */
    public void render(SpriteBatch batch) {
        if (level == null) return;
        drawBackground(batch);
        if (!hideTiles) drawTiles(batch);
        drawFields(batch);
    }

    /** Colonnes de pierre latérales (View._leftBorder / _rightBorder : font partie de la vue, défilent avec elle). */
    public void renderSides(SpriteBatch batch) {
        if (level == null) return;
        Texture side = uiTexture("colonnes");
        if (side != null && !hideBorders) {
            float w = side.getWidth() / res(side), h = side.getHeight() / res(side);
            batch.draw(side, 5 - w / 2f, flipY(0, h), w, h);
            batch.draw(side, GAME_WIDTH + 15 - w / 2f, flipY(0, h), w, h);
        }
    }

    /** Barre du bas (interface, fixe pendant le défilement). */
    public void renderBottomBar(SpriteBatch batch) {
        Texture bar = uiTexture("bottomBar");
        if (bar != null) {
            float w = bar.getWidth() / res(bar), h = bar.getHeight() / res(bar);
            batch.draw(bar, 0, flipY(GAME_HEIGHT, h), w, h);
        }
    }

    /**
     * Vue clonée du niveau quitté pendant le défilement (View.getSnapShot : fond et dalles, sans les champs) ;
     * colonnes et décors sont dessinés à part par l'appelant.
     */
    public void renderSnapshot(SpriteBatch batch) {
        if (level == null) return;
        drawBackground(batch);
        if (!hideTiles) drawTiles(batch);
    }

    /** Clips Flash (fond d'origine « hammer_bg ») ; null = images de secours. */
    private Sprites sprites;

    public void setSprites(Sprites sprites) {
        this.sprites = sprites;
    }

    private void drawBackground(SpriteBatch batch) {
        // View.attachSpecialBg : remplace le fond du niveau tant qu'il est affiché
        if (specialBg != null && sprites != null) {
            long clock = sprites.animClock;
            sprites.animClock = specialBgAge;
            boolean drawn = sprites.draw(batch, "hammer_special_bg", specialBg[0], specialBg[1], X_OFFSET, 0, 1, 1, DOC_HEIGHT);
            sprites.animClock = clock;
            if (drawn) return;
        }
        // View.attachBg : clip hammer_bg à x = xOffset, image skinBg
        if (drawHdBackground(batch, Math.max(1, level.skinBg))) return;
        if (sprites != null && sprites.has("hammer_bg")
                && sprites.draw(batch, "hammer_bg", -1, Math.max(1, level.skinBg),
                mirror ? X_OFFSET + GAME_WIDTH : X_OFFSET, 0, mirror ? -1 : 1, 1, DOC_HEIGHT)) {
            return;
        }
        Texture bg = texture("images/bg" + two(level.skinBg), ".jpg", ".png");
        if (bg == null) {
            fill(batch, X_OFFSET, 0, GAME_WIDTH, GAME_HEIGHT, Color.DARK_GRAY);
            return;
        }
        bg.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        float u2 = GAME_WIDTH / (float) bg.getWidth();
        float v2 = GAME_HEIGHT / (float) bg.getHeight();
        batch.draw(bg, X_OFFSET, flipY(0, GAME_HEIGHT), GAME_WIDTH, GAME_HEIGHT, 0, v2, u2, 0);
    }

    private void drawTiles(SpriteBatch batch) {
        int tileSkin = TileLayout.tileSkin(level.skinTiles);
        int columnSkin = TileLayout.columnSkin(level.skinTiles);
        for (TileLayout.Block b : blocks) {
            int skin = b.vertical ? columnSkin : tileSkin;
            Texture tile = tileTexture("tile_" + two(skin));
            Texture end = tileTexture("end_" + two(skin));
            if (tile == null) tile = tileTexture("tile_01");
            if (end == null) end = tileTexture("end_01");
            if (tile == null || end == null) continue;
            float tr = res(tile), er = res(end); // dalles agrandies (images/hd) : dessinées à leur taille Flash
            float x = X_OFFSET + b.x * CASE;
            float y = b.y * CASE;
            float len = b.length * CASE;
            // ombre sous la dalle (profondeur 3 du clip, sous le skin) ; colonne : clip transposé
            if (shadows) {
                float thick = SHADOW_BOTTOM - SHADOW_DY;
                if (!b.vertical) fill(batch, x + SHADOW_DX, y + SHADOW_DY, len + SHADOW_END - SHADOW_DX, thick, SHADOW);
                else fill(batch, x + SHADOW_DY, y + SHADOW_DX, thick, len + SHADOW_END - SHADOW_DX, SHADOW);
            }
            // L'embout (end_NN : ses seules colonnes opaques, tools TileSkins) finit au bout de la plateforme ; le corps
            // s'arrête là où il commence : son biseau laisse voir le fond, pas le corps (capture du jeu d'origine).
            if (!b.vertical) {
                float th = tile.getHeight() / tr, ew = end.getWidth() / er, eh = end.getHeight() / er;
                int w = (int) Math.min(len - ew, tile.getWidth() / tr);
                batch.draw(tile, x, flipY(y, th), w, th, 0, 0, Math.round(w * tr), tile.getHeight(), false, false);
                batch.draw(end, x + len - ew, flipY(y, eh), ew, eh);
            } else {
                // Colonne : la texture de dalle transposée (_rotation=90, _yscale=-100 dans Flash).
                Texture col = transposed(tile, "col_" + two(skin));
                Texture colEnd = transposed(end, "colEnd_" + two(skin));
                float cw = col.getWidth() / tr, ew = colEnd.getWidth() / er, eh = colEnd.getHeight() / er;
                int h = (int) Math.min(len - eh, col.getHeight() / tr);
                batch.draw(col, x, flipY(y, h), cw, h, 0, 0, col.getWidth(), Math.round(h * tr), false, false);
                batch.draw(colEnd, x, flipY(y + len - eh, eh), ew, eh);
            }
        }
    }

    /** Téléporteurs allumés (RenderFrame.teleportersOn : cx, cy de chacun) ; null = aucun. */
    public int[] teleportersOn;

    boolean teleporterOn(TileLayout.Field f) {
        if (teleportersOn == null) return false;
        for (int i = 0; i + 1 < teleportersOn.length; i += 2) {
            if (teleportersOn[i] == f.x && teleportersOn[i + 1] == f.y) return true;
        }
        return false;
    }

    /** Longueur du rayon dans le clip « skin » des champs (3 cases) : base de l'étirement (mc._width/_height). */
    static final float FIELD_ART_LENGTH = 60;

    private void drawFields(SpriteBatch batch) {
        if (sprites != null && sprites.has("field")) {
            for (TileLayout.Field f : fields) {
                float x = X_OFFSET + f.x * CASE;
                float y = f.y * CASE;
                int skin = Math.abs(f.id);
                float stretch = f.length * CASE / FIELD_ART_LENGTH;
                boolean on = f.id == -6 && teleporterOn(f);
                sprites.altInnerLoop = on; // SetManager.showField : rayon sur sa 2e boucle
                // GameMechanics : les champs portail flottent (3 px, sinus)
                if (f.id == -7) y += (float) (3 * Math.sin(sprites.animClock * 0.1));
                if (f.vertical) {
                    // View.attachField : portail vertical avec une case pleine à sa droite → tourbillon retourné
                    sprites.flipInnerLoop = f.id == -7 && f.x + 1 < LevelData.WIDTH && grid[f.x + 1][f.y] > 0;
                    sprites.draw(batch, "field", 0, skin, x, y, 1, stretch, DOC_HEIGHT);
                    sprites.flipInnerLoop = false;
                } else {
                    sprites.draw(batch, "field", 1, skin, x, y, stretch, 1, DOC_HEIGHT);
                }
                sprites.altInnerLoop = false;
                if (f.id == -6) drawPods(batch, f, on ? 2 : 1);
            }
            return;
        }
        for (TileLayout.Field f : fields) {
            float x = X_OFFSET + f.x * CASE;
            float y = f.y * CASE;
            float w = f.vertical ? CASE : f.length * CASE;
            float h = f.vertical ? f.length * CASE : CASE;
            Color c = fieldColor(f.id);
            if (f.vertical) fill(batch, x + CASE * 0.35f, y, CASE * 0.3f, h, c);
            else fill(batch, x, y + CASE * 0.35f, w, CASE * 0.3f, c);
        }
    }

    /** Embouts des téléporteurs (hammer_pod) aux deux extrémités (View.attachField) ; image 2 = allumé (showField). */
    private void drawPods(SpriteBatch batch, TileLayout.Field f, int state) {
        float len = f.length * CASE;
        if (!f.vertical) {
            float sx = X_OFFSET + f.x * CASE, sy = f.y * CASE + CASE - CASE * 0.5f;
            sprites.draw(batch, "hammer_pod", -1, state, sx, sy, 1, 1, 0, DOC_HEIGHT);
            sprites.draw(batch, "hammer_pod", -1, state, sx + len, sy, 1, 1, 180, DOC_HEIGHT);
        } else {
            float sx = X_OFFSET + f.x * CASE + CASE * 0.5f, sy = f.y * CASE;
            sprites.draw(batch, "hammer_pod", -1, state, sx, sy, 1, 1, 90, DOC_HEIGHT);
            sprites.draw(batch, "hammer_pod", -1, state, sx, sy + len, 1, 1, 270, DOC_HEIGHT);
        }
    }

    /** Couleurs provisoires des champs (Data.FIELD_*) en attendant les sprites exportés. */
    static Color fieldColor(int id) {
        switch (id) {
            case -6: return new Color(0.4f, 0.9f, 1f, 0.75f);    // téléporteur
            case -7: return new Color(0.9f, 0.4f, 1f, 0.75f);    // portail
            case -8: case -9: return new Color(1f, 1f, 1f, 0.6f); // buts (soccer)
            case -10: return new Color(1f, 0.6f, 0.1f, 0.75f);   // bumper
            case -11: return new Color(0.5f, 1f, 0.5f, 0.6f);    // zone de paix
            default: return new Color(1f, 0.9f, 0.2f, 0.7f);     // champs de bombes (-1..-5)
        }
    }

    private void fill(SpriteBatch batch, float x, float y, float w, float h, Color c) {
        Color old = batch.getColor().cpy();
        batch.setColor(c);
        batch.draw(white, x, flipY(y, h), w, h);
        batch.setColor(old);
    }

    /** y Flash (bord haut, vers le bas) → y libGDX (bord bas, vers le haut). */
    static float flipY(float flashY, float height) {
        return DOC_HEIGHT - flashY - height;
    }

    static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    /** Texture chargée à la première demande ; les absences sont mémorisées (valeur null). */
    private Texture texture(String base, String... exts) {
        if (textures.containsKey(base)) return textures.get(base);
        Texture t = null;
        for (String ext : exts) {
            FileHandle f = Gdx.files.internal(base + ext);
            if (f.exists()) {
                t = new Texture(f);
                smooth(t);
                break;
            }
        }
        textures.put(base, t);
        return t;
    }

    // ------------------------------------------------------------------ images agrandies par IA (tools/UpscaleGfx)

    /** Index des images agrandies (images/hd/hd.json), lu une fois ; null = absentes. */
    private static HdImages hd;
    private static boolean hdRead;

    static HdImages hd() {
        if (!hdRead) {
            hdRead = true;
            FileHandle f = Gdx.files.internal("images/hd/hd.json");
            if (f.exists()) hd = Jsons.read(f.readString("UTF-8"), HdImages.class);
        }
        return hd;
    }

    /** Dalle ou embout : image agrandie (images/hd/tiles) si elle existe, sinon celle à 100 % (images/tiles). */
    private Texture tileTexture(String name) {
        HdImages h = hd();
        if (h != null) {
            Texture t = texture("images/hd/tiles/" + name, ".png");
            if (t != null) {
                texelScale.put(t, h.res);
                return t;
            }
        }
        return texture("images/tiles/" + name, ".png");
    }

    /** Image de l'interface : agrandie (images/hd/ui) si elle existe, sinon celle à 100 % (images). */
    private Texture uiTexture(String name) {
        HdImages h = hd();
        if (h != null) {
            Texture t = texture("images/hd/ui/" + name, ".png");
            if (t != null) {
                texelScale.put(t, h.res);
                return t;
            }
        }
        return texture("images/" + name, ".png");
    }

    private float res(Texture t) {
        Float r = texelScale.get(t);
        return r == null ? 1f : r;
    }

    /**
     * Fond agrandi de l'image {@code frame} du clip hammer_bg : partie visible seule (images/hd/bg/&lt;image&gt;.png),
     * chargée à la demande. Un seul gardé par vue (≈ 3 Mo) : le niveau quitté reste dans l'autre vue
     * ({@code GameView.prevRenderer}) pendant le défilement.
     */
    private Texture hdBg;
    private int hdBgFrame;
    private final java.util.Set<Integer> hdBgMissing = new java.util.HashSet<>();

    private boolean drawHdBackground(SpriteBatch batch, int frame) {
        HdImages h = hd();
        HdImages.Rect r = h == null ? null : h.backgrounds.get(frame);
        if (r == null || hdBgMissing.contains(frame)) return false;
        if (hdBg == null || hdBgFrame != frame) {
            FileHandle f = Gdx.files.internal("images/hd/bg/" + frame + ".png");
            if (!f.exists()) {
                hdBgMissing.add(frame);
                return false;
            }
            if (hdBg != null) {
                batch.flush(); // l'ancien fond peut encore attendre dans le lot
                hdBg.dispose();
            }
            hdBg = new Texture(f);
            smooth(hdBg);
            hdBgFrame = frame;
        }
        // Miroir : clip à x = xOffset + largeur, _xscale = -100 (View.attachBg)
        float x = mirror ? X_OFFSET + GAME_WIDTH - r.x - r.w : X_OFFSET + r.x;
        batch.draw(hdBg, x, flipY(r.y, r.h), r.w, r.h, 0, 0, hdBg.getWidth(), hdBg.getHeight(), mirror, false);
        return true;
    }

    private Texture transposed(Texture src, String key) {
        return textures.computeIfAbsent(key, k -> {
            if (!src.getTextureData().isPrepared()) src.getTextureData().prepare();
            Pixmap in = src.getTextureData().consumePixmap();
            Pixmap out = new Pixmap(in.getHeight(), in.getWidth(), Pixmap.Format.RGBA8888);
            for (int x = 0; x < in.getWidth(); x++)
                for (int y = 0; y < in.getHeight(); y++)
                    out.drawPixel(y, x, in.getPixel(x, y));
            if (src.getTextureData().disposePixmap()) in.dispose();
            Texture t = new Texture(out);
            smooth(t);
            out.dispose();
            texelScale.put(t, res(src));
            return t;
        });
    }

    /**
     * Dalles, colonnes, barre du bas et fonds de secours lissés (Linear) comme les atlas : à ×2, le Nearest par défaut
     * de libGDX les affichait en blocs de 2 × 2 pixels.
     */
    private static void smooth(Texture t) {
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
    }

    @Override
    public void dispose() {
        for (Texture t : textures.values()) if (t != null) t.dispose();
        textures.clear();
        texelScale.clear();
        if (hdBg != null) hdBg.dispose();
        hdBg = null;
        white.dispose();
    }
}
