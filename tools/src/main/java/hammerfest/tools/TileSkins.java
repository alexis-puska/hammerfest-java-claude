package hammerfest.tools;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * Écrit les textures de dalles ({@code images/tiles/tile_NN.png} et {@code end_NN.png}) depuis l'export FFDec du
 * symbole « tile » de gfx : clip « skin » (573, une image par habillage, 63 en tout) et « endTile » (699). Le jeu
 * choisit l'habillage par {@code skin.gotoAndStop("" + id)} : sans étiquette, c'est l'image n° id. Les PNG fournis
 * avec les sources d'origine sautent les images 20, 21, 41 et 42 et sont renumérotés à partir de là (tile_54 =
 * image 58) : on ne s'en sert pas.
 *
 * <p>Bitmaps d'origine : chaque image des deux clips est une forme remplie d'un seul bitmap (corps 395×20 en
 * (0, 0), embout 5×20 en (-5, 0)), lu tel quel dans l'export XML du SWF ({@code gfx.xml}, à côté du dossier
 * d'export). Les PNG de FFDec, eux, lissent ces bitmaps et les décalent d'un demi-pixel, ou d'un pixel entier pour
 * certains : corps flou, contour noir du bas perdu, embout d'une ligne trop bas (encoche en haut du bout des
 * plateformes, sans son contour du bas).</p>
 *
 * <p>Seuls les habillages vectoriels (20, 21, 41, 42) viennent encore de l'export FFDec, cadrés sur leur dessin :</p>
 * <ul>
 *   <li>dalle 395×20 à partir de son premier pixel opaque (coin haut gauche de la case) ;</li>
 *   <li>embout réduit à ses colonnes opaques, sur les mêmes lignes que la dalle et sans son ombre (dessinée à
 *   part).</li>
 * </ul>
 * <p>LevelRenderer cale l'embout sur le bout de la plateforme et coupe le corps là où il commence : dans Flash, le
 * masque du corps (maskTile, à x = -4,75) s'arrête 4,75 px avant le bout ; le biseau de l'embout laisse voir le fond,
 * pas le corps.</p>
 *
 * <p>Usage : TileSkins &lt;dossier export gfx&gt; &lt;assets/images/tiles&gt;</p>
 */
public final class TileSkins {

    static final int SKIN_CLIP = 573, END_CLIP = 699;
    static final int TILE_W = 395, TILE_H = 20;

    public static void main(String[] args) throws Exception {
        File gfx = new File(args[0]), out = new File(args[1]);
        File skins = new File(gfx, "DefineSprite_" + SKIN_CLIP), ends = new File(gfx, "DefineSprite_" + END_CLIP);
        File xml = new File(gfx.getParentFile(), gfx.getName() + ".xml");
        SwfBitmaps raw = xml.isFile() ? new SwfBitmaps(xml) : null;
        if (raw == null) System.out.println("  " + xml + " absent : dalles prises dans l'export FFDec (lissées)");
        List<List<Integer>> skinFrames = raw == null ? null : raw.frames(SKIN_CLIP);
        List<List<Integer>> endFrames = raw == null ? null : raw.frames(END_CLIP);
        int written = 0, fromSwf = 0;
        for (int n = 1; ; n++) {
            File s = new File(skins, n + ".png"), e = new File(ends, n + ".png");
            if (!s.exists()) break;
            String nn = String.format("%02d", n);
            File tile = new File(out, "tile_" + nn + ".png"), end = new File(out, "end_" + nn + ".png");
            BufferedImage rs = raw == null || n > skinFrames.size() ? null : raw.frameBitmap(skinFrames.get(n - 1));
            BufferedImage re = raw == null || n > endFrames.size() ? null : raw.frameBitmap(endFrames.get(n - 1));
            if (rs != null && rs.getWidth() == TILE_W && rs.getHeight() == TILE_H && re != null && re.getHeight() == TILE_H) {
                ImageIO.write(rs, "png", tile);
                ImageIO.write(re, "png", end);
                written += 2;
                fromSwf++;
                continue;
            }
            BufferedImage skin = ImageIO.read(s);
            int[] box = opaqueBox(skin);
            BufferedImage t = crop(skin, box[0], box[1], TILE_W, TILE_H);
            // dessin d'un pixel plus étroit et plus bas que la case (habillages à (6, 6)) : ligne noire du bas
            // rétablie, dernière colonne prolongée (plateformes de 20 cases)
            boolean blackBottom = emptyRow(t, TILE_H - 1);
            if (blackBottom) blackBottom(t);
            extendRight(t);
            ImageIO.write(t, "png", tile);
            written++;
            if (e.exists()) {
                BufferedImage img = ImageIO.read(e);
                int[] eb = opaqueBox(img);
                BufferedImage c = crop(img, eb[0], box[1], eb[2] - eb[0] + 1, TILE_H);
                clearBelow(c, eb[3] - box[1]); // ombre sous l'embout
                if (blackBottom) blackBottom(c);
                ImageIO.write(c, "png", end);
                written++;
            }
        }
        System.out.println("  " + written + " textures de dalles écrites dans " + out + " (" + fromSwf
                + " habillages depuis les bitmaps du SWF)");
    }

    /** {x min, y min, x max, y max} des pixels opaques. */
    static int[] opaqueBox(BufferedImage img) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = -1, y1 = -1;
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++)
                if (img.getRGB(x, y) >>> 24 == 255) {
                    x0 = Math.min(x0, x);
                    y0 = Math.min(y0, y);
                    x1 = Math.max(x1, x);
                    y1 = Math.max(y1, y);
                }
        if (x1 < 0) throw new IllegalStateException("image vide");
        return new int[]{x0, y0, x1, y1};
    }

    static boolean emptyRow(BufferedImage img, int y) {
        for (int x = 0; x < img.getWidth(); x++) if (img.getRGB(x, y) >>> 24 != 0) return false;
        return true;
    }

    /** Dernière ligne : noire sous les pixels opaques de l'avant-dernière (contour du bas). */
    static void blackBottom(BufferedImage img) {
        int y = img.getHeight() - 1;
        for (int x = 0; x < img.getWidth(); x++) if (img.getRGB(x, y - 1) >>> 24 == 255) img.setRGB(x, y, 0xFF000000);
    }

    /** Colonnes vides de droite : copie de la dernière colonne dessinée. */
    static void extendRight(BufferedImage img) {
        int last = img.getWidth() - 1;
        while (last > 0 && emptyColumn(img, last)) last--;
        for (int x = last + 1; x < img.getWidth(); x++)
            for (int y = 0; y < img.getHeight(); y++) img.setRGB(x, y, img.getRGB(last, y));
    }

    static boolean emptyColumn(BufferedImage img, int x) {
        for (int y = 0; y < img.getHeight(); y++) if (img.getRGB(x, y) >>> 24 != 0) return false;
        return true;
    }

    /** Efface les lignes après {@code lastRow}. */
    static void clearBelow(BufferedImage img, int lastRow) {
        for (int y = Math.max(0, lastRow + 1); y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++) img.setRGB(x, y, 0);
    }

    static BufferedImage crop(BufferedImage img, int x, int y, int w, int h) {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int j = 0; j < h; j++)
            for (int i = 0; i < w; i++)
                if (x + i < img.getWidth() && y + j < img.getHeight()) o.setRGB(i, j, img.getRGB(x + i, y + j));
        return o;
    }

    private TileSkins() {
    }
}
