package be.donbonbon.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Grille EPG 2D chaînes × heures (1.6.42), logique pure.
 *
 * Fenêtrée/paginée pour boîtier 2 Go : une page de
 * {@link #ROWS_PER_PAGE} chaînes, une fenêtre de
 * {@link #WINDOW_MS} (4 h) découpée en créneaux de 30 min,
 * cellules bornées par rangée. On ne construit jamais la
 * grille complète du catalogue : seuls les programmes EPG
 * déjà chargés des chaînes de la page sont lus, aucun
 * réseau, aucune image. Le guide « maintenant/suivant »
 * existant et le guide 1 chaîne (catchup) sont conservés.
 */
public final class EpgGrid {

    private EpgGrid() {}

    public static final int ROWS_PER_PAGE = 12;
    public static final long WINDOW_MS = 4L * 3600_000L;
    public static final long SLOT_MS = 30L * 60_000L;
    public static final int MAX_CELLS_PER_ROW = 16;
    /** Décalage horaire navigable : -24 h .. +48 h par pas. */
    public static final int MIN_SHIFT_SLOTS = -48;
    public static final int MAX_SHIFT_SLOTS = 96;

    /**
     * Début de fenêtre : créneau de 30 min en cours moins
     * 30 min (le programme en cours reste visible à gauche),
     * plus le décalage demandé (borné).
     */
    public static long windowStartMs(long nowMs, int shiftSlots) {
        long floor = nowMs - Math.floorMod(nowMs, SLOT_MS);
        int shift = Math.max(MIN_SHIFT_SLOTS,
                Math.min(MAX_SHIFT_SLOTS, shiftSlots));
        return floor - SLOT_MS + shift * SLOT_MS;
    }

    public static int slotCount() {
        return (int) (WINDOW_MS / SLOT_MS);
    }

    /** Page bornée : [début, fin) dans le total de chaînes. */
    public static int[] pageWindow(int total, int page) {
        int safeTotal = Math.max(0, total);
        int maxPage = safeTotal == 0 ? 0
                : (safeTotal - 1) / ROWS_PER_PAGE;
        int safePage = Math.max(0, Math.min(maxPage, page));
        int start = safePage * ROWS_PER_PAGE;
        int end = Math.min(safeTotal, start + ROWS_PER_PAGE);
        return new int[]{start, end, safePage, maxPage};
    }

    /** Page contenant un index de chaîne (focus initial). */
    public static int pageOfIndex(int index) {
        return index <= 0 ? 0 : index / ROWS_PER_PAGE;
    }

    /** Une cellule programme, rognée à la fenêtre. */
    public static final class Cell {
        public final Epg.Programme programme;
        /** Début/fin rognés à la fenêtre (affichage). */
        public final long clipStartMs;
        public final long clipStopMs;

        Cell(Epg.Programme programme, long clipStartMs,
             long clipStopMs) {
            this.programme = programme;
            this.clipStartMs = clipStartMs;
            this.clipStopMs = clipStopMs;
        }

        /** Largeur proportionnelle, en minutes (bornée). */
        public int widthMinutes() {
            long minutes = (clipStopMs - clipStartMs) / 60_000L;
            return (int) Math.max(5L, Math.min(240L, minutes));
        }

        /** Décalage depuis le début de fenêtre, en minutes. */
        public int offsetMinutes(long windowStartMs) {
            long minutes = (clipStartMs - windowStartMs) / 60_000L;
            return (int) Math.max(0L, Math.min(240L, minutes));
        }
    }

    /**
     * Cellules d'une rangée : programmes chevauchant la
     * fenêtre, triés, rognés, bornés. Programme sans fin
     * connue : 30 min supposées (affichage seulement).
     * Trou dans le guide : aucune cellule inventée.
     */
    public static List<Cell> cells(List<Epg.Programme> programmes,
                                   long windowStartMs) {
        List<Cell> out = new ArrayList<>();
        if (programmes == null || programmes.isEmpty()) return out;
        long windowEndMs = windowStartMs + WINDOW_MS;
        List<Epg.Programme> sorted = new ArrayList<>(programmes);
        Collections.sort(sorted,
                (a, b) -> Long.compare(a.start, b.start));
        for (Epg.Programme p : sorted) {
            if (p == null || p.start <= 0) continue;
            long stop = p.stop > p.start ? p.stop : p.start + SLOT_MS;
            if (stop <= windowStartMs || p.start >= windowEndMs) {
                continue;
            }
            out.add(new Cell(p,
                    Math.max(p.start, windowStartMs),
                    Math.min(stop, windowEndMs)));
            if (out.size() >= MAX_CELLS_PER_ROW) break;
        }
        return out;
    }
}
