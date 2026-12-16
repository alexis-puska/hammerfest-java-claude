package hammerfest.net;

import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.FrameworkMessage;

/**
 * Ping (aller-retour TCP, en ms) avec l'autre joueur, par le ping intégré à KryoNet
 * ({@link Connection#updateReturnTripTime()}) : aucun message du jeu en plus, l'autre côté répond de lui-même.
 * Une mesure par seconde au plus ; tant qu'une réponse se fait attendre au-delà du dernier ping, le temps écoulé
 * est affiché (coupure ou ralentissement visible tout de suite). Pas de nouvel envoi avant la réponse (5 s au
 * plus) : KryoNet ne compte que la réponse au dernier ping envoyé.
 */
final class PingMeter {

    private static final long INTERVAL_MS = 1000, GIVE_UP_MS = 5000;

    private int sent;
    private long sentAt;
    private boolean waiting;
    private int ms = -1;

    /** Envoie un ping s'il est temps (appelé à chaque image). */
    synchronized void tick(Connection c) {
        if (c == null || !c.isConnected()) return;
        long now = System.currentTimeMillis();
        if (now - sentAt < (waiting ? GIVE_UP_MS : INTERVAL_MS)) return;
        sentAt = now;
        waiting = true;
        sent++;
        c.updateReturnTripTime(); // ping numéro sent - 1 (KryoNet compte à partir de 0)
    }

    /** Message reçu sur la connexion : réponse au dernier ping envoyé ? */
    synchronized void received(Connection c, Object o) {
        if (!(o instanceof FrameworkMessage.Ping)) return;
        FrameworkMessage.Ping p = (FrameworkMessage.Ping) o;
        if (!p.isReply || !waiting || p.id != sent - 1) return;
        waiting = false;
        ms = c.getReturnTripTime();
    }

    /** Dernier ping en ms (ou le temps d'attente de la réponse en cours s'il est plus long), -1 avant la 1re mesure. */
    synchronized int ms() {
        if (ms < 0) return -1;
        return waiting ? (int) Math.max(ms, System.currentTimeMillis() - sentAt) : ms;
    }
}
