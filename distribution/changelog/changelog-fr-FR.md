## 0.4.36 | 2026-12-31
- Pendant la répétition d'une alarme, la notification affiche l'heure en entier même réduite, par exemple sur l'écran de verrouillage. Il en va de même pour la notification avant la sonnerie.

## 0.4.35 | 2026-12-29
- L’horloge du widget peut devenir plus grande, presque comme sur l’écran de verrouillage. Élargis le widget pour cela.

## 0.4.34 | 2026-12-29
- La répétition peut être désactivée : règle sa durée sur 0 minute, pour toutes les alarmes ou certaines.
- Sans répétition, la pause sur l’appareil arrête l’alarme.

## 0.4.33 | 2026-12-27
- Si l’appareil de diffusion tombe en panne, le téléphone continue la radio. Le son par défaut ne vient que si la radio ne marche pas.
- Si le Wi-Fi est désactivé pendant la charge, Wakora te prévient quand une alarme doit sonner sur un appareil.

## 0.4.32 | 2026-12-27
- Avec l’horloge à l’écran, le téléphone sonne désormais en même temps que l’appareil, avec les sons et la radio.
- Pendant que l’alarme sonne sur l’appareil, son volume et le rôle du téléphone changent aussitôt.
- L’horloge à l’écran se bloque moins quand l’alarme sonne.
- Les radios peuvent être modifiées après coup : touche le crayon dans le choix du son. Les alarmes avec cette radio suivent.

## 0.4.31 | 2026-12-27
- La notification indique depuis combien de temps l’alarme sonne.
- « Essayer maintenant » avec l’horloge à l’écran charge d’abord la vidéo et affiche un compte à rebours.
- Corrigé : le téléphone sonnait fort si la première connexion à l’appareil était coupée aussitôt.
- Si l’horloge se bloque sans cesse, l’appareil joue le son seul.
- Une nouvelle alarme part de l’heure actuelle.

## 0.4.30 | 2026-12-27
- Touche une alarme dans la ligne des alarmes épinglées pour l’ouvrir directement. Retour ramène à la page des alarmes.

## 0.4.29 | 2026-12-27
- La page des alarmes montre en haut, sur une ligne fine, quelles alarmes épinglées sont activées.

## 0.4.28 | 2026-12-26
- Une alarme sans libellé s'appelle désormais « Alarme » au lieu de « Wakora » quand elle sonne ou est reportée, aussi sur l'appareil Cast.
- Le minuteur s'appelle simplement « Minuteur » quand il sonne, et un minuteur manqué n'est plus signalé comme une alarme.

## 0.4.27 | 2026-12-26
- Des symboles sur les alarmes montrent ce qui est réglé : réveil en douceur, défi de réveil, appareil Cast, webhooks et son propre.
- Le cadran pour régler l'heure ressemble à une horloge normale : petite aiguille des heures, grande aiguille des minutes.

## 0.4.26 | 2026-12-25
- Réglages plus clairs : chaque groupe est réuni avec son titre dans un même cadre.
- Les longues explications sont derrière un point d'interrogation : touche-le pour les afficher ou les masquer, aussi dans les alarmes.
- Des flèches indiquent les lignes à toucher.
- Corrigé : une même page ne pouvait pas être déplacée deux fois de suite dans les réglages.

## 0.4.25 | 2026-12-25
- Nouvelle sonnerie Wakora intégrée : calme au début, puis rythmée.
- Réveil en douceur avec son propre son, fichier ou radio.
- Le téléphone peut sonner normalement à côté de l’appareil Cast.
- Préréglages modifiables depuis l’alarme ; question avant d’en supprimer un utilisé.
- Webhooks : https:// déjà là ; avis de chevauchement aussi après un changement des réglages.
- Transitions plus douces.
- Corrigé : bouton d’arrêt parfois absent.

## 0.4.24 | 2026-12-25
- Épingler un réveil : touche la punaise en haut du réveil ouvert, et il passe sur sa propre page, à gauche des réveils.
- La durée de répétition a maintenant une valeur par défaut dans les réglages ; chaque réveil la suit ou a la sienne.
- Préréglages : enregistre les webhooks d'un réveil comme préréglage et active-le dans d'autres. Leur nombre est illimité et un service fixe leur méthode.
- Corrigé : un plantage après un redémarrage, avant le déverrouillage.

## 0.4.23 | 2026-12-23
- Nouveau sous Appareils de diffusion : tant que le téléphone est sur un chargeur, par câble ou sans fil, un appareil avec écran affiche une horloge à palettes avec le son de l’alarme, déjà dans le temps avant l’alarme. Sans chargeur, rien ne change. Si l’horloge ne peut pas s’afficher, le son joue seul, et si l’appareil tombe en panne, le téléphone sonne comme toujours.

## 0.4.22 | 2026-12-23
- Au lieu d’une explication à faire défiler, une visite te guide à l’écran dans les premières étapes : ouvrir les réveils, en ajouter un, le régler et trouver les réglages. Elle peut être passée à tout moment et relancée dans « À propos de Wakora ».

## 0.4.21 | 2026-12-23
- Au premier démarrage, une courte introduction explique ce que fait Wakora et où trouver chaque chose. D’autres apps, comme les automatisations, peuvent maintenant régler des réveils dans Wakora.

## 0.4.20 | 2026-12-23
- Dans « À propos de Wakora », tu peux maintenant noter Wakora, le recommander avec tes propres mots et donner ton avis. La touche Retour de l’écran principal demande avant de fermer Wakora ; cela se désactive sous Utilisation.

## 0.4.19 | 2026-12-23
- Si les webhooks d’un réveil que tu enregistres ou actives chevauchent ceux d’un autre réveil actif, Wakora affiche en haut un avis qui conseille de désactiver l’autre. Un réveil sans limite de durée compte pour 60 minutes.

## 0.4.18 | 2026-12-23
- Wakora garde désormais aussi des sauvegardes dans l’app : d’un simple toucher ou automatiquement chaque jour. Chacune indique si elle est automatique ou faite à la main et quand elle sera supprimée ; les sauvegardes faites à la main peuvent être gardées pour toujours. Partager, restaurer (réveils seuls, réglages seuls ou les deux) et supprimer en maintenant appuyé, comme pour les réveils.

## 0.4.17 | 2026-12-23
- Wakora garde désormais pendant une semaine une trace de ce qui se passe autour de la sonnerie, par exemple si l’appareil de diffusion a joué et, s’il est passé au son de secours, pourquoi. Cela aide à éclaircir les problèmes après coup. Cette trace reste sur le téléphone.

## 0.4.16 | 2026-12-23
- Lorsqu’un réveil sonne sur un appareil de diffusion au moment où commence la fenêtre d’arrêt anticipé d’un réveil suivant, le réveil en cours continue désormais sans interruption. La fenêtre n’occupe l’appareil qu’une fois ce réveil terminé.

## 0.4.15 | 2026-12-22
- En coulisses : après une mise à jour, Wakora adapte si nécessaire les réveils et réglages enregistrés à la nouvelle version, comme lors de la restauration d’une ancienne sauvegarde. Ainsi, tout est conservé lors des changements à venir.

## 0.4.14 | 2026-12-22
- Les réglages sont réorganisés : une vue d’ensemble mène à affichage et utilisation (pages, widget, apparence, utilisation), réveil (son, durée, appareils de diffusion, webhooks), sauvegarde, fiabilité et à propos de Wakora. Chaque tuile montre l’essentiel. Ce qui n’est pas en ordre figure tout en haut ; la page fiabilité montre toutes les vérifications.

## 0.4.13 | 2026-12-22
- Dans l’alarme, les explications de « Le téléphone entre-temps » et de la durée de sonnerie se trouvent maintenant derrière un bouton d’information, comme pour le réveil en douceur.

## 0.4.12 | 2026-12-22
- Lors de la restauration d’une sauvegarde, Wakora indique avec quelle version elle a été créée. Les sauvegardes plus anciennes sont adaptées à la version actuelle, et ce qui a été ajouté depuis reçoit son réglage par défaut.

## 0.4.11 | 2026-12-22
- La carte de fiabilité des réglages se replie : repliée, elle n’affiche que ce qui n’est pas en ordre ; dépliée, toutes les vérifications.

## 0.4.10 | 2026-12-22
- Si l’alarme a déjà joué assez longtemps sur l’appareil de diffusion (30 minutes par défaut, modifiable dans les réglages) et que la connexion se coupe ensuite parce que tu quittes le Wi-Fi (par exemple en quittant la maison), le téléphone ne sonne pas fort. L’alarme se termine à la place.

## 0.4.9 | 2026-12-22
- Un webhook ne peut être supprimé que lorsqu’il est déplié, ainsi aucun ne disparaît par erreur.

## 0.4.8 | 2026-12-22
- Les webhooks se replient dans l’alarme et peuvent recevoir un nom. Repliés, des symboles indiquent quand un webhook se déclenche.

## 0.4.7 | 2026-12-22
- Lors de la modification d’une alarme, du choix d’un son ou d’un appareil de diffusion, une courte vibration signale désormais que tu atteins le haut ou le bas de la page.

## 0.4.6 | 2026-12-22
- Widget : l’heure, la date et la prochaine alarme sont toujours affichées et s’adaptent à la taille. Dans les petits widgets, tout devient plus petit et la date plus courte, au lieu qu’une ligne disparaisse.
- Pendant la répétition d’une alarme, le widget affiche l’heure de la répétition.

## 0.4.5 | 2026-12-22
- Sauvegarder et restaurer les alarmes : toutes les alarmes, les réglages, les stations de radio et les services peuvent être enregistrés dans un fichier et relus, par exemple en changeant de téléphone.

## 0.4.4 | 2026-12-22
- Services pour les webhooks : configure une seule fois dans les réglages un service comme ta centrale domotique, avec son adresse de base. Dans une alarme, tu le choisis et saisis seulement l'événement. Les webhooks existants correspondants sont liés automatiquement.
- Dans les champs d'adresse, le clavier ne met plus de majuscules et ne corrige plus.

## 0.4.3 | 2026-12-22
- Si un appareil Cast comme un Nest Hub échoue au moment de l'alarme, le téléphone sonne à plein volume et vibre, même s'il doit sinon rester silencieux ou ne pas vibrer.

## 0.4.2 | 2026-12-21
- Dans les réglages, « Nouveautés » liste les changements de toutes les versions jusqu’ici.
- Après une mise à jour, Wakora affiche une fois ce qui est nouveau.

## 0.4.1 | 2026-12-21
- Webhooks vers des appareils du réseau domestique, comme une centrale domotique avec son propre certificat : nouveau réglage « Faire confiance aux appareils du réseau domestique ».
- Si un webhook pointe vers le réseau domestique, Wakora demande l'accès nécessaire.

## 0.4.0 | 2026-12-21
- Les alarmes sonnent désormais sans limite de temps jusqu'à ce que tu réagisses. Dans les réglages ou pour chaque alarme, tu peux fixer une durée de sonnerie. L'alarme se tait ensuite et est signalée comme manquée.
- Nouveau déclencheur de webhook « Manquée ».

## 0.3.2 | 2026-12-21
- Si l'alarme joue sur un appareil Cast comme un Nest Hub, l'appareil l'affiche avant l'heure dès qu'un webhook « Arrêt anticipé » est configuré. « Hey Google, stop » l'arrête alors en avance, sans sonnerie.
- « Hey Google, stop » pendant la sonnerie arrête l'alarme. Le téléphone ne sonne plus fort ensuite.
- Dupliquer une alarme : la copie reprend tous les réglages et webhooks et reste désactivée.

## 0.3.0 | 2026-12-20
- L'alarme sonne aux couleurs de ta page Alarmes. « Arrêter » et « Répéter » se voient mieux, aussi dans la notification.
- Nouveau déclencheur de webhook « Arrêt anticipé » : avant l'heure, Wakora affiche l'alarme avec « Arrêter », p. ex. pendant que la lumière s'allume.
- Le réveil en douceur et les webhooks avant le réveil démarrent à la seconde.
- Le réveil en douceur peut être passé.
- Podcasts et musique font une pause pendant l'alarme, puis reprennent.
