package hammerfest.net;

/** Événement réseau, mis en file par le thread réseau et lu par le thread de rendu ({@code poll()}). */
public final class NetEvent {

    public enum Type {
        /** Hôte : un joueur demande à rejoindre ({@link #name}). */
        JOIN_ASKED,
        /** Client : l'hôte {@link #name} a accepté. */
        ACCEPTED,
        /** Client : l'hôte {@link #name} a refusé ({@link #text} = raison). */
        REFUSED,
        /** Client : pas de réponse de l'hôte dans le délai. */
        TIMED_OUT,
        /** Connexion perdue ou fermée par l'autre joueur ({@link #text} = raison). */
        DISCONNECTED,
        /** Message de jeu reçu ({@link #message}). */
        MESSAGE,
        /** Hôte : un invité parti revient dans la partie lancée, sur le même personnage ({@link #pid}). */
        REJOINED
    }

    public final Type type;
    public final String name;
    public final String text;
    public final Object message;
    /** Hôte : numéro de joueur de l'invité concerné (MESSAGE, DISCONNECTED), 0 sinon. */
    public final int pid;

    NetEvent(Type type, String name, String text, Object message) {
        this(type, name, text, message, 0);
    }

    NetEvent(Type type, String name, String text, Object message, int pid) {
        this.type = type;
        this.name = name;
        this.text = text;
        this.message = message;
        this.pid = pid;
    }

    @Override
    public String toString() {
        return type + (name != null ? " " + name : "") + (text != null ? " (" + text + ")" : "");
    }
}
