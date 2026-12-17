package hammerfest.screen;

import hammerfest.ui.Tr;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import hammerfest.HammerfestGame;
import hammerfest.sim.InputFrame;
import hammerfest.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Base des écrans de menu : Stage Scene2D, fond d'origine, Échap = retour, et navigation au clavier comme à la
 * manette dans tous les menus (voir « navigation au clavier et à la manette »).
 */
public abstract class MenuScreen extends ScreenAdapter {

    protected final HammerfestGame game;
    protected final Skin skin;
    protected final Stage stage;
    /** Table racine plein écran, posée sur le fond. */
    protected final Table root = new Table();

    protected MenuScreen(HammerfestGame game) {
        this.game = game;
        this.skin = game.ui.skin;
        this.stage = new Stage(new FitViewport(Ui.WIDTH, Ui.HEIGHT));

        // fond 420 × 500 un peu moins haut que l'écran : agrandi sans déformation pour le couvrir, posé en bas
        // (sol et falaise visibles), quelques pixels des bords gauche et droit coupés
        Image bg = new Image(new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(game.menuBackground),
                com.badlogic.gdx.utils.Scaling.fill, com.badlogic.gdx.utils.Align.bottom);
        bg.setFillParent(true);
        stage.addActor(bg);
        root.setFillParent(true);
        stage.addActor(root);

        stage.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                return menuKey(keycode);
            }

            // Musique coupée / rétablie : caractère tapé (m), comme en jeu (suit la disposition du clavier),
            // sauf pendant la saisie d'un texte (nom du joueur, adresse de l'hôte)
            @Override
            public boolean keyTyped(InputEvent event, char character) {
                if (character != 'm' && character != 'M') return false;
                if (stage.getKeyboardFocus() instanceof TextField) return false;
                toggleMusic();
                return true;
            }

            // souris sur un élément pendant la navigation au clavier : il devient l'élément choisi (une seule
            // surbrillance)
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer != -1 || focus == null) return;
                Actor a = focusableAncestor(event.getTarget());
                if (a != null && a != focus) setFocus(a);
            }
        });
    }

    /** Touche M : coupe ou rétablit la musique (réglage partagé avec le jeu, sauvegardé). */
    protected void toggleMusic() {
        game.save.audio.musicMuted = !game.save.audio.musicMuted;
        game.menuAudio.applySettings();
        game.persist();
    }

    /** Action d'Échap : retour au menu principal par défaut. */
    protected void back() {
        game.show(new MainMenuScreen(game));
    }

    /** Fond uni de couleur {@code c} (bandeaux et cellules des tableaux). */
    protected com.badlogic.gdx.scenes.scene2d.utils.Drawable tint(com.badlogic.gdx.graphics.Color c) {
        return skin.newDrawable("white", c);
    }

    /** Texte qui revient à la ligne dans la largeur de sa cellule. */
    protected Label wrapped(String text, String style) {
        Label l = label(text, style);
        l.setWrap(true);
        return l;
    }

    /** Zone défilante verticale (molette sur la zone survolée ; flèches et Page préc. / suiv. au clavier). */
    protected ScrollPane scroll(Actor content) {
        ScrollPane sp = new ScrollPane(content, skin);
        sp.setFadeScrollBars(false);
        sp.setScrollingDisabled(true, false);
        sp.addListener(new InputListener() {
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor from) {
                stage.setScrollFocus(sp);
            }
        });
        return sp;
    }

    protected Label label(String text, String style) {
        return new Label(text, skin, style);
    }

    protected TextButton button(String text, Runnable action) {
        return button(text, "default", action);
    }

    protected TextButton button(String text, String style, Runnable action) {
        TextButton b = new TextButton(text, skin, style);
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return b;
    }

    /** Panneau semi-opaque standard avec titre, contenu à remplir et bouton Retour en bas. */
    protected Table panel(String title) {
        root.clearChildren();
        Table panel = new Table();
        panel.setBackground(skin.getDrawable("panel"));
        panel.pad(16);
        panel.defaults().left();
        root.add(panel).expand().fill().pad(18);
        panel.add(label(title, "title")).center().padBottom(14).row();
        return panel;
    }

    protected void addBackButton(Table panel) {
        panel.add(button(Tr.t("Retour"), this::back)).center().width(200).padTop(12);
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(stage);
        game.menuAudio.playMusic(HammerfestGame.MENU_MUSIC); // sans effet si elle joue déjà (changement de menu)
    }

    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        updateGamepad(delta);
        restoreFocus();
        stage.act(delta);
        stage.draw();
    }

    // ------------------------------------------------------------------ navigation au clavier et à la manette
    //
    // Clavier : flèches = élément voisin (bouton, case à cocher, curseur, champ de texte), gauche / droite = règle le
    // curseur choisi, Espace / Entrée = valide l'élément choisi, Page préc. / suiv. = fait défiler la liste.
    // Manette : croix ou stick, A = valider, Start, B / Back = retour. Sans élément dans la direction demandée,
    // haut / bas font défiler la liste de l'écran (Frigo, Quêtes, Statistiques, récapitulatif) et gauche / droite
    // passent à la liste voisine (Statistiques). Pendant la saisie d'un texte, gauche / droite, Espace et Entrée
    // restent au champ ; haut / bas en sortent.

    /** Manettes : croix/stick = choisir un élément, A/Start = valider, B/Back = retour. */
    protected final hammerfest.input.Gamepads gamepads = new hammerfest.input.Gamepads();
    /** Élément choisi au clavier ou à la manette (null : aucun, la première flèche choisit le premier). */
    private Actor focus;
    /** Couleurs et style d'origine de l'élément choisi, remis en le quittant. */
    private final List<Actor> tinted = new ArrayList<>();
    private final List<Color> tintedColors = new ArrayList<>();
    private TextButton.TextButtonStyle focusStyle;
    /** Centre (coordonnées de la scène) du dernier élément choisi : retrouvé après une reconstruction de l'écran. */
    private Vector2 lastCenter;
    private int lastDir;
    private float repeat;
    /**
     * Direction tenue à l'ouverture de l'écran, ignorée jusqu'à ce qu'elle soit relâchée : sinon un écran
     * reconstruit (écran titre après un changement de langue) la prend pour un nouvel appui et enchaîne les langues.
     */
    private int heldAtOpen = -1;

    private static final Color HIGHLIGHT = new Color(1f, 0.85f, 0.35f, 1f);
    /** Défilement d'une liste par flèche, en pixels du menu. */
    private static final float SCROLL_STEP = 48;

    /** Élément choisi au clavier ou à la manette (écran Commandes : choix du personnage réglé). */
    protected void onFocus(Actor a) {
    }

    /** Direction (flèche, croix ou stick) : true si l'écran la traite lui-même (écran titre : choix de la langue). */
    protected boolean onDirection(int dir) {
        return false;
    }

    /** Validation (Entrée, Espace, A) sans élément choisi (écran titre : continuer). */
    protected void onConfirm() {
    }

    /** Entrée : true si l'écran la traite lui-même (écran Jouer : lancer la partie). */
    protected boolean onEnter(Actor focused) {
        return false;
    }

    /** Start : valide l'élément choisi (écran Jouer et titre : lancer / continuer). */
    protected void onGamepadStart() {
        confirm();
    }

    /**
     * Partie de l'écran où l'on navigue : tout l'écran par défaut, la liste ouverte d'un menu déroulant (écran
     * Commandes).
     */
    protected Group navigationRoot() {
        return stage.getRoot();
    }

    /** Élément choisi encore affiché, sinon null. */
    protected Actor focused() {
        return focus != null && focus.getStage() != null ? focus : null;
    }

    /** Choisit {@code a} (menu principal : Jouer à l'ouverture ; liste ouverte d'un menu déroulant). */
    protected void focusOn(Actor a) {
        if (a != null) setFocus(a);
    }

    private boolean menuKey(int keycode) {
        boolean typing = stage.getKeyboardFocus() instanceof TextField;
        switch (keycode) {
            case Input.Keys.ESCAPE:
            case Input.Keys.BACK:
                back();
                return true;
            case Input.Keys.UP:
                direction(InputFrame.UP);
                return true;
            case Input.Keys.DOWN:
                direction(InputFrame.DOWN);
                return true;
            case Input.Keys.LEFT:
                if (typing) return false; // curseur du texte
                direction(InputFrame.LEFT);
                return true;
            case Input.Keys.RIGHT:
                if (typing) return false;
                direction(InputFrame.RIGHT);
                return true;
            case Input.Keys.PAGE_UP:
                scrollPage(-1);
                return true;
            case Input.Keys.PAGE_DOWN:
                scrollPage(1);
                return true;
            case Input.Keys.ENTER:
            case Input.Keys.NUMPAD_ENTER:
                if (typing) return false; // validation du champ (Profil, adresse de l'hôte)
                if (onEnter(focused())) return true;
                confirm();
                return true;
            case Input.Keys.SPACE:
                if (typing) return false;
                confirm();
                return true;
            default:
                return false;
        }
    }

    private void updateGamepad(float delta) {
        if (gamepads.count() == 0) return;
        if (gamepads.consumeBack()) {
            gamepads.clear();
            back();
            return;
        }
        if (gamepads.consumeStart()) {
            onGamepadStart();
            return;
        }
        if (gamepads.consumeConfirm()) {
            confirm();
            return;
        }
        int dir = gamepads.menuBits();
        if (heldAtOpen < 0) heldAtOpen = dir;
        if (heldAtOpen != 0) {
            if ((dir & heldAtOpen) == 0) heldAtOpen = 0; // relâchée : la navigation reprend
            dir &= ~heldAtOpen;
        }
        repeat -= delta;
        if (dir != 0 && (dir != lastDir || repeat <= 0)) {
            direction(dir);
            repeat = dir != lastDir ? 0.35f : 0.12f; // première répétition plus lente
        }
        lastDir = dir;
    }

    /** Valide l'élément choisi : bouton ou case cochée, champ de texte prêt à la saisie ; sinon {@link #onConfirm}. */
    private void confirm() {
        Actor f = focused();
        if (f instanceof Button) {
            if (!((Button) f).isDisabled()) ((Button) f).toggle();
        } else if (f instanceof TextField) {
            stage.setKeyboardFocus(f);
        } else if (f == null) {
            onConfirm();
        }
    }

    private void direction(int dir) {
        if (onDirection(dir)) return;
        // champ de texte cliqué à la souris : la navigation repart de lui
        Actor kb = stage.getKeyboardFocus();
        if (kb instanceof TextField && kb != focus && isFocusable(kb) && kb.isDescendantOf(navigationRoot())) setFocus(kb);
        Actor f = focused();
        boolean horizontal = (dir & (InputFrame.LEFT | InputFrame.RIGHT)) != 0;
        if (f instanceof Slider && horizontal) {
            Slider s = (Slider) f;
            s.setValue(s.getValue() + ((dir & InputFrame.RIGHT) != 0 ? 1 : -1) * s.getStepSize());
            return;
        }
        if (moveFocus(dir)) return;
        if (!scrollPanes().isEmpty()) scrollList(dir);
        else if (!horizontal) wrapFocus(dir);
    }

    /** Haut sur le premier élément d'une colonne : le dernier de la colonne, et inversement (menu principal). */
    private void wrapFocus(int dir) {
        Actor current = focused();
        if (current == null) return;
        List<Actor> items = new ArrayList<>();
        collect(navigationRoot(), items);
        Vector2 from = center(current);
        Actor next = null;
        float best = 0;
        for (Actor a : items) {
            Vector2 c = center(a);
            if (a == current || Math.abs(c.x - from.x) > 40) continue; // même colonne
            float d = (dir & InputFrame.UP) != 0 ? from.y - c.y : c.y - from.y; // à l'opposé, le plus loin
            if (d > best) {
                best = d;
                next = a;
            }
        }
        if (next != null) setFocus(next);
    }

    private static boolean isFocusable(Actor a) {
        if (a instanceof Button) return !((Button) a).isDisabled();
        if (a instanceof Slider) return !((Slider) a).isDisabled();
        if (a instanceof TextField) return !((TextField) a).isDisabled();
        return false;
    }

    private Actor focusableAncestor(Actor a) {
        Group nav = navigationRoot();
        for (Actor p = a; p != null; p = p.getParent()) {
            if (isFocusable(p)) return p.isDescendantOf(nav) ? p : null;
        }
        return null;
    }

    private static void collect(Actor a, List<Actor> out) {
        if (!a.isVisible()) return;
        if (isFocusable(a)) {
            out.add(a);
            return;
        }
        if (a instanceof Button || a instanceof Slider || a instanceof TextField) return; // désactivé
        if (a instanceof Group) {
            for (Actor c : ((Group) a).getChildren()) collect(c, out);
        }
    }

    private static Vector2 center(Actor a) {
        return a.localToStageCoordinates(new Vector2(a.getWidth() / 2, a.getHeight() / 2));
    }

    /**
     * Choisit l'élément le plus proche dans la direction demandée (le premier en haut à gauche s'il n'y en a pas
     * encore) ; false s'il n'y en a aucun dans cette direction.
     */
    private boolean moveFocus(int dir) {
        List<Actor> items = new ArrayList<>();
        collect(navigationRoot(), items);
        if (items.isEmpty()) return false;
        Actor current = focused();
        Actor next = null;
        if (current == null || !items.contains(current)) {
            float best = -Float.MAX_VALUE;
            for (Actor a : items) {
                Vector2 c = center(a);
                if (c.y - c.x * 0.01f > best) {
                    best = c.y - c.x * 0.01f;
                    next = a;
                }
            }
        } else {
            Vector2 from = center(current);
            float bestScore = Float.MAX_VALUE;
            for (Actor a : items) {
                if (a == current) continue;
                Vector2 c = center(a);
                float dx = c.x - from.x, dy = c.y - from.y;
                float primary, secondary;
                if ((dir & InputFrame.UP) != 0) { primary = dy; secondary = dx; }
                else if ((dir & InputFrame.DOWN) != 0) { primary = -dy; secondary = dx; }
                else if ((dir & InputFrame.RIGHT) != 0) { primary = dx; secondary = dy; }
                else { primary = -dx; secondary = dy; }
                if (primary <= 2) continue;
                float score = primary + 2 * Math.abs(secondary);
                if (score < bestScore) {
                    bestScore = score;
                    next = a;
                }
            }
        }
        if (next == null) return false;
        setFocus(next);
        return true;
    }

    private void setFocus(Actor a) {
        clearHighlight();
        focus = a;
        lastCenter = center(a);
        // surbrillance : style « focused » des boutons ordinaires (comme au menu principal), teinte dorée sinon (le
        // texte et la case d'une case à cocher sont des enfants, que la couleur du bouton ne teinte pas)
        if (a instanceof TextButton && ((TextButton) a).getStyle() == skin.get("default", TextButton.TextButtonStyle.class)) {
            focusStyle = ((TextButton) a).getStyle();
            ((TextButton) a).setStyle(skin.get("focused", TextButton.TextButtonStyle.class));
        } else {
            tintActor(a);
            if (a instanceof TextButton) tintActor(((TextButton) a).getLabel());
            if (a instanceof CheckBox) tintActor(((CheckBox) a).getImage());
        }
        // saisie au clavier dans le champ choisi, et seulement lui
        if (a instanceof TextField) stage.setKeyboardFocus(a);
        else if (stage.getKeyboardFocus() instanceof TextField) stage.setKeyboardFocus(null);
        // élément d'une liste défilante : rendu visible
        for (Actor p = a.getParent(); p != null; p = p.getParent()) {
            if (p instanceof ScrollPane) {
                Vector2 pos = a.localToActorCoordinates(((ScrollPane) p).getActor(), new Vector2());
                ((ScrollPane) p).scrollTo(pos.x, pos.y, a.getWidth(), a.getHeight());
                break;
            }
        }
        onFocus(a);
    }

    private void tintActor(Actor a) {
        tinted.add(a);
        tintedColors.add(a.getColor().cpy());
        a.setColor(HIGHLIGHT);
    }

    private void clearHighlight() {
        if (focus instanceof TextButton && focusStyle != null) ((TextButton) focus).setStyle(focusStyle);
        focusStyle = null;
        for (int i = 0; i < tinted.size(); i++) tinted.get(i).setColor(tintedColors.get(i));
        tinted.clear();
        tintedColors.clear();
    }

    /**
     * Écran reconstruit (onglet, réglage choisi, liste mise à jour) : l'élément choisi a disparu, on choisit le plus
     * proche de sa place pour continuer au clavier.
     */
    private void restoreFocus() {
        if (focus == null || focus.getStage() != null || lastCenter == null) return;
        List<Actor> items = new ArrayList<>();
        collect(navigationRoot(), items);
        focus = null;
        focusStyle = null;
        tinted.clear();
        tintedColors.clear();
        Actor best = null;
        float bestDist = Float.MAX_VALUE;
        for (Actor a : items) {
            float d = center(a).dst2(lastCenter);
            if (d < bestDist) {
                bestDist = d;
                best = a;
            }
        }
        if (best != null) setFocus(best);
    }

    private List<ScrollPane> scrollPanes() {
        List<ScrollPane> out = new ArrayList<>();
        collectPanes(navigationRoot(), out);
        return out;
    }

    private static void collectPanes(Actor a, List<ScrollPane> out) {
        if (!a.isVisible()) return;
        if (a instanceof ScrollPane) {
            out.add((ScrollPane) a);
            return;
        }
        if (a instanceof Group) for (Actor c : ((Group) a).getChildren()) collectPanes(c, out);
    }

    /** Liste qui défile au clavier : celle sous la souris ou choisie avant, sinon la première de l'écran. */
    private ScrollPane activePane(List<ScrollPane> panes) {
        Actor f = stage.getScrollFocus();
        for (ScrollPane p : panes) if (p == f) return p;
        return panes.isEmpty() ? null : panes.get(0);
    }

    /** Haut / bas : fait défiler la liste ; gauche / droite : passe à la liste voisine (Statistiques). */
    private void scrollList(int dir) {
        List<ScrollPane> panes = scrollPanes();
        ScrollPane cur = activePane(panes);
        if (cur == null) return;
        if ((dir & (InputFrame.UP | InputFrame.DOWN)) != 0) {
            cur.setScrollY(cur.getScrollY() + ((dir & InputFrame.DOWN) != 0 ? SCROLL_STEP : -SCROLL_STEP));
            stage.setScrollFocus(cur);
            return;
        }
        float from = center(cur).x;
        ScrollPane next = null;
        float best = Float.MAX_VALUE;
        for (ScrollPane p : panes) {
            float dx = center(p).x - from;
            if ((dir & InputFrame.RIGHT) == 0) dx = -dx;
            if (dx > 2 && dx < best) {
                best = dx;
                next = p;
            }
        }
        if (next != null) stage.setScrollFocus(next);
    }

    /** Page préc. (-1) / suiv. (+1) : fait défiler la liste d'une hauteur visible. */
    private void scrollPage(int step) {
        ScrollPane cur = activePane(scrollPanes());
        if (cur == null) return;
        cur.setScrollY(cur.getScrollY() + step * cur.getScrollHeight() * 0.9f);
        stage.setScrollFocus(cur);
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
    }

    @Override
    public void dispose() {
        stage.dispose();
        gamepads.dispose();
    }
}
