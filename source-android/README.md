# Donbonbon TV — application Android (APK)

Lecteur IPTV Android du genre MyTVOnline, en français, **sans publicité**.
À la première configuration, l'utilisateur choisit sa source :
**Source gratuite Donbonbon** (playlists publiques, en un toucher),
**playlist M3U** ou **Xtream Codes**.

- Package : `be.donbonbon.tv`
- Version : 1.6.43 (versionCode 51)
- Android minimum : 7.0 (API 24) — cible : Android 15 (API 35)
- Téléphone, tablette et Android TV (bannière leanback, navigation D-pad/télécommande)
- Aucun contenu payant, aucun identifiant n'est fourni par
  l'application : lecteur pour les sources **légales** de l'utilisateur,
  plus une source gratuite optionnelle lisant des playlists publiques
  (iptv-org, Free-TV, domaine public) et le catalogue public
  Internet Archive (films et séries classiques / domaine public). Aucun contournement de DRM,
  de protection ou de géo-blocage.

## Nouveauté 1.6.43

- Groupes HD automatiques : au premier catalogue Direct
  complet d'une source (réseau ou cache restauré, y
  compris groupes déjà générés en 1.6.42 sans ajout),
  France HD / Belgique HD / Sport HD sont générés et
  ajoutés aux favoris, une seule fois par source
  (drapeau persisté hashé, scan hors fil principal,
  toast compteurs). Ensuite aucun ré-ajout automatique :
  favori retiré = retiré, « Effacer les groupes » =
  opt-out définitif pour la source. Catalogue complet
  sans match HD : marqué fait (pas de rescan à chaque
  chargement), régénération manuelle toujours possible.
  Favoris manuels jamais retirés, dédoublonnage, bornes
  existantes.
- Guide TV fiable : causes du guide vide corrigées —
  cache seul et catalogue en mémoire planifient
  désormais l'EPG, le report de 15 s n'est plus abandonné
  définitivement (replanification bornée avec backoff
  5→60 s si aperçu en lecture, réseau occupé,
  refroidissement, arrière-plan ou catalogue en cours ;
  annulation propre au changement de source et à la
  pause, reprise au retour). Ouverture du guide
  (grille/maintenant-suivant/1 chaîne) déclenche le
  chargement si absent, état « Chargement du guide… »
  visible, dialogue ouvert rafraîchi à l'arrivée, bouton
  « Réessayer le guide » en échec. États honnêtes
  distincts : en chargement / échec réessayable / guide
  non fourni par la source. Jamais de requête pendant
  lecture plein écran ou aperçu (1 connexion), verrou
  fournisseur et refroidissement respectés, journal
  sanitisé des décisions EPG (aucune URL/identifiant).
  Guide M3U découvert (x-tvg-url) mémorisé dans le champ
  EPG de la source (chiffré) pour la réouverture cache.
  tvg-id Xtream/M3U/Stalker et XMLTV : casse/espaces/
  guillemets simples tolérés.
- Films/Séries, tri réellement visible sur boîtier :
  cause 1.6.42 = Spinner Android qui consomme
  Gauche/Droite pour changer de valeur, le D-pad ne
  pouvait jamais atteindre le tri à droite de la
  catégorie (libellé en plus tronqué). 1.6.43 :
  boutons « Tri : … ▾ » / « Année : … ▾ » /
  catégorie en dialogues liste D-pad, tri accentué
  avant la catégorie dans la ligne de filtres sous
  les onglets (Recherche → ☆ Favoris → Tri →
  Année → Catégorie), chaîne de focus explicite,
  Haut depuis le favori hero = Tri. Choix : Sortie
  récente (défaut) / Sortie ancienne / Ajout récent
  / Ajout ancien / Année récente / Année ancienne /
  A→Z / Note + filtre année ; tri dans l'app par
  date/année de sortie, inconnus en dernier.
- Direct son sans image / télécommande bloquée : overlay
  d'ouverture masqué dès que le son/position avancent et
  jamais remis par-dessus une image rendue (rebuffering) ;
  first-frame suivi, surface réattachée une fois sans
  recharger le flux (aucune 2e connexion), relance bornée
  du même flux, puis erreur honnête Réessayer/Retour
  (codec vidéo non décodable signalé, flux audio seul
  annoncé). Retour/Chaîne +/−/Menu traités en tête de
  dispatch : Retour = retour liste immédiat en
  chargement/erreur/sans image, jamais avalé par le
  contrôleur ou le focus. Pastille Toast « Ouverture de
  … » supprimée (restée bloquée sur photo David, image+
  son OK), écritures récents différées, watchdog UI en
  fil séparé : heartbeat fil principal figé > 8 s en
  lecture = retour liste sans redémarrer le boîtier.
- Paramètres persistant : la fenêtre Paramètres et la
  section ouverte (groupes HD, touche Favori, décalage
  EPG, thème, PIN, groupes, watchlist…) restent ouvertes
  après chaque action, même position de liste/focus ;
  fermeture seulement Retour/Fermer. Apprentissage
  touche Favori : dialogues fermés le temps de l'appui
  (mécanisme inchangé), puis réouverture au même endroit.
  Thème : réouverture après recreate. Exceptions plein
  écran : lecteur/guide/sélecteur fichier (dialogue
  dessous, réapparaît au retour), ouvrir une catégorie
  et arrêt/redémarrage ferment les réglages.
- Touche Favori télécommande : mécanisme 1.6.42
  inchangé (apprentissage Paramètres confirmé
  fonctionnel par David, code appris préservé).