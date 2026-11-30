package hammerfest.sim;

/**
 * Nombre d'images des animations, lu depuis les clips Flash exportés (assets/sprites).
 * L'Animator d'origine s'appuie sur {@code sub._totalframes} : cette durée influe sur le gameplay
 * (fin d'attaque, d'atterrissage…), d'où sa présence côté simulation.
 */
public interface FrameSource {

    /** Images du sous-clip de l'animation {@code animId} du clip {@code linkage} (au moins 1). */
    int frames(String linkage, int animId);

    /**
     * Image du sous-clip affichée en y entrant par nextFrame : celle dont le script fait gotoAndPlay(n) renvoie à n
     * (chute d'Igor : 19 → 8, elle boucle et ne finit jamais) ; {@code frame} sinon.
     */
    default int enterFrame(String linkage, int animId, int frame) {
        return frame;
    }

    /**
     * Taille du dessin affiché (largeur, hauteur en pixels du clip, avant l'échelle de l'entité) dans {@code out} :
     * image de l'état {@code animId} et son sous-clip à l'image {@code subFrame}, déformé par sub._xscale / _yscale /
     * _rotation ({@code subSx}, {@code subSy} en facteurs, {@code subRot} en degrés). C'est le _width / _height du
     * clip d'origine, qui sert aux collisions (Entity.hitBound). false si le clip est inconnu.
     */
    default boolean clipSize(String linkage, int animId, int subFrame, double subSx, double subSy, double subRot,
                             double[] out) {
        return false;
    }

    /** Le clip se relance de lui-même à l'attache (play() en image 1), même arrêté par le script. */
    default boolean playsOnAttach(String linkage) {
        return false;
    }

    /** Valeur par défaut tant que les sprites ne sont pas disponibles. */
    FrameSource DEFAULT = (linkage, animId) -> 10;
}
