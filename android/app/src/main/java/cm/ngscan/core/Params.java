package cm.ngscan.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Réglages de comptage. La calibration (assistant) produit ces valeurs automatiquement.
 */
public final class Params {
    /** "auto" = Otsu, "dark" = objets sombres / "light" = objets clairs, "adaptive" = lumière inégale, "color" = filtre HSV. */
    public String mode = "auto";
    /** true = objets plus sombres que le fond (pièces, boulons, bouteilles sombres sur table claire). */
    public boolean darkObjects = true;
    /** true = objets plus clairs que le fond (bouteilles blanches, savon, riz). */
    public boolean lightObjects = false;
    /** Surface d'un objet de référence en px de l'image d'analyse (0 = non calibré). */
    public double refArea = 0;
    /** Diamètre de l'objet de référence en px (0 = inconnu). */
    public double refDiameter = 0;
    /** Nombre d'objets de référence posés au moment de la calibration (corrige les collés). */
    public int refCount = 1;
    /** Seuil minimal de surface d'un objet valide en px. */
    public int minArea = 60;
    /** Rayon de morphologie (px). */
    public int morphRadius = 2;
    /** Seuil adaptatif : taille du bloc. */
    public int adaptBlock = 31;
    /** Seuil adaptatif : constante de biais. */
    public int adaptC = 8;
    /** Filtre couleur HSV (0-360, 0-1). */
    public float hueMin = 0, hueMax = 360, satMin = 0.25f, valMin = 0.10f;
    /** Nombre minimal d'images stables sur 10 pour accepter le résultat (vote). */
    public int stableVotes = 6;
    /** Intervalle d'analyse vidéo (ms). */
    public int analyzeMs = 200;

    public Params copy() {
        Params c = new Params();
        c.mode = mode; c.darkObjects = darkObjects; c.lightObjects = lightObjects;
        c.refArea = refArea; c.refDiameter = refDiameter; c.refCount = refCount;
        c.minArea = minArea; c.morphRadius = morphRadius; c.adaptBlock = adaptBlock; c.adaptC = adaptC;
        c.hueMin = hueMin; c.hueMax = hueMax; c.satMin = satMin; c.valMin = valMin;
        c.stableVotes = stableVotes; c.analyzeMs = analyzeMs;
        return c;
    }

    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append("mode=").append(mode).append(darkObjects ? " (sombres)" : (lightObjects ? " (clairs)" : ""));
        if (refArea > 0) sb.append(", réf=").append(Math.round(refArea)).append("px²");
        sb.append(", morph=").append(morphRadius);
        return sb.toString();
    }
}
