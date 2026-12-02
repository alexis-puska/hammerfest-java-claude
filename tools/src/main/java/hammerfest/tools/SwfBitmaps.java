package hammerfest.tools;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Bitmaps d'origine d'un SWF, lus dans son export XML par FFDec ({@code gfx.xml}) : les PNG exportés par FFDec
 * lissent les bitmaps et les décalent d'un demi-pixel. Formats lus : DefineBitsLossless(2) (couleurs 32 bits ou
 * palette), DefineBits (avec JPEGTables), DefineBitsJPEG2 et DefineBitsJPEG3 (avec sa couche alpha).
 */
final class SwfBitmaps {

    private static final Pattern ITEM = Pattern.compile(
            "<item type=\"(PlaceObject2Tag|PlaceObject3Tag|RemoveObject2Tag|ShowFrameTag)\"([^>]*)>");
    private static final Pattern BITMAP_FILL = Pattern.compile("bitmapId=\"(\\d+)\"");
    private static final Pattern SHAPE_BOUNDS = Pattern.compile("<shapeBounds[^>]*>");

    private final String xml;

    SwfBitmaps(File xml) throws IOException {
        this.xml = new String(Files.readAllBytes(xml.toPath()), StandardCharsets.UTF_8);
    }

    /** Élément de premier niveau qui définit {@code attr="id"} (spriteId, shapeId…), avec ses sous-éléments ; null si absent. */
    String block(String attr, int id) {
        Matcher m = Pattern.compile("<item type=\"[A-Za-z0-9]+\"[^>]*\\b" + attr + "=\"" + id + "\"").matcher(xml);
        if (!m.find()) return null;
        int end = xml.indexOf("\n    <item", m.end());
        return xml.substring(m.start(), end < 0 ? xml.length() : end);
    }

    /** Caractères affichés à chaque image du clip, par profondeur croissante. */
    List<List<Integer>> frames(int spriteId) {
        String b = block("spriteId", spriteId);
        if (b == null) throw new IllegalStateException("clip " + spriteId + " absent de l'export XML");
        Map<Integer, Integer> shown = new TreeMap<>();
        List<List<Integer>> out = new ArrayList<>();
        Matcher m = ITEM.matcher(b);
        while (m.find()) {
            if (m.group(1).equals("ShowFrameTag")) {
                out.add(new ArrayList<>(shown.values()));
                continue;
            }
            int depth = Integer.parseInt(attr(m.group(2), "depth"));
            if (m.group(1).equals("RemoveObject2Tag")) {
                shown.remove(depth);
                continue;
            }
            String c = attr(m.group(2), "characterId");
            if (c != null) shown.put(depth, Integer.parseInt(c));
        }
        return out;
    }

    /**
     * Bitmap de l'image : sa seule forme (les clips, comme l'ombre de l'embout, sont ignorés) remplie d'un seul bitmap
     * à 1 pixel pour 1 pixel, qui couvre toute la forme ; null sinon (dessin vectoriel, plusieurs formes…).
     */
    BufferedImage frameBitmap(List<Integer> chars) throws IOException {
        String shape = null;
        for (int c : chars) {
            if (block("spriteId", c) != null) continue;
            if (shape != null) return null;
            shape = block("shapeId", c);
            if (shape == null) return null;
        }
        if (shape == null) return null;
        Set<Integer> fills = new LinkedHashSet<>();
        Matcher f = BITMAP_FILL.matcher(shape);
        while (f.find()) if (!f.group(1).equals("65535")) fills.add(Integer.parseInt(f.group(1)));
        if (fills.size() != 1) return null;
        BufferedImage img = bitmap(fills.iterator().next());
        Matcher sb = SHAPE_BOUNDS.matcher(shape);
        if (img == null || !sb.find()) return null;
        String bounds = sb.group();
        int w = Integer.parseInt(attr(bounds, "Xmax")) - Integer.parseInt(attr(bounds, "Xmin"));
        int h = Integer.parseInt(attr(bounds, "Ymax")) - Integer.parseInt(attr(bounds, "Ymin"));
        if (w % 20 != 0 || h % 20 != 0) return null;
        w /= 20;
        h /= 20;
        if (w == img.getWidth() && h == img.getHeight()) return img;
        // bitmap d'un pixel plus large que sa forme (JPEG de 396 px pour un corps de 395) : coupé par la forme
        if (w > img.getWidth() || h > img.getHeight() || img.getWidth() - w > 1 || img.getHeight() - h > 1) return null;
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) o.setRGB(x, y, img.getRGB(x, y));
        return o;
    }

    /** Bitmap n° id, en ARGB non prémultiplié ; null si le format n'est pas lu. */
    BufferedImage bitmap(int id) throws IOException {
        Matcher m = Pattern.compile("<item type=\"(DefineBits[A-Za-z0-9]*)\"[^>]*\\bcharacterID=\"" + id + "\"[^>]*>").matcher(xml);
        if (!m.find()) return null;
        String tag = m.group();
        switch (m.group(1)) {
            case "DefineBitsLosslessTag":
                return lossless(tag, false);
            case "DefineBitsLossless2Tag":
                return lossless(tag, true);
            case "DefineBitsTag": {
                Matcher t = Pattern.compile("<item type=\"JPEGTablesTag\"[^>]*jpegData=\"([0-9a-f]*)\"").matcher(xml);
                byte[] tables = t.find() ? hex(t.group(1)) : new byte[0], data = stripBadHeader(hex(attr(tag, "jpegData")));
                ByteArrayOutputStream joined = new ByteArrayOutputStream();
                // tables sans leur fin (FFD9), image sans son début (FFD8)
                int tl = tables.length >= 2 && (tables[tables.length - 2] & 0xFF) == 0xFF && (tables[tables.length - 1] & 0xFF) == 0xD9
                        ? tables.length - 2 : tables.length;
                joined.write(tables, 0, tl);
                int skip = tl > 0 && data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 ? 2 : 0;
                joined.write(data, skip, data.length - skip);
                return jpeg(joined.toByteArray(), null);
            }
            case "DefineBitsJPEG2Tag":
                return jpeg(stripBadHeader(hex(attr(tag, "imageData"))), null);
            case "DefineBitsJPEG3Tag": {
                String a = attr(tag, "bitmapAlphaData");
                return jpeg(stripBadHeader(hex(attr(tag, "imageData"))), a == null || a.isEmpty() ? null : inflate(hex(a)));
            }
            default:
                return null;
        }
    }

    /** DefineBitsLossless(2) : format 5 (ARGB, prémultiplié pour la version 2) ou 3 (palette, lignes alignées sur 4 octets). */
    static BufferedImage lossless(String tag, boolean alpha) throws IOException {
        int format = Integer.parseInt(attr(tag, "bitmapFormat"));
        int w = Integer.parseInt(attr(tag, "bitmapWidth")), h = Integer.parseInt(attr(tag, "bitmapHeight"));
        byte[] d = inflate(hex(attr(tag, "zlibBitmapData")));
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        if (format == 5) {
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int o = (y * w + x) * 4;
                    img.setRGB(x, y, argb(alpha ? d[o] & 0xFF : 255, d[o + 1] & 0xFF, d[o + 2] & 0xFF, d[o + 3] & 0xFF, alpha));
                }
        } else if (format == 3) {
            int colors = Integer.parseInt(attr(tag, "bitmapColorTableSize")) + 1, size = alpha ? 4 : 3;
            int row = (w + 3) & ~3, base = colors * size;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int o = (d[base + y * row + x] & 0xFF) * size;
                    img.setRGB(x, y, argb(alpha ? d[o + 3] & 0xFF : 255, d[o] & 0xFF, d[o + 1] & 0xFF, d[o + 2] & 0xFF, alpha));
                }
        } else {
            return null;
        }
        return img;
    }

    /** JPEG, avec la couche alpha de DefineBitsJPEG3 (couleurs prémultipliées par elle, comme dans Flash). */
    static BufferedImage jpeg(byte[] data, byte[] alpha) throws IOException {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(data));
        if (src == null) return null;
        BufferedImage img = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < src.getHeight(); y++)
            for (int x = 0; x < src.getWidth(); x++) {
                int rgb = src.getRGB(x, y);
                int a = alpha == null ? 255 : alpha[y * src.getWidth() + x] & 0xFF;
                img.setRGB(x, y, argb(a, (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha != null));
            }
        return img;
    }

    /** Pixel ARGB non prémultiplié (couleurs divisées par l'alpha quand elles sont prémultipliées). */
    static int argb(int a, int r, int g, int b, boolean premultiplied) {
        if (a == 0) return 0;
        if (premultiplied && a < 255) {
            r = Math.min(255, (r * 255 + a / 2) / a);
            g = Math.min(255, (g * 255 + a / 2) / a);
            b = Math.min(255, (b * 255 + a / 2) / a);
        }
        return a << 24 | r << 16 | g << 8 | b;
    }

    /** Certains JPEG de SWF commencent par une fausse fin et un faux début (FFD9 FFD8) : retirés. */
    static byte[] stripBadHeader(byte[] d) {
        if (d.length >= 4 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD9 && (d[2] & 0xFF) == 0xFF && (d[3] & 0xFF) == 0xD8) {
            byte[] o = new byte[d.length - 4];
            System.arraycopy(d, 4, o, 0, o.length);
            return o;
        }
        return d;
    }

    static byte[] inflate(byte[] z) throws IOException {
        Inflater inf = new Inflater();
        inf.setInput(z);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        try {
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                out.write(buf, 0, n);
            }
        } catch (DataFormatException e) {
            throw new IOException(e);
        } finally {
            inf.end();
        }
        return out.toByteArray();
    }

    static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    /** Valeur de l'attribut {@code name="…"} dans le texte d'un élément ; null si absent. */
    static String attr(String s, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"([^\"]*)\"").matcher(s);
        return m.find() ? m.group(1) : null;
    }
}
