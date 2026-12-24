package space.appplayground.app;

/**
 * PB-291 v2.6.3: column rules for the Samsung Galaxy Z Fold 8 Ultra (pure JVM, unit tested).
 * Same rules as the web (style.css PB-291 block) so both clients look alike:
 *  - cover screen (folded, under 600dp, about 360-410dp): KPI grids use 2 columns and section
 *    cards stack in 1 column;
 *  - inner display (unfolded, 600dp or more, about 680-860dp): KPI grids use 4 columns.
 *    Exactly 2 KPIs use 2 columns, and exactly 3 or 6 use 3, so the rows stay balanced.
 *    Summary/section card rows use 2 equal columns;
 *  - a single item always takes the full width.
 * Every cell in a row has the same width and height, and a partial last row is padded with
 * invisible spacers so its boxes keep the same width.
 * Stock and the United Pay & Flights ledger keep their own v2.6.2 grids and do not use this.
 */
public final class FoldGrid {
    private FoldGrid() {}

    /** Inner display threshold (same as MainActivity.isWide). */
    public static final int WIDE_DP = 600;
    /** Shared gap between equal boxes (dp). */
    public static final int GAP_DP = 10;
    /** Uniform KPI box minimum height (dp). */
    public static final int KPI_MIN_DP = 92;
    /** KPI labels wrap to at most this many lines. */
    public static final int LABEL_LINES = 2;

    public static boolean isWide(int screenWidthDp) {
        return screenWidthDp >= WIDE_DP;
    }

    /** KPI grid columns for n KPIs. */
    public static int kpiCols(int n, boolean wide) {
        if (n <= 1) return 1;
        if (!wide) return 2;
        if (n == 2) return 2;
        if (n == 3 || n == 6) return 3;
        return 4;
    }

    /** Summary / section card rows: 2 equal columns unfolded, stacked when folded. */
    public static int sectionCols(int n, boolean wide) {
        if (n <= 1) return 1;
        return wide ? 2 : 1;
    }

    /** Small tiles (weather, etc.): 4 unfolded, 2 folded (balanced like KPIs). */
    public static int tileCols(int n, boolean wide) {
        return kpiCols(n, wide);
    }

    public static int rows(int n, int cols) {
        if (n <= 0) return 0;
        int c = Math.max(1, cols);
        return (n + c - 1) / c;
    }

    /** Invisible spacers needed in the last row so every box keeps the same width. */
    public static int spacers(int n, int cols) {
        int c = Math.max(1, cols);
        if (n <= 0) return 0;
        int r = n % c;
        return r == 0 ? 0 : c - r;
    }
}
