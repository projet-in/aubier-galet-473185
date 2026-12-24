# Donbonbon TV — application Android (APK)

Lecteur IPTV Android du genre MyTVOnline, en français, **sans publicité**.
À la première configuration, l'utilisateur choisit sa source :
**Source gratuite Donbonbon** (playlists publiques, en un toucher),
**playlist M3U** ou **Xtream Codes**.

- Package : `be.donbonbon.tv`
- Version : 1.6.42 (versionCode 50)
- Android minimum : 7.0 (API 24) — cible : Android 15 (API 35)
- Téléphone, tablette et Android TV (bannière leanback, navigation D-pad/télécommande)
- Aucun contenu payant, aucun identifiant n'est fourni par
  l'application : lecteur pour les sources **légales** de l'utilisateur,
  plus une source gratuite optionnelle lisant des playlists publiques
  (iptv-org, Free-TV, domaine public) et le catalogue public
  Internet Archive (films et séries classiques / domaine public). Aucun contournement de DRM,
  de protection ou de géo-blocage.

## Nouveauté 1.6.42

- Films/Séries : tri restauré visible et accessible
  D-pad/tactile (cause : ligne de filtres trop large,
  tri/année hors écran à droite sur boîtier, défilement
  horizontal smartphone) — largeurs bornées à l'écran sur
  boîtier, tri + année pleine largeur empilés sur
  smartphone. Défaut catégories, dernier sorti d'abord
  dans chaque catégorie/rangée (sortie récente : année/
  date de sortie décroissante, repli date d'ajout si
  sortie absente, rangée « Derniers sortis » pré-triée
  bornée sans rescan du catalogue) ; contrôle tri :
  Sortie récente (défaut) / Ajout récent / Ajout ancien /
  Année récente / Année ancienne / A→Z / Note, plus filtre
  année de sortie. Migration unique de l'ancien défaut
  « Derniers ajouts », tri différent conservé, position
  exacte et index/fluidité existants préservés.
- Films/Séries : rangées « Récents » puis « Favoris »
  tout en haut, avant « Derniers sortis » et les
  catégories (dernier sorti d'abord), seulement si non
  vides ; fluidité et position exacte (restauration par
  rangée/item) préservées.
- Smartphone : doublon d'onglets haut/bas corrigé — barre
  basse seule sur smartphone (la cause : la mise en page
  contenu réaffichait les onglets haut en portrait) ;
  boîtier/TV inchangés.
- Guide TV : grille EPG 2D chaînes × heures fenêtrée
  (12 chaînes/page, fenêtre 4 h, cellules proportionnelles,
  D-pad 2D, −2 h/+2 h/Maintenant, pagination chaînes),
  guide maintenant/suivant et guide 1 chaîne conservés,
  catchup/redémarrage si archive fournisseur. Aucun
  chargement complet, aucun réseau ajouté.
- Tuner DVB-T USB honnête : entrées TV système listées
  (Android TV Input Framework) et lançables si présentes
  (passthrough/réglage système), sticks USB connus détectés
  et nommés ; sans pilote/entrée système, message clair —
  Android ne fournit pas de pilote DVB-T générique aux
  apps, aucune lecture prétendue.
- Anti-blocage zap Direct boîtier : watchdog lecture
  (chargement figé 15 s / image gelée 12 s) avec relance
  bornée du même flux, repli variante .ts/.m3u8, puis
  erreur claire (Réessayer/Chaîne suivante/Retour liste/
  Redémarrer l'app) sans redémarrer le boîtier ; ancien
  flux fermé avant le nouveau, 1 connexion, aucun
  préchargement voisin. Menu lecteur/réglages : arrêter
  la lecture, redémarrer l'app proprement, forcer son
  arrêt ; appui long alimentation si le système l'expose.
  Éteindre le boîtier reste impossible pour une app
  (limite Android dite dans l'app).
- Direct plein écran : flèches gauche/droite = navigation
  entre les éléments de l'écran, plus jamais zap ; zap
  uniquement Chaîne +/-, menu ou liste. Films/séries/
  replay : ±10 s conservés.
- Favori chaîne Direct à la télécommande sans lecture ni
  souris : Droite depuis la liste = étoile au focus D-pad
  (OK bascule, Haut/Bas chaîne, Gauche retour), appui long
  OK, touche Favori. Codes larges (BOOKMARK/étoile/jaune/
  F/pavé) + apprentissage de la touche Favori vendeur
  (Paramètres) et journal sanitisé du code inconnu
  (diagnostic Formuler, aucune donnée personnelle).
- Groupes favoris préprogrammés France HD, Belgique HD,
  Sport HD : génération depuis le catalogue de la source
  active, HD/FHD/1080 strict dans le nom (SD exclu même
  si catégorie HD, 4K/UHD exclus), France/Belgique/Sport
  par catégorie/nom, voir/ajouter tout en masse, groupes
  persistés par source, régénération sans doublons,
  favoris manuels jamais écrasés ni retirés.

## Nouveauté 1.6.41

- Retour racine : confirmation « Quitter l'application ?
  Oui / Non » (D-pad, Non par défaut) ; filtres/onglet
  d'abord. Catégories Direct toutes séparées et
  sélectionnables (bug Z10 « Toutes » seul corrigé :
  catégories arrivées après les chaînes + carte
  fournisseur + id normalisés), groupes épinglés/masqués.
- Guide TV grille légère bornée + guide 1 chaîne,
  décalage horaire EPG réglable, catchup depuis le guide
  et redémarrage du programme en cours si le fournisseur
  propose le replay (1 connexion, aucun contournement).
- Recherche universelle source active
  (chaînes/films/séries/programmes EPG) + historique,
  chaîne précédente + historique de zapping (touche
  Last dans le lecteur), PIN parental hashé
  (chaîne/catégorie, aperçu bloqué), watchlist/rappels
  locaux, thèmes d'accent sur fond noir premium.
- Sauvegarde/restauration chiffrées par mot de passe
  utilisateur (PBKDF2 + AES-GCM, fichier/USB) : sources,
  favoris, récents, réglages, aucun identifiant en clair.
- Non inclus (1 connexion/stockage) : enregistrement,
  timeshift local, PiP, multi-sources, DVB.

## Nouveauté 1.6.37

- Affiches Films/Séries : URL TMDB en taille utile (plus
  « original »), redirections http↔https/relatives suivies,
  4 téléchargements bornés, visibles/focus jamais bloqués
  par la pause lecture/catalogue (marge seule différée),
  échecs réessayés par raison (jamais définitifs), cache
  disque persistant en JPEG réduit, journal compteurs
  sanitisé sans URL.
- Position exacte Films/Séries au retour fiche/favori/
  lecture : rangée catégorie, index horizontal/vertical,
  focus item, recherche/catégorie/tri/année/filtre et
  scrolls restaurés ; favori depuis la fiche sans reset.

## Nouveauté 1.6.36

- Fluidité : zapping direct plus rapide (flux .ts préféré
  au .m3u8 avec repli automatique, fermeture propre de
  l'ancien flux avant le nouveau, buffers de démarrage
  courts, zap rapide fusionné sans ouvrir les chaînes
  intermédiaires, nom + spinner immédiats, résolution
  Stalker au zap dans le lecteur). Aucun préchargement de
  flux voisin : 1 connexion respectée.
- Films <-> Séries : rangées recalculées ~15-30x plus
  vite (verdict catégorie fourre-tout mis en cache par
  libellé), résultat de liste en cache (retour instantané),
  squelette immédiat à la bascule d'onglet.
- Affiches : cache disque persistant borné (32 Mio boîtier
  faible / 64 Mio sinon), priorité focus > visibles >
  marge, concurrence bornée 2/3, pause réseau pendant
  catalogue/aperçu/lecture sans bloquer le cache disque,
  placeholder initiales immédiat, échecs réessayés après
  5 min, annulation hors écran conservée.
- Connexion : pourcentage progressif par étapes réelles
  conservé (1.6.35), flux Direct demandé avant ses
  catégories (chaînes utilisables plus tôt, Films/Séries
  en arrière-plan séquentiel), index du cache complété en
  arrière-plan après affichage, journal sanitisé des
  durées par étape (cache/auth/Direct/Films/Séries).
  Aucune actualisation automatique ni parallèle ajoutée.

## Nouveauté 1.6.35

- Connexion/cache boîtier : décision cache (absent,
  illisible ou vide) immédiate par la meta, enchaînement
  direct sur la connexion avec son compte à rebours de
  15 s conservé ; lecture d'un cache présent bornée à
  12 s (plus d'attente de 90 s), lignes et délais bornés.
- Un chargement bloqué, annulé ou arrêté par le watchdog
  est abandonné immédiatement (fil interrompu, sockets
  fermés, porte fournisseur libérée) : Réessayer, secours
  et sortie/rentrée repartent tout de suite sur un fil
  neuf, sans attendre la fin du fil zombie.
- Barre de connexion à pourcentage global évolutif :
  étapes réelles (cache, connexion réussie, Direct,
  Films, Séries), octets/éléments reçus, progression
  monotone bornée avant 100, 100 seulement à la fin ;
  attente serveur expliquée dans le libellé.
- Cache utilisable affiché sans reconnexion automatique,
  Actualiser manuel seul pour rouvrir une connexion.

## Nouveauté 1.6.32

- Connexion boîtier bornée : authentification séparée du
  catalogue, compte à rebours connexion de 15 s conservé ;
  à zéro, sortie vers cache/secours/sources, aucune relance
  automatique. Direct Xtream : catégories et chaînes en
  1 essai, silence 20 s, essai chaînes 30 s maximum.
- Sections indépendantes : Direct appliqué et caché dès
  qu'il est prêt (chaînes utilisables sans attendre
  Films/Séries, progression par section visible) ; échec
  d'une section non bloquant, cache partiel par section
  conservé, journal nommant la section/requête exacte.
- Séries en rangées par catégories comme les films
  (category_id tableau accepté, catégories avant le flux,
  repli genre si catégorie « Autre »/absente).

## Nouveauté 1.6.31

- Boucle connexion Formuler : budgets watchdog par phase
  (cache 90 s, connexion 45 s, catalogue 240 s, chacun
  démarrant à sa phase — avant, la lecture du cache
  consommait le budget connexion), jamais deux chargements
  réseau en parallèle (secours/réessai en attente de la fin
  réelle du fil annulé, panneau 1 connexion), aucun réessai
  automatique de section après échec.
- Cache frais et complet : affiché sans aucune reconnexion
  automatique à la réouverture (Actualiser pour forcer) ;
  cache ancien/partiel : actualisation séquentielle simple
  type 1.6.26 sur boîtier faible, cache non destructif.
- Bouton « Connexion directe (secours, sans cache) » sur
  l'écran connexion et dans Mes sources : séquentiel,
  1 essai par requête, sans lecture du cache.
- « Journal de connexion » visible et exportable
  (partage/copie) depuis l'écran connexion, Mes sources et
  le dialogue d'échec, sanitisé : aucun identifiant,
  aucune URL complète, aucune MAC.
- Rangées Films/Séries : « Ajoutés récemment », puis toutes
  les catégories FR > IT > AR > autres, puis Favoris et
  Récents ; rangée fourre-tout (« Autre(s) », « [FR] Tous »)
  supprimée quand de vraies catégories existent.

## Nouveauté 1.6.30

- Garde-fou global connexion/catalogue (anti-boucle écran
  « Connexion », régression Formuler 1.6.28/1.6.29) :
  connexion vérifiée bornée à 45 s, chargement total à
  240 s, section relancée à 150 s, lecture du cache local
  à 90 s. Au-delà, arrêt automatique avec erreur claire et
  choix Réessayer / Utiliser le cache / Mes sources ;
  cache/ancien catalogue toujours conservé et utilisable,
  jamais d'écran vide si cache.
- Aucun réessai automatique de section Films/Séries en
  échec avant un refroidissement de 90 s : seuls
  Réessayer et Actualiser relancent. Retour annule
  toujours le chargement en cours.
- Keep-alive/pool de connexions de la 1.6.29 retirés
  (connexion fermée à chaque requête, gzip conservé) :
  une connexion réutilisée périmée vers un panneau à
  1 connexion pouvait bloquer l'auth/catalogue sur
  boîtier faible.

## Nouveauté 1.6.29

- Connexion/catalogue plus rapides : cache d'abord,
  sections indépendantes en parallèle borné adaptatif
  selon la mémoire (Formuler 2 Go protégé), gzip,
  keep-alive, parsing en flux hors interface,
  dédoublonnage des requêtes, réessais bornés.
- Source Stalker/Ministra par adresse MAC (portail MAG,
  sans identifiants) : choix du type, adresse du portail,
  MAC affichée/modifiable (préremplie si lisible sur
  l'appareil), handshake/jeton, chaînes/films/séries/EPG
  du portail, lecture par create_link. Messages distincts
  portail non standard / MAC refusée.
- Films/Séries : toutes les catégories présentes en rangées
  (emplacement pour chacune dès le départ, ordre FR > IT > AR >
  autres), aucune catégorie tronquée sous le catalogue.
  Construction paresseuse bornée (rangées visibles +
  préchargement, focus ± 1), pagination horizontale complète
  par rangée, D-pad haut/bas entre rangées et gauche/droite
  explicites, compteur de titres par catégorie.

## Nouveauté 1.6.28

Alignement de version sur le web 1.6.28 : aucun changement
fonctionnel Android (pagination, cache et visuel déjà livrés
en 1.6.27).

## Nouveauté 1.6.27

Refonte visuelle cinéma sombre (dégradés statiques, cartes
arrondies, focus orange + contour blanc très visible TV/mobile,
aucun flou/animation coûteuse, états de carte réutilisés) et
correctif cache boîtier (Formuler) : au retour dans l'app, le
catalogue local est restauré et utilisable immédiatement
(lecture séquentielle bornée), reconnexion + actualisation en
arrière-plan différée et séquentielle, Retour pendant
l'actualisation l'annule en conservant l'ancien catalogue,
échec/réponse vide conserve l'ancien (jamais d'écran vide si
cache, même partiel intègre).

## Nouveauté 1.6.26

Fiche film/série défilante : zone centrale bornée à l'écran
(D-pad, tactile, molette) avec indicateur de défilement,
résumé long replié (6 lignes, « Lire tout le résumé »),
acteurs accessibles en descendant, barre d'actions fixe en
bas (Lire/Saisons/Favori/Fermer toujours visibles), retour
restauré sur l'affiche. Année complète parsée depuis la date
fournisseur (« 20 April 2024 » -> 2024, jamais « 20 A »),
omise si inconnue.

## Nouveauté 1.6.25

Performance gros catalogues / boîtier faible : recherche
débouncée 300 ms, filtrage/tri/rangées en arrière-plan sur
instantané immuable avec annulation par génération (seul
le dernier résultat s'applique, l'ancienne liste reste
affichée pendant le calcul), index de recherche normalisé
pré-calculé au chargement du catalogue, catégories/années
en cache, rendu affiches incrémental, anti-relayout.
Clic acteur : dialogue immédiat annulable, balayage borné
(15 s, 200 résultats) progressif avec cache, aucun appel
réseau en masse. EPG : fil dédié basse priorité après le
catalogue, délai 60 s / 256 Mio bornés, partiels affichés
au fil de l'eau, cache mémoire 30 min, message discret si
indisponible — les chaînes restent utilisables dans tous
les cas.

## Nouveauté 1.6.24

Dialogue épisodes boîtier corrigé : sur une série de
12 épisodes, E11 et E12 étaient inatteignables à la
télécommande (liste affichée E07-E10). Hauteur de liste
désormais bornée selon l'écran (le dialogue entier, bouton
« Fermer » compris, tient dans la zone visible du boîtier),
navigation D-pad haut/bas explicite épisode par épisode
(bas sur le dernier → « Fermer », haut sur « Fermer » →
dernier épisode, haut sur le premier → onglets de saison /
favori série), sélecteur orange visible, barre de
défilement permanente, indicateur « Épisode X / N »,
PageUp/PageDown/Home/End pour les saisons longues. Étoile
favori tactile et appui long inchangés.

Barre du haut : focus D-pad/tactile très visible sur la
recherche (film/série/chaîne), Effacer, les onglets
Direct/Films/Séries/Replay/Favoris/Récents, le filtre
Favoris, la catégorie, le tri, l'année et les boutons
d'en-tête (fond éclairci, contour blanc épais, texte gras ;
pressé tactile ambre). Onglet actif distinct : fond
orange, contour ambre, texte sombre gras, même quand le
focus est ailleurs ; filtre/recherche/catégorie/tri/année
en cours signalés de la même façon.

Listes déroulantes et dialogues de choix (catégorie, tri,
année, saison, Mes sources, actions source, Replay,
fichiers USB, Paramètres, reprise…) : même focus D-pad
très visible, élément courant distinct (orange, gras, ✓
dans les listes déroulantes), défilement suivant le focus
jusqu'au dernier élément, bas sur le dernier →
Fermer/Annuler, haut depuis Fermer → dernier élément.
Type de source (M3U/Xtream) et cases du formulaire au
focus visible aussi.

Catégories Films/Séries triées par langue, dans le
sélecteur comme dans les rangées : « Toutes les
catégories », catégories françaises « Tous », autres
catégories françaises, catégories sans langue détectée,
italien regroupé, arabe regroupé, autres langues
regroupées par langue ; alphabétique dans chaque groupe.
Préfixes reconnus : [FR], |FR|, FR|, FR -, Français,
Italien/IT, Arabe/AR, suffixes… Recherche, filtres et
catégorie sélectionnée inchangés ; Direct inchangé.

Fiche film/série au clic : affiche, année, note, durée,
genre, synopsis, réalisateur et acteurs quand la source
les fournit (Xtream get_vod_info/get_series_info chargés
à l'ouverture seulement, en cache par source/id, sans
ralentir le catalogue ; cast/director/genre du catalogue
et attributs M3U utilisés quand présents). Acteur ou
réalisateur cliquable : films ET séries du catalogue de
la source avec cette personne, d'après les métadonnées
disponibles (limite dite si catalogue/métadonnées
partiels). Depuis la fiche : Lire/Reprendre, Depuis le
début, Saisons et épisodes, Reprendre la série, favori.
Acteurs absents : « indisponibles », rien n'est inventé.
D-pad/tactile sur fiche, acteurs et résultats, Retour
restaure le focus.
Installation par-dessus
sans désinstaller : sources, favoris, récents et reprises
conservés.

## Nouveauté 1.6.23

Dialogue série commencée étendu : « Reprendre S..E.. à mm:ss » /
« Reprendre l'épisode en cours depuis le début (S..E.., à
00:00) » / « Depuis le début de la série (S1E1) » / « Choisir
saison/épisode » (fiche, sans lecture) / « Annuler ». Film et
épisode individuel inchangés. Focus initial sur « Reprendre »,
tactile et D-pad.

Menu latéral boîtier (Chaînes/Films/Séries/Favoris/Récents/
Sources/Paramètres/Quitter) navigable à la télécommande :
focus visible dès l'ouverture (section courante), haut/bas
bornés dans le menu, OK valide, Droite/Retour/Échap/Menu
ferment en restaurant le focus précédent, le focus ne fuit
plus derrière le menu (voile tactile, clic hors menu =
fermer). Même correctif de focus D-pad pour les dialogues à
liste (Paramètres, Mes sources, Replay, suppression de
source, sélecteur de fichiers USB). Installation par-dessus
sans désinstaller : sources, favoris, récents et reprises
conservés.

## Nouveauté 1.6.22

Dialogue de reprise : recliquer une série commencée propose
« Reprendre S..E.. à mm:ss » / « Depuis le début de la série »
(S1E1, début) / « Annuler » ; un film commencé propose
« Reprendre à mm:ss » / « Depuis le début » / « Annuler » ; un
épisode commencé (écran des épisodes, Récents, Favoris) propose
la même chose avec « Début de l'épisode ». Focus télécommande et
tactile sur « Reprendre ». Rien n'est proposé au tout début
(< 15 s) ni quasi terminé (reprise déjà effacée, lecture ou
écran des épisodes comme avant). Progression toujours par
source. Installation par-dessus sans désinstaller : sources,
favoris, récents et reprises conservés.

## Nouveauté 1.6.20

Favoris, récents et reprise de lecture. Ajout/retrait de favori
visible partout : étoile tactile sur chaque ligne Direct, chaque
affiche Films/Séries et chaque épisode, bouton favori dans
l'aperçu Direct, sur le détail de l'affiche au focus, dans
l'écran des épisodes (série entière) et dans le lecteur ;
télécommande : bouton focusable, appui long OK, ou touche
Favoris/étoile, bouton jaune ou F. Une série Xtream (conteneur
sans URL) peut enfin être mise en favori. Filtre « ★ Favoris »
dans chaque section Direct/Films/Séries (mémorisé par section ;
dans Séries, une série dont un épisode est favori est incluse),
en plus des écrans Favoris/Récents (menu latéral télécommande
et menu smartphone). Récents films/séries : les épisodes
récents rattachent leur série dans la rangée Récents, le
zapping dans le lecteur alimente aussi les récents. Reprise de
position films/épisodes : position enregistrée toutes les 5 s
et à la sortie, reprise automatique au lancement (« ▶ Reprise
à 23 min » sur les cartes, lignes et épisodes), bouton
« ↺ Début » dans le lecteur, reprise effacée quand le titre est
terminé ou quasi terminé ; jamais sur le direct ni le replay.
Persistance par source (favoris/récents/reprise d'une source
n'apparaissent pas dans une autre), dédoublonnage par clé
(même flux répété par le fournisseur affiché une fois),
reconstruction d'un épisode/film/chaîne Xtream ou d'un item
Internet Archive depuis son id fournisseur, sans jamais
stocker d'URL (identifiants) en clair. Installation par-dessus
sans désinstaller : sources, favoris et récents conservés.

## Nouveauté 1.6.19

Import USB boîtier réparé : le modèle `donbonbon-source.txt`
(clé=valeur : `nom=`, `type=xtream|m3u` optionnel, `url=`,
`utiliser_identifiants=oui|non`, `identifiant=`,
`mot_de_passe=`, commentaires `#`, sources multiples
séparées par `---` ou `[source]`) est enfin accepté, en plus
du JSON inchangé. Sélecteur interne navigable à la
télécommande : scan des volumes USB/stockage
(`/storage/*`, `/mnt/media_rw/*`, répertoires externes de
l'app) cherchant `donbonbon-source.txt/.json`, lecture
directe, repli sur le sélecteur système si rien n'est
détecté (absent/inutilisable sur certains boîtiers
Formuler) ; même sélecteur pour la playlist M3U locale.
Bouton « Importer depuis USB/fichier (M3U ou Xtream) » en
haut du formulaire « Ajouter une source », quel que soit le
type, en plus de l'accueil vide et de « Mes sources ».
Import = ajout + connexion, comme avant.

## Nouveauté 1.6.18

Correctif plantage boîtier à la connexion (Formuler Z10 SE
2 Go en 1.6.17, smartphone OK) : le repli sûr smartphone
1.6.13 s'applique désormais aussi au boîtier/TV et à tout
appareil faible ou douteux (`SafeStartup`) — écran bloquant,
aucune reprise cache lue ni affichée avant la connexion,
catalogue Xtream strictement séquentiel (1 requête à la
fois au lieu de 3 en parallèle avec cache affiché, soit
deux catalogues en mémoire). Aucun lecteur ni bibliothèque
native FFmpeg au démarrage, à la connexion ou pendant le
catalogue : FFmpeg n'est sondé/chargé qu'à la première
lecture (aperçu après chargement ou plein écran), avec
repli lecteur sans extension si la sonde/création échoue.
Défenses `Throwable` ajoutées (démarrage, insets, aperçu,
plein écran, reconnexion de section, mise à jour) et journal
local sanitisé du mode de démarrage (aucune URL ni
identifiant). Seule une tablette tactile non légère garde
reprise rapide cache + parallélisme.

## Nouveauté 1.6.17

Correctif son boîtier Android (Formuler Z10 SE sans son sur
chaînes, films et séries, smartphone OK) : la bibliothèque
native FFmpeg (`libffmpegJNI.so`) était empaquetée sous
`jni/<abi>/` dans l'APK au lieu de `lib/<abi>/`, seul dossier
extrait par Android — le décodage audio logiciel
AC3/EAC3/DTS/MP2 n'a donc jamais été actif dans l'APK
(1.6.5 à 1.6.16 ; l'AAB Play Store était correct). Correctifs :
empaquetage `lib/<abi>/` avec contrôle bloquant dans
`scripts/build-apk.sh`, `extractNativeLibs="true"` au
manifeste, FFmpeg préféré au décodeur matériel en mode
décodage/stéréo (défaut boîtier ; smartphone inchangé),
suppression du plafond de sélection à 2 canaux qui pouvait
écarter une piste 5.1 unique (downmix stéréo par l'AudioSink).
Inclut le cadrage vidéo 1.6.16 (VideoLayout inchangé).

## Nouveauté 1.6.16

Cadrage vidéo : mode FIT Media3 imposé explicitement en plein
écran et en aperçu (aucun zoom/recadrage, image entière
visible, sous-titres incrustés du bas jamais rognés),
sous-titres de piste remontés (marge basse 12 % de la
hauteur) et contrôles plein écran masqués après 3 s pour ne
pas couvrir durablement le bas de l'image.

## Nouveauté 1.6.15

Smartphone : la barre de navigation basse (Direct/Films/
Séries/Replay/Sources) ne passe plus sous les boutons
tactiles système Android. Cause : targetSdk 35 impose le
dessin bord à bord dès Android 15 et aucun inset n'était
appliqué. Correctif : insets des barres système (navigation
gestuelle comme 3 boutons) et de l'encoche ajoutés en
padding du contenu sur écran tactile, barre basse
entièrement au-dessus de la zone système, zones tactiles
des boutons garanties (hauteur 56 dp, largeur >= 48 dp),
en-tête sous la barre de statut. Boîtier/TV inchangés.

## Nouveauté 1.6.14

Correction du crash smartphone à l'entrée d'une source
(ClassCastException) : la rangée de filtres, enfant d'un
HorizontalScrollView, reçoit des FrameLayout.LayoutParams ;
casts gardés (vues, préférences, Keystore, réseau), filet
Throwable sur l'ajout de source, journal de crash avec frames
complètes sanitisées.

## Nouveauté 1.6.13

- Correctif crash smartphone à la connexion (régression
  1.6.11/1.6.12, 1.6.10 fonctionnait) : sur smartphone, retour
  au démarrage 1.6.10 — écran bloquant, connexion vérifiée
  d'abord, aucune reprise du cache affichée avant la
  reconnexion (le cache complet + un second catalogue en
  arrière-plan créaient un pic mémoire suspect), catalogue
  Xtream séquentiel strict (1 requête à la fois au lieu du
  parallélisme 1.6.12). Boîtier/TV : reprise rapide et
  parallélisme borné conservés. `largeHeap` activé.
- Défenses anti-fermeture : construction UI protégée (écran
  minimal de secours Mes sources / mises à jour), minuteur de
  progression, rendus d'écran de connexion, fin de chargement
  et callbacks succès/échec protégés (journal sanitisé, jamais
  de fermeture), erreurs non-Exception (mémoire, liaison)
  affichées proprement, vérification de mise à jour différée
  après le démarrage. Boutons MAJ/sources de l'écran connexion
  conservés.

## Nouveauté 1.6.12

- Correctif démarrage smartphone (fermeture immédiate 1.6.11) :
  décodage du cache catalogue en flux ligne par ligne (pic
  mémoire réduit), index du cache construit hors fil principal,
  chrome smartphone et reprise cache protégés (échec = écran
  bloquant + réseau, jamais fermeture), journal de crash
  sanitisé montré au démarrage suivant. Écran de connexion/
  chargement : boutons « Vérifier les mises à jour » et
  « Mes sources » accessibles immédiatement, même si la
  connexion source échoue ou traîne ; dialogue d'échec avec
  Réessayer / Mes sources / Vérifier les mises à jour.
- Connexion plus rapide (source Xtream) : après l'authentification
  (toujours en premier, écran bloquant au premier lancement et
  reprise cache immédiate inchangés), les 6 requêtes catalogue
  Direct/Films/Séries + catégories partent en parallèle borné
  (3 simultanées, pensé boîtier 2 Go) au lieu de 6 allers-retours
  séquentiels ; délais resserrés (connexion 5 s, lecture sans
  données 12 s petites réponses / 20 s gros catalogues, pauses de
  réessai 0,8 s/2 s), parsing et index accélérés (chemins rapides
  dates/années/URL/clés). EPG et affiches restent différés après
  l'affichage utile.

## Nouveauté 1.6.11

- Mise en page smartphone (plus petite largeur < 600 dp, tactile,
  hors leanback/TV) : barre de navigation basse fixe
  Direct/Films/Séries/Replay/Sources (Replay seulement si la
  source le propose), en-tête compact titre + source avec icônes
  recherche/actualiser/menu (Favoris, Récents, Confidentialité,
  Paramètres), recherche repliable via la loupe, filtres
  catégorie/tri/année sur une ligne défilante, et suppression de
  la grande affiche fixe Films/Séries : les rangées remontent,
  le détail (lecture ou saisons/épisodes, favori) s'ouvre au
  toucher d'une affiche. Boîtier/TV/tablette inchangés : menu
  télécommande, aperçu, mode léger et chargement catalogue
  bloquant (connexion d'abord) conservés. Boîtier/TV
  Films/Séries : en-tête sur une seule ligne (recherche +
  catégorie + tri + année), affiches réduites (~7 par rangée),
  grande affiche réduite, titre de catégorie/rangée gardé
  visible à la navigation D-pad. Écran de chargement : deux
  barres distinctes, connexion animée honnête (sous-étape,
  essai, temps écoulé, aucun faux pourcentage) puis catalogue
  en pourcentage réel. Reprise rapide à la réouverture : si le
  catalogue local chiffré complet a moins de 6 h (réglable dans
  Paramètres : 1/6/12/24 h ou désactivée), il s'affiche
  immédiatement et la reconnexion + actualisation se font en
  arrière-plan avec barre discrète ; cache absent, trop vieux
  ou incomplet = chargement bloquant comme avant. Aucune
  session Xtream n'est maintenue app fermée (pas de connexion
  permanente) : la reconnexion a toujours lieu, simplement en
  arrière-plan quand le cache le permet ; en cas d'échec, le
  catalogue local reste affiché et utilisable.

## Nouveauté 1.6.10

- Séquence stricte visible en deux étapes : « Étape 1/2 —
  Connexion à la source… » d'abord, vérifiée (Xtream :
  player_api.php sans action, auth/statut/expiration ; M3U :
  ouverture + premiers octets de la playlist, même flux ensuite
  parsé sans second téléchargement ; source gratuite : première
  playlist publique accessible, réutilisée), puis seulement si
  elle réussit « Étape 2/2 — Chargement du catalogue… »
  (Direct/Films/Séries, progression 1.6.9 conservée, écran
  bloquant, aucun aperçu avant la fin). Échec de connexion =
  message distinct immédiat (serveur injoignable / identifiants
  refusés / abonnement expiré ou désactivé), aucune requête
  catalogue lancée, boutons Réessayer et Mes sources, ancien
  catalogue conservé. Films/Séries relancés depuis un onglet
  revérifient la connexion d'abord. Journal sanitisé des étapes
  connexion (résultat, type, durée, code HTTP) dans le journal
  du catalogue, sans URL ni identifiants.

## Nouveauté 1.6.9

- Correctif chargement catalogue bloqué à « 0 % » (retour
  smartphone : écran bloquant muet plus d'une minute quand une
  requête ne répond pas). Progression réelle intra-section,
  relue chaque seconde : étape en cours (vérification du compte,
  réception des chaînes/films/séries, playlist, source gratuite
  partie par partie…), essai en cours, octets reçus (sur le total
  annoncé quand le serveur le donne), entrées déjà lues, temps
  écoulé. Le pourcentage intègre la fraction réellement reçue
  quand la taille est annoncée et ne recule jamais au réessai.
- Chaque requête catalogue est bornée : connexion 8 s, lecture
  20 s sans données (un gros catalogue qui coule n'est pas coupé),
  date limite par essai contre les flux au compte-gouttes,
  réessai automatique limité (3 essais, 2 pour les étapes
  optionnelles) sur les échecs transitoires seulement — jamais
  sur un refus d'identifiants ou un HTTP 4xx. Annulation par
  Retour respectée entre essais. Échec final : message clair
  (section, étape, essais, durée), catalogue local/ancien
  conservé quand il existe, échec Films/Séries signalé dans le
  statut. Journal du catalogue sanitisé (section, étape, essai,
  durée, erreur, code HTTP ; jamais d'URL ni d'identifiant),
  consultable dans Mes sources. EPG, Internet Archive et
  vérification de mise à jour restent différés après le
  catalogue et sont eux aussi bornés en délai.

## Nouveauté 1.6.8

- Chargement catalogue bloquant (retour Formuler Z10 SE : ramer,
  voire quitter l'app, en interagissant pendant le chargement) :
  écran plein écran avec progression Direct/Films/Séries tant que
  les trois sections ne sont pas terminées. Interface principale
  inaccessible, touches D-pad et tactile ignorés sans crash
  (volume/muet exceptés), aucun aperçu vidéo avant la fin
  complète, un seul rendu de liste au déblocage. Retour annule
  proprement : retour au catalogue déjà chargé/cache complet, ou
  sortie si aucun catalogue utilisable. Parsing et index
  favoris/récents hors fil principal, EPG différé après le
  catalogue, affiches seulement après déblocage.
- Cache catalogue local seulement s'il est complet et cohérent
  (intégrité vérifiée par comptes de fin, Films/Séries complets,
  champs bornés) : gardé en repli derrière l'écran de chargement
  en cas d'échec/annulation, jamais affiché partiellement ni
  interactif pendant l'actualisation ; un chargement partiel ou
  en échec n'écrase pas le dernier cache complet. Un cache
  d'ancien format est ignoré une fois, puis réécrit au nouveau.

## Nouveauté 1.6.7

- Films/Séries allégés sur boîtier faible (ex. Formuler Z10 SE
  2 Go, détection automatique RAM + écran TV compact) : affiches
  téléchargées seulement quand la carte est visible (ou presque),
  au défilement et au focus D-pad, annulées hors écran ; décodage
  120x180 RGB_565, téléchargement borné à 384 Kio, 1 à la fois,
  caches mémoire 2 Mio / disque 8 Mio ; rangées construites par
  tranches ; grande affiche = bitmap de la carte, sans second
  téléchargement. Smartphone/tablette : réglages inchangés,
  chargement paresseux et déduplication en plus.
- Catalogue chargé en arrière-plan avant l'affichage des sections :
  barre de progression Direct/Films/Séries (pourcentage = sections
  terminées, sans faux progrès), Direct utilisable dès qu'il est
  prêt, Films puis Séries préchargés en séquence (données
  seulement, aucune affiche préchargée). Cache catalogue local
  chiffré (AES-GCM, clé Android Keystore) affiché à la réouverture
  pendant l'actualisation en arrière-plan ; effacé avec la source.

## Nouveauté 1.6.3

- En-tête empilé : « Donbonbon TV » sur une ligne, source active en
  sous-titre une ligne avec ellipsis, boutons Actualiser / Sources /
  Confidentialité sur leur propre rangée à poids égal. Corrige le
  titre replié mot à mot en colonne sur téléphone portrait.

## Fonctions

- **Sources multiples** : ajout, choix de la source active, suppression,
  import depuis USB/fichier (`donbonbon-source.json` séparé, jamais
  dans l'APK ; modèle dans le pack clé USB).
  - *Source gratuite Donbonbon* (1.3.0) : voir ci-dessous.
  - *M3U* : adresse (URL) de playlist, contenu collé, ou fichier local ;
    guide EPG XMLTV optionnel (adresse). Parsing `#EXTINF` : nom, logo
    (`tvg-logo`), groupe (`group-title`), `tvg-id`, et attributs de
    replay `catchup` / `catchup-source` / `catchup-days` / `tvg-rec`.
    Les films (groupes VOD/Films/Movies ou fichiers vidéo) et les séries
    (groupes Séries ou épisodes « Titre S01E02 » regroupés par série)
    sont détectés quand la playlist les distingue.
  - *Formulaire de source* : nom + adresse (URL) toujours présents ;
    case « Utiliser des identifiants » décochée par défaut en création
    (champs identifiant/mot de passe masqués, désactivés et non requis,
    URL utilisée telle quelle — playlist M3U directe, adresse complète
    déjà fournie, ou serveur Xtream acceptant l'accès sans connexion).
    Cochée : identifiant et mot de passe requis (Xtream : paramètres
    API ; M3U : endpoint `get.php` complété ou en-tête HTTP Basic).
    En modification, la case reflète l'état enregistré ; décocher
    efface les identifiants à l'enregistrement. Les anciennes sources
    avec identifiants restent cochées et fonctionnelles.
  - *Xtream Codes* : serveur, utilisateur, mot de passe saisis dans l'app ;
    catégories et chaînes live via `player_api.php`, films VOD, séries
    (saisons/épisodes via `get_series_info`), replay des chaînes en
    archive (`tv_archive`), guide EPG du fournisseur (`xmltv.php`,
    désactivable).
- **TV en direct** par catégories, **films**, **séries**, **recherche**,
  **favoris** et **récents** persistants sur l'appareil. Films/Séries :
  tri (derniers ajouts par défaut, année, A → Z, note), filtre par
  année et recherche sur tout le catalogue (voir 1.2.0 ci-dessous).
- **Replay / catch-up si la source le propose** : onglet Replay visible
  uniquement si des chaînes ont une archive. Xtream : programmes passés
  via `get_simple_data_table` quand le fournisseur le supporte, sinon
  guide XMLTV ; lecture timeshift dans le lecteur intégré. M3U :
  gabarit `catchup-source` avec substitution des variables usuelles
  (`{utc}`, `{duration}`, `{start}`…), sinon créneaux génériques.
  Si le fournisseur ne propose rien, message clair, pas de crash.
- **Guide des programmes (EPG)** : programme en cours et suivant quand la
  source le fournit (XMLTV), plus les programmes passés récents pour
  le replay.
- **Piste audio** (séries sans son sur boîtier, direct et
  smartphone OK) : sortie **automatique** par défaut — décodage/
  stéréo sur boîtier Android TV détecté (PCM, aucun passthrough
  HDMI silencieux, piste AAC/MP3 préférée si présente, sinon
  français puis principale/par défaut), comportement natif
  inchangé sur smartphone/tablette ; réglable en décodage/stéréo
  ou passthrough HDMI dans le lecteur (bouton Audio, choix manuel
  de piste aussi) ;
  jamais commentaire/audiodescription si une autre piste supportée
  existe, volume du lecteur plein (jamais muet après l'aperçu
  Direct), journal sanitisé `DonbonbonAudio` (mode/pistes/codec/
  support, sans URL). Codec AC3/EAC3/DTS non décodable et aucune
  alternative : message clair nommant le codec. Pas d'extension
  FFmpeg (aucun AAR officiel propre dans les dépendances).
- **Lecteur intégré** Media3/ExoPlayer : HLS (.m3u8), MPEG-TS (.ts), MP4 ;
  plein écran, zapping précédent/suivant (boutons, touches chaîne et
  D-pad gauche/droite en direct), repli automatique `.m3u8` → `.ts` pour
  les sources Xtream, messages d'erreur en français.
  Aucune redirection externe pour regarder.
- Interface en français, aucune publicité, aucun tracking.

### Version 1.6.1 — vérificateur de mise à jour GitHub

- **Au lancement**, au plus **une fois par jour**, l'app fait un simple
  GET public sur l'API GitHub des releases du dépôt de distribution
  (`projet-in/aubier-galet-473185`), sans compte ni jeton et sans
  envoyer aucune donnée. Si le tag `vX.Y.Z` de la dernière release est
  plus récent que la version installée : dialogue « Nouvelle version
  X.Y.Z disponible », boutons **Mettre à jour** / **Plus tard**.
  « Plus tard » est mémorisé par version (pas de harcèlement) ; une
  version encore plus récente sera reproposée.
- **Bouton manuel** « Vérifier les mises à jour » dans « Mes sources » :
  toujours tenté, résultat toujours affiché (à jour / nouvelle
  version / échec). En automatique, tout échec réseau/API est
  silencieux.
- **Mettre à jour** télécharge l'asset `donbonbon-tv.apk` de la
  release (progression visible, annulable, taille vérifiée, cache
  interne uniquement) puis ouvre l'**installeur Android** via
  FileProvider : installation par-dessus, sources/favoris conservés,
  confirmation Android toujours requise — **aucune installation
  silencieuse**. Si l'autorisation « installer des apps inconnues »
  manque, l'app l'explique et ouvre le réglage correspondant, puis
  relance l'installeur au retour. URL de téléchargement validée :
  uniquement l'asset du dépôt de distribution sur github.com en
  https, sinon repli sur l'URL `releases/latest/download/`.
- **Nouvelle permission** `REQUEST_INSTALL_PACKAGES` (voir tableau).
  GitHub voit l'adresse IP lors de la vérification/téléchargement,
  comme tout site contacté ; aucun tracking ajouté.
- Mise à jour **par-dessus la 1.6.0 sans désinstaller** (même
  signature, versionCode 9) : sources et favoris sont conservés.
  Fonctions 1.6.0 inchangées.

### Version 1.6.0 — regroupement par série des épisodes gratuits

- **Une seule entrée par série** dans l'onglet Séries de la source
  gratuite, au lieu de tous les épisodes/items en vrac : titre de
  série propre, « X épisodes • Y saisons • années » (M3U domaine
  public) ou « X épisodes chargés • Y saisons connues » (Internet
  Archive, pagination API : le total réel peut dépasser le chargé),
  vignette. Clic = écran existant avec onglets
  Saison 1/2/3…/Spéciaux/Sans saison et épisodes triés E01, E02…
  de la saison seule.
- **Regroupement prudent** : marqueurs « Titre S01E02 », « Titre
  1x02 », « Saison 1 Épisode 2 » / « Season 1 Episode 2 »,
  « Episode 5 » / « Ep. 5 », identifiant archive « serie-s01e02 »,
  préfixe « Série - Titre d'épisode » quand il est répété ou déjà
  connu comme série. Clé exacte du titre normalisé (accents, casse,
  ponctuation et article initial ignorés) : aucune fusion floue,
  « Star Trek » ≠ « Star Trek Voyager », remakes distingués par
  l'année dans le titre conservés séparés. Épisode sans série
  identifiable = entrée propre, jamais perdu ; doublons écartés par
  URL/identifiant.
- **Internet Archive paginé** : regroupement des items chargés,
  « Charger plus » fusionne les nouveaux épisodes dans les séries
  existantes sans doublon d'entrée ; recherche par titre côté API
  puis regroupement, recherche/filtres/tri locaux sur les séries
  regroupées, compteur de résultats en nombre de séries. Item sans
  marqueur pouvant contenir plusieurs fichiers (« pack ») : résolu
  paresseusement à l'ouverture de la série (5 items max), jamais
  item par item dans la liste ; les autres épisodes sont résolus au
  clic. Fichiers d'un item ouvert inclus avec leurs saisons
  (« S01E02 », dossier « Season 1/001 - … »).
- **Favoris/récents** : appui long sur la série regroupée (clé
  stable par titre normalisé), récents par épisode conservés et
  saison du dernier regardé retrouvée à la réouverture. Séries
  Xtream personnelles inchangées (déjà regroupées), séparation
  stricte gratuit/personnel inchangée.
- **Limites honnêtes** : le regroupement dépend des titres amont ;
  un épisode au titre muet ou ambigu reste une entrée propre plutôt
  qu'être rattaché à tort, et les compteurs Archive ne portent que
  sur les items chargés (« Charger plus » pour en regrouper
  davantage).
- Mise à jour **par-dessus la 1.5.0 sans désinstaller** (même
  signature, versionCode 8) : sources et favoris sont conservés.
  Confidentialité et permissions inchangées.

### Version 1.5.0 — chaînes Films/Séries + Internet Archive

- **Chaînes thématiques iptv-org** ajoutées à la fusion gratuite,
  en **direct** (pas de la VOD), catégories préfixées
  « Chaînes Films » et « Chaînes Séries » en gardant le groupe
  d'origine, dédupliquées par URL avec l'existant, échec non fatal
  comme les autres parties (778 et 474 entrées relevées le
  2026-12-19) :
  - `https://iptv-org.github.io/iptv/categories/movies.m3u`
  - `https://iptv-org.github.io/iptv/categories/series.m3u`
  Elles n'apparaissent pas dans les onglets Films/Séries VOD.
- **Catalogue Internet Archive** dans la source gratuite uniquement :
  « Internet Archive — films et séries classiques / domaine public »,
  via l'API publique archive.org sans clé ni compte
  (`advancedsearch.php`, collections `feature_films` — 30 717 films
  relevés le 2026-12-19 — et `classic_tv`). Onglet Films : groupe
  « Internet Archive • Films classiques » ; onglet Séries : groupe
  « Internet Archive • Séries classiques », à côté des films/séries
  du domaine public déjà présents.
- **Pagination bornée** : pages de 100 résultats, bouton
  « Charger plus Internet Archive (chargés / total) » ; jamais tout
  le catalogue en mémoire. **Recherche par titre** depuis la barre
  Films/Séries existante quand la source gratuite est active, tri
  derniers ajouts (date de publication archive.org) / année /
  A → Z / note moyenne et filtre année transmis à l'API quand ils
  sont choisis. Vignettes archive.org.
- **Lecture** : à l'ouverture d'un film, les métadonnées publiques
  de l'item (`metadata/{identifier}`) servent à choisir le meilleur
  fichier vidéo compatible (mp4 h.264 de préférence, dérivés
  `_512kb`/ogv et bandes-annonces écartés) lu dans le lecteur
  intégré ; film en plusieurs parties = choix des parties. Série
  classique : épisodes = fichiers vidéo de l'item, onglets
  Saison 1/2/… quand les noms les indiquent (« S01E02 », dossier
  « Season 1 »), sinon « Sans saison » — aucun regroupement inventé.
  Item sans fichier jouable = message français clair. Favori par
  appui long et récents comme les autres éléments.
- **Échec API non fatal** : si archive.org ne répond pas, le reste
  de la source gratuite reste affiché avec un message ; un
  changement de recherche/tri/année réessaie. **Séparation stricte**
  inchangée : Internet Archive n'est jamais chargé pour une source
  personnelle, et basculer de source vide catalogue, pages et cache
  Archive. Confidentialité : réseau uniquement vers iptv-org,
  archive.org et les flux ouverts pour cette partie ; aucune
  pub/tracking/backend, permissions inchangées, données locales
  chiffrées.
- **Limites honnêtes** : catalogue surtout anglophone et classique,
  qualité et disponibilité variables selon les items, certains
  items sans fichier jouable ; aucun contenu payant, aucun
  contournement. Les services gratuits type Pluto TV/Rakuten/Arte/
  Auvio n'ont pas de flux public intégrable et restent dans leurs
  applications.
- Mise à jour **par-dessus la 1.4.0 sans désinstaller** (même
  signature, versionCode 7) : sources et favoris sont conservés.
  Onglets Saison, clic, mémoire en flux, replay et filtres inchangés.

### Version 1.4.0 — saisons et épisodes

- **Sous-onglets de saisons** à l'ouverture d'une série :
  « Saison 1 », « Saison 2 », … en rangée horizontale défilante,
  saison sélectionnée en évidence (fond orange, focus télécommande
  entouré), et en dessous **uniquement les épisodes de cette
  saison**, triés par numéro, libellés « E01 — Titre », avec durée
  et date quand la source les fournit. Le résumé indique le nombre
  de saisons, le total d'épisodes et le compteur de la saison
  affichée.
- **Beaucoup de saisons** (plus de 8) : un sélecteur
  « Choisir une saison » s'ajoute au-dessus des onglets pour sauter
  directement à une saison ; onglets et sélecteur restent
  synchronisés dans les deux sens.
- **Saison par défaut** : celle du dernier épisode regardé de la
  série (d'après les récents locaux), sinon Saison 1. Saison 0
  affichée « Spéciaux », épisodes sans saison regroupés sous
  « Sans saison », série à une seule saison sans onglets inutiles
  (simple libellé), aucun épisode = message français clair.
- **Lecture et retour** : toucher un épisode le lance immédiatement
  (zapping du lecteur limité à la saison affichée) ; le dialogue
  reste ouvert sous le lecteur, donc le retour retrouve la même
  série, la même saison et la même position de défilement. Favori
  par appui long sur un épisode, comme sur les autres listes.
- **Sources** : séries Xtream (saison, numéro, titre, durée et date
  lus en flux depuis `get_series_info` quand le fournisseur les
  donne) et séries M3U déjà regroupées par titre (saison/épisode
  déduits du nom « Titre S01E02 » ou « Titre 1x02 »), même écran.
  Navigation tactile et télécommande/Android TV : onglets
  focusables, ordre sélecteur → onglets → épisodes.
- Mise à jour **par-dessus la 1.3.0 sans désinstaller** (même
  signature, versionCode 6) : sources et favoris sont conservés.
  Source gratuite séparée, correctifs clic/mémoire, replay et
  filtres inchangés ; confidentialité et permissions inchangées.

### Version 1.3.0 — Source gratuite Donbonbon

- **Bouton « Source gratuite Donbonbon »** sur l'écran sans source et
  dans « Mes sources » : un toucher ajoute/active la source gratuite,
  sans saisie, sans compte, sans identifiant. Id stable : aucun
  doublon si elle existe déjà (réactivation), favoris conservés même
  après suppression puis ré-ajout.
- **Une seule source fusionnée « Gratuit Donbonbon »**, relue à chaque
  chargement depuis les playlists publiques amont (donc auto-mise à
  jour quand ces projets évoluent), dédupliquée par URL de flux,
  catégories préfixées lisibles en gardant le groupe d'origine :
  - Belgique (iptv-org) :
    `https://iptv-org.github.io/iptv/countries/be.m3u`
  - France (iptv-org) :
    `https://iptv-org.github.io/iptv/countries/fr.m3u`
  - Animation (iptv-org, accessible par catégorie/recherche) :
    `https://iptv-org.github.io/iptv/categories/animation.m3u`
  - Monde (Free-TV) :
    `https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8`
  - Films gratuits (domaine public, onglet Films) :
    `https://raw.githubusercontent.com/onlinem3u/publicdomainm3u/main/movies.m3u`
  - Séries gratuites (domaine public, onglet Séries) :
    `https://raw.githubusercontent.com/onlinem3u/publicdomainm3u/main/series.m3u`
- **Séparation stricte gratuit / personnel** : la source gratuite est
  une source distincte. Source personnelle active = uniquement son
  catalogue ; « Gratuit Donbonbon » active = uniquement le catalogue
  gratuit. Basculer remplace entièrement chaînes/films/séries/replay
  affichés (catalogue vidé immédiatement, recherche effacée, nom de
  la source active affiché en titre) ; favoris/récents ne sont
  résolus que contre le catalogue de la source active et n'injectent
  jamais l'autre catalogue. Le bouton n'écrase ni ne désactive
  définitivement les sources personnelles : retour en un geste par
  « Mes sources ».
- **Robustesse** : chargement en flux borné playlist par playlist ;
  échec d'une playlist amont **non fatal** (les autres s'affichent,
  message français nommant la partie indisponible) ; guide EPG depuis
  l'en-tête M3U (`#EXTM3U x-tvg-url`) quand présent, échec EPG non
  fatal comme avant.
- **Limites honnêtes** (affichées dans l'app) : « Chaînes et contenus
  gratuits publics (iptv-org, Free-TV, domaine public). Certaines
  chaînes peuvent être géo-bloquées ou indisponibles. Aucun contenu
  payant. » Pas d'animés récents sous licence (ils restent dans leurs
  applications officielles), pas de contournement DRM/géo-blocage.
  Confidentialité inchangée : aucune pub/tracking/backend, réseau
  uniquement vers ces playlists publiques et les flux ouverts,
  données locales chiffrées, permissions inchangées.
- Mise à jour **par-dessus la 1.2.0 sans désinstaller** (même
  signature, versionCode 5) : sources et favoris sont conservés.
  Correctifs clic, mémoire, replay et filtres inchangés.

### Version 1.2.0 — filtres Films et Séries

- **Tri Films/Séries**, par défaut **Derniers ajouts** : dates fournisseur
  Xtream lues quand elles existent (films `added`, séries
  `last_modified`, variantes raisonnables), éléments sans date après
  ceux datés. Autres tris : **Année récente**, **Année ancienne**,
  **A → Z**, **Note** (quand le fournisseur la donne). Choix mémorisé
  localement, séparément pour Films et Séries.
- **Filtre année** : toutes les années, années présentes du catalogue
  en ordre décroissant, et « Sans année » quand pertinent. Année lue
  depuis `year` / `releaseDate` / `releasedate` / `release_date`, sinon
  extraite du titre (ex. « Titre (2024) »). Année, date d'ajout courte
  et note affichées dans la ligne quand connues.
- **Recherche Films/Séries sur tout le catalogue** : libellé adapté à
  l'onglet, bouton Effacer, insensible aux accents et à la casse,
  plusieurs mots, combinable avec catégorie + année + tri, compteur de
  résultats et pagination de 500. Pour Xtream, le catalogue complet
  borné (films 60 000, séries 20 000, lecture JSON en flux) est chargé
  une fois à l'ouverture de l'onglet ou au premier usage
  recherche/filtre, puis réutilisé depuis le cache mémoire sans
  rechargement à chaque frappe.
- **Sans date ni année du fournisseur** : rien n'est inventé. En M3U,
  « Derniers ajouts » présente les dernières entrées de la playlist en
  premier ; en Xtream sans date, l'ordre du fournisseur est conservé
  après les éléments datés. Sans année, l'élément reste visible sous
  « Toutes » et « Sans année », en fin de tri par année.
- Mise à jour **par-dessus la 1.1.1 sans désinstaller** (même
  signature, versionCode 4) : sources et favoris sont conservés.
  Correctifs clic 1.1.1 et mémoire 1.1.0 inchangés.

### Version 1.1.1 — correctif du clic sur les listes

- **Correctif du bug 1.1.0 « je clique, rien ne se passe »** : l'étoile
  favori, focusable et cliquable dans chaque ligne de la liste,
  empêchait le clic de ligne (`onItemClick`) de se déclencher, sur les
  chaînes, les films et les séries. Désormais aucun descendant de
  ligne n'est focusable/cliquable (`FOCUS_BLOCK_DESCENDANTS`), l'étoile
  n'est qu'un indicateur (favori par **appui long** sur la ligne), et
  toute la ligne a un écouteur de clic explicite en plus du clic
  D-pad/télécommande, avec protection anti-double-ouverture.
- **Retour visible immédiat** : « Ouverture de … » au clic, spinner +
  titre dans le lecteur jusqu'à lecture ou erreur ; lien de lecture
  vide/invalide = dialogue d'erreur clair au lieu d'un silence.
- Écran d'erreur du lecteur : **code technique** ajouté (sans URL ni
  identifiant) pour le diagnostic ; repli `.m3u8` → `.ts` conservé.
- Mise à jour **par-dessus la 1.1.0 sans désinstaller** (même
  signature, versionCode 3) : sources et favoris sont conservés.

### Version 1.1.0 — correctif mémoire et optimisations

- **Correctif du crash 1.0.0** (`OutOfMemoryError` sur gros guide EPG) :
  plus rien de volumineux n'est chargé entièrement en mémoire. EPG
  XMLTV parsé **en flux**, uniquement pour les `tvg-id` des chaînes
  chargées, en ne conservant que programme en cours + suivant +
  programmes passés récents bornés (7 jours, plafonds explicites) ;
  gzip (`.gz` / `Content-Encoding`) géré. Playlist M3U parsée ligne
  par ligne en flux, plafonnée. Réponses Xtream JSON lues en flux,
  objet par objet, plafonnées. **Tout échec EPG est non fatal** : les
  chaînes restent utilisables, message en français. Les chaînes
  s'affichent avant le chargement du guide.
- **Chargement paresseux** : au démarrage, direct + catégories seulement ;
  films et séries Xtream se chargent à la demande, par catégorie,
  quand on ouvre leur onglet.
- **Listes fluides sur gros catalogues** : rendu borné par pages de 500
  (bouton « Afficher plus »), recherche locale débouncée sans recharger
  la source, logos téléchargés bornés (1 Mio), décodés réduits à la
  taille d'affichage et mis en cache, favoris/index en mémoire.
- Mise à jour **par-dessus la 1.0.0 sans désinstaller** (même signature,
  versionCode supérieur) : sources et favoris sont conservés.

### Limites connues

- **Replay, films et séries dépendent du fournisseur** : si la source ne
  propose pas d'archive, de catalogue VOD/séries ou de
  `get_simple_data_table`, l'app l'indique clairement. L'heure de début
  timeshift est formatée dans le fuseau de l'appareil, comme la plupart
  des lecteurs Xtream ; un fournisseur réglé sur un autre fuseau peut
  décaler le replay.
- Pas d'enregistrement.
- Certains formats/codecs ne sont pas lus par Android selon l'appareil
  (par exemple certains fichiers `.mkv`) : l'app affiche alors un message clair.
- La lecture dépend du serveur de l'utilisateur (disponibilité, débit,
  nombre de connexions simultanées de son abonnement).
- Une très grosse playlist collée en texte est stockée localement chiffrée ;
  pour les grosses playlists, préférer l'adresse (URL) de la playlist.
- Installation et lecture réelles à confirmer sur l'appareil de l'utilisateur
  (aucun émulateur n'était praticable dans l'environnement de construction).

## Confidentialité : qui a accès à l'app et aux données saisies ?

**Personne d'autre.** En détail :

- **Aucun backend à nous, aucun compte, aucune publicité, aucun analytics,
  aucun tracking, aucun SDK tiers de collecte.** Les seules bibliothèques
  embarquées sont AndroidX/Media3 (lecteur vidéo) et leurs dépendances
  techniques (Guava, Kotlin stdlib…), qui ne collectent rien pour nous.
- **Données saisies uniquement en local sur l'appareil** : sources,
  identifiants Xtream, favoris et récents. Les sources et identifiants sont
  stockés **chiffrés (AES-GCM, clé dans Android Keystore)** ; les favoris et
  récents aussi, et ils ne contiennent pas d'URL en clair (clé hachée).
  Les identifiants ne sont **jamais affichés après saisie et jamais
  journalisés** (aucun log d'URL de flux ou d'API).
- **`android:allowBackup="false"`** : les données de l'app sont exclues des
  sauvegardes Android, pour éviter leur extraction via une sauvegarde.
- **Réseau vers les serveurs choisis par l'utilisateur** :
  playlist M3U, serveur Xtream, guide EPG, logos des chaînes et flux vidéo,
  plus les playlists publiques de la source gratuite quand elle est activée,
  et depuis la 1.6.1 l'API publique GitHub (`api.github.com`, simple GET
  sans compte ni donnée envoyée, au plus une fois par jour ou sur demande)
  pour vérifier les mises à jour, puis le téléchargement de l'APK de la
  release si l'utilisateur touche « Mettre à jour ». GitHub voit alors
  l'adresse IP de l'appareil, comme tout site contacté.
- Ce fournisseur voit forcément **l'adresse IP** de l'appareil et, pour
  Xtream, **les identifiants envoyés à son propre serveur** pour se
  connecter — c'est le fonctionnement normal de tout lecteur IPTV.
  Aucun autre destinataire.
- **Avertissement http** : si le serveur Xtream ou la playlist est en
  `http://` (sans « s »), les identifiants transitent **sans chiffrement**
  vers ce serveur. L'app avertit dans ce cas ; préférez l'adresse
  `https://` quand le fournisseur la propose. Les sources http légitimes
  restent utilisables (beaucoup de fournisseurs ne proposent que du http).
- Les services de base du système Android/Google de l'appareil (Play
  Protect, mises à jour système…) ne font pas partie de l'application et
  ne reçoivent aucune donnée saisie dans l'app.

### Permissions (minimales et justifiées)

| Permission | Pourquoi |
|---|---|
| `INTERNET` | Joindre les serveurs choisis par l'utilisateur : playlist, Xtream, EPG, logos, flux vidéo. |
| `ACCESS_NETWORK_STATE` | Media3/ExoPlayer s'en sert pour réagir aux changements de connexion pendant la lecture. |
| `REQUEST_INSTALL_PACKAGES` | (1.6.1) Ouvrir l'installeur Android pour la mise à jour téléchargée depuis GitHub, uniquement après « Mettre à jour » et avec la confirmation Android. |

Aucune autre permission : pas de contacts, pas de localisation, pas de
stockage partagé (le fichier M3U local est choisi via le sélecteur système),
pas de micro/caméra, pas de notifications.

## Installation de l'APK (sideload)

1. Transférer `donbonbon-tv.apk` sur l'appareil (téléphone, tablette ou box Android TV).
2. Ouvrir le fichier APK depuis le gestionnaire de fichiers ou le navigateur.
3. Android demandera d'**autoriser l'installation depuis cette source**
   (navigateur/fichiers) : accepter pour cette installation.
4. **Play Protect** peut afficher un avertissement parce que l'app ne vient
   pas du Play Store : c'est normal pour un APK installé manuellement.
   Vérifier que le fichier vient bien de la personne qui vous l'a transmis,
   puis choisir « Installer quand même » si proposé.
5. Au premier lancement, choisir **Playlist M3U** ou **Xtream Codes** et
   saisir sa propre source légale.

## Transmettre l'application à d'autres personnes

- Envoyer **uniquement le fichier `donbonbon-tv.apk`**.
- Chaque personne installe l'APK puis saisit **sa propre source légale**
  (sa playlist ou son accès Xtream) sur son appareil.
- **Ne jamais partager ses identifiants Xtream ni sa playlist personnelle**
  avec l'application : ils ne sont pas dans l'APK, et ils doivent rester
  privés. L'APK transmis ne contient aucune donnée de l'expéditeur.
- Les mises à jour futures devront être signées avec la même clé (voir
  ci-dessous) pour s'installer par-dessus cette version sans désinstaller.

## Signature

- APK **release signé** (schémas v2 et v3), installable par sideload.
- La clé de signature dédiée et son mot de passe sont conservés **hors APK**,
  dans `signing/` (permissions restrictives `700`/`600`) :
  `signing/donbonbon-tv-release.keystore` + `signing/signing.properties`.
- **À sauvegarder précieusement** (copie hors de cet ordinateur) : sans
  cette clé, impossible de publier une mise à jour qui s'installe par-dessus
  la version actuelle ; il faudrait désinstaller puis réinstaller.
- Ne jamais joindre la clé ni le mot de passe à l'APK transmis.

## Construction (rebuild)

### Versions d'outils utilisées

- Temurin JDK **17.0.21.1+2**
- Android SDK **platform 35** (`platform-35_r02`), **build-tools 35.0.0**
  (aapt2, d8, zipalign, apksigner), command-line tools 11076708 (apkanalyzer)
- Gradle **8.9** + Android Gradle Plugin **8.7.3** (projet Gradle fourni)
- Media3 **1.5.1** (exoplayer, exoplayer-hls, ui), AndroidX épinglés dans
  `scripts/build-apk.sh` / `app/build.gradle`
- Outils installés sous `~/workspace/tools/` (JDK, Gradle, SDK Android)

### Méthode utilisée pour cet APK : script sans Gradle

Dans l'environnement de construction initial, les connexions TCP directes
depuis Java étaient bloquées par la politique réseau (seuls curl/Python
passaient par le proxy) : Gradle ne pouvait donc pas télécharger ses
dépendances. L'APK livré a été construit par `scripts/build-apk.sh`, qui
télécharge les mêmes dépendances AndroidX/Media3 avec curl, puis enchaîne
les outils officiels du SDK : aapt2 → javac → d8 → zipalign → apksigner.

```bash
export JAVA_HOME=~/workspace/tools/jdk-17.0.21.1+2
export ANDROID_HOME=~/workspace/tools/android-sdk
./scripts/build-apk.sh
# APK signé : build/manual/donbonbon-tv.apk
```

### Méthode standard : Gradle / Android Studio

Dans un environnement réseau normal, le projet s'ouvre dans Android Studio
ou se construit avec Gradle :

```bash
export JAVA_HOME=<jdk-17>
export ANDROID_HOME=<sdk-android>
gradle --no-daemon assembleRelease
# APK signé : app/build/outputs/apk/release/app-release.apk
```

La signature release lit `signing/signing.properties` (voir ci-dessus).
Note : le code est en Java natif (pas de Kotlin) pour tenir dans la RAM
limitée de l'environnement de construction initial ; l'interface est
construite en vues Android natives, sans Compose.

### Tests

Tests logiques hors Android (parseur M3U, construction d'URL Xtream,
données 100 % factices, aucun identifiant réel) :

```bash
./run-tests.sh
```

Vérifications effectuées sur l'APK livré : build release réussi,
`apksigner verify` (v2/v3), `aapt2 dump badging/permissions`,
`apkanalyzer` (package, version, min/target SDK), taille et SHA-256 relevés,
recherche d'URL codées en dur dans le code de l'app.
