package hammerfest.screen;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import hammerfest.HammerfestGame;
import hammerfest.data.ItemDef;
import hammerfest.data.ItemFamily;
import hammerfest.data.QuestDef;
import hammerfest.game.Profile;
import hammerfest.quest.QuestBook;
import hammerfest.render.ItemIcon;
import hammerfest.render.Sprites;
import hammerfest.save.SaveData;
import hammerfest.ui.Tr;

/**
 * Statistiques, présentées comme la fiche du joueur du site d'origine : nom et statistiques, puis deux colonnes
 * défilantes, les quêtes (complétées puis en cours) et les objets du réfrigérateur (objets débloqués, « ? » pour les
 * autres, dans l'ordre des familles).
 */
public class StatsScreen extends MenuScreen {

    private static final float COL = 270, ICON = 26;
    private static final int PER_ROW = 9;

    private final Sprites sprites;

    public StatsScreen(HammerfestGame game) {
        super(game);
        sprites = ItemIcon.loadSprites();
        Table panel = panel(Tr.t("Statistiques"));
        SaveData s = game.save;

        Table top = new Table();
        row(top, Tr.t("Nom du joueur"), s.hasPlayerName() ? s.playerName : Tr.t("(aucun nom, voir Profil)"));
        row(top, Tr.t("Meilleur score"), String.valueOf(s.stats.bestScore));
        row(top, Tr.t("Niveau max atteint (puits)"), s.stats.maxLevel + " / " + Profile.WELL_LEVELS);
        row(top, Tr.t("Parties jouées"), String.valueOf(s.stats.gamesPlayed));
        row(top, Tr.t("Meilleur temps (Time Attack)"), s.stats.bestTime > 0 ? hammerfest.sim.Game.formatTime(s.stats.bestTime) : "-");
        row(top, Tr.t("Objets ramassés"), String.valueOf(s.stats.itemsCollected));
        panel.add(top).padBottom(10).row();

        // deux colonnes : quêtes | objets du réfrigérateur
        Table cols = new Table();
        cols.add(label(Tr.t("Quêtes"), "heading")).width(COL).right().padRight(16);
        cols.add(label(Tr.t("Objets du réfrigérateur"), "heading")).width(COL).left().row();
        Table line = new Table();
        line.setBackground(tint(FridgeScreen.BAND));
        cols.add(line).colspan(2).height(2).growX().padTop(2).padBottom(4).row();
        cols.add(scroll(quests())).width(COL).padRight(16).grow();
        cols.add(scroll(fridge())).width(COL).grow();
        panel.add(cols).expand().fill().row();
        addBackButton(panel);
    }

    private void row(Table t, String name, String value) {
        t.add(label(name, "default")).right().padRight(16).padBottom(4);
        t.add(label(value, "accent")).left().padBottom(4).row();
    }

    private Table quests() {
        Table t = new Table();
        t.top().right();
        int completed = game.save.completedQuests.size();
        t.add(label(Tr.t("Quêtes complétées") + " (" + completed + " / " + game.data.quests.size() + ")", "accent"))
                .right().padBottom(2).row();
        names(t, QuestBook.Status.COMPLETED);
        t.add(label(Tr.t("Quêtes en cours"), "accent")).right().padTop(10).padBottom(2).row();
        names(t, QuestBook.Status.IN_PROGRESS);
        return t;
    }

    private void names(Table t, QuestBook.Status status) {
        boolean any = false;
        for (QuestDef q : game.data.quests) {
            if (game.quests.status(q, game.save) != status) continue;
            any = true;
            Label l = wrapped(game.data.lang.get(q.nameKey), "default");
            l.setAlignment(Align.right);
            t.add(l).width(COL - 20).right().row();
        }
        if (!any) t.add(label(Tr.t("Aucune"), "dim")).right().row();
    }

    /** Objets débloqués (trouvés assez de fois) en icônes, les autres en « ? ». */
    private Table fridge() {
        Table t = new Table();
        t.top().left();
        int unlocked = 0, total = 0;
        Table grid = new Table();
        grid.left();
        for (ItemFamily f : game.data.families) {
            for (ItemDef i : f.items) {
                boolean ok = game.save.fridgeCount(i.id) >= i.unlockCount();
                if (ok) unlocked++;
                if (ok) grid.add(new ItemIcon(sprites, i.id, false, ICON)).size(ICON + 2);
                else {
                    Label q = label("?", "dim");
                    q.setAlignment(Align.center);
                    grid.add(q).size(ICON + 2);
                }
                if (++total % PER_ROW == 0) grid.row();
            }
        }
        t.add(label(unlocked + Tr.t(" objets sur ") + total, "accent")).left().padBottom(4).row();
        t.add(grid).left();
        return t;
    }

    @Override
    public void dispose() {
        super.dispose();
        if (sprites != null) sprites.dispose();
    }
}
