package hammerfest.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;

import java.util.HashMap;
import java.util.Map;

/**
 * Icône d'un objet (score ou spécial) dessinée avec son clip du jeu, centrée et réduite pour tenir dans le widget.
 * Un objet jamais trouvé est dessiné en silhouette sombre. Quand le site d'origine montrait un autre dessin que le
 * clip du SWF (Alphabet Cristallin : trois boules C, I, L), son image {@code images/items/<id>.png} est prise à la place
 * (SVG du site dans {@code tools/items/}, converti par {@code tools/items/item-icons.sh}).
 */
public class ItemIcon extends Widget {

    /**
     * Clips des objets (bibliothèque anims) pour les écrans de menu ; null si les sprites ne sont pas exportés.
     * L'appelant le libère.
     */
    public static Sprites loadSprites() {
        try {
            Sprites s = new Sprites("anims");
            return s.available() ? s : null;
        } catch (RuntimeException e) {
            return null; // écran sans icônes plutôt qu'un écran qui plante
        }
    }

    /** Agrandissement maximal : les petits objets ne sont pas étirés au-delà, pour rester nets. */
    private static final float MAX_SCALE = 2.5f;
    /** Les images de images/items sont rendues à 6 fois la taille du dessin d'origine (192 px pour 32 unités). */
    private static final float IMAGE_RES = 6;

    /**
     * Images qui remplacent le clip, par id d'objet (null : pas d'image, clip du SWF). Chargées à la première icône
     * de l'objet et gardées jusqu'à la fin du jeu ({@link #disposeImages}) : quelques images de 200 px.
     */
    private static final Map<Integer, Texture> IMAGES = new HashMap<>();

    private static Texture image(int itemId) {
        if (IMAGES.containsKey(itemId)) return IMAGES.get(itemId);
        Texture t = null;
        try {
            FileHandle f = Gdx.files == null ? null : Gdx.files.internal("images/items/" + itemId + ".png");
            if (f != null && f.exists()) {
                t = new Texture(f, true); // mipmaps : image réduite 6 à 7 fois dans les listes
                t.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
            }
        } catch (RuntimeException e) {
            t = null; // clip du SWF plutôt qu'un écran qui plante
        }
        IMAGES.put(itemId, t);
        return t;
    }

    /** Libère les images d'objets (fin du jeu). */
    public static void disposeImages() {
        for (Texture t : IMAGES.values()) if (t != null) t.dispose();
        IMAGES.clear();
    }

    private final Sprites sprites;
    private final String linkage;
    private final int animId;
    private final boolean silhouette;
    private final float size;
    private final float[] box = new float[4];
    private final Texture image;
    private final boolean ok;

    /** @param itemId id de données : 1000+ objet à points, 0..999 objet spécial */
    public ItemIcon(Sprites sprites, int itemId, boolean silhouette, float size) {
        this.sprites = sprites;
        this.linkage = itemId >= 1000 ? "hammer_item_score" : "hammer_item_special";
        this.animId = itemId >= 1000 ? itemId - 1000 : itemId; // Item.initItem : gotoAndStop(id+1)
        this.silhouette = silhouette;
        this.size = size;
        this.image = image(itemId);
        if (image != null) {
            box[2] = image.getWidth() / IMAGE_RES;
            box[3] = image.getHeight() / IMAGE_RES;
            this.ok = true;
        } else {
            this.ok = sprites != null && sprites.has(linkage) && sprites.bounds(linkage, animId, box);
        }
    }

    @Override
    public float getPrefWidth() {
        return size;
    }

    @Override
    public float getPrefHeight() {
        return size;
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (!ok || !(batch instanceof SpriteBatch)) return;
        float scale = Math.min(MAX_SCALE, Math.min(getWidth() / box[2], getHeight() / box[3]));
        float cx = getX() + getWidth() / 2, cy = getY() + getHeight() / 2;
        Color old = batch.getColor().cpy();
        if (silhouette) batch.setColor(0.1f, 0.1f, 0.15f, 0.55f * parentAlpha);
        else batch.setColor(1, 1, 1, parentAlpha);
        if (image != null) {
            float w = box[2] * scale, h = box[3] * scale;
            batch.draw(image, cx - w / 2, cy - h / 2, w, h);
        } else {
            // Centre du cadre Flash (y vers le bas) placé au centre du widget (y vers le haut) :
            // x gdx = x + scale·X', y gdx = worldHeight - scale·Y'
            float x = cx - scale * (box[0] + box[2] / 2);
            float worldHeight = cy + scale * (box[1] + box[3] / 2);
            sprites.draw((SpriteBatch) batch, linkage, animId, 1, x, 0, scale, scale, worldHeight);
        }
        batch.setColor(old);
    }
}
