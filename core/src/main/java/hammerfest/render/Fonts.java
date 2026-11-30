package hammerfest.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;

/** Polices TTF rendues par FreeType : police du jeu (SWF), Verdana du système (parchemins, menus)… */
public final class Fonts {

    /** Police du jeu : Franklin Gothic Heavy exportée du SWF (voir export-gfx.sh). */
    public static final String GAME = "fonts/hammerfest.ttf";

    /** Verdana du système, comme le lecteur Flash pour les champs du parchemin (police non intégrée au SWF). */
    public static FileHandle verdana() {
        return Gdx.files.absolute(System.getenv().getOrDefault("WINDIR", "C:/Windows") + "/Fonts/verdana.ttf");
    }

    /**
     * Police {@code ttf} à {@code size} px ; à défaut la police du jeu, puis celle de libGDX.
     *
     * @param markup balises de couleur [#RRGGBB]…[] autorisées
     */
    public static BitmapFont load(FileHandle ttf, int size, boolean markup) {
        return load(ttf, size, markup, 1);
    }

    /**
     * Côté maximal des glyphes générés (px) : au-delà, la police est générée plus petite et agrandie (chiffres du
     * chronomètre de la pause, 70 px).
     */
    static final int MAX_GENERATED_SIZE = 128;

    /** Échelle de base de chaque police suréchantillonnée : {@link #setScale} la multiplie. */
    private static final java.util.Map<BitmapFont, Float> BASE_SCALE = new java.util.WeakHashMap<>();

    /**
     * Police dessinée en pixels Flash puis agrandie avec la fenêtre (textes du jeu) : générée à {@code oversample} fois
     * sa taille et réduite d'autant, pour rester nette dans une fenêtre ×2 ou ×3. Changer son échelle par
     * {@link #setScale}, jamais par {@code getData().setScale}.
     */
    public static BitmapFont load(FileHandle ttf, int size, boolean markup, int oversample) {
        int generated = Math.max(size, Math.min(size * Math.max(1, oversample), MAX_GENERATED_SIZE));
        BitmapFont font = generate(ttf, generated, markup);
        float base = size / (float) generated;
        // police par défaut de libGDX (TTF illisible) : taille fixe, pas réduite
        if (!(font.getData() instanceof FreeTypeFontGenerator.FreeTypeBitmapFontData)) base = 1;
        BASE_SCALE.put(font, base);
        font.getData().setScale(base);
        return font;
    }

    /** Échelle {@code scale} (1 = taille demandée au chargement), suréchantillonnage compris. */
    public static void setScale(BitmapFont font, float scale) {
        Float base = BASE_SCALE.get(font);
        font.getData().setScale(scale * (base == null ? 1f : base));
    }

    private static BitmapFont generate(FileHandle ttf, int size, boolean markup) {
        if (!ttf.exists()) ttf = Gdx.files.internal(GAME);
        if (!ttf.exists()) return new BitmapFont();
        FreeTypeFontGenerator gen = null;
        try {
            gen = new FreeTypeFontGenerator(ttf);
            FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
            p.size = size;
            p.characters = FreeTypeFontGenerator.DEFAULT_CHARS + "àâäçéèêëîïôöùûüÿœæÀÂÄÇÉÈÊËÎÏÔÖÙÛÜŒÆ«»’…–—€▼•";
            p.minFilter = Texture.TextureFilter.Linear;
            p.magFilter = Texture.TextureFilter.Linear;
            BitmapFont font = gen.generateFont(p);
            font.setUseIntegerPositions(false);
            font.getData().markupEnabled = markup;
            return font;
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            Gdx.app.error("Fonts", "police illisible : " + ttf + ", police par défaut", e);
            return new BitmapFont();
        } finally {
            if (gen != null) gen.dispose();
        }
    }

    private Fonts() {
    }
}
