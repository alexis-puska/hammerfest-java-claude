package hammerfest.lwjgl3;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.DefaultLwjgl3Input;
import hammerfest.input.Keyboard;
import org.lwjgl.glfw.GLFW;

/**
 * Disposition du clavier lue par GLFW : glfwGetKeyName donne la lettre que tape chaque touche imprimable selon la
 * disposition en cours (AZERTY : touche GLFW_KEY_Q -> « a »), convertie en code libGDX.
 */
final class Lwjgl3KeyboardLayout implements Keyboard.Layout {

    /**
     * Touches imprimables de GLFW (codes sans touche, entre elles ou absentes du clavier : glfwGetKeyName y signale une erreur
     * « Invalid scancode -1 » dans la console).
     */
    private static final int[] PRINTABLE = printable();

    private static int[] printable() {
        java.util.List<Integer> keys = new java.util.ArrayList<>();
        keys.add(GLFW.GLFW_KEY_APOSTROPHE);
        for (int k = GLFW.GLFW_KEY_COMMA; k <= GLFW.GLFW_KEY_9; k++) keys.add(k); // , - . / 0..9
        keys.add(GLFW.GLFW_KEY_SEMICOLON);
        keys.add(GLFW.GLFW_KEY_EQUAL);
        for (int k = GLFW.GLFW_KEY_A; k <= GLFW.GLFW_KEY_RIGHT_BRACKET; k++) keys.add(k); // A..Z [ \ ]
        keys.add(GLFW.GLFW_KEY_GRAVE_ACCENT); // pas WORLD_1 / WORLD_2 : absentes de la plupart des claviers (même erreur)
        return keys.stream().mapToInt(Integer::intValue).toArray();
    }

    @Override
    public int keyFor(char letter) {
        if (!(Gdx.input instanceof DefaultLwjgl3Input)) return -1;
        DefaultLwjgl3Input input = (DefaultLwjgl3Input) Gdx.input;
        for (int key : PRINTABLE) {
            String name = GLFW.glfwGetKeyName(key, 0);
            if (name != null && name.length() == 1 && Character.toLowerCase(name.charAt(0)) == letter) {
                return input.getGdxKeyCode(key);
            }
        }
        return -1;
    }
}
