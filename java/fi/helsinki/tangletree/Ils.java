package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads tables of coalescent (ILS) tests for single branches, such as the branchwise frequency
 * table written by TreesPy (Table S5): one row per branch, a column listing its taxa (separated by
 * ';'), one or more columns with the percentage of simulated gene trees that contain the branch,
 * and optionally Status and Flag columns.
 */
final class Ils {
    private Ils() {}

    record Row(String taxa, double[] percent, Boolean flagged) {}

    static final class Table {
        final List<Row> rows = new ArrayList<>();
        final List<String> valueColumns = new ArrayList<>();
        String taxaColumn;
        int skipped;
        String warning;
    }

    static Table parse(String text) {
        Table t = new Table();
        List<String> lines = text.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        if (lines.size() < 2) {
            t.warning = "ILS table has no rows";
            return t;
        }
        String sep = lines.get(0).contains("\t") ? "\t" : lines.get(0).contains(",") ? "," : ";";
        List<String> head = split(lines.get(0), sep);
        List<List<String>> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) rows.add(split(lines.get(i), sep));
        int n = head.size();
        // the taxa column is the one whose cells most often list several names
        int taxa = -1, best = -1;
        for (int c = 0; c < n; c++) {
            int k = 0;
            for (List<String> r : rows) if (c < r.size() && r.get(c).contains(";")) k++;
            String h = head.get(c).toLowerCase(Locale.ROOT);
            if (h.contains("accession") || h.contains("taxa") || h.contains("clade") || h.contains("tips") || h.contains("split")) k += rows.size();
            if (k > best) {
                best = k;
                taxa = c;
            }
        }
        int status = -1, flag = -1;
        for (int c = 0; c < n; c++) {
            String h = head.get(c).strip().toLowerCase(Locale.ROOT);
            if (h.equals("status")) status = c;
            if (h.equals("flag") || h.equals("rare") || h.equals("rejected")) flag = c;
        }
        List<Integer> vals = new ArrayList<>();
        for (int c = 0; c < n; c++) {
            if (c == taxa || c == status || c == flag) continue;
            String h = head.get(c).toLowerCase(Locale.ROOT);
            boolean named = h.contains("%") || h.contains("×") || h.contains("freq") || h.contains("prop") || h.contains("percent") || h.matches(".*\\bx\\d.*");
            if (named && numeric(rows, c)) vals.add(c);
        }
        if (vals.isEmpty()) {
            t.warning = "ILS table: no frequency columns (headers with %, ×, freq or prop) found";
            return t;
        }
        boolean percent = false;
        double max = 0;
        for (int c : vals) {
            percent |= head.get(c).contains("%") || head.get(c).toLowerCase(Locale.ROOT).contains("percent");
            for (List<String> r : rows) {
                double v = num(r, c);
                if (!Double.isNaN(v)) max = Math.max(max, v);
            }
        }
        boolean proportions = !percent && max <= 1.0;
        t.taxaColumn = head.get(taxa);
        for (int c : vals) t.valueColumns.add(head.get(c));
        for (List<String> r : rows) {
            if (status >= 0 && status < r.size()) {
                String st = r.get(status).toLowerCase(Locale.ROOT);
                if (!st.contains("absent") && !st.contains("tested") && !st.contains("conflict")) {
                    t.skipped++;
                    continue;
                }
            }
            if (taxa >= r.size() || r.get(taxa).isBlank()) continue;
            List<Double> pv = new ArrayList<>();
            for (int c : vals) {
                double v = num(r, c);
                if (!Double.isNaN(v)) pv.add(proportions ? v * 100 : v);
            }
            if (pv.isEmpty()) continue;
            double[] p = pv.stream().mapToDouble(Double::doubleValue).toArray();
            Boolean f = null;
            if (flag >= 0) {
                String fv = flag < r.size() ? r.get(flag).strip().toLowerCase(Locale.ROOT) : "";
                f = !(fv.isEmpty() || fv.equals("0") || fv.equals("false") || fv.equals("no") || fv.equals("na"));
            }
            t.rows.add(new Row(r.get(taxa).strip(), p, f));
        }
        return t;
    }

    private static boolean numeric(List<List<String>> rows, int c) {
        int ok = 0;
        for (List<String> r : rows) if (!Double.isNaN(num(r, c))) ok++;
        return ok > 0 && ok >= rows.size() / 2;
    }

    private static double num(List<String> r, int c) {
        if (c >= r.size()) return Double.NaN;
        String v = r.get(c).strip().replace("%", "").replace("≤", "").replace("≥", "").replace("<", "").replace(">", "").replace("=", "");
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** Split a delimited line, honouring double quotes. */
    static List<String> split(String line, String sep) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        char s = sep.charAt(0);
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (q && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else q = !q;
            } else if (c == s && !q) {
                out.add(cur.toString());
                cur.setLength(0);
            } else cur.append(c);
        }
        out.add(cur.toString());
        return out;
    }
}
