package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-275: Credit Card Max offers model (pure Java, no android.*). Mirrors the
 * web's offers-model.js exactly: offers_v2 "Rewards Offers Report" sections
 * (Pages/PDF layout) and legacy offers[] become flat rows that can be searched
 * (every word must match) and filtered (section, issuer, card, expiry window,
 * Quicken match, category, status, PB-292 shopped before) and sorted.
 */
public final class Offers {
    private Offers() {}

    public static final String V2 = "offers_v2";
    public static final String LEGACY = "offers";
    public static final String DEFAULT_SUBTITLE = "Cashback only · Amex, Bank of America & Citi";
    private static final long DAY = 86400000L;

    public static final class Section {
        public final String id, key, chip, title, extra, extraLabel, note;
        Section(String id, String key, String chip, String title, String extra, String extraLabel, String note) {
            this.id = id; this.key = key; this.chip = chip; this.title = title;
            this.extra = extra; this.extraLabel = extraLabel; this.note = note;
        }
    }

    /** Sections in exact PDF order (all_offers last, collapsible). */
    public static final List<Section> SECTIONS = Collections.unmodifiableList(Arrays.asList(
            new Section("utilities", "utilities_offers", "Utilities & Bills",
                    "Phone, internet, utilities & insurance first — Amex on top",
                    "already_pays", "Already pays (Quicken)", "utilities_note"),
            new Section("shop", "where_you_shop", "Where You Shop",
                    "Where you shop — fresh offers matched to prior Quicken history",
                    "prior_shopping", "Prior shopping (3y)", "where_you_shop_note"),
            new Section("expiring", "expiring_soon", "Expiring ≤7d",
                    "Other cashback offers expiring within 7 days — soonest first",
                    "activation", "Activation", null),
            new Section("alloffers", "all_offers", "All Offers",
                    "All Active Cashback Offers", null, null, null)));

    public static final List<String> V2_TOP = Arrays.asList("title", "as_of", "subtitle", "pull_note",
            "generated_note", "warning_note", "summary", "utilities_offers", "where_you_shop", "expiring_soon",
            "all_offers", "utilities_note", "where_you_shop_note", "redemptions_note", "source_footer",
            // PB-292: vendors shopped at previously (drives the "Shopped before" chip; never in "More").
            "shopped_merchants");
    public static final List<String> ROW_KNOWN = Arrays.asList("merchant", "cashback_offer", "cards", "expires",
            "already_pays", "prior_shopping", "activation", "amount", "category", "status", "quicken_note",
            "shopped_before");
    private static final String[][] LEGACY_MAP = {
            {"merchant", "merchant"}, {"description", "cashback_offer"}, {"card", "cards"},
            {"expiry", "expires"}, {"amount", "amount"}, {"category", "category"}, {"status", "status"}};
    private static final List<String> QUICKEN_KEYS = Arrays.asList("already_pays", "prior_shopping", "quicken_note");
    public static final List<String> MAIN_ISSUERS = Arrays.asList("Amex", "BofA", "Citi");

    public static Section section(String id) {
        for (Section s : SECTIONS) if (s.id.equals(id)) return s;
        return null;
    }

    public static boolean isV2(String type) { return V2.equals(type); }

    /** Text of a scalar JSON value ("" for null / objects / arrays). */
    public static String str(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        if (v instanceof String) return ((String) v).trim();
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 1e15) return String.valueOf((long) d);
            return String.valueOf(d);
        }
        if (v instanceof Boolean) return v.toString();
        return "";
    }

    // ---- dates ---------------------------------------------------------------
    private static final Pattern ISO = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})");
    private static final Pattern MDY_WORD = Pattern.compile("\\b([A-Za-z]{3,9})\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})\\b");
    private static final Pattern MDY_NUM = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})/(\\d{4})\\b");
    private static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};

    private static long utc(int y, int m0, int d) {
        java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"), Locale.US);
        c.clear();
        c.set(y, m0, 1);
        c.add(java.util.Calendar.DAY_OF_MONTH, d - 1);
        return c.getTimeInMillis();
    }

    /** UTC-midnight ms for "2026-12-31", "Dec 31, 2026", "12/31/2026"; null when not a date. */
    public static Long parseDay(Object v) {
        String s = str(v);
        if (s.isEmpty()) return null;
        Matcher m = ISO.matcher(s);
        if (m.find()) return utc(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)));
        m = MDY_WORD.matcher(s);
        if (m.find()) {
            String w = m.group(1).toLowerCase(Locale.ROOT);
            String k = w.length() >= 3 ? w.substring(0, 3) : w;
            for (int i = 0; i < 12; i++)
                if (MONTHS[i].equals(k))
                    return utc(Integer.parseInt(m.group(3)), i, Integer.parseInt(m.group(2)));
        }
        m = MDY_NUM.matcher(s);
        if (m.find()) return utc(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(1)) - 1, Integer.parseInt(m.group(2)));
        return null;
    }

    private static final Pattern NO_EXP = Pattern.compile("no expir|never|none|n/a|not listed|ongoing");

    public static boolean isNoExpiry(Object v) {
        String s = str(v).toLowerCase(Locale.ROOT);
        return s.isEmpty() || NO_EXP.matcher(s).find();
    }

    // ---- issuers / cards -----------------------------------------------------
    private static final Pattern AMEX = Pattern.compile("\\bamex\\b|american express");
    private static final Pattern BOFA = Pattern.compile("\\bbofa\\b|bank of america|\\bboa\\b");
    private static final Pattern CITI = Pattern.compile("\\bciti");

    public static String issuerOf(Object v) {
        String t = str(v).toLowerCase(Locale.ROOT);
        if (AMEX.matcher(t).find()) return "Amex";
        if (BOFA.matcher(t).find()) return "BofA";
        if (CITI.matcher(t).find()) return "Citi";
        return "";
    }

    public static final class CardRef {
        public final String issuer, card;
        CardRef(String issuer, String card) { this.issuer = issuer; this.card = card; }
    }

    private static final Pattern ISSUER_PREFIX = Pattern.compile("^(.+?)\\s*(?:--|—|–)\\s*(.+)$");

    /** "Citi -- Citi Custom Cash ••5416; Citi Strata ••5345" -> two Citi cards. */
    public static List<CardRef> splitCards(Object v) {
        List<CardRef> out = new ArrayList<>();
        String carry = "";
        for (String raw : str(v).split("\\s*[;\\n]\\s*")) {
            String part = raw.trim();
            if (part.isEmpty()) continue;
            Matcher m = ISSUER_PREFIX.matcher(part);
            String issuer, card;
            if (m.matches()) {
                issuer = issuerOf(m.group(1));
                if (issuer.isEmpty()) issuer = m.group(1).trim();
                card = m.group(2).trim();
            } else {
                issuer = issuerOf(part);
                if (issuer.isEmpty()) issuer = carry;
                card = part;
            }
            carry = issuer;
            boolean dup = false;
            for (CardRef c : out) if (c.card.equals(card)) { dup = true; break; }
            if (!dup) out.add(new CardRef(issuer, card));
        }
        return out;
    }

    // ---- value ---------------------------------------------------------------
    private static final Pattern V_BACK = Pattern.compile("\\(\\s*\\$\\s?([\\d,]+(?:\\.\\d+)?)\\s*back\\s*\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern V_EARN = Pattern.compile("\\bearn\\s+\\$\\s?([\\d,]+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern V_OFF = Pattern.compile("\\$\\s?([\\d,]+(?:\\.\\d+)?)\\s*(?:back|off|credit|statement credit)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern A_ONLY = Pattern.compile("^\\s*\\$?\\s?([\\d,]+(?:\\.\\d+)?)\\s*$");
    private static final Pattern A_DOLLAR = Pattern.compile("\\$\\s?([\\d,]+(?:\\.\\d+)?)");
    private static final Pattern PCT = Pattern.compile("([\\d.]+)\\s*%");

    private static Double num(String s) {
        try { return Double.parseDouble(s.replace(",", "")); } catch (Exception e) { return null; }
    }

    /** Comparable value in dollars: "$50 back" -> 50; "9%" -> 9 ($ per $100 spend); null = unparseable. */
    public static Double offerValue(Object offer, Object amount) {
        String s = str(offer);
        Matcher m = V_BACK.matcher(s);
        if (m.find()) return num(m.group(1));
        m = V_EARN.matcher(s);
        if (m.find()) return num(m.group(1));
        m = V_OFF.matcher(s);
        if (m.find()) return num(m.group(1));
        String a = str(amount);
        m = A_ONLY.matcher(a);
        if (m.find()) return num(m.group(1));
        m = A_DOLLAR.matcher(a);
        if (m.find()) return num(m.group(1));
        m = PCT.matcher(a);
        if (m.find()) { Double d = num(m.group(1)); if (d != null) return d; }
        m = PCT.matcher(s);
        if (m.find()) return num(m.group(1));
        return null;
    }

    private static final Pattern Q_NO = Pattern.compile("^(no|not\\b|none|n/a|unknown|unconfirmed|—|-|0\\b)");
    private static final Pattern Q_YES = Pattern.compile("^yes\\b|^y\\b|^\\d+\\s*[×x]|\\$\\s?\\d|matched|pays");

    /** Positive Quicken evidence: "Yes (prior mark)", "Yes*", "5× / $112". */
    public static boolean quickenYes(Object v) {
        String s = str(v).toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return false;
        if (Q_NO.matcher(s).find()) return false;
        return Q_YES.matcher(s).find();
    }

    // ---- rows ----------------------------------------------------------------
    public static final class Item {
        public String sec;
        public int order;
        public String merchant, offer, cards, expires, alreadyPays, priorShopping, activation,
                amount, category, status, quickenNote;
        public final Map<String, Object> more = new LinkedHashMap<>();
        public final List<String> cardList = new ArrayList<>();
        public final List<String> issuers = new ArrayList<>();
        public Long exp;
        public boolean noExpiry, hasQuicken, quickenYes;
        /** PB-292: row.shopped_before == true, or the merchant matches the report's shopped_merchants. */
        public boolean shopped;
        public Double value;
        public String hay;
        /** PB-375: first "<number>%" in the offer (Top % Off); null = no % rate. */
        public Double pct;
        /** PB-375: absent from every section of the previous offers_v2 report (Newest Added). */
        public boolean newest;
        /** PB-375: one distinct offer = one All Active row (merchant + offer + sorted cards + expiry). */
        public String distinct = "";

        public String field(String key) {
            switch (key) {
                case "already_pays": return alreadyPays;
                case "prior_shopping": return priorShopping;
                case "activation": return activation;
                case "amount": return amount;
                case "category": return category;
                case "status": return status;
                case "quicken_note": return quickenNote;
                case "merchant": return merchant;
                case "cashback_offer": return offer;
                case "cards": return cards;
                case "expires": return expires;
                default: return "";
            }
        }
    }

    private static Item rowOf(JSONObject src, String sec, int order, boolean legacy, ShoppedMatcher match) {
        JSONObject r = new JSONObject();
        Iterator<String> it = src.keys();
        while (it.hasNext()) {
            String k = it.next();
            String nk = k;
            if (legacy) for (String[] p : LEGACY_MAP) if (p[0].equals(k)) { nk = p[1]; break; }
            try { r.put(nk, src.opt(k)); } catch (Exception ignored) {}
        }
        Item i = new Item();
        i.sec = sec;
        i.order = order;
        Iterator<String> keys = r.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            Object v = r.opt(k);
            if (ROW_KNOWN.contains(k) || v == null || v == JSONObject.NULL || "".equals(v)) continue;
            i.more.put(k, v);
        }
        i.merchant = str(r.opt("merchant"));
        i.offer = str(r.opt("cashback_offer"));
        i.cards = str(r.opt("cards"));
        i.expires = str(r.opt("expires"));
        i.alreadyPays = str(r.opt("already_pays"));
        i.priorShopping = str(r.opt("prior_shopping"));
        i.activation = str(r.opt("activation"));
        i.amount = str(r.opt("amount"));
        i.category = str(r.opt("category"));
        i.status = str(r.opt("status"));
        i.quickenNote = str(r.opt("quicken_note"));
        Set<String> iss = new LinkedHashSet<>();
        for (CardRef c : splitCards(i.cards)) {
            i.cardList.add(c.card);
            if (!c.issuer.isEmpty()) iss.add(c.issuer);
        }
        i.issuers.addAll(iss);
        if (i.issuers.isEmpty()) {
            String x = issuerOf(i.cards);
            if (!x.isEmpty()) i.issuers.add(x);
        }
        i.exp = parseDay(i.expires);
        i.noExpiry = i.exp == null && isNoExpiry(i.expires);
        i.value = offerValue(i.offer, r.opt("amount"));
        List<String> q = new ArrayList<>();
        for (String k : QUICKEN_KEYS) { String v = str(r.opt(k)); if (!v.isEmpty()) q.add(v); }
        i.hasQuicken = !q.isEmpty();
        for (String v : q) if (quickenYes(v)) { i.quickenYes = true; break; }
        Section s = section(sec);
        StringBuilder h = new StringBuilder();
        String sep = " \u0001 ";
        h.append(i.merchant).append(sep).append(i.offer).append(sep).append(i.cards).append(sep)
                .append(String.join(" ", i.issuers)).append(sep)
                .append(i.issuers.contains("BofA") ? "bank of america" : "").append(sep)
                .append(i.issuers.contains("Amex") ? "american express" : "").append(sep)
                .append(s != null ? s.chip : "").append(sep)
                .append(i.expires).append(sep).append(i.category).append(sep).append(i.status).append(sep)
                .append(i.amount);
        for (String v : q) h.append(sep).append(v);
        h.append(sep).append(i.activation);
        i.shopped = isShoppedBefore(r, match);
        h.append(sep).append(i.shopped ? "shopped before" : "");
        for (Object v : i.more.values()) h.append(sep).append(v instanceof String ? (String) v : String.valueOf(v));
        i.hay = h.toString().toLowerCase(Locale.ROOT);
        i.pct = offerPct(r.opt("cashback_offer"));
        i.distinct = distinctKey(i);
        return i;
    }

    /** Flat rows. offers_v2 -> its 4 sections in PDF order; anything else -> legacy offers[]. */
    public static List<Item> items(JSONObject data, String type) {
        return items(data, type, null);
    }

    /** PB-375: as items(data, type); prevKeys = previousKeys(previous offers_v2 report) marks rows
     *  absent from it as newest (offers_v2 only; null / empty marks nothing). */
    public static List<Item> items(JSONObject data, String type, Set<String> prevKeys) {
        List<Item> out = new ArrayList<>();
        if (data == null) return out;
        int order = 0;
        ShoppedMatcher match = new ShoppedMatcher(data.optJSONArray("shopped_merchants"));
        if (isV2(type)) {
            for (Section s : SECTIONS) {
                JSONArray a = data.optJSONArray(s.key);
                if (a == null) continue;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null) out.add(rowOf(o, s.id, order++, false, match));
                }
            }
            if (prevKeys != null && !prevKeys.isEmpty())
                for (Item it : out) it.newest = !prevKeys.contains(diffKey(it.merchant, it.offer));
        } else {
            JSONArray a = data.optJSONArray("offers");
            if (a != null)
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null) out.add(rowOf(o, "legacy", order++, true, match));
                }
        }
        return out;
    }

    /** Reference day: data.as_of when parseable, else today ("YYYY-MM-DD"), else the device date. */
    public static long refDay(JSONObject data, String today) {
        Long a = data != null ? parseDay(data.opt("as_of")) : null;
        if (a != null) return a;
        Long t = parseDay(today);
        if (t != null) return t;
        java.util.Calendar c = java.util.Calendar.getInstance();
        return utc(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH));
    }

    public static Integer daysLeft(Item i, long ref) {
        if (i.exp == null) return null;
        return (int) Math.round((i.exp - ref) / (double) DAY);
    }

    // ---- filters ---------------------------------------------------------------
    public static final class Filter {
        public String q = "", sec = "", issuer = "", card = "", exp = "", sort = "", category = "", status = "";
        public boolean quicken = false;
        /** PB-292: only rows the owner shopped at previously. */
        public boolean shopped = false;
        /** PB-375 quick filters: Newest Added, Top % Off. */
        public boolean newest = false, toppct = false;

        public boolean active() {
            return !q.isEmpty() || !sec.isEmpty() || !issuer.isEmpty() || !card.isEmpty() || !exp.isEmpty()
                    || !sort.isEmpty() || !category.isEmpty() || !status.isEmpty() || quicken || shopped
                    || newest || toppct;
        }

        public void reset() {
            q = sec = issuer = card = exp = sort = category = status = "";
            quicken = false;
            shopped = false;
            newest = false;
            toppct = false;
        }
    }

    /** AND of every filter; search is case-insensitive and every word must match. */
    public static List<Item> filter(List<Item> items, Filter f, long ref) {
        String[] words = f.q == null ? new String[0] : f.q.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Item> out = new ArrayList<>();
        for (Item it : items) {
            if (!f.sec.isEmpty() && !f.sec.equals(it.sec)) continue;
            if (!f.issuer.isEmpty()) {
                if ("Other".equals(f.issuer)) {
                    boolean main = false;
                    for (String i : it.issuers) if (MAIN_ISSUERS.contains(i)) { main = true; break; }
                    if (main) continue;
                } else if (!it.issuers.contains(f.issuer)) continue;
            }
            if (!f.card.isEmpty() && !it.cardList.contains(f.card)) continue;
            if (!f.exp.isEmpty()) {
                if ("none".equals(f.exp)) {
                    if (!it.noExpiry) continue;
                } else {
                    Integer d = daysLeft(it, ref);
                    int max;
                    try { max = Integer.parseInt(f.exp); } catch (Exception e) { max = Integer.MAX_VALUE; }
                    if (d == null || d < 0 || d > max) continue;
                }
            }
            if (f.quicken && !it.quickenYes) continue;
            if (f.shopped && !it.shopped) continue;
            if (!f.category.isEmpty() && !f.category.equals(it.category)) continue;
            if (!f.status.isEmpty() && !f.status.equals(it.status)) continue;
            if (f.newest && !it.newest) continue;
            if (f.toppct && it.pct == null) continue;
            boolean all = true;
            for (String w : words) if (!w.isEmpty() && !it.hay.contains(w)) { all = false; break; }
            if (!all) continue;
            out.add(it);
        }
        if (f.toppct) Collections.sort(out, TOP_PCT);
        else sort(out, f.sort);
        return out;
    }

    /** PB-375 Top % Off order: rate desc -> soonest expiry (no expiry last) -> PDF order. */
    public static final Comparator<Item> TOP_PCT = (x, y) -> {
        double a = x.pct == null ? Double.NEGATIVE_INFINITY : x.pct, b = y.pct == null ? Double.NEGATIVE_INFINITY : y.pct;
        int r = Double.compare(b, a);
        if (r != 0) return r;
        long ea = x.exp == null ? Long.MAX_VALUE : x.exp, eb = y.exp == null ? Long.MAX_VALUE : y.exp;
        r = Long.compare(ea, eb);
        return r != 0 ? r : Integer.compare(x.order, y.order);
    };

    public static void sort(List<Item> list, String sort) {
        Comparator<Item> byOrder = (x, y) -> Integer.compare(x.order, y.order);
        Comparator<Item> c;
        if ("soon".equals(sort)) {
            c = (x, y) -> {
                long a = x.exp == null ? Long.MAX_VALUE : x.exp, b = y.exp == null ? Long.MAX_VALUE : y.exp;
                int r = Long.compare(a, b);
                return r != 0 ? r : byOrder.compare(x, y);
            };
        } else if ("value".equals(sort)) {
            c = (x, y) -> {
                double a = x.value == null ? Double.NEGATIVE_INFINITY : x.value, b = y.value == null ? Double.NEGATIVE_INFINITY : y.value;
                int r = Double.compare(b, a);
                return r != 0 ? r : byOrder.compare(x, y);
            };
        } else if ("az".equals(sort)) {
            c = (x, y) -> {
                int r = x.merchant.compareToIgnoreCase(y.merchant);
                return r != 0 ? r : byOrder.compare(x, y);
            };
        } else c = byOrder;
        Collections.sort(list, c);
    }

    // ---- facets / KPIs -----------------------------------------------------------
    public static final class Facets {
        public final List<String> sections = new ArrayList<>();
        public final List<String> issuers = new ArrayList<>();
        public boolean other, quicken, noExpiry;
        /** PB-292: shopped-before rows across all sections (before filters); chip shown when hasShopped. */
        public int shopped;
        public boolean hasShopped;
        public final List<String> cards = new ArrayList<>();
        public final List<String> categories = new ArrayList<>();
        public final List<String> statuses = new ArrayList<>();
        /** PB-375: report-level totals for the two quick filters; canNewest = an earlier report to compare. */
        public int newestRows, newestOffers, pctRows, pctOffers;
        public boolean canNewest;
    }

    public static Facets facets(List<Item> items) {
        return facets(items, null);
    }

    /** PB-292: as facets(items) plus hasShopped = hasShoppedHistory(data) || any row shopped. */
    public static Facets facets(List<Item> items, JSONObject data) {
        return facets(items, data, null);
    }

    /** PB-375: prevKeys as passed to items(...) (canNewest = an earlier report to compare). */
    public static Facets facets(List<Item> items, JSONObject data, Set<String> prevKeys) {
        Facets f = new Facets();
        List<Item> newL = new ArrayList<>(), pctL = new ArrayList<>();
        boolean v2rows = false;
        for (Item i : items) {
            if (i.newest) newL.add(i);
            if (i.pct != null) pctL.add(i);
            if (!"legacy".equals(i.sec)) v2rows = true;
        }
        f.newestRows = newL.size();
        f.newestOffers = distinctCount(newL);
        f.pctRows = pctL.size();
        f.pctOffers = distinctCount(pctL);
        f.canNewest = prevKeys != null && !prevKeys.isEmpty() && v2rows;
        f.hasShopped = hasShoppedHistory(data);
        Set<String> secs = new LinkedHashSet<>(), iss = new LinkedHashSet<>();
        TreeSet<String> cards = new TreeSet<>(String.CASE_INSENSITIVE_ORDER),
                cats = new TreeSet<>(String.CASE_INSENSITIVE_ORDER), sts = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Item i : items) {
            secs.add(i.sec);
            iss.addAll(i.issuers);
            boolean main = false;
            for (String x : i.issuers) if (MAIN_ISSUERS.contains(x)) { main = true; break; }
            if (!main) f.other = true;
            for (String c : i.cardList) if (!c.isEmpty()) cards.add(c);
            if (!i.category.isEmpty()) cats.add(i.category);
            if (!i.status.isEmpty()) sts.add(i.status);
            if (i.hasQuicken) f.quicken = true;
            if (i.noExpiry) f.noExpiry = true;
            if (i.shopped) { f.shopped++; f.hasShopped = true; }
        }
        for (Section s : SECTIONS) if (secs.contains(s.id)) f.sections.add(s.id);
        for (String i : MAIN_ISSUERS) if (iss.contains(i)) f.issuers.add(i);
        f.cards.addAll(cards);
        f.categories.addAll(cats);
        f.statuses.addAll(sts);
        return f;
    }

    /** Legacy KPI tiles: {total, distinct merchants, distinct cards, expiring within 7 days}. */
    public static int[] legacyKpis(List<Item> items, long ref) {
        Set<String> m = new java.util.HashSet<>(), c = new java.util.HashSet<>();
        int exp = 0;
        for (Item i : items) {
            if (!i.merchant.isEmpty()) m.add(i.merchant.toLowerCase(Locale.ROOT));
            c.addAll(i.cardList);
            Integer d = daysLeft(i, ref);
            if (d != null && d >= 0 && d <= 7) exp++;
        }
        return new int[]{items.size(), m.size(), c.size(), exp};
    }

    /** Columns for a section (or for all_offers / legacy: only the optional columns present). */
    public static List<String[]> columns(List<Item> rows, Section s) {
        List<String[]> cols = new ArrayList<>();
        cols.add(new String[]{"merchant", "Merchant"});
        cols.add(new String[]{"cashback_offer", "Cashback offer"});
        cols.add(new String[]{"cards", "Card(s)"});
        cols.add(new String[]{"expires", "Expires"});
        if (s != null && s.extra != null) {
            cols.add(new String[]{s.extra, s.extraLabel});
            return cols;
        }
        String[][] opt = {{"amount", "Amount"}, {"category", "Category"}, {"status", "Status"}, {"quicken_note", "Quicken"}};
        for (String[] o : opt) {
            for (Item i : rows) if (!i.field(o[0]).isEmpty()) { cols.add(o); break; }
        }
        return cols;
    }

    /** Count badge text. */
    public static String showing(int shown, int total) {
        return "Showing " + String.format(Locale.US, "%,d", shown) + " of " + String.format(Locale.US, "%,d", total);
    }

    // ---- PB-292: "Shopped before" merchant matching ---------------------------------
    // Mirrors offers-model.js (normalizeMerchant, merchantVariants, merchantsMatch,
    // shoppedMatcher, isShoppedBefore, hasShoppedHistory); keep the rules identical.
    // Regexes avoid \s, \b and \p{..} so the JVM and Android's ICU engine behave
    // exactly like the JS (u-flag) version: whitespace is the JS \s set, word
    // boundaries are ASCII [A-Za-z0-9_], and letters/numbers are tested per code
    // point with Character categories (JS \p{L} / \p{N}).

    /** JS \s (ECMAScript WhiteSpace + LineTerminator). */
    private static final String WS = "[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]";
    private static final String NOT_WORD_BEFORE = "(?<![A-Za-z0-9_])", NOT_WORD_AFTER = "(?![A-Za-z0-9_])";
    /** Leading card-processor prefixes on statement descriptors. */
    private static final Pattern PROC_PREFIX = Pattern.compile("^(?:tst" + WS + "*\\*|sq" + WS + "*\\*|sp" + WS + "+|py" + WS
            + "*\\*|paypal" + WS + "*\\*|aplpay" + WS + "*|gglpay" + WS + "*|ctlp" + WS + "*\\*)" + WS + "*");
    private static final Pattern APOS = Pattern.compile("['\\u2018\\u2019\\u02BC`]");
    private static final Pattern WWW = Pattern.compile(NOT_WORD_BEFORE + "www\\.");
    private static final Pattern TLD = Pattern.compile("\\.(?:com|net|org|co)" + NOT_WORD_AFTER);
    /** JS /^(.+?)\s+[-–—|]\s+/ ('.' = anything but a JS line terminator). */
    private static final Pattern DESCRIPTOR = Pattern.compile("^([^\\n\\r\\u2028\\u2029]+?)" + WS + "+[-\\u2013\\u2014|]" + WS + "+");
    private static final Set<String> CO_SUFFIX = new java.util.HashSet<>(Arrays.asList("inc", "llc", "corp", "corporation", "ltd", "co"));

    /** Single words too generic to match as a word-prefix (exact still matches). Same list as the web. */
    public static final Set<String> SHOPPED_STOP = Collections.unmodifiableSet(new java.util.HashSet<>(Arrays.asList((
            "american united coffee fresh grand north family avant eleven lucky lotus pilot tommy gift card "
                    + "accessories nails worldwide broadway coach target liberty express premier national central metro "
                    + "city park royal golden super best first new old great big little green blue red black white silver "
                    + "star sun happy prime plus smart quick easy modern urban classic original market kitchen pizza burger "
                    + "sushi taco grill cafe bakery diner bistro lounge hotel inn spa salon fitness pharmacy gas shell mobile "
                    + "direct online shop store club group global international america texas chicago austin denver york "
                    + "jersey microsoft disney delta madison").split(" "))));

    /** Known aliases plain normalization misses (exact normalized, both ways). */
    private static final String[][] SHOPPED_ALIASES = {
            {"pandora jewelry", "pandora"}, {"fedex office", "fedex"}, {"marshall", "marshalls"},
            {"sixt rent a car", "sixt"}, {"sixt car subscription", "sixt"},
            {"turbotax", "intuit"}, {"turbotax", "intuit turbotax"}};
    private static final Map<String, Set<String>> SHOPPED_ALIAS = new java.util.HashMap<>();
    static {
        for (String[] p : SHOPPED_ALIASES)
            for (String[] xy : new String[][]{{p[0], p[1]}, {p[1], p[0]}}) {
                String k = normalizeMerchant(xy[0]);
                Set<String> set = SHOPPED_ALIAS.get(k);
                if (set == null) SHOPPED_ALIAS.put(k, set = new LinkedHashSet<>());
                set.add(normalizeMerchant(xy[1]));
            }
    }

    private static boolean isJsWs(char c) {
        return c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r' || c == ' ' || c == '\u00A0'
                || c == '\u1680' || (c >= '\u2000' && c <= '\u200A') || c == '\u2028' || c == '\u2029'
                || c == '\u202F' || c == '\u205F' || c == '\u3000' || c == '\uFEFF';
    }

    /** JS String.prototype.trim(). */
    static String jsTrim(String s) {
        int a = 0, b = s.length();
        while (a < b && isJsWs(s.charAt(a))) a++;
        while (b > a && isJsWs(s.charAt(b - 1))) b--;
        return s.substring(a, b);
    }

    /** JS \p{L} | \p{N} for one code point. */
    private static boolean letterOrNumber(int cp) {
        if (Character.isLetter(cp)) return true;
        int t = Character.getType(cp);
        return t == Character.DECIMAL_DIGIT_NUMBER || t == Character.LETTER_NUMBER || t == Character.OTHER_NUMBER;
    }

    /** Text of a merchant name for the matcher (JS str(): strings trimmed, numbers/booleans as text). */
    private static String mstr(Object v) {
        if (v instanceof String) return jsTrim((String) v);
        return str(v);
    }

    /** "TST* Joe's Pizza, Inc." -> "joes pizza"; "APLPAY WWW.AMAZON.COM" -> "amazon"; "Ｃｈｅｗｙ" -> "chewy". */
    public static String normalizeMerchant(Object name) {
        String s = java.text.Normalizer.normalize(mstr(name), java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        s = jsTrim(APOS.matcher(s).replaceAll("").replace("&", " and "));
        for (int i = 0; i < 2; i++) {
            Matcher m = PROC_PREFIX.matcher(s);
            if (!m.find()) break;
            s = s.substring(m.end());
        }
        s = WWW.matcher(s).replaceAll(" ");
        s = TLD.matcher(s).replaceAll(" ");
        // [^\p{L}\p{N}]+ -> " " (per code point, like the JS u-flag regex)
        StringBuilder b = new StringBuilder(s.length());
        boolean gap = false;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (letterOrNumber(cp)) {
                if (gap && b.length() > 0) b.append(' ');
                gap = false;
                b.appendCodePoint(cp);
            } else gap = true;
        }
        List<String> t = new ArrayList<>(Arrays.asList(b.toString().split(" ")));
        t.removeIf(String::isEmpty);
        while (t.size() > 1 && CO_SUFFIX.contains(t.get(t.size() - 1))) t.remove(t.size() - 1);
        return String.join(" ", t);
    }

    /** Normalized variants of an offer merchant: the full name and the part before the first " - ", " – ", " — " or " | ". */
    public static List<String> merchantVariants(Object name) {
        String raw = mstr(name);
        Set<String> out = new LinkedHashSet<>();
        out.add(normalizeMerchant(raw));
        Matcher m = DESCRIPTOR.matcher(raw);
        if (m.find()) out.add(normalizeMerchant(m.group(1)));
        out.remove("");
        return new ArrayList<>(out);
    }

    private static String compact(String s) { return s.replace(" ", ""); }

    /** True when a (shorter token list) is the leading words of b and is specific enough to count. */
    private static boolean prefixOk(String[] a, String[] b) {
        if (a.length >= b.length) return false;
        for (int i = 0; i < a.length; i++) if (!a[i].equals(b[i])) return false;
        if (compact(String.join(" ", a)).length() < 5) return false;
        return !(a.length == 1 && SHOPPED_STOP.contains(a[0]));
    }

    private static boolean aliasHas(String o, String h) {
        Set<String> a = SHOPPED_ALIAS.get(o);
        return a != null && a.contains(h);
    }

    /** Pairwise rule (both sides already normalized). */
    public static boolean merchantsMatch(String offerNorm, String historyNorm) {
        String o = offerNorm == null ? "" : offerNorm, h = historyNorm == null ? "" : historyNorm;
        if (o.isEmpty() || h.isEmpty()) return false;
        if (o.equals(h) || aliasHas(o, h)) return true;
        String oc = compact(o), hc = compact(h);
        if (oc.length() <= 4 || hc.length() <= 4) return false;
        if (oc.equals(hc)) return true;
        String[] ot = o.split(" ", -1), ht = h.split(" ", -1);
        return prefixOk(ht, ot) || prefixOk(ot, ht);
    }

    /** Matcher for one report's shopped_merchants list; indexed (exact / compact / first word) and memoized. */
    public static final class ShoppedMatcher {
        private final Set<String> exact = new LinkedHashSet<>();
        private final Set<String> compacts = new java.util.HashSet<>();
        private final Map<String, List<String[]>> byFirst = new java.util.HashMap<>();
        private final Map<String, Boolean> memo = new java.util.HashMap<>();

        public ShoppedMatcher(JSONArray list) {
            this(toList(list));
        }

        public ShoppedMatcher(List<?> list) {
            if (list != null)
                for (Object v : list) {
                    String n = normalizeMerchant(v);
                    if (!n.isEmpty()) exact.add(n);
                }
            for (String h : exact) {
                String c = compact(h);
                if (c.length() >= 5) compacts.add(c);
                String[] t = h.split(" ", -1);
                List<String[]> l = byFirst.get(t[0]);
                if (l == null) byFirst.put(t[0], l = new ArrayList<>());
                l.add(t);
            }
        }

        private static List<Object> toList(JSONArray a) {
            List<Object> out = new ArrayList<>();
            if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.opt(i));
            return out;
        }

        public boolean isEmpty() { return exact.isEmpty(); }

        private boolean one(String o) {
            if (exact.contains(o)) return true;
            Set<String> al = SHOPPED_ALIAS.get(o);
            if (al != null) for (String a : al) if (exact.contains(a)) return true;
            String oc = compact(o);
            if (oc.length() <= 4) return false;
            if (compacts.contains(oc)) return true;
            String[] ot = o.split(" ", -1);
            List<String[]> cand = byFirst.get(ot[0]);
            if (cand != null)
                for (String[] ht : cand)
                    if (compact(String.join(" ", ht)).length() > 4 && (prefixOk(ht, ot) || prefixOk(ot, ht))) return true;
            return false;
        }

        public boolean matches(Object name) {
            if (exact.isEmpty()) return false;
            String k = mstr(name);
            Boolean r = memo.get(k);
            if (r == null) {
                r = false;
                for (String v : merchantVariants(k)) if (one(v)) { r = true; break; }
                memo.put(k, r);
            }
            return r;
        }
    }

    /** One row: explicit shopped_before == true (boolean), or a name match. */
    public static boolean isShoppedBefore(JSONObject row, ShoppedMatcher match) {
        if (row == null) return false;
        if (Boolean.TRUE.equals(row.opt("shopped_before"))) return true;
        return match != null && match.matches(row.opt("merchant"));
    }

    /** True when a report carries shopping history: a non-empty shopped_merchants list or any row with a boolean shopped_before. */
    public static boolean hasShoppedHistory(JSONObject data) {
        if (data == null) return false;
        JSONArray sm = data.optJSONArray("shopped_merchants");
        if (sm != null) for (int i = 0; i < sm.length(); i++) if (!mstr(sm.opt(i)).isEmpty()) return true;
        List<String> keys = new ArrayList<>();
        for (Section s : SECTIONS) keys.add(s.key);
        keys.add("offers");
        for (String k : keys) {
            JSONArray a = data.optJSONArray(k);
            if (a == null) continue;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && o.opt("shopped_before") instanceof Boolean) return true;
            }
        }
        return false;
    }

    // ---- PB-375: "Newest Added" + "Top % Off" ------------------------------------------
    // Mirrors offers-model.js (PCT_RE / offerPct, offerDiffKey, previousKeys,
    // previousOffersReport, distinct, distinctCount); keep the rules identical.
    // Whitespace is the JS \s set (WS) so NBSP etc. behave exactly like the web.

    /** JS /(\d+(?:\.\d+)?)\s*%/ ; \d is ASCII in both engines, \s is the JS set. */
    public static final Pattern PCT_RATE = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)" + WS + "*%");
    private static final Pattern WS_RUN = Pattern.compile(WS + "+");

    /** Top % Off: the FIRST "<number>%" in the offer text; null when none or <= 0. */
    public static Double offerPct(Object offer) {
        Matcher m = PCT_RATE.matcher(mstr(offer));
        if (!m.find()) return null;
        try {
            double d = Double.parseDouble(m.group(1));
            return !Double.isNaN(d) && !Double.isInfinite(d) && d > 0 ? d : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** lowercase -> collapse whitespace runs to one space -> trim (JS-compatible whitespace). */
    private static String diffNorm(Object v) {
        return jsTrim(WS_RUN.matcher(mstr(v).toLowerCase(Locale.ROOT)).replaceAll(" "));
    }

    /** Newest Added key: normalized merchant + U+0001 + normalized offer (cards ignored). */
    public static String diffKey(Object merchant, Object offer) {
        return diffNorm(merchant) + "\u0001" + diffNorm(offer);
    }

    /** Keys over every section of the previous offers_v2 report (empty = nothing to compare). */
    public static Set<String> previousKeys(JSONObject prevData) {
        Set<String> out = new java.util.HashSet<>();
        if (prevData == null) return out;
        for (Section s : SECTIONS) {
            JSONArray a = prevData.optJSONArray(s.key);
            if (a == null) continue;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(diffKey(o.opt("merchant"), o.opt("cashback_offer")));
            }
        }
        return out;
    }

    /** -1 / 0 / 1 by date, then revision, then updated_at (web rowCmp). */
    static int rowCmp(Models.ReportRow a, Models.ReportRow b) {
        String da = Models.dateOf(a), db = Models.dateOf(b);
        if (da == null) da = "";
        if (db == null) db = "";
        int c = da.compareTo(db);
        if (c != 0) return c < 0 ? -1 : 1;
        if (a.revision != b.revision) return a.revision < b.revision ? -1 : 1;
        String ua = a.updatedAt == null ? "" : a.updatedAt, ub = b.updatedAt == null ? "" : b.updatedAt;
        c = ua.compareTo(ub);
        return c == 0 ? 0 : c < 0 ? -1 : 1;
    }

    /** Newest offers_v2 day/ report of the lane that is older than current (null = none). */
    public static Models.ReportRow previousV2(List<Models.ReportRow> rows, Models.ReportRow current) {
        if (rows == null || current == null) return null;
        Models.ReportRow best = null;
        for (Models.ReportRow r : rows) {
            if (r == null || r == current || !isV2(r.reportType) || r.key == null || !r.key.startsWith("day/")) continue;
            if (r.key.equals(current.key) && rowCmp(r, current) == 0) continue;
            if (rowCmp(r, current) >= 0) continue;
            if (best == null || rowCmp(r, best) > 0) best = r;
        }
        return best;
    }

    private static String wsKeep(String s) {
        return WS_RUN.matcher(mstr(s)).replaceAll(" ");
    }

    /** Exact merchant + offer + sorted card list + expiry (whitespace collapsed, case kept). */
    static String distinctKey(Item i) {
        List<String> cs = new ArrayList<>();
        for (String c : i.cardList) cs.add(wsKeep(c));
        Collections.sort(cs);
        return wsKeep(i.merchant) + "\u0001" + wsKeep(i.offer) + "\u0001" + String.join(";", cs) + "\u0001" + wsKeep(i.expires);
    }

    public static int distinctCount(List<Item> list) {
        Set<String> s = new java.util.HashSet<>();
        if (list != null) for (Item i : list) s.add(i.distinct);
        return s.size();
    }

    /** "50%", "2.5%", "8.75%". */
    public static String pctText(Double p) {
        if (p == null) return "";
        java.text.DecimalFormat df = new java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(p) + "%";
    }

    // ---- PB-276 / lane defaults ----------------------------------------------------
    /** Cards lane default: newest offers_v2 unless a newer legacy day report exists (client.js preferV2). */
    public static Models.ReportRow cardsDefault(List<Models.ReportRow> rows) {
        return Models.preferV2(rows, V2, Collections.<String>emptyList());
    }
}
