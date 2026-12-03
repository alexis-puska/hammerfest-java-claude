package hammerfest.screen;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import hammerfest.HammerfestGame;
import hammerfest.data.Lang;
import hammerfest.data.QuestDef;
import hammerfest.quest.QuestBook;
import hammerfest.render.ItemIcon;
import hammerfest.render.Sprites;
import hammerfest.ui.Tr;

import java.util.ArrayList;
import java.util.List;

/**
 * Quêtes, présentées comme la page « quêtes » du site d'origine : tableau des quêtes en cours puis des quêtes
 * complétées ; à gauche le nom, à droite les objets demandés (icône et quantité) et, une fois la quête complétée,
 * son effet.
 */
public class QuestsScreen extends MenuScreen {

    private static final float NAME = 180, STATUS = 360, ICON = 30;
    private static final int PER_ROW = 5;

    private final Sprites sprites;

    public QuestsScreen(HammerfestGame game) {
        super(game);
        sprites = ItemIcon.loadSprites();
        Table panel = panel(Tr.t("Quêtes"));

        List<QuestDef> inProgress = new ArrayList<>(), completed = new ArrayList<>();
        int locked = 0;
        for (QuestDef q : game.data.quests) {
            QuestBook.Status st = game.quests.status(q, game.save);
            if (st == QuestBook.Status.COMPLETED) completed.add(q);
            else if (st == QuestBook.Status.IN_PROGRESS) inProgress.add(q);
            else locked++;
        }

        Table content = new Table();
        content.top();
        content.add(section(Tr.t("QUÊTES EN COURS"), inProgress, false,
                Tr.t("Vous n'avez pas encore initié de quêtes !"))).padBottom(20).row();
        content.add(section(Tr.t("QUÊTES COMPLÉTÉES"), completed, true,
                Tr.t("Vous n'avez pas encore complété de quêtes !"))).padBottom(12).row();
        if (locked > 0) {
            content.add(label(locked + Tr.t(" quête(s) pas encore commencée(s) : trouvez un des objets demandés."),
                    "dim")).padBottom(8).row();
        }

        ScrollPane sp = scroll(content);
        panel.add(sp).expand().fill().row();
        addBackButton(panel);
        stage.setScrollFocus(sp);
    }

    private Table section(String title, List<QuestDef> quests, boolean done, String empty) {
        Table t = new Table();
        Table head = new Table();
        head.add(label(title, "accent")).width(NAME).right().padRight(16);
        head.add(label(Tr.t("STATUT"), "accent")).width(STATUS - 16).left();
        t.add(head).padBottom(2).row();
        if (quests.isEmpty()) {
            Table row = new Table();
            row.setBackground(tint(FridgeScreen.BAND));
            row.add(label(empty, "default")).pad(6);
            t.add(row).width(NAME + STATUS).row();
        }
        for (QuestDef q : quests) {
            Table row = new Table();
            Table name = new Table();
            name.setBackground(tint(FridgeScreen.BAND));
            Label n = wrapped(game.data.lang.get(q.nameKey), "heading");
            n.setAlignment(Align.right);
            name.add(n).width(NAME - 16).pad(4, 8, 4, 8);
            row.add(name).width(NAME).growY();
            Table status = new Table();
            status.setBackground(tint(FridgeScreen.ROW));
            status.pad(4, 8, 6, 8);
            status.add(items(q, done)).left().row();
            if (done) {
                Lang lang = game.data.lang;
                status.add(wrapped(Tr.t("Effet : ") + lang.plain(q.descKey), "default")).width(STATUS - 16).left()
                        .padTop(4).row();
                for (String o : q.options) {
                    status.add(wrapped(Tr.t("Option débloquée : ") + o, "ok")).width(STATUS - 16).left().row();
                }
                for (String m : q.modes) {
                    status.add(wrapped(Tr.t("Mode débloqué : ") + m, "ok")).width(STATUS - 16).left().row();
                }
            }
            row.add(status).width(STATUS).growY();
            t.add(row).padTop(1).row();
        }
        return t;
    }

    /** Objets demandés, 5 par ligne : icône, quantité demandée (possédés / demandés pour une quête en cours). */
    private Table items(QuestDef q, boolean done) {
        Table grid = new Table();
        int i = 0;
        for (QuestDef.Require r : q.require) {
            int have = Math.min(game.save.fridgeCount(r.item), r.qty);
            Table cell = new Table();
            cell.add(new ItemIcon(sprites, r.item, !done && have == 0, ICON)).size(ICON).row();
            String qty = done ? String.valueOf(r.qty) : have + "/" + r.qty;
            cell.add(label(qty, done || have >= r.qty ? "dim" : "default"));
            grid.add(cell).width(STATUS / PER_ROW - 4).top();
            if (++i % PER_ROW == 0) grid.row();
        }
        return grid;
    }

    @Override
    public void dispose() {
        super.dispose();
        if (sprites != null) sprites.dispose();
    }
}
