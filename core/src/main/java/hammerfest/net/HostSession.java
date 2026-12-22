package hammerfest.net;

import hammerfest.ui.Tr;

import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.Server;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Hôte d'une partie en ligne : annonce la partie sur le réseau local sous le nom du joueur, reçoit les demandes de
 * connexion et les présente une à une ({@link NetEvent.Type#JOIN_ASKED}) ; l'interface appelle {@link #accept} ou
 * {@link #reject}. Les demandes suivantes attendent leur tour, et sont refusées automatiquement une fois la partie
 * complète ou lancée.
 *
 * <p>Un invité par défaut (2 joueurs) ; jusqu'à {@link #MAX_GUESTS} en coop ({@link #setCapacity}). Chaque invité
 * reçoit le numéro de joueur de la première place libre : 1 Sandy, 2 Igorette, 3 Sandette (0 est l'hôte, Igor).</p>
 *
 * <p>Partie lancée, un invité parti (connexion perdue ou départ) peut revenir : sa demande, reconnue à l'identifiant de
 * sa sauvegarde ({@code playerId}), est acceptée d'office sur le même personnage ({@link NetEvent.Type#REJOINED}).</p>
 */
public final class HostSession implements Closeable {

    /** Invités au plus (coop en ligne à 4 joueurs). */
    public static final int MAX_GUESTS = 3;

    /**
     * Invité accepté : connexion, nom, identifiant de sa sauvegarde, ping (nouveau compteur pour chacun : KryoNet
     * numérote les pings par connexion).
     */
    private static final class Guest {
        final Connection connection;
        final String name, playerId;
        final PingMeter ping = new PingMeter();

        Guest(Connection connection, String name, String playerId) {
            this.connection = connection;
            this.name = name;
            this.playerId = playerId;
        }
    }

    private final Server server = new Server(Net.WRITE_BUFFER, Net.OBJECT_BUFFER);
    private final String hostName;
    private final ConcurrentLinkedQueue<NetEvent> events = new ConcurrentLinkedQueue<>();
    private LanDiscovery.Responder responder;

    /** Demande présentée à l'hôte (et identifiant de sa sauvegarde), demandes en attente (connexion, nom, identifiant). */
    private Connection pending;
    private String pendingId;
    private final Deque<Object[]> waiting = new ArrayDeque<>();
    /** Invités par numéro de joueur (indice 0, l'hôte, toujours vide). */
    private final Guest[] guests = new Guest[MAX_GUESTS + 1];
    /** Partie lancée : invités partis, par numéro de joueur, qui peuvent revenir sur leur personnage. */
    private final Guest[] gone = new Guest[MAX_GUESTS + 1];
    private volatile int capacity = 1;
    /** Partie lancée : plus aucune arrivée. */
    private volatile boolean started;

    public HostSession(String hostName) {
        this.hostName = hostName;
        Net.register(server.getKryo());
        server.addListener(new Listener() {
            @Override
            public void received(Connection c, Object o) {
                Guest g = guestOf(c);
                if (g != null) g.ping.received(c, o);
                onReceived(c, o);
            }

            @Override
            public void disconnected(Connection c) {
                onDisconnected(c);
            }
        });
    }

    /** Ouvre les ports et l'annonce sur le réseau local. */
    public void start(int tcpPort, int udpPort, int discoveryPort) throws IOException {
        server.start();
        server.bind(tcpPort, udpPort);
        try {
            responder = new LanDiscovery.Responder(discoveryPort, tcpPort, hostName);
        } catch (IOException e) {
            responder = null; // découverte indisponible : la connexion par adresse reste possible
        }
    }

    public String hostName() {
        return hostName;
    }

    /** Nombre d'invités acceptés au plus (1 à {@link #MAX_GUESTS}) ; les invités déjà là restent. */
    public void setCapacity(int guests) {
        capacity = Math.max(1, Math.min(MAX_GUESTS, guests));
    }

    public int capacity() {
        return capacity;
    }

    private synchronized Guest guestOf(Connection c) {
        for (Guest g : guests) if (g != null && g.connection == c) return g;
        return null;
    }

    private synchronized int pidOf(Connection c) {
        for (int pid = 1; pid < guests.length; pid++) if (guests[pid] != null && guests[pid].connection == c) return pid;
        return -1;
    }

    /** Nombre d'invités acceptés. */
    public synchronized int guestCount() {
        int n = 0;
        for (Guest g : guests) if (g != null) n++;
        return n;
    }

    /** Nom de l'invité joueur {@code pid}, ou null. */
    public synchronized String guestName(int pid) {
        Guest g = pid > 0 && pid < guests.length ? guests[pid] : null;
        return g == null ? null : g.name;
    }

    /** Nom du premier invité, ou null. */
    public synchronized String peerName() {
        for (Guest g : guests) if (g != null) return g.name;
        return null;
    }

    public synchronized boolean hasPeer() {
        for (Guest g : guests) if (g != null && g.connection.isConnected()) return true;
        return false;
    }

    /** Ping avec l'invité {@code pid} en ms, -1 tant qu'il n'est pas mesuré ; à appeler à chaque image (envoie les mesures). */
    public int ping(int pid) {
        Guest g;
        synchronized (this) {
            g = pid > 0 && pid < guests.length ? guests[pid] : null;
        }
        if (g == null) return -1;
        g.ping.tick(g.connection);
        return g.ping.ms();
    }

    /** Ping le plus long parmi les invités (-1 sans mesure) ; à appeler à chaque image. */
    public int ping() {
        int worst = -1;
        for (int pid = 1; pid < guests.length; pid++) worst = Math.max(worst, ping(pid));
        return worst;
    }

    /**
     * Lance la partie : plus d'arrivée (demandes en attente refusées), invités renumérotés sans trou dans leur ordre
     * d'arrivée (1, 2, 3) puisque la simulation crée les joueurs 0..n-1. Renvoie le nombre de joueurs, hôte compris.
     */
    public synchronized int beginGame() {
        started = true;
        if (pending != null) {
            refuse(pending, Tr.t("Partie déjà lancée"));
            pending = null;
        }
        while (!waiting.isEmpty()) refuse((Connection) waiting.poll()[0], Tr.t("Partie déjà lancée"));
        int next = 1;
        for (int pid = 1; pid < guests.length; pid++) {
            Guest g = guests[pid];
            guests[pid] = null;
            if (g != null) guests[next++] = g;
        }
        return next;
    }

    /** Prochain événement, ou null. */
    public NetEvent poll() {
        return events.poll();
    }

    private boolean full() {
        return started || guestCount() >= capacity;
    }

    private synchronized void onReceived(Connection c, Object o) {
        int pid = pidOf(c);
        if (o instanceof Net.JoinRequest) {
            Net.JoinRequest r = (Net.JoinRequest) o;
            if (r.version != Net.PROTOCOL_VERSION) {
                refuse(c, Tr.t("Version du jeu différente"));
                return;
            }
            if (pid > 0) return; // déjà dans la partie
            if (started && rejoin(c, r)) return;
            if (full()) {
                refuse(c, started ? Tr.t("Partie déjà lancée") : Tr.t("Partie complète"));
                return;
            }
            String name = r.playerName == null || r.playerName.isBlank() ? Tr.t("Joueur") : r.playerName;
            if (pending == null) {
                pending = c;
                pendingId = r.playerId;
                events.add(new NetEvent(NetEvent.Type.JOIN_ASKED, name, null, null));
            } else {
                waiting.add(new Object[]{c, name, r.playerId});
            }
        } else if (pid > 0 && o instanceof Net.Leave) {
            String name = guests[pid].name;
            leave(pid);
            events.add(new NetEvent(NetEvent.Type.DISCONNECTED, name, ((Net.Leave) o).reason, null, pid));
        } else if (pid > 0 && !(o instanceof com.esotericsoftware.kryonet.FrameworkMessage)) {
            if (o instanceof Net.InputMsg) ((Net.InputMsg) o).pid = pid; // l'hôte sait qui joue quoi
            events.add(new NetEvent(NetEvent.Type.MESSAGE, guests[pid].name, null, o, pid));
        }
    }

    private synchronized void onDisconnected(Connection c) {
        int pid = pidOf(c);
        if (pid > 0) {
            String name = guests[pid].name;
            leave(pid);
            events.add(new NetEvent(NetEvent.Type.DISCONNECTED, name, Tr.t("Connexion perdue"), null, pid));
        } else if (c == pending) {
            pending = null;
            nextRequest();
        } else {
            waiting.removeIf(w -> w[0] == c);
        }
    }

    /** L'invité {@code pid} part : partie lancée, il est gardé pour un retour. */
    private void leave(int pid) {
        if (started) gone[pid] = guests[pid];
        guests[pid] = null;
    }

    /**
     * Partie lancée : un joueur parti revient (même identifiant de sauvegarde), accepté d'office sur son personnage ;
     * s'il était encore compté présent (coupure pas encore détectée), l'ancienne connexion est fermée.
     */
    private boolean rejoin(Connection c, Net.JoinRequest r) {
        if (r.playerId == null || r.playerId.isEmpty()) return false;
        for (int pid = 1; pid < guests.length; pid++) {
            Guest old = guests[pid] != null ? guests[pid] : gone[pid];
            if (old == null || !r.playerId.equals(old.playerId)) continue;
            String name = r.playerName == null || r.playerName.isBlank() ? old.name : r.playerName;
            guests[pid] = null; // l'ancienne connexion n'est plus celle du joueur (sa fermeture ne compte plus)
            if (old.connection != c && old.connection.isConnected()) old.connection.close();
            gone[pid] = null;
            guests[pid] = new Guest(c, name, r.playerId);
            Net.JoinResponse ok = new Net.JoinResponse();
            ok.accepted = true;
            ok.hostName = hostName;
            c.sendTCP(ok);
            events.add(new NetEvent(NetEvent.Type.REJOINED, name, null, null, pid));
            return true;
        }
        return false;
    }

    private void nextRequest() {
        Object[] w = waiting.poll();
        if (w == null) return;
        pending = (Connection) w[0];
        pendingId = (String) w[2];
        events.add(new NetEvent(NetEvent.Type.JOIN_ASKED, (String) w[1], null, null));
    }

    private void refuse(Connection c, String reason) {
        Net.JoinResponse r = new Net.JoinResponse();
        r.accepted = false;
        r.hostName = hostName;
        r.reason = reason;
        c.sendTCP(r);
    }

    /**
     * Accepte la demande en cours : le joueur prend la première place libre (numéro renvoyé, -1 sans demande ou
     * partie complète). Une fois la partie complète, les demandes en attente sont refusées ; sinon la suivante est
     * présentée.
     */
    public synchronized int accept(String name) {
        if (pending == null) return -1;
        if (full()) {
            reject(started ? Tr.t("Partie déjà lancée") : Tr.t("Partie complète"));
            return -1;
        }
        int pid = 1;
        while (guests[pid] != null) pid++;
        Net.JoinResponse r = new Net.JoinResponse();
        r.accepted = true;
        r.hostName = hostName;
        pending.sendTCP(r);
        guests[pid] = new Guest(pending, name, pendingId);
        pending = null;
        if (full()) {
            while (!waiting.isEmpty()) refuse((Connection) waiting.poll()[0], Tr.t("Partie complète"));
        } else {
            nextRequest();
        }
        return pid;
    }

    /** Refuse la demande en cours (la connexion est fermée par le client à la réception) ; passe à la suivante. */
    public synchronized void reject(String reason) {
        if (pending == null) return;
        refuse(pending, reason);
        pending = null;
        nextRequest();
    }

    /** Message fiable (TCP) à tous les invités. */
    public void send(Object o) {
        for (int pid = 1; pid < guests.length; pid++) send(pid, o);
    }

    /** Message fiable (TCP) à l'invité {@code pid}. */
    public void send(int pid, Object o) {
        Guest g;
        synchronized (this) {
            g = guests[pid];
        }
        if (g != null) g.connection.sendTCP(o);
    }

    /** Message rapide (UDP) à tous les invités. */
    public void sendFast(Object o) {
        Guest[] all;
        synchronized (this) {
            all = guests.clone();
        }
        for (Guest g : all) if (g != null) g.connection.sendUDP(o);
    }

    @Override
    public void close() {
        if (responder != null) responder.close();
        Net.Leave l = new Net.Leave();
        l.reason = Tr.t("L'hôte a quitté la partie");
        send(l);
        server.stop();
    }
}
