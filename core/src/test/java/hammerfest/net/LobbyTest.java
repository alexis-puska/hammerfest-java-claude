package hammerfest.net;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/** Hôte et clients réels sur la machine (localhost), ports dédiés aux tests. */
class LobbyTest {

    static final int TCP = 54655, UDP = 54657, DISC = 54656;

    static NetEvent await(Supplier<NetEvent> poll, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            NetEvent e = poll.get();
            if (e != null) return e;
            Thread.sleep(10);
        }
        return null;
    }

    @Test
    void discoverAcceptRefuseAndExchange() throws Exception {
        try (HostSession host = new HostSession("Alexis")) {
            host.start(TCP, UDP, DISC);

            List<LanDiscovery.HostInfo> found = LanDiscovery.discover(DISC, 800);
            assertTrue(found.stream().anyMatch(h -> h.hostName.equals("Alexis") && h.tcpPort == TCP),
                    "partie annoncée sous le nom de l'hôte : " + found);

            ClientSession a = new ClientSession();
            a.connect(InetAddress.getLoopbackAddress(), TCP, UDP, "Bob", "id-bob");
            NetEvent ask = await(host::poll, 3000);
            assertNotNull(ask);
            assertEquals(NetEvent.Type.JOIN_ASKED, ask.type);
            assertEquals("Bob", ask.name);

            // une deuxième demande attend son tour, puis est refusée quand la partie est complète
            ClientSession b = new ClientSession();
            b.connect(InetAddress.getLoopbackAddress(), TCP, UDP, "Carole", "id-carole");
            Thread.sleep(200);

            host.accept(ask.name);
            NetEvent ok = await(a::poll, 3000);
            assertEquals(NetEvent.Type.ACCEPTED, ok.type);
            assertEquals("Alexis", ok.name, "le client connaît le nom de l'hôte");
            assertEquals("Bob", host.peerName());

            NetEvent full = await(b::poll, 3000);
            assertEquals(NetEvent.Type.REFUSED, full.type);
            assertEquals("Partie complète", full.text);

            // échange de messages de jeu
            Net.InputMsg in = new Net.InputMsg();
            in.pid = 1;
            in.tick = 7;
            in.bits = 5;
            a.send(in);
            NetEvent msg = await(host::poll, 3000);
            assertEquals(NetEvent.Type.MESSAGE, msg.type);
            assertEquals(7, ((Net.InputMsg) msg.message).tick);

            a.close();
            NetEvent left = await(host::poll, 3000);
            assertEquals(NetEvent.Type.DISCONNECTED, left.type);
            b.close();
        }
    }

    /** Coop à 4 : trois invités numérotés dans leur ordre d'arrivée, le quatrième refusé, renumérotation au lancement. */
    @Test
    void upToThreeGuestsNumberedInArrivalOrder() throws Exception {
        try (HostSession host = new HostSession("Alexis")) {
            host.setCapacity(HostSession.MAX_GUESTS);
            host.start(TCP + 20, UDP + 20, DISC + 20);
            String[] names = {"Bob", "Carole", "David", "Eve"};
            ClientSession[] c = new ClientSession[names.length];
            for (int i = 0; i < names.length; i++) {
                c[i] = new ClientSession();
                c[i].connect(InetAddress.getLoopbackAddress(), TCP + 20, UDP + 20, names[i], "id-" + i);
                Thread.sleep(150); // ordre d'arrivée fixé
            }
            for (int i = 0; i < 3; i++) {
                NetEvent ask = await(host::poll, 3000);
                assertEquals(NetEvent.Type.JOIN_ASKED, ask.type);
                assertEquals(names[i], ask.name, "demandes présentées dans l'ordre d'arrivée");
                assertEquals(i + 1, host.accept(ask.name), "Sandy, puis Igorette, puis Sandette");
                assertEquals(NetEvent.Type.ACCEPTED, await(c[i]::poll, 3000).type);
            }
            NetEvent full = await(c[3]::poll, 3000);
            assertEquals(NetEvent.Type.REFUSED, full.type);
            assertEquals("Partie complète", full.text);
            assertEquals(3, host.guestCount());

            // l'invité 2 (Igorette) envoie ses touches : l'hôte sait qui joue, quel que soit le pid annoncé
            Net.InputMsg in = new Net.InputMsg();
            in.pid = 1;
            in.bits = 4;
            c[1].send(in);
            NetEvent msg = await(host::poll, 3000);
            assertEquals(2, msg.pid);
            assertEquals(2, ((Net.InputMsg) msg.message).pid);

            // Carole part avant le lancement : David devient le joueur 3 (Igorette), sans trou
            c[1].close();
            NetEvent left = await(host::poll, 3000);
            assertEquals(NetEvent.Type.DISCONNECTED, left.type);
            assertEquals(2, left.pid);
            assertEquals(3, host.beginGame(), "hôte et deux invités");
            assertEquals("Bob", host.guestName(1));
            assertEquals("David", host.guestName(2));
            assertNull(host.guestName(3));

            // partie lancée : plus d'arrivée
            ClientSession late = new ClientSession();
            late.connect(InetAddress.getLoopbackAddress(), TCP + 20, UDP + 20, "Fred", "id-fred");
            NetEvent r = await(late::poll, 3000);
            assertEquals(NetEvent.Type.REFUSED, r.type);
            assertEquals("Partie déjà lancée", r.text);
            for (ClientSession s : c) s.close();
            late.close();
        }
    }

    @Test
    void guestCanRejoinTheStartedGameOnTheSameCharacter() throws Exception {
        try (HostSession host = new HostSession("Alexis")) {
            host.setCapacity(HostSession.MAX_GUESTS);
            host.start(TCP + 30, UDP + 30, DISC + 30);
            String[] names = {"Bob", "Carole"};
            ClientSession[] c = new ClientSession[names.length];
            for (int i = 0; i < names.length; i++) {
                c[i] = new ClientSession();
                c[i].connect(InetAddress.getLoopbackAddress(), TCP + 30, UDP + 30, names[i], "id-" + i);
                NetEvent ask = await(host::poll, 3000);
                assertEquals(i + 1, host.accept(ask.name));
                assertEquals(NetEvent.Type.ACCEPTED, await(c[i]::poll, 3000).type);
            }
            assertEquals(3, host.beginGame());

            // Carole (Igorette) perd la connexion, puis revient : acceptée d'office sur le joueur 2
            c[1].close();
            NetEvent left = await(host::poll, 3000);
            assertEquals(NetEvent.Type.DISCONNECTED, left.type);
            assertEquals(2, left.pid);
            ClientSession back = new ClientSession();
            back.connect(InetAddress.getLoopbackAddress(), TCP + 30, UDP + 30, "Carole", "id-1");
            NetEvent rejoined = await(host::poll, 3000);
            assertEquals(NetEvent.Type.REJOINED, rejoined.type);
            assertEquals(2, rejoined.pid, "même personnage");
            assertEquals("Carole", rejoined.name);
            assertEquals(NetEvent.Type.ACCEPTED, await(back::poll, 3000).type);
            assertEquals("Carole", host.guestName(2));

            // ses touches arrivent bien sur le joueur 2
            Net.InputMsg in = new Net.InputMsg();
            in.bits = 1;
            back.send(in);
            NetEvent msg = await(host::poll, 3000);
            assertEquals(2, msg.pid);

            // Bob revient sans que l'hôte ait vu la coupure (nouvelle connexion, même sauvegarde) : l'ancienne est remplacée
            ClientSession bob2 = new ClientSession();
            bob2.connect(InetAddress.getLoopbackAddress(), TCP + 30, UDP + 30, "Bob", "id-0");
            NetEvent bob = await(host::poll, 3000);
            assertEquals(NetEvent.Type.REJOINED, bob.type);
            assertEquals(1, bob.pid);
            assertEquals(NetEvent.Type.ACCEPTED, await(bob2::poll, 3000).type);
            Thread.sleep(300); // fermeture de l'ancienne connexion : pas de départ annoncé
            NetEvent none = host.poll();
            assertNull(none, "l'ancienne connexion de Bob ne compte plus : " + none);

            // un autre joueur reste refusé
            ClientSession other = new ClientSession();
            other.connect(InetAddress.getLoopbackAddress(), TCP + 30, UDP + 30, "Fred", "id-fred");
            NetEvent r = await(other::poll, 3000);
            assertEquals(NetEvent.Type.REFUSED, r.type);
            assertEquals("Partie déjà lancée", r.text);
            for (ClientSession s : new ClientSession[]{c[0], back, bob2, other}) s.close();
        }
    }

    @Test
    void hostCanRefuse() throws Exception {
        try (HostSession host = new HostSession("Alexis")) {
            host.start(TCP + 10, UDP + 10, DISC + 10);
            ClientSession a = new ClientSession();
            a.connect(InetAddress.getLoopbackAddress(), TCP + 10, UDP + 10, "Bob", "id-bob");
            assertEquals(NetEvent.Type.JOIN_ASKED, await(host::poll, 3000).type);
            host.reject("Refusé par l'hôte");
            NetEvent r = await(a::poll, 3000);
            assertEquals(NetEvent.Type.REFUSED, r.type);
            assertEquals("Alexis", r.name);
            assertEquals("Refusé par l'hôte", r.text);
            a.close();
        }
    }
}
