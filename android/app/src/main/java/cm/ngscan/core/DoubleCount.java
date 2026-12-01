package cm.ngscan.core;

/** Double comptage : compare deux comptages indépendants (deux employés / deux passages). */
public final class DoubleCount {
    public int a, b;

    public DoubleCount(int a, int b) { this.a = a; this.b = b; }

    public int diff() { return Math.abs(a - b); }

    /** Écart accepté par défaut : 2 % ou 1 objet minimum. */
    public boolean agree() { return agree(0.02); }

    public boolean agree(double tolerance) {
        double mean = (a + b) / 2.0;
        return diff() <= Math.max(1, Math.round(mean * tolerance));
    }

    public String verdict() {
        if (agree()) {
            return "Comptages concordants : " + a + " et " + b + " (écart " + diff() + ").";
        }
        return "Écart de " + diff() + " objet(s) : " + a + " vs " + b
                + ". Reprenez par zones ou utilisez le comptage assisté (photo + correction).";
    }

    /** Retient la valeur la plus basse (souvent la plus prudente) et signale l'écart. */
    public int retained() {
        return Math.min(a, b);
    }

    public String retainedLabel() {
        return agree() ? "Valeur validée : " + retained() : "Valeur provisoire : " + retained() + " (à vérifier)";
    }
}
