package hammerfest.screen;

import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import hammerfest.HammerfestGame;
import hammerfest.data.QuestDef;
import hammerfest.game.GameResult;
import hammerfest.render.ItemIcon;
import hammerfest.render.Sprites;
import hammerfest.ui.Tr;

import java.util.List;
import java.util.Map;

/**
 * Récapitulatif de fin de partie : score, niveau, quêtes terminées, puis les objets ajoutés au frigo (icône, nom,
 * quantité) dans une liste défilante.
 */
public class RecapScreen extends MenuScreen {

    private static final float ICON = 30, WIDTH = 520;

    private final Sprites sprites;

    public RecapScreen(HammerfestGame game, GameResult result, List<QuestDef> completed) {
        super(game);
        sprites = ItemIcon.loadSprites();
        Table panel = panel(result.victory ? Tr.t("Victoire !") : Tr.t("Fin de partie"));
        if (result.victory && result.timeMs < 0) {
            panel.add(label(Tr.t("Igor a libéré les fruits et quitté les cavernes par l'ascenseur."), "ok")).padBottom(8).row();
        }
        if (result.scoreText != null) {
            panel.add(label(result.scoreText, "heading")).padBottom(4).row();
        } else if (result.timeMs >= 0) {
            panel.add(label(result.victory ? Tr.t("Temps : ") + hammerfest.sim.Game.formatTime(result.timeMs)
                    : Tr.t("Parcours non terminé"), "heading")).padBottom(4).row();
        } else {
            panel.add(label(Tr.t("Score : ") + result.score, "heading")).padBottom(4).row();
        }
        panel.add(label(Tr.t("Niveau atteint : ") + result.level, "default")).padBottom(12).row();

        if (!completed.isEmpty()) {
            panel.add(label(Tr.t("Quêtes terminées !"), "heading")).padBottom(4).row();
            for (QuestDef q : completed) panel.add(label(game.data.lang.get(q.nameKey), "ok")).row();
            panel.add().padBottom(12).row();
        }

        int total = 0;
        for (int n : result.items.values()) total += n;
        panel.add(label(Tr.t("Objets ajoutés au frigo") + (total > 0 ? " (" + total + ")" : ""), "heading"))
                .padBottom(4).row();
        Table list = new Table();
        list.top();
        if (result.items.isEmpty()) list.add(label(Tr.t("Aucun"), "dim")).row();
        for (Map.Entry<Integer, Integer> e : result.items.entrySet()) {
            Table row = new Table();
            row.setBackground(tint(FridgeScreen.ROW));
            row.pad(2, 8, 2, 8);
            row.add(new ItemIcon(sprites, e.getKey(), false, ICON)).size(ICON).padRight(10);
            row.add(label(game.data.itemName(e.getKey()), "default")).left().expandX();
            row.add(label("x" + e.getValue(), "accent")).right();
            list.add(row).width(WIDTH).padTop(1).row();
        }
        ScrollPane sp = scroll(list);
        panel.add(sp).expand().fill().row();
        addBackButton(panel);
        stage.setScrollFocus(sp);
    }

    @Override
    public void dispose() {
        super.dispose();
        if (sprites != null) sprites.dispose();
    }
}
