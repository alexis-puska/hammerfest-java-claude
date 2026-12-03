package hammerfest.intro;

import hammerfest.intro.IntroPlayer.Clip;
import hammerfest.intro.IntroPlayer.Obj;
import hammerfest.ui.Tr;

/**
 * Code ActionScript des SWF de l'introduction, porté à la main (décompilé depuis les DoAction d'intro.swf et
 * d'introDesert.swf) : scripts d'image par clip et par image, scène principale de Tuberculoz (clip 555 « main »,
 * fonctions init / main) et marche dans le désert (clip 125 « main2 »).
 *
 * <p>Une référence vers un objet absent (clip non exporté, enfant pas encore placé) ne fait rien, comme en
 * ActionScript ; un nombre indéfini vaut NaN.</p>
 */
final class IntroScripts {

    /** Script de l'image {@code f} du clip {@code sprite} (null : aucun). */
    static Runnable frame(String movie, int sprite, int f, Clip c) {
        return "intro".equals(movie) ? intro(sprite, f, c) : desert(sprite, f, c);
    }

    // ------------------------------------------------------------------ intro.swf

    private static Runnable intro(int sprite, int f, Clip c) {
        String k = sprite + ":" + f;
        switch (k) {
            case "0:1": case "21:1": case "76:3": case "109:1": case "115:7": case "115:14": case "116:1":
            case "116:6": case "128:1": case "146:6": case "147:8": case "148:12": case "169:1": case "176:1":
            case "176:14": case "412:9": case "413:1": case "451:6": case "483:1": case "515:5": case "521:1":
            case "531:48": case "544:144": case "551:1": case "551:14": case "652:1":
                return c::stop;
            case "39:13": case "55:12": case "67:30": case "68:30": case "293:22": case "424:13": case "436:20":
            case "444:5": case "482:8": case "591:62":
                return () -> c.gotoAndPlay(1);
            case "326:14":
                return () -> c.gotoAndPlay(7);
            case "376:19":
                return () -> c.gotoAndPlay(8);
            case "473:9":
                return () -> c.gotoAndPlay(5);
            case "90:35":
                return () -> c.set("compt", 0.0);
            case "90:43":
                return () -> {
                    c.set("compt", c.num("compt") + 1);
                    if (c.num("compt") < 6) c.gotoAndPlay(c.frame - 6);
                    else c.gotoAndPlay(c.frame + 2);
                };
            case "90:44":
                return () -> c.gotoAndPlay(c.frame - 1);
            case "145:7":
                return () -> {
                    c.stop();
                    setVar(up(c, 2), "step", 5.0);
                };
            case "148:4":
                return () -> setVar(up(c, 2), "step", 2.0);
            case "159:5":
                return () -> setVisible(child(up(c, 2), "pom3"), false);
            case "159:66":
                return () -> setVisible(child(up(c, 2), "pom3"), true);
            case "159:70":
                return () -> {
                    c.stop();
                    gotoAndStop(up(c, 1), 1);
                };
            case "160:51":
                return () -> gotoAndStop(up(c, 1), 16);
            case "165:5":
                return () -> gotoAndPlay(clip(up(c, 2), "sac"), 2);
            case "165:43":
                return () -> gotoAndStop(up(c, 1), 19);
            case "166:12":
                return () -> {
                    c.stop();
                    Clip pom3 = clip(up(c, 2), "pom3");
                    gotoAndStop(pom3, 9);
                    if (pom3 != null) pom3.setXscale(-70);
                };
            case "167:11":
                return () -> {
                    c.stop();
                    gotoAndStop(up(c, 1), 20);
                };
            case "168:8":
                return () -> {
                    c.stop();
                    gotoAndStop(up(c, 1), 5);
                };
            case "183:1": case "196:1": // arme du joueur : _parent._parent._parent.currentWeapon + 2
                return () -> c.gotoAndStop(num(up(c, 3), "currentWeapon") + 2);
            case "487:1":
                return () -> {
                    c.stop();
                    if (Boolean.TRUE.equals(var(up(c, 4), "chgColor"))) c.gotoAndStop(2);
                };
            case "544:1":
                return () -> {
                    gotoAndStop(c.clip("ban1"), 10);
                    gotoAndStop(c.clip("ban2"), 10);
                };
            case "544:28":
                return () -> {
                    c.gotoAndPlay(1);
                    if (num(up(c, 1), "step") == -2) c.gotoAndPlay("assom");
                };
            case "544:42":
                return () -> gotoAndStop(c.clip("ban2"), 4);
            case "544:58":
                return () -> gotoAndStop(c.clip("abr"), 4);
            case "544:76":
                return () -> gotoAndStop(c.clip("ban1"), 12);
            case "544:157":
                return () -> {
                    c.stop();
                    setVar(up(c, 1), "step", 0.0);
                };
            case "555:2":
                return () -> init555(c);
            case "555:3":
                return () -> main555(c);
            case "555:4":
                return () -> c.gotoAndPlay(c.frame - 1);
            case "651:95": // désert d'intro.swf (main2) : non joué, remplacé par introDesert.swf
            case "651:114":
            default:
                return null;
        }
    }

    /** init() du clip principal (555). */
    static void init555(Clip m) {
        gotoAndStop(m.clip("pom1"), 11);
        gotoAndStop(m.clip("pom2"), 13);
        gotoAndStop(m.clip("pom3"), 12);
        m.set("step", -1.0);
        for (int i = 1; i <= 20; i++) m.set("compt" + i, 0.0);
        setVisible(m.child("carot"), false);
        setVisible(m.child("bouli2"), false);
        m.set("attached", false);
        if (m.player.enterDown) m.set("step", -2.0); // Key.isDown(13) : attente du début écourtée
    }

    private static double inc(Clip m, String v) {
        double n = m.num(v) + 1;
        m.set(v, n);
        return n;
    }

    /** main() du clip principal (555), appelée à chaque cycle : la scène, étape par étape ({@code step}). */
    static void main555(Clip m) {
        IntroPlayer p = m.player;
        double grav = m.num("grav") - 0.9; // indéfini avant l'étape 15 : NaN, _y inchangé
        m.set("grav", grav);
        Clip bouli2 = m.clip("bouli2");
        if (bouli2 != null) {
            bouli2.setY(bouli2.y() - grav);
            if (!(bouli2.y() < 368)) bouli2.setY(368);
        }
        Clip tuber = m.clip("tuber");
        Clip banane = m.clip("bananePlay");
        Clip ban1 = clip(banane, "ban1"), ban2 = clip(banane, "ban2");
        Clip pom1 = m.clip("pom1"), pom2 = m.clip("pom2"), pom3 = m.clip("pom3");
        Clip sac = m.clip("sac");
        double step = m.num("step");
        if (step == -1) {
            if (inc(m, "compt12") >= 80) m.set("step", -2.0);
        } else if (step == -2) {
            if (tuber != null) {
                tuber.setX(tuber.x() - 2);
                if (!(tuber.x() > 360)) {
                    tuber.setX(360);
                    m.set("step", -3.0);
                }
            }
        } else if (step == -3) {
            double n = inc(m, "compt13");
            if (n >= 20 && ban1 != null) {
                ban1.gotoAndStop(14);
                ban1.setXscale(-84.6);
                ban1.setX(ban1.x() - 5);
            }
            if (n >= 80) m.set("step", -4.0);
        } else if (step == -4) {
            if (inc(m, "compt14") >= 30) {
                if (ban2 != null) {
                    ban2.gotoAndStop(11);
                    ban2.setRotation(ban2.rotation() + 10);
                }
                m.set("step", -5.0);
            }
        } else if (step == -5) {
            if (inc(m, "compt15") >= 15 && ban2 != null) {
                ban2.setRotation(ban2.rotation() - 0.5);
                double r = ban2.rotation();
                if (!(r < 155) && !(r > 160)) m.set("step", -6.0);
            }
        } else if (step == -6) {
            if (inc(m, "compt16") >= 15) {
                gotoAndStop(clip(clip(tuber, "turn"), "tete"), 2);
                m.set("step", -7.0);
            }
        } else if (step == -7) {
            if (inc(m, "compt17") >= 15) {
                if (ban2 != null) {
                    ban2.setXscale(-84.6);
                    ban2.gotoAndStop(12);
                }
                m.set("step", -8.0);
            }
        } else if (step == -8) {
            if (inc(m, "compt18") >= 40) {
                gotoAndStop(clip(clip(tuber, "turn"), "tete"), 1);
                if (ban2 != null) {
                    ban2.gotoAndStop(13);
                    ban2.setXscale(84.6);
                }
                gotoAndPlay(banane, 145);
                m.set("step", -9.0);
            }
        } else if (step == -9 || step == -10 || step == -11) {
            // attente : bananePlay (image 157) passe à l'étape 0
        } else if (step == 0) {
            if (tuber != null) {
                tuber.setX(tuber.x() - 3);
                if (tuber.x() < 170) {
                    m.set("step", 1.0);
                    tuber.setX(170);
                    tuber.gotoAndStop(15);
                }
            }
        } else if (step == 1) {
            // attente : l'animation de Tuberculoz (clip 148, image 4) passe à l'étape 2
        } else if (step == 2) {
            for (Clip pom : new Clip[]{pom1, pom2, pom3}) {
                if (pom != null) pom.setY(pom.y() + 17);
            }
            shake(m);
            gotoAndStop(pom1, 6);
            gotoAndStop(pom2, 6);
            gotoAndStop(pom3, 6);
            if (pom1 != null && !(pom1.y() < 375)) {
                pom1.setY(375);
                m.set("step", 3.0);
            }
            if (pom2 != null && !(pom2.y() < 372)) pom2.setY(372);
            if (pom3 != null && !(pom3.y() < 377)) pom3.setY(377);
        } else if (step == 3) {
            gotoAndStop(pom1, 5);
            gotoAndStop(pom2, 5);
            gotoAndStop(pom3, 5);
            retabli(m);
            m.set("step", 4.0);
        } else if (step == 4) {
            if (inc(m, "compt1") >= 40) {
                if (tuber != null) {
                    tuber.setXscale(-131);
                    tuber.gotoAndStop(2);
                }
                gotoAndPlay(clip(sac, "sac2"), 10);
                setVisible(pom1, false);
                setVisible(pom2, false);
                if (sac != null) sac.setX(sac.x() + 3);
            }
        } else if (step == 5) {
            if (tuber != null) {
                tuber.gotoAndStop(1);
                tuber.setX(tuber.x() + 5);
            }
            if (sac != null) sac.setX(sac.x() + 8);
            if (tuber != null && !(tuber.x() < 212)) {
                tuber.setX(212);
                tuber.gotoAndStop(18);
                gotoAndStop(pom3, 6);
                m.set("step", 6.0);
            }
        } else if (step == 6) {
            if (inc(m, "compt2") >= 50) {
                gotoAndStop(tuber, 14);
                m.set("step", 7.0);
            }
        } else if (step == 7) {
            if (inc(m, "compt3") >= 30) {
                gotoAndStop(pom3, 3);
                m.set("step", 8.0);
            }
        } else if (step == 8) {
            if (inc(m, "compt4") >= 90) {
                if (sac != null) sac.setX(sac.x() + 4);
                if (tuber != null) tuber.setX(tuber.x() + 4);
            }
            if (tuber != null && !(tuber.x() < 285) && pom3 != null) {
                pom3.setXscale(70);
                pom3.setX(pom3.x() + 4);
            }
            if (tuber != null && !(tuber.x() < 650)) m.set("step", 9.0);
        } else if (step == 9) {
            if (tuber != null) {
                tuber.setX(tuber.x() - 15);
                tuber.setXscale(131);
                tuber.gotoAndStop(14);
                gotoAndStop(clip(tuber, "turn"), 3);
                if (!(tuber.x() > 400)) {
                    tuber.setX(400);
                    m.set("step", 10.0);
                }
            }
        } else if (step == 10) {
            if (inc(m, "compt5") >= 20) {
                gotoAndPlay(clip(tuber, "turn"), 5);
                m.set("step", 11.0);
            }
        } else if (step == 11) {
            Clip turn = clip(tuber, "turn");
            if (turn != null && !(turn.frame < 16)) {
                setVisible(child(m.clip("bouli"), "carot"), false);
                m.set("step", 12.0);
            }
        } else if (step == 12) {
            double n = inc(m, "compt6");
            Clip turn = clip(tuber, "turn");
            if (turn != null) {
                turn.gotoAndStop(turn.frame - 1);
                if (!(turn.frame > 2)) setVisible(m.child("carot"), true);
            }
            if (n >= 60) {
                setVisible(tuber, false);
                setVisible(m.child("carot"), false);
                gotoAndPlay(m.clip("nuage"), 2);
                m.set("step", 13.0);
            }
        } else if (step == 13) {
            if (inc(m, "compt7") >= 50) {
                gotoAndPlay(clip(m.clip("bouli"), "yeux"), 2);
                m.set("step", 14.0);
            }
        } else if (step == 14) {
            if (inc(m, "compt8") >= 40) {
                setVisible(m.child("bouli"), false);
                setVisible(bouli2, true);
                m.set("currentWeapon", 0.0);
                gotoAndStop(bouli2, 4);
                gotoAndPlay(m.clip("snow"), 2);
                m.set("step", 15.0);
            }
        } else if (step == 15) {
            m.set("grav", 11.0);
            m.set("step", 16.0);
        } else if (step == 16) {
            if (bouli2 != null && !(bouli2.y() < 368)) {
                bouli2.gotoAndStop(5);
                m.set("step", 17.0);
            }
        } else if (step == 17) {
            if (inc(m, "compt9") >= 30) {
                m.set("step", 18.0);
                if (bouli2 != null) bouli2.setXscale(-102.2);
            }
        } else if (step == 18) {
            if (inc(m, "compt10") >= 15) {
                m.set("step", 19.0);
                if (bouli2 != null) bouli2.setXscale(102.2);
            }
        } else if (step == 19) {
            if (inc(m, "compt11") >= 40) {
                if (bouli2 != null) {
                    bouli2.setXscale(-102.2);
                    bouli2.gotoAndStop(2);
                }
                m.set("step", 20.0);
            }
        } else if (step == 20) {
            if (bouli2 != null) {
                bouli2.setX(bouli2.x() + 2.3);
                if (bouli2.x() > 525) {
                    if (!Boolean.TRUE.equals(m.vars.get("attached"))) {
                        Clip fade = m.attachMovie("bFade", "bFade", 500);
                        if (fade != null) fade.setY(86);
                        m.set("attached", true);
                    }
                    Obj sub = child(m.clip("bFade"), "sub");
                    if (sub != null) {
                        sub.setAlpha(sub.alpha() + 1.3);
                        if (!(sub.alpha() < 100)) sub.setAlpha(100);
                    }
                    if (bouli2.x() > 700) p.root.gotoAndStop(2);
                }
            }
        }
    }

    /** shake() : secousse verticale de la scène (_root.main). */
    private static void shake(Clip m) {
        Clip main = m.player.root.clip("main");
        if (main != null) main.setY(main.y() + (m.player.random.nextInt(5) - 2));
    }

    /** retabli() : scène remise en place. */
    private static void retabli(Clip m) {
        Clip main = m.player.root.clip("main");
        if (main != null) main.setY(-87);
    }

    // ------------------------------------------------------------------ introDesert.swf

    /** Variables du clip 125 qui tiennent lieu de bFade.sub._alpha et bFade._visible. */
    static final String FADE = "fade", FADE_VISIBLE = "fadeVisible";

    /** Durées des textes du désert (clip 125, tableau texts : cycles de la boucle de textBox). */
    static final int[] TEXT_TIMERS = {70, 70, 50, 10, 100, 110, 30};

    /** Textes du désert (tableau texts du clip 125), traduits ligne à ligne. */
    static String text(int i) {
        switch (i) {
            case 0: return Tr.t("Bouli marcha des jours et des jours...");
            case 1: return Tr.t("Bravant tous les dangers,");
            case 2: return Tr.t("Parfois au péril de sa vie.");
            case 4: return Tr.t("Tuberculoz, le sorcier, vivait par") + "\n" + Tr.t("delà le Grand Désert de l'est");
            case 5: return Tr.t("Aux limites de Hammerfest, au plus") + "\n" + Tr.t("profond d'une caverne mystérieuse.");
            default: return "";
        }
    }

    private static Runnable desert(int sprite, int f, Clip c) {
        switch (sprite + ":" + f) {
            case "121:1":
                return c::stop;
            case "28:1": case "40:1":
                return () -> c.gotoAndStop(num(up(c, 3), "currentWeapon") + 2);
            case "60:62":
                return () -> c.gotoAndPlay(1);
            case "120:95":
                return () -> setVar(up(c, 2), "vitx", 0.0);
            case "120:114":
                return () -> gotoAndStop(up(c, 1), 1);
            case "125:1":
                return () -> {
                    c.set("vitx", 0.0);
                    c.set("currentText", 0.0);
                    c.set("fadeIn", true);
                    c.set("fadeOut", false);
                    // bFade (fondu noir) : exporté par intro.swf, pas par introDesert.swf, où il manque (le désert
                    // s'ouvrait et se coupait net, avant la fin du dernier texte). Repris comme dans le désert
                    // d'intro.swf (clip 660) : opacité « fade » dessinée en noir sur la scène par l'écran de l'intro.
                    c.set(FADE, 100.0);
                    c.set(FADE_VISIBLE, true);
                };
            case "125:2":
                return () -> desertMain(c);
            case "125:3":
                return () -> c.gotoAndPlay(c.frame - 1);
            case "129:18":
                return () -> {
                    c.set("timer", c.num("timer") - 1);
                    if (c.num("timer") > 0) c.gotoAndPlay(c.frame - 1);
                };
            case "129:34":
                return () -> {
                    c.stop();
                    c.removeMovieClip();
                };
            default:
                return null;
        }
    }

    /** main() du désert : mainAnim() puis mainScrolls(). */
    static void desertMain(Clip m) {
        // mainAnim
        double vitx = m.num("vitx");
        Obj bouli3 = m.child("bouli3"), ombre = m.child("ombre"), caillou = m.child("caillou");
        Obj dune1 = m.child("dune1"), dune2 = m.child("dune2"), dune4 = m.child("dune4"), dune6 = m.child("dune6");
        Clip omb1 = m.clip("omb1");
        Obj omb2 = child(omb1, "omb2");
        moveX(bouli3, -vitx);
        moveX(ombre, -vitx);
        moveX(dune1, -0.1);
        moveX(dune2, -0.1);
        moveX(caillou, -0.4);
        moveX(dune4, -0.6);
        moveX(dune6, -0.9);
        if (omb2 != null) omb2.setRotation(omb2.rotation() + 0.13);
        if (omb1 != null && dune6 != null) omb1.setX(dune6.x());
        if (Boolean.TRUE.equals(m.vars.get("fadeIn"))) {
            m.set(FADE, m.num(FADE) - 1.3);
            if (!(m.num(FADE) > 1)) {
                m.set(FADE_VISIBLE, false);
                m.set("fadeIn", false);
            }
        }
        if (Boolean.TRUE.equals(m.vars.get("fadeOut"))) {
            m.set(FADE_VISIBLE, true);
            m.set(FADE, m.num(FADE) + 1.3);
            if (!(m.num(FADE) < 100)) {
                m.set(FADE, 100.0);
                m.player.finished = true; // getURL(_root.url)
                m.stop();
            }
        }
        if (dune6 != null && !(dune6.x() > 80)) m.set("fadeOut", true);
        if (caillou != null && caillou.x() < 194 && caillou.x() > 191) {
            gotoAndStop(bouli3 instanceof Clip ? (Clip) bouli3 : null, 2);
            m.set("vitx", 0.19);
        }
        for (Obj dune : new Obj[]{dune1, dune2, dune4, dune6}) {
            if (dune != null && !(dune.x() > -80)) dune.setX(500);
        }
        if (omb1 != null && omb2 != null && !(omb1.x() < 490)) omb2.setRotation(-56);
        // mainScrolls
        Obj box = m.child("textBox");
        if (box == null) {
            int current = (int) m.num("currentText");
            if (current < TEXT_TIMERS.length) {
                Clip t = m.attachMovie("textBox", "textBox", current);
                if (t != null) {
                    t.setX(420 / 2.0);
                    t.setY(500 - 40);
                    Clip sub = t.clip("sub");
                    if (sub != null) sub.set("txt", text(current));
                    t.set("timer", (double) TEXT_TIMERS[current]);
                }
                m.set("currentText", current + 1.0);
            }
        }
    }

    // ------------------------------------------------------------------ utilitaires (références absentes : rien)

    private static Clip up(Clip c, int n) {
        Clip p = c;
        for (int i = 0; i < n && p != null; i++) p = p.parent;
        return p;
    }

    private static Obj child(Clip c, String name) {
        return c == null ? null : c.child(name);
    }

    private static Clip clip(Clip c, String name) {
        return c == null ? null : c.clip(name);
    }

    private static Object var(Clip c, String v) {
        return c == null ? null : c.vars.get(v);
    }

    private static double num(Clip c, String v) {
        return c == null ? Double.NaN : c.num(v);
    }

    private static void setVar(Clip c, String v, Object value) {
        if (c != null) c.set(v, value);
    }

    private static void setVisible(Obj o, boolean v) {
        if (o != null) o.visible = v;
    }

    private static void moveX(Obj o, double dx) {
        if (o != null) o.setX(o.x() + dx);
    }

    private static void gotoAndStop(Clip c, double f) {
        if (c != null) c.gotoAndStop(f);
    }

    private static void gotoAndPlay(Clip c, double f) {
        if (c != null) c.gotoAndPlay(f);
    }

    private IntroScripts() {
    }
}
