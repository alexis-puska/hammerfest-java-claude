package hammerfest.screen;

import hammerfest.ui.Tr;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import hammerfest.HammerfestGame;
import hammerfest.net.HostSession;
import hammerfest.net.Net;
import hammerfest.net.NetEvent;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/**
 * Lobby de l'hôte : la partie est annoncée comme « Partie de &lt;nom&gt; » sur le réseau local, le port est ouvert
 * sur la box (UPnP) et chaque demande de connexion est présentée avec Accepter / Refuser. Jusqu'à 3 invités (Sandy,
 * Igorette, Sandette dans l'ordre d'arrivée) ; à plus d'un invité, seul le Multi coopératif peut être lancé.
 */
public class HostLobbyScreen extends MenuScreen {

    private final HostSession host;
    private final Label status = label("", "dim");
    private final Label upnp = label("", "dim");
    private final Table request = new Table();
    /** Personnages des joueurs, dans l'ordre d'arrivée (0 : l'hôte). */
    static final String[] CHARACTERS = {"Igor", "Sandy", "Igorette", "Sandette"};
    /** Places des invités (joueurs 2 à 4). */
    private final Label[] slots = new Label[HostSession.MAX_GUESTS + 1];
    private String askedName;
    private boolean leaving;
    /** Session confiée à l'écran de partie (ne pas la fermer en quittant le lobby). */
    private boolean handedOff;
    private final Table launch = new Table();

    public HostLobbyScreen(HammerfestGame game) {
        super(game);
        host = new HostSession(game.save.playerName);
        host.setCapacity(HostSession.MAX_GUESTS);
        Table panel = panel(Tr.t("Partie de ") + game.save.playerName);

        panel.add(label(Tr.t("Adresses de cette machine (réseau local) :"), "heading")).padBottom(4).row();
        panel.add(label(String.join("   ", localAddresses()), "default")).padBottom(10).row();
        upnp.setWrap(true);
        panel.add(upnp).width(560).padBottom(10).row();
        panel.add(label(Tr.t("Joueur 1 : ") + game.save.playerName + Tr.t(" (vous)") + " - Igor", "default")).padBottom(4).row();
        for (int pid = 1; pid < slots.length; pid++) {
            slots[pid] = label("", "default");
            panel.add(slots[pid]).padBottom(pid == slots.length - 1 ? 12 : 4).row();
        }
        refreshSlots();

        request.setVisible(false);
        panel.add(request).width(560).padBottom(12).row();
        launch.setVisible(false);
        panel.add(launch).padBottom(12).row();

        status.setWrap(true);
        panel.add(status).width(560).row();
        panel.add().expandY().row();
        addBackButton(panel);

        try {
            host.start(Net.TCP_PORT, Net.UDP_PORT, Net.DISCOVERY_PORT);
            status.setText(Tr.t("Partie annoncée sur le réseau local. Les autres joueurs la voient dans « Rejoindre une partie »."));
            game.ports.open(Net.TCP_PORT, Net.UDP_PORT, s -> Gdx.app.postRunnable(() -> upnp.setText(s)));
        } catch (Exception e) {
            status.setText(Tr.t("Impossible d'ouvrir la partie (port ") + Net.TCP_PORT + Tr.t(" déjà utilisé ?) : ") + e.getMessage());
            status.setStyle(skin.get("error", Label.LabelStyle.class));
        }
    }

    /** Adresses IPv4 des interfaces actives (à donner à un joueur qui se connecte par adresse). */
    static List<String> localAddresses() {
        List<String> out = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> it = NetworkInterface.getNetworkInterfaces();
            while (it != null && it.hasMoreElements()) {
                NetworkInterface ni = it.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (Enumeration<InetAddress> a = ni.getInetAddresses(); a.hasMoreElements(); ) {
                    InetAddress ad = a.nextElement();
                    if (ad instanceof Inet4Address) out.add(ad.getHostAddress());
                }
            }
        } catch (Exception ignored) {
            // pas d'adresse lisible
        }
        if (out.isEmpty()) out.add("inconnue");
        return out;
    }

    /** Encadré « &lt;nom&gt; veut rejoindre la partie » avec Accepter / Refuser. */
    private void showRequest(String name) {
        askedName = name;
        request.clearChildren();
        request.setBackground(skin.getDrawable("panel"));
        request.pad(10);
        request.add(label(name + Tr.t(" veut rejoindre la partie"), "heading")).colspan(2).padBottom(8).row();
        TextButton yes = button(Tr.t("Accepter"), () -> {
            request.setVisible(false);
            if (host.accept(askedName) < 0) return;
            refreshSlots();
            status.setText(askedName + Tr.t(" a rejoint la partie. Choisissez le mode de jeu."));
            showLaunch();
        });
        TextButton no = button(Tr.t("Refuser"), () -> {
            host.reject(Tr.t("Refusé par l'hôte"));
            status.setText(Tr.t("Demande de ") + askedName + Tr.t(" refusée."));
            request.setVisible(false);
        });
        request.add(yes).width(200).padRight(12);
        request.add(no).width(200);
        request.setVisible(true);
    }

    @Override
    public void render(float delta) {
        for (NetEvent e = host.poll(); e != null; e = host.poll()) {
            switch (e.type) {
                case JOIN_ASKED:
                    showRequest(e.name);
                    break;
                case DISCONNECTED:
                    refreshSlots();
                    if (host.guestCount() == 0) launch.setVisible(false);
                    else showLaunch(); // modes à deux de nouveau possibles avec un seul invité
                    status.setText((e.name != null ? e.name : Tr.t("Le joueur")) + Tr.t(" est parti (") + e.text + ").");
                    break;
                default:
                    break;
            }
        }
        super.render(delta);
    }

    /** Places des invités : nom et personnage, ou en attente. */
    private void refreshSlots() {
        for (int pid = 1; pid < slots.length; pid++) {
            String name = host.guestName(pid);
            slots[pid].setText(Tr.t("Joueur ") + (pid + 1) + " - " + CHARACTERS[pid] + " : "
                    + (name != null ? name : Tr.t("en attente d'un joueur…")));
            slots[pid].setStyle(skin.get(name != null ? "ok" : "dim", Label.LabelStyle.class));
        }
    }

    /** Modes proposés en ligne (à 3 et 4 joueurs : Multi coopératif seulement). */
    private static final String[] ONLINE_MODES = {"multicoop", "soccer", "timeattackmulti"};

    /** Mode choisi pour la partie en ligne, options et terrain comme dans l'écran Jouer (déblocages de l'hôte). */
    private hammerfest.data.GameModes.Mode onlineMode;
    private ModeOptionsTable onlineOptions;

    private void showLaunch() {
        launch.clearChildren();
        onlineOptions = new ModeOptionsTable(game, skin, game.save.lastOptions);
        launch.add(label(Tr.t("Mode de jeu"), "heading")).left().padBottom(6).row();
        com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup<TextButton> group = new com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup<>();
        group.setMinCheckCount(1);
        onlineMode = null;
        for (String id : ONLINE_MODES) {
            hammerfest.data.GameModes.Mode m = hammerfest.data.GameModes.mode(id);
            boolean unlocked = PlayScreen.isUnlocked(game, m);
            boolean fits = "multicoop".equals(id) || host.guestCount() <= 1; // SoccerFest, Time Attack : à deux
            String name = Tr.t(m.label.replace(" (2 joueurs, même PC)", "").replace(" (même PC)", ""));
            String why = !unlocked ? "  - " + ModeOptionsTable.lockText(game, m.unlockMode)
                    : !fits ? "  - " + Tr.t("2 joueurs seulement") : "";
            TextButton b = new TextButton(name + why, skin, "small");
            b.getLabel().setAlignment(com.badlogic.gdx.utils.Align.left);
            b.getLabelCell().padLeft(10);
            unlocked &= fits;
            b.setDisabled(!unlocked);
            group.add(b);
            if (unlocked && (onlineMode == null || m.id.equals(game.save.lastMode))) {
                onlineMode = m;
                b.setChecked(true);
            }
            b.addListener(new com.badlogic.gdx.scenes.scene2d.utils.ChangeListener() {
                @Override
                public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                    if (b.isChecked() && onlineMode != m) {
                        onlineMode = m;
                        onlineOptions.setMode(m);
                    }
                }
            });
            launch.add(b).width(560).height(28).padBottom(4).row();
        }
        if (onlineMode == null) {
            launch.add(label(Tr.t("Aucun mode à deux débloqué."), "error")).left().row();
            launch.setVisible(true);
            return;
        }
        launch.add(label(Tr.t("Options"), "heading")).left().padTop(8).padBottom(6).row();
        onlineOptions.setMode(onlineMode);
        launch.add(onlineOptions).left().row();
        launch.add(button(Tr.t("Lancer la partie"), this::start)).width(240).padTop(10).row();
        launch.setVisible(true);
    }

    private void start() {
        if (!host.hasPeer() || onlineMode == null) return;
        if (host.guestCount() > 1 && !"multicoop".equals(onlineMode.id)) return; // à plus de deux : coop seulement
        // options mémorisées : seules celles de ce mode sont remplacées (l'écran Jouer garde les siennes)
        game.save.lastOptions.removeIf(o -> onlineMode.options.stream().anyMatch(opt -> opt.id.equals(o)));
        game.save.lastOptions.addAll(onlineOptions.checked());
        game.persist();
        handedOff = true;
        game.show(new GameScreen(game, onlineMode, onlineOptions.chosen(), System.nanoTime(), host));
    }

    @Override
    protected void back() {
        close();
        game.show(new MultiScreen(game));
    }

    private void close() {
        if (leaving) return;
        leaving = true;
        host.close();
        game.ports.close();
    }

    @Override
    public void dispose() {
        if (!handedOff) close();
        super.dispose();
    }
}
