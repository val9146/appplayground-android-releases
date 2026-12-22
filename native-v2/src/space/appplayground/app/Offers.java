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
 * Quicken match, category, status) and sorted.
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
            "all_offers", "utilities_note", "where_you_shop_note", "redemptions_note", "source_footer");
    public static final List<String> ROW_KNOWN = Arrays.asList("merchant", "cashback_offer", "cards", "expires",
            "already_pays", "prior_shopping", "activation", "amount", "category", "status", "quicken_note");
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
        public Double value;
        public String hay;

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

    private static Item rowOf(JSONObject src, String sec, int order, boolean legacy) {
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
        for (Object v : i.more.values()) h.append(sep).append(v instanceof String ? (String) v : String.valueOf(v));
        i.hay = h.toString().toLowerCase(Locale.ROOT);
        return i;
    }

    /** Flat rows. offers_v2 -> its 4 sections in PDF order; anything else -> legacy offers[]. */
    public static List<Item> items(JSONObject data, String type) {
        List<Item> out = new ArrayList<>();
        if (data == null) return out;
        int order = 0;
        if (isV2(type)) {
            for (Section s : SECTIONS) {
                JSONArray a = data.optJSONArray(s.key);
                if (a == null) continue;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null) out.add(rowOf(o, s.id, order++, false));
                }
            }
        } else {
            JSONArray a = data.optJSONArray("offers");
            if (a != null)
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null) out.add(rowOf(o, "legacy", order++, true));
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

        public boolean active() {
            return !q.isEmpty() || !sec.isEmpty() || !issuer.isEmpty() || !card.isEmpty() || !exp.isEmpty()
                    || !sort.isEmpty() || !category.isEmpty() || !status.isEmpty() || quicken;
        }

        public void reset() {
            q = sec = issuer = card = exp = sort = category = status = "";
            quicken = false;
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
            if (!f.category.isEmpty() && !f.category.equals(it.category)) continue;
            if (!f.status.isEmpty() && !f.status.equals(it.status)) continue;
            boolean all = true;
            for (String w : words) if (!w.isEmpty() && !it.hay.contains(w)) { all = false; break; }
            if (!all) continue;
            out.add(it);
        }
        sort(out, f.sort);
        return out;
    }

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
        public final List<String> cards = new ArrayList<>();
        public final List<String> categories = new ArrayList<>();
        public final List<String> statuses = new ArrayList<>();
    }

    public static Facets facets(List<Item> items) {
        Facets f = new Facets();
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

    // ---- PB-276 / lane defaults ----------------------------------------------------
    /** Cards lane default: newest offers_v2 unless a newer legacy day report exists (client.js preferV2). */
    public static Models.ReportRow cardsDefault(List<Models.ReportRow> rows) {
        return Models.preferV2(rows, V2, Collections.<String>emptyList());
    }
}
