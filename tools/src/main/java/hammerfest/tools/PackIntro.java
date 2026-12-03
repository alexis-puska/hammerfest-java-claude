package hammerfest.tools;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.tools.texturepacker.TexturePacker;
import hammerfest.intro.IntroMovie;
import hammerfest.json.Jsons;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Introduction du jeu (intro.swf, introDesert.swf) : timelines, formes et textes lus dans l'export FFDec
 * ({@code export-intro.sh} : XML de chaque SWF et formes à 200 %), écrits en {@code assets/intro/<swf>.json}
 * ({@link IntroMovie}) et en un atlas {@code assets/sprites/intro.atlas} (formes identiques des deux SWF une seule
 * fois ; formes de morphing dessinées à leur état de départ par {@link ShapeRaster}, seul état utilisé).
 *
 * <p>Formes qui ne sont qu'un bitmap à 100 % (fond photo de la première scène, JPEG 420×325) : FFDec les étire ×2,
 * floues ; remplacées par le bitmap d'origine agrandi ×2 par waifu2x sur le processeur
 * ({@link UpscaleGfx#waifu2x}, résultat gardé dans le dossier de travail). Sans waifu2x : export FFDec.</p>
 *
 * <p>Arguments : dossier de l'export ({@code build/swf-export/intro}), dossier {@code assets}, dossier de waifu2x,
 * dossier de travail ; propriété {@code hammerfest.noise} : débruitage (2 par défaut).</p>
 */
public final class PackIntro {

    /** Échelle de l'export FFDec des formes (-zoom 2) : texels par pixel Flash. */
    static final int ZOOM = 2;
    private static File waifu, work;

    public static void main(String[] args) throws Exception {
        File export = new File(args[0]);
        File assets = new File(args[1]);
        waifu = args.length > 2 ? new File(args[2]) : null;
        work = args.length > 3 ? new File(args[3]) : new File(export, "upscale");
        File staging = new File(export, "staging");
        deleteRecursively(staging);
        staging.mkdirs();
        Map<String, String> regionByHash = new HashMap<>();
        File outDir = new File(assets, "intro");
        outDir.mkdirs();
        String[][] movies = {{"intro", "a"}, {"introDesert", "b"}};
        for (String[] mv : movies) {
            IntroMovie movie = read(new File(export, mv[0] + ".xml"), new File(export, mv[0]), mv[1], staging, regionByHash);
            Files.writeString(new File(outDir, mv[0] + ".json").toPath(), Jsons.write(movie), StandardCharsets.UTF_8);
            System.out.println(mv[0] + " : " + movie.shapes.size() + " formes, " + movie.sprites.size() + " clips, "
                    + movie.width + "x" + movie.height);
        }
        System.out.println(regionByHash.size() + " images différentes à assembler");

        TexturePacker.Settings s = new TexturePacker.Settings();
        s.maxWidth = 2048;
        s.maxHeight = 2048;
        s.paddingX = 2;
        s.paddingY = 2;
        s.duplicatePadding = true;
        s.edgePadding = true;
        s.stripWhitespaceX = false; // cadre exact : la forme est placée par son coin (IntroMovie.Shape)
        s.stripWhitespaceY = false;
        s.filterMin = Texture.TextureFilter.Linear;
        s.filterMag = Texture.TextureFilter.Linear;
        s.silent = true;
        File sprites = new File(assets, "sprites");
        for (File old : sprites.listFiles((d, n) -> n.matches("intro\\d*\\.(png|atlas|zktx)"))) old.delete();
        TexturePacker.process(s, staging.getAbsolutePath(), sprites.getAbsolutePath(), "intro");
        deleteRecursively(staging);
        System.out.println("atlas écrit : " + new File(sprites, "intro.atlas"));
    }

    static IntroMovie read(File xml, File pngDir, String prefix, File staging, Map<String, String> regionByHash) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        Document doc = f.newDocumentBuilder().parse(xml);
        Element swf = doc.getDocumentElement();
        IntroMovie movie = new IntroMovie();
        Element rect = ShapeRaster.child(swf, "displayRect");
        movie.width = Math.round(ShapeRaster.intAttr(rect, "Xmax") / 20f);
        movie.height = Math.round(ShapeRaster.intAttr(rect, "Ymax") / 20f);
        movie.fps = Float.parseFloat(swf.getAttribute("frameRate"));
        Element tags = ShapeRaster.child(swf, "tags");
        movie.sprites.put(0, timeline(tags, Integer.parseInt(swf.getAttribute("frameCount"))));
        Map<Integer, BufferedImage> hd = upscaledBitmaps(tags, prefix);
        for (Element t : ShapeRaster.items(tags)) {
            String type = t.getAttribute("type");
            switch (type) {
                case "DefineShapeTag", "DefineShape2Tag", "DefineShape3Tag", "DefineShape4Tag" -> {
                    int id = ShapeRaster.intAttr(t, "shapeId");
                    Element b = ShapeRaster.child(t, "shapeBounds");
                    BufferedImage img = ImageIO.read(new File(pngDir, id + ".png"));
                    Integer bitmap = plainBitmap(t);
                    BufferedImage ai = bitmap == null ? null : hd.get(bitmap);
                    if (ai != null && ai.getWidth() == img.getWidth() && ai.getHeight() == img.getHeight()) {
                        System.out.println("  forme " + prefix + id + " : bitmap " + bitmap + " agrandi par waifu2x");
                        img = ai;
                    }
                    movie.shapes.put(id, shape(b, img, prefix + id, staging, regionByHash));
                }
                case "DefineMorphShapeTag", "DefineMorphShape2Tag" -> {
                    int id = ShapeRaster.intAttr(t, "characterId");
                    Element b = ShapeRaster.child(t, "startBounds");
                    int x0 = ShapeRaster.intAttr(b, "Xmin"), y0 = ShapeRaster.intAttr(b, "Ymin");
                    int w = (int) Math.ceil((ShapeRaster.intAttr(b, "Xmax") - x0) * ZOOM / 20.0);
                    int h = (int) Math.ceil((ShapeRaster.intAttr(b, "Ymax") - y0) * ZOOM / 20.0);
                    BufferedImage img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = img.createGraphics();
                    g.scale(ZOOM / 20.0, ZOOM / 20.0);
                    g.translate(-x0, -y0);
                    ShapeRaster.morphStart(t).draw(g);
                    g.dispose();
                    movie.shapes.put(id, shape(b, img, prefix + id, staging, regionByHash));
                }
                case "DefineSpriteTag" -> movie.sprites.put(ShapeRaster.intAttr(t, "spriteId"),
                        timeline(ShapeRaster.child(t, "subTags"), ShapeRaster.intAttr(t, "frameCount")));
                case "DefineEditTextTag" -> movie.texts.put(ShapeRaster.intAttr(t, "characterID"), text(t));
                case "ExportAssetsTag" -> {
                    List<Element> ids = ShapeRaster.items(ShapeRaster.child(t, "tags"));
                    List<Element> names = ShapeRaster.items(ShapeRaster.child(t, "names"));
                    for (int i = 0; i < ids.size(); i++) {
                        movie.exports.put(names.get(i).getTextContent(), Integer.parseInt(ids.get(i).getTextContent()));
                    }
                }
                default -> {
                }
            }
        }
        // boutons : zone de l'état « hit » (forme déjà lue)
        for (Element t : ShapeRaster.items(tags)) {
            if (!t.getAttribute("type").startsWith("DefineButton")) continue;
            for (Element r : ShapeRaster.items(ShapeRaster.child(t, "characters"))) {
                if (!"true".equals(r.getAttribute("buttonStateHitTest"))) continue;
                IntroMovie.Shape s = movie.shapes.get(ShapeRaster.intAttr(r, "characterId"));
                if (s == null) continue;
                float[] m = matrix(ShapeRaster.child(r, "placeMatrix"));
                IntroMovie.Button btn = new IntroMovie.Button();
                btn.x = s.x * m[0] + m[4];
                btn.y = s.y * m[3] + m[5];
                btn.w = s.w * Math.abs(m[0]);
                btn.h = s.h * Math.abs(m[3]);
                movie.buttons.put(ShapeRaster.intAttr(t, "buttonId"), btn);
            }
        }
        return movie;
    }

    /**
     * Bitmap que la forme affiche seul, à 100 %, exactement dans son cadre (remplissage bitmap sans rotation à
     * l'échelle 1, placé au coin du cadre), sinon null.
     */
    static Integer plainBitmap(Element shape) {
        Element b = ShapeRaster.child(shape, "shapeBounds");
        Integer found = null;
        Element fills = ShapeRaster.child(ShapeRaster.child(shape, "shapes"), "fillStyles");
        for (Element f : ShapeRaster.items(ShapeRaster.child(fills, "fillStyles"))) {
            String id = f.getAttribute("bitmapId");
            if (id.isEmpty() || "65535".equals(id)) continue;
            Element m = ShapeRaster.child(f, "bitmapMatrix");
            if (found != null || m == null || "true".equals(m.getAttribute("hasRotate"))
                    || ShapeRaster.dblAttr(m, "scaleX") != 20 || ShapeRaster.dblAttr(m, "scaleY") != 20
                    || ShapeRaster.intAttr(m, "translateX") != ShapeRaster.intAttr(b, "Xmin")
                    || ShapeRaster.intAttr(m, "translateY") != ShapeRaster.intAttr(b, "Ymin")) return null;
            found = Integer.parseInt(id);
        }
        return found;
    }

    /** Bitmaps JPEG du SWF utilisés seuls par une forme, agrandis ×2 par waifu2x (vide sans waifu2x). */
    private static Map<Integer, BufferedImage> upscaledBitmaps(Element tags, String prefix) throws Exception {
        Map<Integer, BufferedImage> out = new HashMap<>();
        if (waifu == null || !new File(waifu, "waifu2x-ncnn-vulkan.exe").isFile()) {
            System.out.println("  waifu2x absent : bitmaps de l'export FFDec (flous)");
            return out;
        }
        java.util.Set<Integer> used = new java.util.HashSet<>();
        for (Element t : ShapeRaster.items(tags)) {
            if (t.getAttribute("type").matches("DefineShape\\d?Tag")) {
                Integer id = plainBitmap(t);
                if (id != null) used.add(id);
            }
        }
        if (used.isEmpty()) return out;
        File in = new File(work, prefix + "-in"), ai = new File(work, prefix + "-ai");
        in.mkdirs();
        ai.mkdirs();
        for (Element t : ShapeRaster.items(tags)) {
            if (!t.getAttribute("type").equals("DefineBitsJPEG2Tag")) continue;
            int id = ShapeRaster.intAttr(t, "characterID");
            if (!used.contains(id)) continue;
            byte[] jpeg = HexFormat.of().parseHex(t.getAttribute("imageData"));
            int start = 0; // en-tête erroné FFD9 FFD8 de certains SWF
            if (jpeg.length > 4 && (jpeg[0] & 0xff) == 0xff && (jpeg[1] & 0xff) == 0xd9) start = 4;
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(jpeg, start, jpeg.length - start));
            File f = new File(in, id + ".png");
            if (!f.isFile()) ImageIO.write(img, "png", f);
        }
        int noise = Integer.parseInt(System.getProperty("hammerfest.noise", "2"));
        if (!UpscaleGfx.upToDate(in, ai, noise)) {
            System.out.println("  " + used.size() + " bitmap(s) agrandi(s) par waifu2x (processeur, débruitage " + noise + ")…");
            UpscaleGfx.clean(ai);
            UpscaleGfx.waifu2x(waifu, in, ai, noise);
            UpscaleGfx.check(in, ai);
            Files.writeString(new File(ai, UpscaleGfx.NOISE_FILE).toPath(), String.valueOf(noise));
        }
        for (int id : used) {
            File f = new File(ai, id + ".png");
            if (f.isFile()) out.put(id, ImageIO.read(f));
        }
        return out;
    }

    private static IntroMovie.Shape shape(Element bounds, BufferedImage img, String name, File staging,
                                          Map<String, String> regionByHash) throws Exception {
        IntroMovie.Shape s = new IntroMovie.Shape();
        s.x = ShapeRaster.intAttr(bounds, "Xmin") / 20f;
        s.y = ShapeRaster.intAttr(bounds, "Ymin") / 20f;
        s.w = img.getWidth() / (float) ZOOM;
        s.h = img.getHeight() / (float) ZOOM;
        String hash = hash(img);
        String region = regionByHash.get(hash);
        if (region == null) {
            region = name;
            regionByHash.put(hash, region);
            ImageIO.write(img, "png", new File(staging, region + ".png"));
        }
        s.region = region;
        return s;
    }

    private static String hash(BufferedImage img) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        int w = img.getWidth(), h = img.getHeight();
        md.update(new byte[]{(byte) (w >> 8), (byte) w, (byte) (h >> 8), (byte) h});
        int[] row = new int[w];
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(w * 4);
        for (int y = 0; y < h; y++) {
            img.getRGB(0, y, w, 1, row, 0, w);
            bb.clear();
            for (int v : row) bb.putInt(v);
            md.update(bb.array());
        }
        return HexFormat.of().formatHex(md.digest());
    }

    /** Timeline : opérations de chaque image, jusqu'à ShowFrame ; étiquettes. */
    private static IntroMovie.Sprite timeline(Element tags, int frameCount) {
        IntroMovie.Sprite sp = new IntroMovie.Sprite();
        sp.frameCount = frameCount;
        List<IntroMovie.Op> frame = new ArrayList<>();
        for (Element t : ShapeRaster.items(tags)) {
            switch (t.getAttribute("type")) {
                case "PlaceObject2Tag", "PlaceObject3Tag" -> {
                    IntroMovie.Op op = new IntroMovie.Op();
                    op.depth = ShapeRaster.intAttr(t, "depth");
                    boolean move = "true".equals(t.getAttribute("placeFlagMove"));
                    op.kind = move ? IntroMovie.Op.MOVE : IntroMovie.Op.PLACE;
                    if ("true".equals(t.getAttribute("placeFlagHasCharacter"))) op.ch = ShapeRaster.intAttr(t, "characterId");
                    if ("true".equals(t.getAttribute("placeFlagHasMatrix"))) op.m = matrix(ShapeRaster.child(t, "matrix"));
                    if ("true".equals(t.getAttribute("placeFlagHasColorTransform"))) op.cx = cxform(ShapeRaster.child(t, "colorTransform"));
                    if ("true".equals(t.getAttribute("placeFlagHasName"))) op.name = t.getAttribute("name");
                    if ("true".equals(t.getAttribute("placeFlagHasClipDepth"))) op.clipDepth = ShapeRaster.intAttr(t, "clipDepth");
                    frame.add(op);
                }
                case "RemoveObject2Tag", "RemoveObjectTag" -> {
                    IntroMovie.Op op = new IntroMovie.Op();
                    op.kind = IntroMovie.Op.REMOVE;
                    op.depth = ShapeRaster.intAttr(t, "depth");
                    frame.add(op);
                }
                case "FrameLabelTag" -> sp.labels.put(t.getAttribute("name"), sp.frames.size() + 1);
                case "ShowFrameTag" -> {
                    sp.frames.add(frame);
                    frame = new ArrayList<>();
                }
                default -> {
                }
            }
        }
        while (sp.frames.size() < frameCount) sp.frames.add(new ArrayList<>());
        return sp;
    }

    /** MATRIX de FFDec → a, b, c, d, tx, ty (px). */
    static float[] matrix(Element m) {
        if (m == null) return new float[]{1, 0, 0, 1, 0, 0};
        boolean scale = "true".equals(m.getAttribute("hasScale"));
        boolean rot = "true".equals(m.getAttribute("hasRotate"));
        return new float[]{
                scale ? (float) ShapeRaster.dblAttr(m, "scaleX") : 1,
                rot ? (float) ShapeRaster.dblAttr(m, "rotateSkew0") : 0,
                rot ? (float) ShapeRaster.dblAttr(m, "rotateSkew1") : 0,
                scale ? (float) ShapeRaster.dblAttr(m, "scaleY") : 1,
                ShapeRaster.intAttr(m, "translateX") / 20f,
                ShapeRaster.intAttr(m, "translateY") / 20f};
    }

    private static float[] cxform(Element c) {
        boolean mul = "true".equals(c.getAttribute("hasMultTerms"));
        boolean add = "true".equals(c.getAttribute("hasAddTerms"));
        String[] k = {"red", "green", "blue", "alpha"};
        float[] out = {1, 1, 1, 1, 0, 0, 0, 0};
        for (int i = 0; i < 4; i++) {
            if (mul) out[i] = ShapeRaster.intAttr(c, k[i] + "MultTerm") / 256f;
            if (add) out[4 + i] = ShapeRaster.intAttr(c, k[i] + "AddTerm");
        }
        return out;
    }

    private static IntroMovie.Text text(Element t) {
        IntroMovie.Text x = new IntroMovie.Text();
        Element b = ShapeRaster.child(t, "bounds");
        x.x = ShapeRaster.intAttr(b, "Xmin") / 20f;
        x.y = ShapeRaster.intAttr(b, "Ymin") / 20f;
        x.w = (ShapeRaster.intAttr(b, "Xmax") - ShapeRaster.intAttr(b, "Xmin")) / 20f;
        x.h = (ShapeRaster.intAttr(b, "Ymax") - ShapeRaster.intAttr(b, "Ymin")) / 20f;
        x.size = ShapeRaster.intAttr(t, "fontHeight") / 20f;
        Element c = ShapeRaster.child(t, "textColor");
        if (c != null) {
            x.color = ShapeRaster.intAttr(c, "red") << 16 | ShapeRaster.intAttr(c, "green") << 8 | ShapeRaster.intAttr(c, "blue");
        }
        x.align = ShapeRaster.intAttr(t, "align");
        x.multiline = "true".equals(t.getAttribute("multiline"));
        x.variable = t.getAttribute("variableName");
        x.initialText = unescape(t.getAttribute("initialText"));
        return x;
    }

    /** Échappements \\uXXXX de FFDec dans les attributs. */
    static String unescape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 5 < s.length() && s.charAt(i + 1) == 'u') {
                b.append((char) Integer.parseInt(s.substring(i + 2, i + 6), 16));
                i += 5;
            } else {
                b.append(ch);
            }
        }
        return b.toString();
    }

    private static void deleteRecursively(File f) {
        if (!f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursively(k);
        f.delete();
    }

    private PackIntro() {
    }
}
