# NG SCAN — comptage d'objets et de personnes, 100 % local

APK Android autonome (aucun serveur, aucun compte, aucun envoi de données) pour compter
des objets et des personnes avec la caméra, avec **indice de confiance vérifiable**.
Vision par ordinateur classique uniquement (pas d'IA) : Otsu / seuillage adaptatif / HSV,
morphologie, composantes connexes, correction des objets collés par surface de référence,
vote multi-images, suivi par centroïdes et ligne virtuelle.

> 📦 **APK prête à installer : [`apk/ngscan-1.0.0.apk`](apk/ngscan-1.0.0.apk)** (136 Ko, Android 7.0+, signée v2/v3)

---

## 1. Installer sur le téléphone

1. Copier `apk/ngscan-1.0.0.apk` sur le téléphone (câble USB, Bluetooth, ou envoi par
   Messagerie/WhatsApp à soi-même).
2. Ouvrir le fichier → autoriser **« Installer des applications inconnues »** pour l'app
   qui ouvre le fichier (Paramètres → Applications → Accès spéciaux).
3. Accepter la caméra et la localisation (la localisation sert uniquement à horodater les
   preuves ; l'app fonctionne si on refuse).
4. En ligne de commande : `adb install -r apk/ngscan-1.0.0.apk`

**Signature** : clé locale `tools/ngscan-release.keystore` (mot de passe `ngscan2026`,
alias `ngscan`). Gardez-la : toute mise à jour doit être signée avec la même clé.

---

## 2. Ce que fait l'app (7 fonctions)

| # | Fonction | Écran |
|---|---|---|
| 1 | Comptage par photo + **correction manuelle** (tap = ajouter, appui long / mode − = retirer) | Compter sur photo |
| 2 | Comptage **vidéo temps réel** : suivi par centroïdes (pas de double comptage) + **ligne virtuelle entrées/sorties** | Compter en vidéo |
| 3 | **Historique local**, export **CSV (Excel)** et **rapport HTML imprimable en PDF**, photo preuve horodatée + GPS | Historique & export |
| 4 | **Assistant de cadrage** : refus de compter si flou / trop sombre / trop lumineux / contraste faible / incliné | Comptage photo |
| 5 | **Calibration par objet de référence** (1 à 5 objets posés) → règle la surface de référence, la taille mini et la morphologie | Calibrer |
| 6 | **Indice de confiance** vert / orange / rouge avec les raisons détaillées ; « Incertain » au lieu d'un faux chiffre | Partout |
| 7 | **Double comptage** : deux employés, l'app compare et signale l'écart (tolérance 2 % ou 1 objet) | Double comptage |

Le comptage de **personnes** (sans IA) est fourni avec ses limites affichées en clair :
il compte des têtes par contraste, sous-compte les personnes assises et immobiles, et
propose le repli par rangées / ligne virtuelle. Un mode IA optionnel est prévu en phase 3.

---

## 3. Limites connues (affichées dans l'app, pas cachées)

- Objets **empilés ou cachés** : impossible à compter exactement → comptage assisté, voyant orange.
- **Ombres, reflets, fond encombré** : le seuillage se trompe → l'app passe en adaptatif, sinon
  écrit « Incertain ».
- **Objets de tailles très différentes** : l'estimation par surface perd son sens → rouge.
- **Personnes assises/immobiles** : vision classique faible → sous-comptage possible.
- Le noir profond sur fond noir, le verre transparent et les miroirs ne sont pas comptables.

---

## 4. Résultats mesurés (reproductibles)

`tools/validation/run_validation.sh` génère 21 scènes synthétiques (pièces, bouteilles,
objets collés, objets au bord, éclairage dégradé, faible contraste, métal avec reflets)
et exécute **exactement les mêmes classes Java que l'APK** :

| Mesure | Résultat |
|---|---|
| Comptage exact (±2 %) | **21 / 21 scènes** |
| Voyant vert sur scènes propres | **15 / 21** (les autres sont orange à juste titre : objet au bord, collé) |
| Temps de traitement par image 640 px (desktop) | **19–54 ms** |
| Scène vide (aucun objet) | **0 objet, voyant rouge** — jamais de faux chiffre |

Les scènes couvrent : pièces, bouteilles claires, objets collés, objets au bord du cadre,
éclairage en dégradé latéral (repli automatique sur le seuillage adaptatif), métal avec
reflets, et contraste faible (compté ou refusé selon la séparation mesurée).
**La cible de 98–99 % doit être mesurée sur vos produits réels** : protocole ci-dessous.
L'app ne prétend jamais mieux que ce que le voyant indique.

Tests unitaires (`tools/validation/CoreTest.java`) : refus sur scène vide, franchissement
de ligne (2 objets, sans double comptage), objet immobile (0 franchissement), double
comptage (accord/désaccord), vote multi-images. **Tous passent.**

---

## 5. Protocole de mesure sur le terrain (3 à 5 commerçants)

1. Choisir un rayon, compter à la main (référence) et noter le chiffre **avant** d'ouvrir l'app.
2. Prendre 3 photos : de face, à 45°, avec éclairage réel du magasin.
3. Noter pour chaque photo : chiffre app, voyant (vert/orange/rouge), erreur = (app − réel) / réel.
4. Répéter sur 10 rayons différents. Objectif : erreur < 2 % sur les photos **vertes**.
5. Si une photo est orange/rouge : ne pas la compter comme échec de l'algo, mais comme
   détection correcte d'un cas difficile. Ajuster : fond uni, calibration, distance.

Feuille de calcul : exporter en CSV depuis l'app (une ligne par comptage, colonne `Note`
pour saisir le chiffre réel à côté).

---

## 6. Construire l'APK soi-même (sans Android Studio)

```bash
# 1) JDK 17 (aucune installation système nécessaire)
pip install jdk4py==17.0.9.2 --target tools/jdk
export JAVA_HOME="$PWD/tools/jdk/jdk4py/java-runtime"

# 2) Chaîne d'outils Android (aapt2, android.jar, d8, apksigner, ecj)
./tools/fetch-toolchain.sh          # aapt2 automatique ; les 4 autres depuis votre SDK
cp "$ANDROID_HOME/platforms/android-34/android.jar" tools/android-toolchain/
cp "$ANDROID_HOME/build-tools/34.0.0/lib/d8.jar" tools/android-toolchain/
cp "$ANDROID_HOME/build-tools/34.0.0/lib/apksigner.jar" tools/android-toolchain/
cp /chemin/ecj.jar tools/android-toolchain/ecj.jar

# 3) Assemblage + signature
bash android/build.sh release
# → apk/ngscan-1.0.0.apk  (ou `debug` → ngscan-1.0.0-debug.apk)
```

Le script fait : `aapt2 compile` → `aapt2 link` → `ecj` → `d8` → ajout du `classes.dex` →
`apksigner sign` (v2 + v3) → `apksigner verify`.

---

## 7. Architecture

```
android/app/src/main/java/cm/ngscan/
├── core/                 moteur sans Android (testable sur desktop)
│   ├── Counter.java      segmentation + composantes + correction collés + confiance + vote
│   ├── ImgProc.java      blur, Otsu, adaptatif, CLAHE, morphologie, Sobel/Hough
│   ├── BlobAnalyzer.java composantes 4-connexes (pile), anomalies de taille
│   ├── Calibration.java  mesure de l'objet de référence, seuils auto
│   ├── Tracker.java      suivi centroïdes + franchissement de ligne
│   ├── Quality.java      netteté / lumière / contraste / inclinaison (cadrage)
│   ├── DoubleCount.java  comparaison de deux comptages
│   ├── Params.java       réglages persistants
│   ├── Db.java           SQLite (historique, zones comptées)
│   └── Export.java       CSV Excel FR + rapport HTML (PDF par impression)
├── Cam.java              Camera2 : aperçu + flux YUV 640 px
├── CamSupport.java       Camera2 : capture JPEG (photo preuve)
├── Convert.java          YUV→RVB, Bitmap, contours, correction manuelle
├── Evidence.java         bandeau horodaté + GPS + EXIF, adresse
├── PhotoActivity / VideoActivity / PeopleActivity
├── CalibrationActivity / DoubleCountActivity / HistoryActivity
├── PhotoView / LineView / TexturedCounter   overlays et gestes
├── Share.java + ShareProvider.java          content:// pour CSV/HTML/JPEG
└── Theme / Ui                               interface construite par code
```

**Performances** : image analysée réduite à 640 px (≈ 0,3 Mpx), vidéo à 480 px toutes les
200 ms (≈ 5 analyses/s), Morphologie et composantes en O(n). Aucune allocation lourde par frame.

---

## 8. Feuille de route

- **Phase 1 (livrée ici)** : photo + correction + GPS/preuve + cadrage + calibration + confiance
  + double comptage + vidéo/ligne virtuelle + personnes sans IA.
- **Phase 2** : zones multiples dans la vidéo, export Excel natif (.xlsx), verrouillage PIN de
  l'historique, mode inventaire par rayon avec reprise d'un comptage non terminé.
- **Phase 3** : modèle IA léger embarqué (TFLite, ~5 Mo) pour les personnes assises, synchro
  optionnelle vers NG Mastershop (chiffré, désactivable), monétisation.

---

## 9. Licence et données

Code source fourni tel quel pour Gauss (NG SCAN). Aucune télémétrie, aucune permission réseau
demandée dans le manifeste (`usesCleartextTraffic="false"`, pas d'INTERNET).
Photos, base et exports restent dans le stockage privé de l'app sur le téléphone.
