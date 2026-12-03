package hammerfest.screen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Affine2;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.FitViewport;
import hammerfest.HammerfestGame;
import hammerfest.data.GameModes;
import hammerfest.intro.IntroMovie;
import hammerfest.intro.IntroPlayer;
import hammerfest.json.Jsons;
import hammerfest.render.Fonts;
import hammerfest.render.Sprites;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Introduction du jeu (menu principal, entrée Intro) : intro.swf (Tuberculoz et Bouli) jusqu'à son passage au
 * désert, puis introDesert.swf (marche dans le désert et textes), rejoués à 40 images par seconde par
 * {@link IntroPlayer}. Seuls les fichiers de l'intro sont chargés (assets/intro/*.json, atlas {@code intro}),
 * libérés en quittant l'écran.
 *
 * <p>Échap (ou B / Back à la manette) : retour au menu principal. Fin de l'intro, clic sur la scène (bouton
 * d'origine qui passe l'intro), A ou Start : partie en mode Apprentissage.</p>
 */
public class IntroScreen extends ScreenAdapter {

    private static final float TICK = 1 / 40f;
    /** Couleur, opacité et masques (stencil) des formes Flash. */
    private static final String FRAGMENT = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_texCoords;
            uniform sampler2D u_texture;
            uniform vec4 u_mul;
            uniform vec4 u_add;
            uniform float u_mask;
            void main() {
                vec4 t = texture2D(u_texture, v_texCoords) * v_color;
                if (u_mask > 0.5) {
                    if (t.a < 0.5) discard;
                    gl_FragColor = vec4(1.0);
                    return;
                }
                gl_FragColor = clamp(t * u_mul + u_add, 0.0, 1.0);
            }
            """;

    private final HammerfestGame game;
    private final IntroMovie desertMovie;
    private IntroPlayer player;
    private final TextureAtlas atlas;
    private final Map<String, TextureRegion> regions = new HashMap<>();
    private final SpriteBatch batch = new SpriteBatch();
    private final ShaderProgram shader;
    private final BitmapFont font;
    private final GlyphLayout layout = new GlyphLayout();
    private final OrthographicCamera camera = new OrthographicCamera();
    private FitViewport viewport;
    private final Matrix4 yUp = new Matrix4();
    private final hammerfest.input.Gamepads gamepads = new hammerfest.input.Gamepads();
    private final Affine2 tmp = new Affine2();
    private float[] currentCx;
    private int maskLevel;
    private float accumulator;
    private boolean leaving;

    public IntroScreen(HammerfestGame game) {
        this.game = game;
        IntroMovie intro = read("intro/intro.json");
        desertMovie = read("intro/introDesert.json");
        atlas = Sprites.loadAtlas(Gdx.files.internal("sprites/intro.atlas"));
        ShaderProgram.pedantic = false;
        shader = new ShaderProgram(SpriteBatch.createDefaultShader().getVertexShaderSource(), FRAGMENT);
        if (!shader.isCompiled()) throw new IllegalStateException("shader de l'intro : " + shader.getLog());
        batch.setShader(shader);
        // police du jeu (textes traduits) à la taille du champ d'origine (Impact 20 px)
        font = Fonts.load(Gdx.files.internal(Fonts.GAME), 20, false, 3);
        start(intro, "intro");
    }

    private static IntroMovie read(String path) {
        return Jsons.read(Gdx.files.internal(path).readString("UTF-8"), IntroMovie.class);
    }

    private void start(IntroMovie movie, String name) {
        player = new IntroPlayer(movie, name);
        camera.setToOrtho(true, movie.width, movie.height); // y vers le bas, comme Flash
        viewport = new FitViewport(movie.width, movie.height, camera);
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);
    }

    @Override
    public void show() {
        game.menuAudio.stopMusic();
        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean keyDown(int keycode) {
                if (keycode == Input.Keys.ESCAPE || keycode == Input.Keys.BACK) {
                    toMenu();
                    return true;
                }
                return false;
            }

            @Override
            public boolean touchDown(int x, int y, int pointer, int button) {
                Vector2 p = viewport.unproject(new Vector2(x, y));
                player.click(p.x, p.y);
                return true;
            }
        });
    }

    private void toMenu() {
        if (leaving) return;
        leaving = true;
        game.show(new MainMenuScreen(game));
    }

    private void toTutorial() {
        if (leaving) return;
        leaving = true;
        game.show(new GameScreen(game, GameModes.mode("tutorial"), Set.of()));
    }

    @Override
    public void resize(int width, int height) {
        viewport.update(width, height, true);
    }

    @Override
    public void render(float delta) {
        if (gamepads.consumeBack()) toMenu();
        if (gamepads.consumeConfirm() || gamepads.consumeStart()) player.finished = true;
        accumulator = Math.min(accumulator + delta, TICK * 8);
        while (!leaving && accumulator >= TICK) {
            accumulator -= TICK;
            player.enterDown = Gdx.input.isKeyPressed(Input.Keys.ENTER);
            player.tick();
            if ("intro".equals(player.name) && player.root.frame == 2) start(desertMovie, "introDesert");
        }
        if (player.finished) toTutorial();

        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClearStencil(0);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_STENCIL_BUFFER_BIT);
        viewport.apply();
        batch.setProjectionMatrix(camera.combined);
        yUp.setToOrtho2D(0, 0, player.movie.width, player.movie.height);
        Gdx.gl.glEnable(GL20.GL_STENCIL_TEST);
        Gdx.gl.glStencilFunc(GL20.GL_ALWAYS, 0, 0xff);
        Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_KEEP);
        maskLevel = 0;
        batch.begin();
        currentCx = null;
        shader.setUniformf("u_mask", 0f);
        drawClip(player.root, new Affine2(), IDENTITY);
        drawDesertFade();
        batch.end();
        Gdx.gl.glDisable(GL20.GL_STENCIL_TEST);
    }

    private static final float[] IDENTITY = {1, 1, 1, 1, 0, 0, 0, 0};

    /** Fondu noir du désert (bFade, absent d'introDesert.swf : voir IntroScripts). */
    private void drawDesertFade() {
        IntroPlayer.Clip main2 = player.root.clip("main2");
        if (main2 == null || !"introDesert".equals(player.name)) return;
        if (!Boolean.TRUE.equals(main2.vars.get("fadeVisible"))) return;
        double a = main2.num("fade");
        if (!(a > 0)) return;
        TextureRegion any = region(any());
        if (any == null) return;
        // forme quelconque étirée sur la scène, couleur remplacée par le shader (multiplicateurs nuls) : noir
        useCx(new float[]{0, 0, 0, 0, 0, 0, 0, (float) Math.min(255, a * 2.55)});
        batch.draw(any, 0, 0, player.movie.width, player.movie.height);
    }

    /** Une forme pleine de l'atlas (fond du fondu : sa couleur est remplacée par le shader). */
    private IntroMovie.Shape any() {
        for (IntroMovie.Shape s : player.movie.shapes.values()) return s;
        return null;
    }

    private void drawClip(IntroPlayer.Clip clip, Affine2 m, float[] cx) {
        IntroPlayer.Obj mask = null;
        int maskEnd = 0;
        Affine2 parent = new Affine2(m);
        for (IntroPlayer.Obj o : clip.children.values().toArray(new IntroPlayer.Obj[0])) {
            if (mask != null && o.depth > maskEnd) {
                endMask(mask, parent, cx);
                mask = null;
            }
            if (o.clipDepth != null) {
                if (mask != null) endMask(mask, parent, cx);
                beginMask(o, parent, cx);
                mask = o;
                maskEnd = o.clipDepth;
                continue;
            }
            if (!o.visible) continue;
            drawObj(o, parent, cx);
        }
        if (mask != null) endMask(mask, parent, cx);
    }

    private void drawObj(IntroPlayer.Obj o, Affine2 parent, float[] parentCx) {
        Affine2 m = new Affine2(parent).mul(local(o));
        float[] cx = concat(o.cx, parentCx);
        if (cx[3] <= 0 && cx[7] <= 0) return;
        if (o instanceof IntroPlayer.ShapeObj) {
            IntroMovie.Shape s = ((IntroPlayer.ShapeObj) o).shape;
            TextureRegion r = region(s);
            if (r == null) return;
            useCx(cx);
            tmp.set(m).translate(s.x, s.y);
            batch.draw(r, s.w, s.h, tmp);
        } else if (o instanceof IntroPlayer.TextObj) {
            drawText((IntroPlayer.TextObj) o, m, cx);
        } else if (o instanceof IntroPlayer.Clip) {
            drawClip((IntroPlayer.Clip) o, m, cx);
        }
    }

    private static Affine2 local(IntroPlayer.Obj o) {
        Affine2 a = new Affine2();
        a.m00 = o.a;
        a.m01 = o.c;
        a.m02 = o.tx;
        a.m10 = o.b;
        a.m11 = o.d;
        a.m12 = o.ty;
        return a;
    }

    /** Transformations de couleur Flash composées : enfant puis parent. */
    private static float[] concat(float[] c, float[] p) {
        if (c == IDENTITY || c == null) return p;
        if (p == IDENTITY) return c;
        float[] r = new float[8];
        for (int i = 0; i < 4; i++) {
            r[i] = c[i] * p[i];
            r[4 + i] = c[4 + i] * p[i] + p[4 + i];
        }
        return r;
    }

    private void useCx(float[] cx) {
        if (currentCx != null && java.util.Arrays.equals(currentCx, cx)) return;
        batch.flush();
        shader.setUniformf("u_mul", cx[0], cx[1], cx[2], cx[3]);
        shader.setUniformf("u_add", cx[4] / 255f, cx[5] / 255f, cx[6] / 255f, cx[7] / 255f);
        currentCx = cx;
    }

    private TextureRegion region(IntroMovie.Shape s) {
        if (s == null || s.region == null) return null;
        TextureRegion r = regions.get(s.region);
        if (r == null && !regions.containsKey(s.region)) {
            TextureAtlas.AtlasRegion a = atlas.findRegion(s.region);
            if (a != null) {
                r = new TextureRegion(a);
                r.flip(false, true); // caméra y vers le bas
            }
            regions.put(s.region, r);
        }
        return r;
    }

    /** Champ de texte : texte de sa variable, centré ou aligné dans son cadre, à l'échelle du clip. */
    private void drawText(IntroPlayer.TextObj t, Affine2 m, float[] cx) {
        String s = t.value();
        if (s == null || s.isBlank()) return;
        IntroMovie.Text d = t.text;
        float scale = (float) Math.sqrt(m.m00 * m.m00 + m.m10 * m.m10);
        if (scale <= 0) return;
        Vector2 p = new Vector2(d.x, d.y + 2);
        m.applyTo(p);
        int align = d.align == 2 ? Align.center : d.align == 1 ? Align.right : Align.left;
        Color c = new Color(d.color << 8 | 0xff);
        Fonts.setScale(font, scale);
        layout.setText(font, s.replace("\r", "\n"), c, d.w * scale, align, true);
        Fonts.setScale(font, 1);
        useCx(cx);
        batch.setProjectionMatrix(yUp);
        font.draw(batch, layout, p.x, player.movie.height - p.y);
        batch.setProjectionMatrix(camera.combined);
    }

    // ------------------------------------------------------------------ masques (clipDepth) : stencil

    private void beginMask(IntroPlayer.Obj mask, Affine2 parent, float[] cx) {
        batch.flush();
        Gdx.gl.glColorMask(false, false, false, false);
        Gdx.gl.glStencilFunc(GL20.GL_EQUAL, maskLevel, 0xff);
        Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_INCR);
        shader.setUniformf("u_mask", 1f);
        drawObj(mask, parent, IDENTITY);
        batch.flush();
        shader.setUniformf("u_mask", 0f);
        Gdx.gl.glColorMask(true, true, true, true);
        maskLevel++;
        Gdx.gl.glStencilFunc(GL20.GL_EQUAL, maskLevel, 0xff);
        Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_KEEP);
    }

    private void endMask(IntroPlayer.Obj mask, Affine2 parent, float[] cx) {
        batch.flush();
        Gdx.gl.glColorMask(false, false, false, false);
        Gdx.gl.glStencilFunc(GL20.GL_EQUAL, maskLevel, 0xff);
        Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_DECR);
        shader.setUniformf("u_mask", 1f);
        drawObj(mask, parent, IDENTITY);
        batch.flush();
        shader.setUniformf("u_mask", 0f);
        Gdx.gl.glColorMask(true, true, true, true);
        maskLevel--;
        Gdx.gl.glStencilFunc(maskLevel == 0 ? GL20.GL_ALWAYS : GL20.GL_EQUAL, maskLevel, 0xff);
        Gdx.gl.glStencilOp(GL20.GL_KEEP, GL20.GL_KEEP, GL20.GL_KEEP);
    }

    @Override
    public void dispose() {
        atlas.dispose(); // textures de l'intro libérées
        regions.clear();
        batch.dispose();
        shader.dispose();
        font.dispose();
        gamepads.dispose();
    }
}
