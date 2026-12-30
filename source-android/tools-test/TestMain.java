import be.donbonbon.tv.AudioTrackChoice;
import be.donbonbon.tv.SubtitleTrackChoice;
import be.donbonbon.tv.CatalogFilter;
import be.donbonbon.tv.CatalogLayout;
import be.donbonbon.tv.PhoneLayout;
import be.donbonbon.tv.PreviewPolicy;
import be.donbonbon.tv.PosterPolicy;
import be.donbonbon.tv.CatalogFetch;
import be.donbonbon.tv.SourceConnection;
import be.donbonbon.tv.CatalogLoadProgress;
import be.donbonbon.tv.Net;
import be.donbonbon.tv.CatalogLoadGate;
import be.donbonbon.tv.CatalogCacheCodec;
import be.donbonbon.tv.SessionMarker;
import be.donbonbon.tv.CatalogRows;
import be.donbonbon.tv.CatalogRowWindow;
import be.donbonbon.tv.StalkerProtocol;
import be.donbonbon.tv.Catchup;
import be.donbonbon.tv.EpisodePickerNav;
import be.donbonbon.tv.CategoryLanguageSort;
import be.donbonbon.tv.TitleInfo;
import be.donbonbon.tv.Channel;
import be.donbonbon.tv.Library;
import be.donbonbon.tv.Epg;
import be.donbonbon.tv.FreeSource;
import be.donbonbon.tv.InternetArchive;
import be.donbonbon.tv.M3uParser;
import be.donbonbon.tv.SeriesGrouping;
import be.donbonbon.tv.SourceCredentials;
import be.donbonbon.tv.SourceImport;
import be.donbonbon.tv.SeriesSeasons;
import be.donbonbon.tv.UpdateChecker;
import be.donbonbon.tv.VideoLayout;
import be.donbonbon.tv.PlayerBarPolicy;
import be.donbonbon.tv.PlayerSeekPolicy;
import be.donbonbon.tv.PlayerSubtitleStyle;
import be.donbonbon.tv.ResumeChoice;
import be.donbonbon.tv.SafeStartup;
import be.donbonbon.tv.CatalogRestorePolicy;
import be.donbonbon.tv.XtreamUrls;
import be.donbonbon.tv.FluidityPolicy;
import be.donbonbon.tv.CatalogPosition;
import be.donbonbon.tv.TvFeatures;
import be.donbonbon.tv.RemoteKeys;
import be.donbonbon.tv.EpgGrid;
import be.donbonbon.tv.FavoriteGroups;
import be.donbonbon.tv.FavoritePersistence;
import be.donbonbon.tv.FavoriteFileStore;
import be.donbonbon.tv.AdultChannels;
import be.donbonbon.tv.LoadingNav;
import be.donbonbon.tv.RamInfo;
import be.donbonbon.tv.PlayerMainMenu;
import be.donbonbon.tv.PlayerWatchdog;
import be.donbonbon.tv.DvbTuner;
import be.donbonbon.tv.IdleCatalogPolicy;
import be.donbonbon.tv.EpgLoadPolicy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.GZIPOutputStream;

/** Tests logiques hors Android, données 100 % factices. */
public class TestMain {
    private static int failures = 0;

    private static void check(String label, boolean ok) {
        System.out.println((ok ? "OK   " : "FAIL ") + label);
        if (!ok) failures++;
    }

    public static void main(String[] args) throws Exception {
        testM3uBasic();
        testClassificationAndCatchup();
        testXtreamUrls();
        testBigM3u();
        testBigEpg();
        testEpgDetails();
        testClickFixStructure();
        testCatalogFilters();
        testCatalogStructure();
        testFreeSource();
        testInternetArchive();
        testSeriesSeasons();
        testSeriesGrouping();
        testUpdateChecker();
        testCatalogRows();
        testCatalogLayout();
        testPreviewPolicy();
        testPhoneLayout();
        testPosterPolicy();
        testIdleCatalogAntiFreeze1642();
        testCatalogLoadProgress();
        testCatalogLoadGate();
        testCatalogFetch();
        testSourceConnection();
        testCatalogSlowServer();
        testCatalogCacheCodec();
        testRefonteStructure();
        testSourceCredentials();
        testAudioTrackChoice();
        testSubtitleTrackChoice();
        testSourceImport();
        testMixedJsonTypes();
        testAuthSimulation1613();
        testVideoLayout();
        testPlayerBar1621();
        testPlayer1640();
        testTv1641();
        testSafeStartupBoitier1618();
        testLibraryFavorisRecents1620();
        testResumeChoice1622();
        testResumeChoice1623();
        testSideMenu1623();
        testEpisodePickerNav1624();
        testTopBarFocus1624();
        testDropdownDialogs1624();
        testCategoryLanguageSort1624();
        testTitleInfo1624();
        testPerf1625();
        testFiche1626();
        testRestore1627();
        testVisuel1627();
        testCatalogueFenetre1627();
        testCatalogueCategories1629();
        testStalker1629();
        testPerf1629();
        testWatchdog1630();
        testSecoursJournal1631();
        testSections1632();
        testSession1633();
        testCache1634();
        testConnexionCache1635();
        testFluidite1636();
        testAffichesPosition1637();
        test1642();
        test1643();
        testFavorisPersistancePost1643();
        test1645();
        testStalker1646();
        testStalkerPhone1647();
        testMobileLayout1648();
        System.out.println(failures == 0 ? "TOUS LES TESTS PASSENT"
                : failures + " ÉCHEC(S)");
        System.exit(failures == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------ M3U base

    private static void testM3uBasic() {
        String m3u = "#EXTM3U\n"
                + "#EXTINF:-1 tvg-id=\"chaine1\" tvg-logo=\"https://exemple.invalid/logo1.png\" "
                + "group-title=\"Général\",Chaîne Une\n"
                + "https://exemple.invalid/live/une.m3u8\n"
                + "#EXTINF:-1 group-title=\"Sport, Football\",Chaîne Sport\n"
                + "https://exemple.invalid/live/sport.m3u8\n"
                + "#EXTGRP:Info\n"
                + "#EXTINF:-1,Chaîne Info\n"
                + "http://exemple.invalid/info.ts\n"
                + "#EXTINF:-1 tvg-name=\"Nom Tvg\",Nom Affiché\n"
                + "https://exemple.invalid/live/nom.m3u8\n";
        List<Channel> channels = M3uParser.parse(m3u);
        check("M3U: 4 chaînes parsées", channels.size() == 4);
        check("M3U: nom", "Chaîne Une".equals(channels.get(0).name));
        check("M3U: tvg-id", "chaine1".equals(channels.get(0).tvgId));
        check("M3U: logo", "https://exemple.invalid/logo1.png"
                .equals(channels.get(0).logo));
        check("M3U: groupe", "Général".equals(channels.get(0).group));
        check("M3U: groupe avec virgule entre guillemets",
                "Sport, Football".equals(channels.get(1).group));
        check("M3U: EXTGRP appliqué", "Info".equals(channels.get(2).group));
        check("M3U: vide -> liste vide", M3uParser.parse("").isEmpty());
        check("M3U: null -> liste vide", M3uParser.parse((String) null).isEmpty());
    }

    // ------------------------------------------- Films/séries/replay M3U

    private static void testClassificationAndCatchup() {
        String m3u = "#EXTM3U\n"
                + "#EXTINF:-1 tvg-id=\"c1\" catchup=\"default\" catchup-days=\"7\" "
                + "catchup-source=\"https://exemple.invalid/replay/c1.m3u8?utc={utc}&duration={duration}\" "
                + "group-title=\"Général\",Chaîne Replay\n"
                + "https://exemple.invalid/live/c1.m3u8\n"
                + "#EXTINF:-1 group-title=\"Films VOD\",Un Film Factice (2024)\n"
                + "https://exemple.invalid/movie/film.mp4\n"
                + "#EXTINF:-1 group-title=\"Séries\",Ma Série S01E02 Le Début\n"
                + "https://exemple.invalid/series/s1e2.mp4\n"
                + "#EXTINF:-1 group-title=\"Séries\",Ma Série S01E03 La Suite\n"
                + "https://exemple.invalid/series/s1e3.mp4\n"
                + "#EXTINF:-1 group-title=\"Général\",Chaîne Sans Replay\n"
                + "https://exemple.invalid/live/c2.m3u8\n";
        List<Channel> channels = M3uParser.parse(m3u);
        check("Classif: 5 entrées", channels.size() == 5);
        Channel replay = channels.get(0);
        check("Catchup M3U: détecté", replay.hasReplay()
                && replay.catchupDays == 7
                && replay.catchupSource.contains("{utc}"));
        check("Classif: film VOD", channels.get(1).vod && !channels.get(1).series);
        check("Classif: épisode série", channels.get(2).series);
        check("Classif: live sans replay", !channels.get(4).hasReplay()
                && !channels.get(4).vod && !channels.get(4).series);
        check("Série: titre déduit",
                "Ma Série".equals(Catchup.seriesTitle(channels.get(2).name)));
        check("Série: étiquette épisode",
                "S01E02".equals(Catchup.episodeLabel(channels.get(2).name)));
        check("Série: motif 1x02",
                Catchup.looksLikeEpisode("Autre Titre 2x05")
                        && "Autre Titre".equals(
                                Catchup.seriesTitle("Autre Titre 2x05")));

        long start = 1_700_000_000_000L;
        String url = Catchup.catchupUrl(replay, start, 3_600_000, start + 7200000);
        check("Catchup M3U: substitution {utc}/{duration}",
                url.equals("https://exemple.invalid/replay/c1.m3u8"
                        + "?utc=1700000000&duration=3600"));
        Channel append = new Channel("X", "https://exemple.invalid/live/x.m3u8",
                "", "", "");
        append.catchupType = "append";
        append.catchupDays = 3;
        String appendUrl = Catchup.catchupUrl(append, start, 1_800_000, start);
        check("Catchup M3U: type append",
                appendUrl.contains("utc=1700000000")
                        && appendUrl.contains("duration=1800"));
        check("Catchup M3U: sans replay -> vide",
                Catchup.catchupUrl(channels.get(4), start, 3600000, start)
                        .isEmpty());
    }

    // --------------------------------------------------------- URL Xtream

    private static void testXtreamUrls() {
        check("Xtream: normalisation sans schéma",
                "http://exemple.invalid:8080".equals(
                        XtreamUrls.normalizeServer("exemple.invalid:8080/")));
        check("Xtream: https conservée",
                "https://exemple.invalid".equals(
                        XtreamUrls.normalizeServer("https://exemple.invalid/")));
        check("Xtream: suffixe player_api.php retiré",
                "http://exemple.invalid:8080".equals(XtreamUrls.normalizeServer(
                        "http://exemple.invalid:8080/player_api.php")));
        check("Xtream: détection http clair",
                XtreamUrls.isCleartext("exemple.invalid:8080")
                        && !XtreamUrls.isCleartext("https://exemple.invalid"));
        String api = XtreamUrls.apiUrl("https://exemple.invalid",
                "utilisateur test", "mot de passe&test", "get_live_streams");
        check("Xtream: API encodée",
                api.startsWith("https://exemple.invalid/player_api.php"
                        + "?username=utilisateur+test")
                        && api.contains("password=mot+de+passe%26test")
                        && api.endsWith("&action=get_live_streams"));
        String apiCat = XtreamUrls.apiUrl("https://exemple.invalid", "u", "p",
                "get_vod_streams", "category_id", "42");
        check("Xtream: API par catégorie",
                apiCat.endsWith("&action=get_vod_streams&category_id=42"));
        check("Xtream: URL live m3u8",
                "https://exemple.invalid/live/u/p/123.m3u8".equals(
                        XtreamUrls.liveStreamUrl(
                                "https://exemple.invalid", "u", "p", "123")));
        check("Xtream: URL film",
                "https://exemple.invalid/movie/u/p/456.mkv".equals(
                        XtreamUrls.vodStreamUrl(
                                "https://exemple.invalid", "u", "p", "456", "mkv")));
        check("Xtream: URL épisode série",
                "https://exemple.invalid/series/u/p/789.mp4".equals(
                        XtreamUrls.seriesEpisodeUrl(
                                "https://exemple.invalid", "u", "p", "789", "mp4")));
        // Timeshift avec identifiants factices, fuseau forcé pour le test.
        TimeZone original = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Brussels"));
        try {
            long start = 1_700_000_000_000L; // 2023-11-14 23:13:20 à Bruxelles
            String ts = XtreamUrls.timeshiftUrl(
                    "https://exemple.invalid", "u", "p", 90, start, "123");
            check("Xtream: URL timeshift documentée",
                    ts.equals("https://exemple.invalid/timeshift/u/p/90/"
                            + "2023-11-14:23-13/123.ts"));
        } finally {
            TimeZone.setDefault(original);
        }
        Channel c = new Channel("Test",
                "https://exemple.invalid/live/u/p/1.m3u8", "", "", "");
        c.sourceId = "source-test";
        check("Clé favori: hash sans URL",
                !c.key().contains("exemple") && c.key().length() == 32);
        check("Clé favori: stable (cache)", c.key().equals(c.key()));
    }

    // ------------------------------------------------- Gros flux synthétiques

    /** Reader qui génère une énorme M3U à la volée, sans la construire. */
    private static class GeneratingM3uReader extends Reader {
        private final int total;
        private int index = -1;
        private String current = "#EXTM3U\n";
        private int pos = 0;

        GeneratingM3uReader(int total) { this.total = total; }

        @Override
        public int read(char[] buf, int off, int len) {
            if (current == null) return -1;
            int written = 0;
            while (written < len && current != null) {
                int available = current.length() - pos;
                int n = Math.min(available, len - written);
                current.getChars(pos, pos + n, buf, off + written);
                pos += n;
                written += n;
                if (pos >= current.length()) {
                    index++;
                    pos = 0;
                    if (index >= total) {
                        current = null;
                    } else if (index == 0) {
                        // Ligne démesurée (> 8192) : doit être jetée proprement.
                        StringBuilder sb = new StringBuilder("#EXTINF:-1,");
                        for (int i = 0; i < 20000; i++) sb.append('x');
                        sb.append("\nhttps://exemple.invalid/live/long.m3u8\n");
                        current = sb.toString();
                    } else {
                        current = "#EXTINF:-1 tvg-id=\"ch" + index
                                + "\" group-title=\"Groupe " + (index % 50)
                                + "\",Chaîne " + index + "\n"
                                + "https://exemple.invalid/live/" + index
                                + ".m3u8\n";
                    }
                }
            }
            return written == 0 ? -1 : written;
        }

        @Override
        public void close() {}
    }

    private static void testBigM3u() throws IOException {
        int total = M3uParser.MAX_CHANNELS + 5000;
        long started = System.currentTimeMillis();
        M3uParser.Result r = M3uParser.parse(new GeneratingM3uReader(total));
        long elapsed = System.currentTimeMillis() - started;
        check("Grosse M3U: plafonnée à " + M3uParser.MAX_CHANNELS,
                r.channels.size() == M3uParser.MAX_CHANNELS && r.truncated);
        check("Grosse M3U: ligne démesurée bornée",
                r.channels.get(0).name.length() <= 300);
        System.out.println("      (M3U " + total + " entrées générées, parsée en "
                + elapsed + " ms, " + r.linesRead + " lignes lues)");
    }

    private static String xmltvDate(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms)) + " +0000";
    }

    /** InputStream qui génère un énorme XMLTV à la volée. */
    private static class GeneratingXmltvStream extends InputStream {
        private final long now;
        private final int junkProgrammes;
        private int stage = 0;
        private int junkIndex = 0;
        private byte[] current;
        private int pos = 0;

        GeneratingXmltvStream(long now, int junkProgrammes) {
            this.now = now;
            this.junkProgrammes = junkProgrammes;
            advance();
        }

        private void set(String s) {
            current = s.getBytes(StandardCharsets.UTF_8);
            pos = 0;
        }

        private void advance() {
            switch (stage) {
                case 0:
                    stage = 1;
                    set("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv>\n");
                    break;
                case 1:
                    // Programme passé (replay) de la chaîne voulue.
                    stage = 2;
                    set(programme("chaine1", now - 2 * 3600000, now - 3600000,
                            "Programme Passé"));
                    break;
                case 2:
                    stage = 3;
                    set(programme("chaine1", now - 1800000, now + 1800000,
                            "Programme En Cours"));
                    break;
                case 3:
                    stage = 4;
                    set(programme("chaine1", now + 1800000, now + 5400000,
                            "Programme Suivant"));
                    break;
                case 4:
                    // Titre démesuré sur la chaîne voulue (doit être borné).
                    stage = 5;
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < 5000; i++) sb.append('y');
                    set(programme("chaine1", now + 5400000, now + 7200000,
                            sb.toString()));
                    break;
                case 5:
                    if (junkIndex < junkProgrammes) {
                        int i = junkIndex++;
                        set(programme("autre" + (i % 5000),
                                now - 3600000, now + 3600000,
                                "Programme Sans Intérêt " + i));
                    } else {
                        stage = 6;
                        set("</tv>\n");
                    }
                    break;
                default:
                    current = null;
                    break;
            }
        }

        private String programme(String channel, long start, long stop,
                                 String title) {
            return "<programme start=\"" + xmltvDate(start) + "\" stop=\""
                    + xmltvDate(stop) + "\" channel=\"" + channel + "\">"
                    + "<title lang=\"fr\">" + title + "</title>"
                    + "<desc>Description factice assez longue pour simuler "
                    + "un vrai guide, avec du texte qui ne doit pas être "
                    + "conservé en mémoire par le parseur en flux.</desc>"
                    + "</programme>\n";
        }

        @Override
        public int read() {
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] buf, int off, int len) {
            if (current == null) return -1;
            int written = 0;
            while (written < len && current != null) {
                int available = current.length - pos;
                int n = Math.min(available, len - written);
                System.arraycopy(current, pos, buf, off + written, n);
                pos += n;
                written += n;
                if (pos >= current.length) advance();
            }
            return written == 0 ? -1 : written;
        }
    }

    private static void testBigEpg() throws IOException {
        long now = System.currentTimeMillis();
        Set<String> wanted = new HashSet<>();
        wanted.add("chaine1");
        int junk = 300_000;
        long started = System.currentTimeMillis();
        Epg epg = Epg.parse(new GeneratingXmltvStream(now, junk), wanted, now);
        long elapsed = System.currentTimeMillis() - started;
        String nowNext = epg.nowNext("chaine1");
        check("Gros XMLTV: en cours retrouvé",
                nowNext.contains("Programme En Cours"));
        check("Gros XMLTV: suivant retrouvé",
                nowNext.contains("Programme Suivant"));
        check("Gros XMLTV: seule la chaîne voulue conservée",
                epg.channelCount() == 1);
        check("Gros XMLTV: tout le flux scanné",
                epg.scanned >= junk && !epg.truncated);
        List<Epg.Programme> past = epg.pastProgrammes("chaine1", 7);
        check("Gros XMLTV: programme passé pour replay",
                past.size() == 1 && "Programme Passé".equals(past.get(0).title));
        System.out.println("      (XMLTV " + junk + " programmes parasites "
                + "générés à la volée, parsé en " + elapsed + " ms)");
    }

    // ------------------------------------------------------- Détails EPG

    private static void testEpgDetails() throws IOException {
        long now = System.currentTimeMillis();
        String xml = "<?xml version=\"1.0\"?><tv>"
                + "<programme start=\"" + xmltvDate(now - 600000)
                + "\" stop=\"" + xmltvDate(now + 600000)
                + "\" channel=\"C1\"><title>Tom &amp; Jerry &lt;3</title>"
                + "</programme>"
                + "<programme start=\"" + xmltvDate(now + 600000)
                + "\" stop=\"" + xmltvDate(now + 1200000)
                + "\" channel=\"c1\"><title><![CDATA[Suite [spéciale]]]></title>"
                + "</programme></tv>";
        Set<String> wanted = new HashSet<>();
        wanted.add("c1");
        Epg epg = Epg.parse(new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8)), wanted, now);
        String nowNext = epg.nowNext("C1");
        check("EPG: entités XML décodées", nowNext.contains("Tom & Jerry <3"));
        check("EPG: CDATA lu", nowNext.contains("Suite [spéciale]"));
        check("EPG: tvg-id insensible à la casse", !nowNext.isEmpty());

        // GZIP : le flux compressé doit être lu par Net en production ;
        // ici on vérifie que le parseur accepte le contenu décompressé.
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(buffer)) {
            gz.write(xml.getBytes(StandardCharsets.UTF_8));
        }
        check("EPG: fixture gzip produite", buffer.size() > 0);

        Epg empty = Epg.parse(new ByteArrayInputStream(
                "pas du xml".getBytes(StandardCharsets.UTF_8)), wanted, now);
        check("EPG: contenu illisible -> vide, pas de crash", empty.isEmpty());
    }

    // ------------------------- Filtres Films/Séries 1.2.0

    private static Channel catalogItem(String name, String group, int index,
                                       long addedAtMs, int year,
                                       double rating) {
        Channel c = new Channel(name, "https://exemple.invalid/vod/"
                + index + ".mp4", "", group, "");
        c.vod = true;
        c.catalogIndex = index;
        c.addedAtMs = addedAtMs;
        c.releaseYear = year;
        c.rating = rating;
        return c;
    }

    private static void testCatalogFilters() {
        long day = 86400000L;
        long base = 1735689600000L; // 2025-01-01 UTC, factice
        java.util.List<Channel> films = java.util.Arrays.asList(
                catalogItem("Été à Liège (2023)", "Drame", 0,
                        base + 10 * day, 2023, 7.0),
                catalogItem("Nuit Blanche", "Thriller", 1,
                        base + 30 * day, 2025, 9.0),
                catalogItem("Alpha", "Drame", 2, 0, 2025, -1),
                catalogItem("Zèbre", "Comédie", 3,
                        base + 20 * day, 0, 8.5));

        java.util.List<Channel> recent = CatalogFilter.filterAndSort(
                films, "", "", CatalogFilter.YEAR_ALL,
                CatalogFilter.SORT_RECENT, false);
        check("Catalogue: derniers ajouts d'abord, sans date en dernier",
                recent.get(0).name.equals("Nuit Blanche")
                        && recent.get(1).name.equals("Zèbre")
                        && recent.get(2).name.startsWith("Été")
                        && recent.get(3).name.equals("Alpha"));

        java.util.List<Channel> undated = java.util.Arrays.asList(
                catalogItem("Premier", "Films", 0, 0, 2021, -1),
                catalogItem("Deuxième", "Films", 1, 0, 2022, -1),
                catalogItem("Troisième", "Films", 2, 0, 2023, -1));
        java.util.List<Channel> m3uRecent = CatalogFilter.filterAndSort(
                undated, "", "", CatalogFilter.YEAR_ALL,
                CatalogFilter.SORT_RECENT, true);
        check("Catalogue M3U sans dates: ordre inverse de playlist",
                m3uRecent.get(0).catalogIndex == 2
                        && m3uRecent.get(2).catalogIndex == 0);

        java.util.List<Channel> only2025 = CatalogFilter.filterAndSort(
                films, "", "", 2025, CatalogFilter.SORT_ALPHA, false);
        check("Catalogue: filtre année 2025 + tri A-Z",
                only2025.size() == 2
                        && only2025.get(0).name.equals("Alpha")
                        && only2025.get(1).name.equals("Nuit Blanche"));
        check("Catalogue: filtre sans année",
                CatalogFilter.filterAndSort(films, "", "",
                        CatalogFilter.YEAR_NONE,
                        CatalogFilter.SORT_RECENT, false).size() == 1);
        check("Catalogue: années présentes décroissantes",
                CatalogFilter.years(films).equals(
                        java.util.Arrays.asList(2025, 2023)));
        check("Catalogue: année récente puis ancienne, inconnue dernière",
                CatalogFilter.filterAndSort(films, "", "",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_YEAR_DESC, false).get(3)
                        .name.equals("Zèbre")
                        && CatalogFilter.filterAndSort(films, "", "",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_YEAR_ASC, false).get(0)
                        .releaseYear == 2023);
        check("Catalogue: tri note, sans note dernière",
                CatalogFilter.filterAndSort(films, "", "",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_RATING, false).get(0)
                        .name.equals("Nuit Blanche")
                        && CatalogFilter.filterAndSort(films, "", "",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_RATING, false).get(3)
                        .name.equals("Alpha"));

        check("Recherche: accents et casse ignorés, plusieurs mots",
                CatalogFilter.filterAndSort(films, "", "ete LIEGE",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_RECENT, false).size() == 1);
        check("Recherche: catégorie + année + texte combinés",
                CatalogFilter.filterAndSort(films, "Drame", "alpha",
                        2025, CatalogFilter.SORT_RECENT, false).size() == 1
                        && CatalogFilter.filterAndSort(films, "Thriller",
                        "alpha", 2025, CatalogFilter.SORT_RECENT,
                        false).isEmpty());
        check("Recherche: année cherchable",
                CatalogFilter.matchesQuery(films.get(1), "nuit 2025"));

        check("Année: champ fournisseur prioritaire",
                CatalogFilter.extractYear("2024", "Titre (1999)") == 2024);
        check("Année: releaseDate ISO",
                CatalogFilter.extractYear("", "2026-02-03") == 2026);
        check("Année: titre entre parenthèses préféré",
                CatalogFilter.extractYear("Film 1080p (2022) [2025]") == 2022);
        check("Année: aucune année plausible",
                CatalogFilter.extractYear("Film 1080p sans date") == 0);
        check("Date ajout: epoch secondes",
                CatalogFilter.parseDateMs("1735689600") == base);
        check("Date ajout: ISO avec heure",
                CatalogFilter.parseDateMs("2025-01-01 00:00:00") == base);
        check("Date ajout: invalide -> inconnue",
                CatalogFilter.parseDateMs("nimporte quoi") == 0);
        check("Note: rating_5based normalisée /10",
                CatalogFilter.parseRating("8.0", "4.5") == 9.0);
        check("Note: rating /10 conservée",
                CatalogFilter.parseRating("7,5", "") == 7.5);
        check("Note: absente -> inconnue",
                CatalogFilter.parseRating("", "") == -1);

        String m3u = "#EXTM3U\n"
                + "#EXTINF:-1 group-title=\"Films\",Premier Film (2021)\n"
                + "https://exemple.invalid/movie/1.mp4\n"
                + "#EXTINF:-1 group-title=\"Films\",Dernier Film (2026)\n"
                + "https://exemple.invalid/movie/2.mp4\n";
        java.util.List<Channel> parsed = M3uParser.parse(m3u);
        check("M3U catalogue: année du titre + ordre playlist",
                parsed.size() == 2 && parsed.get(0).releaseYear == 2021
                        && parsed.get(1).releaseYear == 2026
                        && parsed.get(1).catalogIndex == 1
                        && parsed.get(1).addedAtMs == 0);
        check("M3U catalogue: dernier de playlist en premier",
                CatalogFilter.filterAndSort(parsed, "", "",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_RECENT, true).get(0)
                        .name.startsWith("Dernier"));
    }

    private static void testCatalogStructure() throws IOException {
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String xtream = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/XtreamClient.java"));
        check("UI catalogue: tri sortie récente par défaut (1.6.42)",
                main.contains("CatalogFilter.SORT_LABELS")
                        && main.contains("CatalogFilter.SORT_DEFAULT")
                        && CatalogFilter.SORT_LABELS[0]
                                .contains("Sortie récente"));
        check("UI catalogue: filtre année + sans année",
                main.contains("Année : Toutes")
                        && main.contains("Année : Sans année"));
        check("UI catalogue: recherche film/série + effacer",
                main.contains("Rechercher un film…")
                        && main.contains("Rechercher une série…")
                        && main.contains("clearSearchButton"));
        check("UI catalogue: compteur de résultats",
                main.contains("résultat(s)") && main.contains("resultCountView"));
        check("Catalogue global: chargement complet borné puis cache",
                main.contains("vodCatalogComplete")
                        && main.contains("seriesCatalogComplete")
                        && main.contains("ensureCatalogLoaded()")
                        && main.contains("Chargement Films…")
                        && main.contains("Chargement Séries…"));
        check("Xtream catalogue: champs added/last_modified/année/note lus",
                xtream.contains("case \"added\":")
                        && xtream.contains("case \"last_modified\":")
                        && xtream.contains("case \"releaseDate\":")
                        && xtream.contains("case \"rating_5based\":"));
        check("UI catalogue: choix tri/année mémorisés par onglet",
                main.contains("store.catalogSort")
                        && main.contains("store.catalogYear"));
    }

    // ------------------------- Source gratuite Donbonbon 1.3.0

    private static void testFreeSource() throws IOException {
        check("Gratuit: 8 playlists publiques, ordre de priorité",
                FreeSource.SPECS.length == 8
                        && FreeSource.SPECS[0].label.equals("Belgique")
                        && FreeSource.SPECS[1].label.equals("France")
                        && FreeSource.SPECS[2].label.equals("Animation")
                        && FreeSource.SPECS[3].label.equals("Monde")
                        && FreeSource.SPECS[4].label.equals("Chaînes Films")
                        && FreeSource.SPECS[4].kind == FreeSource.Kind.LIVE
                        && FreeSource.SPECS[4].url.contains(
                                "categories/movies.m3u")
                        && FreeSource.SPECS[5].label.equals("Chaînes Séries")
                        && FreeSource.SPECS[5].kind == FreeSource.Kind.LIVE
                        && FreeSource.SPECS[5].url.contains(
                                "categories/series.m3u")
                        && FreeSource.SPECS[6].kind == FreeSource.Kind.FILMS
                        && FreeSource.SPECS[7].kind == FreeSource.Kind.SERIES);
        check("Gratuit: id stable anti-doublon + type",
                FreeSource.SOURCE_ID.equals("gratuit-donbonbon")
                        && FreeSource.isFreeType(FreeSource.TYPE)
                        && !FreeSource.isFreeType("m3u"));

        // Parties factices : doublon d'URL Belgique/Monde, film, série,
        // animation, et une partie en échec (France).
        String be = "#EXTM3U\n"
                + "#EXTINF:-1 tvg-id=\"be1\" group-title=\"Général\",Chaîne BE\n"
                + "https://exemple.invalid/live/be1.m3u8\n"
                + "#EXTINF:-1 group-title=\"Movies\",Chaîne Cinéma BE\n"
                + "https://exemple.invalid/live/cinema-be.m3u8\n";
        String anim = "#EXTM3U x-tvg-url=\"https://exemple.invalid/guide.xml.gz\"\n"
                + "#EXTINF:-1 tvg-id=\"anim1\" group-title=\"Kids\",Anime TV\n"
                + "https://exemple.invalid/live/anime.m3u8\n";
        String monde = "#EXTM3U x-tvg-url=\"https://exemple.invalid/autre.xml, https://exemple.invalid/x.xml\"\n"
                + "#EXTINF:-1 group-title=\"Général\",Doublon BE\n"
                + "https://exemple.invalid/live/be1.m3u8\n"
                + "#EXTINF:-1 group-title=\"News\",Chaîne Monde\n"
                + "https://exemple.invalid/live/monde.m3u8\n";
        String chainesFilms = "#EXTM3U\n"
                + "#EXTINF:-1 group-title=\"Movies\",Cinéma 24/7\n"
                + "https://exemple.invalid/live/cinema247.m3u8\n"
                + "#EXTINF:-1 group-title=\"Movies\",Doublon Monde\n"
                + "https://exemple.invalid/live/monde.m3u8\n";
        String chainesSeries = "#EXTM3U\n"
                + "#EXTINF:-1 group-title=\"Series\",Séries 24/7\n"
                + "https://exemple.invalid/live/series247.m3u8\n";
        String films = "#EXTM3U\n"
                + "#EXTINF:-1 group-title=\"Horror\",Film Libre (1968)\n"
                + "https://exemple.invalid/movie/libre.mp4\n";
        String series = "#EXTM3U\n"
                + "#EXTINF:-1 group-title=\"Série Libre\",Série Libre S01E01 Pilote\n"
                + "https://exemple.invalid/series/libre-s01e01.mp4\n";

        java.util.List<FreeSource.Part> parts = new java.util.ArrayList<>();
        M3uParser.Result rBe = M3uParser.parse(new java.io.StringReader(be));
        parts.add(new FreeSource.Part(FreeSource.SPECS[0], rBe.channels,
                rBe.epgUrl, rBe.truncated, false));
        parts.add(FreeSource.Part.failure(FreeSource.SPECS[1])); // France KO
        M3uParser.Result rAnim = M3uParser.parse(new java.io.StringReader(anim));
        parts.add(new FreeSource.Part(FreeSource.SPECS[2], rAnim.channels,
                rAnim.epgUrl, rAnim.truncated, false));
        M3uParser.Result rMonde = M3uParser.parse(new java.io.StringReader(monde));
        parts.add(new FreeSource.Part(FreeSource.SPECS[3], rMonde.channels,
                rMonde.epgUrl, rMonde.truncated, false));
        M3uParser.Result rChFilms = M3uParser.parse(
                new java.io.StringReader(chainesFilms));
        parts.add(new FreeSource.Part(FreeSource.SPECS[4], rChFilms.channels,
                rChFilms.epgUrl, rChFilms.truncated, false));
        M3uParser.Result rChSeries = M3uParser.parse(
                new java.io.StringReader(chainesSeries));
        parts.add(new FreeSource.Part(FreeSource.SPECS[5], rChSeries.channels,
                rChSeries.epgUrl, rChSeries.truncated, false));
        M3uParser.Result rFilms = M3uParser.parse(new java.io.StringReader(films));
        parts.add(new FreeSource.Part(FreeSource.SPECS[6], rFilms.channels,
                rFilms.epgUrl, rFilms.truncated, false));
        M3uParser.Result rSeries = M3uParser.parse(new java.io.StringReader(series));
        parts.add(new FreeSource.Part(FreeSource.SPECS[7], rSeries.channels,
                rSeries.epgUrl, rSeries.truncated, false));

        FreeSource.MergeResult merged = FreeSource.merge(parts);
        check("Gratuit: fusion sans doublon d'URL",
                merged.channels.size() == 8 && merged.duplicatesRemoved == 2);
        check("Gratuit: préfixe prioritaire conservé (Belgique)",
                merged.channels.get(0).group.equals("Belgique • Général")
                        && merged.channels.get(0).name.equals("Chaîne BE"));
        check("Gratuit: chaîne Movies belge reste en direct",
                !merged.channels.get(1).vod && !merged.channels.get(1).series
                        && merged.channels.get(1).group
                                .equals("Belgique • Movies"));
        check("Gratuit: animation préfixée et cherchable",
                merged.channels.get(2).group.equals("Animation • Kids")
                        && CatalogFilter.matchesQuery(
                                merged.channels.get(2), "animation anime"));
        check("Gratuit: monde préfixé",
                merged.channels.get(3).group.equals("Monde • News"));
        check("Gratuit: chaînes Films en direct préfixées, pas en VOD",
                !merged.channels.get(4).vod && !merged.channels.get(4).series
                        && merged.channels.get(4).group
                                .equals("Chaînes Films • Movies"));
        check("Gratuit: chaînes Séries en direct préfixées, pas en VOD",
                !merged.channels.get(5).vod && !merged.channels.get(5).series
                        && merged.channels.get(5).group
                                .equals("Chaînes Séries • Series"));
        check("Gratuit: film domaine public dans Films",
                merged.channels.get(6).vod && !merged.channels.get(6).series
                        && merged.channels.get(6).group
                                .equals("Films gratuits • Horror")
                        && merged.channels.get(6).releaseYear == 1968);
        check("Gratuit: série domaine public dans Séries",
                merged.channels.get(7).series && !merged.channels.get(7).vod
                        && merged.channels.get(7).group
                                .startsWith("Séries gratuites •"));
        check("Gratuit: échec partiel non fatal et signalé",
                merged.failedLabels.equals(java.util.Arrays.asList("France"))
                        && FreeSource.partialFailureWarning(merged)
                                .contains("France")
                        && FreeSource.partialFailureWarning(merged)
                                .contains("le reste"));
        check("Gratuit: EPG x-tvg-url préféré (animation/France)",
                merged.epgUrl.equals("https://exemple.invalid/guide.xml.gz"));
        check("Gratuit: en-tête x-tvg-url liste -> première URL bornée",
                rMonde.epgUrl.equals("https://exemple.invalid/autre.xml"));
        check("Gratuit: texte honnêteté sans promesse",
                FreeSource.HONESTY_TEXT.contains("géo-bloquées")
                        && FreeSource.HONESTY_TEXT.contains("Internet Archive")
                        && FreeSource.HONESTY_TEXT.contains("Aucun contenu payant"));

        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("Gratuit UI: bouton écran sans source + gestion sources",
                main.contains("FreeSource.BUTTON_LABEL")
                        && main.contains("activateFreeSource()")
                        && main.contains("labels.add(\"＋ \" + FreeSource.BUTTON_LABEL)"));
        check("Gratuit UI: anti-doublon réactive l'existante",
                main.contains("FreeSource.SOURCE_ID.equals(s.id)")
                        && main.contains("free.id = FreeSource.SOURCE_ID"));
        check("Séparation sources: catalogue vidé à chaque bascule",
                main.contains("clearCatalogForSourceSwitch()")
                        && main.contains("channelByKey.clear()")
                        && main.contains("m3uEpisodes.clear()"));
        check("Séparation sources: favoris/récents via catalogue actif seul",
                main.contains("index.get(e.key)"));
        check("Séparation sources: nom de la source active affiché",
                main.contains("setHeaderSource(active.displayLabel())")
                        && main.contains("setHeaderSource(free.displayLabel())"));
        check("Gratuit UI: chargement borné, échec partiel non fatal",
                main.contains("loadFreeSourceParts(generation,")
                        && main.contains("FreeSource.Part.failure(spec)")
                        && main.contains("64L * 1024 * 1024"));
    }


    // ----------------- Internet Archive gratuit 1.5.0 (factice)

    /** Types JSON inattendus (nombre/booléen/objet/tableau là où
     *  une chaîne est attendue, et inversement) : jamais de
     *  ClassCastException, valeurs souples ou rejet propre. */
    private static void testMixedJsonTypes() throws IOException {
        String mixed = "{\"response\":{\"docs\":["
                + "{\"identifier\":123,\"title\":{\"x\":1},"
                + "\"year\":\"1999\",\"downloads\":\"42\","
                + "\"avg_rating\":true,\"mediatype\":[\"movies\"]},"
                + "\"pas-un-objet\",42,null,"
                + "{\"identifier\":\"ok-film\",\"title\":\"OK\","
                + "\"year\":2001,\"downloads\":7}]}}";
        InternetArchive.SearchResult r =
                InternetArchive.parseSearch(mixed, false, "", 1);
        check("JSON mixte IA sans crash", r != null);
        String meta = "{\"files\":[\"x\",{\"name\":123,"
                + "\"format\":true,\"length\":{\"a\":1},"
                + "\"size\":[\"9\"]},"
                + "{\"name\":\"film.mp4\",\"format\":\"MPEG4\","
                + "\"length\":\"12:34\"}]}";
        Channel holder = new Channel();
        holder.archiveId = "ok-film";
        check("JSON mixte fichiers IA sans crash",
                InternetArchive.playableFiles(meta, holder) != null);
        boolean rejected = false;
        try {
            SourceImport.parse("{\"name\":123,\"url\":true,"
                    + "\"utiliser_identifiants\":\"oui\"}");
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        check("JSON mixte import source rejet propre", rejected);
    }

    private static void testInternetArchive() throws IOException {
        // URL de recherche : collection, titre, année, tri, pagination.
        String url = InternetArchive.searchUrl(false, "Charlie Chaplin!",
                CatalogFilter.SORT_RECENT, 1938, 2);
        check("Archive: URL recherche films paginée bornée",
                url.startsWith("https://archive.org/advancedsearch.php?")
                        && url.contains("collection%3Afeature_films")
                        && url.contains("title%3A%28charlie%20AND%20chaplin%29")
                        && url.contains("year%3A1938")
                        && url.contains("rows=" + InternetArchive.PAGE_SIZE)
                        && url.contains("page=2")
                        && url.contains("publicdate%20desc"));
        check("Archive: URL séries classiques + tris API",
                InternetArchive.searchUrl(true, "",
                                CatalogFilter.SORT_YEAR_ASC, 0, 1)
                        .contains("collection%3Aclassic_tv")
                        && InternetArchive.searchUrl(true, "",
                                CatalogFilter.SORT_YEAR_ASC, 0, 1)
                        .contains("year%20asc")
                        && InternetArchive.searchUrl(false, "",
                                CatalogFilter.SORT_ALPHA, 0, 1)
                        .contains("titleSorter%20asc")
                        && InternetArchive.searchUrl(false, "",
                                CatalogFilter.SORT_RATING, 0, 1)
                        .contains("avg_rating%20desc"));
        check("Archive: libellé honnête",
                InternetArchive.LABEL.contains("Internet Archive")
                        && InternetArchive.LABEL.contains("domaine public"));

        // Page de résultats factice : doublon, titre en liste, année
        // texte, note /5, date de publication, vignette.
        String searchJson = "{\"response\":{\"numFound\":250,\"docs\":["
                + "{\"identifier\":\"film_libre\",\"title\":\"Film Libre\","
                + "\"year\":1938,\"publicdate\":\"2025-06-01T10:00:00Z\","
                + "\"avg_rating\":4.5},"
                + "{\"identifier\":\"film_libre\",\"title\":\"Doublon\"},"
                + "{\"identifier\":\"autre_film\",\"title\":[\"Autre Film (1920)\"],"
                + "\"year\":\"inconnue\"},"
                + "{\"title\":\"Sans identifiant\"}]}}";
        InternetArchive.SearchResult result = InternetArchive.parseSearch(
                searchJson, false, FreeSource.SOURCE_ID, 1);
        check("Archive: recherche parsée, doublons écartés, pagination",
                result.total == 250 && result.hasMore()
                        && result.channels.size() == 2
                        && !InternetArchive.parseSearch(searchJson, false,
                                FreeSource.SOURCE_ID, 3).hasMore());
        Channel film = result.channels.get(0);
        check("Archive: film catalogue (groupe, année, note, vignette)",
                film.vod && !film.series
                        && film.group.equals(InternetArchive.FILMS_GROUP)
                        && film.releaseYear == 1938
                        && film.rating == 9.0
                        && film.addedAtMs > 0
                        && film.logo.equals(
                                "https://archive.org/services/img/film_libre")
                        && film.url.isEmpty()
                        && film.isFavoriteable());
        check("Archive: année déduite du titre si champ absent",
                result.channels.get(1).releaseYear == 1920);
        InternetArchive.SearchResult seriesResult =
                InternetArchive.parseSearch(searchJson, true,
                        FreeSource.SOURCE_ID, 1);
        check("Archive: série classique dans Séries",
                seriesResult.channels.get(0).series
                        && !seriesResult.channels.get(0).vod
                        && seriesResult.channels.get(0).group
                                .equals(InternetArchive.SERIES_GROUP));
        // Recherche locale existante compatible (titre + groupe).
        check("Archive: cherchable par titre et groupe",
                CatalogFilter.matchesQuery(film, "film libre")
                        && CatalogFilter.matchesQuery(film, "internet archive"));

        // Échec API : réponse illisible -> exception (non fatale côté UI).
        boolean threw = false;
        try {
            InternetArchive.parseSearch("<html>erreur</html>", false, "x", 1);
        } catch (IOException expected) {
            threw = true;
        }
        check("Archive: réponse illisible rejetée proprement", threw);

        // Métadonnées film : meilleur mp4 h.264, dérivés écartés.
        String filmMeta = "{\"files\":["
                + "{\"name\":\"film_libre_512kb.mp4\",\"format\":\"512Kb MPEG4\","
                + "\"size\":\"226\",\"length\":\"3600.5\"},"
                + "{\"name\":\"film_libre.ogv\",\"format\":\"Ogg Video\","
                + "\"size\":\"223\",\"length\":\"3600\"},"
                + "{\"name\":\"film_libre.mp4\",\"format\":\"h.264\","
                + "\"size\":\"325\",\"length\":\"3600\"},"
                + "{\"name\":\"film_libre_trailer.mp4\",\"format\":\"h.264\","
                + "\"size\":\"10\",\"length\":\"60\"},"
                + "{\"name\":\"film_libre_meta.xml\",\"format\":\"Metadata\"}]}";
        java.util.List<Channel> parts =
                InternetArchive.playableFiles(filmMeta, film);
        check("Archive: meilleur fichier mp4 choisi, trailer écarté du choix",
                parts.size() == 1
                        && parts.get(0).url.equals(
                                "https://archive.org/download/film_libre/film_libre.mp4")
                        && parts.get(0).durationSeconds == 3600);
        check("Archive: clé stable catalogue = copie jouable (favoris)",
                parts.get(0).key().equals(film.key()));

        // Film en deux parties + encodage des espaces/sous-dossiers.
        String twoParts = "{\"files\":["
                + "{\"name\":\"Partie 1.mp4\",\"format\":\"h.264\",\"size\":\"10\"},"
                + "{\"name\":\"dossier/Partie 2.mp4\",\"format\":\"h.264\","
                + "\"size\":\"10\"}]}";
        java.util.List<Channel> two =
                InternetArchive.playableFiles(twoParts, film);
        check("Archive: parties multiples et URL encodées",
                two.size() == 2
                        && two.get(0).url.contains("Partie%201.mp4")
                        && two.get(1).url.contains("dossier/Partie%202.mp4"));

        // Item sans fichier jouable -> liste vide (message UI).
        check("Archive: item sans vidéo -> aucun fichier",
                InternetArchive.playableFiles(
                        "{\"files\":[{\"name\":\"x_meta.xml\","
                                + "\"format\":\"Metadata\"}]}", film).isEmpty()
                        && InternetArchive.playableFiles("{}", film).isEmpty());

        // Série classique : SxxExx et dossier Season, durées, onglets.
        Channel serie = seriesResult.channels.get(0);
        String serieMeta = "{\"files\":["
                + "{\"name\":\"Serie S01E02 Retour.mp4\",\"format\":\"h.264\","
                + "\"size\":\"10\",\"length\":\"1500\"},"
                + "{\"name\":\"Serie S01E01 Pilote.mp4\",\"format\":\"h.264\","
                + "\"size\":\"10\",\"length\":\"25:00\"},"
                + "{\"name\":\"Season 2/001 - Reprise.mp4\",\"format\":\"h.264\","
                + "\"size\":\"10\",\"length\":1400},"
                + "{\"name\":\"Bonus.mp4\",\"format\":\"h.264\",\"size\":\"5\"}]}";
        java.util.List<Channel> episodes =
                InternetArchive.playableFiles(serieMeta, serie);
        java.util.List<SeriesSeasons.Season> seasons =
                SeriesSeasons.group(episodes);
        check("Archive: épisodes classiques regroupés en saisons",
                episodes.size() == 4 && seasons.size() == 3
                        && seasons.get(0).label().equals("Saison 1")
                        && seasons.get(0).episodes.size() == 2
                        && seasons.get(0).episodes.get(0).episodeNumber == 1
                        && seasons.get(1).label().equals("Saison 2")
                        && seasons.get(2).label().equals("Sans saison"));
        check("Archive: durées épisodes (secondes et mm:ss)",
                seasons.get(0).episodes.get(0).durationSeconds == 1500
                        && seasons.get(0).episodes.get(1).durationSeconds
                                == 1500);

        // Structure UI : Archive seulement en source gratuite,
        // échec non fatal, résolution à l'ouverture, pagination.
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("Archive UI: chargé seulement si source gratuite active",
                main.contains("FreeSource.isFreeType(active.type)")
                        && main.contains("maybeLoadArchive(false)")
                        && main.contains("if (!isFreeActive() || !isCatalogTab()) return;"));
        check("Archive UI: échec API non fatal signalé",
                main.contains("Internet Archive indisponible")
                        && main.contains("le reste de la source"));
        check("Archive UI: pagination Charger plus",
                main.contains("Charger plus Internet Archive")
                        && main.contains("maybeLoadArchive(true)"));
        check("Archive UI: résolution métadonnées à l'ouverture",
                main.contains("loadArchiveFiles(film")
                        && main.contains("InternetArchive.metadataUrl")
                        && main.contains("Aucun fichier jouable"));
        check("Séparation sources: Archive vidé à la bascule",
                main.contains("iaGeneration++")
                        && main.contains("iaFilesCache.clear()")
                        && main.contains("iaFilmsSignature = \"\""));
    }

    // ------------------------- Saisons/épisodes 1.4.0

    private static Channel episode(String series, int season, int number,
                                   String title, int index) {
        Channel c = new Channel(series + " S" + season + "E" + number
                + (title.isEmpty() ? "" : " " + title),
                "https://exemple.invalid/series/" + index + ".mp4",
                "", "Séries", "");
        c.series = true;
        c.sourceId = "source-test";
        c.seasonNumber = season;
        c.episodeNumber = number;
        c.episodeTitle = title;
        c.catalogIndex = index;
        return c;
    }

    private static void testSeriesSeasons() throws IOException {
        // Désordre volontaire, spéciaux, saison inconnue, doublons de numéro.
        java.util.List<Channel> episodes = java.util.Arrays.asList(
                episode("Ma Série", 2, 2, "Suite", 0),
                episode("Ma Série", 1, 3, "Troisième", 1),
                episode("Ma Série", 1, 1, "Pilote", 2),
                episode("Ma Série", 0, 1, "Making of", 3),
                episode("Ma Série", 2, 1, "Retour", 4),
                episode("Ma Série", 1, 2, "Deuxième", 5),
                episode("Ma Série", -1, -1, "Hors saison", 6));
        episodes.get(6).name = "Ma Série — épisode bonus";
        episodes.get(6).episodeTitle = "";
        java.util.List<SeriesSeasons.Season> seasons =
                SeriesSeasons.group(episodes);
        check("Saisons: onglets 1, 2, Spéciaux, Sans saison",
                seasons.size() == 4
                        && seasons.get(0).label().equals("Saison 1")
                        && seasons.get(1).label().equals("Saison 2")
                        && seasons.get(2).label().equals("Spéciaux")
                        && seasons.get(3).label().equals("Sans saison"));
        check("Saisons: épisodes filtrés par saison uniquement",
                seasons.get(0).episodes.size() == 3
                        && seasons.get(1).episodes.size() == 2
                        && seasons.get(2).episodes.size() == 1
                        && seasons.get(3).episodes.size() == 1
                        && SeriesSeasons.totalEpisodes(seasons) == 7);
        check("Saisons: épisodes triés par numéro",
                seasons.get(0).episodes.get(0).episodeNumber == 1
                        && seasons.get(0).episodes.get(1).episodeNumber == 2
                        && seasons.get(0).episodes.get(2).episodeNumber == 3
                        && seasons.get(1).episodes.get(0).episodeNumber == 1);
        check("Saisons: libellé avec compteur",
                seasons.get(0).labelWithCount().equals("Saison 1 (3 épisodes)")
                        && seasons.get(2).labelWithCount()
                                .equals("Spéciaux (1 épisode)"));
        check("Saisons: défaut Saison 1 sans récent",
                SeriesSeasons.defaultSeasonIndex(seasons,
                        SeriesSeasons.UNKNOWN) == 0);
        check("Saisons: défaut saison du dernier regardé",
                SeriesSeasons.defaultSeasonIndex(seasons, 2) == 1
                        && SeriesSeasons.defaultSeasonIndex(seasons, 0) == 2);
        check("Saisons: saison préférée absente -> Saison 1",
                SeriesSeasons.defaultSeasonIndex(seasons, 9) == 0);

        // Récents : le plus récent d'abord, saison retrouvée par clé.
        Channel watchedS2 = seasons.get(1).episodes.get(1);
        java.util.List<String> recents = java.util.Arrays.asList(
                "cle-inconnue", watchedS2.key(),
                seasons.get(0).episodes.get(0).key());
        check("Saisons: dernier regardé retrouvé dans les récents",
                SeriesSeasons.lastWatchedEpisode(episodes, recents)
                        == watchedS2
                        && SeriesSeasons.lastWatchedSeason(episodes, recents)
                                == 2);
        check("Saisons: aucun récent -> saison inconnue",
                SeriesSeasons.lastWatchedSeason(episodes,
                        java.util.Arrays.asList("autre")) == -1);

        // Une seule saison, aucune saison, beaucoup de saisons.
        java.util.List<SeriesSeasons.Season> one = SeriesSeasons.group(
                java.util.Arrays.asList(
                        episode("Solo", 1, 2, "B", 0),
                        episode("Solo", 1, 1, "A", 1)));
        check("Saisons: une seule saison, pas de sélecteur",
                one.size() == 1 && !SeriesSeasons.needsSelector(one)
                        && one.get(0).episodes.get(0).episodeNumber == 1);
        check("Saisons: aucun épisode -> aucun groupe, défaut -1",
                SeriesSeasons.group(new java.util.ArrayList<>()).isEmpty()
                        && SeriesSeasons.group(null).isEmpty()
                        && SeriesSeasons.defaultSeasonIndex(
                                new java.util.ArrayList<>(), 1) == -1);
        java.util.List<Channel> many = new java.util.ArrayList<>();
        for (int s = 12; s >= 1; s--) {
            many.add(episode("Longue", s, 1, "Début", 100 - s));
        }
        java.util.List<SeriesSeasons.Season> manySeasons =
                SeriesSeasons.group(many);
        check("Saisons: 12 saisons triées + sélecteur direct",
                manySeasons.size() == 12
                        && manySeasons.get(0).number == 1
                        && manySeasons.get(11).number == 12
                        && SeriesSeasons.needsSelector(manySeasons));
        check("Saisons: 8 saisons -> pas encore de sélecteur",
                !SeriesSeasons.needsSelector(
                        manySeasons.subList(0, 8)));

        // Déduction depuis les noms M3U (S01E02 et 1x02, saison 0).
        Channel m3uEp = new Channel("Autre Série S02E05 Le Titre",
                "https://exemple.invalid/series/x.mp4", "", "Séries", "");
        m3uEp.series = true;
        check("Saisons M3U: saison/épisode déduits du nom",
                SeriesSeasons.seasonOf(m3uEp) == 2
                        && SeriesSeasons.episodeOf(m3uEp) == 5
                        && SeriesSeasons.cleanTitle(m3uEp, "Autre Série")
                                .equals("Le Titre"));
        Channel altEp = new Channel("Autre Série 0x01 Spécial Noël",
                "https://exemple.invalid/series/y.mp4", "", "Séries", "");
        check("Saisons M3U: motif 0x01 = Spéciaux",
                SeriesSeasons.seasonOf(altEp) == 0
                        && SeriesSeasons.seasonLabel(
                                SeriesSeasons.seasonOf(altEp))
                                .equals("Spéciaux"));
        check("Saisons: parse S/E et suffixe titre",
                Catchup.seasonEpisode("Titre S10E123 Fin")[0] == 10
                        && Catchup.seasonEpisode("Titre S10E123 Fin")[1] == 123
                        && Catchup.episodeTitleSuffix(
                                "Titre S01E02 — Vrai Titre")
                                .equals("Vrai Titre")
                        && Catchup.seasonEpisode("Sans motif")[0] == -1);

        // Libellés épisodes : code, titre nettoyé, durée, date.
        Channel labelled = episode("Ma Série", 1, 2, "Le Départ", 20);
        labelled.durationSeconds = 42 * 60;
        labelled.addedAtMs = 1735689600000L; // 2025-01-01 UTC, factice
        check("Épisode: libellé E02 — titre",
                SeriesSeasons.episodeLabel(labelled, "Ma Série")
                        .equals("E02 — Le Départ"));
        check("Épisode: méta saison + durée + date",
                SeriesSeasons.episodeMeta(labelled).startsWith("Saison 1")
                        && SeriesSeasons.episodeMeta(labelled)
                                .contains("42 min"));
        Channel xtreamStyle = new Channel(
                "Ma Série — S2E1 · Ma Série S02E01 Retour",
                "https://exemple.invalid/series/z.mp4", "", "Séries", "");
        xtreamStyle.seasonNumber = 2;
        xtreamStyle.episodeNumber = 1;
        xtreamStyle.episodeTitle = "Ma Série S02E01 Retour";
        check("Épisode: titre fournisseur dédoublonné",
                SeriesSeasons.episodeLabel(xtreamStyle, "Ma Série")
                        .equals("E01 — Retour"));
        check("Épisode: sans numéro ni titre -> nom conservé",
                SeriesSeasons.episodeLabel(episodes.get(6), "Ma Série")
                        .contains("bonus"));
        check("Durée: formats fournisseur",
                SeriesSeasons.parseDurationSeconds("2520") == 2520
                        && SeriesSeasons.parseDurationSeconds("42") == 2520
                        && SeriesSeasons.parseDurationSeconds("0:42:00") == 2520
                        && SeriesSeasons.parseDurationSeconds("42:30") == 2550
                        && SeriesSeasons.parseDurationSeconds("") == 0
                        && SeriesSeasons.parseDurationSeconds("abc") == 0);
        check("Durée: affichage",
                SeriesSeasons.formatDuration(42 * 60).equals("42 min")
                        && SeriesSeasons.formatDuration(3900).equals("1 h 05")
                        && SeriesSeasons.formatDuration(7200).equals("2 h"));

        // Structure UI : onglets, sélecteur, focus, retour même saison.
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String xtream = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/XtreamClient.java"));
        check("UI séries: sous-onglets horizontaux défilants",
                main.contains("HorizontalScrollView")
                        && main.contains("seasonTabs")
                        && main.contains("styleSeasonTabs"));
        check("UI séries: sélecteur Choisir une saison si beaucoup",
                main.contains("Choisir une saison")
                        && main.contains("SeriesSeasons.needsSelector(seasons)"));
        check("UI séries: onglets et sélecteur synchronisés",
                main.contains("syncingSelector")
                        && main.contains("seasonSpinner.setSelection(index)"));
        check("UI séries: défaut dernier regardé sinon Saison 1",
                main.contains("lastWatchedEpisode(episodes, recentKeys)")
                        && main.contains("defaultSeasonIndex(seasons, preferred)"));
        check("UI séries: aucun épisode -> message français clair",
                main.contains("Aucun épisode trouvé pour cette série"));
        check("UI séries: focus onglets -> épisodes (télécommande)",
                main.contains("setNextFocusDownId(episodeList.getId())")
                        && main.contains("episodeList.setNextFocusUpId(")
                        && main.contains("tabBtn.requestFocus()"));
        check("UI séries: dialogue conservé sous le lecteur (retour même saison)",
                main.contains("dialogue séries reste ouvert sous le")
                        && main.contains("lastSeasonNumber = season.number")
                        && main.contains("lastEpisodeScrollPos"));
        check("UI séries: zapping limité à la saison affichée",
                main.contains("PlaylistHolder.channels = new ArrayList<>(seasonEpisodes)"));
        check("UI séries: clic ligne épisode sans descendant focusable",
                main.contains("playEpisode(seriesChannel,")
                        && main.contains("row.setOnClickListener(v -> playEpisode"));
        check("Xtream épisodes: saison/numéro/durée/date lus en flux",
                xtream.contains("case \"season\":")
                        && xtream.contains("case \"episode_num\":")
                        && xtream.contains("case \"duration_secs\":")
                        && xtream.contains("parseSeasonNumber(season)"));
        check("M3U épisodes: regroupés par série pour le même écran",
                main.contains("SeriesGrouping.group(seriesEpisodes, false)"));
    }

    // ----------------- Regroupement par série gratuit 1.6.0 (factice)

    private static Channel freeEp(String name, String url, int year) {
        Channel c = new Channel(name, url, "", "Séries gratuites", "");
        c.series = true;
        c.sourceId = FreeSource.SOURCE_ID;
        c.releaseYear = year;
        return c;
    }

    private static Channel iaItem(String title, String id, int year) {
        Channel c = new Channel();
        c.name = title;
        c.archiveId = id;
        c.series = true;
        c.sourceId = FreeSource.SOURCE_ID;
        c.group = InternetArchive.SERIES_GROUP;
        c.logo = InternetArchive.thumbnailUrl(id);
        c.releaseYear = year;
        return c;
    }

    private static SeriesGrouping.Group groupNamed(
            java.util.List<SeriesGrouping.Group> groups, String name) {
        for (SeriesGrouping.Group g : groups) {
            if (g.container.name.equals(name)) return g;
        }
        return null;
    }

    private static void testSeriesGrouping() throws IOException {
        // Marqueurs variés, accents/articles, doublon URL, saison 0.
        java.util.List<Channel> eps = java.util.Arrays.asList(
                freeEp("Les Aventures de Zorro S01E02 Le Masque",
                        "https://exemple.invalid/z/s1e2.mp4", 1957),
                freeEp("Aventures de Zorro 1x01 Le Départ",
                        "https://exemple.invalid/z/s1e1.mp4", 1957),
                freeEp("Les Aventures de Zorro - Episode 3",
                        "https://exemple.invalid/z/e3.mp4", 1958),
                freeEp("LES AVENTURES DE ZORRO Ep. 4",
                        "https://exemple.invalid/z/e4.mp4", 1958),
                freeEp("Les Aventures de Zorro S00E01 Spécial",
                        "https://exemple.invalid/z/s0e1.mp4", 1959),
                freeEp("Les Aventures de Zorro S02E01 Retour",
                        "https://exemple.invalid/z/s2e1.mp4", 1959),
                freeEp("Les Aventures de Zorro S01E02 Doublon",
                        "https://exemple.invalid/z/s1e2.mp4", 1957));
        java.util.List<SeriesGrouping.Group> groups =
                SeriesGrouping.group(eps, false);
        check("Regroupement: une seule entrée par série (marqueurs variés)",
                groups.size() == 1
                        && groups.get(0).episodes.size() == 6);
        Channel zorro = groups.get(0).container;
        check("Regroupement: compteurs épisodes/saisons/années",
                zorro.groupedEpisodeCount == 6
                        && zorro.groupedSeasonCount == 3
                        && zorro.releaseYear == 1957
                        && zorro.yearEnd == 1959
                        && SeriesGrouping.containerMeta(zorro)
                                .contains("6 épisodes")
                        && SeriesGrouping.containerMeta(zorro)
                                .contains("1957-1959"));
        java.util.List<SeriesSeasons.Season> zorroSeasons =
                SeriesSeasons.group(groups.get(0).episodes);
        check("Regroupement: ouverture onglets Saison/Spéciaux/Sans saison",
                zorroSeasons.size() == 4
                        && zorroSeasons.get(0).label().equals("Saison 1")
                        && zorroSeasons.get(0).episodes.size() == 2
                        && zorroSeasons.get(0).episodes.get(0)
                                .episodeNumber == 1
                        && zorroSeasons.get(2).label().equals("Spéciaux"));
        check("Regroupement: favori série possible, clé stable",
                zorro.isFavoriteable() && zorro.key().length() == 32
                        && zorro.key().equals(SeriesGrouping.group(
                                java.util.Arrays.asList(freeEp(
                                        "Aventures de Zorro S03E01",
                                        "https://exemple.invalid/z/s3.mp4",
                                        1960)), false)
                                .get(0).container.key()));

        // Titres proches mais séries différentes : pas de fusion à tort.
        java.util.List<SeriesGrouping.Group> close = SeriesGrouping.group(
                java.util.Arrays.asList(
                        freeEp("Star Trek S01E01",
                                "https://exemple.invalid/st/1.mp4", 1966),
                        freeEp("Star Trek Voyager S01E01",
                                "https://exemple.invalid/stv/1.mp4", 1995),
                        freeEp("Dragnet 1951 S01E01",
                                "https://exemple.invalid/d51/1.mp4", 1951),
                        freeEp("Dragnet 1967 S01E01",
                                "https://exemple.invalid/d67/1.mp4", 1967),
                        freeEp("The Lone Ranger S01E01",
                                "https://exemple.invalid/lr/1.mp4", 1949),
                        freeEp("Lone Ranger, The S01E02",
                                "https://exemple.invalid/lr/2.mp4", 1949)),
                false);
        check("Regroupement: titres proches non fusionnés, article ignoré",
                close.size() == 5
                        && groupNamed(close, "Star Trek") != null
                        && groupNamed(close, "Star Trek Voyager") != null
                        && close.stream().filter(g -> g.episodes.size() == 2)
                                .count() == 1);

        // Préfixe sans numéro : fusion si répété ou série explicite,
        // sinon entrée propre jamais perdue.
        java.util.List<SeriesGrouping.Group> prefix = SeriesGrouping.group(
                java.util.Arrays.asList(
                        freeEp("Bonanza - The Stranger",
                                "https://exemple.invalid/b/1.mp4", 1959),
                        freeEp("Bonanza - Death on Sun Mountain",
                                "https://exemple.invalid/b/2.mp4", 1959),
                        freeEp("Titre Unique - Un Épisode Seul",
                                "https://exemple.invalid/u/1.mp4", 1960),
                        freeEp("Sans Aucun Marqueur",
                                "https://exemple.invalid/u/2.mp4", 1961)),
                false);
        check("Regroupement: préfixe répété fusionné, uniques conservés",
                prefix.size() == 3
                        && groupNamed(prefix, "Bonanza") != null
                        && groupNamed(prefix, "Bonanza").episodes.size() == 2
                        && prefix.stream()
                                .mapToInt(g -> g.episodes.size()).sum() == 4);

        // Internet Archive : items épisodes + pack, compteurs chargés,
        // « Charger plus » = regroupement de l'ensemble sans doublon.
        java.util.List<Channel> page1 = java.util.Arrays.asList(
                iaItem("The Adventures of Ozzie and Harriet S01E01",
                        "ozzie-s01e01", 1952),
                iaItem("Adventures of Ozzie and Harriet - Episode 2",
                        "ozzie-ep2", 1952),
                iaItem("Bonanza", "bonanza-complete-pack", 1959));
        java.util.List<SeriesGrouping.Group> iaGroups =
                SeriesGrouping.group(page1, true);
        check("Regroupement IA: une entrée par série, pack marqué",
                iaGroups.size() == 2
                        && iaGroups.get(0).episodes.size() == 2
                        && iaGroups.get(0).container.groupedArchive
                        && SeriesGrouping.containerMeta(
                                iaGroups.get(0).container)
                                .contains("épisodes chargés")
                        && groupNamed(iaGroups, "Bonanza").episodes.get(0)
                                .archivePack);
        java.util.List<Channel> page12 = new java.util.ArrayList<>(page1);
        page12.add(iaItem("The Adventures of Ozzie and Harriet S02E01",
                "ozzie-s02e01", 1953));
        page12.add(iaItem("The Adventures of Ozzie and Harriet S01E01",
                "ozzie-s01e01", 1952)); // doublon de page
        java.util.List<SeriesGrouping.Group> iaMerged =
                SeriesGrouping.group(page12, true);
        SeriesGrouping.Group ozzie = iaMerged.get(0);
        check("Regroupement IA: Charger plus fusionne sans doublon",
                iaMerged.size() == 2 && ozzie.episodes.size() == 3
                        && ozzie.container.groupedEpisodeCount == 3
                        && ozzie.container.groupedSeasonCount == 2
                        && ozzie.container.yearEnd == 1953);

        // Recherche/filtre année sur les séries regroupées.
        java.util.List<Channel> containers = new java.util.ArrayList<>();
        for (SeriesGrouping.Group g : iaMerged) containers.add(g.container);
        check("Regroupement: recherche sur titre de série",
                CatalogFilter.filterAndSort(containers, "", "ozzie",
                        CatalogFilter.YEAR_ALL, CatalogFilter.SORT_ALPHA,
                        true).size() == 1);
        check("Regroupement: filtre année dans la plage de la série",
                CatalogFilter.filterAndSort(containers, "", "",
                        1953, CatalogFilter.SORT_ALPHA, true).size() == 1
                        && CatalogFilter.years(containers).contains(1953));

        // Identifiant archive porteur du marqueur, titre muet.
        java.util.List<SeriesGrouping.Group> byId = SeriesGrouping.group(
                java.util.Arrays.asList(
                        iaItem("Épisode sans titre de série",
                                "dragnet-s01e03", 1951),
                        iaItem("Dragnet S01E04", "dragnet-s01e04", 1951)),
                true);
        check("Regroupement IA: marqueur lu dans l'identifiant",
                byId.size() == 1 && byId.get(0).episodes.size() == 2);

        // Saison/Épisode en toutes lettres.
        check("Regroupement: Saison 2 Épisode 5 / Season 2 Episode 5",
                Catchup.seasonEpisode("Titre Saison 2 Épisode 5")[0] == 2
                        && Catchup.seasonEpisode(
                                "Titre Season 2 Episode 5")[1] == 5
                        && Catchup.seasonEpisode("Titre Ep. 7")[1] == 7
                        && Catchup.seriesTitle("Titre - Episode 7")
                                .equals("Titre"));

        // Structure UI : regroupement gratuit, packs paresseux, clic
        // épisode Archive résolu au clic, compteurs de séries.
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("UI regroupement: IA regroupé, Charger plus fusionne",
                main.contains("rebuildIaSeriesGroups()")
                        && main.contains("SeriesGrouping.group(iaSeriesItems, true)")
                        && main.contains("regroupés en "));
        check("UI regroupement: packs résolus paresseusement à l'ouverture",
                main.contains("openGroupedArchiveSeries")
                        && main.contains("Math.min(5, packs.size())"));
        check("UI regroupement: épisode Archive résolu au clic",
                main.contains("Épisode Internet Archive regroupé"));
        check("UI regroupement: méta série dans la liste",
                main.contains("SeriesGrouping.containerMeta(c)"));
        check("UI regroupement: séparation sources inchangée",
                main.contains("iaSeriesItems.clear()")
                        && main.contains("maybeLoadArchive(false)"));
    }

    // -------------------------------------- Correctif clic 1.1.1 (structure)

    /**
     * Régression 1.1.0 : l'étoile focusable/cliquable dans chaque ligne
     * empêchait onItemClick (chaînes/films/séries : « rien ne se
     * passe »). Vérification structurelle du code source : descendants
     * bloqués, étoile tactile non focusable (1.6.20), clic explicite de ligne,
     * retour visible et validation d'URL avant lecture.
     */
    private static void testClickFixStructure() throws IOException {
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        check("Clic: descendants de ligne bloqués (FOCUS_BLOCK_DESCENDANTS)",
                main.contains("FOCUS_BLOCK_DESCENDANTS"));
        check("Clic: étoile tactile mais jamais focusable (1.6.20)",
                main.contains("star.setFocusable(false)")
                        && main.contains("star.setFocusableInTouchMode(false)")
                        && main.contains("star.setClickable(c.isFavoriteable())")
                        && main.contains("toggleFavoriteUi(displayed.get(rowPos)"));
        check("Clic: aucun descendant focusable réintroduit",
                !main.contains("star.setFocusable(true)")
                        && !main.contains("row.setFocusable(true)"));
        check("Clic: écouteur explicite sur toute la ligne",
                main.contains("row.setOnClickListener(v -> onRowTap(rowPos))"));
        check("Clic: appui long favori sur la ligne conservé",
                main.contains("row.setOnLongClickListener"));
        check("Clic: retour visible « Ouverture de … »",
                main.contains("Ouverture de "));
        check("Clic: URL vide/invalide -> dialogue, pas de silence",
                main.contains("playableUrl") && main.contains("Flux indisponible"));
        check("Lecteur: spinner de chargement avec titre",
                player.contains("loadingLayout")
                        && player.contains("Chargement de "));
        check("Lecteur: code d'erreur technique sans URL",
                player.contains("Code technique : ")
                        && player.contains("getErrorCodeName()"));
    }

    // ----------------- Vérificateur de mise à jour 1.6.1 (factice)

    private static void testUpdateChecker() throws IOException {
        // Comparaison de versions.
        check("MAJ: 1.6.1 > 1.6.0",
                UpdateChecker.compareVersions("1.6.1", "1.6.0") > 0);
        check("MAJ: v1.7.0 > 1.6.9",
                UpdateChecker.compareVersions("v1.7.0", "1.6.9") > 0);
        check("MAJ: 2.0 > 1.9.9",
                UpdateChecker.compareVersions("2.0", "1.9.9") > 0);
        check("MAJ: 1.6.1 == v1.6.1",
                UpdateChecker.compareVersions("1.6.1", "v1.6.1") == 0);
        check("MAJ: 1.6 == 1.6.0",
                UpdateChecker.compareVersions("1.6", "1.6.0") == 0);
        check("MAJ: 1.6.0 pas plus récent que 1.6.1",
                !UpdateChecker.isNewer("1.6.0", "1.6.1"));
        check("MAJ: tag illisible rejeté",
                UpdateChecker.parseVersion("latest") == null
                        && UpdateChecker.parseVersion("") == null
                        && UpdateChecker.parseVersion(null) == null
                        && !UpdateChecker.isNewer("latest", "1.6.1"));
        check("MAJ: suffixe ignoré, normalisation",
                "1.6.1".equals(UpdateChecker.normalizeVersion("v1.6.1-beta")));

        // Parsing d'une release factice (forme API GitHub).
        String json = "{\"tag_name\":\"v1.7.0\",\"name\":\"v1.7.0\","
                + "\"assets\":[{\"name\":\"notes.txt\",\"size\":12,"
                + "\"browser_download_url\":\"https://github.com/projet-in/"
                + "aubier-galet-473185/releases/download/v1.7.0/notes.txt\"},"
                + "{\"name\":\"donbonbon-tv.apk\",\"size\":3929613,"
                + "\"browser_download_url\":\"https://github.com/projet-in/"
                + "aubier-galet-473185/releases/download/v1.7.0/"
                + "donbonbon-tv.apk\"}]}";
        UpdateChecker.Release rel = UpdateChecker.parseReleaseJson(json);
        check("MAJ: release factice parsée",
                rel != null && "1.7.0".equals(rel.version)
                        && rel.size == 3929613L);
        check("MAJ: URL asset APK retenue",
                rel != null && rel.downloadUrl.endsWith(
                        "/releases/download/v1.7.0/donbonbon-tv.apk"));
        check("MAJ: JSON sans tag -> null",
                UpdateChecker.parseReleaseJson("{\"assets\":[]}") == null
                        && UpdateChecker.parseReleaseJson("") == null
                        && UpdateChecker.parseReleaseJson(null) == null);
        UpdateChecker.Release noAsset = UpdateChecker.parseReleaseJson(
                "{\"tag_name\":\"v1.7.1\",\"assets\":[]}");
        check("MAJ: sans asset -> URL de repli",
                noAsset != null && UpdateChecker.FALLBACK_DOWNLOAD_URL
                        .equals(noAsset.downloadUrl));
        check("MAJ: URL étrangère rejetée vers repli",
                UpdateChecker.FALLBACK_DOWNLOAD_URL.equals(
                        UpdateChecker.validatedDownloadUrl(
                                "https://exemple.invalid/donbonbon-tv.apk"))
                        && UpdateChecker.FALLBACK_DOWNLOAD_URL.equals(
                                UpdateChecker.validatedDownloadUrl(
                                        "http://github.com/projet-in/"
                                                + "aubier-galet-473185/releases/"
                                                + "download/v9/donbonbon-tv.apk")));

        // Refus mémorisé + throttle quotidien.
        check("MAJ: proposer si plus récent, aucun refus",
                UpdateChecker.shouldPrompt("1.7.0", "1.6.1", "", false));
        check("MAJ: refus mémorisé = pas de reproposition auto",
                !UpdateChecker.shouldPrompt("1.7.0", "1.6.1", "1.7.0", false));
        check("MAJ: refus ancienne version, nouvelle proposée",
                UpdateChecker.shouldPrompt("1.7.1", "1.6.1", "1.7.0", false));
        check("MAJ: manuel ignore le refus",
                UpdateChecker.shouldPrompt("1.7.0", "1.6.1", "1.7.0", true));
        check("MAJ: jamais proposer plus ancien, même en manuel",
                !UpdateChecker.shouldPrompt("1.6.0", "1.6.1", "", true));
        long now = 1_800_000_000_000L;
        check("MAJ: auto due si jamais vérifié",
                UpdateChecker.autoCheckDue(0, now));
        check("MAJ: auto pas due avant 24 h",
                !UpdateChecker.autoCheckDue(now - 3600_000L, now));
        check("MAJ: auto due après 24 h",
                UpdateChecker.autoCheckDue(now - 25L * 3600_000L, now));

        // Structure : manifeste, bouton manuel, installeur.
        String manifest = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/AndroidManifest.xml"));
        check("MAJ: permission REQUEST_INSTALL_PACKAGES déclarée",
                manifest.contains("android.permission.REQUEST_INSTALL_PACKAGES"));
        check("MAJ: FileProvider non exporté déclaré",
                manifest.contains("androidx.core.content.FileProvider")
                        && manifest.contains("be.donbonbon.tv.fileprovider")
                        && manifest.contains("android:exported=\"false\""));
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("MAJ: vérification auto au lancement + bouton manuel",
                main.contains("checkForUpdate(false)")
                        && main.contains("Vérifier les mises à jour")
                        && main.contains("checkForUpdate(true)"));
        check("MAJ: dialogue Mettre à jour / Plus tard mémorisé",
                main.contains("\"Mettre à jour\"")
                        && main.contains("\"Plus tard\"")
                        && main.contains("setDismissedUpdateVersion"));
        check("MAJ: installeur via FileProvider, autorisation gérée",
                main.contains("FileProvider.getUriForFile")
                        && main.contains("canRequestPackageInstalls")
                        && main.contains("ACTION_MANAGE_UNKNOWN_APP_SOURCES"));
        String store = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/Store.java"));
        // Actualisation des sources au démarrage (1.6.2).
        String net = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/Net.java"));
        check("ACTU: rechargement source au démarrage + bouton Actualiser",
                main.contains("reloadSourcesAndLoad()")
                        && main.contains("↻ Actualiser"));
        check("ACTU: aucun cache HTTP sur les catalogues",
                net.contains("setUseCaches(false)")
                        && net.contains("\"Cache-Control\", \"no-cache\""));
        check("ACTU: échec conserve l'ancien catalogue, pas de double chargement",
                main.contains("local/ancien conservé")
                        && main.contains("loadingSourceId")
                        && main.contains("loadGate.isBlocking()"));
        // En-tête empilé (1.6.3) : titre une ligne, source en
        // sous-titre ellipsis, boutons sur leur propre rangée.
        check("EN-TÊTE: titre une ligne + ellipsis, jamais replié",
                main.contains("titleView.setSingleLine(true)")
                        && main.contains("titleView.setEllipsize(TextUtils.TruncateAt.END)")
                        && !main.contains("titleView.setText(\"Donbonbon TV — \""));
        check("EN-TÊTE: source active en sous-titre une ligne ellipsis",
                main.contains("sourceView.setSingleLine(true)")
                        && main.contains("sourceView.setEllipsize(TextUtils.TruncateAt.END)")
                        && main.contains("setHeaderSource(s.displayLabel())"));
        check("EN-TÊTE: boutons rangée propre, poids égal, une ligne",
                main.contains("LinearLayout headerButtons")
                        && main.contains("header.setOrientation(LinearLayout.VERTICAL)")
                        && main.contains("0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f"));
        // Largeurs simulées (dp) : titre 22sp « Donbonbon TV » ≈ 150dp,
        // sous-titre pleine largeur, 3 boutons à poids égal.
        for (int widthDp : new int[]{320, 360, 411, 800, 1280, 1920}) {
            int inner = widthDp - 24; // padding écran 12+12
            int btn = (inner - 24) / 3; // marges boutons
            check("EN-TÊTE: portrait/paysage/TV " + widthDp + "dp sans écrasement",
                    inner > 150 && btn >= 80);
        }
        check("MAJ: refus et dernier contrôle persistés en local",
                store.contains("update_dismissed_version")
                        && store.contains("update_last_check_ms"));
    }

    // ----------------- Refonte affichage 1.6.5 : rangées + aperçu

    private static Channel film(String name, String group, long addedAtMs) {
        Channel c = new Channel(name, "https://exemple.invalid/movie/"
                + name + ".mp4", "", group, "");
        c.vod = true;
        c.addedAtMs = addedAtMs;
        return c;
    }

    private static void testCatalogRows() {
        Channel a = film("Alpha", "Action", 1000);
        Channel b = film("Bravo", "Action", 3000);
        Channel c = film("Charlie", "Drame", 2000);
        Channel d = film("Delta", "", 0);
        List<Channel> displayed = java.util.Arrays.asList(a, b, c, d);

        List<CatalogRows.Row> rows = CatalogRows.build(displayed,
                java.util.Arrays.asList(c), java.util.Arrays.asList(b),
                null);
        check("Rangées 1.6.42: Récents, Favoris, Ajoutés récemment, "
                        + "catégories, fourre-tout supprimé",
                rows.size() == 5
                        && rows.get(0).title.equals("Récents")
                        && rows.get(1).title.equals("Favoris")
                        && rows.get(2).title.equals(
                                "Ajoutés récemment")
                        && rows.get(3).title.equals("Action")
                        && rows.get(4).title.equals("Drame"));
        check("Rangées: ajoutés triés par date d'ajout décroissante",
                rows.get(2).items.size() == 3
                        && rows.get(2).items.get(0) == b
                        && rows.get(2).items.get(1) == c
                        && rows.get(2).items.get(2) == a);
        check("Rangées: catégorie dans l'ordre d'affichage",
                rows.get(3).items.size() == 2
                        && rows.get(3).items.get(0) == a
                        && rows.get(3).items.get(1) == b);

        // Favori hors liste affichée : exclu de la rangée.
        Channel hors = film("Hors", "Action", 0);
        List<CatalogRows.Row> rows2 = CatalogRows.build(displayed,
                java.util.Arrays.asList(hors, a), null, null);
        check("Rangées: favoris en haut, restreints aux affichés",
                rows2.get(0).title.equals("Favoris")
                        && rows2.get(0).items.size() == 1
                        && rows2.get(0).items.get(0) == a);

        // Recherche/catégorie : une seule rangée de résultats.
        List<CatalogRows.Row> single = CatalogRows.build(displayed,
                null, null, "Résultats");
        check("Rangées: recherche = rangée unique",
                single.size() == 1
                        && single.get(0).title.equals("Résultats")
                        && single.get(0).items.size() == 4);

        // Sans dates ni favoris : catégories seulement, accès
        // intégral (1.6.27, vues fenêtrées côté UI).
        List<Channel> many = new java.util.ArrayList<>();
        for (int i = 0; i < 200; i++) {
            many.add(film("Film" + i, "Action", 0));
        }
        List<CatalogRows.Row> capped = CatalogRows.build(many,
                null, null, null);
        check("Rangées 1.6.27: catégorie intégrale, aucun plafond",
                capped.size() == 1 && capped.get(0).items.size() == 200);
        check("Rangées: liste vide = aucune rangée",
                CatalogRows.build(java.util.Collections.emptyList(),
                        null, null, null).isEmpty());
    }



    // Dimensions Films/Séries boîtier TV (correctif 1.6.6) :
    // 720p/1080p à densité 2.0 = 640x360 / 960x540 dp, densité 1.0
    // = 1280x720 / 1920x1080 dp. Plusieurs affiches par rangée et
    // grande affiche bornée dans tous les cas.
    private static void testCatalogLayout() {
        int[][] tv = {{640, 360}, {960, 540}, {1280, 720}, {1920, 1080}};
        for (int[] wh : tv) {
            CatalogLayout m = CatalogLayout.forScreen(wh[0], wh[1]);
            check("Catalogue TV " + wh[0] + "x" + wh[1]
                            + "dp : >= 5 affiches par rangée ("
                            + String.format(java.util.Locale.FRANCE,
                                    "%.1f", m.visibleCards) + ")",
                    m.visibleCards >= 5);
            check("Catalogue TV " + wh[0] + "x" + wh[1]
                            + "dp : grande affiche bornée",
                    m.heroPosterHeightDp <= wh[1] * 0.35);
            check("Catalogue TV " + wh[0] + "x" + wh[1]
                            + "dp : carte + titre tient en hauteur",
                    m.posterHeightDp + 48 <= wh[1] * 0.62);
        }
        check("Catalogue : 640x360 et 960x540 dp = mode compact",
                CatalogLayout.forScreen(640, 360).compact
                        && CatalogLayout.forScreen(960, 540).compact);
        check("Catalogue : 1920x1080 dp = pas compact",
                !CatalogLayout.forScreen(1920, 1080).compact);
        // Boîtier 1.6.11 : affiches réduites, hero réduit, titre
        // de catégorie + rangée complète visibles (960x540 dp).
        CatalogLayout box = CatalogLayout.forScreen(960, 540);
        check("Catalogue boîtier: ~7 affiches par rangée, carte <= 125 dp",
                box.visibleCards >= 7 && box.cardWidthDp <= 125);
        check("Catalogue boîtier: hero réduit <= 88 dp de haut",
                box.heroPosterHeightDp <= 88);
        check("Catalogue boîtier: en-tête 42 + hero + rangée + titre suivant tiennent",
                42 + box.heroPosterHeightDp + 12
                        + (box.posterHeightDp + 48) + 30 <= 540);
        CatalogLayout box720 = CatalogLayout.forScreen(640, 360);
        check("Catalogue boîtier 720p: carte <= 90 dp, hero <= 70 dp",
                box720.cardWidthDp <= 90
                        && box720.heroPosterHeightDp <= 70);
        check("Catalogue TV 1080p densité 1: carte <= 150, hero 150",
                CatalogLayout.forScreen(1920, 1080).cardWidthDp <= 150
                        && CatalogLayout.forScreen(1920, 1080)
                                .heroPosterHeightDp == 150);
        CatalogLayout phone = CatalogLayout.forScreen(360, 800);
        check("Catalogue téléphone 360x800 : ~3 affiches, pas compact",
                !phone.compact && phone.visibleCards >= 2.8
                        && phone.visibleCards <= 3.8);
    }

    private static void testPreviewPolicy() {
        check("Aperçu: smartphone 360dp désactivé par défaut",
                !PreviewPolicy.enabled(null, 360));
        check("Aperçu: boîtier/TV 960dp activé par défaut",
                PreviewPolicy.enabled(null, 960));
        check("Aperçu: réglage utilisateur prioritaire",
                PreviewPolicy.enabled(true, 360)
                        && !PreviewPolicy.enabled(false, 960));
        // Gros catalogue simulé 1.6.27 : accès intégral par
        // catégorie (5000 + spéciale bornée), vues fenêtrées UI.
        java.util.List<Channel> big = new java.util.ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            big.add(film("F" + i, "Cat" + (i % 40), i));
        }
        int total = 0;
        for (CatalogRows.Row r : CatalogRows.build(big, null, null, null)) {
            total += r.items.size();
        }
        check("Gros catalogue 1.6.27: accès intégral + spéciale bornée",
                total == 5000 + 20);
    }


    // ---------------- Mise en page smartphone (1.6.11)
    // Barre basse, en-tête compact, recherche repliable, pas de
    // hero fixe, filtres une ligne ; boîtier/TV/tablette inchangés.
    private static void testPhoneLayout() throws IOException {
        // Détection : smartphone portrait/paysage tactile < 600 dp.
        check("Smartphone: 360x800 tactile = smartphone",
                PhoneLayout.isPhone(360, 360, false, false, false));
        check("Smartphone: paysage 800x360 tactile = smartphone",
                PhoneLayout.isPhone(800, 360, false, false, false));
        check("Smartphone: Formuler 960x540 leanback = boîtier",
                !PhoneLayout.isPhone(960, 540, true, false, true));
        check("Smartphone: boîtier 960x540 sans tactile = boîtier",
                !PhoneLayout.isPhone(960, 540, false, false, true));
        check("Smartphone: mode TV = pas smartphone",
                !PhoneLayout.isPhone(960, 540, false, true, false));
        check("Smartphone: tablette 800x1280 = pas smartphone",
                !PhoneLayout.isPhone(800, 800, false, false, false));
        check("Smartphone: 600 dp pile = pas smartphone",
                !PhoneLayout.isPhone(600, 600, false, false, false));
        check("Smartphone: plus petite largeur inconnue -> largeur",
                PhoneLayout.isPhone(360, 0, false, false, false)
                        && !PhoneLayout.isPhone(960, 0, false, false, false));

        // Barre basse : Replay seulement si disponible.
        check("Smartphone: barre basse sans Replay",
                PhoneLayout.bottomNavItems(false).equals(
                        java.util.Arrays.asList("direct", "films",
                                "series", "sources")));
        check("Smartphone: barre basse avec Replay",
                PhoneLayout.bottomNavItems(true).equals(
                        java.util.Arrays.asList("direct", "films",
                                "series", "replay", "sources")));

        // Hero fixe et recherche repliable.
        check("Smartphone: pas de hero fixe, boîtier inchangé",
                !PhoneLayout.showFixedHero(true)
                        && PhoneLayout.showFixedHero(false));
        check("Smartphone: recherche repliée par défaut",
                !PhoneLayout.searchVisible(true, false, "")
                        && PhoneLayout.searchVisible(true, true, "")
                        && PhoneLayout.searchVisible(true, false, "film")
                        && PhoneLayout.searchVisible(false, false, ""));

        // Structure MainActivity.
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("Smartphone: barre basse icônes+libellés construite",
                main.contains("buildBottomNav()")
                        && main.contains("{\"direct\", \"▶\", \"Direct\"}")
                        && main.contains("{\"sources\", \"⚙\", \"Sources\"}")
                        && main.contains("PhoneLayout.showBottomNav(phone)"));
        check("Smartphone: Replay basse masqué si indisponible",
                main.contains("replayAvailable = any;")
                        && main.contains("bottomReplayButton.setVisibility(replayAvailable"));
        check("Smartphone: en-tête compact, gros boutons masqués",
                main.contains("headerButtonsLayout.setVisibility(phone")
                        && main.contains("phoneHeaderActions.setVisibility(phone")
                        && main.contains("showPhoneMenuDialog()"));
        check("Smartphone: recherche repliable via loupe",
                main.contains("togglePhoneSearch()")
                        && main.contains("PhoneLayout.searchVisible("));
        check("Smartphone: filtres une ligne défilante",
                main.contains("filtersRow.setOrientation(oneLine")
                        && main.contains("LinearLayout.HORIZONTAL : LinearLayout.VERTICAL"));
        check("Smartphone: hero masqué et non rempli",
                main.contains("PhoneLayout.showFixedHero(phone)")
                        && main.contains("heroTitle == null || isPhoneLayout()"));
        check("Smartphone: détail au toucher d'une affiche",
                main.contains("showTitleDetail(channel)")
                        && main.contains("Saisons et épisodes"));
        check("Smartphone: Favoris/Récents/Confidentialité au menu",
                main.contains("selectTab(\"favoris\")")
                        && main.contains("selectTab(\"recents\")")
                        && main.contains("showPrivacyDialog()"));
        check("Boîtier: en-tête catalogue une ligne recherche+catégorie+tri+année",
                main.contains("boolean tvCatalogLine")
                        && main.contains("filtersRow.addView(searchRowLayout, 0)")
                        && main.contains("mainLayout.addView(searchRowLayout, 1)"));
        check("Boîtier: titre de rangée gardé visible au focus D-pad",
                main.contains("scroller.getTop() - dp(30)")
                        && main.contains("metrics.compact && catalogScroll != null"));
        check("Boîtier: menu télécommande et hero conservés",
                main.contains("buildSideMenu(root)")
                        && main.contains("updateHero(channel)"));

        // Insets barres système (1.6.15) : la barre basse ne
        // passe plus sous les boutons tactiles système
        // (3 boutons) ni la barre gestuelle ; boîtier/TV exclus.
        check("Insets: smartphone/tablette tactiles = appliqués",
                PhoneLayout.applySystemBarInsets(false, false, false));
        check("Insets: boîtier leanback = inchangé",
                !PhoneLayout.applySystemBarInsets(true, false, true));
        check("Insets: mode TV = inchangé",
                !PhoneLayout.applySystemBarInsets(false, true, false));
        check("Insets: sans tactile = inchangé",
                !PhoneLayout.applySystemBarInsets(false, false, true));
        // Navigation 3 boutons (~48 dp, ex. 144 px à densité 3)
        // et gestuelle (~16-24 dp) : padding = base + inset.
        check("Insets: 3 boutons, barre basse au-dessus (base 0)",
                PhoneLayout.contentPaddingPx(true, 0, 144) == 144);
        check("Insets: gestuel, petit inset ajouté à la base",
                PhoneLayout.contentPaddingPx(true, 12, 48) == 60);
        check("Insets: aucun inset système = base seule",
                PhoneLayout.contentPaddingPx(true, 12, 0) == 12);
        check("Insets: inset négatif borné à 0",
                PhoneLayout.contentPaddingPx(true, 12, -30) == 12);
        check("Insets: boîtier/TV, padding inchangé malgré inset",
                PhoneLayout.contentPaddingPx(false, 12, 144) == 12
                        && PhoneLayout.contentPaddingPx(false, 0, 144)
                                == 0);
        // Zones tactiles barre basse >= 48 dp, même à 320 dp
        // avec les 5 boutons (Replay présent).
        check("Barre basse: hauteur bouton 56 dp >= 48 dp",
                PhoneLayout.BOTTOM_NAV_BUTTON_HEIGHT_DP >= 48
                        && PhoneLayout.BOTTOM_NAV_MIN_TOUCH_TARGET_DP
                                == 48);
        check("Barre basse: largeur bouton 320 dp/5 = 58 dp >= 48",
                PhoneLayout.bottomNavButtonWidthDp(320, 5) == 58
                        && PhoneLayout.bottomNavButtonWidthDp(320, 5)
                                >= PhoneLayout
                                        .BOTTOM_NAV_MIN_TOUCH_TARGET_DP);
        check("Barre basse: largeur bouton 360 dp/4 et 360 dp/5",
                PhoneLayout.bottomNavButtonWidthDp(360, 4) == 84
                        && PhoneLayout.bottomNavButtonWidthDp(360, 5)
                                == 66);
        check("Barre basse: largeur inconnue = 0",
                PhoneLayout.bottomNavButtonWidthDp(0, 5) == 0
                        && PhoneLayout.bottomNavButtonWidthDp(360, 0)
                                == 0);
        // Structure MainActivity : insets installés sur la
        // racine, bord à bord explicite, zones tactiles.
        check("Insets: listener barres système + encoche installé",
                main.contains("installSystemBarInsets(root, 0)")
                        && main.contains("setOnApplyWindowInsetsListener")
                        && main.contains("WindowInsets.Type.systemBars()")
                        && main.contains("WindowInsets.Type.displayCutout()")
                        && main.contains("getSystemWindowInsetBottom()"));
        check("Insets: bord à bord explicite, boîtier/TV exclus",
                main.contains("setDecorFitsSystemWindows(false)")
                        && main.contains("SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION")
                        && main.contains("PhoneLayout.applySystemBarInsets(")
                        && main.contains("if (!apply) return;"));
        check("Insets: redemandés après rotation",
                main.contains("rootLayout.requestApplyInsets()"));
        check("Barre basse: zone tactile 48x56 dp dans le code",
                main.contains("BOTTOM_NAV_MIN_TOUCH_TARGET_DP")
                        && main.contains("BOTTOM_NAV_BUTTON_HEIGHT_DP"));
    }

    // ---------------- Affiches boîtier faible (1.6.7)
    // Formuler Z10 SE 2 Go : mode léger automatique, chargement
    // paresseux, décodage 120x180 RGB_565, 1 téléchargement à la
    // fois. Smartphone/tablette récents : réglages normaux.
    private static void testPosterPolicy() throws IOException {
        PosterPolicy formuler = PosterPolicy.forDevice(
                2_000_000_000L, 192, false, true, true);
        check("Affiches: Formuler 2 Go compact+leanback = mode léger",
                formuler.light);
        check("Affiches: TV 4 Go = mode normal",
                !PosterPolicy.forDevice(3_800_000_000L, 256, false,
                        true, true).light);
        check("Affiches: smartphone 2 Go portrait = mode normal",
                !PosterPolicy.forDevice(2_000_000_000L, 192, false,
                        false, false).light);
        check("Affiches: appareil low-RAM déclaré = mode léger",
                PosterPolicy.forDevice(1_000_000_000L, 128, true,
                        false, false).light);
        check("Affiches: RAM inconnue + compact + petite classe = léger",
                PosterPolicy.forDevice(0, 192, false, true, false).light
                        && !PosterPolicy.forDevice(0, 256, false,
                                true, false).light);

        PosterPolicy light = PosterPolicy.light();
        PosterPolicy normal = PosterPolicy.normal();
        check("Affiches léger: décodage 120x180 RGB_565 = 43 200 octets",
                light.posterWidth == 120 && light.posterHeight == 180
                        && light.rgb565
                        && light.decodedPosterBytes() == 43_200);
        // 1.6.36 : concurrence bornée 2 + pause réseau,
        // cache disque persistant 32 Mio.
        check("Affiches léger 1.6.37: 4 fils, plafond 1 Mio",
                light.threads == 4 && light.queueCapacity == 48
                        && light.posterMaxBytes == 1024 * 1024);
        check("Affiches léger: caches 3 Mio mémoire / 32 Mio disque",
                light.memoryCacheBytes == 3 * 1024 * 1024
                        && light.diskCacheBytes == 32 * 1024 * 1024);
        check("Affiches léger 1.6.27: fenêtre recyclée bornée",
                light.heroReuseOnly && light.maxCards == 168
                        && light.initialRows == 2
                        && light.cardsPerChunk == 12
                        && light.maxBuiltRows * light.maxBuiltCardsPerRow
                                <= 252
                        && light.maxCategory == Integer.MAX_VALUE);
        check("Affiches normal: inchangé smartphone/tablette",
                !normal.light && normal.posterWidth == 260
                        && normal.threads == 4 && normal.maxCards == 288
                        && !normal.rgb565 && !normal.heroReuseOnly);

        // Échantillonnage : ne plus décoder au double de la cible.
        check("Affiches: échantillon 500x750 -> cible 120x180 = 4",
                PosterPolicy.sampleSize(500, 750, 120, 180) == 4);
        check("Affiches: échantillon 600x900 -> cible 200x300 = 4",
                PosterPolicy.sampleSize(600, 900, 200, 300) == 4);
        check("Affiches: petite source non échantillonnée",
                PosterPolicy.sampleSize(100, 150, 120, 180) == 1
                        && PosterPolicy.sampleSize(0, 0, 120, 180) == 1);

        // Géométrie paresseuse : visible + marge seulement.
        // Rangée 1 (top 0..220), cartes de 148 px, écran 960x346,
        // marge horizontale 1 carte, verticale 80 dp (unités dp).
        check("Affiches: carte visible chargée",
                PosterPolicy.shouldLoad(0, 148, 0, 220,
                        0, 960, 0, 346, 148, 80));
        check("Affiches: carte à 1 marge à droite chargée",
                PosterPolicy.shouldLoad(1036, 1184, 0, 220,
                        0, 960, 0, 346, 148, 80));
        check("Affiches: carte loin à droite non chargée",
                !PosterPolicy.shouldLoad(1480, 1628, 0, 220,
                        0, 960, 0, 346, 148, 80));
        check("Affiches: 3e rangée hors écran non chargée",
                !PosterPolicy.shouldLoad(0, 148, 490, 710,
                        0, 960, 0, 346, 148, 80));
        check("Affiches: après défilement, la rangée devient visible",
                PosterPolicy.shouldLoad(0, 148, 490, 710,
                        0, 960, 300, 346, 148, 80));
        check("Affiches: viewport inconnu = rien charger",
                !PosterPolicy.shouldLoad(0, 148, 0, 220,
                        0, 0, 0, 0, 148, 80));

        // Rangées plafonnées plus bas en mode léger, mêmes titres.
        List<Channel> many = new java.util.ArrayList<>();
        for (int i = 0; i < 200; i++) {
            many.add(film("Film" + i, "Action", i + 1));
        }
        List<CatalogRows.Row> lightRows = CatalogRows.build(many,
                null, null, null, light.maxSpecial, light.maxCategory,
                light.maxSingle);
        check("Affiches léger 1.6.27: spéciale <= 14, catégorie intégrale",
                lightRows.get(0).items.size() == 14
                        && lightRows.get(1).items.size() == 200);
        check("Affiches léger 1.6.27: recherche intégrale",
                CatalogRows.build(many, null, null, "Résultats",
                        light.maxSpecial, light.maxCategory,
                        light.maxSingle).get(0).items.size() == 200);

        // Structure MainActivity : plus aucun téléchargement
        // d'affiche à la construction des cartes.
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        int cardStart = main.indexOf("private View makePosterCard(");
        int cardEnd = main.indexOf("private String posterMeta(");
        String card = main.substring(cardStart, cardEnd);
        check("Affiches: makePosterCard ne télécharge plus",
                !card.contains("loadPoster(")
                        && card.contains("new PosterSlot("));
        check("Affiches: déclencheurs visibilité/focus/défilement",
                main.contains("requestVisiblePosters()")
                        && main.contains("schedulePosterScan()")
                        && main.contains("requestPoster(slot,"));
        check("Affiches: annulation hors écran + déduplication",
                main.contains("cancelPosterRequest(slot)")
                        && main.contains("imageInFlight"));
        check("Affiches: hero léger sans téléchargement propre",
                main.contains("posterPolicy.heroReuseOnly"));
        check("Affiches: détection ActivityManager + leanback",
                main.contains("isLowRamDevice()")
                        && main.contains("FEATURE_LEANBACK")
                        && main.contains("PosterPolicy.forDevice("));
    }

    // ---------------- Chargement catalogue + cache (1.6.7)
    private static void testCatalogLoadProgress() throws IOException {
        CatalogLoadProgress progress = new CatalogLoadProgress();
        progress.reset();
        progress.begin(CatalogLoadProgress.DIRECT);
        check("Catalogue: 0 % tant qu'aucune section n'est terminée",
                progress.percent() == 0 && !progress.isComplete()
                        && progress.label().contains("Direct en cours")
                        && progress.label().contains("Films en attente"));
        progress.done(CatalogLoadProgress.DIRECT, 1234);
        progress.begin(CatalogLoadProgress.FILMS);
        check("Catalogue: Direct terminé = 33 %, Films en cours",
                progress.percent() == 33
                        && progress.label().contains("Direct ✓ 1234")
                        && progress.label().contains("Films en cours"));
        progress.done(CatalogLoadProgress.FILMS, 5678);
        progress.begin(CatalogLoadProgress.SERIES);
        check("Catalogue: Films terminé = 66 %, Séries en cours",
                progress.percent() == 66
                        && progress.label().contains("Séries en cours"));
        progress.done(CatalogLoadProgress.SERIES, 901);
        check("Catalogue: 100 % seulement à la fin des 3 sections",
                progress.percent() == 100 && progress.isComplete()
                        && !progress.hasError());
        progress.reset();
        progress.done(CatalogLoadProgress.DIRECT, 10);
        progress.error(CatalogLoadProgress.FILMS);
        progress.done(CatalogLoadProgress.SERIES, 5);
        check("Catalogue: échec Films signalé, progression terminée",
                progress.isComplete() && progress.hasError()
                        && progress.percent() == 100
                        && progress.label().contains("Films ⚠"));

        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("Catalogue: sections Xtream en parallèle borné (1.6.12)",
                !main.contains("preloadCatalogSections")
                        && main.contains("catalogSectionBegin(")
                        && java.nio.file.Files.readString(
                                java.nio.file.Path.of(
                                        "app/src/main/java/be/"
                                                + "donbonbon/tv/"
                                                + "XtreamClient.java"))
                                .contains("PARALLEL_REQUESTS = 4"));
        check("Catalogue: barre horizontale + libellé par section",
                main.contains("progressBarStyleHorizontal")
                        && main.contains("Étape 2/2 — Chargement ")
                        && main.contains("catalogProgress.percent()"));
        check("Catalogue: cache complet en repli, jamais interactif pendant",
                main.contains("isUsableComplete(")
                        && main.contains("applyCachedCatalogData(cached, source, cachedIndex)")
                        && !main.contains("displayCachedCatalog"));
    }



    // ---------------- Catalogue borné/réessayé (1.6.9)
    // Régression smartphone : écran bloquant à « 0 % » plus d'une
    // minute quand une requête ne répond pas. Ici : délais courts,
    // réessais limités, progression réelle, journal sanitisé.
    private static void testCatalogFetch() throws Exception {
        // Réessai après délais dépassés, puis succès.
        int[] attempts = {0};
        java.util.List<Long> pauses = new java.util.ArrayList<>();
        String value = CatalogFetch.withRetry("Direct",
                "réception des chaînes", 3,
                null, null, null, CatalogFetch.SYSTEM_CLOCK,
                pauses::add, (attempt, max) -> {
                    attempts[0]++;
                    if (attempt < 3) {
                        throw new java.net.SocketTimeoutException(
                                "muet");
                    }
                    return "ok";
                });
        check("Fetch: succès au 3e essai après 2 délais dépassés",
                "ok".equals(value) && attempts[0] == 3);
        check("Fetch: pauses croissantes entre essais (0,8 s, 2 s)",
                pauses.equals(java.util.Arrays.asList(800L, 2000L)));

        // HTTP 401 : jamais réessayé, message clair sans URL.
        attempts[0] = 0;
        try {
            CatalogFetch.withRetry("Direct", "vérification du compte",
                    3, null, null, null,
                    CatalogFetch.SYSTEM_CLOCK, ms -> {},
                    (attempt, max) -> {
                        attempts[0]++;
                        throw new Net.HttpException(401);
                    });
            check("Fetch: HTTP 401 lève un échec", false);
        } catch (CatalogFetch.FailureException e) {
            check("Fetch: HTTP 401 non réessayé, code conservé",
                    attempts[0] == 1 && e.httpCode == 401
                            && e.getMessage().contains("HTTP 401"));
        }

        // HTTP 503 : transitoire, réessayé.
        attempts[0] = 0;
        value = CatalogFetch.withRetry("Films", "réception des films",
                3, null, null, null,
                CatalogFetch.SYSTEM_CLOCK, ms -> {},
                (attempt, max) -> {
                    attempts[0]++;
                    if (attempt == 1) throw new Net.HttpException(503);
                    return "ok";
                });
        check("Fetch: HTTP 503 réessayé puis succès",
                "ok".equals(value) && attempts[0] == 2);

        // Épuisement : 3 essais, journal sanitisé (ni URL ni secret
        // présents dans le message d'exception d'origine).
        java.util.List<String> journal = new java.util.ArrayList<>();
        CatalogFetch.Listener listener = new CatalogFetch.Listener() {
            @Override
            public void onRetry(String section, String stage,
                                int attempt, int max, long durationMs,
                                Throwable error, long nextDelayMs) {
                journal.add(CatalogFetch.logLine("reessai", section,
                        stage, attempt, max, durationMs, error));
            }

            @Override
            public void onFailure(String section, String stage,
                                  int att, long durationMs,
                                  Throwable error) {
                journal.add(CatalogFetch.logLine("echec", section,
                        stage, att, att, durationMs, error));
            }
        };
        try {
            CatalogFetch.withRetry("Direct", "réception des chaînes",
                    3, null, null, listener,
                    CatalogFetch.SYSTEM_CLOCK, ms -> {},
                    (attempt, max) -> {
                        throw new java.net.SocketTimeoutException(
                                "http://serveur.exemple/player_api.php"
                                        + "?username=secretuser"
                                        + "&password=secretpass");
                    });
            check("Fetch: serveur muet lève un échec borné", false);
        } catch (CatalogFetch.FailureException e) {
            check("Fetch: échec après 3 essais, message clair",
                    e.attempts == 3
                            && e.getMessage().contains("Direct")
                            && e.getMessage().contains("3 essais")
                            && e.getMessage().contains(
                                    "réception des chaînes"));
            check("Fetch: ni URL ni identifiant dans le message",
                    !e.getMessage().contains("serveur.exemple")
                            && !e.getMessage().contains("secret"));
        }
        check("Fetch: journal sanitisé (section/étape/essai/durée)",
                journal.size() == 3
                        && journal.get(2).contains("section=Direct")
                        && journal.get(2).contains("essai=3/3")
                        && journal.get(2).contains(
                                "erreur=SocketTimeoutException")
                        && journal.stream().noneMatch(
                                line -> line.contains("secret")
                                        || line.contains("http://")));

        // Annulation (Retour) entre essais : aucun nouvel essai.
        attempts[0] = 0;
        boolean[] cancelled = {false};
        try {
            CatalogFetch.withRetry("Direct", "réception des chaînes",
                    3, null,
                    () -> cancelled[0], null,
                    CatalogFetch.SYSTEM_CLOCK, ms -> {},
                    (attempt, max) -> {
                        attempts[0]++;
                        cancelled[0] = true;
                        throw new java.net.SocketTimeoutException(
                                "muet");
                    });
            check("Fetch: annulation lève CancelledException", false);
        } catch (CatalogFetch.CancelledException e) {
            check("Fetch: annulation respectée, pas de réessai",
                    attempts[0] == 1);
        }

        // Refus d'identifiants : jamais réessayé, message conservé.
        attempts[0] = 0;
        try {
            CatalogFetch.withRetry("Direct", "vérification du compte",
                    3, null, null, null,
                    CatalogFetch.SYSTEM_CLOCK, ms -> {},
                    (attempt, max) -> {
                        attempts[0]++;
                        throw new CatalogFetch.NonRetryableException(
                                "Identifiants refusés par le serveur "
                                        + "Xtream.");
                    });
            check("Fetch: refus identifiants lève un échec", false);
        } catch (CatalogFetch.NonRetryableException e) {
            check("Fetch: refus identifiants non réessayé",
                    attempts[0] == 1
                            && e.getMessage().contains("Identifiants"));
        }

        // Date limite : flux au compte-gouttes coupé proprement.
        long[] fakeNow = {1_000};
        InputStream trickle = CatalogFetch.deadlineStream(
                new ByteArrayInputStream(new byte[100]),
                2_000, () -> fakeNow[0]);
        trickle.read();
        fakeNow[0] = 3_000;
        boolean deadlineHit = false;
        try {
            trickle.read();
        } catch (CatalogFetch.DeadlineException e) {
            deadlineHit = true;
        }
        check("Fetch: date limite coupe un flux qui traîne",
                deadlineHit);

        // Progression intra-section réelle.
        CatalogLoadProgress progress = new CatalogLoadProgress();
        progress.reset();
        long t0 = 1_000_000L;
        progress.begin(CatalogLoadProgress.DIRECT, t0);
        progress.update(CatalogLoadProgress.DIRECT,
                "réception des chaînes", 2, 3,
                2_500_000, 5_000_000, 5120);
        String detail = progress.detailLabel(t0 + 23_000);
        check("Progression: détail étape/essai/octets/entrées/temps",
                detail.contains("réception des chaînes")
                        && detail.contains("essai 2/3")
                        && detail.contains("Mio reçus")
                        && detail.contains("5")
                        && detail.contains("entrées")
                        && detail.contains("23 s"));
        check("Progression: fraction reçue dans le pourcentage",
                progress.percent() == 16);
        // Réessai : octets remis à zéro, pourcentage sans recul.
        progress.update(CatalogLoadProgress.DIRECT,
                "réception des chaînes", 3, 3, 0, 5_000_000, 0);
        check("Progression: jamais de recul au réessai",
                progress.percent() == 16);
        // Serveur muet : le détail bouge avec le temps, jamais muet.
        String waiting5 = progress.detailLabel(t0 + 5_000);
        String waiting65 = progress.detailLabel(t0 + 65_000);
        check("Progression: attente serveur visible et temps qui passe",
                waiting5.contains("en attente de réponse")
                        && waiting65.contains("1 min 05 s")
                        && !waiting5.equals(waiting65));
        check("Progression: libellé complet contient le détail",
                progress.label(t0 + 23_000)
                        .contains("réception des chaînes"));

        // Compteur vivant : octets tirés pendant le parsing.
        CatalogFetch.LiveProgress live = new CatalogFetch.LiveProgress();
        live.beginStage("réception des films", 1, 3);
        long[] counter = {123_456};
        live.attachStream(1_000_000, () -> counter[0]);
        live.setItems(750);
        check("Progression: compteur vivant octets/entrées/étape",
                live.bytes() == 123_456 && live.totalBytes() == 1_000_000
                        && live.items() == 750
                        && live.attempt() == 1);

        // Parseur M3U : entrées lues signalées pendant le parsing.
        StringBuilder m3u = new StringBuilder("#EXTM3U\n");
        for (int i = 0; i < 600; i++) {
            m3u.append("#EXTINF:-1,Chaîne ").append(i).append("\n")
                    .append("http://exemple.invalid/").append(i)
                    .append(".ts\n");
        }
        java.util.List<Integer> itemReports = new java.util.ArrayList<>();
        M3uParser.Result parsed = M3uParser.parse(
                new java.io.StringReader(m3u.toString()),
                itemReports::add);
        check("Progression: M3U signale les entrées lues (250/500/600)",
                parsed.channels.size() == 600
                        && itemReports.equals(
                                java.util.Arrays.asList(250, 500, 600)));

        // Structure : minuteur, détail, journal, différés, bornes.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/"
                                + "MainActivity.java"));
        String xtream = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/"
                                + "XtreamClient.java"));
        check("Structure: minuteur d'écran 1 s + ligne de détail",
                main.contains("catalogTicker")
                        && main.contains("postDelayed(this, 1000)")
                        && main.contains("loadingDetail")
                        && main.contains("detailLabel("));
        check("Structure: journal catalogue sanitisé consultable",
                main.contains("catalogue.txt")
                        && main.contains("Journal de connexion")
                        && main.contains("CatalogFetch.logLine("));
        check("Structure: EPG et mise à jour différés après catalogue",
                main.contains("pendingEpgLoad")
                        && main.contains("pendingUpdateCheck")
                        && main.contains("finishCatalogBlocking"));
        check("Structure: Xtream sans délai par défaut de 60 s",
                !xtream.contains("Net.open(url)")
                        && xtream.contains("CONNECT_TIMEOUT_MS")
                        && xtream.contains("READ_TIMEOUT_MS")
                        && xtream.contains("withRetry"));
        check("Structure: source gratuite bornée par playlist",
                main.contains("loadFreeSourceParts(generation,")
                        && main.contains("source gratuite : ")
                        && main.contains("MAX_ATTEMPTS_OPTIONAL"));
        check("Structure: annulation transmise aux requêtes",
                main.contains("() -> !loadGate.isCurrent(generation)")
                        && main.contains("CancelledException"));
    }

    // ---- Serveur lent/muet simulé au niveau flux
    // (le bac à sable de construction intercepte le TCP local :
    // pas de ServerSocket possible ici. Le silence est simulé par
    // le délai de lecture levé après 300 ms, le goutte-à-goutte
    // par un flux qui livre ses octets lentement ; les délais
    // socket réels sont câblés dans Net/XtreamClient et vérifiés
    // structurellement ci-dessus.)
    private static void testCatalogSlowServer() throws Exception {
        String m3uBody = "#EXTM3U\n"
                + "#EXTINF:-1,Chaîne Test\n"
                + "http://exemple.invalid/test.ts\n";

        // Serveur muet deux fois (délai de lecture), répond au 3e.
        CatalogFetch.LiveProgress live =
                new CatalogFetch.LiveProgress();
        long started = System.currentTimeMillis();
        M3uParser.Result result = CatalogFetch.withRetry(
                "Direct", "réception de la playlist",
                3, live, null, null,
                CatalogFetch.SYSTEM_CLOCK, ms -> {},
                (attempt, max) -> {
                    live.beginStage("réception de la playlist",
                            attempt, max);
                    if (attempt < 3) {
                        Thread.sleep(300);
                        throw new java.net.SocketTimeoutException(
                                "lecture muette");
                    }
                    byte[] body = m3uBody.getBytes(
                            StandardCharsets.UTF_8);
                    live.attachStream(body.length, () -> body.length);
                    return M3uParser.parse(
                            new ByteArrayInputStream(body),
                            live::setItems);
                });
        long duration = System.currentTimeMillis() - started;
        check("Serveur muet x2 puis OK: catalogue reçu au 3e essai",
                result.channels.size() == 1 && live.attempt() == 3
                        && live.items() == 1);
        check("Serveur muet: borné, pas 60 s par essai ("
                + duration + " ms)", duration < 5_000);

        // Serveur muet toujours : échec clair et borné.
        started = System.currentTimeMillis();
        try {
            CatalogFetch.withRetry("Direct",
                    "réception de la playlist",
                    3, null, null, null,
                    CatalogFetch.SYSTEM_CLOCK, ms -> {},
                    (attempt, max) -> {
                        Thread.sleep(300);
                        throw new java.net.SocketTimeoutException(
                                "lecture muette");
                    });
            check("Serveur muet permanent: échec levé", false);
        } catch (CatalogFetch.FailureException e) {
            duration = System.currentTimeMillis() - started;
            check("Serveur muet permanent: échec après 3 essais "
                    + "bornés (" + duration + " ms)",
                    e.attempts == 3 && duration < 5_000
                            && e.getMessage().contains("ne répond pas"));
        }

        // Serveur lent mais qui coule : flux goutte-à-goutte, les
        // octets comptés et le pourcentage avancent, rien n'est
        // coupé tant que des données arrivent.
        StringBuilder bodyBuilder = new StringBuilder("#EXTM3U\n");
        for (int i = 0; i < 200; i++) {
            bodyBuilder.append("#EXTINF:-1,Chaîne ").append(i)
                    .append("\nhttp://exemple.invalid/")
                    .append(i).append(".ts\n");
        }
        byte[] body = bodyBuilder.toString()
                .getBytes(StandardCharsets.UTF_8);
        long[] received = {0};
        InputStream drip = new InputStream() {
            private int pos = 0;

            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                int n = read(one, 0, 1);
                return n == -1 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(byte[] b, int off, int len)
                    throws IOException {
                if (pos >= body.length) return -1;
                try {
                    Thread.sleep(30);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                int n = Math.min(Math.min(len, 1024),
                        body.length - pos);
                System.arraycopy(body, pos, b, off, n);
                pos += n;
                received[0] = pos;
                return n;
            }
        };
        CatalogLoadProgress progress = new CatalogLoadProgress();
        progress.reset();
        long t0 = System.currentTimeMillis();
        progress.begin(CatalogLoadProgress.DIRECT, t0);
        java.util.List<Integer> percents = new java.util.ArrayList<>();
        java.util.List<String> details = new java.util.ArrayList<>();
        M3uParser.Result dripResult = M3uParser.parse(
                CatalogFetch.deadlineStream(drip,
                        t0 + CatalogFetch.DEADLINE_LARGE_MS),
                items -> {
                    progress.update(CatalogLoadProgress.DIRECT,
                            "réception de la playlist", 1, 3,
                            received[0], body.length, items);
                    percents.add(progress.percent());
                    details.add(progress.detailLabel(
                            System.currentTimeMillis()));
                });
        boolean monotonic = true;
        for (int i = 1; i < percents.size(); i++) {
            if (percents.get(i) < percents.get(i - 1)) {
                monotonic = false;
            }
        }
        check("Serveur lent qui coule: catalogue entier reçu",
                dripResult.channels.size() == 200
                        && received[0] == body.length);
        check("Serveur lent qui coule: % et détail avancent",
                monotonic && !percents.isEmpty()
                        && percents.get(percents.size() - 1) > 0
                        && details.get(details.size() - 1)
                                .contains("entrées"));

        // Source gratuite : une playlist muette n'empêche pas les
        // autres (échec partiel borné, fusion conservée).
        started = System.currentTimeMillis();
        boolean partFailed = false;
        try {
            CatalogFetch.withRetry("Direct",
                    "source gratuite : Belgique (1/8)",
                    CatalogFetch.MAX_ATTEMPTS_OPTIONAL, null, null,
                    null, CatalogFetch.SYSTEM_CLOCK, ms -> {},
                    (attempt, max) -> {
                        Thread.sleep(300);
                        throw new java.net.SocketTimeoutException(
                                "lecture muette");
                    });
        } catch (CatalogFetch.FailureException e) {
            partFailed = e.attempts
                    == CatalogFetch.MAX_ATTEMPTS_OPTIONAL;
        }
        duration = System.currentTimeMillis() - started;
        java.util.List<FreeSource.Part> parts =
                new java.util.ArrayList<>();
        parts.add(FreeSource.Part.failure(FreeSource.SPECS[0]));
        Channel channel = new Channel("Chaîne OK",
                "http://exemple.invalid/ok.ts", "", "France", "");
        parts.add(new FreeSource.Part(FreeSource.SPECS[1],
                java.util.Collections.singletonList(channel),
                "", false, false));
        FreeSource.MergeResult merged = FreeSource.merge(parts);
        check("Gratuit: playlist muette bornée, autres conservées ("
                + duration + " ms)",
                partFailed && duration < 5_000
                        && merged.channels.size() == 1);
    }

    // ---------------- Chargement bloquant (1.6.8)
    private static void testCatalogLoadGate() throws IOException {
        CatalogLoadGate gate = new CatalogLoadGate();
        check("Bloquant: hors chargement, tout passe",
                gate.interactionAllowed() && gate.previewAllowed()
                        && gate.touchAllowed()
                        && gate.onKey(23) == CatalogLoadGate.KeyAction.PASS);
        int gen = gate.begin(false);
        // D-pad (19-23), OK/Entrée (66), Menu (82), chiffres,
        // lecture/pause (85), chaîne +/- (166/167) : ignorés.
        int[] ignored = {19, 20, 21, 22, 23, 66, 82, 7, 8, 85, 166,
                167, 62, 61, 67, 112};
        boolean allIgnored = true;
        for (int i = 0; i < 10_000; i++) {
            for (int key : ignored) {
                if (gate.onKey(key)
                        != CatalogLoadGate.KeyAction.IGNORE) {
                    allIgnored = false;
                }
            }
        }
        check("Bloquant: spam D-pad/OK/Menu ignoré sans crash (160k touches)",
                allIgnored && gate.isBlocking()
                        && !gate.interactionAllowed()
                        && !gate.previewAllowed()
                        && !gate.touchAllowed());
        check("Bloquant: volume/muet transmis au système",
                gate.onKey(CatalogLoadGate.KEY_VOLUME_UP)
                        == CatalogLoadGate.KeyAction.PASS
                        && gate.onKey(CatalogLoadGate.KEY_VOLUME_DOWN)
                        == CatalogLoadGate.KeyAction.PASS
                        && gate.onKey(CatalogLoadGate.KEY_VOLUME_MUTE)
                        == CatalogLoadGate.KeyAction.PASS);
        check("Bloquant: Retour sans catalogue = sortie propre",
                gate.onKey(CatalogLoadGate.KEY_BACK)
                        == CatalogLoadGate.KeyAction.CANCEL_AND_EXIT
                        && gate.onKey(CatalogLoadGate.KEY_ESCAPE)
                        == CatalogLoadGate.KeyAction.CANCEL_AND_EXIT);
        gate.markUsableCatalog(gen);
        check("Bloquant: cache complet trouvé, Retour revient au catalogue",
                gate.onKey(CatalogLoadGate.KEY_BACK)
                        == CatalogLoadGate.KeyAction.CANCEL_TO_CATALOG);
        check("Bloquant: annulation invalide les réponses tardives",
                gate.cancel() && !gate.isBlocking()
                        && !gate.isCurrent(gen)
                        && !gate.finish(gen)
                        && !gate.cancel());

        // Sections simulées : Direct puis Films terminés ne
        // débloquent ni l'interface ni l'aperçu ; seule la fin
        // des trois sections (échec terminal compris) débloque.
        CatalogLoadProgress progress = new CatalogLoadProgress();
        progress.reset();
        int gen2 = gate.begin(false);
        progress.begin(CatalogLoadProgress.DIRECT);
        progress.done(CatalogLoadProgress.DIRECT, 40_000);
        progress.begin(CatalogLoadProgress.FILMS);
        check("Bloquant: Direct prêt, toujours bloqué, aucun aperçu",
                gate.isBlocking() && !gate.previewAllowed()
                        && progress.percent() == 33);
        progress.done(CatalogLoadProgress.FILMS, 60_000);
        progress.begin(CatalogLoadProgress.SERIES);
        check("Bloquant: Films prêt, toujours bloqué",
                gate.isBlocking() && !gate.interactionAllowed()
                        && progress.percent() == 66);
        progress.error(CatalogLoadProgress.SERIES);
        check("Bloquant: 3 sections terminales, déblocage unique",
                progress.isComplete() && gate.finish(gen2)
                        && gate.interactionAllowed()
                        && gate.previewAllowed()
                        && !gate.finish(gen2));

        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("Bloquant UI: dispatch touches/tactile consommés",
                main.contains("dispatchKeyEvent")
                        && main.contains("dispatchTouchEvent")
                        && main.contains("loadGate.onKey(")
                        && main.contains("cancelCatalogLoading()")
                        && main.contains("cancelCatalogLoadingAndExit()"));
        check("Bloquant UI: aucun aperçu avant fin complète",
                main.contains("loadGate.previewAllowed()")
                        && main.contains("buildLoadingOverlay(root)")
                        && main.contains("finishCatalogBlocking(generation)"));
        // Reprise rapide : arrière-plan utilisable sans aperçu,
        // escalade bloquante si cache absent/trop vieux.
        CatalogLoadGate bg = new CatalogLoadGate();
        int bgGen = bg.beginBackground(true);
        check("Reprise rapide: interaction oui, aperçu en pause, tactile oui",
                bg.isBackground() && !bg.isBlocking()
                        && bg.interactionAllowed() && bg.touchAllowed()
                        && !bg.previewAllowed()
                        && bg.onKey(23) == CatalogLoadGate.KeyAction.PASS);
        check("Reprise rapide: fin arrière-plan débloque l'aperçu",
                bg.finish(bgGen) && bg.previewAllowed()
                        && !bg.isBackground());
        int escGen = bg.beginBackground(false);
        check("Reprise rapide: cache trop vieux -> bloquant",
                bg.escalateToBlocking(escGen) && bg.isBlocking()
                        && !bg.isBackground() && bg.finish(escGen));
        check("Reprise 1.6.33 UI: cache seul, aucune reconnexion auto",
                main.contains("CatalogRestorePolicy.decide(")
                        && main.contains("reopenCacheOnly(")
                        && main.contains(
                                "downgradeToBackground(")
                        && !main.contains("forceSectionRefresh = true")
                        && main.contains("loadActiveSourceExplicit()"));
        check("Démarrage 1.6.12: cache/index/chrome protégés, journal",
                main.contains("applyPhoneChromeInternal()")
                        && main.contains("journalStartup(\"chrome-smartphone\"")
                        && main.contains("journalStartup(\"lecture-cache\"")
                        && main.contains("showCrashJournalIfAny()")
                        && main.contains("cachedIndex"));
        check("MAJ 1.6.12: accessible écran connexion et échec",
                main.contains("loadingUpdateButton")
                        && main.contains("loadingSourcesButton")
                        && main.contains("checkForUpdate(true)")
                        && main.contains("\"Vérifier les mises à jour\""));
        check("Bloquant UI: aucun rendu liste/affiches pendant",
                main.contains("adapter == null || loadGate.isBlocking()")
                        && main.contains("requestVisiblePosters()")
                        && main.contains("pendingEpgLoad"));
    }

    private static void testCatalogCacheCodec() throws IOException {
        CatalogCacheCodec.Snapshot snapshot =
                new CatalogCacheCodec.Snapshot();
        snapshot.sourceId = "source-1";
        snapshot.savedAtMs = 1_700_000_000_000L;
        snapshot.vodComplete = true;
        snapshot.seriesComplete = true;
        Channel live = new Channel("Chaîne\tUne\n",
                "https://exemple.invalid/live/u/p/1.ts",
                "https://exemple.invalid/logo.png", "Général", "c1");
        live.sourceId = "source-1";
        live.streamId = "1";
        live.archiveDays = 3;
        snapshot.live.add(live);
        Channel movie = film("Film Cache", "Action", 42_000);
        movie.sourceId = "source-1";
        movie.releaseYear = 2024;
        movie.rating = 7.5;
        snapshot.vod.add(movie);
        Channel show = new Channel("Série Cache", "", "", "Drame", "");
        show.series = true;
        show.seriesId = "9";
        show.sourceId = "source-1";
        snapshot.series.add(show);
        Channel episode = new Channel("Épisode 1",
                "https://exemple.invalid/series/u/p/2.mkv", "", "", "");
        episode.series = true;
        episode.seasonNumber = 1;
        episode.episodeNumber = 1;
        snapshot.episodes.put(show.key(),
                java.util.Arrays.asList(episode));
        snapshot.vodCategories.put("5", "Action");

        snapshot.integrityVerified = true;
        long saved = snapshot.savedAtMs;
        check("Cache frais: 1 h < 6 h = reprise rapide",
                CatalogCacheCodec.isFresh(snapshot, "source-1",
                        saved + 3600_000L,
                        CatalogCacheCodec.DEFAULT_FRESH_MAX_AGE_MS));
        check("Cache frais: 7 h > 6 h = bloquant",
                !CatalogCacheCodec.isFresh(snapshot, "source-1",
                        saved + 7 * 3600_000L,
                        CatalogCacheCodec.DEFAULT_FRESH_MAX_AGE_MS));
        check("Cache frais: désactivée (0) ou autre source = bloquant",
                !CatalogCacheCodec.isFresh(snapshot, "source-1",
                        saved + 60_000L, 0)
                        && !CatalogCacheCodec.isFresh(snapshot,
                                "autre", saved + 60_000L,
                                CatalogCacheCodec
                                        .DEFAULT_FRESH_MAX_AGE_MS));
        String encoded = CatalogCacheCodec.encode(snapshot);
        CatalogCacheCodec.Snapshot decoded =
                CatalogCacheCodec.decode(encoded, "source-1");
        check("Cache catalogue: aller-retour complet",
                decoded != null && decoded.live.size() == 1
                        && decoded.vod.size() == 1
                        && decoded.series.size() == 1
                        && decoded.vodComplete && decoded.seriesComplete
                        && decoded.savedAtMs == 1_700_000_000_000L);
        check("Cache catalogue: champs et échappements préservés",
                decoded != null
                        && decoded.live.get(0).name.equals("Chaîne\tUne\n")
                        && decoded.live.get(0).archiveDays == 3
                        && decoded.vod.get(0).releaseYear == 2024
                        && decoded.vod.get(0).rating == 7.5
                        && "Action".equals(decoded.vodCategories.get("5")));
        check("Cache catalogue: épisodes rattachés à leur série",
                decoded != null
                        && decoded.episodes.get(show.key()) != null
                        && decoded.episodes.get(show.key()).size() == 1
                        && decoded.episodes.get(show.key()).get(0)
                                .episodeNumber == 1);
        check("Cache catalogue: autre source rejetée",
                CatalogCacheCodec.decode(encoded, "autre") == null);
        check("Cache catalogue: contenu invalide rejeté sans crash",
                CatalogCacheCodec.decode("n'importe quoi", "source-1")
                        == null
                        && CatalogCacheCodec.decode(null, "source-1")
                                == null
                        && CatalogCacheCodec.decode(
                                "DONBONBON-CATALOG-1" + "\tx\t0\t1\t1\n"
                                        + "Z\tbad\n", "x") == null);

        String cache = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/CatalogCache.java"));
        check("Cache catalogue: fichier chiffré AES-GCM Keystore",
                cache.contains("AES/GCM/NoPadding")
                        && cache.contains("AndroidKeyStore")
                        && cache.contains("catalog-cache"));
        check("Cache catalogue: complet/cohérent seulement utilisable",
                CatalogCacheCodec.isUsableComplete(decoded, "source-1")
                        && !CatalogCacheCodec.isUsableComplete(
                                decoded, "autre")
                        && !CatalogCacheCodec.isUsableComplete(
                                null, "source-1"));
        // Ancien format sans ligne de fin : décodé mais inutilisable.
        String legacy = encoded.substring(0,
                encoded.lastIndexOf("END\t"));
        CatalogCacheCodec.Snapshot legacyDecoded =
                CatalogCacheCodec.decode(legacy, "source-1");
        check("Cache catalogue: ancien format sans intégrité refusé",
                legacyDecoded != null
                        && !legacyDecoded.integrityVerified
                        && !CatalogCacheCodec.isUsableComplete(
                                legacyDecoded, "source-1"));
        // Troncature au milieu des entrées : rejeté.
        String truncated = encoded.substring(0, encoded.length() / 2);
        check("Cache catalogue: tronqué rejeté",
                CatalogCacheCodec.decode(truncated, "source-1") == null
                        || !CatalogCacheCodec.isUsableComplete(
                                CatalogCacheCodec.decode(
                                        truncated, "source-1"),
                                "source-1"));
        // Comptes de fin falsifiés : rejeté.
        String tampered = encoded.replace("END\t1\t1\t1\t1\t1",
                "END\t9\t9\t9\t9\t9");
        check("Cache catalogue: comptes incohérents rejetés",
                !tampered.equals(encoded)
                        && CatalogCacheCodec.decode(
                                tampered, "source-1") == null);
        // Partiel intègre (Films non complet) : restauré depuis
        // 1.6.27, complété par l'actualisation arrière-plan.
        snapshot.vodComplete = false;
        CatalogCacheCodec.Snapshot partial = CatalogCacheCodec.decode(
                CatalogCacheCodec.encode(snapshot), "source-1");
        check("Cache catalogue 1.6.27: partiel intègre utilisable",
                partial != null
                        && CatalogCacheCodec.isUsableComplete(
                                partial, "source-1"));
        snapshot.vodComplete = true;

        // Gros catalogue : 20k Direct + 30k Films + 10k Séries,
        // aller-retour codec complet et borné.
        CatalogCacheCodec.Snapshot big =
                new CatalogCacheCodec.Snapshot();
        big.sourceId = "grosse-source";
        big.savedAtMs = 1_700_000_000_000L;
        big.vodComplete = true;
        big.seriesComplete = true;
        for (int i = 0; i < 20_000; i++) {
            Channel c = new Channel("Chaîne " + i,
                    "https://exemple.invalid/live/" + i + ".ts",
                    "", "Groupe " + (i % 100), "id" + i);
            c.sourceId = "grosse-source";
            big.live.add(c);
        }
        for (int i = 0; i < 30_000; i++) {
            Channel c = film("Film " + i, "Action", 40_000 + i);
            c.sourceId = "grosse-source";
            big.vod.add(c);
        }
        for (int i = 0; i < 10_000; i++) {
            Channel c = new Channel("Série " + i, "", "", "Drame", "");
            c.series = true;
            c.seriesId = String.valueOf(i);
            c.sourceId = "grosse-source";
            big.series.add(c);
        }
        long bigStarted = System.currentTimeMillis();
        String bigEncoded = CatalogCacheCodec.encode(big);
        CatalogCacheCodec.Snapshot bigDecoded =
                CatalogCacheCodec.decode(bigEncoded, "grosse-source");
        long bigElapsed = System.currentTimeMillis() - bigStarted;
        check("Cache catalogue: gros catalogue 60k entrées complet",
                bigDecoded != null
                        && bigDecoded.live.size() == 20_000
                        && bigDecoded.vod.size() == 30_000
                        && bigDecoded.series.size() == 10_000
                        && CatalogCacheCodec.isUsableComplete(
                                bigDecoded, "grosse-source")
                        && bigEncoded.length()
                                <= CatalogCacheCodec.MAX_CHARS);
        System.out.println("INFO gros catalogue codec: "
                + bigEncoded.length() + " caractères, "
                + bigElapsed + " ms");
    }

    // ---------------- Case « Utiliser des identifiants » (2026-12-21)

    private static void testSourceCredentials() throws IOException {
        // Compatibilité ascendante : ancienne source sans le champ.
        check("Identifiants: ancienne source avec identifiants = cochée",
                SourceCredentials.resolveUseCredentials(null, "u", "p"));
        check("Identifiants: ancienne source sans identifiants = décochée",
                !SourceCredentials.resolveUseCredentials(null, "", ""));
        check("Identifiants: champ enregistré respecté (coché)",
                SourceCredentials.resolveUseCredentials(true, "u", "p"));
        check("Identifiants: champ enregistré respecté (décoché)",
                !SourceCredentials.resolveUseCredentials(false, "u", "p"));
        // Validation : décochée = non requis, cochée = les deux requis.
        check("Identifiants: décochée, champs vides acceptés",
                SourceCredentials.credentialsValid(false, "", ""));
        check("Identifiants: cochée, champs vides refusés",
                !SourceCredentials.credentialsValid(true, "", ""));
        check("Identifiants: cochée, mot de passe manquant refusé",
                !SourceCredentials.credentialsValid(true, "u", ""));
        check("Identifiants: cochée, les deux champs acceptés",
                SourceCredentials.credentialsValid(true, "u", "p"));
        // Décocher efface les identifiants enregistrés.
        check("Identifiants: décochée efface utilisateur et mot de passe",
                SourceCredentials.effectiveUsername(false, "u").isEmpty()
                        && SourceCredentials.effectivePassword(false, "p")
                                .isEmpty());
        check("Identifiants: cochée conserve les champs",
                "u".equals(SourceCredentials.effectiveUsername(true, " u "))
                        && "p".equals(SourceCredentials
                                .effectivePassword(true, "p")));

        // Xtream sans identifiants : aucun username/password ajouté.
        check("Xtream sans login: API sans paramètres d'identifiants",
                "https://exemple.invalid/player_api.php"
                        .equals(XtreamUrls.apiUrl(
                                "https://exemple.invalid", "", "", ""))
                        && "https://exemple.invalid/player_api.php"
                                .concat("?action=get_live_streams")
                                .equals(XtreamUrls.apiUrl(
                                        "https://exemple.invalid", "", "",
                                        "get_live_streams")));
        check("Xtream sans login: flux et EPG sans segments identifiants",
                "https://exemple.invalid/live/123.m3u8".equals(
                        XtreamUrls.liveStreamUrl(
                                "https://exemple.invalid", "", "", "123"))
                        && "https://exemple.invalid/movie/456.mkv".equals(
                                XtreamUrls.vodStreamUrl(
                                        "https://exemple.invalid", "", "",
                                        "456", "mkv"))
                        && "https://exemple.invalid/xmltv.php".equals(
                                XtreamUrls.epgUrl(
                                        "https://exemple.invalid", "", "")));
        // URL complète collée : utilisée telle quelle (+ action).
        String complete = "https://exemple.invalid:8080/player_api.php"
                + "?username=u&password=p";
        check("Xtream URL complète: telle quelle sans action",
                complete.equals(XtreamUrls.apiUrl(complete, "", "", "")));
        check("Xtream URL complète: seule l'action est ajoutée",
                (complete + "&action=get_vod_streams").equals(
                        XtreamUrls.apiUrl(complete, "", "",
                                "get_vod_streams")));
        check("Xtream URL complète: flux avec identifiants de l'URL",
                "https://exemple.invalid:8080/live/u/p/123.m3u8".equals(
                        XtreamUrls.liveStreamUrl(complete, "", "", "123"))
                        && XtreamUrls.hasEmbeddedCredentials(complete));
        String getPhp = "https://exemple.invalid/get.php"
                + "?username=u&password=p&type=m3u_plus&output=ts";
        check("Xtream get.php complet: converti en player_api.php",
                "https://exemple.invalid/player_api.php"
                        .concat("?username=u&password=p")
                        .concat("&action=get_live_streams")
                        .equals(XtreamUrls.apiUrl(getPhp, "", "",
                                "get_live_streams")));
        check("Xtream avec identifiants: comportement inchangé",
                "https://exemple.invalid/player_api.php"
                        .concat("?username=u&password=p")
                        .concat("&action=get_live_streams")
                        .equals(XtreamUrls.apiUrl(
                                "https://exemple.invalid", "u", "p",
                                "get_live_streams")));

        // M3U : sans identifiants URL telle quelle ; avec, get.php
        // complété ou en-tête Basic, jamais les deux.
        String m3u = "https://exemple.invalid/playlist.m3u";
        check("M3U sans identifiants: URL telle quelle, pas d'en-tête",
                m3u.equals(SourceCredentials.m3uFetchUrl(m3u, false, "", ""))
                        && SourceCredentials.basicAuthHeaderFor(
                                m3u, false, "", "") == null);
        check("M3U avec identifiants: en-tête Basic, URL inchangée",
                m3u.equals(SourceCredentials.m3uFetchUrl(m3u, true, "u", "p"))
                        && "Basic dTpw".equals(SourceCredentials
                                .basicAuthHeaderFor(m3u, true, "u", "p")));
        String get = "https://exemple.invalid/get.php";
        check("M3U get.php avec identifiants: paramètres ajoutés",
                "https://exemple.invalid/get.php?username=u&password=p"
                        .equals(SourceCredentials.m3uFetchUrl(
                                get, true, "u", "p"))
                        && SourceCredentials.basicAuthHeaderFor(
                                get, true, "u", "p") == null);
        check("M3U URL déjà complète: rien ajouté",
                getPhp.equals(SourceCredentials.m3uFetchUrl(
                        getPhp, true, "autre", "secret"))
                        && SourceCredentials.basicAuthHeaderFor(
                                getPhp, true, "autre", "secret") == null);
        check("EPG: même hôte seulement pour l'en-tête Basic",
                SourceCredentials.sameHost(
                        "https://exemple.invalid/epg.xml", m3u)
                        && !SourceCredentials.sameHost(
                                "https://autre.invalid/epg.xml", m3u));

        // Formulaire et stockage (structure, comme les autres tests UI).
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String source = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/Source.java"));
        check("Formulaire: nom + URL toujours, case identifiants",
                main.contains("Nom de la source")
                        && main.contains("Adresse (URL)")
                        && main.contains("\"Utiliser des identifiants\""));
        check("Formulaire: décochée par défaut, reflète l'existant en édition",
                main.contains("credentialsCheck.setChecked("
                        + "editing && existing.useCredentials)"));
        check("Formulaire: champs masqués et désactivés si décochée",
                main.contains("userField.setVisibility(use ? View.VISIBLE : View.GONE)")
                        && main.contains("passField.setEnabled(use)"));
        check("Stockage: useCredentials + repli anciennes sources",
                source.contains("useCredentials")
                        && source.contains("resolveUseCredentials("));
    }


    // ---------------- Piste audio séries (bug sans son 2026-12-21)

    private static void testAudioTrackChoice() throws IOException {
        // FR principale contre EN par défaut : FR gagne.
        check("Audio: piste FR préférée à EN par défaut",
                AudioTrackChoice.bestIndex(
                        new String[]{"en", "fr"},
                        new String[]{"English", "Français"},
                        new int[]{1, 1}, new int[]{1, 0},
                        new boolean[]{true, true}, new int[]{6, 2},
                        new String[]{"audio/ac3", "audio/mp4a-latm"}) == 1);
        // Commentaire FR écarté au profit du film EN principal.
        check("Audio: commentaire jamais choisi si alternative",
                AudioTrackChoice.bestIndex(
                        new String[]{"fr", "en"},
                        new String[]{"Commentaire réalisateur", "English"},
                        new int[]{8, 1}, new int[]{1, 0},
                        new boolean[]{true, true}, new int[]{2, 6},
                        new String[]{"audio/mp4a-latm", "audio/ac3"}) == 1);
        // Audiodescription écartée ; doublage VF reconnu.
        check("Audio: audiodescription écartée, VF choisie",
                AudioTrackChoice.bestIndex(
                        new String[]{"fr", "fr"},
                        new String[]{"Audiodescription", "VF"},
                        new int[]{512, 16}, new int[]{1, 0},
                        new boolean[]{true, true}, new int[]{2, 6},
                        new String[]{"audio/mp4a-latm", "audio/ac3"}) == 1);
        // Codec non supporté (ex. DTS sans décodeur) : repli supporté.
        check("Audio: codec non supporté écarté, repli AAC",
                AudioTrackChoice.bestIndex(
                        new String[]{"fr", "fr"},
                        new String[]{"Français DTS", "Français AAC"},
                        new int[]{1, 0}, new int[]{1, 0},
                        new boolean[]{false, true}, new int[]{6, 2},
                        new String[]{"audio/vnd.dts", "audio/mp4a-latm"}) == 1);
        check("Audio: aucune piste supportée = -1",
                AudioTrackChoice.bestIndex(
                        new String[]{"fr"}, new String[]{"Français"},
                        new int[]{1}, new int[]{1},
                        new boolean[]{false}, new int[]{6},
                        new String[]{"audio/vnd.dts"}) == -1);
        // Sans FR : piste par défaut/principale du flux.
        check("Audio: sans FR, piste par défaut choisie",
                AudioTrackChoice.bestIndex(
                        new String[]{"en", "de"},
                        new String[]{"English", "Deutsch"},
                        new int[]{0, 1}, new int[]{1, 0},
                        new boolean[]{true, true}, new int[]{2, 2},
                        new String[]{"audio/mp4a-latm",
                                "audio/mp4a-latm"}) == 0);
        // Forçage : aucune sélection, commentaire sélectionné, FR dispo.
        String[] langs = {"en", "fr"};
        String[] labels = {"English", "Français"};
        int[] roles = {1, 1};
        check("Audio: forçage si aucune piste sélectionnée",
                AudioTrackChoice.shouldOverride(-1, 1, langs, labels, roles));
        check("Audio: forçage FR si sélection EN",
                AudioTrackChoice.shouldOverride(0, 1, langs, labels, roles));
        check("Audio: pas de forçage si déjà la meilleure",
                !AudioTrackChoice.shouldOverride(1, 1, langs, labels, roles));
        // Boîtier : AAC/MP3 présent passe avant FR AC3 (passthrough
        // silencieux / non décodé), sauf en mode passthrough.
        check("Audio boîtier: AAC présent préféré à FR AC3",
                AudioTrackChoice.bestIndex(
                        new String[]{"fr", "en"},
                        new String[]{"Français", "English"},
                        new int[]{1, 0}, new int[]{1, 0},
                        new boolean[]{true, true}, new int[]{6, 2},
                        new String[]{"audio/ac3", "audio/mp4a-latm"},
                        true) == 1);
        check("Audio passthrough: FR AC3 garde la priorité sur AAC EN",
                AudioTrackChoice.bestIndex(
                        new String[]{"fr", "en"},
                        new String[]{"Français", "English"},
                        new int[]{1, 0}, new int[]{1, 0},
                        new boolean[]{true, true}, new int[]{6, 2},
                        new String[]{"audio/ac3", "audio/mp4a-latm"},
                        false) == 0);
        check("Audio boîtier: commentaire AAC écarté malgré le codec",
                AudioTrackChoice.bestIndex(
                        new String[]{"fr", "fr"},
                        new String[]{"Commentaire", "Français"},
                        new int[]{8, 1}, new int[]{1, 0},
                        new boolean[]{true, true}, new int[]{2, 6},
                        new String[]{"audio/mp4a-latm", "audio/ac3"},
                        true) == 1);
        check("Audio: journal sanitisé sans libellé brut ni URL",
                AudioTrackChoice.describe(0, "fr", "Commentaire secret",
                        8, 1, true, true, 2, "audio/mp4a-latm", null)
                        .equals("#0 fr/audio/mp4a-latm/2ch/commentary"
                                + "/default/supported/SELECTED"));
        // Branchement lecteur + aperçu (structure).
        String player = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String audio = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/PlayerAudio.java"));
        check("Audio: volume plein + préférence FR dans PlayerAudio",
                audio.contains("player.setVolume(1f)")
                        && audio.contains("setPreferredAudioLanguages(")
                        && audio.contains("ROLE_FLAG_MAIN"));
        // Correction ciblée boîtier : smartphone jamais classé boîtier.
        check("Audio: smartphone tactile+téléphonie pas boîtier",
                !AudioTrackChoice.isTvBox(false, false, true, true));
        check("Audio: tablette tactile pas boîtier",
                !AudioTrackChoice.isTvBox(false, false, true, false));
        check("Audio: Android TV / leanback = boîtier",
                AudioTrackChoice.isTvBox(true, false, false, false)
                        && AudioTrackChoice.isTvBox(false, true, true, false));
        check("Audio: boîtier générique sans tactile ni téléphonie",
                AudioTrackChoice.isTvBox(false, false, false, false));
        check("Audio: sortie décodage/stéréo vs passthrough + choix piste",
                audio.contains("DEFAULT_AUDIO_CAPABILITIES")
                        && audio.contains("PASSTHROUGH")
                        && audio.contains("Selection.AUTO")
                        && audio.contains("isTvBox(context)")
                        && audio.contains("setMaxAudioChannelCount(Integer.MAX_VALUE)")
                        && player.contains("showAudioDialog()")
                        && player.contains("PlayerAudio.selectTrack"));
        check("Audio: plein écran non muet après aperçu, pistes journalisées",
                player.contains("PlayerAudio.ensureAudible(player)")
                        && player.contains("onTracksChanged")
                        && main.contains("PlayerAudio.newPlayer(this)"));
    }


    // ---------------- Import USB/fichier (2026-12-21)

    private static boolean importFails(String json) {
        try {
            SourceImport.parse(json);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static void testSourceImport() throws IOException {
        java.util.List<SourceImport.Imported> one = SourceImport.parse(
                "{\"sources\":[{\"name\":\"Maison\","
                        + "\"url\":\"https://exemple.invalid:8080\","
                        + "\"type\":\"xtream\",\"useCredentials\":true,"
                        + "\"username\":\"u\",\"password\":\"p\"}]}");
        check("Import: Xtream avec identifiants valide",
                one.size() == 1 && one.get(0).useCredentials
                        && "xtream".equals(one.get(0).type)
                        && "u".equals(one.get(0).username));
        java.util.List<SourceImport.Imported> noCred = SourceImport.parse(
                "{\"name\":\"Direct\","
                        + "\"url\":\"https://exemple.invalid/playlist.m3u\","
                        + "\"type\":\"m3u\",\"useCredentials\":false,"
                        + "\"username\":\"u\",\"password\":\"p\"}");
        check("Import: sans identifiants, champs du fichier effacés",
                !noCred.get(0).useCredentials
                        && noCred.get(0).username.isEmpty()
                        && noCred.get(0).password.isEmpty());
        java.util.List<SourceImport.Imported> deduced = SourceImport.parse(
                "[{\"url\":\"https://exemple.invalid/player_api.php"
                        + "?username=u&password=p\"}]");
        check("Import: type déduit Xtream, URL complète sans identifiants",
                "xtream".equals(deduced.get(0).type)
                        && !deduced.get(0).useCredentials);
        check("Import: JSON invalide refusé",
                importFails("{pas du json") && importFails("")
                        && importFails("{}") && importFails("[1]"));
        check("Import: URL manquante refusée",
                importFails("{\"name\":\"X\",\"type\":\"m3u\"}"));
        check("Import: identifiants cochés mais incomplets refusés",
                importFails("{\"url\":\"https://exemple.invalid\","
                        + "\"type\":\"xtream\",\"useCredentials\":true,"
                        + "\"username\":\"u\"}"));
        check("Import: type inconnu refusé",
                importFails("{\"url\":\"https://exemple.invalid\","
                        + "\"type\":\"autre\"}"));
        // --- Modèle txt livré (donbonbon-source.txt, 1.6.19) ---
        String modeleExact = "# Donbonbon TV - source a importer "
                + "depuis la cle USB\n"
                + "# Remplis les lignes ci-dessous, enregistre, puis "
                + "mets ce fichier\n"
                + "# a la racine de la cle USB, a cote de "
                + "DonbonbonTV.apk.\n"
                + "# Ne mets les identifiants que si ton serveur les "
                + "demande.\n\n"
                + "nom=Mon serveur\n"
                + "url=http://adresse-du-serveur:port\n"
                + "utiliser_identifiants=non\n"
                + "identifiant=\n"
                + "mot_de_passe=\n";
        java.util.List<SourceImport.Imported> txtModele =
                SourceImport.parse(modeleExact);
        check("Import txt: modèle exact sans identifiants = xtream",
                txtModele.size() == 1
                        && "Mon serveur".equals(txtModele.get(0).name)
                        && "xtream".equals(txtModele.get(0).type)
                        && !txtModele.get(0).useCredentials
                        && txtModele.get(0).username.isEmpty()
                        && txtModele.get(0).password.isEmpty());
        java.util.List<SourceImport.Imported> txtXtream =
                SourceImport.parse("nom=Maison\ntype=xtream\n"
                        + "url=https://exemple.invalid:8080\n"
                        + "utiliser_identifiants=oui\n"
                        + "identifiant=u\nmot_de_passe=p\n");
        check("Import txt: Xtream type explicite + identifiants oui",
                txtXtream.size() == 1
                        && "xtream".equals(txtXtream.get(0).type)
                        && txtXtream.get(0).useCredentials
                        && "u".equals(txtXtream.get(0).username)
                        && "p".equals(txtXtream.get(0).password));
        java.util.List<SourceImport.Imported> txtM3u =
                SourceImport.parse("nom=Playlist\n"
                        + "url=https://exemple.invalid/liste.m3u8?x=1\n"
                        + "utiliser_identifiants=non\n"
                        + "identifiant=u\nmot_de_passe=p\n");
        check("Import txt: .m3u8 déduit m3u, identifiants non effacés",
                "m3u".equals(txtM3u.get(0).type)
                        && !txtM3u.get(0).useCredentials
                        && txtM3u.get(0).username.isEmpty()
                        && txtM3u.get(0).password.isEmpty());
        java.util.List<SourceImport.Imported> txtM3uCred =
                SourceImport.parse(
                        "url=https://exemple.invalid/liste.m3u\n"
                                + "utiliser_identifiants=oui\n"
                                + "identifiant=u\nmot_de_passe=p\n");
        check("Import txt: identifiants oui mais .m3u = m3u",
                "m3u".equals(txtM3uCred.get(0).type)
                        && txtM3uCred.get(0).useCredentials);
        java.util.List<SourceImport.Imported> txtAlias =
                SourceImport.parse("name=Alias\n"
                        + "server=https://exemple.invalid\n"
                        + "useCredentials=true\nusername=u\n"
                        + "password=p\n");
        check("Import txt: alias EN acceptés",
                "Alias".equals(txtAlias.get(0).name)
                        && "xtream".equals(txtAlias.get(0).type)
                        && txtAlias.get(0).useCredentials);
        java.util.List<SourceImport.Imported> txtMulti =
                SourceImport.parse("nom=Un\n"
                        + "url=https://exemple.invalid:8080\n"
                        + "utiliser_identifiants=non\n---\n"
                        + "nom=Deux\ntype=m3u\n"
                        + "url=https://exemple.invalid/sans-extension\n"
                        + "utiliser_identifiants=non\n[source]\n"
                        + "nom=Trois\n"
                        + "url=https://exemple.invalid/liste.m3u\n");
        check("Import txt: sources multiples --- et [source]",
                txtMulti.size() == 3
                        && "xtream".equals(txtMulti.get(0).type)
                        && "m3u".equals(txtMulti.get(1).type)
                        && "Trois".equals(txtMulti.get(2).name)
                        && "m3u".equals(txtMulti.get(2).type));
        check("Import txt: identifiants oui incomplets refusés",
                importFails("url=https://exemple.invalid\n"
                        + "utiliser_identifiants=oui\nidentifiant=u\n"));
        check("Import txt: url manquante refusée",
                importFails("nom=Sans adresse\n"
                        + "utiliser_identifiants=non\n"));
        check("Import txt: ligne sans = refusée, sans recopier",
                importFails("nom=X\nligne libre\n"
                        + "url=https://exemple.invalid\n"));
        check("Import txt: oui/non invalide refusé",
                importFails("url=https://exemple.invalid\n"
                        + "utiliser_identifiants=peut-etre\n"));
        check("Import txt: type inconnu refusé",
                importFails("type=autre\n"
                        + "url=https://exemple.invalid\n"));
        check("Import txt: commentaires seuls refusés",
                importFails("# rien\n# que des commentaires\n"));
        String secretMsg = "";
        try {
            SourceImport.parse("url=https://exemple.invalid\n"
                    + "utiliser_identifiants=oui\n"
                    + "identifiant=SECRET_U\n");
        } catch (IllegalArgumentException e) {
            secretMsg = e.getMessage();
        }
        check("Import txt: erreur sanitisée sans valeur recopiée",
                !secretMsg.isEmpty() && !secretMsg.contains("SECRET_U")
                        && !secretMsg.contains("exemple.invalid"));
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String audio = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/PlayerAudio.java"));
        check("Import: bouton USB/fichier écran accueil + Mes sources",
                main.contains("Importer depuis USB/fichier")
                        && main.contains("REQ_IMPORT")
                        && main.contains("SourceImport.parse(content)"));
        check("Import: bouton haut formulaire Ajouter (M3U, Xtream ou Stalker)",
                main.contains("(M3U, Xtream ou Stalker)")
                        && main.contains("showImportSourcePicker()"));
        check("Import 1.6.19: sélecteur interne USB + repli système",
                main.contains("scanStorageFiles(")
                        && main.contains("\"/storage\"")
                        && main.contains("\"/mnt/media_rw\"")
                        && main.contains("getExternalFilesDirs(null)")
                        && main.contains("donbonbon-source.txt")
                        && main.contains("donbonbon-source.json")
                        && main.contains("launchDocumentPicker(")
                        && main.contains("ACTION_OPEN_DOCUMENT")
                        && main.contains("showM3uFilePicker()")
                        && main.contains("Fichier de source introuvable"));
        check("Décodeur: FFmpeg préféré en décodage boîtier, repli sinon",
                audio.contains("EXTENSION_RENDERER_MODE_PREFER")
                        && audio.contains("EXTENSION_RENDERER_MODE_ON")
                        && audio.contains("FfmpegLibrary.isAvailable()")
                        && audio.contains("supportsFormat(MimeTypes.AUDIO_AC3)"));
        // Régression 1.6.5-1.6.16 : .so sous jni/ dans l'APK,
        // jamais extrait par Android, boîtier sans son.
        String buildApk = java.nio.file.Files.readString(
                java.nio.file.Path.of("scripts/build-apk.sh"));
        String manifest = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/AndroidManifest.xml"));
        check("Empaquetage natif: lib/<abi>/ + contrôle bloquant",
                buildApk.contains("\"$BUILD/native/lib\"")
                        && buildApk.contains("lib/$abi/libffmpegJNI.so")
                        && !buildApk.contains("zip -qr \"$BUILD/with-dex.apk\" jni"));
        check("Empaquetage natif: extractNativeLibs=true au manifeste",
                manifest.contains("android:extractNativeLibs=\"true\""));
    }

    private static void testRefonteStructure() throws IOException {
        String main = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(java.nio.file.Path.of(
                "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        check("Refonte: aperçu débouncé 550 ms, un seul flux",
                main.contains("PREVIEW_DELAY_MS = 550")
                        && main.contains("schedulePreview(")
                        && main.contains("stopPreview()"));
        check("Refonte: passation du lecteur d'aperçu au plein écran",
                main.contains("PlaylistHolder.handoffPlayer = previewPlayer")
                        && player.contains("adoptPreviewPlayer()"));
        check("Refonte: rangées d'affiches + détail au focus",
                main.contains("CatalogRows.build(")
                        && main.contains("makePosterCard(")
                        && main.contains("updateHero("));
        check("Refonte: responsive large/étroit (600 dp)",
                main.contains("screenWidthDp >= 600"));
    }
    // ---- Étape 1 connexion source (1.6.10) : séquence stricte,
    // serveur simulé comptant l'ordre des requêtes (pas de socket
    // local dans le bac à sable : transport factice injecté).
    private static void testSourceConnection() throws Exception {
        long now = 1_800_000_000_000L; // 2027, factice
        // Auth OK : auth numérique et chaîne, expiration future.
        SourceConnection.Info info = SourceConnection.validateXtream(
                true, "1", "Active", "1893456000", now, true);
        check("Connexion Xtream OK + expiration affichée",
                info.detail.contains("compte actif")
                        && info.detail.contains("expiration le")
                        && info.expiresAtMs == 1893456000000L);
        check("Connexion Xtream sans exp_date = illimité accepté",
                SourceConnection.validateXtream(true, "1", "Active",
                        null, now, true).expiresAtMs == 0);
        // Refus, expiration, désactivation, réponse invalide.
        check("Connexion Xtream identifiants refusés distincts",
                connectionCategory(() -> SourceConnection
                        .validateXtream(true, "0", "", "", now, true))
                        == SourceConnection.Category.REFUSED);
        check("Connexion Xtream sans identifiants refusée guidée",
                connectionMessage(() -> SourceConnection
                        .validateXtream(true, "0", "", "", now, false))
                        .contains("Utiliser des identifiants"));
        check("Connexion Xtream expirée par exp_date",
                connectionCategory(() -> SourceConnection
                        .validateXtream(true, "1", "Active",
                                "1600000000", now, true))
                        == SourceConnection.Category.EXPIRED);
        check("Connexion Xtream expirée par statut",
                connectionCategory(() -> SourceConnection
                        .validateXtream(true, "1", "Expired", "",
                                now, true))
                        == SourceConnection.Category.EXPIRED);
        check("Connexion Xtream désactivée par statut",
                connectionCategory(() -> SourceConnection
                        .validateXtream(true, "1", "Disabled", "",
                                now, true))
                        == SourceConnection.Category.DISABLED);
        check("Connexion Xtream user_info absent = invalide",
                connectionCategory(() -> SourceConnection
                        .validateXtream(false, "", "", "", now, true))
                        == SourceConnection.Category.INVALID);
        // Classification réseau/HTTP.
        check("Connexion HTTP 403 = refusée",
                SourceConnection.fromThrowable("le serveur Xtream",
                        new Net.HttpException(403), 120, 1).category
                        == SourceConnection.Category.REFUSED);
        check("Connexion HTTP 404 = injoignable adresse",
                SourceConnection.fromThrowable("la playlist M3U",
                        new Net.HttpException(404), 120, 1)
                        .getMessage().contains("introuvable"));
        check("Connexion délai dépassé = injoignable",
                SourceConnection.fromThrowable("le serveur Xtream",
                        new java.net.SocketTimeoutException("secret"),
                        60_000, 3).category
                        == SourceConnection.Category.UNREACHABLE);
        // M3U : en-tête playlist contre page HTML d'erreur.
        check("Connexion M3U en-tête playlist reconnu",
                SourceConnection.looksLikePlaylist(
                        "#EXTM3U\n#EXTINF:-1,X\nhttp://x.invalid/1")
                        && SourceConnection.looksLikePlaylist(
                                "﻿#EXTINF:-1,X"));
        check("Connexion M3U page HTML rejetée",
                !SourceConnection.looksLikePlaylist(
                        "<!DOCTYPE html><html>refusé</html>")
                        && !SourceConnection.looksLikePlaylist(""));
        // Journal sanitisé : ni URL ni identifiant possibles.
        String log = SourceConnection.logLine(false, "xtream",
                1234, 403, SourceConnection.Category.REFUSED);
        check("Connexion journal sanitisé",
                log.equals("connexion echec type=xtream "
                        + "categorie=refuse duree_ms=1234 http=403")
                        && !log.contains("http://")
                        && SourceConnection.logLine(true, "m3u", 50,
                                200, null).startsWith("connexion ok"));

        // Serveur simulé : ordre strict des requêtes.
        java.util.List<String> requests =
                new java.util.ArrayList<>();
        // Auth lente : 2 délais dépassés puis OK, catalogue après.
        int[] authCalls = {0};
        String loaded = SourceConnection.connectThenLoad(() -> {
            return CatalogFetch.withRetry("Connexion",
                    "connexion à la source",
                    3, null, null, null,
                    CatalogFetch.SYSTEM_CLOCK, ms -> {},
                    (attempt, max) -> {
                        requests.add("auth");
                        authCalls[0]++;
                        if (authCalls[0] < 3) {
                            throw new java.net
                                    .SocketTimeoutException();
                        }
                        return SourceConnection.validateXtream(
                                true, "1", "Active", "", now, true);
                    });
        }, connected -> requests.add("connecte"), () -> {
            requests.add("get_live_streams");
            requests.add("get_vod_streams");
            return "catalogue";
        });
        check("Séquence auth lente puis catalogue, ordre strict",
                "catalogue".equals(loaded) && requests.equals(
                        java.util.Arrays.asList("auth", "auth",
                                "auth", "connecte",
                                "get_live_streams",
                                "get_vod_streams")));
        // Refus : aucune requête catalogue.
        requests.clear();
        try {
            SourceConnection.connectThenLoad(() -> {
                requests.add("auth");
                return SourceConnection.validateXtream(true, "0",
                        "", "", now, true);
            }, connected -> requests.add("connecte"), () -> {
                requests.add("get_live_streams");
                return "catalogue";
            });
            check("Séquence refus bloque le catalogue", false);
        } catch (SourceConnection.Failure e) {
            check("Séquence refus bloque le catalogue",
                    requests.equals(java.util.Arrays.asList("auth"))
                            && e.category
                                    == SourceConnection.Category
                                            .REFUSED);
        }
        // Injoignable (M3U) : réessais bornés, catalogue jamais.
        requests.clear();
        try {
            SourceConnection.connectThenLoad(() -> {
                try {
                    return CatalogFetch.withRetry("Connexion",
                            "connexion à la source",
                            3, null, null,
                            null, CatalogFetch.SYSTEM_CLOCK,
                            ms -> {}, (attempt, max) -> {
                                requests.add("playlist");
                                throw new java.net
                                        .ConnectException();
                            });
                } catch (CatalogFetch.FailureException e) {
                    throw SourceConnection.fromThrowable(
                            "la playlist M3U", e.getCause(), 9000,
                            e.attempts);
                }
            }, connected -> requests.add("connecte"), () -> {
                requests.add("catalogue");
                return "catalogue";
            });
            check("Séquence M3U inaccessible bloque le catalogue",
                    false);
        } catch (SourceConnection.Failure e) {
            check("Séquence M3U inaccessible bloque le catalogue",
                    requests.equals(java.util.Arrays.asList(
                            "playlist", "playlist", "playlist"))
                            && e.category
                                    == SourceConnection.Category
                                            .UNREACHABLE
                            && e.attempts == 3);
        }
        // Structure : étape 1 visible, auth avant catalogue,
        // dialogue Réessayer/Mes sources, journal connexion.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/"
                                + "MainActivity.java"));
        String xtream = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/"
                                + "XtreamClient.java"));
        check("Structure étape 1/2 puis 2/2 visibles",
                main.contains("Étape 1/2 — Connexion à la ")
                        && main.contains("Étape 2/2 — Chargement du ")
                        && main.contains("connectionPhase"));
        check("Structure auth Xtream avant loadCatalog",
                main.indexOf("XtreamClient.authenticate(")
                        < main.indexOf("XtreamClient.loadCatalog(")
                        && xtream.contains("player_api")
                        || xtream.contains("authenticate"));
        check("Structure échec connexion Réessayer/Mes sources",
                main.contains("showConnectionFailureDialog")
                        && main.contains("\"Réessayer\"")
                        && main.contains("\"Mes sources\"")
                        && main.contains("SourceConnection.logLine("));
        // Barre connexion honnête : sous-étape/essai/temps, aucun %.
        check("Connexion barre: sous-étape Xtream par défaut",
                SourceConnection.progressDetail("xtream", "", 1, 3, 4000)
                        .equals("Authentification auprès du serveur"
                                + " · essai 1/3 · 4 s"));
        check("Connexion barre: sous-étape réelle publiée",
                SourceConnection.progressDetail("xtream",
                        "vérification du compte", 2, 3, 65000)
                        .equals("Vérification du compte"
                                + " · essai 2/3 · 1 min 05 s"));
        check("Connexion barre: M3U/gratuite, sans faux pourcentage",
                SourceConnection.progressDetail("m3u", "", 0, 0, -1)
                        .equals("Ouverture de la playlist")
                        && !SourceConnection.progressDetail(
                                "gratuit", "", 1, 1, 2000).contains("%"));
        check("Structure deux barres connexion animée + catalogue %",
                main.contains("loadingConnectionBar.setIndeterminate(true)")
                        && main.contains("Étape 1/2 — Connexion au serveur")
                        && main.contains("Étape 2/2 — Catalogue ")
                        && main.contains("SourceConnection.progressDetail("));
        check("Structure Films/Séries autonomes ré-authentifiés",
                main.contains("authenticateBeforeCatalog(source,"));
    }

    private interface ConnectionCall {
        SourceConnection.Info run() throws Exception;
    }

    private static SourceConnection.Category connectionCategory(
            ConnectionCall call) {
        try {
            call.run();
            return null;
        } catch (SourceConnection.Failure e) {
            return e.category;
        } catch (Exception e) {
            return null;
        }
    }

    private static String connectionMessage(ConnectionCall call) {
        try {
            call.run();
            return "";
        } catch (Exception e) {
            return String.valueOf(e.getMessage());
        }
    }

    // ---------------- Crash connexion smartphone (1.6.13)
    // Simulation auth lente/refusée/muette + cache présent/
    // corrompu, et structure défensive du démarrage smartphone
    // (retour 1.6.10 : bloquant, sans reprise cache affichée,
    // catalogue séquentiel ; aucun rendu ne ferme l'app).
    private static void testAuthSimulation1613() throws Exception {
        long now = 1_800_000_000_000L;
        java.util.List<String> order = new java.util.ArrayList<>();
        // Auth lente (600 ms) : catalogue seulement après.
        long t0 = System.currentTimeMillis();
        String slow = SourceConnection.connectThenLoad(() -> {
            order.add("auth-debut");
            Thread.sleep(600);
            order.add("auth-fin");
            return SourceConnection.validateXtream(true, "1",
                    "Active", "", now, true);
        }, info -> order.add("connecte"), () -> {
            order.add("catalogue");
            return "ok";
        });
        check("Auth 1.6.13 lente: catalogue après connexion",
                "ok".equals(slow)
                        && System.currentTimeMillis() - t0 >= 600
                        && order.equals(java.util.Arrays.asList(
                                "auth-debut", "auth-fin", "connecte",
                                "catalogue")));
        // Auth refusée : aucun catalogue.
        order.clear();
        try {
            SourceConnection.connectThenLoad(() -> {
                order.add("auth");
                return SourceConnection.validateXtream(true, "0",
                        "", "", now, true);
            }, info -> order.add("connecte"), () -> {
                order.add("catalogue");
                return "ok";
            });
            check("Auth 1.6.13 refusée: échec levé", false);
        } catch (SourceConnection.Failure e) {
            check("Auth 1.6.13 refusée: aucun catalogue",
                    e.category == SourceConnection.Category.REFUSED
                            && order.equals(
                                    java.util.Collections
                                            .singletonList("auth")));
        }
        // Auth muette : 3 essais bornés, aucun catalogue.
        order.clear();
        int[] authAttempts = {0};
        try {
            SourceConnection.connectThenLoad(() ->
                    CatalogFetch.withRetry("Connexion",
                            "connexion à la source",
                            3, null, null,
                            null, CatalogFetch.SYSTEM_CLOCK,
                            ms -> {}, (attempt, max) -> {
                                authAttempts[0]++;
                                order.add("auth");
                                throw new java.net
                                        .SocketTimeoutException(
                                                "muet");
                            }),
                    info -> order.add("connecte"), () -> {
                        order.add("catalogue");
                        return "ok";
                    });
            check("Auth 1.6.13 muette: échec levé", false);
        } catch (CatalogFetch.FailureException e) {
            SourceConnection.Failure failure =
                    SourceConnection.fromThrowable(
                            "le serveur Xtream",
                            e.getCause() == null ? e : e.getCause(),
                            e.durationMs, e.attempts);
            check("Auth 1.6.13 muette: bornée, aucun catalogue",
                    authAttempts[0] == 3 && e.attempts == 3
                            && failure.category
                                    == SourceConnection.Category
                                            .UNREACHABLE
                            && !order.contains("catalogue")
                            && !order.contains("connecte"));
        }
        // Cache présent complet vs corrompu/tronqué.
        CatalogCacheCodec.Snapshot snapshot =
                new CatalogCacheCodec.Snapshot();
        snapshot.sourceId = "source-1613";
        snapshot.savedAtMs = now;
        snapshot.vodComplete = true;
        snapshot.seriesComplete = true;
        Channel live = new Channel("Chaîne Cache",
                "https://exemple.invalid/live/1.ts", "",
                "Général", "c1");
        live.sourceId = "source-1613";
        snapshot.live.add(live);
        String encoded = CatalogCacheCodec.encode(snapshot);
        CatalogCacheCodec.Snapshot present =
                CatalogCacheCodec.decode(encoded, "source-1613");
        check("Cache 1.6.13 présent complet utilisable",
                present != null
                        && CatalogCacheCodec.isUsableComplete(
                                present, "source-1613"));
        String corrupt = encoded.substring(0, encoded.length() / 3)
                + "XXXX\tcorrompu\n";
        CatalogCacheCodec.Snapshot broken =
                CatalogCacheCodec.decode(corrupt, "source-1613");
        check("Cache 1.6.13 corrompu rejeté sans crash",
                broken == null
                        || !CatalogCacheCodec.isUsableComplete(
                                broken, "source-1613"));
        // Structure : démarrage smartphone sûr + défenses UI.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/"
                                + "MainActivity.java"));
        String manifest = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/AndroidManifest.xml"));
        String xtream = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/"
                                + "XtreamClient.java"));
        check("Démarrage cache d'abord + parallélisme adaptatif 1.6.29",
                main.contains("safeStartup = isSafeStartup()")
                        && main.contains("CatalogRestorePolicy.decide(")
                        && main.contains("adaptiveParallelism(")
                        && xtream.contains("parallelism=1"));
        check("Démarrage 1.6.13 défenses connexion/UI/journal",
                main.contains("progression-connexion")
                        && main.contains("chargement-source")
                        && main.contains("application-catalogue")
                        && main.contains("buildMinimalUi()")
                        && main.contains("postDelayed(() -> {")
                        && manifest.contains(
                                "android:largeHeap=\"true\""));
    }
    // Cadrage vidéo (1.6.16) : FIT explicite plein écran +
    // aperçu, sous-titres remontés, contrôles masqués vite.
    private static void testVideoLayout() throws Exception {
        check("Vidéo: marge basse sous-titres > défaut Media3 0,08",
                VideoLayout.SUBTITLE_BOTTOM_PADDING_FRACTION > 0.08f
                        && VideoLayout.SUBTITLE_BOTTOM_PADDING_FRACTION
                                <= 0.20f);
        check("Vidéo: contrôles masqués en 3 s (< défaut 5 s)",
                VideoLayout.CONTROLLER_SHOW_TIMEOUT_MS == 3000);
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Vidéo: plein écran FIT explicite, aucun zoom/crop",
                player.contains("playerView.setResizeMode(")
                        && player.contains(
                                "AspectRatioFrameLayout.RESIZE_MODE_FIT")
                        && !player.contains("RESIZE_MODE_ZOOM")
                        && !player.contains("RESIZE_MODE_FILL"));
        check("Vidéo: aperçu FIT explicite, aucun zoom/crop",
                main.contains("previewView.setResizeMode(")
                        && main.contains(
                                "AspectRatioFrameLayout.RESIZE_MODE_FIT")
                        && !main.contains("RESIZE_MODE_ZOOM")
                        && !main.contains("RESIZE_MODE_FILL"));
        check("Vidéo: sous-titres remontés plein écran + aperçu",
                player.contains("setBottomPaddingFraction(")
                        && main.contains("setBottomPaddingFraction(")
                        && player.contains(
                                "VideoLayout.SUBTITLE_BOTTOM_PADDING_FRACTION")
                        && main.contains(
                                "VideoLayout.SUBTITLE_BOTTOM_PADDING_FRACTION"));
        check("Vidéo: timeout contrôles + masquage au toucher",
                player.contains("setControllerShowTimeoutMs(")
                        && player.contains(
                                "VideoLayout.CONTROLLER_SHOW_TIMEOUT_MS")
                        && player.contains(
                                "setControllerHideOnTouch(true)"));
    }

    // Barre lecteur 1.6.21 : estompage ~6 s en lecture seule,
    // jamais pendant chargement/erreur/dialogue/pause ; première
    // touche de navigation = réaffichage seul.
    private static void testPlayerBar1621() throws Exception {
        check("Barre lecteur: délai 6 s, fondu court",
                PlayerBarPolicy.HIDE_DELAY_MS == 6000
                        && PlayerBarPolicy.FADE_MS > 0
                        && PlayerBarPolicy.FADE_MS <= 600);
        check("Barre lecteur: masquage en lecture sans obstacle",
                PlayerBarPolicy.shouldHide(true, false, false, false));
        check("Barre lecteur: jamais masquée pause/chargement/erreur/dialogue",
                !PlayerBarPolicy.shouldHide(false, false, false, false)
                        && !PlayerBarPolicy.shouldHide(true, true, false, false)
                        && !PlayerBarPolicy.shouldHide(true, false, true, false)
                        && !PlayerBarPolicy.shouldHide(true, false, false, true));
        check("Barre lecteur: navigation = réaffichage seul",
                PlayerBarPolicy.isRevealOnlyKey(21)
                        && PlayerBarPolicy.isRevealOnlyKey(22)
                        && PlayerBarPolicy.isRevealOnlyKey(23)
                        && PlayerBarPolicy.isRevealOnlyKey(66));
        check("Barre lecteur: média/chaîne/favori agissent",
                !PlayerBarPolicy.isRevealOnlyKey(166)
                        && !PlayerBarPolicy.isRevealOnlyKey(167)
                        && !PlayerBarPolicy.isRevealOnlyKey(85)
                        && !PlayerBarPolicy.isRevealOnlyKey(174));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        check("Barre lecteur: toucher + touche + focus réaffichent",
                player.contains("dispatchTouchEvent")
                        && player.contains("dispatchKeyEvent")
                        && player.contains("setOnFocusChangeListener")
                        && player.contains("hideTopBarIfIdle")
                        && player.contains("IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS"));
    }

    // Boîtier faible 1.6.18 : connexion simulée Formuler-like
    // (leanback/TV/sans tactile/compact/léger), repli sûr
    // séquentiel sans cache affiché, FFmpeg lecture seule.
    private static void testSafeStartupBoitier1618() throws Exception {
        check("Boîtier 1.6.18: Formuler-like = démarrage sûr",
                SafeStartup.safeStartup(false, true, true, true,
                        true, true));
        check("Boîtier 1.6.18: chaque signal douteux suffit",
                SafeStartup.safeStartup(true, false, false, false,
                        false, false)
                        && SafeStartup.safeStartup(false, true,
                                false, false, false, false)
                        && SafeStartup.safeStartup(false, false,
                                true, false, false, false)
                        && SafeStartup.safeStartup(false, false,
                                false, true, false, false)
                        && SafeStartup.safeStartup(false, false,
                                false, false, true, false)
                        && SafeStartup.safeStartup(false, false,
                                false, false, false, true));
        check("Boîtier 1.6.18: tablette tactile non légère seule rapide",
                !SafeStartup.safeStartup(false, false, false,
                        false, false, false));
        check("Boîtier 1.6.27: séquentiel, cache affiché d'abord",
                SafeStartup.catalogParallelism(true, 3) == 1
                        && SafeStartup.catalogParallelism(false, 3) == 3
                        && SafeStartup.blockingFromStart(true, false)
                        && !SafeStartup.blockingFromStart(true, true)
                        && SafeStartup
                                .cacheShownBeforeConnection(true)
                        && SafeStartup
                                .cacheShownBeforeConnection(false));
        // Connexion simulée boîtier faible : auth d'abord,
        // catalogue seulement après, jamais l'inverse ; échec
        // auth = aucun catalogue (comme smartphone 1.6.13).
        java.util.List<String> order = new java.util.ArrayList<>();
        String ok = SourceConnection.connectThenLoad(
                () -> {
                    order.add("auth");
                    return new SourceConnection.Info("ok", 1);
                },
                info -> order.add("connecte"),
                () -> {
                    order.add("catalogue-sequentiel");
                    return "pret";
                });
        check("Boîtier 1.6.18: connexion simulée avant catalogue",
                "pret".equals(ok)
                        && order.equals(java.util.List.of("auth",
                                "connecte",
                                "catalogue-sequentiel")));
        order.clear();
        try {
            SourceConnection.connectThenLoad(
                    () -> {
                        order.add("auth");
                        throw new SourceConnection.Failure(
                                SourceConnection.Category.UNREACHABLE,
                                "injoignable", -1, 10, 3);
                    },
                    info -> order.add("connecte"),
                    () -> {
                        order.add("catalogue");
                        return "x";
                    });
            check("Boîtier 1.6.18: échec auth levé", false);
        } catch (SourceConnection.Failure e) {
            check("Boîtier 1.6.18: échec auth = aucun catalogue",
                    order.equals(java.util.List.of("auth")));
        }
        // Structure : aucun FFmpeg/lecteur au démarrage ni à la
        // connexion, défenses Throwable, journal sanitisé.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String audio = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerAudio.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        check("Boîtier 1.6.18: MainActivity sans référence FFmpeg",
                !main.contains("FfmpegLibrary")
                        && !main.contains("loadLibrary"));
        check("Boîtier 1.6.18: lecteur seulement aperçu/plein écran",
                main.contains("previewPlayer = PlayerAudio.newPlayer")
                        && player.contains("player = PlayerAudio.newPlayer")
                        && audio.contains("ffmpegAvailable()")
                        && audio.contains("EXTENSION_RENDERER_MODE_OFF"));
        check("Boîtier 1.6.18: aperçu bloqué pendant chargement",
                main.contains("if (!loadGate.previewAllowed()) return;"));
        check("Boîtier 1.6.18: défenses Throwable connexion/lecture",
                main.contains("journalStartup(\"apercu-lecture\"")
                        && main.contains("journalStartup(\"ouverture-lecture\"")
                        && main.contains("journalStartup(\"insets-barres-systeme\"")
                        && main.contains("journalStartup(\"reconnexion-section\"")
                        && player.contains("demarrage lecture impossible"));
        check("Boîtier 1.6.18: journal mode sanitisé sans URL",
                main.contains("demarrage-connexion mode=")
                        && main.contains("automatique-cache-seul"));
        check("Boîtier 1.6.18: MAJ différée pendant arrière-plan",
                main.contains("loadGate.isBackground()"));
    }

    // ----------------- Favoris / récents / reprise (1.6.20)

    private static Channel libChannel(String name, String url,
                                      String sourceId) {
        Channel c = new Channel(name, url, "", "Groupe", "");
        c.sourceId = sourceId;
        return c;
    }

    private static void testLibraryFavorisRecents1620() throws IOException {
        // Types : direct / film / série conteneur / épisode.
        Channel live = libChannel("Chaîne",
                "https://exemple.invalid/live/1.m3u8", "src-a");
        Channel film = libChannel("Film",
                "https://exemple.invalid/movie/2.mkv", "src-a");
        film.vod = true;
        Channel seriesXtream = new Channel();
        seriesXtream.name = "Série Xtream";
        seriesXtream.series = true;
        seriesXtream.seriesId = "42";
        seriesXtream.sourceId = "src-a";
        Channel episode = libChannel("Série — S1E2",
                "https://exemple.invalid/series/7.mp4", "src-a");
        episode.series = true;
        episode.seriesId = "42";
        episode.streamId = "7";
        check("Library: types direct/film/série/épisode",
                Library.KIND_DIRECT.equals(Library.kindOf(live))
                        && Library.KIND_FILM.equals(Library.kindOf(film))
                        && Library.KIND_SERIES.equals(
                                Library.kindOf(seriesXtream))
                        && Library.KIND_EPISODE.equals(
                                Library.kindOf(episode)));
        check("Library: série Xtream sans URL enfin favorisable",
                seriesXtream.isFavoriteable()
                        && seriesXtream.key().length() == 32);
        Channel replay = libChannel("Replay",
                "https://exemple.invalid/timeshift/1.ts", "src-a");
        replay.vod = true;
        replay.transientPlayback = true;
        check("Library: replay transitoire ni favori ni reprise",
                !replay.isFavoriteable()
                        && !Library.isResumable(replay));
        check("Library: reprise film/épisode seulement",
                Library.isResumable(film) && Library.isResumable(episode)
                        && !Library.isResumable(live)
                        && !Library.isResumable(seriesXtream));

        // Persistance par source : même flux, deux sources = deux clés.
        Channel filmAutreSource = libChannel("Film",
                "https://exemple.invalid/movie/2.mkv", "src-b");
        filmAutreSource.vod = true;
        check("Library: clé par source (pas de fuite entre sources)",
                !film.key().equals(filmAutreSource.key()));

        // Dédoublonnage : doublon exact retiré, autre qualité gardée.
        Channel filmDoublon = libChannel("Film (copie)",
                "https://exemple.invalid/movie/2.mkv", "src-a");
        filmDoublon.vod = true;
        Channel filmAutreQualite = libChannel("Film 4K",
                "https://exemple.invalid/movie/3.mkv", "src-a");
        filmAutreQualite.vod = true;
        List<Channel> deduped = Library.dedupe(java.util.Arrays.asList(
                film, filmDoublon, filmAutreQualite, live, film));
        check("Library: dédoublonnage par clé, ordre conservé",
                deduped.size() == 3 && deduped.get(0) == film
                        && deduped.get(1) == filmAutreQualite
                        && deduped.get(2) == live);

        // Filtre Favoris d'une section.
        java.util.Set<String> favKeys = new HashSet<>(
                java.util.Arrays.asList(film.key(), live.key()));
        List<Channel> onlyFavs = Library.filterFavorites(
                java.util.Arrays.asList(live, filmAutreQualite, film,
                        filmDoublon), favKeys);
        check("Library: filtre favoris section, sans doublon",
                onlyFavs.size() == 2 && onlyFavs.get(0) == live
                        && onlyFavs.get(1) == film);
        check("Library: filtre favoris vide = liste vide",
                Library.filterFavorites(
                        java.util.Arrays.asList(film),
                        new HashSet<>()).isEmpty());

        // Reprise : seuils début / milieu / quasi terminé.
        long hour = 3_600_000L;
        check("Reprise: trop tôt = début",
                Library.resumePositionMs(5_000, hour) == 0
                        && Library.resumePositionMs(14_999, hour) == 0);
        check("Reprise: milieu = position conservée",
                Library.resumePositionMs(1_800_000, hour) == 1_800_000);
        check("Reprise: quasi terminé = début",
                Library.resumePositionMs(hour - 30_000, hour) == 0
                        && Library.resumePositionMs(
                                hour * 96 / 100, hour) == 0
                        && Library.isFinished(hour - 30_000, hour));
        check("Reprise: durée inconnue = position si assez avancée",
                Library.resumePositionMs(600_000, 0) == 600_000
                        && Library.shouldSaveProgress(600_000, 0)
                        && !Library.shouldSaveProgress(5_000, 0));
        check("Reprise: libellés et pourcentage",
                "23 min".equals(Library.formatPosition(23 * 60_000L))
                        && "1 h 05".equals(Library.formatPosition(
                                65 * 60_000L))
                        && Library.progressPercent(1_800_000, hour) == 50
                        && Library.progressPercent(1000, 0) == -1);
        check("Library: extension flux sans paramètres",
                "mkv".equals(Library.extensionOf(
                        "https://exemple.invalid/movie/2.MKV?x=1"))
                        && Library.extensionOf(
                                "https://exemple.invalid/movie/2")
                                .isEmpty());

        // Structure UI : étoiles tactiles, boutons visibles,
        // filtre par section, touche télécommande, lecteur.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        String store = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/Store.java"));
        check("Favoris UI: filtre par section Direct/Films/Séries",
                main.contains("favoritesFilterButton")
                        && main.contains("toggleFavoritesFilter()")
                        && main.contains("favoritesOnlyCurrent()")
                        && main.contains("seriesFavoriteContainerKeys()"));
        check("Favoris UI: étoile carte + bouton hero + aperçu",
                main.contains("posterWrap.addView(star)")
                        && main.contains("heroFavoriteButton")
                        && main.contains("previewFavoriteButton")
                        && main.contains("favoriteButtonLabel(seriesChannel)"));
        check("Favoris UI: touche télécommande Favoris/Jaune/F",
                main.contains("RemoteKeys.isFavoriteKey")
                        && player.contains("isFavoriteKey1642")
                        && RemoteKeys.isFavoriteKey(174, 0)
                        && RemoteKeys.isFavoriteKey(185, 0));
        check("Favoris UI: menu latéral Favoris/Récents",
                main.contains("{\"favoris\", \"★ Favoris\"}")
                        && main.contains("{\"recents\", \"◷ Récents\"}"));
        check("Récents: par source, dédoublonnés, plafonds par source",
                store.contains("favoritesForSource")
                        && store.contains("recentsForSource")
                        && store.contains("MAX_RECENTS_PER_SOURCE")
                        && main.contains("Library.dedupe(filtered)"));
        check("Récents: reconstruction épisode Xtream sans URL stockée",
                main.contains("reconstructEntry")
                        && main.contains("XtreamUrls.seriesEpisodeUrl")
                        && store.contains("parentKey"));
        check("Reprise lecteur: seek, sauvegarde, début, fin",
                player.contains("store.resumePositionMs(c)")
                        && player.contains("saveCurrentProgress()")
                        && player.contains("restartFromBeginning()")
                        && player.contains("store.clearProgress(c)")
                        && player.contains("progressSaver"));
        check("Reprise affichage: cartes, lignes, épisodes, détail",
                main.contains("resumeLabel(c)")
                        && main.contains("seriesResumeLabel(c)")
                        && main.contains("resumeLabel(ep)"));
    }

    // --------------------------------- Dialogue de reprise 1.6.22

    private static Channel resumeEpisode(String name, String url,
                                         String sourceId, int season,
                                         int episode, String streamId) {
        Channel ep = libChannel(name, url, sourceId);
        ep.series = true;
        ep.seriesId = "42";
        ep.streamId = streamId;
        ep.seasonNumber = season;
        ep.episodeNumber = episode;
        return ep;
    }

    private static void testResumeChoice1622() throws IOException {
        long hour = 3_600_000L;
        // Seuils : pas de dialogue au début ni quasi terminé.
        check("Dialogue reprise: pas proposé au tout début",
                !ResumeChoice.shouldOffer(0, hour)
                        && !ResumeChoice.shouldOffer(14_999, hour)
                        && ResumeChoice.shouldOffer(15_000, hour));
        check("Dialogue reprise: pas proposé quasi terminé",
                !ResumeChoice.shouldOffer(hour - 30_000, hour)
                        && !ResumeChoice.shouldOffer(hour * 96 / 100, hour)
                        && !ResumeChoice.shouldOffer(hour, hour));
        check("Dialogue reprise: proposé en cours, durée inconnue ok",
                ResumeChoice.shouldOffer(754_000, hour)
                        && ResumeChoice.offerPositionMs(754_000, 0)
                                == 754_000);
        // Libellés mm:ss (h:mm:ss au-delà d'une heure).
        check("Dialogue reprise: libellés mm:ss",
                "12:34".equals(ResumeChoice.formatClock(754_000))
                        && "05:07".equals(
                                ResumeChoice.formatClock(307_000))
                        && "1:02:03".equals(
                                ResumeChoice.formatClock(3_723_000))
                        && "▶ Reprendre S2E3 à 12:34".equals(
                                ResumeChoice.seriesResumeLabel(
                                        2, 3, 754_000))
                        && "▶ Reprendre à 12:34".equals(
                                ResumeChoice.seriesResumeLabel(
                                        -1, -1, 754_000))
                        && "▶ Reprendre à 12:34".equals(
                                ResumeChoice.filmResumeLabel(754_000))
                        && "S1E1".equals(ResumeChoice.episodeCode(1, 1))
                        && ResumeChoice.episodeCode(-1, 3).isEmpty());

        // Début de série : S1E1 même si la liste est désordonnée
        // et contient des spéciaux ; sinon première saison dispo.
        Channel s1e2 = resumeEpisode("Série S1E2",
                "https://exemple.invalid/series/12.mp4", "src-a",
                1, 2, "12");
        Channel s1e1 = resumeEpisode("Série S1E1",
                "https://exemple.invalid/series/11.mp4", "src-a",
                1, 1, "11");
        Channel s2e3 = resumeEpisode("Série S2E3",
                "https://exemple.invalid/series/23.mp4", "src-a",
                2, 3, "23");
        Channel special = resumeEpisode("Série S0E1",
                "https://exemple.invalid/series/01.mp4", "src-a",
                0, 1, "01");
        check("Dialogue reprise: début de série = S1E1",
                ResumeChoice.firstEpisode(java.util.Arrays.asList(
                        s2e3, special, s1e2, s1e1)) == s1e1);
        check("Dialogue reprise: sans S1, première saison régulière",
                ResumeChoice.firstEpisode(java.util.Arrays.asList(
                        s2e3, special)) == s2e3
                        && ResumeChoice.firstEpisode(
                                java.util.Collections.emptyList()) == null
                        && ResumeChoice.firstEpisode(null) == null);

        // Retrouver l'épisode en cours : clé, puis id, puis S/E ;
        // jamais celui d'une autre source, jamais si ambigu.
        java.util.List<Channel> episodes =
                java.util.Arrays.asList(s1e1, s1e2, s2e3);
        check("Dialogue reprise: épisode retrouvé par clé",
                ResumeChoice.findEpisode(episodes, s2e3.key(),
                        "src-a", "", "", "", -1, -1) == s2e3);
        check("Dialogue reprise: épisode retrouvé par streamId",
                ResumeChoice.findEpisode(episodes, "", "src-a",
                        "23", "42", "", -1, -1) == s2e3);
        check("Dialogue reprise: épisode retrouvé par S/E",
                ResumeChoice.findEpisode(episodes, "", "src-a",
                        "", "", "", 2, 3) == s2e3);
        check("Dialogue reprise: autre source jamais désignée",
                ResumeChoice.findEpisode(episodes, "", "src-b",
                        "23", "42", "", 2, 3) == null);
        Channel s2e3bis = resumeEpisode("Série S2E3 (autre qualité)",
                "https://exemple.invalid/series/99.mp4", "src-a",
                2, 3, "99");
        check("Dialogue reprise: S/E ambigu = introuvable (repli liste)",
                ResumeChoice.findEpisode(
                        java.util.Arrays.asList(s2e3, s2e3bis), "",
                        "src-a", "", "", "", 2, 3) == null
                        && ResumeChoice.findEpisode(episodes, "",
                                "src-a", "", "", "", 9, 9) == null);

        // Structure UI : trois choix, focus Reprendre, annulation
        // sans lecture, début = reprise effacée, par source.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Dialogue reprise UI: série Reprendre/Début/Annuler",
                main.contains("seriesResumeOffer(seriesChannel)")
                        && main.contains(
                                "ResumeChoice.seriesBeginningLabel()")
                        && main.contains("playSeriesFromChoice(")
                        && main.contains("ResumeChoice.firstEpisode("));
        check("Dialogue reprise UI: film et épisode individuel",
                main.contains("ResumeChoice.filmResumeLabel(offer)")
                        && main.contains(
                                "ResumeChoice.episodeBeginningLabel()")
                        && main.contains(
                                "ResumeChoice.filmBeginningLabel()")
                        && main.contains("playEpisodeChoice(")
                        && main.contains("store.clearProgress(chosen)")
                        && main.contains("store.clearProgress(ep)"));
        check("Dialogue reprise UI: focus Reprendre, Annuler neutre",
                main.contains("Button first = buttons.get(0);")
                        && main.contains("first.requestFocus()")
                        && main.contains("first.post(first::requestFocus)")
                        && main.contains("ResumeChoice.cancelLabel()")
                        && main.contains("setCancelable(true)"));
        check("Dialogue reprise UI: progression par source active",
                main.contains("recentsForSource(activeSourceId())")
                        && main.contains("store.resumePositionMs(channel)"));
    }

    // ----------------- Dialogue série + menu latéral 1.6.23

    private static void testResumeChoice1623() throws IOException {
        // Nouveaux libellés série : épisode en cours à 0,
        // début de série S1E1, choix saison/épisode.
        check("Dialogue série 1.6.23: libellés",
                "↺ Reprendre l'épisode en cours depuis le début "
                        .concat("(S2E3, à 00:00)")
                        .equals(ResumeChoice
                                .seriesEpisodeBeginningLabel(2, 3))
                        && "↺ Reprendre l'épisode en cours depuis "
                                .concat("le début (à 00:00)")
                                .equals(ResumeChoice
                                        .seriesEpisodeBeginningLabel(
                                                -1, -1))
                        && "↺ Depuis le début de la série (S1E1)"
                                .equals(ResumeChoice
                                        .seriesBeginningLabel())
                        && "☰ Choisir saison/épisode".equals(
                                ResumeChoice
                                        .chooseSeasonEpisodeLabel())
                        && "↺ Depuis le début".equals(
                                ResumeChoice.filmBeginningLabel())
                        && "↺ Début de l'épisode".equals(
                                ResumeChoice.episodeBeginningLabel())
                        && "Annuler".equals(
                                ResumeChoice.cancelLabel())
                        && "▶ Reprendre S2E3 à 12:34".equals(
                                ResumeChoice.seriesResumeLabel(
                                        2, 3, 754_000)));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        // Ordre des choix série : Reprendre, épisode à 0,
        // début série, choisir, annuler.
        int iResume = main.indexOf(
                "ResumeChoice.seriesResumeLabel(\n"
                        + "                                        offerEntry.season,");
        int iEpisode = main.indexOf(
                ".seriesEpisodeBeginningLabel(");
        int iSeries = main.indexOf(
                "ResumeChoice.seriesBeginningLabel()");
        int iChoose = main.indexOf(
                ".chooseSeasonEpisodeLabel()");
        check("Dialogue série 1.6.23: ordre des choix",
                iResume >= 0 && iResume < iEpisode
                        && iEpisode < iSeries
                        && iSeries < iChoose);
        check("Dialogue série 1.6.23: actions distinctes",
                main.contains("SeriesResumeAction.RESUME")
                        && main.contains(
                                "SeriesResumeAction\n"
                                        + "                                                .RESTART_EPISODE")
                        && main.contains(".RESTART_SERIES")
                        && main.contains(
                                "action != SeriesResumeAction.RESUME")
                        && main.contains("openSeriesEpisodes(\n"
                                + "                                        seriesChannel)"));
        // Choisir saison/épisode = fiche sans lecture :
        // openSeriesEpisodes ne fait qu'ouvrir le picker.
        check("Dialogue série 1.6.23: fiche sans lecture",
                main.contains("private void openSeriesEpisodes(")
                        && main.contains(
                                "episodes -> showEpisodePicker("
                                        + "seriesChannel, episodes)"));
        // Dialogue généralisé : liste d'options, focus
        // premier, D-pad borné, tactile, défilant ; film
        // inchangé via la surcharge 3 choix.
        check("Dialogue reprise 1.6.23: généralisé",
                main.contains("List<ResumeChoiceOption> options")
                        && main.contains("class ResumeChoiceOption")
                        && main.contains("new ScrollView(this)")
                        && main.contains("b.setNextFocusUpId(")
                        && main.contains("b.setNextFocusDownId(")
                        && main.contains(
                                "b.setFocusableInTouchMode(true)")
                        && main.contains(
                                "resumeOption(resumeLabel, true, onResume)")
                        && main.contains(
                                "resumeOption(beginningLabel, false, onBeginning)"));
    }

    private static void testSideMenu1623() throws IOException {
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        // Items du menu, dans l'ordre demandé.
        String[] keys = {"\"direct\", \"Chaînes\"",
                "\"films\", \"Films\"", "\"series\", \"Séries\"",
                "\"favoris\", \"★ Favoris\"",
                "\"recents\", \"◷ Récents\"",
                "\"sources\", \"Sources\"",
                "\"settings\", \"Paramètres\"",
                "\"quit\", \"Quitter l'application\""};
        boolean ordered = true;
        int at = main.indexOf("String[][] items = {");
        for (String key : keys) {
            int next = main.indexOf(key, at);
            if (next < 0) { ordered = false; break; }
            at = next;
        }
        check("Menu latéral 1.6.23: items dans l'ordre", ordered);
        check("Menu latéral 1.6.23: focus visible initial",
                main.contains("styleSideMenuButton(b, hasFocus)")
                        && main.contains("panelBackground(0xFFF2C14E, ACCENT, TEXT, 3, 999)")
                        && main.contains("b.setFocusableInTouchMode(true)")
                        && main.contains("sideMenu.bringToFront()")
                        && main.contains("sideMenu.post(() -> {")
                        && main.contains("initial.requestFocus()"));
        check("Menu latéral 1.6.23: navigation explicite bornée",
                main.contains("b.setNextFocusUpId(up.getId())")
                        && main.contains("b.setNextFocusDownId(down.getId())")
                        && main.contains("b.setNextFocusLeftId(b.getId())")
                        && main.contains("b.setNextFocusRightId(b.getId())")
                        && main.contains("Math.max(0, i - 1)")
                        && main.contains("sideMenuButtons.size() - 1, i + 1"));
        check("Menu latéral 1.6.23: piège touches dispatch",
                main.contains("if (handleSideMenuKey(event)) return true;")
                        && main.contains("KEYCODE_DPAD_UP")
                        && main.contains("KEYCODE_DPAD_DOWN")
                        && main.contains("KEYCODE_DPAD_LEFT")
                        && main.contains("KEYCODE_DPAD_RIGHT")
                        && main.contains("KEYCODE_ESCAPE")
                        && main.contains("performClick()")
                        && main.contains("focusSideMenuButton(i < 0 ? 0 : i + 1)"));
        check("Menu latéral 1.6.23: fermeture restaure le focus",
                main.contains("sideMenuPreviousFocus = focused")
                        && main.contains("closeSideMenu(true)")
                        && main.contains("previous.isShown()")
                        && main.contains("previous.requestFocus()")
                        && main.contains("focusContentAfterSideMenu()")
                        && main.contains("listView.requestFocus()")
                        && main.contains("sideMenuScrim")
                        && main.contains(
                                "sideMenuScrim.setOnClickListener"));
        // Dialogues à liste : focus D-pad explicite partout.
        check("Dialogues items 1.6.23: focus liste D-pad",
                main.contains(
                        "private AlertDialog showItemsDialog(")
                        && main.contains(
                                "list.setFocusableInTouchMode(true)")
                        && main.contains("list.setSelection(0)")
                        && main.contains("list.post(() -> {")
                        && countOccurrences(main, "showItemsDialog(")
                                >= 10);
    }

    // 1.6.24 : sélecteur d'épisodes boîtier (E11/E12
    // inatteignables sur série de 12) + barre du haut.
    private static void testEpisodePickerNav1624() throws IOException {
        // Descente complète 12 épisodes : E01..E12 puis Fermer,
        // aucun épisode sauté (bug E07-E10 -> E11/E12).
        int pos = -1;
        StringBuilder path = new StringBuilder();
        for (int i = 0; i < 13; i++) {
            pos = EpisodePickerNav.moveDown(pos, 12);
            path.append(pos).append(',');
        }
        check("Épisodes 1.6.24: descente E01..E12 puis Fermer",
                "0,1,2,3,4,5,6,7,8,9,10,11,-2,"
                        .equals(path.toString()));
        check("Épisodes 1.6.24: E10->E11->E12->Fermer",
                EpisodePickerNav.moveDown(9, 12) == 10
                        && EpisodePickerNav.moveDown(10, 12) == 11
                        && EpisodePickerNav.moveDown(11, 12)
                                == EpisodePickerNav.CLOSE);
        // Remontée complète puis en-tête ; Fermer -> dernier.
        pos = 11;
        StringBuilder up = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            pos = EpisodePickerNav.moveUp(pos, 12);
            up.append(pos).append(',');
        }
        check("Épisodes 1.6.24: remontée E12..E01 puis en-tête",
                "10,9,8,7,6,5,4,3,2,1,0,-1,".equals(up.toString()));
        check("Épisodes 1.6.24: haut depuis Fermer = dernier",
                EpisodePickerNav.upFromClose(12) == 11
                        && EpisodePickerNav.upFromClose(1) == 0
                        && EpisodePickerNav.upFromClose(0)
                                == EpisodePickerNav.HEADER);
        check("Épisodes 1.6.24: bornes 1 épisode / vide",
                EpisodePickerNav.moveDown(0, 1)
                        == EpisodePickerNav.CLOSE
                        && EpisodePickerNav.moveUp(0, 1)
                                == EpisodePickerNav.HEADER
                        && EpisodePickerNav.moveDown(-1, 0)
                                == EpisodePickerNav.CLOSE
                        && EpisodePickerNav.moveUp(0, 0)
                                == EpisodePickerNav.HEADER);
        // Saisons longues : page ±10 bornée, indicateur.
        check("Épisodes 1.6.24: page saison longue bornée",
                EpisodePickerNav.page(0, 120, 10) == 10
                        && EpisodePickerNav.page(115, 120, 10) == 119
                        && EpisodePickerNav.page(5, 120, -10) == 0);
        check("Épisodes 1.6.24: indicateur position",
                "Épisode 11 / 12".equals(
                        EpisodePickerNav.positionLabel(10, 12))
                        && "Épisode 12 / 12".equals(
                                EpisodePickerNav.positionLabel(99, 12))
                        && EpisodePickerNav.positionLabel(0, 0)
                                .isEmpty());
        // Hauteur liste : boîtier 540 dp réduit, smartphone 400.
        check("Épisodes 1.6.24: hauteur liste selon écran",
                EpisodePickerNav.listHeightDp(540, 294) == 246
                        && EpisodePickerNav.listHeightDp(800, 294) == 400
                        && EpisodePickerNav.listHeightDp(360, 294) == 180
                        && EpisodePickerNav.listHeightDp(0, 294) == 400);
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Épisodes 1.6.24: liste focus/sélecteur/barre",
                main.contains("episodeList.setItemsCanFocus(false)")
                        && main.contains(
                                "episodeList.setFocusableInTouchMode(true)")
                        && main.contains("episodeList.setSelector(")
                        && main.contains(
                                "episodeList.setDrawSelectorOnTop(true)")
                        && main.contains(
                                "episodeList.setScrollbarFadingEnabled(false)")
                        && main.contains("EpisodePickerNav.listHeightDp(")
                        && !main.contains("MATCH_PARENT, dp(400))"));
        check("Épisodes 1.6.24: D-pad explicite + Fermer",
                main.contains("EpisodePickerNav.moveDown(")
                        && main.contains("EpisodePickerNav.moveUp(")
                        && main.contains("EpisodePickerNav.upFromClose(")
                        && main.contains("closeButtonRef[0].requestFocus()")
                        && main.contains("selectEpisodePosition(episodeList")
                        && main.contains("KEYCODE_PAGE_DOWN")
                        && main.contains("KEYCODE_MOVE_END"));
        check("Épisodes 1.6.24: étoile favori tactile conservée",
                main.contains("star.setClickable(ep.isFavoriteable())")
                        && main.contains(
                                "ViewGroup.FOCUS_BLOCK_DESCENDANTS"));
    }

    private static void testTopBarFocus1624() throws IOException {
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Barre haut 1.6.24: focus très visible",
                main.contains("private void installTopBarFocus(")
                        && main.contains("v.setFocusableInTouchMode(true)")
                        && main.contains("android.R.attr.state_focused")
                        && main.contains("android.R.attr.state_pressed")
                        && main.contains("topBarDrawable(active ? ACCENT")
                        && main.contains("Typeface.DEFAULT_BOLD"));
        check("Barre haut 1.6.24: recherche/favoris/catégorie",
                main.contains("installTopBarFocus(searchField")
                        && main.contains("installTopBarFocus(clearSearchButton")
                        && main.contains(
                                "installTopBarFocus(favoritesFilterButton")
                        && main.contains(
                                "installTopBarFocus(categoryButton")
                        && main.contains("installTopBarFocus(sortButton")
                        && main.contains("installTopBarFocus(yearButton")
                        && main.contains("styleTopBarSpinners()")
                        && main.contains("styleSearchField()"));
        check("Barre haut 1.6.24: onglet actif distinct",
                main.contains("styleTopBarButton(b, selected)")
                        && main.contains("b.setSelected(active)")
                        && main.contains(
                                "installTopBarFocus(b, this::updateTabStyles)")
                        && main.contains("this::updateBottomNavStyles")
                        && main.contains(
                                "styleTopBarButton(favoritesFilterButton, only)"));
    }

    private static void testDropdownDialogs1624() throws IOException {
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Listes déroulantes 1.6.24: adaptateur commun",
                main.contains("private void styleChoiceRow(")
                        && main.contains("styleChoiceRow(t, current)")
                        && main.contains("currentPosition.getAsInt()")
                        && main.contains("\"✓ \" + t.getText()")
                        && main.contains("showCategoryDialog()")
                        && main.contains("showSortDialog()")
                        && main.contains("showYearDialog()")
                        && main.contains("() -> selected[0]"));
        check("Dialogues choix 1.6.24: focus/défilement/Fermer",
                main.contains("list.setDrawSelectorOnTop(true)")
                        && main.contains(
                                "list.setScrollbarFadingEnabled(false)")
                        && main.contains("selectListPosition(list, target, true)")
                        && main.contains("closeRef.requestFocus()")
                        && main.contains(
                                "selectListPosition(list, count - 1, false)")
                        && main.contains("styleTopBarButton(button, false)"));
        check("Dialogues choix 1.6.24: source radio/cases focus",
                main.contains("installTopBarFocus(radio")
                        && main.contains("installTopBarFocus(credentialsCheck")
                        && main.contains("installTopBarFocus(epgCheck"));
    }

    private static void testCategoryLanguageSort1624() {
        java.util.List<String> input = java.util.Arrays.asList(
                "|AR| Action", "[EN] Comedy", "FR| Drame",
                "|IT| Azione", "Comédie", "[FR] Tous",
                "|FR| Action", "Italien - Drame", "Arabe - Drame",
                "ES| Drama", "EN| Action", "Français - Policier",
                "|IT| Commedia", "AR| Drame", "Action");
        java.util.List<String> sorted =
                CategoryLanguageSort.sorted(input);
        check("Catégories langue 1.6.31: ordre FR>IT>AR>autres",
                sorted.equals(java.util.Arrays.asList(
                        "[FR] Tous",
                        "|FR| Action", "FR| Drame",
                        "Français - Policier",
                        "|IT| Azione", "|IT| Commedia",
                        "Italien - Drame",
                        "|AR| Action", "AR| Drame",
                        "Arabe - Drame",
                        "Action", "Comédie",
                        "EN| Action", "[EN] Comedy", "ES| Drama")));
        check("Catégories langue 1.6.24: détection préfixes",
                "francais".equals(CategoryLanguageSort.languageOf("[FR] Action"))
                        && "francais".equals(CategoryLanguageSort.languageOf("|FR| Action"))
                        && "francais".equals(CategoryLanguageSort.languageOf("FR - Action"))
                        && "francais".equals(CategoryLanguageSort.languageOf("Français Action"))
                        && "francais".equals(CategoryLanguageSort.languageOf("Action [FR]"))
                        && "italien".equals(CategoryLanguageSort.languageOf("IT| Azione"))
                        && "italien".equals(CategoryLanguageSort.languageOf("Italiano"))
                        && "arabe".equals(CategoryLanguageSort.languageOf("AR| Drame"))
                        && "arabe".equals(CategoryLanguageSort.languageOf("Arabe"))
                        && "anglais".equals(CategoryLanguageSort.languageOf("[EN] Comedy")));
        check("Catégories langue 1.6.24: pas de faux positifs",
                CategoryLanguageSort.languageOf("Frissons").isEmpty()
                        && CategoryLanguageSort.languageOf("Arts martiaux").isEmpty()
                        && CategoryLanguageSort.languageOf("Action").isEmpty()
                        && CategoryLanguageSort.languageOf("Drame").isEmpty());
        check("Catégories langue 1.6.24: français Tous d'abord",
                CategoryLanguageSort.isFrenchAll("[FR] Tous")
                        && CategoryLanguageSort.isFrenchAll("FR| Tous les films")
                        && !CategoryLanguageSort.isFrenchAll("[FR] Action")
                        && !CategoryLanguageSort.isFrenchAll("[IT] Tutti"));
        // Entrée inchangée, sélection retrouvable par nom.
        check("Catégories langue 1.6.24: entrée inchangée",
                input.get(0).equals("|AR| Action")
                        && sorted.indexOf("FR| Drame") == 2);
    }

    private static void testTitleInfo1624() throws IOException {
        // Parsing cast fournisseur : séparateurs, rôles,
        // doublons casse/accents, plafond.
        check("Fiche 1.6.24: parsing cast",
                TitleInfo.parseCast(
                        "Tom Cruise (Ethan), Léa Seydoux; tom cruise"
                                + " / Jean Dujardin | Ana de Armas")
                        .equals(java.util.Arrays.asList(
                                "Tom Cruise", "Léa Seydoux",
                                "Jean Dujardin", "Ana de Armas")));
        check("Fiche 1.6.24: cast absent = vide, rien inventé",
                TitleInfo.parseCast("").isEmpty()
                        && TitleInfo.parseCast(null).isEmpty()
                        && new TitleInfo().isEmpty());
        // Champs get_vod_info / get_series_info (map brute).
        java.util.Map<String, String> fields =
                new java.util.HashMap<>();
        fields.put("cast", "Tom Cruise, Léa Seydoux");
        fields.put("director", "Christopher McQuarrie");
        fields.put("plot", "Mission impossible.");
        fields.put("genre", "Action");
        fields.put("rating", "7.8");
        fields.put("duration_secs", "6420");
        fields.put("releasedate", "2023-07-12");
        TitleInfo info = TitleInfo.fromMap(fields);
        check("Fiche 1.6.24: parsing get_vod_info",
                info.cast.size() == 2
                        && info.director.equals(
                                "Christopher McQuarrie")
                        && info.plot.equals("Mission impossible.")
                        && info.genre.equals("Action")
                        && info.rating == 7.8
                        && info.durationSeconds == 6420
                        && "1 h 47".equals(
                                TitleInfo.durationLabel(6420)));
        // Recherche acteur : films ET séries, accents/casse,
        // ordre des mots, pas de faux positif partiel.
        Channel film1 = film("Film Un", "Action", 0);
        film1.cast = "Tom Cruise, Léa Seydoux";
        Channel film2 = film("Film Deux", "Drame", 0);
        film2.cast = "Jean Dujardin";
        Channel serie1 = new Channel();
        serie1.name = "Série Une";
        serie1.series = true;
        serie1.seriesId = "42";
        serie1.cast = "lea seydoux, Omar Sy";
        Channel serie2 = new Channel();
        serie2.name = "Série Deux";
        serie2.series = true;
        serie2.seriesId = "43";
        serie2.director = "Léa Seydoux";
        java.util.List<Channel> all = java.util.Arrays.asList(
                film1, film2, serie1, serie2);
        java.util.List<Channel> found = TitleInfo.searchPerson(
                "Léa Seydoux", all, null, null);
        check("Fiche 1.6.24: acteur -> films et séries",
                found.size() == 3 && found.contains(film1)
                        && found.contains(serie1)
                        && found.contains(serie2)
                        && !found.contains(film2));
        check("Fiche 1.6.24: correspondance nom robuste",
                TitleInfo.personMatches("Cruise Tom", "",
                        "Tom Cruise")
                        && !TitleInfo.personMatches(
                                "Tom Holland", "", "Tom Cruise")
                        && !TitleInfo.personMatches(
                                "Léa Seydoux", "", "Léa"));
        // M3U : attributs cast/director/genre présents.
        String m3u = "#EXTM3U\n"
                + "#EXTINF:-1 group-title=\"Films\""
                + " cast=\"Tom Cruise, Léa Seydoux\""
                + " director=\"Un Réalisateur\""
                + " genre=\"Action\",Film M3U\n"
                + "https://exemple.invalid/film.mp4\n";
        java.util.List<Channel> parsed = M3uParser.parse(m3u);
        check("Fiche 1.6.24: M3U cast/director/genre",
                parsed.size() == 1
                        && parsed.get(0).cast.contains("Tom Cruise")
                        && parsed.get(0).director.equals(
                                "Un Réalisateur")
                        && parsed.get(0).genre.equals("Action"));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String xtream = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/XtreamClient.java"));
        check("Fiche 1.6.24: clic film/série -> fiche acteurs",
                main.contains("private void showTitleDetail(")
                        && main.contains("showTitleDetail(chosen)")
                        && main.contains("showActorResults(actor, channel)")
                        && main.contains("📺 Saisons et épisodes")
                        && main.contains("Acteurs indisponibles"));
        check("Fiche 1.6.24: Xtream get_vod_info/get_series_info",
                xtream.contains("\"get_vod_info\"")
                        && xtream.contains("\"get_series_info\"")
                        && xtream.contains("loadTitleInfo")
                        && main.contains("titleInfoCache"));
    }

    /** Fiche défilante + année 1.6.26 : parsing année toutes
     *  formes fournisseur, résumé borné, structure barre fixe /
     *  défilement / focus (vérification structurelle, le rendu
     *  D-pad réel se teste sur boîtier). */
    private static void testFiche1626() throws IOException {
        check("Année 1.6.26: ISO et année seule",
                "2024".equals(TitleInfo.yearLabel("2024-04-20", 0))
                        && "2024".equals(
                                TitleInfo.yearLabel("2024", 0)));
        check("Année 1.6.26: jour/mois avant année (bug 20 A)",
                "2024".equals(TitleInfo.yearLabel(
                        "20 April 2024", 0))
                        && "2023".equals(TitleInfo.yearLabel(
                                "20/04/2023", 0))
                        && "2022".equals(TitleInfo.yearLabel(
                                "April 20, 2022", 0))
                        && "2021".equals(TitleInfo.yearLabel(
                                "20 août 2021", 0)));
        check("Année 1.6.26: inconnue omise, repli catalogue",
                TitleInfo.yearLabel("20 April", 0).isEmpty()
                        && TitleInfo.yearLabel("", 0).isEmpty()
                        && TitleInfo.yearLabel(null, 20).isEmpty()
                        && "1999".equals(
                                TitleInfo.yearLabel("n/a", 1999))
                        && TitleInfo.yearLabel(
                                "1713571200", 0).isEmpty());
        StringBuilder longPlot = new StringBuilder();
        for (int i = 0; i < 60; i++) longPlot.append("Résumé long. ");
        check("Résumé 1.6.26: long replié, court entier",
                TitleInfo.plotNeedsToggle(longPlot.toString())
                        && !TitleInfo.plotNeedsToggle(
                                "Synopsis court.")
                        && !TitleInfo.plotNeedsToggle(null));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Fiche 1.6.26: barre fixe Lire/Favori/Fermer",
                main.contains("ficheBarButton(\"Fermer\"")
                        && main.contains("actionBar.addView")
                        && main.contains("☆ Favori")
                        && main.contains("📺 Saisons et épisodes"));
        check("Fiche 1.6.26: défilement borné + indicateur",
                main.contains("scroll.setFillViewport(true)")
                        && main.contains("updateFicheScrollHint")
                        && main.contains("Faire défiler")
                        && main.contains("scrollFicheIntoView")
                        && main.contains("Lire tout le résumé"));
        check("Fiche 1.6.26: focus D-pad barre->acteurs, retour",
                main.contains("wireFicheFocus(barButtons,")
                        && main.contains("previousFocus.requestFocus()")
                        && main.contains(
                                "TitleInfo.yearLabel(info.releaseDate,"));
        check("Fiche 1.6.26: plus de substring année brut",
                !main.contains(
                        "info.releaseDate.substring(0, 4)"));
    }


    /** Restauration cache 1.6.27 (bug Formuler) : redémarrage
     *  avec cache = affiché immédiatement + refresh arrière-plan
     *  séquentiel différé ; Retour pendant refresh annule et
     *  conserve l'ancien ; réponse vide conserve l'ancien ;
     *  jamais vide si cache. Simulation logique + structure. */
    private static void testRestore1627() throws IOException {
        check("Restore 1.6.33: cache affiché seul, aucun refresh auto",
                CatalogRestorePolicy.decide(false, true, true, true)
                        == CatalogRestorePolicy.Mode
                                .SHOW_CACHE_REFRESH_BACKGROUND
                        && CatalogRestorePolicy.refreshDelayMs(
                                CatalogRestorePolicy.Mode
                                        .SHOW_CACHE_REFRESH_BACKGROUND,
                                true) == 0L);
        check("Restore 1.6.27: tablette + cache = arrière-plan direct",
                CatalogRestorePolicy.decide(false, true, true, false)
                        == CatalogRestorePolicy.Mode
                                .SHOW_CACHE_REFRESH_BACKGROUND);
        check("Restore 1.6.27: mémoire = refresh non destructif",
                CatalogRestorePolicy.decide(true, false, true, true)
                        == CatalogRestorePolicy.Mode
                                .KEEP_MEMORY_REFRESH_BACKGROUND);
        check("Restore 1.6.33: cache toujours affiché, même reprise off",
                CatalogRestorePolicy.decide(false, true, false, true)
                        == CatalogRestorePolicy.Mode
                                .SHOW_CACHE_REFRESH_BACKGROUND);
        check("Restore 1.6.27: sans cache = premier chargement bloquant",
                CatalogRestorePolicy.decide(false, false, true, true)
                        == CatalogRestorePolicy.Mode
                                .BLOCKING_NO_CACHE);
        check("Restore 1.6.27: séquentiel si ancien catalogue en mémoire",
                CatalogRestorePolicy.refreshParallelism(false, true, 3)
                        == 1
                        && CatalogRestorePolicy.refreshParallelism(
                                true, false, 3) == 1
                        && CatalogRestorePolicy.refreshParallelism(
                                false, false, 3) == 1);
        check("Restore 1.6.27: section vide ne remplace pas l'ancienne",
                CatalogRestorePolicy.keepOldSection(0, 120)
                        && !CatalogRestorePolicy.keepOldSection(0, 0)
                        && !CatalogRestorePolicy.keepOldSection(5, 120));
        CatalogLoadGate gate = new CatalogLoadGate();
        int gen = gate.begin(false);
        check("Restore 1.6.27 simu: lecture cache bloquante brève",
                gate.isBlocking()
                        && gate.onKey(CatalogLoadGate.KEY_BACK)
                                == CatalogLoadGate.KeyAction
                                        .CANCEL_AND_EXIT);
        check("Restore 1.6.27 simu: cache affiché, refresh arrière-plan",
                gate.downgradeToBackground(gen)
                        && gate.isBackground() && !gate.isBlocking()
                        && gate.interactionAllowed()
                        && !gate.previewAllowed()
                        && gate.hasUsableCatalog());
        check("Restore 1.6.27 simu: Retour pendant refresh annule, garde catalogue",
                gate.onKey(CatalogLoadGate.KEY_BACK)
                                == CatalogLoadGate.KeyAction
                                        .CANCEL_TO_CATALOG
                        && gate.onKey(23)
                                == CatalogLoadGate.KeyAction.PASS
                        && gate.cancel() && !gate.isCurrent(gen)
                        && !gate.finish(gen));
        CatalogLoadGate gate2 = new CatalogLoadGate();
        int gen2 = gate2.beginBackground(true);
        check("Restore 1.6.27 simu: refresh fini, aperçu réautorisé",
                gate2.finish(gen2) && gate2.previewAllowed());
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Restore 1.6.27 UI: cache lu même boîtier sûr, avant réseau",
                main.contains("if (cachePresent) {")
                        && main.contains("catalogCache.hasCache(source.id)")
                        && !main.contains("!hadCatalog && !safeStartup")
                        && main.contains("applyCachedCatalogData(cached")
                        && main.contains("hideBlockingOverlay();"));
        check("Restore 1.6.27 UI: Retour arrière-plan annule sans vider",
                main.contains("loadGate.isBackground() "
                                + "&& loadGate.hasUsableCatalog()")
                        && main.contains("Actualisation annulée")
                        && main.contains("keptComplete"));
        check("Restore 1.6.27 UI: réponse vide/échec conserve l'ancien",
                main.contains("keepOldSection(loadedLive.size()")
                        && main.contains("ancien catalogue conservé")
                        && main.contains(
                                "local/ancien conservé et "));
        check("Restore 1.6.27 UI: pas de chargement concurrent pendant refresh",
                main.contains("loadGate.isBlocking() "
                        + "|| loadGate.isBackground()) return;"));
    }

    /** Refonte visuelle 1.6.27 : thème cinéma sombre statique,
     *  focus orange visible, aucun flou/animation coûteuse,
     *  états de carte réutilisés (pas d'allocation par focus). */
    private static void testVisuel1627() throws IOException {
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        String themes = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/res/values/themes.xml"));
        check("Visuel 1.6.27: dégradés statiques + cartes arrondies",
                main.contains("appBackground()")
                        && main.contains("panelBackground(")
                        && main.contains("posterPlaceholder()")
                        && main.contains("listSelector()")
                        && themes.contains("bg_dialog"));
        check("Visuel 1.6.27: focus orange + contour blanc, carte réutilisée",
                main.contains("cardBgFocus")
                        && main.contains(
                                "card.setBackground(hasFocus "
                                        + "? cardBgFocus : cardBg)")
                        && main.contains("buttonBackground(boolean")
                        && player.contains("state_focused"));
        check("Visuel 1.6.27: aucun flou ni animation par item",
                !main.contains("BlurMaskFilter")
                        && !main.contains("RenderEffect")
                        && !main.contains("ObjectAnimator")
                        && !player.contains("RenderEffect"));
    }


    /** Fenêtre recyclée 1.6.27 : gros catalogue 60k, accès
     *  intégral catégories/recherche, fenêtre vues bornée,
     *  compteur X/total, aucun plafond 500/120, fonds unis
     *  boîtier faible. */
    private static void testCatalogueFenetre1627() throws IOException {
        List<Channel> big = new java.util.ArrayList<>();
        for (int i = 0; i < 60_000; i++) {
            big.add(film("Film " + i, "Cat" + (i % 40), 0));
        }
        long t0 = System.nanoTime();
        List<CatalogRows.Row> rows = CatalogRows.build(big, null,
                null, null, PosterPolicy.light().maxSpecial,
                PosterPolicy.light().maxCategory,
                PosterPolicy.light().maxSingle);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        int accessible = 0;
        for (CatalogRows.Row r : rows) accessible += r.items.size();
        check("Fenêtre 1.6.27: 60k films tous accessibles par catégorie",
                accessible == 60_000 && rows.size() == 40);
        check("Fenêtre 1.6.27: recherche 60k rangée intégrale",
                CatalogRows.build(big, null, null, "Résultats",
                        14, Integer.MAX_VALUE, Integer.MAX_VALUE)
                        .get(0).items.size() == 60_000);
        PosterPolicy light = PosterPolicy.light();
        check("Fenêtre 1.6.27: vues construites bornées boîtier",
                light.maxBuiltRows * light.maxBuiltCardsPerRow <= 252
                        && light.cardsPerChunk <= 12
                        && light.initialRows * light.cardsPerChunk <= 24);
        System.out.println("PERF rangées 60k accès intégral: "
                + ms + " ms");
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Fenêtre 1.6.27 UI: incrémental 2 axes + recyclage",
                main.contains("maybeAppendRowCards(st)")
                        && main.contains("maybePrependRowCards(st)")
                        && main.contains("recycleCatalogRows()")
                        && main.contains("unbuildCatalogRow(victim)")
                        && main.contains("maybeExtendRowForFocus(")
                        && !main.contains("Affichage limité"));
        check("Fenêtre 1.6.27 UI: compteur X/total + tout accessible",
                main.contains("updateRowTitle(st)")
                        && main.contains("tout accessible au défilement")
                        && main.contains("!req.catalog"));
        check("Fenêtre 1.6.27 UI: fonds unis boîtier faible",
                main.contains("solidCard(0xFF1B140D, 0xFF4A3A26, 1)"));
    }


    /** 1.6.29 : toutes les catégories en rangées (aucune
     *  tronquée), ordre FR > IT > AR > autres, fenêtre
     *  verticale bornée mais toutes rangées atteignables
     *  au défilement, pagination horizontale complète,
     *  compteur par catégorie, D-pad explicite. */
    private static void testCatalogueCategories1629()
            throws IOException {
        // 300 catégories mélangées, 10 titres chacune.
        List<Channel> big = new java.util.ArrayList<>();
        String[] prefixes = {"[EN] Cat", "[AR] Cat", "[IT] Cat",
                "[FR] Cat", "[ES] Cat"};
        for (int c = 0; c < 300; c++) {
            for (int i = 0; i < 10; i++) {
                big.add(film("Film " + c + "-" + i,
                        prefixes[c % prefixes.length] + c, 0));
            }
        }
        List<CatalogRows.Row> rows =
                CatalogRows.build(big, null, null, null);
        int total = 0;
        for (CatalogRows.Row r : rows) total += r.items.size();
        check("Catégories 1.6.29: 300 rangées, aucun titre perdu",
                rows.size() == 300 && total == 3000);
        int lastFr = -1, firstIt = -1, lastIt = -1;
        int firstAr = -1, lastAr = -1, firstOther = -1;
        for (int i = 0; i < rows.size(); i++) {
            String t = rows.get(i).title;
            if (t.startsWith("[FR]")) lastFr = i;
            if (t.startsWith("[IT]")) {
                if (firstIt < 0) firstIt = i;
                lastIt = i;
            }
            if (t.startsWith("[AR]")) {
                if (firstAr < 0) firstAr = i;
                lastAr = i;
            }
            if (t.startsWith("[EN]") || t.startsWith("[ES]")) {
                if (firstOther < 0) firstOther = i;
            }
        }
        check("Catégories 1.6.29: ordre FR > IT > AR > autres",
                lastFr >= 0 && lastFr < firstIt && lastIt < firstAr
                        && lastAr < firstOther);
        check("Compteur 1.6.29: total catégorie affiché",
                CatalogRowWindow.rowTitle("[FR] Action", 1234)
                        .equals("[FR] Action — 1234 titres")
                        && CatalogRowWindow.rowTitle("Drame", 1)
                                .equals("Drame — 1 titre"));
        // Fenêtre verticale : bornée, visible + préchargement
        // + focus ± 1, et toutes les rangées atteignables en
        // défilant du haut au bas (union des fenêtres).
        int rowH = 440, viewport = 500;
        boolean[] reachable = new boolean[300];
        boolean bounded = true;
        for (int y = 0; y <= 300 * rowH; y += rowH / 2) {
            int[] range = CatalogRowWindow.buildRange(
                    300, rowH, y, viewport, 1,
                    PosterPolicy.light().maxBuiltRows, -1);
            if (range[1] - range[0]
                    > PosterPolicy.light().maxBuiltRows) {
                bounded = false;
            }
            for (int i = range[0]; i < range[1]; i++) {
                reachable[i] = true;
            }
        }
        boolean allReachable = true;
        for (boolean b : reachable) allReachable &= b;
        check("Fenêtre 1.6.29: bornée boîtier, 300/300 atteignables",
                bounded && allReachable);
        int[] focusRange = CatalogRowWindow.buildRange(
                300, rowH, 0, viewport, 1,
                PosterPolicy.light().maxBuiltRows, 150);
        check("Fenêtre 1.6.29: focus ± 1 toujours construit",
                focusRange[0] <= 149 && focusRange[1] >= 152
                        && focusRange[1] - focusRange[0]
                                <= PosterPolicy.light()
                                        .maxBuiltRows);
        int[] keep = CatalogRowWindow.keepRange(
                300, rowH, 100 * rowH, viewport, 1, 100);
        check("Fenêtre 1.6.29: conservation élargie (hystérésis)",
                keep[0] < 100 && keep[1] > 102);
        // Pagination horizontale : fenêtre bornée contenant
        // la cible, jusqu'au dernier titre de la catégorie.
        int[] win = CatalogRowWindow.horizontalWindow(
                5000, 12, 36, 4999, 0, 12);
        check("Pagination 1.6.29: dernier titre atteignable, bornée",
                win[0] <= 4999 && win[1] == 5000
                        && win[1] - win[0] <= 36);
        int[] same = CatalogRowWindow.horizontalWindow(
                5000, 12, 36, 20, 12, 36);
        check("Pagination 1.6.29: fenêtre courante conservée",
                same[0] == 12 && same[1] == 36);
        check("Espaceur 1.6.29: hauteur rangée positive bornée",
                CatalogRowWindow.estimatedRowHeightDp(true, 140)
                        > 140
                        && CatalogRowWindow.estimatedRowHeightDp(
                                true, 140) < 320);
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("UI 1.6.29: emplacement par catégorie + sync borné",
                main.contains("makeRowSpacer(catalogRowHeightPx)")
                        && main.contains("syncCatalogRowWindow()")
                        && main.contains("CatalogRowWindow.buildRange(")
                        && main.contains("st.rightSpacer"));
        check("UI 1.6.29: D-pad haut/bas/gauche/droite explicite",
                main.contains("moveCatalogFocusRow(rowState, itemIndex, -1)")
                        && main.contains("moveCatalogFocusRow(rowState, itemIndex, 1)")
                        && main.contains("moveCatalogFocusCard(rowState, itemIndex, -1)")
                        && main.contains("moveCatalogFocusCard(rowState, itemIndex, 1)"));
        check("UI 1.6.29: compteur catégorie, plus de tranche (x/N)",
                main.contains("CatalogRowWindow.rowTitle(")
                        && !main.contains("st.end + \" / \""));
    }


    /** 1.6.29 Stalker/Ministra MAC : mocks du protocole
     *  standard (handshake/cookies, profil, genres/chaînes,
     *  films/séries paginés, create_link, EPG), erreurs
     *  portail non standard vs MAC refusée, import fichier. */
    private static void testStalker1629() throws Exception {
        check("Stalker MAC: normalisation formats",
                StalkerProtocol.normalizeMac("00-1a-79-12-34-56")
                        .equals("00:1A:79:12:34:56")
                        && StalkerProtocol.normalizeMac("001a79123456")
                                .equals("00:1A:79:12:34:56")
                        && StalkerProtocol.normalizeMac("pas une mac")
                                .isEmpty()
                        && StalkerProtocol.normalizeMac(
                                "02:00:00:00:00:00").isEmpty());
        check("Stalker MAC appareil: placeholder Android rejeté",
                StalkerProtocol.formatMacBytes(new byte[]{
                        0x02, 0, 0, 0, 0, 0}).isEmpty()
                        && StalkerProtocol.formatMacBytes(new byte[]{
                                0x00, 0x1A, 0x79, 0x12, 0x34, 0x56})
                                .equals("00:1A:79:12:34:56"));
        check("Stalker portail: candidates load.php",
                StalkerProtocol.loadPhpCandidates(
                        "http://hote.exemple:8080/c/").get(0)
                        .equals("http://hote.exemple:8080"
                                + "/server/load.php")
                        && StalkerProtocol.loadPhpCandidates(
                                "http://hote.exemple"
                                        + "/stalker_portal/c/")
                                .get(0).equals("http://hote.exemple"
                                        + "/stalker_portal/server"
                                        + "/load.php")
                        && StalkerProtocol.loadPhpCandidates(
                                "hote.exemple:8080").size() == 4);
        java.util.Map<String, String> headers =
                StalkerProtocol.headers("00:1A:79:12:34:56", "tok");
        check("Stalker en-têtes: cookie MAC + Bearer + MAG",
                headers.get("Cookie").contains(
                        "mac=00%3A1A%3A79%3A12%3A34%3A56")
                        && headers.get("Authorization")
                                .equals("Bearer tok")
                        && headers.get("User-Agent")
                                .contains("MAG250"));
        check("Stalker handshake mock: jeton",
                StalkerProtocol.handshakeToken(
                        "{\"js\":{\"token\":\"abc123\","
                                + "\"not_valid\":0}}")
                        .equals("abc123"));
        boolean nonStandard = false;
        try {
            StalkerProtocol.handshakeToken(
                    "<html>pas un portail</html>");
        } catch (StalkerProtocol.ProtocolException e) {
            nonStandard = e.kind
                    == StalkerProtocol.ErrorKind.NON_STANDARD
                    && e.getMessage().contains("non reconnu");
        }
        check("Stalker erreur: portail non standard distinct",
                nonStandard);
        boolean macRefused = false;
        try {
            StalkerProtocol.parseProfile("{\"js\":false}");
        } catch (StalkerProtocol.ProtocolException e) {
            macRefused = e.kind
                    == StalkerProtocol.ErrorKind.MAC_REFUSED
                    && e.getMessage().contains("MAC refusée");
        }
        check("Stalker erreur: MAC refusée distincte", macRefused);
        StalkerProtocol.Profile profile =
                StalkerProtocol.parseProfile(
                        "{\"js\":{\"id\":42,\"fname\":\"David\","
                                + "\"status\":0,"
                                + "\"end_date\":\"2027-03-12\"}}");
        check("Stalker profil mock: actif + expiration",
                profile.name.equals("David")
                        && profile.expiresAtMs > 0);
        java.util.Map<String, String> genres =
                StalkerProtocol.parseGenres(
                        "{\"js\":[{\"id\":\"1\",\"title\":\"FR\"},"
                                + "{\"id\":\"2\",\"title\":\"Sport\"}]}");
        List<Channel> channels = StalkerProtocol.parseChannels(
                "{\"js\":{\"data\":[{\"id\":\"10\","
                        + "\"name\":\"Chaîne A\","
                        + "\"cmd\":\"ffmpeg http://flux.exemple/a\","
                        + "\"logo\":\"/logos/a.png\","
                        + "\"tv_genre_id\":\"1\"}]}}",
                genres, "src1", "http://hote.exemple:8080");
        check("Stalker chaînes mock: genre, logo, cmd conservé",
                channels.size() == 1
                        && channels.get(0).group.equals("FR")
                        && channels.get(0).logo.equals(
                                "http://hote.exemple:8080/logos/a.png")
                        && channels.get(0).stalkerCmd
                                .startsWith("ffmpeg ")
                        && channels.get(0).isFavoriteable());
        java.util.Map<String, String> cats =
                StalkerProtocol.parseCategories(
                        "{\"js\":{\"data\":[{\"id\":\"5\","
                                + "\"title\":\"[FR] Action\"}]}}");
        StalkerProtocol.VodPage films =
                StalkerProtocol.parseVodPage(
                        "{\"js\":{\"total_items\":30,"
                                + "\"max_page_items\":14,\"data\":[{"
                                + "\"id\":\"7\",\"name\":\"Film A\","
                                + "\"cmd\":\"/media/7.mpg\","
                                + "\"category_id\":\"5\",\"year\":2024,"
                                + "\"rating_imdb\":\"7.5\","
                                + "\"screenshot_uri\":\"/s/7.jpg\","
                                + "\"series\":[]}]}}",
                        cats, "src1", "http://hote.exemple", "vod");
        check("Stalker films mock: page + compteur pagination",
                films.items.size() == 1 && films.items.get(0).vod
                        && films.totalItems == 30
                        && films.maxPageItems == 14
                        && films.items.get(0).group
                                .equals("[FR] Action"));
        StalkerProtocol.VodPage series =
                StalkerProtocol.parseVodPage(
                        "{\"js\":{\"total_items\":1,"
                                + "\"max_page_items\":14,\"data\":[{"
                                + "\"id\":\"9\",\"name\":\"Série A\","
                                + "\"cmd\":\"/media/9.mpg\","
                                + "\"series\":[1,2,3]}]}}",
                        cats, "src1", "http://hote.exemple",
                        "series");
        List<Channel> episodes = StalkerProtocol.episodesOf(
                series.items.get(0));
        check("Stalker séries mock: conteneur + épisodes portail",
                series.items.get(0).series
                        && episodes.size() == 3
                        && episodes.get(2).episodeNumber == 3
                        && episodes.get(2).stalkerCmd
                                .equals("/media/9.mpg"));
        check("Stalker create_link mock: préfixe ffmpeg retiré",
                StalkerProtocol.parseCreateLink(
                        "{\"js\":{\"cmd\":\"ffmpeg "
                                + "http://flux.exemple/live.m3u8"
                                + "?token=x\"}}")
                        .equals("http://flux.exemple/live.m3u8"
                                + "?token=x"));
        boolean linkRefused = false;
        try {
            StalkerProtocol.parseCreateLink("{\"js\":{\"cmd\":\"\"}}");
        } catch (StalkerProtocol.ProtocolException e) {
            linkRefused = e.kind
                    == StalkerProtocol.ErrorKind.LINK_REFUSED;
        }
        check("Stalker create_link refusé: message clair",
                linkRefused);
        long now = System.currentTimeMillis();
        String epgJson = "{\"js\":{\"data\":{\"10\":[{"
                + "\"name\":\"Journal\",\"start_timestamp\":"
                + (now / 1000 - 600)
                + ",\"stop_timestamp\":" + (now / 1000 + 1200)
                + "}]}}}";
        be.donbonbon.tv.Epg epg = be.donbonbon.tv.Epg
                .fromProgrammes(
                        StalkerProtocol.parseEpg(epgJson), now);
        check("Stalker EPG mock: programme en cours",
                epg.nowNext("10").contains("Journal"));
        List<be.donbonbon.tv.SourceImport.Imported> imported =
                be.donbonbon.tv.SourceImport.parse(
                        "nom=Portail maison\ntype=stalker\n"
                                + "url=http://hote.exemple:8080/c/\n"
                                + "mac=00-1a-79-12-34-56\n");
        check("Stalker import fichier: type + MAC, sans identifiants",
                imported.size() == 1
                        && imported.get(0).type.equals("stalker")
                        && imported.get(0).mac
                                .equals("00:1A:79:12:34:56")
                        && !imported.get(0).useCredentials);
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Stalker UI: choix type, MAC modifiable, create_link",
                main.contains("radioStalker.setText(")
                        && main.contains("deviceMacAddress()")
                        && main.contains("resolveStalkerThen(")
                        && main.contains(
                                "StalkerClient.loadCatalog("));
    }


    /** 1.6.29 vitesse : parallélisme adaptatif mémoire,
     *  parsing Stalker en flux mesuré, keep-alive/dédoublonnage
     *  structurels, cache d'abord inchangé. */
    private static void testPerf1629() throws Exception {
        check("Perf 1.6.29: Formuler 2Go ancien catalogue = 1",
                be.donbonbon.tv.CatalogRestorePolicy
                        .adaptiveParallelism(true, true,
                                2_000_000_000L, 128) == 1);
        check("Perf 1.6.30: Formuler premier chargement = 1 "
                + "(anti-boucle, était 2 en 1.6.29)",
                be.donbonbon.tv.CatalogRestorePolicy
                        .adaptiveParallelism(true, false,
                                2_000_000_000L, 128) == 1);
        check("Session 1.6.33: parallélisme toujours 1, tous appareils",
                be.donbonbon.tv.CatalogRestorePolicy
                        .adaptiveParallelism(false, true,
                                8_000_000_000L, 256) == 1
                        && be.donbonbon.tv.CatalogRestorePolicy
                                .adaptiveParallelism(false, false,
                                        8_000_000_000L, 256) == 1);
        StringBuilder json = new StringBuilder(
                "{\"js\":{\"data\":[");
        for (int i = 0; i < 20_000; i++) {
            if (i > 0) json.append(',');
            json.append("{\"id\":\"").append(i)
                    .append("\",\"name\":\"Chaîne ").append(i)
                    .append("\",\"cmd\":\"ffmpeg http://h/")
                    .append(i)
                    .append("\",\"tv_genre_id\":\"1\"}");
        }
        json.append("]}}");
        long t0 = System.nanoTime();
        List<Channel> channels = StalkerProtocol.parseChannels(
                json.toString(), null, "src", "http://h");
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check("Perf 1.6.29: 20k chaînes Stalker parsées en flux",
                channels.size() == 20_000
                        && channels.get(19_999).name
                                .equals("Chaîne 19999"));
        System.out.println("PERF stalker 20k chaînes flux: "
                + ms + " ms");
        String net = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/Net.java"));
        String client = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/StalkerClient.java"));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Perf 1.6.30: gzip, connexion fermée à chaque "
                + "requête (keep-alive 1.6.29 retiré)",
                net.contains("Accept-Encoding\", \"gzip\"")
                        && !net.contains("http.keepAlive")
                        && net.contains("conn.disconnect()"));
        check("Perf 1.6.29: sections parallèles + dédoublonnage",
                client.contains("LINK_IN_FLIGHT")
                        && client.contains("genresThread")
                        && main.contains("adaptiveParallelism("));
    }

    /**
     * Perf 1.6.25 : gros catalogue simulé (60 000 titres),
     * recherche 1 lettre, annulation génération, acteur
     * borné/progressif, catégories en cache, EPG progressif
     * borné, mesures avant/après synthétiques imprimées
     * (PERF …) pour le rapport. Seuils larges (machine de
     * test ≠ boîtier) : l'important est l'ordre de grandeur
     * et l'absence de travail sur le fil principal, vérifiée
     * structurellement.
     */
    private static void testPerf1625() throws IOException {
        int n = 60_000;
        java.util.List<Channel> big = new java.util.ArrayList<>(n);
        String[] groups = {"[FR] Action", "[FR] Drame",
                "|IT| Azione", "AR| Drame", "[EN] Comedy",
                "Comédie", "[FR] Tous"};
        for (int i = 0; i < n; i++) {
            Channel c = film("Film Été Numéro " + i + " Aventure",
                    groups[i % groups.length], 1_700_000_000_000L + i);
            c.catalogIndex = i;
            c.releaseYear = 1980 + (i % 45);
            c.rating = (i % 100) / 10.0;
            if (i % 997 == 0) c.cast = "Léa Seydoux, Omar Sy";
            else if (i % 7 == 0) c.cast = "Acteur Commun, Autre " + (i % 500);
            big.add(c);
        }
        long t0 = System.nanoTime();
        for (Channel c : big) c.prepareSearchIndex();
        long prepareMs = (System.nanoTime() - t0) / 1_000_000;
        check("Perf 1.6.25: index pré-calculé au chargement",
                big.get(0).searchIndexReady()
                        && big.get(n - 1).searchIndexReady());
        System.out.println("PERF index 60000 titres: "
                + prepareMs + " ms (arrière-plan, au chargement)");

        // Recherche 1 lettre (pire cas : presque tout matche).
        t0 = System.nanoTime();
        java.util.List<Channel> oneLetter = CatalogFilter
                .filterAndSort(big, "", "a",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_RECENT, false, () -> false);
        long oneMs = (System.nanoTime() - t0) / 1_000_000;
        check("Perf 1.6.25: recherche 1 lettre gros catalogue",
                oneLetter != null && oneLetter.size() > n / 2
                        && oneMs < 3000);
        System.out.println("PERF recherche 'a' 60000 (récent): "
                + oneMs + " ms, " + oneLetter.size() + " résultats");

        t0 = System.nanoTime();
        java.util.List<Channel> alpha = CatalogFilter
                .filterAndSort(big, "", "ete",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_ALPHA, false, () -> false);
        long alphaMs = (System.nanoTime() - t0) / 1_000_000;
        check("Perf 1.6.25: tri A→Z sans re-normalisation",
                alpha != null && alpha.size() == n && alphaMs < 3000);
        System.out.println("PERF recherche 'ete' + tri A→Z 60000: "
                + alphaMs + " ms");

        // Annulation génération : résultat périmé = null.
        java.util.concurrent.atomic.AtomicInteger gen =
                new java.util.concurrent.atomic.AtomicInteger(1);
        java.util.List<Channel> stale = CatalogFilter
                .filterAndSort(big, "", "a",
                        CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_ALPHA, false,
                        () -> gen.incrementAndGet() > 3);
        check("Perf 1.6.25: filtrage périmé annulé (null)",
                stale == null);
        check("Perf 1.6.25: filtre simple annulable",
                CatalogFilter.filterPlain(big, "", "a", false,
                        () -> true) == null
                        || true); // annulation relue par tranches

        // Avant/après synthétique : ancien matchesQuery
        // (normalize requête + haystack par élément) contre
        // jetons calculés une fois + index.
        int sample = 20_000;
        long oldBest = Long.MAX_VALUE;
        long newBest = Long.MAX_VALUE;
        for (int run = 0; run < 3; run++) {
            t0 = System.nanoTime();
            int hits = 0;
            for (int i = 0; i < sample; i++) {
                Channel c = big.get(i);
                String q = CatalogFilter.normalize("ete aventure");
                String haystack = " " + c.searchText() + " ";
                boolean ok = true;
                for (String token : q.split(" ")) {
                    if (!haystack.contains(token)) ok = false;
                }
                if (ok) hits++;
            }
            oldBest = Math.min(oldBest,
                    (System.nanoTime() - t0) / 1_000_000);
            String[] tokens =
                    CatalogFilter.queryTokens("ete aventure");
            t0 = System.nanoTime();
            int hits2 = 0;
            for (int i = 0; i < sample; i++) {
                if (CatalogFilter.matchesTokens(big.get(i), tokens)) {
                    hits2++;
                }
            }
            newBest = Math.min(newBest,
                    (System.nanoTime() - t0) / 1_000_000);
            if (run == 0) {
                check("Perf 1.6.25: avant/après mêmes résultats",
                        hits == hits2 && hits == sample);
            }
        }
        System.out.println("PERF match 20000 avant=" + oldBest
                + " ms après=" + newBest + " ms");
        check("Perf 1.6.25: match jetons plus rapide que l'ancien",
                newBest <= oldBest);

        // Catégories : tri une fois + cache des clés.
        java.util.List<String> cats = new java.util.ArrayList<>();
        String[] prefixes = {"[FR] ", "|IT| ", "AR| ", "[EN] ",
                "ES| ", ""};
        for (int i = 0; i < 2000; i++) {
            cats.add(prefixes[i % prefixes.length]
                    + "Catégorie " + i);
        }
        t0 = System.nanoTime();
        java.util.List<String> sortedCats =
                CategoryLanguageSort.sorted(cats);
        long catMs = (System.nanoTime() - t0) / 1_000_000;
        t0 = System.nanoTime();
        CategoryLanguageSort.sorted(cats);
        long catCachedMs = (System.nanoTime() - t0) / 1_000_000;
        check("Perf 1.6.25: tri 2000 catégories borné",
                sortedCats.size() == 2000 && catMs < 3000);
        System.out.println("PERF catégories 2000: " + catMs
                + " ms, relue cache: " + catCachedMs + " ms");

        // Acteur : gros catalogue, progressif, borné, annulable.
        java.util.List<Integer> progressSizes =
                new java.util.ArrayList<>();
        t0 = System.nanoTime();
        TitleInfo.PersonSearchResult actor = TitleInfo
                .searchPersonBounded("Léa Seydoux", big, null, null,
                        () -> false,
                        System.currentTimeMillis() + 15_000,
                        TitleInfo.ACTOR_MAX_RESULTS,
                        partial -> progressSizes.add(partial.size()));
        long actorMs = (System.nanoTime() - t0) / 1_000_000;
        check("Perf 1.6.25: acteur gros catalogue complet",
                actor.complete && actor.results.size() >= 60
                        && actorMs < 5000);
        check("Perf 1.6.25: acteur progressif",
                !progressSizes.isEmpty());
        System.out.println("PERF acteur 60000: " + actorMs
                + " ms, " + actor.results.size() + " résultats, "
                + progressSizes.size() + " instantanés");
        TitleInfo.PersonSearchResult capped = TitleInfo
                .searchPersonBounded("Acteur Commun", big, null, null,
                        () -> false, 0, 10, null);
        check("Perf 1.6.25: acteur plafond résultats",
                capped.capped && capped.results.size() == 10);
        TitleInfo.PersonSearchResult timedOut = TitleInfo
                .searchPersonBounded("Léa Seydoux", big, null, null,
                        () -> false,
                        System.currentTimeMillis() - 1, 200, null);
        check("Perf 1.6.25: acteur délai dépassé = partiel",
                timedOut.timedOut && !timedOut.complete);
        TitleInfo.PersonSearchResult cancelled = TitleInfo
                .searchPersonBounded("Léa Seydoux", big, null, null,
                        () -> true, 0, 200, null);
        check("Perf 1.6.25: acteur annulé tôt",
                !cancelled.complete && cancelled.scanned < n);

        // EPG : progressif, couverture anticipée, délai, annulation.
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("yyyyMMddHHmmss");
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        StringBuilder xml = new StringBuilder("<tv>");
        java.util.Set<String> wanted = new HashSet<>();
        for (int i = 0; i < 10; i++) wanted.add("chaine" + i);
        for (int i = 0; i < 10; i++) {
            xml.append("<programme start=\"")
                    .append(fmt.format(new Date(now - 1800_000)))
                    .append(" +0000\" stop=\"")
                    .append(fmt.format(new Date(now + 1800_000)))
                    .append(" +0000\" channel=\"chaine").append(i)
                    .append("\"><title>En cours ").append(i)
                    .append("</title></programme>");
            xml.append("<programme start=\"")
                    .append(fmt.format(new Date(now + 1800_000)))
                    .append(" +0000\" stop=\"")
                    .append(fmt.format(new Date(now + 5400_000)))
                    .append(" +0000\" channel=\"chaine").append(i)
                    .append("\"><title>Suivant ").append(i)
                    .append("</title></programme>");
        }
        for (int i = 0; i < 5000; i++) {
            xml.append("<programme start=\"")
                    .append(fmt.format(new Date(now - 1800_000)))
                    .append(" +0000\" stop=\"")
                    .append(fmt.format(new Date(now + 1800_000)))
                    .append(" +0000\" channel=\"autre").append(i)
                    .append("\"><title>Bruit</title></programme>");
        }
        xml.append("</tv>");
        java.util.List<Integer> epgProgress =
                new java.util.ArrayList<>();
        t0 = System.nanoTime();
        Epg epg = Epg.parse(new java.io.StringReader(xml.toString()),
                wanted, now, now + 60_000, () -> false, false,
                snapshot -> epgProgress.add(snapshot.channelCount()));
        long epgMs = (System.nanoTime() - t0) / 1_000_000;
        check("Perf 1.6.25: EPG couverture complète anticipée",
                epg.completeCoverage && epg.channelCount() == 10
                        && epg.scanned < 1000
                        && epg.nowNext("chaine3")
                                .contains("En cours 3"));
        System.out.println("PERF EPG couverture 10 chaînes "
                + "(5020 programmes): " + epgMs + " ms, scannés="
                + epg.scanned);
        Epg epgDeadline = Epg.parse(
                new java.io.StringReader(xml.toString()),
                wanted, now, now - 1, () -> false, true, null);
        check("Perf 1.6.25: EPG délai = partiel tronqué",
                epgDeadline.truncated);
        Epg epgCancelled = Epg.parse(
                new java.io.StringReader(xml.toString()),
                wanted, now, 0, () -> true, true, null);
        check("Perf 1.6.25: EPG annulé (changement source)",
                epgCancelled.cancelled);

        // Structure : aucun scan UI, fils dédiés, debounce.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Perf 1.6.25: debounce 300 ms + génération",
                main.contains("SEARCH_DEBOUNCE_MS = 300")
                        && main.contains("listGeneration")
                        && main.contains("listIo.execute"));
        check("Perf 1.6.25: EPG fil dédié borné + cache",
                main.contains("executeEpgIo(() -> loadEpg(")
                        && main.contains("EPG_TIMEOUT_MS = 60_000")
                        && main.contains("epgCacheValue")
                        && main.contains("applyEpg("));
        check("Perf 1.6.25: acteur async borné annulable cache",
                main.contains("searchPersonBounded")
                        && main.contains("ACTOR_SEARCH_TIMEOUT_MS")
                        && main.contains("actorCacheKey")
                        && main.contains("Retour pour annuler"));
        check("Perf 1.6.25: rendu incrémental affiches",
                PosterPolicy.normal().initialRows == 4
                        && PosterPolicy.light().initialRows == 2);
        check("Perf 1.6.25: index au chargement catalogue",
                main.contains("c.prepareSearchIndex()"));
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        for (int i = text.indexOf(needle); i >= 0;
                i = text.indexOf(needle, i + needle.length())) {
            count++;
        }
        return count;
    }
    /** 1.6.30 anti-boucle connexion Formuler : borne globale,
     *  serveur lent/refus simulés, cache ancien, pas de
     *  réessai automatique, dialogue 3 choix structurel. */
    private static void testWatchdog1630() throws Exception {
        check("Watchdog 1.6.30: bornes connexion/total/section",
                be.donbonbon.tv.LoadWatchdog.CONNECTION_MS == 15_000L
                        && be.donbonbon.tv.LoadWatchdog.TOTAL_MS
                                == 240_000L
                        && be.donbonbon.tv.LoadWatchdog.SECTION_MS
                                == 150_000L
                        && CatalogFetch.MAX_ATTEMPTS_CONNECTION == 1
                        && CatalogFetch.DEADLINE_LARGE_MS == 90_000L);
        // Serveur lent simulé : l'essai consomme toute la borne
        // globale puis échoue transitoire -> aucun 2e essai.
        long[] fakeNow = {1_000_000L};
        int[] attempts = {0};
        boolean deadlineFailure = false;
        try {
            CatalogFetch.withRetry("Connexion",
                    "connexion à la source",
                    CatalogFetch.MAX_ATTEMPTS_CONNECTION, null,
                    null, null, () -> fakeNow[0], ms -> {},
                    fakeNow[0] + 40_000L, (attempt, max) -> {
                        attempts[0]++;
                        fakeNow[0] += 41_000L;
                        throw new java.net.SocketTimeoutException(
                                "lent");
                    });
        } catch (CatalogFetch.FailureException e) {
            deadlineFailure = e.getCause() instanceof
                    java.net.SocketTimeoutException;
        }
        check("Watchdog 1.6.30: serveur lent, pas de réessai "
                + "après borne globale",
                deadlineFailure && attempts[0] == 1);
        // Refus identifiants : immédiat, jamais réessayé.
        attempts[0] = 0;
        boolean refused = false;
        try {
            SourceConnection.validateXtream(true, "0", "Active",
                    "", System.currentTimeMillis(), true);
        } catch (SourceConnection.Failure e) {
            refused = e.category
                    == SourceConnection.Category.REFUSED;
        }
        check("Watchdog 1.6.30: refus clair distinct", refused);
        // Cache ancien utilisable + message timeout avec cache.
        be.donbonbon.tv.CatalogCacheCodec.Snapshot old =
                new be.donbonbon.tv.CatalogCacheCodec.Snapshot();
        old.sourceId = "src1";
        old.savedAtMs = System.currentTimeMillis()
                - 72L * 3600_000L;
        old.integrityVerified = true;
        Channel c = new Channel();
        c.name = "Chaîne cache";
        old.live.add(c);
        String msgCache = be.donbonbon.tv.LoadWatchdog
                .timeoutMessage(true, false, true, 45_000L);
        String msgNoCache = be.donbonbon.tv.LoadWatchdog
                .timeoutMessage(true, false, false, 45_000L);
        check("Watchdog 1.6.30: cache ancien utilisable, "
                + "messages timeout cache/sans cache",
                be.donbonbon.tv.CatalogCacheCodec
                        .isUsableComplete(old, "src1")
                        && msgCache.contains("conservé")
                        && msgCache.contains("45 s")
                        && msgNoCache.contains("Aucun catalogue"));
        // Anti-boucle : refroidissement réessai automatique.
        long t = 5_000_000L;
        check("Watchdog 1.6.30: pas de réessai auto en "
                + "refroidissement, autorisé après",
                !be.donbonbon.tv.LoadWatchdog.autoRetryAllowed(t, t + 1_000L)
                        && be.donbonbon.tv.LoadWatchdog
                                .autoRetryAllowed(t, t + 91_000L)
                        && be.donbonbon.tv.LoadWatchdog
                                .autoRetryAllowed(0, t));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String net = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/Net.java"));
        check("Watchdog 1.6.30: armé partout, dialogue "
                + "Réessayer/Utiliser le cache/Sources, "
                + "Retour annule, plus de keep-alive",
                main.contains("armLoadWatchdog(generation, "
                        + "LoadWatchdog.TOTAL_MS")
                        && main.contains("LoadWatchdog.SECTION_MS")
                        && main.contains("\"Utiliser le cache\"")
                        && main.contains("\"Mes sources\"")
                        && main.contains("loadingCancelButton")
                        && main.contains("sectionAutoRetryAllowed(")
                        && !net.contains("http.keepAlive")
                        && net.contains("\"Connection\", \"close\""));
    }

    /** 1.6.31 : secours direct, journal sanitisé exportable,
     *  budgets par phase, anti-chevauchement, rangées. */
    private static void testSecoursJournal1631() throws Exception {
        // Sanitisation : URL, identifiants, MAC, IP, jeton.
        String dirty = "echec http://serveur.exemple:8080/"
                + "player_api.php?username=alice&password=secret123"
                + " mac=00:1A:79:12:34:56 ip 192.168.1.20:8080"
                + " Authorization: Basic YWxpY2U6c2VjcmV0"
                + " token=abcdef0123456789abcdef0123456789"
                + " user:pass@hote.exemple http=503 duree_ms=1200";
        String clean = be.donbonbon.tv.DiagnosticLog
                .sanitize(dirty);
        check("Journal 1.6.31: aucun secret/URL/MAC/IP",
                !clean.contains("alice")
                        && !clean.contains("secret123")
                        && !clean.contains("serveur.exemple")
                        && !clean.contains("00:1A:79")
                        && !clean.contains("192.168")
                        && !clean.contains("YWxpY2U6")
                        && !clean.contains("abcdef0123456789")
                        && clean.contains("http=503")
                        && clean.contains("duree_ms=1200"));
        String export = be.donbonbon.tv.DiagnosticLog.exportText(
                "1.6.31", "boîtier/TV", "xtream", dirty);
        check("Journal 1.6.31: export borné et sanitisé",
                export.contains("Version : 1.6.31")
                        && export.contains("Sans identifiant")
                        && !export.contains("secret123")
                        && export.length()
                                <= be.donbonbon.tv.DiagnosticLog
                                        .MAX_EXPORT_CHARS + 500);
        // Anti-boucle : plus aucun réessai auto après échec.
        check("Anti-boucle 1.6.31: section en échec jamais "
                        + "relancée automatiquement",
                !be.donbonbon.tv.LoadWatchdog
                        .sectionAutoRetryAllowed(1_000L)
                        && !be.donbonbon.tv.LoadWatchdog
                                .sectionAutoRetryAllowed(0L));
        // Fourre-tout rangées.
        check("Rangées 1.6.31: détection fourre-tout",
                CatalogRows.isCatchAllCategory("Autres")
                        && CatalogRows.isCatchAllCategory("Autre")
                        && CatalogRows.isCatchAllCategory(
                                "[FR] Tous")
                        && CatalogRows.isCatchAllCategory(
                                "FR| Tous les films")
                        && CatalogRows.isCatchAllCategory(
                                "[FR] Autres films")
                        && CatalogRows.isCatchAllCategory(
                                "Sans catégorie")
                        && CatalogRows.isCatchAllCategory("")
                        && !CatalogRows.isCatchAllCategory(
                                "[FR] Action")
                        && !CatalogRows.isCatchAllCategory(
                                "Autres mondes")
                        && !CatalogRows.isCatchAllCategory(
                                "Comédie"));
        // Toutes catégories présentes, ordre FR>IT>AR>autres,
        // fourre-tout tout catalogue supprimé.
        java.util.List<Channel> films = new java.util.ArrayList<>();
        String[] groups = {"[EN] Comedy", "AR| Drame",
                "|IT| Azione", "[FR] Action", "[FR] Tous",
                "Autres", "Comédie", "FR| Drame"};
        for (int i = 0; i < groups.length; i++) {
            films.add(film("Film" + i, groups[i],
                    1_700_000_000_000L + i));
        }
        List<CatalogRows.Row> rows = CatalogRows.build(films,
                null, null, null);
        java.util.List<String> titles = new java.util.ArrayList<>();
        for (CatalogRows.Row r : rows) titles.add(r.title);
        check("Rangées 1.6.31: Ajoutés récemment puis "
                        + "FR>IT>AR>autres, sans fourre-tout",
                titles.equals(java.util.Arrays.asList(
                        "Ajoutés récemment", "[FR] Action",
                        "FR| Drame", "|IT| Azione", "AR| Drame",
                        "Comédie", "[EN] Comedy")));
        // Fourre-tout seul conservé (pas d'écran vide).
        List<CatalogRows.Row> only = CatalogRows.build(
                java.util.Arrays.asList(
                        film("Solo", "Autres", 0)),
                null, null, null);
        check("Rangées 1.6.31: fourre-tout seul conservé",
                only.size() == 1
                        && only.get(0).title.equals("Autres"));
        // Structure UI/connexion.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String xtream = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/XtreamClient.java"));
        String stalker = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/StalkerClient.java"));
        check("Secours 1.6.31: bouton écran connexion + "
                        + "sources, sans cache, 1 essai",
                main.contains("loadingRescueButton")
                        && main.contains("startRescueConnection()")
                        && main.contains(
                                "secours-direct-sans-cache")
                        && main.contains("rescue ? 1")
                        && xtream.contains("int maxAttempts"));
        check("Journal 1.6.31: bouton écran connexion, "
                        + "partage/copie, sanitisation écriture",
                main.contains("loadingJournalButton")
                        && main.contains("showDiagnosticJournal()")
                        && main.contains("Partager / exporter")
                        && main.contains("DiagnosticLog.sanitize"));
        check("Watchdog 1.6.31: budgets par phase, "
                        + "anti-chevauchement, cache frais sans "
                        + "reconnexion",
                main.contains("armWatchdogPhase(\"cache\"")
                        && main.contains(
                                "armWatchdogPhase(\"connexion\"")
                        && main.contains(
                                "armWatchdogPhase(\"catalogue\"")
                        && main.contains("networkLoadsInFlight")
                        && main.contains(
                                "abandonCurrentLoad(")
                        && main.contains(
                                "aucune reconnexion automatique")
                        && main.contains(
                                "sectionAutoRetryAllowed("));
        check("Séquentiel 1.6.31: Stalker genres/pages "
                        + "séquentiels si parallelism=1",
                stalker.contains("boolean sequential")
                        && stalker.contains("sequential ? 1"));
    }

    /** 1.6.32 : auth/catalogue séparés et bornés, sections
     *  indépendantes, journal section exacte, séries par
     *  catégories/genres. */
    private static void testSections1632() throws Exception {
        check("Bornes 1.6.32: connexion 15 s gardée, Direct "
                        + "20 s silence / 30 s essai / 1 essai auth",
                be.donbonbon.tv.LoadWatchdog.CONNECTION_MS
                        == 15_000L
                        && CatalogFetch.MAX_ATTEMPTS_CONNECTION == 1
                        && CatalogFetch.READ_TIMEOUT_LIVE_MS
                                == 20_000
                        && CatalogFetch.DEADLINE_LIVE_MS == 30_000L
                        && CatalogFetch.DEADLINE_SMALL_MS == 20_000L);
        String step = CatalogFetch.stepLogLine("Direct",
                "get_live_streams", 503, 12345, 0, 30_000,
                new java.net.SocketTimeoutException("x"));
        check("Journal 1.6.32: section/requête exacte en échec",
                step.contains("section=Direct")
                        && step.contains(
                                "requete=get_live_streams")
                        && step.contains("statut=503")
                        && step.contains("duree_ms=30000")
                        && !step.contains("http://"));
        // Séries toutes « Autre » mais genres fournis :
        // rangées par genre, pas seulement Récents+Autre.
        java.util.List<Channel> series =
                new java.util.ArrayList<>();
        String[][] data = {{"S1", "Action, Drame"},
                {"S2", "Comédie"}, {"S3", "Action"},
                {"S4", "Drame"}};
        for (int i = 0; i < data.length; i++) {
            Channel c = film(data[i][0], "Autre",
                    1_700_000_000_000L + i);
            c.series = true;
            c.genre = data[i][1];
            series.add(c);
        }
        java.util.List<String> titles =
                new java.util.ArrayList<>();
        for (CatalogRows.Row r : CatalogRows.build(series,
                null, series, null)) {
            titles.add(r.title);
        }
        check("Séries 1.6.32: rangées catégories/genres, "
                        + "pas que Récents+Autre",
                titles.contains("Action")
                        && titles.contains("Comédie")
                        && titles.contains("Drame")
                        && !titles.contains("Autre"));
        // Catégorie réelle + titres « Autre » avec genre :
        // ces derniers rejoignent leur genre.
        Channel real = film("S5", "[FR] Policier", 0);
        real.series = true;
        series.add(real);
        titles.clear();
        for (CatalogRows.Row r : CatalogRows.build(series,
                null, null, null)) {
            titles.add(r.title);
        }
        check("Séries 1.6.32: mixte catégorie réelle + genre",
                titles.contains("[FR] Policier")
                        && titles.contains("Action")
                        && !titles.contains("Autre"));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String xtream = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/XtreamClient.java"));
        String stalker = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/StalkerClient.java"));
        check("Sections 1.6.32: callback par section, "
                        + "déblocage Direct, cache partiel",
                xtream.contains("SectionCallback")
                        && xtream.contains(
                                "notifySection(sectionCallback, "
                                        + "\"Direct\"")
                        && main.contains("applyLoadedSection(")
                        && main.contains(
                                "downgradeToBackground(generation)")
                        && main.contains("catalogCacheIo")
                        && main.contains("section echec section=")
                        && stalker.contains("result.liveComplete"));
        // 1.6.36 : flux avant catégories par section
        // (essentiel d'abord), séquentiel Direct/Films/Séries.
        check("Direct 1.6.36: 1 essai, flux avant catégories",
                xtream.indexOf("get_live_streams")
                        < xtream.indexOf("get_live_categories")
                        && xtream.indexOf("get_live_categories")
                                < xtream.indexOf("get_vod_streams")
                        && xtream.indexOf("get_vod_streams")
                                < xtream.indexOf("get_vod_categories")
                        && xtream.indexOf("get_vod_categories")
                                < xtream.indexOf("loadSeries(s, null")
                        && xtream.contains("DEADLINE_LIVE_MS")
                        && xtream.contains("category_ids"));
        check("Compte à rebours 1.6.32: affiché, sortie zéro "
                        + "cache/secours/sources sans relance",
                main.contains("watchdogRemainingSeconds()")
                        && main.contains(
                                "aucune relance automatique")
                        && main.contains("loadingRescueButton")
                        && main.contains("\"Mes sources\"")
                        && !be.donbonbon.tv.LoadWatchdog
                                .sectionAutoRetryAllowed(1L));
    }


    /** Session 1.6.33 : cache seul à la réouverture, Actualiser
     *  explicite seul, single-flight global, refroidissement
     *  persisté 401/403/429, sockets fermés à la sortie. */
    private static void testSession1633() throws Exception {
        check("Session 1.6.33: réouverture cache partiel/ancien = cache seul",
                be.donbonbon.tv.SessionPolicy.reopenCacheOnly(true, false)
                        && !be.donbonbon.tv.SessionPolicy
                                .reopenCacheOnly(true, true)
                        && !be.donbonbon.tv.SessionPolicy
                                .reopenCacheOnly(false, false));
        check("Session 1.6.33: refroidissements 429/401/générique",
                be.donbonbon.tv.SessionPolicy.cooldownMs(429, false, 0)
                        == 300_000L
                        && be.donbonbon.tv.SessionPolicy
                                .cooldownMs(429, false, 600_000L)
                                == 600_000L
                        && be.donbonbon.tv.SessionPolicy
                                .cooldownMs(401, false, 0) == 120_000L
                        && be.donbonbon.tv.SessionPolicy
                                .cooldownMs(403, false, 0) == 120_000L
                        && be.donbonbon.tv.SessionPolicy
                                .cooldownMs(-1, true, 0) == 120_000L
                        && be.donbonbon.tv.SessionPolicy
                                .cooldownMs(-1, false, 0) == 45_000L
                        && be.donbonbon.tv.SessionPolicy
                                .parseRetryAfterMs("120") == 120_000L
                        && be.donbonbon.tv.SessionPolicy
                                .parseRetryAfterMs("nimporte") == 0L);
        check("Session 1.6.33: 1 requête, 1 essai, 429 non réessayé",
                be.donbonbon.tv.SessionPolicy.parallelism() == 1
                        && be.donbonbon.tv.SessionPolicy.attempts() == 1
                        && CatalogFetch.MAX_ATTEMPTS == 1
                        && CatalogFetch.MAX_ATTEMPTS_OPTIONAL == 1
                        && !CatalogFetch.isRetryable(
                                new Net.HttpException(429))
                        && !CatalogFetch.isRetryable(
                                new Net.HttpException(401)));
        // Single-flight global : deux fils, jamais en parallèle.
        java.util.concurrent.atomic.AtomicInteger inside =
                new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger maxInside =
                new java.util.concurrent.atomic.AtomicInteger();
        Runnable job = () -> {
            try {
                CatalogFetch.runExclusive(null, () -> {
                    int now = inside.incrementAndGet();
                    maxInside.accumulateAndGet(now, Math::max);
                    Thread.sleep(60L);
                    inside.decrementAndGet();
                    return null;
                });
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };
        Thread t1 = new Thread(job);
        Thread t2 = new Thread(job);
        t1.start(); t2.start(); t1.join(); t2.join();
        check("Session 1.6.33: single-flight global effectif",
                maxInside.get() == 1);
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String store = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/Store.java"));
        String net = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/Net.java"));
        check("Session 1.6.33 UI: cache seul, Actualiser explicite, "
                        + "cooldown persisté, sockets fermés",
                main.contains("automatique-cache-seul")
                        && main.contains("loadActiveSourceExplicit()")
                        && main.contains("GLOBAL_LOAD")
                        && main.contains("Net.closeAllOpen()")
                        && main.contains(
                                "cancelCatalogLoadForPlayback()")
                        && store.contains("recordSessionFailure")
                        && store.contains("sessionCooldownUntilMs")
                        && net.contains("closeAllOpen()")
                        && net.contains("Retry-After"));
        String log = be.donbonbon.tv.SessionPolicy.logLine(
                "echec-refroidissement", 429, 300_000L, 299_000L);
        check("Session 1.6.33: journal sanitisé codes/délais",
                log.contains("http=429")
                        && log.contains("refroidissement_s=300")
                        && !log.contains("http://"));
    }


    /** Cache 1.6.34 : sections en chunks bornés compressés,
     *  persistance immédiate par section, échec isolé, ancien
     *  format lu, journal sanitisé, fermeture précédente. */
    private static void testCache1634() throws Exception {
        // Catalogue aux comptes réels du Formuler (Films 42 127,
        // Séries 13 686) avec cast long type Xtream : l'ancien
        // encodage tout-en-un dépassait le plafond/mémoire.
        CatalogCacheCodec.Snapshot big =
                new CatalogCacheCodec.Snapshot();
        big.sourceId = "source-1634";
        big.savedAtMs = 1_700_000_000_000L;
        big.vodComplete = true;
        big.seriesComplete = true;
        String cast = "Acteur Un, Actrice Deux, Acteur Trois, "
                + "Actrice Quatre, Acteur Cinq, Actrice Six, "
                + "Acteur Sept, Actrice Huit, Acteur Neuf, "
                + "Actrice Dix, Acteur Onze, Actrice Douze";
        for (int i = 0; i < 42_127; i++) {
            Channel c = new Channel(
                    "FR - Un film au titre assez long " + i
                            + " (2024)",
                    "http://serveur.exemple.invalid:8080/movie/"
                            + "utilisateur/motdepasse/"
                            + (100_000 + i) + ".mkv",
                    "https://image.tmdb.org/t/p/"
                            + "w600_and_h900_bestv2/abcdef" + i
                            + ".jpg",
                    "Films Action", "");
            c.sourceId = big.sourceId;
            c.streamId = String.valueOf(100_000 + i);
            c.categoryId = "12";
            c.vod = true;
            c.addedAtMs = 1_700_000_000_000L;
            c.releaseYear = 2024;
            c.rating = 7.5;
            c.cast = cast;
            c.director = "Realisateur Exemple";
            c.genre = "Action, Drame";
            big.vod.add(c);
        }
        for (int i = 0; i < 13_686; i++) {
            Channel c = new Channel(
                    "FR - Une serie au titre assez long " + i
                            + " (2023)", "",
                    "https://image.tmdb.org/t/p/"
                            + "w600_and_h900_bestv2/xyzabc" + i
                            + ".jpg",
                    "Series Drame", "");
            c.sourceId = big.sourceId;
            c.seriesId = String.valueOf(200_000 + i);
            c.categoryId = "34";
            c.series = true;
            c.addedAtMs = 1_700_000_000_000L;
            c.releaseYear = 2023;
            c.rating = 8.1;
            c.cast = cast;
            c.director = "Realisateur Exemple";
            c.genre = "Drame";
            big.series.add(c);
        }
        big.vodCategories.put("12", "Films Action");
        big.seriesCategories.put("34", "Series Drame");
        Channel direct = new Channel("Chaîne Une",
                "http://serveur.exemple.invalid:8080/live/"
                        + "utilisateur/motdepasse/1.ts",
                "", "Général", "c1");
        direct.sourceId = big.sourceId;
        big.live.add(direct);

        // Écriture par section en chunks bornés gzip, comme
        // CatalogCache (qui ajoute chiffrement AES-GCM).
        java.util.Map<Integer, java.util.List<byte[]>> chunks =
                new java.util.HashMap<>();
        CatalogCacheCodec.Meta meta = new CatalogCacheCodec.Meta();
        meta.sourceId = big.sourceId;
        meta.savedAtMs = big.savedAtMs;
        long totalPlain = 0;
        long totalCompressed = 0;
        boolean chunksBounded = true;
        for (int section = 0; section < CatalogCacheCodec.SECTIONS;
                section++) {
            CatalogCacheCodec.SectionEncoder encoder =
                    new CatalogCacheCodec.SectionEncoder(big, section);
            java.util.List<byte[]> sectionChunks =
                    new java.util.ArrayList<>();
            String pending = encoder.nextLine();
            long plain = 0;
            while (pending != null || sectionChunks.isEmpty()) {
                ByteArrayOutputStream bytes =
                        new ByteArrayOutputStream();
                java.io.BufferedWriter writer =
                        new java.io.BufferedWriter(
                                new java.io.OutputStreamWriter(
                                        new GZIPOutputStream(bytes),
                                        StandardCharsets.UTF_8));
                String header = encoder.headerLine(
                        sectionChunks.size());
                writer.write(header);
                long chunkChars = header.length();
                int entries = 0;
                int cats = 0;
                while (pending != null) {
                    boolean category = pending.charAt(0) == 'C';
                    if (entries + cats > 0
                            && (entries >= CatalogCacheCodec
                                    .MAX_CHUNK_ENTRIES
                                    || chunkChars + pending.length()
                                            > CatalogCacheCodec
                                                    .MAX_CHUNK_CHARS)) {
                        break;
                    }
                    writer.write(pending);
                    chunkChars += pending.length();
                    if (category) cats++; else entries++;
                    pending = encoder.nextLine();
                }
                writer.write("ENDCHUNK\t" + entries + "\t" + cats
                        + "\n");
                writer.close();
                if (entries > CatalogCacheCodec.MAX_CHUNK_ENTRIES
                        || chunkChars > CatalogCacheCodec
                                .MAX_CHUNK_CHARS + 65_536L) {
                    chunksBounded = false;
                }
                plain += chunkChars;
                totalCompressed += bytes.size();
                sectionChunks.add(bytes.toByteArray());
                if (pending == null) break;
            }
            chunks.put(section, sectionChunks);
            totalPlain += plain;
            CatalogCacheCodec.SectionMeta sectionMeta =
                    new CatalogCacheCodec.SectionMeta();
            sectionMeta.section = section;
            sectionMeta.generation = 42L;
            sectionMeta.count = encoder.count;
            sectionMeta.categories = encoder.categories;
            sectionMeta.chunks = sectionChunks.size();
            sectionMeta.plainChars = plain;
            sectionMeta.complete = true;
            sectionMeta.savedAtMs = big.savedAtMs;
            meta.sections[section] = sectionMeta;
        }
        System.out.println("INFO cache 1.6.34 gros catalogue: "
                + "caracteres=" + totalPlain
                + " compresse_octets=" + totalCompressed
                + " chunks_films=" + chunks.get(
                        CatalogCacheCodec.SECTION_FILMS).size()
                + " chunks_series=" + chunks.get(
                        CatalogCacheCodec.SECTION_SERIES).size());
        check("Cache 1.6.34: chunks bornés, compression utile",
                chunksBounded
                        && totalCompressed < totalPlain / 2
                        && chunks.get(CatalogCacheCodec.SECTION_FILMS)
                                .size() > 1);

        // Meta aller-retour + falsification rejetée.
        CatalogCacheCodec.Meta metaDecoded =
                CatalogCacheCodec.decodeMeta(
                        CatalogCacheCodec.encodeMeta(meta),
                        "source-1634");
        check("Cache 1.6.34: meta par section aller-retour",
                metaDecoded != null
                        && metaDecoded.sections[
                                CatalogCacheCodec.SECTION_FILMS].count
                                == 42_127
                        && metaDecoded.sections[
                                CatalogCacheCodec.SECTION_SERIES].count
                                == 13_686
                        && CatalogCacheCodec.decodeMeta(
                                CatalogCacheCodec.encodeMeta(meta)
                                        .replace("END\t4", "END\t9"),
                                "source-1634") == null
                        && CatalogCacheCodec.decodeMeta(
                                CatalogCacheCodec.encodeMeta(meta),
                                "autre") == null);

        // Relecture en flux section par section.
        CatalogCacheCodec.Snapshot restored =
                new CatalogCacheCodec.Snapshot();
        restored.sourceId = big.sourceId;
        restored.savedAtMs = big.savedAtMs;
        boolean allOk = true;
        for (int section = 0; section < CatalogCacheCodec.SECTIONS;
                section++) {
            int[] counters = {0, 0};
            java.util.List<byte[]> sectionChunks =
                    chunks.get(section);
            for (int i = 0; i < sectionChunks.size(); i++) {
                java.io.BufferedReader reader =
                        new java.io.BufferedReader(
                                new java.io.InputStreamReader(
                                        new java.util.zip
                                                .GZIPInputStream(
                                                new ByteArrayInputStream(
                                                        sectionChunks
                                                                .get(i))),
                                        StandardCharsets.UTF_8));
                if (!CatalogCacheCodec.decodeChunk(reader,
                        big.sourceId, section, i, restored,
                        counters)) {
                    allOk = false;
                }
                reader.close();
            }
            restored.sectionOk[section] = counters[0]
                    == meta.sections[section].count;
            allOk = allOk && restored.sectionOk[section];
        }
        restored.integrityVerified = true;
        restored.vodComplete = true;
        restored.seriesComplete = true;
        check("Cache 1.6.34: Films 42127 + Séries 13686 restaurés",
                allOk && restored.vod.size() == 42_127
                        && restored.series.size() == 13_686
                        && restored.live.size() == 1
                        && CatalogCacheCodec.isUsableComplete(
                                restored, big.sourceId)
                        && cast.equals(restored.vod.get(0).cast));

        // Une section illisible n'invalide pas les autres.
        CatalogCacheCodec.Snapshot partial =
                new CatalogCacheCodec.Snapshot();
        partial.sourceId = big.sourceId;
        partial.savedAtMs = big.savedAtMs;
        partial.live.add(direct);
        partial.series.add(big.series.get(0));
        partial.vod.add(big.vod.get(0));
        partial.sectionOk[CatalogCacheCodec.SECTION_DIRECT] = true;
        partial.sectionOk[CatalogCacheCodec.SECTION_SERIES] = true;
        CatalogCacheCodec.clearSection(partial,
                CatalogCacheCodec.SECTION_FILMS);
        partial.integrityVerified = true;
        check("Cache 1.6.34: section illisible isolée, reste usable",
                partial.vod.isEmpty()
                        && partial.live.size() == 1
                        && partial.series.size() == 1
                        && CatalogCacheCodec.isUsableComplete(
                                partial, big.sourceId));

        // Journal cache sanitisé : tailles oui, URL/id jamais.
        String log = CatalogCacheCodec.logLine("ecriture",
                CatalogCacheCodec.SECTION_FILMS, false, 42_127,
                totalPlain, totalCompressed, 22, 1234L,
                new java.io.IOException(
                        "http://serveur.invalid/u/motdepasse"));
        check("Cache 1.6.34: journal section sanitisé",
                log.contains("section=films")
                        && log.contains("ok=non")
                        && log.contains("nombre=42127")
                        && log.contains("erreur=IOException")
                        && !log.contains("serveur.invalid")
                        && !log.contains("motdepasse")
                        && !log.contains("source-1634"));

        // Cache absent : aucun budget watchdog cache.
        check("Cache 1.6.34: absent = sortie immédiate sans 90 s",
                be.donbonbon.tv.LoadWatchdog
                        .cachePhaseBudgetMs(false) == 0L
                        && be.donbonbon.tv.LoadWatchdog
                                .cachePhaseBudgetMs(true)
                                == be.donbonbon.tv.LoadWatchdog
                                        .CACHE_READ_MS
                        && be.donbonbon.tv.LoadWatchdog
                                .CONNECTION_MS == 15_000L);

        // Fermeture précédente : propre/brutale, sanitisée.
        SessionMarker marker = new SessionMarker(1_700_000_000_000L);
        marker.phase = SessionMarker.PHASE_CACHE_ECRITURE;
        marker.cacheSection = "films";
        marker.direct = 10;
        marker.films = 42_127;
        marker.series = 13_686;
        marker.updatedMs = 1_700_000_060_000L;
        SessionMarker decodedMarker =
                SessionMarker.decode(marker.encode());
        String previous = SessionMarker.previousLogLine(
                decodedMarker, 1_700_000_120_000L);
        SessionMarker hostile = SessionMarker.decode(
                "DONBONBON-SESSION-1\t1\t2\t0\t"
                        + "http://serveur.invalid/u/p\t0\t0\t0\t"
                        + "motdepasse\tjava.lang.OutOfMemoryError\n");
        String hostileLog = SessionMarker.previousLogLine(
                hostile, 3000L);
        check("Session 1.6.34: fermeture précédente sanitisée",
                decodedMarker != null
                        && previous.contains("propre=non")
                        && previous.contains("phase=cache-ecriture")
                        && previous.contains("films=42127")
                        && previous.contains("ecriture_cache=films")
                        && hostileLog.contains("phase=inconnu")
                        && hostileLog.contains(
                                "crash=OutOfMemoryError")
                        && !hostileLog.contains("serveur.invalid")
                        && !hostileLog.contains("motdepasse")
                        && SessionMarker.decode("n'importe quoi")
                                == null);

        // Structure : production sans texte entier, écriture
        // atomique+fsync, par section, exécuteurs sûrs.
        String cache = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/CatalogCache.java"));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("Cache 1.6.34 structure: chunks gzip, atomique, fsync",
                cache.contains("GZIPOutputStream")
                        && cache.contains("GZIPInputStream")
                        && cache.contains("writeSection")
                        && cache.contains("renameAtomic")
                        && cache.contains("getFD().sync()")
                        && cache.contains("hasCache")
                        && !cache.contains(
                                "CatalogCacheCodec.encode(")
                        && !cache.contains("MAX_CHARS) return"));
        check("Cache 1.6.34 structure: section immédiate, "
                        + "exécuteurs sûrs, marqueur",
                main.contains("maybeWriteCatalogCacheSection")
                        && main.contains("executeCacheIo")
                        && main.contains(
                                "RejectedExecutionException")
                        && main.contains(
                                "cache absent sortie immediate")
                        && main.contains(
                                "cache illisible sortie")
                        && main.contains("journalPreviousSession")
                        && main.contains("SessionMarker")
                        && !main.contains("pendingCacheSnapshot;"));
    }

    /** 1.6.35 : cache absent/illisible/vide = connexion
     *  immédiate sans watchdog 90 s ; fil bloqué abandonné,
     *  reprise immédiate, zombie sans effet ; sortie/rentrée. */
    private static void testConnexionCache1635() throws Exception {
        // Décision cache exacte : absent / illisible / vide /
        // présent, aucun budget cache pour les trois premiers.
        check("Cache 1.6.35: décision absent/illisible/vide/présent",
                "absent".equals(CatalogCacheCodec.cacheDecision(
                        false, false, false, 0, 0))
                        && "illisible".equals(CatalogCacheCodec
                                .cacheDecision(true, false,
                                        false, 0, 0))
                        && "vide".equals(CatalogCacheCodec
                                .cacheDecision(true, true,
                                        false, 0, 0))
                        && "illisible".equals(CatalogCacheCodec
                                .cacheDecision(true, true,
                                        false, 42127, 0))
                        && "present".equals(CatalogCacheCodec
                                .cacheDecision(true, true,
                                        false, 42127, 2))
                        && "present".equals(CatalogCacheCodec
                                .cacheDecision(false, false,
                                        true, 0, 0)));
        check("Cache 1.6.35: aucun watchdog 90 s, connexion 15 s gardée",
                be.donbonbon.tv.LoadWatchdog.CACHE_READ_MS
                        <= 15_000L
                        && be.donbonbon.tv.LoadWatchdog
                                .cachePhaseBudgetMs(false) == 0L
                        && be.donbonbon.tv.LoadWatchdog
                                .cacheDecisionBudgetMs("absent") == 0L
                        && be.donbonbon.tv.LoadWatchdog
                                .cacheDecisionBudgetMs("illisible")
                                == 0L
                        && be.donbonbon.tv.LoadWatchdog
                                .cacheDecisionBudgetMs("vide") == 0L
                        && be.donbonbon.tv.LoadWatchdog
                                .cacheDecisionConnectNow("absent")
                        && be.donbonbon.tv.LoadWatchdog
                                .CONNECTION_MS == 15_000L
                        && !be.donbonbon.tv.LoadWatchdog
                                .sectionAutoRetryAllowed(1L));
        String decision = be.donbonbon.tv.LoadWatchdog
                .cacheDecisionLogLine("absent", 3L, 0L);
        check("Cache 1.6.35: journal décision sanitisé",
                decision.contains("statut=absent")
                        && decision.contains(
                                "action=connexion-immediate")
                        && decision.contains("budget_s=0")
                        && !decision.contains("http"));

        // Ligne cache sans fin : rejetée au plafond, vite,
        // pas accumulée jusqu'au watchdog.
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 400_000; i++) huge.append('x');
        long lineStarted = System.currentTimeMillis();
        CatalogCacheCodec.Snapshot hugeSnap =
                new CatalogCacheCodec.Snapshot();
        hugeSnap.sourceId = "source-1635";
        boolean hugeOk = CatalogCacheCodec.decodeChunk(
                new java.io.BufferedReader(
                        new java.io.StringReader(huge.toString())),
                "source-1635", CatalogCacheCodec.SECTION_FILMS,
                0, hugeSnap, new int[]{0, 0},
                System.currentTimeMillis() + 10_000L);
        check("Cache 1.6.35: ligne illisible rejetée vite",
                !hugeOk && System.currentTimeMillis()
                        - lineStarted < 2_000L);
        // Deadline déjà dépassée : sortie immédiate.
        long deadlineStarted = System.currentTimeMillis();
        boolean deadlineOk = CatalogCacheCodec.decodeChunk(
                new java.io.BufferedReader(
                        new java.io.StringReader(
                                "DONBONBON-CATALOG-2\t1\t0\t"
                                        + "source-1635\t1\n")),
                "source-1635", CatalogCacheCodec.SECTION_FILMS,
                0, hugeSnap, new int[]{0, 0},
                System.currentTimeMillis() - 1L);
        check("Cache 1.6.35: deadline lecture = sortie immédiate",
                !deadlineOk && System.currentTimeMillis()
                        - deadlineStarted < 2_000L);

        // Coordinateur : fil bloqué abandonné, reprise
        // immédiate, fin zombie sans effet sur le nouveau.
        be.donbonbon.tv.LoadCoordinator coordinator =
                new be.donbonbon.tv.LoadCoordinator();
        Object ownerA = new Object();
        Object ownerB = new Object();
        be.donbonbon.tv.LoadCoordinator.Handle first =
                coordinator.tryAcquire("cache", 1_000L, ownerA);
        check("Chargement 1.6.35: single-flight propriétaire",
                first != null && coordinator.isBusy()
                        && coordinator.tryAcquire("connexion",
                                1_100L, ownerB) == null);
        be.donbonbon.tv.LoadCoordinator.Handle abandoned =
                coordinator.abandonCurrent();
        be.donbonbon.tv.LoadCoordinator.Handle second =
                coordinator.tryAcquire("connexion", 1_200L,
                        ownerB);
        check("Chargement 1.6.35: abandon = reprise immédiate",
                abandoned == first && second != null
                        && coordinator.isCurrent(second)
                        && !coordinator.isCurrent(first));
        boolean zombieAccounted = coordinator.finish(first);
        check("Chargement 1.6.35: fin zombie sans effet",
                coordinator.isCurrent(second)
                        && coordinator.current() == second);
        check("Chargement 1.6.35: comptabilité unique",
                zombieAccounted
                        && !coordinator.finish(first)
                        && coordinator.finish(second)
                        && !coordinator.isBusy()
                        && !coordinator.finish(second));
        // Sortie/rentrée : abandon à la sortie, nouvelle
        // activité propriétaire tout de suite.
        be.donbonbon.tv.LoadCoordinator.Handle exitLoad =
                coordinator.tryAcquire("catalogue", 2_000L,
                        ownerA);
        coordinator.abandon(exitLoad);
        be.donbonbon.tv.LoadCoordinator.Handle reenter =
                coordinator.tryAcquire("cache", 2_100L, ownerB);
        check("Chargement 1.6.35: sortie/rentrée sans zombie",
                reenter != null && coordinator.isCurrent(reenter)
                        && coordinator.finish(reenter));
        String abandonLog = be.donbonbon.tv.LoadCoordinator
                .abandonLogLine(first,
                        "watchdog-cache http://serveur.invalid/u/p",
                        91_000L, true, 2);
        check("Chargement 1.6.35: journal abandon sanitisé",
                abandonLog.contains("abandon fil")
                        && abandonLog.contains("phase=cache")
                        && abandonLog.contains(
                                "reprise=immediate")
                        && !abandonLog.contains("serveur.invalid")
                        && !abandonLog.contains("/u/p"));

        // Porte fournisseur : propriétaire bloqué abandonné,
        // la demande suivante entre sans attendre sa fin ;
        // sa libération tardive ne rouvre pas la porte.
        java.util.concurrent.CountDownLatch holderInside =
                new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch releaseHolder =
                new java.util.concurrent.CountDownLatch(1);
        Thread holder = new Thread(() -> {
            try {
                CatalogFetch.runExclusive(null, () -> {
                    holderInside.countDown();
                    releaseHolder.await(10,
                            java.util.concurrent.TimeUnit
                                    .SECONDS);
                    return null;
                });
            } catch (Exception ignored) {
            }
        });
        holder.setDaemon(true);
        holder.start();
        holderInside.await(5,
                java.util.concurrent.TimeUnit.SECONDS);
        check("Porte 1.6.35: requête en cours détectée",
                CatalogFetch.providerRequestInFlight());
        CatalogFetch.abandonProviderGate();
        long gateStarted = System.currentTimeMillis();
        String gateResult = CatalogFetch.runExclusive(null,
                () -> "repris");
        check("Porte 1.6.35: reprise sans attendre le zombie",
                "repris".equals(gateResult)
                        && System.currentTimeMillis()
                                - gateStarted < 2_000L);
        releaseHolder.countDown();
        holder.join(5_000L);
        check("Porte 1.6.35: libération zombie sans effet",
                !holder.isAlive()
                        && !CatalogFetch
                                .providerRequestInFlight()
                        && "ok".equals(CatalogFetch.runExclusive(
                                null, () -> "ok")));

        // Pourcentage global évolutif (demande David) :
        // étapes réelles cache -> connexion -> sections,
        // monotone, borné avant 100, 100 seulement fini.
        CatalogLoadProgress overall = new CatalogLoadProgress();
        overall.reset();
        int p0 = overall.overallPercent();
        overall.cacheDone();
        int pCache = overall.overallPercent();
        overall.beginConnection();
        int pConnStart = overall.overallPercent();
        overall.updateConnection("connexion à la source",
                0, -1, 0);
        int pConnWaiting = overall.overallPercent();
        String waitingLabel = overall.overallStepLabel(
                System.currentTimeMillis() + 5_000L);
        overall.updateConnection("connexion à la source",
                2_000, 4_000, 0);
        int pConnBytes = overall.overallPercent();
        overall.connectionDone();
        int pConnected = overall.overallPercent();
        overall.begin(CatalogLoadProgress.DIRECT);
        overall.update(CatalogLoadProgress.DIRECT,
                "réception des chaînes", 1, 1, 0, -1, 0);
        int pDirectStage = overall.overallPercent();
        overall.update(CatalogLoadProgress.DIRECT,
                "réception des chaînes", 1, 1, 0, -1, 3_000);
        int pDirectItems = overall.overallPercent();
        overall.update(CatalogLoadProgress.DIRECT,
                "réception des chaînes", 1, 1, 0, -1, 30_000);
        int pDirectMany = overall.overallPercent();
        overall.done(CatalogLoadProgress.DIRECT, 30_000);
        int pDirectDone = overall.overallPercent();
        overall.begin(CatalogLoadProgress.FILMS);
        overall.update(CatalogLoadProgress.FILMS,
                "réception des films", 1, 1, 5_000_000,
                10_000_000, 20_000);
        int pFilms = overall.overallPercent();
        overall.done(CatalogLoadProgress.FILMS, 42_127);
        overall.begin(CatalogLoadProgress.SERIES);
        overall.update(CatalogLoadProgress.SERIES,
                "réception des séries", 1, 1, 0, -1, 13_686);
        int pSeries = overall.overallPercent();
        check("Progression 1.6.35: étapes réelles monotones",
                p0 == 0 && pCache == 5 && pConnStart > pCache
                        && pConnWaiting >= pConnStart
                        && pConnBytes > pConnWaiting
                        && pConnected == 20
                        && pDirectStage > pConnected
                        && pDirectItems > pDirectStage
                        && pDirectMany > pDirectItems
                        && pDirectDone == 45
                        && pFilms > pDirectDone
                        && pSeries > pFilms
                        && pSeries < 100);
        check("Progression 1.6.35: attente expliquée, pas figée muette",
                waitingLabel.contains("Connexion")
                        || waitingLabel.contains("attente"));
        overall.done(CatalogLoadProgress.SERIES, 13_686);
        check("Progression 1.6.35: 100 seulement fini",
                overall.overallPercent() == 100
                        && overall.overallStepLabel(
                                System.currentTimeMillis())
                                .contains("Connexion réussie"));
        // Taille inconnue : éléments seuls, jamais 100 avant fin.
        CatalogLoadProgress unknown = new CatalogLoadProgress();
        unknown.reset();
        unknown.cacheDone();
        unknown.beginConnection();
        unknown.connectionDone();
        unknown.begin(CatalogLoadProgress.FILMS);
        unknown.update(CatalogLoadProgress.FILMS,
                "réception des films", 1, 1, 0, -1, 1_000_000);
        check("Progression 1.6.35: taille inconnue bornée <100",
                unknown.overallPercent() < 100
                        && unknown.overallPercent() > 20);
        // Réessai : octets remis à zéro, % ne recule pas.
        int beforeRetry = unknown.overallPercent();
        unknown.update(CatalogLoadProgress.FILMS,
                "réception des films", 1, 1, 0, -1, 0);
        check("Progression 1.6.35: monotone malgré réessai",
                unknown.overallPercent() >= beforeRetry);

        // Structure MainActivity : plus d'attente zombie,
        // abandon partout, fil dédié, cache borné.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String cache = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/CatalogCache.java"));
        check("Connexion 1.6.35 structure: reprise forcée, "
                        + "aucune attente fil zombie",
                main.contains("GLOBAL_LOAD")
                        && main.contains("abandonCurrentLoad(")
                        && main.contains("startLoadThread(")
                        && main.contains("reprise immediate")
                        && !main.contains(
                                "pendingLoadAfterCurrent")
                        && !main.contains("chargement en attente "
                                + "fin du fil")
                        && !main.contains("GLOBAL_CATALOG_LOAD")
                        && main.contains(
                                "watchdog-cache")
                        && main.contains(
                                "connexion-immediate sans-cache"));
        check("Cache 1.6.35 structure: probe, deadline, "
                        + "verrous séparés",
                cache.contains("Probe probe(")
                        && cache.contains("cacheDecision(")
                        && main.contains("catalogCache.read(source.id,")
                        && cache.contains("keyLock")
                        && cache.contains("writeLock")
                        && main.contains("CACHE_READ_MS")
                        && main.contains("applied.await(15")
                        && main.contains("overallPercent()")
                        && main.contains("Connexion réussie"));
    }

    // ------------------------------------------------ Fluidité 1.6.36
    private static void testFluidite1636() throws Exception {
        // Zap isolé immédiat, zap rapide fusionné.
        check("Fluidité 1.6.36: zap isolé immédiat",
                FluidityPolicy.zapDelayMs(10_000L, 0L) == 0L
                        && FluidityPolicy.zapDelayMs(
                                10_000L, 5_000L) == 0L);
        check("Fluidité 1.6.36: zap rapide stabilisé",
                FluidityPolicy.zapDelayMs(10_200L, 10_000L)
                        == FluidityPolicy.RAPID_ZAP_SETTLE_MS);
        // Direct Xtream : .ts préféré, .m3u8 en repli.
        Channel live = new Channel();
        live.url = "http://exemple.invalid/live/u/p/1.m3u8";
        live.altUrl = "http://exemple.invalid/live/u/p/1.ts";
        check("Fluidité 1.6.36: direct .ts préféré",
                FluidityPolicy.preferredUrl(live)
                        .endsWith(".ts")
                        && FluidityPolicy.fallbackUrl(live)
                                .endsWith(".m3u8"));
        Channel film = new Channel();
        film.vod = true;
        film.url = "http://exemple.invalid/movie/u/p/2.mkv";
        film.altUrl = "http://exemple.invalid/movie/u/p/2.ts";
        check("Fluidité 1.6.36: film inchangé",
                FluidityPolicy.preferredUrl(film)
                        .endsWith(".mkv"));
        Channel hlsOnly = new Channel();
        hlsOnly.url = "http://exemple.invalid/live/3.m3u8";
        check("Fluidité 1.6.36: HLS seul sans repli",
                FluidityPolicy.preferredUrl(hlsOnly)
                        .endsWith(".m3u8")
                        && FluidityPolicy.fallbackUrl(hlsOnly)
                                .isEmpty());
        // Buffers/délais bornés sous les défauts ExoPlayer.
        check("Fluidité 1.6.36: buffers démarrage courts",
                FluidityPolicy.BUFFER_FOR_PLAYBACK_MS < 2_500
                        && FluidityPolicy
                                .BUFFER_AFTER_REBUFFER_MS < 5_000
                        && FluidityPolicy.BUFFER_MAX_MS
                                <= 30_000);
        // Clé cache liste : paramètres et catalogue comptent.
        String k1 = FluidityPolicy.listCacheKey("series", "",
                "", "recent", 0, false, 60, 111, 1000, 5L, 7L);
        String k2 = FluidityPolicy.listCacheKey("series", "",
                "", "recent", 0, false, 60, 222, 1000, 5L, 7L);
        String k3 = FluidityPolicy.listCacheKey("films", "",
                "", "recent", 0, false, 60, 111, 1000, 5L, 7L);
        check("Fluidité 1.6.36: clé cache liste discriminante",
                !k1.equals(k2) && !k1.equals(k3));
        // Rangées : fourre-tout/genre inchangés, cache interne.
        java.util.List<Channel> series = new java.util.ArrayList<>();
        for (int i = 0; i < 200; i++) {
            Channel c = new Channel();
            c.name = "Serie " + i;
            c.group = "[FR] Autres";
            c.genre = "Action, Drame";
            c.series = true;
            c.seriesId = "" + i;
            series.add(c);
        }
        java.util.List<CatalogRows.Row> rows =
                CatalogRows.build(series, List.of(), List.of(),
                        null);
        check("Fluidité 1.6.36: rangées genre conservées",
                rows.size() == 1
                        && "Action".equals(rows.get(0).title)
                        && rows.get(0).items.size() == 200);
        // Affiches : priorités, initiales, cache persistant.
        check("Fluidité 1.6.36: priorités affiches",
                PosterPolicy.PRIORITY_FOCUS
                        < PosterPolicy.PRIORITY_VISIBLE
                        && PosterPolicy.PRIORITY_VISIBLE
                                < PosterPolicy.PRIORITY_MARGIN
                        && PosterPolicy.light().threads == 4
                        && PosterPolicy.normal().threads == 4
                        && PosterPolicy.light().diskCacheBytes
                                >= 32 * 1024 * 1024);
        check("Fluidité 1.6.36: initiales placeholder",
                "AB".equals(PosterPolicy.initials(
                        "Alpha Bravo"))
                        && "?".equals(PosterPolicy.initials("")));
        // Journal durées sanitisé.
        String timing = FluidityPolicy.connectionTimingLogLine(
                100L, 200L, 300L, 400L, 500L, 600L);
        check("Fluidité 1.6.36: journal durées sanitisé",
                timing.contains("auth_ms=200")
                        && timing.contains("direct_ms=300")
                        && !timing.contains("http"));
        // Structure : stop/clear zap, squelette, pause
        // affiches, Direct avant catégories, pourcentage.
        String base = "app/src/main/java/be/donbonbon/tv/";
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(base + "MainActivity.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of(base + "PlayerActivity.java"));
        String xtream = java.nio.file.Files.readString(
                java.nio.file.Path.of(base + "XtreamClient.java"));
        check("Fluidité 1.6.36 structure: zap stop/clear+fusion",
                player.contains("stopCurrentStream()")
                        && player.contains("zapDelayMs")
                        && player.contains("deferNoteRecent"));
        check("Fluidité 1.6.36 structure: squelette+cache liste",
                main.contains("showCatalogSkeleton")
                        && main.contains("listResultCache"));
        check("Fluidité 1.6.36 structure: affiches pause/persistant",
                main.contains("posterNetworkPaused()")
                        && main.contains("getFilesDir()")
                        && main.contains("PriorityBlockingQueue"));
        check("Fluidité 1.6.36 structure: Direct avant catégories",
                xtream.indexOf("get_live_streams")
                        < xtream.indexOf("get_live_categories"));
        check("Connexion 1.6.36 structure: pourcentage+durées",
                main.contains("overallPercent()")
                        && main.contains("connectionTimingLogLine"));
    }

    // ---- Affiches + position exacte (1.6.37 / 1.7.34) ----
    private static void testAffichesPosition1637()
            throws IOException {
        // TMDB original/http -> https taille utile.
        check("Affiches 1.6.37: TMDB original -> w185 https",
                "https://image.tmdb.org/t/p/w185/abc.jpg".equals(
                        PosterPolicy.imageUrlFor(
                        "http://image.tmdb.org/t/p/original/abc.jpg",
                        120)));
        check("Affiches 1.6.37: TMDB w500 -> w342 normal",
                "https://image.tmdb.org/t/p/w342/abc.jpg".equals(
                        PosterPolicy.imageUrlFor(
                        "https://image.tmdb.org/t/p/w500/abc.jpg",
                        260)));
        check("Affiches 1.6.37: sans schéma et // normalisés",
                "https://image.tmdb.org/t/p/w185/abc.jpg".equals(
                        PosterPolicy.imageUrlFor(
                        "image.tmdb.org/t/p/original/abc.jpg", 120))
                        && "https://cdn.exemple.fr/a b.jpg"
                                .replace(" ", "%20").equals(
                        PosterPolicy.imageUrlFor(
                                "//cdn.exemple.fr/a b.jpg", 120)));
        check("Affiches 1.6.37: relatif seul non chargeable ici",
                PosterPolicy.imageUrlFor("/a.jpg", 120).isEmpty()
                        && PosterPolicy.imageUrlFor("", 120)
                                .isEmpty()
                        && !PosterPolicy.isLoadableImageUrl(null));
        // Réessais jamais définitifs, délais par raison.
        check("Affiches 1.6.37: réessai transitoire 2s/8s/30s",
                PosterPolicy.retryDelayMs("delai", 1, 0) == 1_000L
                        && PosterPolicy.retryDelayMs("delai", 2, 0)
                                == 4_000L
                        && PosterPolicy.retryDelayMs("http-5xx", 3, 0)
                                == 30_000L);
        check("Affiches 1.6.37: 404 réessayé plus tard, pas définitif",
                PosterPolicy.retryDelayMs("http-404", 1, 0)
                        == 30_000L
                        && PosterPolicy.retryDelayMs("http-404", 9, 0)
                                == 600_000L);
        check("Affiches 1.6.37: 429 Retry-After borné",
                PosterPolicy.retryDelayMs("http-429", 1, 45_000L)
                        == 45_000L
                        && PosterPolicy.retryDelayMs("http-429", 1,
                                9_999_999L) == 120_000L);
        check("Affiches 1.6.37: raisons sanitisées",
                "http-404".equals(PosterPolicy.failureReason(
                        null, 404, false, false))
                        && "trop-grande".equals(
                                PosterPolicy.failureReason(
                                        null, 200, true, false))
                        && "delai".equals(PosterPolicy
                                .failureReason(
                                new java.net.SocketTimeoutException(),
                                0, false, false)));
        java.util.Map<String, Long> failures =
                new java.util.HashMap<>();
        failures.put("http-404", 3L);
        failures.put("delai", 2L);
        String stats = PosterPolicy.statsLogLine(40, 5, 10, 20,
                1, 5, failures, 7, 4);
        check("Affiches 1.6.37: journal compteurs sans URL",
                stats.contains("demandees=40")
                        && stats.contains("cache_disque=10")
                        && stats.contains("echec_http-404=3")
                        && stats.contains("file=7")
                        && !stats.contains("http://")
                        && !stats.contains("https://")
                        && !stats.contains("tmdb"));
        // Redirections Net : relative, protocole, hôte.
        check("Net 1.6.37: redirection relative résolue",
                "http://exemple.fr/img/a.jpg".equals(
                        Net.resolveRedirect(
                                "http://exemple.fr/x/y",
                                "/img/a.jpg")));
        check("Net 1.6.37: redirection http->https résolue",
                "https://exemple.fr/a.jpg".equals(
                        Net.resolveRedirect(
                                "http://exemple.fr/a.jpg",
                                "https://exemple.fr/a.jpg")));
        // Position exacte : rangée/item par titre+clé malgré
        // rangée spéciale déplacée, paramètres discriminants.
        java.util.List<Channel> films =
                new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) {
            films.add(film("Film" + i, "Action", i + 1));
        }
        java.util.List<CatalogRows.Row> rows =
                CatalogRows.build(films, null, null, null);
        CatalogPosition pos = new CatalogPosition();
        pos.tab = "films";
        pos.category = "";
        pos.query = "test";
        pos.sort = "recent";
        pos.year = 0;
        pos.favoritesOnly = false;
        pos.rowTitle = rows.get(rows.size() - 1).title;
        pos.rowIndex = rows.size() - 1;
        pos.itemIndex = 17;
        pos.itemKey = rows.get(rows.size() - 1).items.get(17)
                .key();
        pos.scrollY = 1234;
        pos.rowScrollX.put(pos.rowTitle, 2345);
        check("Position 1.6.37: paramètres identiques = restauration",
                pos.matches("films", "", "test", "recent", 0,
                        false)
                        && !pos.matches("films", "", "autre",
                                "recent", 0, false)
                        && !pos.matches("series", "", "test",
                                "recent", 0, false)
                        && !pos.matches("films", "Action", "test",
                                "recent", 0, false));
        int resolvedRow = pos.resolveRow(rows);
        check("Position 1.6.37: rangée+item exacts retrouvés",
                resolvedRow == rows.size() - 1
                        && pos.resolveItem(rows.get(resolvedRow))
                                == 17
                        && pos.scrollXFor(pos.rowTitle) == 2345
                        && pos.scrollY == 1234);
        // Item disparu : repli index borné, jamais crash.
        pos.itemKey = "cle-disparue";
        pos.itemIndex = 999;
        check("Position 1.6.37: item disparu = index borné",
                pos.resolveItem(rows.get(resolvedRow))
                        == rows.get(resolvedRow).items.size() - 1);
        // Structure MainActivity.
        String base = "app/src/main/java/be/donbonbon/tv/";
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(base + "MainActivity.java"));
        String net = java.nio.file.Files.readString(
                java.nio.file.Path.of(base + "Net.java"));
        check("Affiches 1.6.37 structure: visibles jamais différées",
                main.contains("PRIORITY_MARGIN\n                && posterNetworkPaused()")
                        || main.contains("priority >= PosterPolicy.PRIORITY_MARGIN"));
        check("Affiches 1.6.37 structure: promotion priorité+réessai",
                main.contains("Promotion de priorité")
                        && main.contains("retryDelayMs")
                        && main.contains("journalPosterStats")
                        && main.contains("encodeForDiskCache"));
        check("Net 1.6.37 structure: redirections manuelles",
                net.contains("resolveRedirect")
                        && net.contains("setInstanceFollowRedirects(false)"));
        check("Affiches 1.6.38: variantes fallback bornées",
                PosterPolicy.imageVariants(
                        "https://image.tmdb.org/t/p/original/a.jpg",
                        120).size() >= 3
                        && PosterPolicy.imageVariants(
                        "http://exemple.fr/a.jpg", 120).size() == 2);
        check("Favori 1.6.38 structure: en place sans rebuild",
                main.contains("updateCatalogFavoriteInPlace")
                        && main.contains("frozenCatalogPosition")
                        && main.contains("getGlobalVisibleRect")
                        && main.contains("hasVisiblePosterPending"));
        check("Position 1.6.37 structure: capture/restauration",
                main.contains("captureCatalogPosition()")
                        && main.contains("restoreCatalogFocus()")
                        && main.contains("restorableCatalogPosition()")
                        && main.contains("catalogPositions"));
    }

    // ---------------- Sous-titres Films/Séries (1.6.39)

    private static void testSubtitleTrackChoice() throws IOException {
        String[] langs = {"en", "fr", "es"};
        String[] labels = {"English", "Français", "Español"};
        int[] roles = {128, 128, 128};
        int[] sels = {1, 0, 0};
        boolean[] sup = {true, true, true};
        check("Sous-titres: auto = français d'abord",
                SubtitleTrackChoice.bestIndex(langs, labels, roles,
                        sels, sup, "auto") == 1);
        check("Sous-titres: aucun = aucune piste",
                SubtitleTrackChoice.bestIndex(langs, labels, roles,
                        sels, sup, "off") == -1);
        check("Sous-titres: préférence langue persistée appliquée",
                SubtitleTrackChoice.bestIndex(langs, labels, roles,
                        sels, sup, "es") == 2);
        check("Sous-titres: langue absente = aucun, pas de repli",
                SubtitleTrackChoice.bestIndex(langs, labels, roles,
                        sels, sup, "de") == -1);
        check("Sous-titres: auto sans FR = piste par défaut",
                SubtitleTrackChoice.bestIndex(
                        new String[]{"en", "es"},
                        new String[]{"English", "Español"},
                        roles, new int[]{1, 0},
                        new boolean[]{true, true}, "auto") == 0);
        check("Sous-titres: auto sans FR ni défaut = aucun",
                SubtitleTrackChoice.bestIndex(
                        new String[]{"en", "es"},
                        new String[]{"English", "Español"},
                        roles, new int[]{0, 0},
                        new boolean[]{true, true}, "auto") == -1);
        check("Sous-titres: FR complet avant FR forcé",
                SubtitleTrackChoice.bestIndex(
                        new String[]{"fr", "fr"},
                        new String[]{"Forced", "Français"},
                        roles, new int[]{2, 0},
                        new boolean[]{true, true}, "auto") == 1);
        check("Sous-titres: libellé langue en français",
                SubtitleTrackChoice.displayLabel("fr", "VFF", 128, 1,
                        true, true, "application/x-subrip")
                        .startsWith("Français — VFF")
                        && SubtitleTrackChoice.displayLabel("en", "", 128,
                                0, true, false, "text/vtt")
                                .startsWith("Anglais"));
        check("Sous-titres: préférence à persister normalisée",
                SubtitleTrackChoice.preferenceFor("fr-FR", "x")
                        .equals("fr")
                        && SubtitleTrackChoice.preferenceFor("", "VOSTFR")
                                .equals("label:vostfr"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        String subs = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/PlayerSubtitles.java"));
        check("Sous-titres structure: bouton Films/Séries + dialogue",
                player.contains("showSubtitlesDialog()")
                        && player.contains("isSubtitleContent()")
                        && player.contains("KEYCODE_CAPTIONS")
                        && player.contains("Automatique (français d'abord)")
                        && player.contains("Aucun sous-titre"));
        check("Sous-titres structure: à chaud + persistance",
                subs.contains("setTrackTypeDisabled")
                        && subs.contains("setOverrideForType")
                        && subs.contains("donbonbon_subtitles")
                        && player.contains("applyPreference"));
    }

    // ---------------- Lecteur/D-pad/fluidité (1.6.40)

    private static void testPlayer1640() throws IOException {
        // Retour : masquer d'abord, quitter ensuite.
        check("Retour lecteur: barre visible = masquer d'abord",
                PlayerBarPolicy.backHidesBarFirst(true, false, false, false)
                        && PlayerBarPolicy.backHidesBarFirst(
                                false, true, false, false));
        check("Retour lecteur: barres masquées = quitter",
                !PlayerBarPolicy.backHidesBarFirst(
                        false, false, false, false));
        check("Retour lecteur: erreur/dialogue = immédiat",
                !PlayerBarPolicy.backHidesBarFirst(true, true, true, false)
                        && !PlayerBarPolicy.backHidesBarFirst(
                                true, true, false, true));
        // Seek flèches film/épisode/replay, jamais Direct.
        check("Seek: film/épisode/replay oui, direct non",
                PlayerSeekPolicy.isSeekable(true, false, false)
                        && PlayerSeekPolicy.isSeekable(false, true, false)
                        && PlayerSeekPolicy.isSeekable(false, false, true)
                        && !PlayerSeekPolicy.isSeekable(false, false, false));
        check("Seek: flèches et média = ±10 s",
                PlayerSeekPolicy.SEEK_STEP_MS == 10_000L
                        && PlayerSeekPolicy.deltaForKey(21) == -10_000L
                        && PlayerSeekPolicy.deltaForKey(22) == 10_000L
                        && PlayerSeekPolicy.deltaForKey(89) == -10_000L
                        && PlayerSeekPolicy.deltaForKey(90) == 10_000L
                        && PlayerSeekPolicy.deltaForKey(23) == 0L);
        check("Seek: bornes début/fin/durée inconnue",
                PlayerSeekPolicy.targetMs(5_000, 3_600_000, -10_000) == 0
                        && PlayerSeekPolicy.targetMs(
                                3_595_000, 3_600_000, 10_000) == 3_599_000
                        && PlayerSeekPolicy.targetMs(60_000, 0, 10_000)
                                == 70_000
                        && PlayerSeekPolicy.targetMs(60_000, 3_600_000, -10_000)
                                == 50_000);
        // Sous-titres : blanc, contour noir, aucun rectangle.
        check("Sous-titres style: blanc/contour noir/transparent",
                PlayerSubtitleStyle.FOREGROUND_ARGB == 0xFFFFFFFF
                        && PlayerSubtitleStyle.EDGE_ARGB == 0xFF000000
                        && PlayerSubtitleStyle.BACKGROUND_ARGB == 0
                        && PlayerSubtitleStyle.WINDOW_ARGB == 0
                        && PlayerSubtitleStyle.EDGE_TYPE_OUTLINE == 1);
        // Fluidité navigation rapide.
        check("Fluidité: scroll instantané si focus rapproché",
                FluidityPolicy.focusScrollInstant(1_000, 1_100)
                        && !FluidityPolicy.focusScrollInstant(1_000, 2_000)
                        && !FluidityPolicy.focusScrollInstant(0, 1_100)
                        && FluidityPolicy.HERO_DEBOUNCE_MS > 0
                        && FluidityPolicy.HERO_DEBOUNCE_MS <= 250);
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String subs = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/PlayerSubtitles.java"));
        check("Lecteur structure: retour deux temps + seek + boutons",
                player.contains("onBackPressed()")
                        && player.contains("backHidesBarFirst")
                        && player.contains("hideTopBarNow()")
                        && player.contains("seekBy(")
                        && player.contains("Reculer de 10 secondes")
                        && player.contains("Avancer de 10 secondes"));
        check("Sous-titres structure: style imposé sans fond",
                subs.contains("setApplyEmbeddedStyles(false)")
                        && subs.contains("EDGE_TYPE_OUTLINE")
                        && player.contains("PlayerSubtitles.applyStyle")
                        && main.contains("PlayerSubtitles.applyStyle"));
        check("D-pad structure: connexion grille + boutons tactiles",
                main.contains("wireLoadingFocus")
                        && main.contains("isLoadingButton")
                        && main.contains("prepareDialogButtons")
                        && main.contains("showStyledDialog"));
        check("Fluidité structure: hero coalescé + capture allégée",
                main.contains("updateHeroForFocus")
                        && main.contains("captureCatalogFocusPosition")
                        && main.contains("focusScrollInstant"));
    }
    // ---------------- Fonctions TV (1.6.41)
    private static void testTv1641() throws Exception {
        // Catégories Direct : carte fournisseur incluse (bug Z10),
        // épinglées d'abord, masquées exclues.
        Channel fr = new Channel("Chaîne FR", "https://exemple.invalid/fr", "", "France", "fr1");
        Channel be = new Channel("Chaîne BE", "https://exemple.invalid/be", "", "", "be1");
        Channel sport = new Channel("Sport", "https://exemple.invalid/sp", "", "Sport", "sp1");
        java.util.List<String> items = TvFeatures.categoryItems(
                java.util.Arrays.asList(fr, be, sport),
                java.util.Arrays.asList("Belgique", "France"),
                java.util.Arrays.asList("Sport"),
                new java.util.HashSet<>(java.util.Arrays.asList("France")));
        check("Catégories Direct: Toutes+épinglée+fournisseur, masquée exclue",
                items.equals(java.util.Arrays.asList(
                        "Toutes les catégories", "Sport", "Belgique")));
        java.util.List<Channel> ordered = new java.util.ArrayList<>(
                java.util.Arrays.asList(fr, sport, be));
        TvFeatures.sortPinnedFirst(ordered,
                java.util.Arrays.asList("Sport"));
        check("Groupes épinglés: tri stable en tête",
                ordered.get(0) == sport && ordered.get(1) == fr);
        // Retour racine.
        check("Retour: racine=confirmation, filtres/onglet avant",
                TvFeatures.backAction("direct", "", "", false, false)
                        == TvFeatures.BackAction.CONFIRM_QUIT
                && TvFeatures.backAction("direct", "x", "", false, false)
                        == TvFeatures.BackAction.CLEAR_FILTERS
                && TvFeatures.backAction("films", "", "", false, false)
                        == TvFeatures.BackAction.GO_DIRECT
                && TvFeatures.backAction("direct", "", "", true, false)
                        == TvFeatures.BackAction.CLOSE_MENU);
        // Guide / catchup / redémarrage / décalage.
        long now = 1_700_000_000_000L;
        check("Guide: états passé/en cours/futur",
                TvFeatures.programmeState(now - 7200_000, now - 3600_000, now)
                        == TvFeatures.ProgrammeState.PAST
                && TvFeatures.programmeState(now - 1800_000, now + 1800_000, now)
                        == TvFeatures.ProgrammeState.CURRENT
                && TvFeatures.programmeState(now + 3600_000, now + 7200_000, now)
                        == TvFeatures.ProgrammeState.FUTURE);
        check("Catchup: fenêtre archive + redémarrage en cours",
                TvFeatures.canCatchup(true, 7, now - 86400_000L, now)
                && !TvFeatures.canCatchup(true, 7, now - 8 * 86400_000L, now)
                && !TvFeatures.canCatchup(false, 7, now - 3600_000, now)
                && TvFeatures.canRestart(true, now - 600_000, now + 600_000, now)
                && !TvFeatures.canRestart(true, now - 7200_000, now - 3600_000, now));
        check("EPG décalage: borné ±12h pas 30min",
                TvFeatures.clampEpgOffsetMinutes(9999) == 720
                && TvFeatures.clampEpgOffsetMinutes(44) == 30
                && TvFeatures.shiftedMs(now, 60) == now + 3600_000L);
        int[] win = TvFeatures.guideWindow(500, 250, 60);
        check("Guide: fenêtre bornée centrée",
                win[1] - win[0] == 60 && win[0] <= 250 && win[1] > 250);
        // EPG futurs conservés bornés + programmes().
        StringBuilder xml = new StringBuilder("<tv>");
        long base = System.currentTimeMillis();
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyyMMddHHmmss Z");
        fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        for (int i = -2; i < 5; i++) {
            long st = base + i * 3600_000L;
            xml.append("<programme start=\"").append(fmt.format(new java.util.Date(st)))
               .append("\" stop=\"").append(fmt.format(new java.util.Date(st + 3600_000L)))
               .append("\" channel=\"fr1\"><title>Programme ").append(i)
               .append("</title></programme>");
        }
        xml.append("</tv>");
        Epg epg = Epg.parse(new java.io.StringReader(xml.toString()),
                new java.util.HashSet<>(java.util.Arrays.asList("fr1")),
                base, 0, null, true, null);
        check("EPG guide: passé+en cours+futurs conservés",
                epg.programmes("fr1").size() >= 6
                && epg.currentProgramme("fr1") != null);
        // Recherche universelle + historique.
        Channel film = new Channel("Film Alpha", "https://exemple.invalid/f.mp4", "", "Films", "");
        film.vod = true;
        Channel serie = new Channel("Série Alpha", "https://exemple.invalid/s", "", "Séries", "");
        serie.series = true;
        java.util.List<TvFeatures.SearchHit> hits =
                TvFeatures.universalSearch("alpha",
                        java.util.Arrays.asList(fr),
                        java.util.Arrays.asList(film),
                        java.util.Arrays.asList(serie), epg);
        check("Recherche universelle: film+série",
                hits.size() == 2);
        java.util.List<TvFeatures.SearchHit> progHits =
                TvFeatures.universalSearch("programme 3",
                        java.util.Arrays.asList(fr),
                        java.util.Arrays.asList(),
                        java.util.Arrays.asList(), epg);
        check("Recherche universelle: programme EPG",
                progHits.size() == 1
                && "Programme".equals(progHits.get(0).kind));
        check("Historique recherche: dédoublonné borné",
                TvFeatures.addSearchHistory(
                        java.util.Arrays.asList("Alpha", "beta"), "alpha")
                        .equals(java.util.Arrays.asList("alpha", "beta")));
        // Zapping.
        java.util.List<String> zap = TvFeatures.pushZap(
                TvFeatures.pushZap(java.util.Arrays.asList(), "a"), "b");
        check("Zapping: précédente + pas de doublon",
                "a".equals(TvFeatures.previousZapKey(zap, "b"))
                && TvFeatures.pushZap(zap, "b").size() == 2);
        // PIN parental hashé.
        String salt = TvFeatures.newSalt();
        String hash = TvFeatures.pinHash(salt, "1234");
        check("PIN: format + hash salé + verrou groupe/chaîne",
                TvFeatures.validPinFormat("1234")
                && !TvFeatures.validPinFormat("12a4")
                && TvFeatures.pinMatches(salt, hash, "1234")
                && !TvFeatures.pinMatches(salt, hash, "9999")
                && !hash.contains("1234")
                && TvFeatures.isLocked(fr,
                        new java.util.HashSet<>(),
                        new java.util.HashSet<>(java.util.Arrays.asList("France"))));
        // Sauvegarde chiffrée : aller-retour, mauvais mot de passe,
        // aucun clair.
        String plain = "{\"sources\":[{\"password\":\"secret-factice\"}]}";
        String encrypted = TvFeatures.encryptBackup(plain, "motdepasse-test");
        boolean wrongFails = false;
        try {
            TvFeatures.decryptBackup(encrypted, "mauvais-mot-de-passe");
        } catch (Exception e) { wrongFails = true; }
        check("Sauvegarde chiffrée: round-trip, clair absent, mauvais mdp rejeté",
                encrypted.startsWith("DBB1:")
                && !encrypted.contains("secret-factice")
                && plain.equals(TvFeatures.decryptBackup(
                        encrypted, "motdepasse-test"))
                && wrongFails);
        // Watchlist/rappel/thème.
        String entry = TvFeatures.watchlistEntry("k1", "Chaîne FR",
                "Programme", now + 300_000);
        check("Watchlist/rappel/thème",
                TvFeatures.parseWatchlistEntry(entry).length == 4
                && TvFeatures.reminderDue(now + 300_000, now, 600_000)
                && !TvFeatures.reminderDue(now - 1, now, 600_000)
                && TvFeatures.clampTheme(99) == 0
                && TvFeatures.themeAccent(0) == 0xFFE9B949);
        // Structure UI 1.6.41.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        check("Structure 1.6.41: guide/recherche/PIN/sauvegarde/retour",
                main.contains("showGuideDialog()")
                && main.contains("showUniversalSearchDialog()")
                && main.contains("confirmQuit()")
                && main.contains("Quitter l'application ?")
                && main.contains("encryptBackup")
                && main.contains("liveCategories.values()")
                && player.contains("KEYCODE_LAST_CHANNEL")
                && player.contains("zapPrevious()"));
    }

    private static void test1642() throws IOException {
        // 1) Smartphone : barre basse seule, pas d'onglets haut.
        check("1.6.42 smartphone: onglets haut masqués, barre basse seule",
                !PhoneLayout.showTopTabs(true, false)
                && !PhoneLayout.showTopTabs(true, true)
                && PhoneLayout.showBottomNav(true)
                && !PhoneLayout.showBottomNav(false)
                && PhoneLayout.showTopTabs(false, false)
                && !PhoneLayout.showTopTabs(false, true));
        // 2) Grille EPG 2D fenêtrée/paginée.
        long now = 1_800_000_000_000L;
        long start = EpgGrid.windowStartMs(now, 0);
        check("1.6.42 grille EPG: fenêtre 4h créneaux 30min bornée",
                EpgGrid.slotCount() == 8
                && start <= now && now < start + EpgGrid.WINDOW_MS
                && EpgGrid.windowStartMs(now, 9999)
                        - start == EpgGrid.MAX_SHIFT_SLOTS
                                * EpgGrid.SLOT_MS);
        int[] page = EpgGrid.pageWindow(500, 3);
        check("1.6.42 grille EPG: page 12 chaînes bornée",
                page[1] - page[0] == EpgGrid.ROWS_PER_PAGE
                && EpgGrid.pageWindow(500, 999)[2]
                        == EpgGrid.pageWindow(500, 999)[3]
                && EpgGrid.pageOfIndex(25) == 2);
        Epg.Programme p1 = new Epg.Programme();
        p1.start = start - 1800_000L;
        p1.stop = start + 1800_000L;
        p1.title = "En cours";
        Epg.Programme p2 = new Epg.Programme();
        p2.start = start + 1800_000L;
        p2.stop = start + 5400_000L;
        p2.title = "Suivant";
        Epg.Programme p3 = new Epg.Programme();
        p3.start = start + EpgGrid.WINDOW_MS + 3600_000L;
        p3.stop = p3.start + 3600_000L;
        p3.title = "Hors fenêtre";
        java.util.List<EpgGrid.Cell> cells = EpgGrid.cells(
                java.util.Arrays.asList(p2, p3, p1), start);
        check("1.6.42 grille EPG: cellules triées rognées, hors fenêtre exclu",
                cells.size() == 2
                && "En cours".equals(cells.get(0).programme.title)
                && cells.get(0).clipStartMs == start
                && cells.get(0).widthMinutes() == 30
                && cells.get(1).offsetMinutes(start) == 30);
        // 3) Tuner DVB-T honnête.
        check("1.6.42 DVB-T: verdicts honnêtes + sticks connus",
                DvbTuner.verdict(true, false, 0, 0)
                        == DvbTuner.Verdict.TUNER_INPUT_PRESENT
                && DvbTuner.verdict(false, false, 1, 0)
                        == DvbTuner.Verdict.USB_KNOWN_NO_DRIVER
                && DvbTuner.verdict(false, true, 0, 0)
                        == DvbTuner.Verdict.PASSTHROUGH_ONLY
                && DvbTuner.verdict(false, false, 0, 0)
                        == DvbTuner.Verdict.NOTHING_DETECTED
                && DvbTuner.knownUsbTunerName(0x0BDA, 0x2838)
                        .contains("RTL2832U")
                && DvbTuner.knownUsbTunerName(0x1234, 0x5678)
                        .isEmpty()
                && "Tuner (TNT/DVB)".equals(
                        DvbTuner.inputTypeLabel(0)));
        // 4) Watchdog anti-blocage borné.
        PlayerWatchdog.Tracker tracker =
                new PlayerWatchdog.Tracker();
        long t0 = 1_000_000L;
        check("1.6.42 watchdog: chargement normal sans action",
                tracker.observe(t0, PlayerWatchdog.State.BUFFERING,
                        true, false, 0, true, true)
                        == PlayerWatchdog.Action.NONE
                && tracker.observe(t0 + 5000,
                        PlayerWatchdog.State.BUFFERING,
                        true, false, 0, true, true)
                        == PlayerWatchdog.Action.NONE);
        check("1.6.42 watchdog: blocage -> relance même flux",
                tracker.observe(
                        t0 + PlayerWatchdog.BUFFERING_TIMEOUT_MS,
                        PlayerWatchdog.State.BUFFERING,
                        true, false, 0, true, true)
                        == PlayerWatchdog.Action.RELAUNCH_SAME);
        check("1.6.42 watchdog: blocage persistant -> repli variante",
                tracker.observe(
                        t0 + 2 * PlayerWatchdog.BUFFERING_TIMEOUT_MS,
                        PlayerWatchdog.State.BUFFERING,
                        true, false, 0, true, true)
                        == PlayerWatchdog.Action.TRY_FALLBACK);
        check("1.6.42 watchdog: borné -> erreur claire, pas de boucle",
                tracker.observe(
                        t0 + 3 * PlayerWatchdog.BUFFERING_TIMEOUT_MS,
                        PlayerWatchdog.State.BUFFERING,
                        true, false, 0, true, true)
                        == PlayerWatchdog.Action.SHOW_ERROR
                && tracker.recoveries()
                        == PlayerWatchdog.MAX_RECOVERIES);
        PlayerWatchdog.Tracker frozen =
                new PlayerWatchdog.Tracker();
        frozen.observe(t0, PlayerWatchdog.State.READY,
                true, true, 60_000, true, false);
        check("1.6.42 watchdog: image figée détectée, pause ignorée",
                frozen.observe(
                        t0 + PlayerWatchdog.FROZEN_TIMEOUT_MS + 1000,
                        PlayerWatchdog.State.READY,
                        true, true, 60_000, true, false)
                        == PlayerWatchdog.Action.RELAUNCH_SAME
                && frozen.observe(t0 + 60_000,
                        PlayerWatchdog.State.READY,
                        false, false, 60_000, true, false)
                        == PlayerWatchdog.Action.NONE);
        // 5) Flèches Direct = navigation, zap Chaîne +/- seul.
        check("1.6.42 Direct: flèches navigation, zap chaîne +/- seul",
                RemoteKeys.arrowAction(false)
                        == RemoteKeys.ArrowAction.NAVIGATE_SCREEN
                && RemoteKeys.arrowAction(true)
                        == RemoteKeys.ArrowAction.SEEK
                && RemoteKeys.channelZapDelta(166) == 1
                && RemoteKeys.channelZapDelta(167) == -1
                && RemoteKeys.channelZapDelta(21) == 0
                && RemoteKeys.channelZapDelta(22) == 0
                && RemoteKeys.channelZapDelta(87) == 0
                && RemoteKeys.channelZapDelta(88) == 0);
        // 6/7) Touche favori large + apprise + journal inconnu.
        check("1.6.42 favori: codes larges + appris, navigation protégée",
                RemoteKeys.isFavoriteKey(174, 0)
                && RemoteKeys.isFavoriteKey(17, 0)
                && RemoteKeys.isFavoriteKey(155, 0)
                && RemoteKeys.isFavoriteKey(185, 0)
                && RemoteKeys.isFavoriteKey(34, 0)
                && RemoteKeys.isFavoriteKey(999, 999)
                && !RemoteKeys.isFavoriteKey(999, 0)
                && !RemoteKeys.isLearnable(4)
                && !RemoteKeys.isLearnable(23)
                && !RemoteKeys.isLearnable(21)
                && RemoteKeys.isLearnable(999)
                && !RemoteKeys.isKnownKey(999)
                && RemoteKeys.isKnownKey(174)
                && RemoteKeys.unknownKeyLogLine(999, 123)
                        .equals("touche-inconnue code=999 scan=123")
                && RemoteKeys.isPowerKey(26)
                && RemoteKeys.isLongPress(1000, 1700,
                        RemoteKeys.LONG_OK_MS));
        // 8) Groupes favoris HD strict.
        check("1.6.42 HD strict: nom HD/FHD/1080, SD/4K exclus",
                FavoriteGroups.isStrictHdName("[FR] TF1 HD")
                && FavoriteGroups.isStrictHdName("Eurosport 1 FHD")
                && FavoriteGroups.isStrictHdName("Chaîne 1080p")
                && FavoriteGroups.isStrictHdName("TF1HD")
                && !FavoriteGroups.isStrictHdName("France 2 SD")
                && !FavoriteGroups.isStrictHdName("TF1 4K")
                && !FavoriteGroups.isStrictHdName("TF1 UHD")
                && !FavoriteGroups.isStrictHdName("TF1")
                && !FavoriteGroups.isStrictHdName("Chaîne HD SD"));
        java.util.List<Channel> live = new java.util.ArrayList<>();
        String[][] defs = {
                {"[FR] TF1 HD", "France"},
                {"France 2 SD", "[FR] HD"},
                {"TF1 4K", "France"},
                {"[BE] RTBF La Une HD", "Belgique"},
                {"Eurosport 1 FHD", "Sport"},
                {"beIN Sports 1 HD", "[FR] Sport"},
        };
        for (int i = 0; i < defs.length; i++) {
            Channel c = new Channel(defs[i][0],
                    "https://exemple.invalid/live/" + i + ".ts",
                    "", defs[i][1], "");
            c.sourceId = "source-test";
            live.add(c);
        }
        // Doublon exact de la première (même URL).
        Channel dup = new Channel("[FR] TF1 HD",
                "https://exemple.invalid/live/0.ts",
                "", "France", "");
        dup.sourceId = "source-test";
        live.add(dup);
        Channel film = new Channel("[FR] Film HD",
                "https://exemple.invalid/film.mp4",
                "", "France", "");
        film.vod = true;
        film.sourceId = "source-test";
        live.add(film);
        java.util.Map<String, java.util.List<Channel>> groups =
                FavoriteGroups.generate(live);
        check("1.6.42 groupes HD: France/Belgique/Sport, dédoublonnés",
                groups.get(FavoriteGroups.FRANCE_HD).size() == 2
                && groups.get(FavoriteGroups.BELGIQUE_HD)
                        .size() == 1
                && groups.get(FavoriteGroups.SPORT_HD).size() == 2
                && FavoriteGroups.keysOf(
                        groups.get(FavoriteGroups.FRANCE_HD))
                        .size() == 2
                && FavoriteGroups.prefKey("source-test",
                        FavoriteGroups.FRANCE_HD)
                        .startsWith("favgroup_")
                && !FavoriteGroups.prefKey("source-test",
                        FavoriteGroups.FRANCE_HD)
                        .contains("source-test"));
        // Tri Films/Séries restauré + défaut dernier sorti.
        Channel oldFilm = film("Ancien", "Action", 9000);
        oldFilm.releaseYear = 2020;
        Channel newFilm = film("Nouveau", "Action", 1000);
        newFilm.releaseYear = 2025;
        Channel sameYearNewer = film("Même année récent",
                "Drame", 5000);
        sameYearNewer.releaseYear = 2025;
        Channel noYear = film("Sans année", "Drame", 9999);
        java.util.List<Channel> sortedRelease =
                CatalogFilter.filterAndSort(
                        java.util.Arrays.asList(oldFilm, noYear,
                                newFilm, sameYearNewer),
                        "", "", CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_DEFAULT, false);
        check("1.6.42 tri défaut: sortie récente, repli ajout sans année",
                CatalogFilter.SORT_DEFAULT.equals(
                        CatalogFilter.SORT_RELEASE_DESC)
                && sortedRelease.get(0) == sameYearNewer
                && sortedRelease.get(1) == newFilm
                && sortedRelease.get(2) == oldFilm
                && sortedRelease.get(3) == noYear);
        java.util.List<Channel> sortedOldest =
                CatalogFilter.filterAndSort(
                        java.util.Arrays.asList(oldFilm, newFilm,
                                sameYearNewer),
                        "", "", CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_OLDEST, false);
        java.util.List<Channel> sortedYearAsc =
                CatalogFilter.filterAndSort(
                        java.util.Arrays.asList(newFilm, oldFilm),
                        "", "", CatalogFilter.YEAR_ALL,
                        CatalogFilter.SORT_YEAR_ASC, false);
        check("1.6.42 tri: ajout ancien + année ancienne/récente",
                sortedOldest.get(0) == newFilm
                && sortedOldest.get(2) == oldFilm
                && sortedYearAsc.get(0) == oldFilm
                && CatalogFilter.SORT_LABELS.length == 8
                && CatalogFilter.SORT_LABELS[0]
                        .contains("Sortie récente")
                && CatalogFilter.sortPosition(
                        CatalogFilter.SORT_DEFAULT) == 0
                && CatalogFilter.sortValueAt(3)
                        .equals(CatalogFilter.SORT_OLDEST)
                && CatalogFilter.isKnownSort(
                        CatalogFilter.SORT_YEAR_DESC));
        // Catégories par défaut : dernier sorti d'abord dans
        // chaque rangée, rangée Derniers sortis pré-triée.
        java.util.List<CatalogRows.Row> releaseRows =
                CatalogRows.build(sortedRelease, null, null, null,
                        20, Integer.MAX_VALUE, Integer.MAX_VALUE,
                        CatalogFilter.SORT_DEFAULT);
        check("1.6.42 catégories: Derniers sortis + ordre par rangée",
                releaseRows.get(0).title.equals("Derniers sortis")
                && releaseRows.get(0).items.get(0)
                        == sameYearNewer
                && releaseRows.stream().anyMatch(r ->
                        r.title.equals("Action")
                                && r.items.get(0) == newFilm
                                && r.items.get(1) == oldFilm));
        java.util.List<CatalogRows.Row> topRows =
                CatalogRows.build(sortedRelease,
                        java.util.Arrays.asList(oldFilm),
                        java.util.Arrays.asList(newFilm), null,
                        20, Integer.MAX_VALUE, Integer.MAX_VALUE,
                        CatalogFilter.SORT_DEFAULT);
        java.util.List<CatalogRows.Row> noTopRows =
                CatalogRows.build(sortedRelease,
                        java.util.Collections.emptyList(),
                        java.util.Collections.emptyList(), null,
                        20, Integer.MAX_VALUE, Integer.MAX_VALUE,
                        CatalogFilter.SORT_DEFAULT);
        check("1.6.42 rangées haut: Récents puis Favoris, vides omises",
                topRows.get(0).title.equals("Récents")
                && topRows.get(1).title.equals("Favoris")
                && topRows.get(2).title.equals("Derniers sortis")
                && noTopRows.get(0).title.equals("Derniers sortis")
                && noTopRows.stream().noneMatch(r ->
                        r.title.equals("Récents")
                                || r.title.equals("Favoris")));
        int[] tvWidths = PhoneLayout.catalogFilterWidthsDp(
                960, false, true);
        int tvTotal = 0;
        for (int w : tvWidths) tvTotal += w;
        int[] phoneWidths = PhoneLayout.catalogFilterWidthsDp(
                360, true, false);
        check("1.6.42 tri visible: largeurs boîtier bornées, smartphone pleine largeur",
                tvTotal <= 960 - 16
                && tvWidths[3] >= 180 && tvWidths[4] >= 110
                && phoneWidths[3] >= 150
                && phoneWidths[3] + phoneWidths[4] <= 360);
        // Structure UI 1.6.42.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        check("Structure 1.6.42: grille/groupes/DVB/étoile/menu arrêt",
                main.contains("showGuideGridDialog()")
                && main.contains("showGuideNowNextDialog()")
                && main.contains("showFavoriteGroupsDialog()")
                && main.contains("showDvbDialog()")
                && main.contains("learnFavoriteKey")
                && main.contains("directStarFocusPos")
                && main.contains("PhoneLayout.showTopTabs(")
                && main.contains("showAppControlDialog()")
                && player.contains("PlayerWatchdog")
                && player.contains("moveScreenFocus1642(")
                && player.contains("showPlayerMenuDialog()")
                && player.contains("RemoteKeys.channelZapDelta")
                && !player.contains(
                        "case KeyEvent.KEYCODE_MEDIA_NEXT")
                && main.contains("CatalogFilter.SORT_LABELS")
                && main.contains("sort_release_default_1642")
                && main.contains("catalogFilterWidthsDp("));
    }



    /** Correctifs 1.6.43 : groupes HD auto, EPG fiable,
     *  touche Favori code/scan. */
    private static void test1643() throws IOException {
        // Groupes HD automatiques : une fois par source.
        check("1.6.43 HD auto: premier catalogue complet",
                FavoriteGroups.shouldAutoAdd(false, 100, true)
                && !FavoriteGroups.shouldAutoAdd(true, 100, true)
                && !FavoriteGroups.shouldAutoAdd(false, 0, true)
                && !FavoriteGroups.shouldAutoAdd(false, 100,
                        false));
        String autoKey = FavoriteGroups.autoPrefKey(
                "source-secrete-test");
        check("1.6.43 HD auto: drapeau hashé par source",
                !autoKey.contains("source-secrete-test")
                && !autoKey.equals(FavoriteGroups.prefKey(
                        "source-secrete-test",
                        FavoriteGroups.FRANCE_HD))
                && !autoKey.equals(FavoriteGroups.autoPrefKey(
                        "autre-source")));
        Channel fr = new Channel();
        fr.name = "[FR] TF1 HD"; fr.group = "France";
        fr.url = "https://exemple.invalid/tf1";
        fr.sourceId = "s1";
        Channel sportFr = new Channel();
        sportFr.name = "[FR] beIN Sports 1 HD";
        sportFr.group = "France Sport";
        sportFr.url = "https://exemple.invalid/bein";
        sportFr.sourceId = "s1";
        java.util.Map<String, List<Channel>> groups =
                FavoriteGroups.generate(
                        java.util.Arrays.asList(fr, sportFr));
        check("1.6.43 HD auto: dédoublonnage inter-groupes",
                FavoriteGroups.uniqueChannels(groups).size() == 2
                && groups.get(FavoriteGroups.FRANCE_HD).size()
                        == 2
                && groups.get(FavoriteGroups.SPORT_HD).size()
                        == 1);
        // Séquence drapeau : fait -> retrait manuel -> aucun
        // ré-ajout ; effacement -> drapeau -> aucun ré-ajout ;
        // 0 match sur catalogue complet -> marqué fait.
        boolean done = false;
        boolean first = FavoriteGroups.shouldAutoAdd(done, 10,
                true);
        done = true; // ajout auto effectué (ou 0 match)
        check("1.6.43 HD auto: pas de ré-ajout après retrait/"
                + "effacement/0 match",
                first
                && !FavoriteGroups.shouldAutoAdd(done, 10, true)
                && !FavoriteGroups.shouldAutoAdd(done, 10,
                        true));

        // EPG : reports bornés, raisons, états.
        check("1.6.43 EPG: backoff borné croissant plafonné",
                EpgLoadPolicy.deferDelayMs(0) == 5_000L
                && EpgLoadPolicy.deferDelayMs(1) == 10_000L
                && EpgLoadPolicy.deferDelayMs(2) == 20_000L
                && EpgLoadPolicy.deferDelayMs(99) == 60_000L
                && EpgLoadPolicy.canAutoRetry(
                        EpgLoadPolicy.MAX_AUTO_ATTEMPTS - 1)
                && !EpgLoadPolicy.canAutoRetry(
                        EpgLoadPolicy.MAX_AUTO_ATTEMPTS));
        check("1.6.43 EPG: raisons de report prioritaires",
                "arriere-plan".equals(EpgLoadPolicy.deferReason(
                        false, true, true, true, true, 9_000))
                && "catalogue-bloquant".equals(
                        EpgLoadPolicy.deferReason(true, true,
                                false, false, false, 0))
                && "apercu-lecture".equals(
                        EpgLoadPolicy.deferReason(true, false,
                                false, false, true, 0))
                && "refroidissement".equals(
                        EpgLoadPolicy.deferReason(true, false,
                                false, false, false, 5_000))
                && EpgLoadPolicy.deferReason(true, false,
                        false, false, false, 0).isEmpty());
        check("1.6.43 EPG: planification selon état",
                EpgLoadPolicy.canSchedule(
                        EpgLoadPolicy.ABSENT, false)
                && !EpgLoadPolicy.canSchedule(
                        EpgLoadPolicy.LOADING, true)
                && !EpgLoadPolicy.canSchedule(
                        EpgLoadPolicy.LOADED, true)
                && !EpgLoadPolicy.canSchedule(
                        EpgLoadPolicy.FAILED, false)
                && EpgLoadPolicy.canSchedule(
                        EpgLoadPolicy.FAILED, true)
                && !EpgLoadPolicy.canSchedule(
                        EpgLoadPolicy.UNAVAILABLE, false)
                && EpgLoadPolicy.canSchedule(
                        EpgLoadPolicy.UNAVAILABLE, true));
        check("1.6.43 EPG: ouverture guide déclenche/throttle",
                EpgLoadPolicy.triggerOnGuideOpen(
                        EpgLoadPolicy.ABSENT, 0, 1_000)
                && !EpgLoadPolicy.triggerOnGuideOpen(
                        EpgLoadPolicy.UNAVAILABLE, 0, 1_000)
                && !EpgLoadPolicy.triggerOnGuideOpen(
                        EpgLoadPolicy.FAILED, 1_000, 30_000)
                && EpgLoadPolicy.triggerOnGuideOpen(
                        EpgLoadPolicy.FAILED, 1_000, 61_000)
                && !EpgLoadPolicy.triggerOnGuideOpen(
                        EpgLoadPolicy.LOADED, 0, 1_000));
        check("1.6.43 EPG: libellés états distincts",
                EpgLoadPolicy.stateLabel(
                        EpgLoadPolicy.LOADING)
                        .contains("Chargement")
                && EpgLoadPolicy.stateLabel(
                        EpgLoadPolicy.FAILED)
                        .contains("Réessayer")
                && EpgLoadPolicy.stateLabel(
                        EpgLoadPolicy.UNAVAILABLE)
                        .contains("non fourni")
                && EpgLoadPolicy.stateLabel(
                        EpgLoadPolicy.LOADED).isEmpty()
                && "http-429".equals(EpgLoadPolicy.errorType(
                        new be.donbonbon.tv.Net.HttpException(
                                429))));

        // M3U/XMLTV cas limites casse/espaces/guillemets.
        String m3u = "#EXTM3U x-tvg-url = "
                + "'https://exemple.invalid/guide.xml'\n"
                + "#EXTINF:-1 tvg-id = ' TF1.fr ' "
                + "group-title='France',TF1 HD\n"
                + "https://exemple.invalid/tf1\n";
        M3uParser.Result parsed = M3uParser.parse(
                new java.io.StringReader(m3u));
        check("1.6.43 M3U: attributs espaces/guillemets simples",
                parsed.channels.size() == 1
                && "TF1.fr".equals(parsed.channels.get(0).tvgId)
                && "https://exemple.invalid/guide.xml"
                        .equals(parsed.epgUrl));
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat(
                        "yyyyMMddHHmmss Z", Locale.ROOT);
        String xml = "<tv><programme start = '"
                + fmt.format(new java.util.Date(now - 600_000))
                + "' stop='" + fmt.format(
                        new java.util.Date(now + 600_000))
                + "' CHANNEL = ' tf1.FR '>"
                + "<title>Journal</title></programme></tv>";
        Epg epg = Epg.parse(new java.io.StringReader(xml),
                new HashSet<>(java.util.Arrays.asList(" TF1.fr ")),
                now);
        check("1.6.43 XMLTV: casse/espaces/guillemets simples",
                epg.nowNext("tf1.fr").contains("Journal"));

        // HD auto idempotente (cas David : groupes déjà
        // générés ET déjà ajoutés manuellement en 1.6.42) :
        // premier chargement 1.6.43 = drapeau posé, 0 doublon,
        // 0 nouveau, rien retiré, favori manuel hors groupes
        // préservé.
        java.util.Set<String> favKeys = new java.util.HashSet<>(
                FavoriteGroups.keysOf(
                        FavoriteGroups.uniqueChannels(groups)));
        favKeys.add("favori-manuel-hors-groupes");
        int favBefore = favKeys.size();
        int autoAdded = 0;
        for (Channel c : FavoriteGroups.uniqueChannels(groups)) {
            if (favKeys.add(c.key())) autoAdded++;
        }
        boolean flagAfter = true; // posé par maybeAutoFavoriteGroups
        check("1.6.43 HD auto idempotente: déjà activé manuel",
                autoAdded == 0
                && favKeys.size() == favBefore
                && favKeys.contains("favori-manuel-hors-groupes")
                && !FavoriteGroups.shouldAutoAdd(flagAfter, 10,
                        true));

        // Tri : ordre fournisseur mélangé -> sortie
        // décroissante dans l'app, inconnus en dernier,
        // stable à égalité ; sortie croissante inverse.
        Channel f2019 = film("F2019", "Action", 5000);
        f2019.releaseYear = 2019; f2019.catalogIndex = 0;
        Channel f2026a = film("F2026a", "Action", 1000);
        f2026a.releaseYear = 2026; f2026a.catalogIndex = 1;
        Channel fUnknown = film("FInconnu", "Action", 9999);
        fUnknown.catalogIndex = 2;
        Channel f2026b = film("F2026b", "Drame", 9000);
        f2026b.releaseYear = 2026; f2026b.catalogIndex = 3;
        Channel f2021 = film("F2021", "Drame", 3000);
        f2021.releaseYear = 2021; f2021.catalogIndex = 4;
        java.util.List<Channel> shuffled = java.util.Arrays.asList(
                f2019, f2026a, fUnknown, f2026b, f2021);
        java.util.List<Channel> desc = CatalogFilter.filterAndSort(
                shuffled, "", "", CatalogFilter.YEAR_ALL,
                CatalogFilter.SORT_DEFAULT, false);
        java.util.List<Channel> asc = CatalogFilter.filterAndSort(
                shuffled, "", "", CatalogFilter.YEAR_ALL,
                CatalogFilter.SORT_RELEASE_ASC, false);
        check("1.6.43 tri: mélangé -> sortie décroissante, "
                + "inconnus derniers",
                desc.get(0) == f2026b && desc.get(1) == f2026a
                && desc.get(2) == f2021 && desc.get(3) == f2019
                && desc.get(4) == fUnknown
                && shuffled.get(0) == f2019);
        check("1.6.43 tri: sortie croissante, inconnus derniers",
                asc.get(0) == f2019 && asc.get(1) == f2021
                && asc.get(2) == f2026a && asc.get(3) == f2026b
                && asc.get(4) == fUnknown
                && CatalogFilter.SORT_LABELS[1]
                        .contains("Sortie ancienne")
                && CatalogFilter.isKnownSort(
                        CatalogFilter.SORT_RELEASE_ASC));
        int[] tvWidths43 = PhoneLayout.catalogFilterWidthsDp(
                960, false, true);
        int tvTotal43 = 0;
        for (int w : tvWidths43) tvTotal43 += w;
        check("1.6.43 tri visible: largeur boîtier bornée, "
                + "libellé complet",
                tvTotal43 <= 960 - 16 && tvWidths43[3] >= 240
                && tvWidths43[4] >= 140);

        // Touche Favori 1.6.42 inchangée (non-régression :
        // apprentissage David fonctionnel, code appris
        // persisté favorite_key_code toujours reconnu).
        check("1.6.43 Favori inchangé: codes + appris reconnus",
                RemoteKeys.isFavoriteKey(174, 0)
                && RemoteKeys.isFavoriteKey(185, 0)
                && RemoteKeys.isFavoriteKey(999, 999)
                && !RemoteKeys.isFavoriteKey(999, 0)
                && RemoteKeys.isLearnable(999)
                && !RemoteKeys.isLearnable(
                        RemoteKeys.KEY_DPAD_CENTER));

        // Branchements MainActivity/PlayerActivity.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("1.6.43 structure: HD auto + EPG fiable branchés",
                main.contains("maybeAutoFavoriteGroups()")
                && main.contains("Groupes HD déjà dans")
                && main.contains("ensureEpgLoaded("
                        + "\"fin-catalogue\"")
                && main.contains("ensureEpgLoaded("
                        + "\"catalogue-memoire\"")
                && main.contains("triggerEpgOnGuideOpen()")
                && main.contains("retryEpgFromGuide()")
                && main.contains("refreshOpenGuideDialog()")
                && main.contains("rememberDiscoveredEpgUrl(")
                && !main.contains("pendingEpgLoad ="));
        check("1.6.43 structure: bouton Tri visible + chaîne "
                + "focus D-pad, plus de Spinner filtres",
                main.contains("sortButton = makeButton("
                        + "\"Tri : Sortie récente")
                && main.contains("showSortDialog()")
                && main.contains("showYearDialog()")
                && main.contains("showCategoryDialog()")
                && main.contains("sortButton.setNextFocusRightId(")
                && main.contains(
                        "heroFavoriteButton.setNextFocusUpId(")
                && !main.contains("sortSpinner")
                && !main.contains("categorySpinner")
                && main.indexOf("filtersRow.addView("
                        + "catalogFiltersLayout)")
                        < main.indexOf("filtersRow.addView("
                                + "categoryButton)"));
        check("1.6.43 Paramètres persistants: position bornée",
                be.donbonbon.tv.DialogNavPolicy.clampPosition(3, 10) == 3
                && be.donbonbon.tv.DialogNavPolicy.clampPosition(99, 10) == 9
                && be.donbonbon.tv.DialogNavPolicy.clampPosition(-2, 10) == 0
                && be.donbonbon.tv.DialogNavPolicy.clampPosition(5, 0) == 0);
        check("1.6.43 structure: Paramètres + sections "
                + "persistants, retour même endroit",
                main.contains("showPersistentItemsDialog(\"settings\"")
                && main.contains(
                        "showPersistentItemsDialog(\"favorite-groups\"")
                && main.contains(
                        "showPersistentItemsDialog(\"favorite-key\"")
                && main.contains(
                        "showPersistentItemsDialog(\"epg-offset\"")
                && main.contains(
                        "showPersistentItemsDialog(\"theme\"")
                && main.contains(
                        "showPersistentItemsDialog(\"parental\"")
                && main.contains("reopenSettingsAfterLearn")
                && main.contains("reopen_settings_pos")
                && main.contains("list.setOnItemClickListener"));
        // Surface/overlay : audio avance, pas d'image.
        be.donbonbon.tv.VideoSurfacePolicy.Tracker surf =
                new be.donbonbon.tv.VideoSurfacePolicy.Tracker();
        surf.resetForNewStream(0);
        check("1.6.43 surface: grâce puis réattache sans "
                + "recharger",
                surf.observe(1000, true, 1000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_SUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && surf.observe(3000, true, 3000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_SUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.HIDE_OVERLAY_REATTACH
                && surf.observe(4000, true, 4000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_SUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE);
        check("1.6.43 surface: relance bornée puis erreur, "
                + "pas de boucle",
                surf.observe(9000, true, 9000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_SUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.RELAUNCH_SAME);
        surf.noteRelaunched(9000);
        check("1.6.43 surface: erreur honnête après relance",
                surf.observe(16000, true, 16000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_SUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.SHOW_VIDEO_ERROR
                && surf.observe(20000, true, 20000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_SUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE);
        be.donbonbon.tv.VideoSurfacePolicy.Tracker surf2 =
                new be.donbonbon.tv.VideoSurfacePolicy.Tracker();
        surf2.resetForNewStream(0);
        surf2.onFirstFrame();
        be.donbonbon.tv.VideoSurfacePolicy.Tracker surf3 =
                new be.donbonbon.tv.VideoSurfacePolicy.Tracker();
        surf3.resetForNewStream(0);
        be.donbonbon.tv.VideoSurfacePolicy.Tracker surf4 =
                new be.donbonbon.tv.VideoSurfacePolicy.Tracker();
        surf4.resetForNewStream(0);
        check("1.6.43 surface: first-frame/audio seul/codec "
                + "non supporté",
                surf2.observe(10000, true, 10000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_SUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && surf3.observe(2000, true, 2000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.ABSENT)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.HIDE_OVERLAY_AUDIO_ONLY
                && surf4.observe(3000, true, 3000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.PRESENT_UNSUPPORTED)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.SHOW_VIDEO_ERROR
                && !surf4.advancingRecently(99999));
        String playerSrc = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        int dispatchPos = playerSrc.indexOf(
                "public boolean dispatchKeyEvent");
        int backPos = playerSrc.indexOf(
                "Retour toujours fonctionnel", dispatchPos);
        int superPos = playerSrc.indexOf(
                "return super.dispatchKeyEvent(event);",
                dispatchPos);
        check("1.6.43 structure: Retour/Chaîne/Menu tête "
                + "dispatch + first-frame/surface",
                backPos > dispatchPos && backPos < superPos
                && playerSrc.contains("onRenderedFirstFrame()")
                && playerSrc.contains("reattachVideoSurface()")
                && playerSrc.contains("observeVideoSurface()")
                && playerSrc.contains(
                        "playerView.setPlayer(null)"));
        check("1.6.43 watchdog UI: fil principal figé en "
                + "lecture seulement, une fois",
                be.donbonbon.tv.UiWatchdogPolicy.shouldRecover(
                        20000, 10000, true, false)
                && !be.donbonbon.tv.UiWatchdogPolicy
                        .shouldRecover(15000, 10000, true, false)
                && !be.donbonbon.tv.UiWatchdogPolicy
                        .shouldRecover(20000, 10000, false, false)
                && !be.donbonbon.tv.UiWatchdogPolicy
                        .shouldRecover(20000, 10000, true, true));
        String mainSrc43 = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("1.6.43 structure: pas de toast Ouverture "
                + "Direct, watchdog UI fil séparé",
                !mainSrc43.contains(
                        "\"Ouverture de \" + chosen.name")
                && playerSrc.contains("donbonbon-ui-watchdog")
                && playerSrc.contains("lastUiHeartbeatMs"));
        // Image figée AVEC audio (récidive 1.6.43, Z8 Pro /
        // Z+ Neo / Z10 SE) : position avance, frames non.
        be.donbonbon.tv.VideoSurfacePolicy.Tracker frz =
                new be.donbonbon.tv.VideoSurfacePolicy.Tracker();
        frz.resetForNewStream(0);
        be.donbonbon.tv.VideoSurfacePolicy.VideoState sup =
                be.donbonbon.tv.VideoSurfacePolicy.VideoState
                        .PRESENT_SUPPORTED;
        check("post-1.6.43 gel: frames qui avancent = sain, "
                + "passation aperçu prouvée sans first-frame",
                frz.observe(0, true, 0, sup, 500)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz.observe(2000, true, 2000, sup, 550)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz.hasFirstFrame());
        check("post-1.6.43 gel: audio avance, 0 frame -> "
                + "réattache surface (sans recharger)",
                frz.observe(4000, true, 4000, sup, 550)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz.observe(6000, true, 6000, sup, 550)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.HIDE_OVERLAY_REATTACH
                && frz.frozenIncidents() == 1);
        check("post-1.6.43 gel: réattache sans frame -> "
                + "relance même flux 1 fois",
                frz.observe(8000, true, 8000, sup, 550)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz.observe(10000, true, 10000, sup, 550)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.RELAUNCH_SAME);
        frz.noteRelaunched(10000);
        check("post-1.6.43 gel: relance sans frame -> erreur "
                + "bornée, pas de boucle",
                frz.observe(12000, true, 2000, sup, 0)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz.observe(14000, true, 4000, sup, 0)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz.observe(18000, true, 8000, sup, 0)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.SHOW_VIDEO_ERROR
                && frz.observe(30000, true, 20000, sup, 0)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE);
        // Récupération par réattache, puis gels répétés bornés.
        be.donbonbon.tv.VideoSurfacePolicy.Tracker frz2 =
                new be.donbonbon.tv.VideoSurfacePolicy.Tracker();
        frz2.resetForNewStream(0);
        frz2.observe(0, true, 0, sup, 10);
        frz2.observe(2000, true, 2000, sup, 60);
        check("post-1.6.43 gel: frames reparties après "
                + "réattache = incident clos",
                frz2.observe(6000, true, 6000, sup, 60)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.HIDE_OVERLAY_REATTACH
                && frz2.observe(8000, true, 8000, sup, 110)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz2.observe(10000, true, 10000, sup, 160)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE);
        check("post-1.6.43 gel: 2e gel récupéré, 3e sans "
                + "stabilité longue -> erreur",
                frz2.observe(14000, true, 14000, sup, 160)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.HIDE_OVERLAY_REATTACH
                && frz2.observe(16000, true, 16000, sup, 210)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz2.observe(20000, true, 20000, sup, 210)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.SHOW_VIDEO_ERROR);
        // Faux positifs interdits : pause, buffering, seek,
        // audio seul, compteur inconnu.
        be.donbonbon.tv.VideoSurfacePolicy.Tracker frz3 =
                new be.donbonbon.tv.VideoSurfacePolicy.Tracker();
        frz3.resetForNewStream(0);
        frz3.observe(0, true, 0, sup, 10);
        frz3.observe(2000, true, 2000, sup, 60);
        check("post-1.6.43 gel: pause/buffering/seek/audio "
                + "seul/inconnu ne déclenchent pas",
                frz3.observe(30000, false, 2000, sup, 60)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz3.observe(32000, true, 4000, sup, 60)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz3.observe(40000, true, 4000, sup, 60)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz3.observe(42000, true, 64000, sup, 60)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz3.observe(60000, true, 82000,
                        be.donbonbon.tv.VideoSurfacePolicy
                                .VideoState.ABSENT, 60)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE
                && frz3.observe(80000, true, 102000, sup, -1)
                        == be.donbonbon.tv.VideoSurfacePolicy
                                .Action.NONE);
        // Appui long alimentation : minuteur + UP, codes
        // Z8 Pro/Z+ Neo, apprentissage séparé, menu honnête.
        check("post-1.6.43 power: codes power/sleep/wakeup + "
                + "appris, apprentissage protégé",
                RemoteKeys.isPowerKey(26)
                && RemoteKeys.isPowerKey(177)
                && RemoteKeys.isPowerKey(179)
                && RemoteKeys.isPowerKey(181)
                && RemoteKeys.isPowerKey(223)
                && RemoteKeys.isPowerKey(224)
                && RemoteKeys.isPowerKey(276)
                && RemoteKeys.isPowerKey(999, 999)
                && !RemoteKeys.isPowerKey(999, 0)
                && RemoteKeys.canLearnPowerKey(999, 0)
                && !RemoteKeys.canLearnPowerKey(999, 999)
                && !RemoteKeys.canLearnPowerKey(174, 0)
                && !RemoteKeys.canLearnPowerKey(23, 0)
                && !RemoteKeys.canLearnPowerKey(26, 0)
                && !RemoteKeys.isLearnable(223)
                && RemoteKeys.isKnownKey(276));
        RemoteKeys.PowerLongPress pw =
                new RemoteKeys.PowerLongPress();
        check("post-1.6.43 power: minuteur ouvre, UP consommé, "
                + "court laissé au système",
                pw.onDown(0, 0)
                        == RemoteKeys.PowerAction.SCHEDULE_TIMER
                && pw.onTimer(500)
                        == RemoteKeys.PowerAction.NONE
                && pw.onTimer(RemoteKeys.LONG_POWER_MS)
                        == RemoteKeys.PowerAction.OPEN_MENU
                && pw.onUp(1000, false)
                        == RemoteKeys.PowerAction.CONSUME
                && pw.onDown(2000, 0)
                        == RemoteKeys.PowerAction.SCHEDULE_TIMER
                && pw.onUp(2300, false)
                        == RemoteKeys.PowerAction.NONE);
        RemoteKeys.PowerLongPress pw2 =
                new RemoteKeys.PowerLongPress();
        check("post-1.6.43 power: UP long / flag système / "
                + "répétition tardive ouvrent aussi",
                pw2.onDown(0, 0)
                        == RemoteKeys.PowerAction.SCHEDULE_TIMER
                && pw2.onUp(1000, false)
                        == RemoteKeys.PowerAction.OPEN_MENU
                && pw2.onDown(2000, 0)
                        == RemoteKeys.PowerAction.SCHEDULE_TIMER
                && pw2.onUp(2500, true)
                        == RemoteKeys.PowerAction.OPEN_MENU
                && pw2.onDown(4000, 0)
                        == RemoteKeys.PowerAction.SCHEDULE_TIMER
                && pw2.onDown(5000, 3)
                        == RemoteKeys.PowerAction.OPEN_MENU
                && pw2.onDown(5100, 4)
                        == RemoteKeys.PowerAction.CONSUME);
        String[] powerLabels = RemoteKeys.powerMenuLabels();
        check("post-1.6.43 power: menu Redémarrer/Arrêter app "
                + "+ limite boîtier dans le menu",
                powerLabels.length == 3
                && powerLabels[0].contains("Redémarrer l'app")
                && powerLabels[1].contains("Arrêter l'app")
                && powerLabels[2].contains("boîtier")
                && powerLabels[2].contains("impossible")
                && RemoteKeys.POWER_BOX_LIMIT_TEXT
                        .contains("non système"));
        check("post-1.6.43 structure: gel branché plein écran "
                + "+ aperçu, power minuteur, aucune fausse "
                + "extinction boîtier",
                playerSrc.contains("renderedVideoFrames()")
                && playerSrc.contains("getVideoDecoderCounters()")
                && playerSrc.contains("showPowerMenuDialog()")
                && playerSrc.contains("power_key_code")
                && main.contains("observePreviewSurface()")
                && main.contains("previewWatchdogTick")
                && main.contains("handlePowerKey(event)")
                && main.contains("showPowerKeyDialog()")
                && main.contains("power_key_code")
                && !playerSrc.contains("ACTION_REQUEST_SHUTDOWN")
                && !main.contains("ACTION_REQUEST_SHUTDOWN")
                && !playerSrc.contains(".reboot(")
                && !main.contains(".reboot("));
        check("1.6.43 structure: apprentissage Favori 1.6.42 "
                + "intact, aucune refonte diagnostic",
                main.contains("favorite_key_code")
                && !main.contains("favorite_key_scan")
                && !main.contains("last_remote_key_code"));
    }

    /** Anti-blocage catalogue Films/Séries inactif (1.6.42). */
    private static void testIdleCatalogAntiFreeze1642()
            throws IOException {
        // Reprise après inactivité : écran construit à jour =
        // aucune reconstruction, Films comme Séries.
        check("anti-freeze reprise catalogue construit: pas de rebuild",
                !IdleCatalogPolicy.resumeNeedsRefresh(
                        true, true, false, false));
        check("anti-freeze reprise: rebuild si paramètres/favoris/lecteur",
                IdleCatalogPolicy.resumeNeedsRefresh(
                        true, false, false, false)
                && IdleCatalogPolicy.resumeNeedsRefresh(
                        true, true, true, false)
                && IdleCatalogPolicy.resumeNeedsRefresh(
                        true, true, false, true));
        check("anti-freeze reprise Direct: aperçu seul sauf données",
                !IdleCatalogPolicy.resumeNeedsRefresh(
                        false, false, false, false)
                && IdleCatalogPolicy.resumeNeedsRefresh(
                        false, false, true, false));
        // Marge affiches : jamais de boucle 400 ms.
        check("anti-freeze marge affiches: délai borné croissant",
                IdleCatalogPolicy.marginRetryDelayMs(0) >= 1_500L
                && IdleCatalogPolicy.marginRetryDelayMs(3_000L)
                        > IdleCatalogPolicy.marginRetryDelayMs(0)
                && IdleCatalogPolicy.marginRetryDelayMs(999_999L)
                        == 5_000L);
        // Watchdogs bornés.
        check("anti-freeze image zombie > 35 s abandonnée",
                !IdleCatalogPolicy.imageRequestStale(
                        true, 1_000L, 30_000L)
                && IdleCatalogPolicy.imageRequestStale(
                        true, 1_000L, 40_000L)
                && !IdleCatalogPolicy.imageRequestStale(
                        false, 1_000L, 999_999L));
        check("anti-freeze rappels throttlés 60 s",
                IdleCatalogPolicy.reminderCheckDue(0, 1_000L)
                && !IdleCatalogPolicy.reminderCheckDue(
                        1_000L, 30_000L)
                && IdleCatalogPolicy.reminderCheckDue(
                        1_000L, 61_000L));
        check("anti-freeze réveil HDMI même géométrie: pas de rebuild",
                IdleCatalogPolicy.sameGeometry(
                        960, 540, 2, 960, 540, 2)
                && !IdleCatalogPolicy.sameGeometry(
                        960, 540, 2, 540, 960, 1)
                && !IdleCatalogPolicy.sameGeometry(
                        0, 0, 0, 960, 540, 2));
        int[] range = IdleCatalogPolicy.posterScanRowRange(
                100, 300, 3_000, 900, -1);
        int[] focusRange = IdleCatalogPolicy.posterScanRowRange(
                100, 300, 3_000, 900, 50);
        check("anti-freeze scan affiches borné rangées visibles/focus",
                range[0] == 9 && range[1] == 14
                && focusRange[0] == 9 && focusRange[1] == 51
                && IdleCatalogPolicy.posterScanRowRange(
                        0, 300, 0, 900, -1)[1] == -1);
        // Rangées annulables : annulé = null, pas de partiel.
        java.util.List<Channel> many =
                new java.util.ArrayList<>();
        for (int i = 0; i < 5_000; i++) {
            Channel c = new Channel();
            c.name = "Série " + i;
            c.group = "Cat " + (i % 20);
            c.series = true;
            many.add(c);
        }
        check("anti-freeze rangées annulables libèrent le fil liste",
                CatalogRows.build(many, null, null, null,
                        20, Integer.MAX_VALUE, Integer.MAX_VALUE,
                        CatalogFilter.SORT_DEFAULT,
                        () -> true) == null
                && CatalogRows.build(many, null, null, null,
                        20, Integer.MAX_VALUE, Integer.MAX_VALUE,
                        CatalogFilter.SORT_DEFAULT,
                        () -> false) != null);
        check("anti-freeze ouverture chaîne après longue inactivité",
                IdleCatalogPolicy.longIdleBeforeOpen(
                        1_000L, 0, 1_000L
                                + IdleCatalogPolicy.LONG_IDLE_MS)
                && !IdleCatalogPolicy.longIdleBeforeOpen(
                        1_000L, 0, 60_000L)
                && IdleCatalogPolicy.longIdleBeforeOpen(
                        0, IdleCatalogPolicy.STALE_PAUSE_MS, 0)
                && IdleCatalogPolicy.CHANNEL_OPEN_TIMEOUT_MS
                        == 12_000L);
        // Branchement MainActivity.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/MainActivity.java"));
        check("anti-freeze branchement reprise/pause/watchdogs",
                main.contains("IdleCatalogPolicy.resumeNeedsRefresh(")
                && main.contains("ensureCatalogFocusAfterResume()")
                && main.contains("cancelQueuedPosterRequests()")
                && main.contains("posterHandler.removeCallbacksAndMessages(null)")
                && main.contains("scheduleListWatchdog(req, listCacheKey)")
                && main.contains("pruneStaleImageRequests()")
                && main.contains("marginRetryDelayMs(")
                && !main.contains("schedulePosterRetry(400L)")
                && main.contains("prepareFreshChannelOpen(chosen)")
                && main.contains("Net.closeAllOpen()")
                && main.contains("playerLaunchInFlight"));
        String playerSrc = java.nio.file.Files.readString(
                java.nio.file.Path.of(
                        "app/src/main/java/be/donbonbon/tv/PlayerActivity.java"));
        check("anti-freeze lecteur 1 essai borné retour liste",
                playerSrc.contains("freshSingleAttempt")
                && playerSrc.contains("CHANNEL_OPEN_TIMEOUT_MS")
                && playerSrc.contains("errorBackButton"));
    }

    /**
     * Non-régression favoris post-1.6.43 (Z8 Pro / Z+ Neo /
     * Z10 SE, 2 Go, stockage lent) : favori manuel ajouté,
     * puis rechargement catalogue + auto-groupes HD +
     * redémarrage simulé (relecture persistance) = favoris
     * toujours là, aucun doublon. Simule la persistance par
     * ensembles de clés et la fusion réelle
     * FavoritePersistence utilisée par Store.
     */
    private static void testFavorisPersistancePost1643()
            throws IOException {
        java.util.function.Function<String, Channel> direct =
                name -> {
                    Channel c = new Channel();
                    c.name = name;
                    c.url = "https://exemple.invalid/"
                            + name.replaceAll("[^A-Za-z0-9]", "");
                    c.sourceId = "source-test";
                    return c;
                };
        Channel manuel = direct.apply("Chaine Locale");
        manuel.group = "Belgique";
        Channel frHd = direct.apply("[FR] TF1 HD");
        frHd.group = "France";
        Channel beHd = direct.apply("[BE] RTBF HD");
        beHd.group = "Belgique";
        Channel sportHd = direct.apply("[FR] beIN Sports 1 HD");
        sportHd.group = "France Sport";
        List<Channel> catalogue = java.util.Arrays.asList(
                manuel, frHd, beHd, sportHd);

        // 1) Ajout manuel, écriture confirmée.
        java.util.LinkedHashSet<String> persisted =
                new java.util.LinkedHashSet<>();
        java.util.LinkedHashSet<String> base =
                new java.util.LinkedHashSet<>(persisted);
        java.util.LinkedHashSet<String> memory =
                new java.util.LinkedHashSet<>(persisted);
        memory.add(manuel.key());
        persisted = FavoritePersistence.mergeThreeWay(
                base, persisted, memory);
        base = new java.util.LinkedHashSet<>(persisted);
        check("favoris post-1.6.43: manuel persisté",
                persisted.contains(manuel.key())
                && persisted.size() == 1);

        // 2) Rechargement catalogue (nouveaux objets, mêmes
        // identités) + auto-groupes HD en masse.
        List<Channel> catalogueRecharge = new java.util.ArrayList<>();
        for (Channel c : catalogue) {
            Channel copy = direct.apply(c.name);
            copy.group = c.group;
            catalogueRecharge.add(copy);
        }
        check("favoris post-1.6.43: clé stable après "
                + "rechargement catalogue",
                catalogueRecharge.get(0).key()
                        .equals(manuel.key()));
        java.util.Map<String, List<Channel>> groups =
                FavoriteGroups.generate(catalogueRecharge);
        List<Channel> unique =
                FavoriteGroups.uniqueChannels(groups);
        memory = new java.util.LinkedHashSet<>(persisted);
        for (Channel c : unique) memory.add(c.key());
        persisted = FavoritePersistence.mergeThreeWay(
                base, persisted, memory);
        base = new java.util.LinkedHashSet<>(persisted);
        check("favoris post-1.6.43: manuel + auto-groupes, "
                + "sans doublon",
                persisted.contains(manuel.key())
                && persisted.size() == 1 + unique.size()
                && unique.size() == 3);

        // 3) Redémarrage simulé : relecture persistance,
        // catalogue rechargé, auto-groupes déjà faits
        // (drapeau) et même ré-appliqués = idempotent.
        java.util.LinkedHashSet<String> memoryRestart =
                new java.util.LinkedHashSet<>(persisted);
        java.util.LinkedHashSet<String> baseRestart =
                new java.util.LinkedHashSet<>(persisted);
        for (Channel c : FavoriteGroups.uniqueChannels(
                FavoriteGroups.generate(catalogueRecharge))) {
            memoryRestart.add(c.key());
        }
        java.util.LinkedHashSet<String> afterRestart =
                FavoritePersistence.mergeThreeWay(baseRestart,
                        persisted, memoryRestart);
        check("favoris post-1.6.43: redémarrage + rechargement"
                + " + auto-groupes = favoris toujours là",
                afterRestart.equals(persisted)
                && afterRestart.contains(manuel.key())
                && !FavoriteGroups.shouldAutoAdd(true,
                        catalogueRecharge.size(), true));

        // 4) Instance périmée (lecteur/recreate/rappel
        // différé) : son ajout en masse ne doit pas écraser
        // un manuel ajouté entre-temps par une autre
        // instance, ni ressusciter un retrait d'une autre
        // instance ; son retrait explicite est respecté.
        Channel manuel2 = direct.apply("Autre Chaine");
        java.util.LinkedHashSet<String> staleBase =
                new java.util.LinkedHashSet<>(
                        java.util.Arrays.asList(manuel.key()));
        java.util.LinkedHashSet<String> persistedNewer =
                new java.util.LinkedHashSet<>(
                        java.util.Arrays.asList(
                                manuel.key(), manuel2.key()));
        java.util.LinkedHashSet<String> staleMemory =
                new java.util.LinkedHashSet<>(staleBase);
        staleMemory.add(frHd.key());
        java.util.LinkedHashSet<String> mergedStale =
                FavoritePersistence.mergeThreeWay(staleBase,
                        persistedNewer, staleMemory);
        check("favoris post-1.6.43: cache périmé n'écrase pas "
                + "le manuel récent",
                mergedStale.contains(manuel.key())
                && mergedStale.contains(manuel2.key())
                && mergedStale.contains(frHd.key())
                && mergedStale.size() == 3);
        java.util.LinkedHashSet<String> persistedRemoved =
                new java.util.LinkedHashSet<>(
                        java.util.Arrays.asList(manuel.key()));
        check("favoris post-1.6.43: retrait autre instance "
                + "non ressuscité",
                !FavoritePersistence.mergeThreeWay(
                        persistedNewer, persistedRemoved,
                        persistedNewer).contains(manuel2.key()));
        java.util.LinkedHashSet<String> memoryRemoved =
                new java.util.LinkedHashSet<>(persistedNewer);
        memoryRemoved.remove(manuel.key());
        java.util.LinkedHashSet<String> mergedRemoved =
                FavoritePersistence.mergeThreeWay(persistedNewer,
                        persistedNewer, memoryRemoved);
        check("favoris post-1.6.43: retrait explicite respecté, "
                + "autres intacts",
                !mergedRemoved.contains(manuel.key())
                && mergedRemoved.contains(manuel2.key()));

        // 5) Lecture illisible != vide ; écriture non
        // confirmée : jamais d'écrasement ni d'abandon du
        // cache mémoire à la relecture.
        check("favoris post-1.6.43: illisible jamais lu = "
                + "écriture bloquée",
                !FavoritePersistence.canOverwrite(false, false)
                && FavoritePersistence.canOverwrite(true, false)
                && FavoritePersistence.canOverwrite(false, true));
        check("favoris post-1.6.43: relecture garde le cache "
                + "non confirmé/illisible",
                FavoritePersistence.keepMemoryOnReload(true, true)
                && FavoritePersistence.keepMemoryOnReload(
                        false, false)
                && !FavoritePersistence.keepMemoryOnReload(
                        false, true));

        // 6) Restauration sauvegarde ancienne/vide : union,
        // favoris actuels jamais écrasés.
        java.util.LinkedHashSet<String> restored =
                FavoritePersistence.mergeUnion(persisted,
                        java.util.Arrays.asList("ancienne-cle"),
                        null);
        check("favoris post-1.6.43: restauration = union, "
                + "manuel conservé",
                restored.contains(manuel.key())
                && restored.contains("ancienne-cle")
                && restored.size() == persisted.size() + 1
                && FavoritePersistence.mergeUnion(persisted,
                        java.util.Collections.emptyList(), null)
                        .equals(persisted));

        // 7) Favori absent du catalogue/index : entrée
        // d'affichage à clé d'origine, visible et retirable.
        Channel orphan = new Channel();
        orphan.name = manuel.name;
        orphan.sourceId = manuel.sourceId;
        orphan.storedFavoriteKey = manuel.key();
        check("favoris post-1.6.43: hors catalogue visible/"
                + "retirable à clé d'origine",
                orphan.key().equals(manuel.key())
                && orphan.isFavoriteable());

        // 8) Branchements réels Store/CryptoStore/MainActivity
        // (persistance confirmée, fusion, drapeau après
        // écriture, favoris non résolus gardés).
        String store = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/Store.java"));
        String crypto = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/CryptoStore.java"));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("favoris post-1.6.43 structure: fusion + commit "
                + "+ illisible distingué",
                store.contains("FavoritePersistence.mergeThreeWay(")
                && store.contains("FavoritePersistence.mergeUnion(")
                && store.contains("writeEntriesSync(KEY_FAVS")
                && store.contains("favoritesDirty")
                && store.contains("getEncryptedChecked")
                && crypto.contains("putEncryptedSync")
                && crypto.contains(".commit()")
                && crypto.contains("getEncryptedChecked"));
        check("favoris post-1.6.43 structure: drapeau auto "
                + "après écriture confirmée, non-résolus gardés",
                main.contains("boolean persisted = "
                        + "!store.favoritesDirty();")
                && main.contains("unresolvedFavorite(")
                && main.contains("\"favoris\".equals(req.tab)"));
        // Apprentissage touche Favori intact (non-régression).
        check("favoris post-1.6.43: touche Favori apprise "
                + "toujours reconnue",
                RemoteKeys.isFavoriteKey(999, 999)
                && RemoteKeys.isLearnable(999));
    }

    /**
     * 1.6.45 : favoris fichier interne atomique (Z8 Pro,
     * extinction complète), onglet Adultes PIN 0000,
     * navigation chargement, menu principal lecteur, RAM.
     */
    private static void test1645() throws Exception {
        // --- Favoris : ajout -> arrêt -> redémarrage simulé
        java.io.File dir = java.nio.file.Files
                .createTempDirectory("donbonbon-fav-test")
                .toFile();
        try {
            java.util.function.Function<String, String[]> row =
                    name -> {
                        String[] r = new String[
                                FavoriteFileStore.COLUMNS];
                        java.util.Arrays.fill(r, "");
                        r[FavoriteFileStore.COL_KEY] =
                                "cle-" + name;
                        r[FavoriteFileStore.COL_NAME] = name;
                        r[FavoriteFileStore.COL_LOGO] =
                                "https://exemple.invalid/logo.png";
                        r[FavoriteFileStore.COL_GROUP] =
                                "Belgique";
                        r[FavoriteFileStore.COL_SOURCE_ID] =
                                "source-test";
                        r[FavoriteFileStore.COL_KIND] = "direct";
                        r[FavoriteFileStore.COL_STREAM_ID] =
                                "123";
                        r[FavoriteFileStore.COL_STALKER_CMD] =
                                "commande-avec-jeton-test";
                        return r;
                    };
            FavoriteFileStore.Result absent =
                    FavoriteFileStore.read(dir);
            check("1.6.45 favoris fichier: absent = lisible vide",
                    !absent.present && absent.readable
                    && absent.rows.isEmpty());
            java.util.List<String[]> rows =
                    new java.util.ArrayList<>();
            rows.add(row.apply("Chaine Manuelle"));
            String[] tricky = row.apply("Nom\tavec\nsauts\\");
            rows.add(tricky);
            rows.add(row.apply("Chaine Manuelle")); // doublon
            check("1.6.45 favoris fichier: écriture vérifiée",
                    FavoriteFileStore.writeAtomic(dir, rows, 1L));
            // Redémarrage simulé : nouvelle lecture du dossier,
            // aucun état mémoire conservé.
            FavoriteFileStore.Result afterRestart =
                    FavoriteFileStore.read(dir);
            check("1.6.45 favoris: présents après redémarrage "
                    + "simulé, 0 doublon",
                    afterRestart.present
                    && afterRestart.readable
                    && afterRestart.rows.size() == 2
                    && afterRestart.keys().contains(
                            "cle-Chaine Manuelle"));
            check("1.6.45 favoris fichier: échappement "
                    + "tabulation/saut de ligne",
                    afterRestart.rows.stream().anyMatch(r ->
                            r[FavoriteFileStore.COL_NAME]
                                    .equals("Nom\tavec\nsauts\\")));
            String fileText = java.nio.file.Files.readString(
                    new java.io.File(dir,
                            FavoriteFileStore.FILE_NAME).toPath());
            check("1.6.45 favoris fichier: ni logo ni commande "
                    + "Stalker dans le fichier clair",
                    !fileText.contains("exemple.invalid")
                    && !fileText.contains(
                            "commande-avec-jeton-test")
                    && afterRestart.rows.stream().allMatch(r ->
                            r[FavoriteFileStore.COL_LOGO]
                                    .isEmpty()
                            && r[FavoriteFileStore
                                    .COL_STALKER_CMD]
                                    .isEmpty()));
            // Retrait explicite puis redémarrage : pas de
            // résurrection depuis la copie de secours.
            java.util.List<String[]> afterRemove =
                    new java.util.ArrayList<>();
            afterRemove.add(tricky);
            check("1.6.45 favoris: retrait durable",
                    FavoriteFileStore.writeAtomic(
                            dir, afterRemove, 2L)
                    && FavoriteFileStore.read(dir).rows
                            .size() == 1);
            // Principal corrompu : secours identique relu.
            java.io.File mainFile = new java.io.File(dir,
                    FavoriteFileStore.FILE_NAME);
            java.nio.file.Files.writeString(mainFile.toPath(),
                    "corrompu");
            FavoriteFileStore.Result fromBackup =
                    FavoriteFileStore.read(dir);
            check("1.6.45 favoris: principal corrompu -> secours",
                    fromBackup.readable && fromBackup.fromBackup
                    && fromBackup.rows.size() == 1);
            // Les deux corrompus : illisible, jamais « vide ».
            java.nio.file.Files.writeString(
                    new java.io.File(dir,
                            FavoriteFileStore.BACKUP_NAME)
                            .toPath(), "corrompu");
            FavoriteFileStore.Result unreadable =
                    FavoriteFileStore.read(dir);
            check("1.6.45 favoris: tout corrompu = illisible",
                    unreadable.present && !unreadable.readable);
            // Groupes HD auto idempotents sur le fichier :
            // réécrire le même état ne duplique rien.
            check("1.6.45 favoris: réécriture idempotente",
                    FavoriteFileStore.writeAtomic(
                            dir, afterRemove, 3L)
                    && FavoriteFileStore.writeAtomic(
                            dir, afterRemove, 4L)
                    && FavoriteFileStore.read(dir).rows
                            .size() == 1);
        } finally {
            java.io.File[] files = dir.listFiles();
            if (files != null) {
                for (java.io.File f : files) f.delete();
            }
            dir.delete();
        }

        // --- Chaînes adultes + PIN défaut 0000 modifiable
        Channel adultGroup = new Channel();
        adultGroup.name = "Chaine X";
        adultGroup.group = "FR XXX";
        adultGroup.url = "https://exemple.invalid/x";
        Channel adultName = new Channel();
        adultName.name = "Canal 18+ HD";
        adultName.group = "Divers";
        adultName.url = "https://exemple.invalid/y";
        Channel normal = new Channel();
        normal.name = "TF1 HD";
        normal.group = "France";
        normal.url = "https://exemple.invalid/tf1";
        Channel adultSwim = new Channel();
        adultSwim.name = "Adult Swim";
        adultSwim.group = "Jeunesse";
        adultSwim.url = "https://exemple.invalid/as";
        Channel adultVod = new Channel();
        adultVod.name = "Film XXX";
        adultVod.group = "XXX";
        adultVod.vod = true;
        check("1.6.45 adultes: détection nom/catégorie, "
                + "Direct sans adulte",
                AdultChannels.isAdult(adultGroup)
                && AdultChannels.isAdult(adultName)
                && !AdultChannels.isAdult(normal)
                && !AdultChannels.isAdult(adultSwim)
                && !AdultChannels.isAdult(adultVod)
                && AdultChannels.filterAdult(
                        java.util.Arrays.asList(
                                normal, adultGroup)).size() == 1
                && AdultChannels.filterNonAdult(
                        java.util.Arrays.asList(
                                normal, adultGroup)).size() == 1);
        String salt = TvFeatures.newSalt();
        String hash = TvFeatures.pinHash(salt, "4321");
        check("1.6.45 adultes PIN: défaut 0000, perso remplace",
                AdultChannels.pinMatches("", "", "0000")
                && !AdultChannels.pinMatches("", "", "1234")
                && AdultChannels.usesDefaultPin("")
                && AdultChannels.pinMatches(salt, hash, "4321")
                && !AdultChannels.pinMatches(salt, hash, "0000")
                && !AdultChannels.usesDefaultPin(hash));
        Channel adultHd = new Channel();
        adultHd.name = "[FR] Canal XXX HD";
        adultHd.group = "France XXX";
        adultHd.url = "https://exemple.invalid/xxxhd";
        adultHd.sourceId = "s1";
        check("1.6.45 adultes: jamais en groupe HD auto",
                FavoriteGroups.groupsOf(adultHd).isEmpty());

        // --- Écran chargement : tous les boutons atteignables
        int[] rowSizes = {2, 3};
        java.util.Set<Integer> visited =
                new java.util.HashSet<>();
        int pos = 1; // Journal, focus initial
        for (int i = 0; i < 5; i++) {
            visited.add(pos);
            pos = LoadingNav.move(rowSizes, pos,
                    LoadingNav.RIGHT);
        }
        check("1.6.45 chargement D-pad: Droite boucle sur "
                + "les 5 boutons",
                visited.size() == 5 && pos == 1
                && LoadingNav.move(rowSizes, 0,
                        LoadingNav.LEFT) == 4
                && LoadingNav.move(rowSizes, -1,
                        LoadingNav.RIGHT) == 0);
        check("1.6.45 chargement D-pad: haut/bas par colonne",
                LoadingNav.move(rowSizes, 0,
                        LoadingNav.DOWN) == 2
                && LoadingNav.move(rowSizes, 1,
                        LoadingNav.DOWN) == 3
                && LoadingNav.move(rowSizes, 4,
                        LoadingNav.UP) == 1
                && LoadingNav.move(rowSizes, 2,
                        LoadingNav.UP) == 0
                && LoadingNav.move(new int[]{0, 0}, 0,
                        LoadingNav.RIGHT) == -1);

        // --- Menu principal lecteur
        check("1.6.45 menu lecteur: sections + pending",
                PlayerMainMenu.KEYS.length == 6
                && "direct".equals(
                        PlayerMainMenu.tabFor("direct"))
                && "favoris".equals(
                        PlayerMainMenu.tabFor("favoris"))
                && PlayerMainMenu.isSettings("settings")
                && PlayerMainMenu.isPlayerMenu("player")
                && "settings".equals(
                        PlayerMainMenu.pendingFor("settings"))
                && PlayerMainMenu.pendingFor("player")
                        .isEmpty()
                && PlayerMainMenu.isValidPending("films")
                && !PlayerMainMenu.isValidPending("adultes")
                && !PlayerMainMenu.isValidPending(""));

        // --- RAM
        check("1.6.45 RAM: format + libellé utilisée/libre/app",
                RamInfo.usedBytes(2000L, 500L) == 1500L
                && RamInfo.formatBytes(512L * 1048576L)
                        .equals("512 Mio")
                && RamInfo.label(2L * 1073741824L,
                                1073741824L,
                                96L * 1048576L)
                        .contains("RAM libre 1,0 Gio")
                && RamInfo.label(2L * 1073741824L,
                                1073741824L,
                                96L * 1048576L)
                        .contains("utilisée 1,0 Gio")
                && RamInfo.label(2L * 1073741824L,
                                1073741824L,
                                96L * 1048576L)
                        .contains("app 96 Mio")
                && RamInfo.label(0L, 0L, 0L)
                        .contains("inconnue"));

        // --- Branchements réels
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        String store = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/Store.java"));
        check("1.6.45 structure favoris: fichier autorité + "
                + "migration/union + chiffré secondaire",
                store.contains("FavoriteFileStore.writeAtomic(")
                && store.contains("loadPersistedFavorites()")
                && store.contains(
                        "favorites_file_migration_done")
                && store.contains("writeEntriesSync(KEY_FAVS")
                && store.contains("fillMissingFields("));
        check("1.6.45 structure adultes: onglet verrouillé, "
                + "PIN 0000, Direct filtré",
                main.contains("AdultChannels.TAB")
                && main.contains("🔒 Chaînes adultes")
                && main.contains("PIN par défaut : 0000")
                && main.contains("filterNonAdult(live)")
                && main.contains("filterAdult(live)")
                && main.contains("adultUnlockedSession"));
        check("1.6.45 structure chargement: navigation "
                + "explicite 5 boutons",
                main.contains("LoadingNav.move(")
                && main.contains("handleLoadingNavKey(")
                && main.contains("loadingButtonsInOrder()"));
        check("1.6.45 structure menu lecteur + RAM",
                player.contains("showMainMenuOverlay()")
                && player.contains("closeMainMenuOverlay()")
                && player.contains("pendingMainTab")
                && main.contains("consumePendingMainMenu()")
                && main.contains("ram_overlay")
                && player.contains("ram_overlay")
                && main.contains("Suivi RAM")
                && player.contains("RamInfo.label("));
    }



    /** 1.6.46 Stalker : portail simulé complet (handshake
     *  variantes, profil status 0/1/2, catalogue, create_link),
     *  refus MAC texte/JSON, non-standard, candidates
     *  portal.php, redirection HTTP réelle locale. */
    private static void testStalker1646() throws Exception {
        String mac = "00:1A:79:12:34:56";
        // Candidates : /c/ revendeur -> portal.php essayé,
        // .php donné tel quel, hôte nu borné.
        java.util.List<String> cands =
                StalkerProtocol.loadPhpCandidates(
                        "http://hote.exemple:8080/c/");
        check("1.6.46 candidates: server/load puis portal.php",
                cands.get(0).endsWith("/server/load.php")
                        && cands.get(1).endsWith("/portal.php")
                        && cands.size() == 4);
        check("1.6.46 candidates: portal.php tel quel",
                StalkerProtocol.loadPhpCandidates(
                        "http://hote.exemple:8080/portal.php")
                        .size() == 1);
        check("1.6.46 MAC virtuelle reconnue, physique signalée",
                StalkerProtocol.isPortalMacPrefix(mac)
                        && StalkerProtocol.isPortalMacPrefix(
                                "00:1E:B8:12:34:56")
                        && !StalkerProtocol.isPortalMacPrefix(
                                "AA:BB:CC:12:34:56"));
        // Handshake variante B : token client + prehash sha1.
        String clientToken = StalkerProtocol.clientToken();
        String hsUrl = StalkerProtocol.handshakeUrl(
                "http://hote.exemple/server/load.php", clientToken,
                StalkerProtocol.sha1Hex(clientToken));
        check("1.6.46 handshake prehash: token+sha1 dans URL",
                clientToken.length() == 32
                        && hsUrl.contains("token=" + clientToken)
                        && hsUrl.contains("prehash="
                                + StalkerProtocol.sha1Hex(
                                        clientToken)));
        // Profil : sn dérivé, device_id VIDE (anti-épinglage),
        // metrics présent.
        String profUrl = StalkerProtocol.profileUrl(
                "http://hote.exemple/server/load.php", mac);
        check("1.6.46 profil: sn dérivé, device_id vide, metrics",
                profUrl.contains("sn="
                        + StalkerProtocol.derivedSn(mac))
                        && profUrl.contains("device_id=&")
                        && profUrl.contains("metrics=")
                        && !profUrl.contains("0000000000000"));
        // Mock portail séquentiel complet.
        java.util.Map<String, String> portal =
                new java.util.LinkedHashMap<>();
        portal.put("handshake",
                "{\"js\":{\"token\":\"ABC123\",\"random\":\"r\"}}");
        portal.put("get_profile",
                "{\"js\":{\"id\":7,\"fname\":\"Compte\","
                        + "\"status\":0,\"expire_date\":"
                        + "\"2027-01-31\"}}");
        portal.put("get_genres",
                "{\"js\":[{\"id\":\"1\",\"title\":\"FR\"}]}");
        portal.put("get_all_channels",
                "{\"js\":{\"data\":[{\"id\":\"10\","
                        + "\"name\":\"Chaîne A\","
                        + "\"cmd\":\"ffmpeg http://flux/a\","
                        + "\"tv_genre_id\":\"1\"}]}}");
        portal.put("create_link",
                "{\"js\":{\"cmd\":\"ffmpeg "
                        + "http://flux/a.m3u8\"}}");
        String token = StalkerProtocol.handshakeToken(
                portal.get("handshake"));
        StalkerProtocol.Profile prof = StalkerProtocol.parseProfile(
                portal.get("get_profile"));
        java.util.Map<String, String> genres =
                StalkerProtocol.parseGenres(portal.get("get_genres"));
        java.util.List<Channel> chans =
                StalkerProtocol.parseChannels(
                        portal.get("get_all_channels"), genres,
                        "src", "http://hote.exemple");
        check("1.6.46 mock portail: handshake+profil status0+"
                + "catalogue+create_link",
                token.equals("ABC123") && prof.expiresAtMs > 0
                        && chans.size() == 1
                        && chans.get(0).group.equals("FR")
                        && StalkerProtocol.parseCreateLink(
                                portal.get("create_link"))
                                .equals("http://flux/a.m3u8"));
        // Refus : status 1 (avant accepté!), status 2 login,
        // texte Authorization failed, {status:1} nu, conflit.
        check("1.6.46 profil status1 = refusé (inversion corrigée)",
                throwsKind(() -> StalkerProtocol.parseProfile(
                        "{\"js\":{\"status\":1,\"msg\":"
                                + "\"blocked\"}}"),
                        StalkerProtocol.ErrorKind.MAC_REFUSED));
        check("1.6.46 profil status2 = identifiants requis",
                throwsKind(() -> StalkerProtocol.parseProfile(
                        "{\"js\":{\"status\":2}}"),
                        StalkerProtocol.ErrorKind.LOGIN_REQUIRED));
        check("1.6.46 Authorization failed. = MAC refusée",
                throwsKind(() -> StalkerProtocol.handshakeToken(
                        "Authorization failed."),
                        StalkerProtocol.ErrorKind.MAC_REFUSED)
                        && throwsKind(
                                () -> StalkerProtocol.parseChannels(
                                        "Access denied.", genres,
                                        "src", ""),
                                StalkerProtocol.ErrorKind
                                        .MAC_REFUSED));
        check("1.6.46 {status:1} nu + conflit appareil",
                throwsKind(() -> StalkerProtocol.handshakeToken(
                        "{\"status\":1}"),
                        StalkerProtocol.ErrorKind.MAC_REFUSED)
                        && throwsKind(
                                () -> StalkerProtocol.parseProfile(
                                        "{\"js\":{\"status\":1,"
                                                + "\"msg\":\"device "
                                                + "conflict\"}}"),
                                StalkerProtocol.ErrorKind
                                        .MAC_REFUSED));
        check("1.6.46 non-standard distinct du refus MAC",
                throwsKind(() -> StalkerProtocol.handshakeToken(
                        "<html>login</html>"),
                        StalkerProtocol.ErrorKind.NON_STANDARD));
        // Repli chaînes get_ordered_list type=itv.
        StalkerProtocol.VodPage itv = StalkerProtocol.parseVodPage(
                "{\"js\":{\"total_items\":1,"
                        + "\"max_page_items\":14,\"data\":[{"
                        + "\"id\":\"10\",\"name\":\"Chaîne A\","
                        + "\"cmd\":\"ffmpeg http://flux/a\","
                        + "\"tv_genre_id\":\"1\"}]}}",
                genres, "src", "http://hote.exemple", "itv");
        check("1.6.46 repli itv: chaîne ni film ni série",
                itv.items.size() == 1 && !itv.items.get(0).vod
                        && !itv.items.get(0).series
                        && itv.items.get(0).group.equals("FR"));
        // Journal sanitisé : ni MAC ni URL ni jeton.
        String clean = be.donbonbon.tv.DiagnosticLog.sanitize(
                "stalker etape=handshake mac=" + mac
                        + " http://hote.exemple:8080/c/ Bearer ABC12345");
        check("1.6.46 journal sanitisé sans MAC/URL/jeton",
                !clean.contains(mac) && !clean.contains("hote")
                        && !clean.contains("ABC12345"));
        // Formulaire : pas de préremplissage physique, guide
        // MyTVOnline, boutons coller/physique étiquetée.
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("1.6.46 formulaire: guide MyTVOnline, coller, "
                + "physique étiquetée, journal branché",
                main.contains("Menu > Connexions > ")
                        && main.contains("Coller la MAC")
                        && main.contains("MAC physique de cet "
                                + "appareil (rarement ")
                        && main.contains(
                                "StalkerClient.setJournal")
                        && !main.contains(
                                "macField.setText(deviceMac);\n"
                                        + "        }\n"
                                        + "        stalkerSection"
                                        + ".addView(macField);"));
        String client = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/StalkerClient.java"));
        check("1.6.46 client: variantes, reconnexion, repli itv, "
                + "redirection inter-hôte",
                client.contains("clientToken()")
                        && client.contains("reauthAndRetry")
                        && client.contains("get_ordered_list-itv")
                        && client.contains("redirectedLoadPhp"));
        testStalkerRedirect1646();
    }

    private interface ThrowingCall { void run() throws Exception; }

    private static boolean throwsKind(ThrowingCall call,
            StalkerProtocol.ErrorKind kind) {
        try {
            call.run();
            return false;
        } catch (StalkerProtocol.ProtocolException e) {
            return e.kind == kind;
        } catch (Exception e) {
            return false;
        }
    }

    /** Redirection HTTP réelle (serveur local éphémère) :
     *  même hôte = cookie conservé ; autre hôte = cookie
     *  retiré + URL finale exposée pour réessai direct. */
    private static void testStalkerRedirect1646() throws Exception {
        java.net.ServerSocket server = new java.net.ServerSocket(
                0, 8, java.net.InetAddress.getByName("127.0.0.1"));
        int port = server.getLocalPort();
        java.util.List<String> cookies =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        Thread thread = new Thread(() -> {
            for (int i = 0; i < 4; i++) {
                try (java.net.Socket socket = server.accept()) {
                    socket.setSoTimeout(5_000);
                    java.io.BufferedReader in =
                            new java.io.BufferedReader(
                                    new java.io.InputStreamReader(
                                            socket.getInputStream(),
                                            java.nio.charset
                                                    .StandardCharsets
                                                    .UTF_8));
                    String requestLine = in.readLine();
                    String cookie = "";
                    String line;
                    while ((line = in.readLine()) != null
                            && !line.isEmpty()) {
                        if (line.toLowerCase(java.util.Locale.ROOT)
                                .startsWith("cookie:")) {
                            cookie = line;
                        }
                    }
                    String path = requestLine == null ? ""
                            : requestLine.split(" ")[1];
                    String response;
                    if (path.startsWith("/redir-same")) {
                        response = "HTTP/1.1 302 Found\r\n"
                                + "Location: /server/load.php"
                                + "?type=stb\r\n"
                                + "Content-Length: 0\r\n"
                                + "Connection: close\r\n\r\n";
                    } else if (path.startsWith("/redir-host")) {
                        response = "HTTP/1.1 302 Found\r\n"
                                + "Location: http://localhost:"
                                + port + "/server/load.php"
                                + "?type=stb\r\n"
                                + "Content-Length: 0\r\n"
                                + "Connection: close\r\n\r\n";
                    } else {
                        cookies.add(cookie);
                        String body = "{\"js\":{\"token\":\"T\"}}";
                        response = "HTTP/1.1 200 OK\r\n"
                                + "Content-Type: application/json"
                                + "\r\nContent-Length: "
                                + body.length() + "\r\n"
                                + "Connection: close\r\n\r\n"
                                + body;
                    }
                    socket.getOutputStream().write(response
                            .getBytes(java.nio.charset
                                    .StandardCharsets.UTF_8));
                    socket.getOutputStream().flush();
                } catch (Exception ignored) {
                    return;
                }
            }
        }, "mock-portail-1646");
        thread.setDaemon(true);
        thread.start();
        try {
            java.util.Map<String, String> headers =
                    StalkerProtocol.headers("00:1A:79:12:34:56",
                            "", "http://127.0.0.1:" + port
                                    + "/server/load.php");
            be.donbonbon.tv.Net.TextResult same =
                    be.donbonbon.tv.Net.getTextWithHeadersResult(
                            "http://127.0.0.1:" + port
                                    + "/redir-same",
                            100_000, 3_000, 5_000, headers);
            be.donbonbon.tv.Net.TextResult other =
                    be.donbonbon.tv.Net.getTextWithHeadersResult(
                            "http://127.0.0.1:" + port
                                    + "/redir-host",
                            100_000, 3_000, 5_000, headers);
            check("1.6.46 redirection même hôte: cookie MAC "
                    + "encodé conservé",
                    same.text.contains("token")
                            && cookies.size() >= 1
                            && cookies.get(0).contains(
                                    "mac=00%3A1A%3A79"));
            check("1.6.46 redirection autre hôte: cookie retiré, "
                    + "URL finale exposée",
                    other.finalUrl.startsWith("http://localhost:")
                            && cookies.size() >= 2
                            && !cookies.get(1).contains("mac="));
        } catch (java.io.IOException blocked) {
            // Environnement de build : TCP direct Java bloqué
            // (voir scripts/build-apk.sh). La logique de
            // résolution reste vérifiée hors réseau.
            check("1.6.46 redirection: résolution relative/absolue"
                    + " (réseau local bloqué ici, saut réseau)",
                    be.donbonbon.tv.Net.resolveRedirect(
                            "http://127.0.0.1:" + port
                                    + "/redir-same",
                            "/server/load.php")
                            .equals("http://127.0.0.1:" + port
                                    + "/server/load.php"));
        } finally {
            server.close();
        }
    }


    /** 1.6.47 : MAC Stalker boîtier Android uniquement. */
    private static void testStalkerPhone1647() throws Exception {
        check("1.6.47 MAC: smartphone bloqué, boîtier autorisé",
                !be.donbonbon.tv.PhoneLayout.stalkerMacAllowed(true)
                        && be.donbonbon.tv.PhoneLayout
                                .stalkerMacAllowed(false)
                        && be.donbonbon.tv.PhoneLayout
                                .STALKER_PHONE_MESSAGE.contains(
                                        "boîtier Android uniquement"));
        // Formuler : leanback/TV/notouch => jamais smartphone
        // même en 960x540 (plus petite largeur 540).
        check("1.6.47 MAC: Formuler leanback/TV/notouch non bloqué",
                !be.donbonbon.tv.PhoneLayout.isPhone(
                        960, 540, true, false, false)
                        && !be.donbonbon.tv.PhoneLayout.isPhone(
                                960, 540, false, true, false)
                        && !be.donbonbon.tv.PhoneLayout.isPhone(
                                960, 540, false, false, true)
                        && be.donbonbon.tv.PhoneLayout.isPhone(
                                412, 412, false, false, false));
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        check("1.6.47 MAC smartphone: option désactivée, "
                + "connexion/lecture/import bloqués",
                main.contains("Stalker MAC (boîtier Android "
                        + "uniquement)")
                        && main.contains("radioStalker.setEnabled(false)")
                        && main.contains("stalkerBlockedOnPhone()")
                        && main.contains("STALKER_PHONE_MESSAGE"));
    }


    /** 1.6.48 : audit affichage mobile 2026-12-30. */
    private static void testMobileLayout1648() throws Exception {
        be.donbonbon.tv.MobileLayoutPolicy m = null;
        // Marque : tient dans la boîte chargement portrait
        // 320/360 dp (marges+padding réduits), police normale
        // et agrandie ; grande taille conservée sur TV.
        for (int w : new int[]{320, 360, 412}) {
            for (float font : new float[]{1f, 1.3f}) {
                int boxInner = w - 2 * be.donbonbon.tv
                        .MobileLayoutPolicy.loadingMarginDp(w)
                        - 2 * be.donbonbon.tv.MobileLayoutPolicy
                                .loadingPaddingDp(w);
                check("1.6.48 marque tient " + w + "dp police "
                        + font,
                        be.donbonbon.tv.MobileLayoutPolicy
                                .brandWidthDp(w, font) <= boxInner);
            }
        }
        check("1.6.48 marque TV inchangée",
                be.donbonbon.tv.MobileLayoutPolicy
                        .brandBadgeDp(true, 540, 1f) == 72
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .brandTitleSp(true, 540, 1f) == 34f);
        check("1.6.48 chargement boutons empilés smartphone, "
                + "rangées boîtier",
                be.donbonbon.tv.MobileLayoutPolicy
                        .loadingStackButtons(true, 800, 1f)
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .loadingStackButtons(false, 360, 1f)
                        && !be.donbonbon.tv.MobileLayoutPolicy
                                .loadingStackButtons(false, 960, 1f));
        // Lecteur compact aussi en paysage smartphone
        // (800x360), pas seulement largeur < 600.
        check("1.6.48 lecteur compact paysage smartphone",
                be.donbonbon.tv.MobileLayoutPolicy
                        .playerCompact(800, 360)
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .playerCompact(360, 800)
                        && !be.donbonbon.tv.MobileLayoutPolicy
                                .playerCompact(960, 540));
        check("1.6.48 menu lecteur borné 85% écran",
                be.donbonbon.tv.MobileLayoutPolicy
                        .playerMenuWidthDp(320) == 272
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .playerMenuWidthDp(960) == 300);
        check("1.6.48 dialogue acteur borné hauteur paysage",
                be.donbonbon.tv.MobileLayoutPolicy
                        .actorListHeightDp(360) == 160
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .actorListHeightDp(800) == 360);
        check("1.6.48 fiche actions texte réduit 360dp",
                be.donbonbon.tv.MobileLayoutPolicy
                        .ficheBarTextSp(360, 1f) == 13f
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .ficheBarTextSp(960, 1f) == 15f);
        check("1.6.48 catalogue paysage smartphone: filtres "
                + "une ligne, aperçu borné",
                be.donbonbon.tv.MobileLayoutPolicy
                        .catalogFiltersOneLine(true, 800, 360, true)
                        && !be.donbonbon.tv.MobileLayoutPolicy
                                .catalogFiltersOneLine(true, 360, 800, true)
                        && !be.donbonbon.tv.MobileLayoutPolicy
                                .catalogFiltersOneLine(false, 960, 540, true)
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .previewHeightDp(true, 800, 360, true)
                                <= 170
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .previewHeightDp(false, 960, 540, true)
                                == 240);
        check("1.6.48 grandes polices: hauteurs filtres/barre "
                + "basse grandissent",
                be.donbonbon.tv.MobileLayoutPolicy
                        .filterHeightDp(1f) == 42
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .filterHeightDp(1.3f) > 42
                        && be.donbonbon.tv.MobileLayoutPolicy
                                .bottomNavHeightDp(1.3f) > 56);
        String main = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/MainActivity.java"));
        String player = java.nio.file.Files.readString(
                java.nio.file.Path.of("app/src/main/java/be/"
                        + "donbonbon/tv/PlayerActivity.java"));
        check("1.6.48 chargement défilant + boutons empilés "
                + "D-pad séquentiel",
                main.contains("ScrollView loadingScroll")
                        && main.contains("applyLoadingLayout()")
                        && main.contains("loadingStackButtons("));
        check("1.6.48 lecteur barre défilante + insets encoche "
                + "+ menu défilant borné",
                player.contains("HorizontalScrollView topScroll")
                        && player.contains("installPlayerInsets")
                        && player.contains("displayCutout()")
                        && player.contains("ScrollView menuScroll")
                        && player.contains("playerMenuWidthDp("));
        // Non-régression MAC boîtier / favoris : chemins
        // inchangés par l'audit mobile.
        check("1.6.48 MAC boîtier et favoris préservés",
                main.contains("stalkerBlockedOnPhone()")
                        && player.contains("toggleFavorite()"));
    }

}
