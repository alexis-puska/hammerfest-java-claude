package hammerfest.screen;

import hammerfest.ui.Tr;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.ButtonGroup;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import hammerfest.HammerfestGame;
import hammerfest.render.Audio;
import hammerfest.save.AudioSettings;

/**
 * Options : volume de la musique et des bruitages, musique coupée (aussi touche M, en jeu et dans les menus), langue des textes du jeu
 * (fr, en, es : messages, objets, quêtes et contrées d'origine), plein écran (aussi touche F11, partout),
 * tremblements de l'écran. Réglages enregistrés dans save.json. Taille de la fenêtre ×1 / ×2 (action immédiate, non
 * enregistrée : la fenêtre s'ouvre toujours en ×2).
 */
public class OptionsScreen extends MenuScreen {

    static final String[] LANGS = {"fr", "en", "es"};
    static final String[] LANG_NAMES = {"Français", "English", "Español"};
    /** Tailles de fenêtre proposées : ×1 (taille d'origine) et ×2 (résolution exacte des atlas, le plus net). */
    static final int WINDOW_SCALES = 2;

    private final AudioSettings audio = game.save.audio;
    /** Lecteur de l'écran : bruitage d'essai quand on lâche le curseur. */
    private final Audio preview = new Audio();
    private final CheckBox mute;
    /** Case « Plein écran » (null si la plateforme ne le permet pas) et dernier état de la fenêtre qu'elle a suivi. */
    private CheckBox fullscreen;
    private boolean wasFullscreen;

    @Override
    public void render(float delta) {
        // case à jour après la touche F11 ou un bouton de taille de fenêtre
        if (fullscreen != null && game.window.isFullscreen() != wasFullscreen) {
            wasFullscreen = !wasFullscreen;
            fullscreen.setChecked(wasFullscreen);
        }
        super.render(delta);
    }

    @Override
    protected void toggleMusic() {
        super.toggleMusic();
        mute.setChecked(audio.musicMuted); // case à jour après la touche M
    }

    public OptionsScreen(HammerfestGame game) {
        super(game);
        Table panel = panel(Tr.t("Options"));

        panel.add(label(Tr.t("Son"), "heading")).left().padBottom(8).row();
        Table sound = new Table();
        sound.defaults().left().padBottom(10);
        sound.add(label(Tr.t("Musique"), "default")).width(130);
        Label musicValue = label(percent(audio.musicVolume), "dim");
        Slider music = new Slider(0, 1, 0.05f, false, skin);
        music.setValue(audio.musicVolume);
        music.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                audio.musicVolume = music.getValue();
                musicValue.setText(percent(audio.musicVolume));
                game.menuAudio.applySettings(); // volume appliqué tout de suite à la musique des menus
                if (!music.isDragging()) game.persist();
            }
        });
        sound.add(music).width(260).padRight(10);
        sound.add(musicValue).width(60).row();

        sound.add(label(Tr.t("Bruitages"), "default")).width(130);
        Label soundValue = label(percent(audio.soundVolume), "dim");
        Slider sfx = new Slider(0, 1, 0.05f, false, skin);
        sfx.setValue(audio.soundVolume);
        sfx.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                audio.soundVolume = sfx.getValue();
                soundValue.setText(percent(audio.soundVolume));
                if (!sfx.isDragging()) {
                    game.persist();
                    preview.play("sound_jump"); // essai au volume choisi
                }
            }
        });
        sound.add(sfx).width(260).padRight(10);
        sound.add(soundValue).width(60).row();

        mute = new CheckBox(Tr.t(" Musique coupée (touche M)"), skin);
        mute.getImageCell().padRight(6);
        mute.setChecked(audio.musicMuted);
        mute.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                audio.musicMuted = mute.isChecked();
                game.menuAudio.applySettings();
                game.persist();
            }
        });
        sound.add(mute).colspan(3).row();
        panel.add(sound).left().row();

        panel.add(label(Tr.t("Langue"), "heading")).left().padTop(14).padBottom(8).row();
        Table langs = new Table();
        ButtonGroup<TextButton> group = new ButtonGroup<>();
        group.setMinCheckCount(1);
        for (int i = 0; i < LANGS.length; i++) {
            final String code = LANGS[i];
            TextButton b = new TextButton(LANG_NAMES[i], skin, "small");
            group.add(b);
            if (code.equals(game.save.lang)) b.setChecked(true);
            b.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    if (b.isChecked() && !code.equals(game.save.lang)) {
                        game.setLanguage(code);
                        game.show(new OptionsScreen(game)); // textes de l'écran dans la nouvelle langue
                    }
                }
            });
            langs.add(b).width(140).height(30).padRight(8);
        }
        panel.add(langs).left().row();
        Label note = label(Tr.t("Menus et textes du jeu (messages, objets, quêtes, contrées)."), "dim");
        note.setWrap(true);
        panel.add(note).width(560).left().padTop(6).row();

        panel.add(label(Tr.t("Affichage"), "heading")).left().padTop(14).padBottom(8).row();
        CheckBox shake = new CheckBox(Tr.t(" Tremblements de l'écran"), skin);
        shake.getImageCell().padRight(6);
        shake.setChecked(game.save.screenShake);
        shake.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                game.save.screenShake = shake.isChecked();
                game.persist();
            }
        });
        panel.add(shake).left().padBottom(10).row();
        if (game.window.canFullscreen()) {
            wasFullscreen = game.window.isFullscreen();
            CheckBox full = new CheckBox(Tr.t(" Plein écran (touche F11)"), skin);
            full.getImageCell().padRight(6);
            full.setChecked(wasFullscreen);
            full.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    if (full.isChecked() != game.window.isFullscreen()) game.setFullscreen(full.isChecked());
                }
            });
            fullscreen = full;
            panel.add(full).left().padBottom(10).row();
        }
        int maxScale = game.window.maxScale();
        if (maxScale > 0) {
            Table sizes = new Table();
            for (int scale = 1; scale <= WINDOW_SCALES; scale++) {
                final int s = scale;
                TextButton b = new TextButton(Tr.t("Fenêtre") + " ×" + s, skin, "small");
                b.setDisabled(s > maxScale); // ne tient pas dans l'écran
                b.addListener(new ChangeListener() {
                    @Override
                    public void changed(ChangeEvent event, Actor actor) {
                        if (!b.isDisabled()) game.setWindowScale(s);
                    }
                });
                sizes.add(b).width(140).height(30).padRight(8);
            }
            panel.add(sizes).left().row();
            Label sizeNote = label(Tr.t("Remet la fenêtre à une taille exacte, même après un plein écran : ×2 est le plus net."), "dim");
            sizeNote.setWrap(true);
            panel.add(sizeNote).width(560).left().padTop(6).row();
        }

        panel.add().expandY().row();
        addBackButton(panel);
    }

    static String percent(float v) {
        return Math.round(v * 100) + " %";
    }

    @Override
    public void dispose() {
        super.dispose();
        preview.dispose();
    }
}
