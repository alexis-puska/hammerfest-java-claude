package hammerfest.net;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.*;

/** Ping affiché dans le second bandeau en ligne : mesuré des deux côtés (hôte et client réels sur localhost). */
class PingTest {

    static final int TCP = 54705, UDP = 54707, DISC = 54706;

    @Test
    void measuredOnBothSides() throws Exception {
        try (HostSession host = new HostSession("Alexis")) {
            host.start(TCP, UDP, DISC);
            assertEquals(-1, host.ping(), "pas de joueur : pas de ping");

            ClientSession client = new ClientSession();
            client.connect(InetAddress.getLoopbackAddress(), TCP, UDP, "Bob", "id-bob");
            NetEvent ask = LobbyTest.await(host::poll, 3000);
            assertEquals(NetEvent.Type.JOIN_ASKED, ask.type);
            host.accept(ask.name);
            assertEquals(NetEvent.Type.ACCEPTED, LobbyTest.await(client::poll, 3000).type);

            // appelé à chaque image par l'écran de jeu ; mesures toutes les secondes
            int hostPing = -1, clientPing = -1;
            long end = System.currentTimeMillis() + 3000;
            while ((hostPing < 0 || clientPing < 0) && System.currentTimeMillis() < end) {
                hostPing = host.ping();
                clientPing = client.ping();
                Thread.sleep(16);
            }
            assertTrue(hostPing >= 0 && hostPing < 500, "ping de l'hôte : " + hostPing);
            assertTrue(clientPing >= 0 && clientPing < 500, "ping du client : " + clientPing);

            // mesures suivantes (une par seconde) toujours valides
            Thread.sleep(1100);
            for (int i = 0; i < 20; i++) {
                host.ping();
                client.ping();
                Thread.sleep(16);
            }
            assertTrue(host.ping() >= 0 && host.ping() < 500);
            assertTrue(client.ping() >= 0 && client.ping() < 500);
            client.close();
        }
    }
}
