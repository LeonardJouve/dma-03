# DMA - Laboratoire 3


## Manipulation 1 - Lister les AP a portee

### Solution implementee

Le ranging est lance periodiquement (timer) et execute les etapes suivantes:

1. Recuperation des AP visibles via `wifiManager.scanResults`.
2. Filtrage des AP compatibles RTT: `is80211mcResponder == true`.
3. Creation d'une `RangingRequest` avec les AP detectes.
4. Appel a `wifiRttManager.startRanging(...)`.
5. Filtrage des resultats valides:
   - `status == STATUS_SUCCESS`,
   - distance non negative,
   - MAC address non nulle.
6. Transmission des resultats valides au ViewModel via `onNewRangingResults(...)`.

Dans le ViewModel:

- les AP sont indexes par BSSID,
- un AP existant est mis a jour (distance lissee + timestamp),
- un nouvel AP est ajoute s'il n'existait pas,
- les AP non redetectes sont conserves temporairement puis supprimes apres un timeout (15 s), comme demande.

### Comportement observe

La liste affiche:

- l'adresse MAC (BSSID),
- la distance estimee,
- l'age de la derniere mesure.

Le maintien temporaire des AP ameliore la lisibilite de la liste (moins de clignotement/disparitions brusques).

---

## Question d'approfondissement 1.1

### 1.1 "Precision avec un seul AP, impact des obstacles, moyenne de mesures"

**Precision avec un seul AP**

- Avec un seul AP, on peut estimer une **distance**, pas une position 2D unique.
- La precision de distance Wi-Fi RTT est correcte a courte/moyenne distance en ligne de vue, mais reste bruitee.
- En pratique, la mesure varie d'un echantillon a l'autre (fluctuations de quelques dizaines de centimetres a plusieurs metres selon l'environnement).

**Influence des obstacles (mur, vitre, personnes)**

- Oui, les obstacles degradent la precision.
- Les murs et objets peuvent provoquer:
  - attenuation du signal,
  - reflexions/multi-trajets,
  - biais de la distance (souvent surestimation).
- Les personnes en mouvement introduisent du bruit supplementaire.

**Moyenne sur plusieurs mesures**

- Oui, faire une moyenne rend l'estimation plus stable.
- Le lissage reduit les pics et les mesures aberrantes ponctuelles.
- Limite: une moyenne ne corrige pas totalement un biais systematique (ex. obstacle permanent).

---

## Manipulation 2 - Determiner la position du smartphone

### Solution implementee

L'estimation de position est faite dans `estimateLocation()`:

1. Recuperation des AP ranges ayant une position connue dans la map active.
2. Construction de la map des distances (`_estimatedDistances`) pour le mode debug.
3. Verification du minimum de 3 AP pour une trilateration 2D.
4. Construction des tableaux:
   - positions AP: `[[x1,y1], [x2,y2], ...]`,
   - distances: `[d1, d2, ...]`.
5. Resolution par moindres carres non lineaires (`lemmingapex/trilateration` + Levenberg-Marquardt).
6. Publication de la position dans `_estimatedPosition` au format `[x_mm, y_mm, 0.0]`.

Si moins de 3 AP sont disponibles (ou echec du solveur), la position est mise a `null`.

### Position AP B30 corrigee

La position de l'AP `24:e5:0f:08:17:a9` (B30, cotes fenetres) a ete renseignee dans la configuration map B30 afin de supprimer la valeur placeholder et permettre une trilateration plus coherente.

---

## Question d'approfondissement 2.1

### "Etage B complet: qualite de position et selection des AP"

Avec les 8 AP de l'etage B:

- La position est disponible sur une zone plus grande (couloirs, salles adjacentes),
- mais la qualite est heterogene selon:
  - la geometrie des AP autour du smartphone,
  - la presence d'obstacles,
  - la qualite instantanee des mesures RTT.

**Faut-il utiliser tous les AP ?**

- Pas necessairement.
- Utiliser tous les AP peut introduire des mesures de faible qualite (AP trop eloignes, NLOS, bruit), ce qui degrade la solution.
- En pratique, il vaut mieux selectionner:
  - les AP avec mesures stables/recentes,
  - les AP geometriquement bien repartis autour de la zone estimee,
  - un sous-ensemble "de qualite" plutot que "tout inclure".

Conclusion: la robustesse augmente souvent avec une selection intelligente des AP plutot qu'un usage aveugle de tous les AP disponibles.

---

## Question d'approfondissement 2.2

### "Peut-on estimer la hauteur du mobile ?"

Oui.

Pour estimer `(x, y, z)` il faut:

- des AP avec coordonnee de hauteur connue (z),
- un nombre suffisant de mesures independantes (au moins 4 AP en 3D),
- une geometrie favorable (AP a des hauteurs et positions variees),
- des mesures RTT de qualite.


