package hammerfest.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.utils.GdxRuntimeException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/**
 * Page d'atlas compressée en DXT5 (.zktx, voir {@link Dxt5}) : {@link #prepare} lit et dézippe le fichier (sans
 * OpenGL, possible hors du fil de rendu), {@link #consumeCustomData} l'envoie tel quel à la carte graphique. Carte sans
 * S3TC (rare) : décompressée par le processeur et envoyée en RGBA8888, comme un PNG.
 */
public class Dxt5TextureData implements TextureData {

    private static Boolean supported;

    /** La carte graphique garde-t-elle les textures DXT5 compressées ? (à appeler sur le fil de rendu) */
    public static boolean supported() {
        if (supported == null) {
            supported = Gdx.graphics != null && (Gdx.graphics.supportsExtension("GL_EXT_texture_compression_s3tc")
                    || Gdx.graphics.supportsExtension("GL_WEBGL_compressed_texture_s3tc"));
        }
        return supported;
    }

    private final FileHandle file;
    private Dxt5.Image image;
    private int width, height;

    public Dxt5TextureData(FileHandle file) {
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
            image = Dxt5.readZktx(in);
        } catch (IOException e) {
            throw new GdxRuntimeException("page DXT5 illisible : " + file, e);
        }
        width = image.width;
        height = image.height;
    }

    @Override
    public void consumeCustomData(int target) {
        if (image == null) prepare();
        ByteBuffer data = image.data;
        if (supported()) {
            Gdx.gl.glCompressedTexImage2D(target, 0, Dxt5.GL_COMPRESSED_RGBA_S3TC_DXT5, width, height, 0,
                    data.remaining(), data);
        } else {
            ByteBuffer rgba = ByteBuffer.allocateDirect(width * height * 4);
            Dxt5.decode(data, width, height, rgba);
            Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1);
            Gdx.gl.glTexImage2D(target, 0, GL20.GL_RGBA, width, height, 0, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, rgba);
        }
        image = null; // données envoyées : le tampon est libéré avec la page
    }

    @Override
    public Pixmap consumePixmap() {
        throw new GdxRuntimeException("page DXT5 : pas de Pixmap");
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
