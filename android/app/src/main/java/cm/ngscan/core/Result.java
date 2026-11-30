package cm.ngscan.core;

import java.util.ArrayList;
import java.util.List;

/** Résultat de comptage d'une image, avec explication et indice de confiance. */
public final class Result {
    public static final int GREEN = 0, ORANGE = 1, RED = 2;

    public int count;               // nombre d'objets estimé (le plus fiable)
    public int rawCount;            // comptage brut des composantes retenues
    public int splitCount;          // objets supplémentaires estimés par surface (blobs collés)
    public double medianArea;       // surface médiane des objets (px)
    public double coverage;         // fraction de l'image occupée par les objets (0..1)
    public double deviation;        // dispersion relative des aires (0 = objets identiques)
    public int confidence;          // GREEN / ORANGE / RED
    public final List<String> reasons = new ArrayList<>();
    public final List<BlobAnalyzer.Blob> blobs = new ArrayList<>();
    public ImgProc.Mask mask;       // masque binaire final (aligné sur l'image analysée)
    public double tiltDeg;          // inclinaison verticale détectée
    public long costMs;             // temps de traitement
    // diagnostics internes (utilisés pour la stratégie de repli, non affichés bruts)
    public double otsuSep, otsuBetween, brightnessHint;

    /** Fraction d'objets "douteux" (gros/petits/bord) parmi les blobs retenus. */
    public double ambiguousRatio() {
        if (blobs.isEmpty()) return 0;
        int a = 0;
        for (BlobAnalyzer.Blob b : blobs) if (b.big || b.small || b.touchingEdge) a++;
        return a / (double) blobs.size();
    }

    /** Affichage utilisateur : jamais un faux chiffre en rouge — on écrit « incertain ». */
    public String display() {
        if (confidence == RED) {
            return count > 0 ? "Incertain (~" + count + ", non fiable)" : "Incertain";
        }
        return count + (count == 1 ? " objet" : " objets");
    }

    public String label() {
        switch (confidence) {
            case GREEN: return "Confiance élevée";
            case ORANGE: return "Confiance moyenne — vérifiez";
            default: return "Incertain — corrigez ou reprenez";
        }
    }
}
