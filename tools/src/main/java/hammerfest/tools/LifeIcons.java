package hammerfest.tools;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Icônes de vie des personnages de la coop en ligne : le chapeau de chacun à la place du cône d'Igor
 * (hammer_interf_life), tiré de l'export FFDec du clip des chapeaux (429), recadré sur ses pixels visibles et écrit à
 * {@link #SCALE} texels par pixel Flash.
 *
 * <ul>
 *   <li>{@code sandy.png} : capuche de Sandy, image 10 du clip (export à 100 %, agrandi) ;</li>
 *   <li>{@code igorette.png}, {@code sandette.png} : clip figé des variantes (export à 200 % de export-variants.sh).</li>
 * </ul>
 *
 * <p>Usage : LifeIcons &lt;build/swf-export&gt; &lt;assets/images/lives&gt;</p>
 */
public final class LifeIcons {

    /** Texels par pixel Flash des icônes écrites. */
    static final int SCALE = 2;

    public static void main(String[] args) throws Exception {
        File in = new File(args[0]), out = new File(args[1]);
        if (!out.isDirectory() && !out.mkdirs()) throw new IllegalStateException("dossier impossible : " + out);
        write(new File(in, "anims/DefineSprite_429/10.png"), 1, new File(out, "sandy.png"));
        write(new File(in, "hats-igorette-x2/DefineSprite_429/1.png"), 2, new File(out, "igorette.png"));
        write(new File(in, "hats-sandette-x2/DefineSprite_429/1.png"), 2, new File(out, "sandette.png"));
    }

    /** Recadre l'image (à {@code zoom} texels par pixel Flash) et l'écrit à {@link #SCALE}. */
    static void write(File src, int zoom, File dst) throws Exception {
        if (!src.isFile()) throw new IllegalStateException(src + " absent : lancer export-variants.sh igorette sandette");
        BufferedImage img = trim(ImageIO.read(src));
        int w = img.getWidth() * SCALE / zoom, h = img.getHeight() * SCALE / zoom;
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = o.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(img, 0, 0, w, h, null);
        g.dispose();
        ImageIO.write(o, "png", dst);
        System.out.println(dst.getName() + " : " + w + " x " + h);
    }

    /** Image réduite à ses pixels non transparents. */
    static BufferedImage trim(BufferedImage img) {
        int x0 = img.getWidth(), y0 = img.getHeight(), x1 = -1, y1 = -1;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if ((img.getRGB(x, y) >>> 24) == 0) continue;
                x0 = Math.min(x0, x);
                y0 = Math.min(y0, y);
                x1 = Math.max(x1, x);
                y1 = Math.max(y1, y);
            }
        }
        if (x1 < 0) throw new IllegalStateException("image vide");
        return img.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
    }

    private LifeIcons() {
    }
}
