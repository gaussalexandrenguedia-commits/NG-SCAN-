package cm.ngscan.core;

import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Génère le contenu CSV (Excel) et HTML (PDF via impression Android) d'un comptage.
 * 100 % hors-ligne, aucune dépendance.
 */
public final class Export {
    private Export() {}

    public static final class CountRecord {
        public long id;
        public String createdAt;   // ISO local
        public int count;
        public String label;       // produit / zone
        public String kind;        // photo / video / personne / calibration
        public int confidence;     // 0 vert, 1 orange, 2 rouge
        public String reasons;
        public double latitude, longitude;
        public String address;
        public String note;
        public int corrected;      // 1 si corrigé à la main
        public double costMs;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** CSV compatible Excel FR (séparateur ; et BOM UTF-8). */
    public static String csv(java.util.List<CountRecord> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("Date;Objet;Type;Comptage;Confiance;Corrige;GPS;Adresse;Note;Duree_ms;Details\n");
        DecimalFormat df = new DecimalFormat("0.000000");
        for (CountRecord r : rows) {
            sb.append(r.createdAt).append(';')
              .append(csvEsc(r.label)).append(';')
              .append(r.kind).append(';')
              .append(r.count).append(';')
              .append(confidenceLabel(r.confidence)).append(';')
              .append(r.corrected == 1 ? "oui" : "non").append(';')
              .append(r.latitude != 0 ? df.format(r.latitude) + "," + df.format(r.longitude) : "")
              .append(';').append(csvEsc(r.address)).append(';')
              .append(csvEsc(r.note)).append(';')
              .append(Math.round(r.costMs)).append(';')
              .append(csvEsc(r.reasons)).append('\n');
        }
        return sb.toString();
    }

    private static String csvEsc(String s) {
        if (s == null) return "";
        String v = s.replace(";", ",").replace("\n", " ");
        if (v.length() > 180) v = v.substring(0, 180) + "...";
        return v;
    }

    /** HTML autonome (aucune ressource externe) prêt pour « Imprimer / Enregistrer en PDF ». */
    public static String html(String title, java.util.List<CountRecord> rows, String summary) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang=\"fr\"><head><meta charset=\"utf-8\">");
        sb.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">");
        sb.append("<style>body{font-family:sans-serif;margin:18px;color:#111}h1{font-size:20px;margin:0 0 4px}").append(
                "table{border-collapse:collapse;width:100%;font-size:12px;margin-top:12px}").append(
                "th,td{border:1px solid #bbb;padding:6px;text-align:left}th{background:#eee}").append(
                ".g{color:#0a7a2f;font-weight:700}.o{color:#b26a00;font-weight:700}.r{color:#b00020;font-weight:700}").append(
                ".muted{color:#666;font-size:12px}.card{border:1px solid #ccc;border-radius:8px;padding:10px;margin-top:10px}</style>");
        sb.append("</head><body>");
        sb.append("<h1>").append(esc(title)).append("</h1>");
        sb.append("<div class=\"muted\">NG SCAN — comptage hors-ligne · ").append(esc(summary)).append("</div>");
        sb.append("<table><tr><th>Date</th><th>Objet</th><th>Type</th><th>Qté</th><th>Confiance</th><th>GPS</th><th>Note</th></tr>");
        for (CountRecord r : rows) {
            sb.append("<tr><td>").append(esc(r.createdAt)).append("</td><td>").append(esc(r.label))
              .append("</td><td>").append(esc(r.kind)).append("</td><td><b>").append(r.count).append("</b></td><td class=\"")
              .append(r.confidence == 0 ? "g" : r.confidence == 1 ? "o" : "r").append("\">")
              .append(confidenceLabel(r.confidence)).append("</td><td>")
              .append(r.latitude != 0 ? String.format(Locale.US, "%.5f, %.5f", r.latitude, r.longitude) : "—")
              .append("</td><td>").append(esc(r.note)).append("</td></tr>");
        }
        sb.append("</table>");
        sb.append("<div class=\"card\"><b>Mentions</b><br><span class=\"muted\">Les comptages orange/rouge ne doivent pas être utilisés comme inventaire définitif : ").append(
                "ils servent d'estimation assistée. Vérifiez toujours les objets empilés, cachés ou en bord d'image. ").append(
                "Données stockées sur le téléphone, jamais envoyées sans action explicite.</span></div>");
        sb.append("</body></html>");
        return sb.toString();
    }

    public static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).format(new Date());
    }

    public static String confidenceLabel(int c) {
        return c == 0 ? "vert (fiable)" : c == 1 ? "orange (à vérifier)" : "rouge (incertain)";
    }
}
