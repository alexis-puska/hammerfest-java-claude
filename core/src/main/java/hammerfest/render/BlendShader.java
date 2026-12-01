package hammerfest.render;

import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.Disposable;

/**
 * Mode de fusion « superposition » (overlay) de Flash, que le mélange fixe d'OpenGL ne sait pas faire : approché en
 * deux passes sur le fond b, pour une couche de couleur s et d'opacité a.
 * <ul>
 *   <li>assombrir (s &lt; 0,5) : b × (1 - 0,67 a (1 - 2s)), mélange (DST_COLOR, ZERO) ;</li>
 *   <li>éclaircir (s &gt; 0,5) : b + 0,75 a (2s - 1) (1 - b), mélange (ONE_MINUS_DST_COLOR, ONE).</li>
 * </ul>
 * L'overlay exact vaut b + (2s - 1) min(b, 1 - b) : exact sur fond sombre pour l'assombrissement, sur fond clair pour
 * l'éclaircissement ; les coefficients modèrent les deux autres cas (noir sur fond clair à 75 % : 50 % en Flash, 50 %
 * ici).
 */
public final class BlendShader implements Disposable {

    private static final String VERTEX = ""
            + "attribute vec4 " + ShaderProgram.POSITION_ATTRIBUTE + ";\n"
            + "attribute vec4 " + ShaderProgram.COLOR_ATTRIBUTE + ";\n"
            + "attribute vec2 " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n"
            + "uniform mat4 u_projTrans;\n"
            + "varying vec4 v_color;\n"
            + "varying vec2 v_texCoords;\n"
            + "void main() {\n"
            + "  v_color = " + ShaderProgram.COLOR_ATTRIBUTE + ";\n"
            + "  v_color.a = v_color.a * (255.0/254.0);\n"
            + "  v_texCoords = " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n"
            + "  gl_Position = u_projTrans * " + ShaderProgram.POSITION_ATTRIBUTE + ";\n"
            + "}\n";

    private static String fragment(String body) {
        return "#ifdef GL_ES\nprecision mediump float;\n#endif\n"
                + "varying vec4 v_color;\n"
                + "varying vec2 v_texCoords;\n"
                + "uniform sampler2D u_texture;\n"
                + "void main() {\n"
                + "  vec4 t = texture2D(u_texture, v_texCoords) * v_color;\n"
                + body
                + "}\n";
    }

    private final ShaderProgram darken = compile(fragment(
            "  gl_FragColor = vec4(1.0 - 0.67 * t.a * max(vec3(0.0), 1.0 - 2.0 * t.rgb), 1.0);\n"));
    private final ShaderProgram lighten = compile(fragment(
            "  gl_FragColor = vec4(0.75 * t.a * max(vec3(0.0), 2.0 * t.rgb - 1.0), 0.0);\n"));

    private static ShaderProgram compile(String fragment) {
        ShaderProgram.pedantic = false;
        ShaderProgram p = new ShaderProgram(VERTEX, fragment);
        if (p.isCompiled()) return p;
        p.dispose();
        return null;
    }

    /** Passe d'assombrissement, null si le shader n'a pas pu être compilé. */
    public ShaderProgram darken() {
        return darken;
    }

    /** Passe d'éclaircissement, null si le shader n'a pas pu être compilé. */
    public ShaderProgram lighten() {
        return lighten;
    }

    @Override
    public void dispose() {
        if (darken != null) darken.dispose();
        if (lighten != null) lighten.dispose();
    }
}
