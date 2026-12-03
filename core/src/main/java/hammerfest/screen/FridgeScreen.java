package hammerfest.screen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import hammerfest.HammerfestGame;
import hammerfest.data.ItemDef;
import hammerfest.data.ItemFamily;
import hammerfest.render.ItemIcon;
import hammerfest.render.Sprites;
import hammerfest.ui.Tr;

/**
 * Frigo, présenté comme la page « réfrigérateur » du site d'origine : texte d'explication, nombre d'objets découverts
 * et de familles complétées, puis chaque famille (bandeau avec trouvés / total ou « famille complète ! ») et ses
 * objets découverts (icône, quantité, nom).
 */
public class FridgeScreen extends MenuScreen {

    static final Color BAND = new Color(0.2f, 0.32f, 0.58f, 0.9f);
    static final Color ROW = new Color(0.12f, 0.18f, 0.34f, 0.55f);
    private static final float WIDTH = 540;
    private static final float ICON = 32;

    /** Clips des objets (bibliothèque anims) ; null si les sprites ne sont pas exportés. */
    private final Sprites sprites;

    public FridgeScreen(HammerfestGame game) {
        super(game);
        sprites = ItemIcon.loadSprites();
        Table panel = panel(Tr.t("Réfrigérateur"));

        Table content = new Table();
        content.top();
        String about = Tr.t("Le réfrigérateur d'Igor est l'endroit où il conserve les objets ramassés en jeu. Dans la plupart des cas, vous devez avoir trouvé au moins 10 fois un objet pour le débloquer complètement !");
        content.add(wrapped(about, "default")).width(WIDTH).padBottom(12).row();

        int discovered = 0, completeFamilies = 0, total = 0;
        for (ItemFamily f : game.data.families) {
            int found = found(f);
            discovered += found;
            total += f.items.size();
            if (found == f.items.size()) completeFamilies++;
        }
        Table counts = new Table();
        counts.add(label(Tr.t("Nombre d'objets découverts"), "accent")).right().padRight(20);
        counts.add(label(discovered + " / " + total, "default")).left().row();
        counts.add(label(Tr.t("Nombre de familles complétées"), "accent")).right().padRight(20).padTop(6);
        counts.add(label(completeFamilies + Tr.t(" famille(s) sur ") + game.data.families.size(), "default"))
                .left().padTop(6).row();
        content.add(counts).padBottom(14).row();

        for (ItemFamily f : game.data.families) content.add(family(f)).width(WIDTH).padBottom(12).row();

        ScrollPane sp = scroll(content);
        panel.add(sp).expand().fill().row();
        addBackButton(panel);
        stage.setScrollFocus(sp);
    }

    private int found(ItemFamily f) {
        int n = 0;
        for (ItemDef i : f.items) if (game.save.fridgeCount(i.id) > 0) n++;
        return n;
    }

    /** Bandeau de la famille puis une ligne par objet découvert. */
    private Table family(ItemFamily f) {
        Table t = new Table();
        int found = found(f);
        Table band = new Table();
        band.setBackground(tint(BAND));
        band.pad(4, 8, 4, 8);
        band.add(label(Tr.t("Famille ") + game.data.lang.get(f.nameKey).toUpperCase(), "accent")).left().expandX();
        band.add(found == f.items.size() ? label(Tr.t("(famille complète !)"), "ok")
                : label("(" + found + " / " + f.items.size() + ")", "dim")).right();
        t.add(band).growX().row();
        boolean any = false;
        for (ItemDef i : f.items) {
            int qty = game.save.fridgeCount(i.id);
            if (qty == 0) continue;
            any = true;
            Table row = new Table();
            row.setBackground(tint(ROW));
            row.pad(2, 8, 2, 8);
            row.add(new ItemIcon(sprites, i.id, false, ICON)).size(ICON).padRight(8);
            // quantité : en couleur une fois l'objet débloqué (trouvé assez de fois)
            row.add(label("x" + qty, qty >= i.unlockCount() ? "accent" : "dim")).width(56).left();
            row.add(label(game.data.itemName(i.id), "default")).left().expandX();
            t.add(row).growX().padTop(1).row();
        }
        if (!any) {
            Table row = new Table();
            row.setBackground(tint(ROW));
            row.add(label(Tr.t("Aucun objet découvert"), "dim")).pad(4, 8, 4, 8).left().expandX();
            t.add(row).growX().padTop(1).row();
        }
        t.align(Align.top);
        return t;
    }

    @Override
    public void dispose() {
        super.dispose();
        if (sprites != null) sprites.dispose();
    }
}
