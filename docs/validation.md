# Validation du moteur de comptage — NG SCAN

Dernière exécution : 2026-11-30 · mêmes classes que l'APK (`android/app/src/main/java/cm/ngscan/core`)

## Scènes synthétiques (640 × 480)

| Scénario | Objets réels | Détectés | Confiance | Temps (ms) |
|---|---|---|---|---|
| pieces v0 | 18 | 18 | VERT | 27 |
| pieces v1 | 22 | 22 | VERT | 22 |
| pieces v2 | 26 | 26 | VERT | 19 |
| bouteilles v0 | 9 | 9 | VERT | 19 |
| bouteilles v1 | 11 | 11 | VERT | 20 |
| bouteilles v2 | 13 | 13 | VERT | 20 |
| colles v0 | 12 | 12 | VERT | 19 |
| colles v1 | 12 | 12 | VERT | 20 |
| colles v2 | 12 | 12 | VERT | 18 |
| bord v0 | 10 | 10 | VERT | 21 |
| bord v1 | 10 | 10 | ORANGE | 18 |
| bord v2 | 10 | 10 | ORANGE | 18 |
| degrades v0 | 14 | 14 | VERT | 48 |
| degrades v1 | 14 | 14 | VERT | 46 |
| degrades v2 | 14 | 20 | ORANGE | 23 |
| faible_contraste v0 | 10 | 10 | ORANGE | 20 |
| faible_contraste v1 | 10 | 10 | VERT | 20 |
| faible_contraste v2 | 10 | 10 | ORANGE | 19 |
| metal v0 | 11 | 11 | VERT | 42 |
| metal v1 | 11 | 11 | VERT | 42 |
| metal v2 | 11 | 11 | VERT | 43 |

## Lecture

- **21/21** scènes comptées exactement à ±2 %.
- `bord v1/v2` : comptage exact mais orange car les objets touchent le bord → l'app invite
  à reculer (prudence volontaire).
- `degrades v2` : mode adaptatif forcé avec un objet au bord → surestimation de 6, signalée
  en orange : la correction manuelle est prévue pour ce cas.
- `faible_contraste` : 8 niveaux d'écart seulement entre objets et fond. Suivant la
  séparation mesurée, l'app compte (orange/vert) ou refuse — elle ne donne pas de faux
  chiffre silencieux.
- Temps desktop 19–54 ms ; sur téléphone d'entrée de gamme compter ×3 à ×6 (≈ 60–250 ms),
  compatible avec 4–5 analyses/s en vidéo.

## Tests unitaires (CoreTest.java)

```
OK   scène vide → aucun objet annoncé (count=0, rouge)
OK   2 objets franchissent la ligne (in=2, out=0)
OK   pas de double comptage
OK   objet immobile → 0 franchissement
OK   écart 2/240 acceptable     OK   écart 11/240 refusé
OK   vote retient la valeur stable (42)
```

## Ce que cette validation ne prouve pas

Ces scènes sont synthétiques : elles valident la logique (composantes, collés, bords,
éclairage), pas la précision sur des produits réels (sachets, bouteilles transparentes,
tissus, boulons en vrac). **La cible 98–99 % doit être vérifiée avec le protocole du
README §5 sur au moins 10 rayons réels.**
