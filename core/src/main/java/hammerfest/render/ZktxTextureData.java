package hammerfest.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.glutils.GLVersion;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.GdxRuntimeException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * Page d'atlas compressée (.zktx, voir {@link Zktx}) : DXT5 sur ordinateur, ETC2 dans le paquet Raspberry Pi.
 * {@link #prepare} lit et dézippe le fichier (sans OpenGL, possible hors du fil de rendu), {@link #consumeCustomData}
 * l'envoie tel quel à la carte graphique. Carte qui ne gère pas le format : page décompressée par le processeur et
 * envoyée en RGBA8888, comme un PNG (4 fois plus de mémoire graphique).
 */
public class ZktxTextureData implements TextureData {

    private static Boolean dxt5, etc2;

    /** La carte graphique garde-t-elle les textures DXT5 compressées ? (à appeler sur le fil de rendu) */
    public static boolean dxt5Supported() {
        if (dxt5 == null) {
            dxt5 = Gdx.graphics != null && (Gdx.graphics.supportsExtension("GL_EXT_texture_compression_s3tc")
                    || Gdx.graphics.supportsExtension("GL_WEBGL_compressed_texture_s3tc"));
            log("DXT5", dxt5);
        }
        return dxt5;
    }

    /**
     * La carte graphique garde-t-elle les textures ETC2 compressées ? OpenGL ES 3.0 ou plus (Raspberry Pi 4 et 5 avec
     * l'option --gles), OpenGL 4.3 (ARB_ES3_compatibility), ou format annoncé par la carte. À appeler sur le fil de rendu.
     */
    public static boolean etc2Supported() {
        if (etc2 == null) {
            boolean ok = false;
            if (Gdx.graphics != null) {
                GLVersion v = Gdx.graphics.getGLVersion();
                ok = v.getType() == GLVersion.Type.GLES && v.isVersionEqualToOrHigher(3, 0)
                        || Gdx.graphics.supportsExtension("GL_ARB_ES3_compatibility")
                        || compressedFormatListed(Etc2.GL_COMPRESSED_RGBA8_ETC2_EAC);
            }
            etc2 = ok;
            log("ETC2", ok);
        }
        return etc2;
    }

    /** Format présent dans GL_COMPRESSED_TEXTURE_FORMATS (liste des formats compressés de la carte). */
    private static boolean compressedFormatListed(int format) {
        try {
            IntBuffer n = BufferUtils.newIntBuffer(16);
            Gdx.gl.glGetIntegerv(GL20.GL_NUM_COMPRESSED_TEXTURE_FORMATS, n);
            int count = n.get(0);
            if (count <= 0) return false;
            IntBuffer list = BufferUtils.newIntBuffer(Math.max(16, count));
            Gdx.gl.glGetIntegerv(GL20.GL_COMPRESSED_TEXTURE_FORMATS, list);
            for (int i = 0; i < count; i++) if (list.get(i) == format) return true;
        } catch (RuntimeException ignored) {
            // liste indisponible : format considéré absent
        }
        return false;
    }

    private static void log(String format, boolean supported) {
        if (Gdx.app == null) return;
        Gdx.app.log("Textures", "pages d'atlas " + format + (supported
                ? " : gardées compressées par la carte graphique"
                : " : format non géré par la carte, décompressées par le processeur (4 fois plus de mémoire)"));
    }

    private final FileHandle file;
    private Zktx.Image image;
    private int width, height;

    public ZktxTextureData(FileHandle file) {
        this.file = file;
    }

    @Override
    public TextureDataType getType() {
        return TextureDataType.Custom;
    }

    @Override
    public boolean isPrepared() {
        return image != null;
    }

    @Override
    public void prepare() {
        if (image != null) return;
        try (InputStream in = file.read()) {
            image = Zktx.read(in);
        } catch (IOException e) {
            throw new GdxRuntimeException("page compressée illisible : " + file, e);
        }
        width = image.width;
        height = image.height;
    }

    @Override
    public void consumeCustomData(int target) {
        if (image == null) prepare();
        ByteBuffer data = image.data;
        boolean etc = image.format == Etc2.GL_COMPRESSED_RGBA8_ETC2_EAC;
        if (etc ? etc2Supported() : dxt5Supported()) {
            Gdx.gl.glCompressedTexImage2D(target, 0, image.format, width, height, 0, data.remaining(), data);
        } else {
            ByteBuffer rgba = ByteBuffer.allocateDirect(width * height * 4);
            if (etc) {
                Etc2.decode(data, width, height, rgba);
            } else {
                Dxt5.decode(data, width, height, rgba);
            }
            Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1);
            Gdx.gl.glTexImage2D(target, 0, GL20.GL_RGBA, width, height, 0, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, rgba);
        }
        image = null; // données envoyées : le tampon est libéré avec la page
    }

    @Override
    public Pixmap consumePixmap() {
        throw new GdxRuntimeException("page compressée : pas de Pixmap");
    }

    @Override
    public boolean disposePixmap() {
        return false;
    }

    @Override
    public int getWidth() {
        return width;
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public Pixmap.Format getFormat() {
        return Pixmap.Format.RGBA8888;
    }

    @Override
    public boolean useMipMaps() {
        return false;
    }

    /** Non géré : rien à recharger sur ordinateur (pas de perte du contexte OpenGL), et le tampon est libéré. */
    @Override
    public boolean isManaged() {
        return false;
    }
}
