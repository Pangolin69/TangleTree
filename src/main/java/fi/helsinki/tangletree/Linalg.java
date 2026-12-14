package fi.helsinki.tangletree;

import java.util.Arrays;

/**
 * The small amount of dense linear algebra the cophylogeny tests need: a symmetric eigensolver
 * (Householder tridiagonalisation and the implicit QL method, after the public-domain JAMA
 * routines tred2 and tql2), principal coordinates analysis as in ape and paco, and the
 * Procrustes superimposition of vegan.
 */
final class Linalg {
    private Linalg() {}

    static final double EPS = Math.sqrt(Math.ulp(1.0)); // R's sqrt(.Machine$double.eps)

    /** Eigenvalues (descending) and, if asked for, eigenvectors (columns of vectors) of a symmetric matrix. */
    static final class Eigen {
        double[] values;
        double[][] vectors;
    }

    static Eigen symmetric(double[][] a, boolean wantVectors) {
        int n = a.length;
        double[][] v = new double[n][];
        for (int i = 0; i < n; i++) v[i] = a[i].clone();
        double[] d = new double[n], e = new double[n];
        Eigen out = new Eigen();
        if (n == 0) {
            out.values = d;
            out.vectors = v;
            return out;
        }
        tred2(n, v, d, e);
        tql2(n, v, d, e, wantVectors);
        Integer[] ord = new Integer[n];
        for (int i = 0; i < n; i++) ord[i] = i;
        Arrays.sort(ord, (x, y) -> Double.compare(d[y], d[x]));
        out.values = new double[n];
        for (int i = 0; i < n; i++) out.values[i] = d[ord[i]];
        if (wantVectors) {
            out.vectors = new double[n][n];
            for (int r = 0; r < n; r++)
                for (int c = 0; c < n; c++) out.vectors[r][c] = v[r][ord[c]];
        }
        return out;
    }

    private static void tred2(int n, double[][] V, double[] d, double[] e) {
        for (int j = 0; j < n; j++) d[j] = V[n - 1][j];
        for (int i = n - 1; i > 0; i--) {
            double scale = 0, h = 0;
            for (int k = 0; k < i; k++) scale += Math.abs(d[k]);
            if (scale == 0.0) {
                e[i] = d[i - 1];
                for (int j = 0; j < i; j++) {
                    d[j] = V[i - 1][j];
                    V[i][j] = 0.0;
                    V[j][i] = 0.0;
                }
            } else {
                for (int k = 0; k < i; k++) {
                    d[k] /= scale;
                    h += d[k] * d[k];
                }
                double f = d[i - 1];
                double g = Math.sqrt(h);
                if (f > 0) g = -g;
                e[i] = scale * g;
                h = h - f * g;
                d[i - 1] = f - g;
                for (int j = 0; j < i; j++) e[j] = 0.0;
                for (int j = 0; j < i; j++) {
                    f = d[j];
                    V[j][i] = f;
                    g = e[j] + V[j][j] * f;
                    for (int k = j + 1; k <= i - 1; k++) {
                        g += V[k][j] * d[k];
                        e[k] += V[k][j] * f;
                    }
                    e[j] = g;
                }
                f = 0.0;
                for (int j = 0; j < i; j++) {
                    e[j] /= h;
                    f += e[j] * d[j];
                }
                double hh = f / (h + h);
                for (int j = 0; j < i; j++) e[j] -= hh * d[j];
                for (int j = 0; j < i; j++) {
                    f = d[j];
                    g = e[j];
                    for (int k = j; k <= i - 1; k++) V[k][j] -= (f * e[k] + g * d[k]);
                    d[j] = V[i - 1][j];
                    V[i][j] = 0.0;
                }
            }
            d[i] = h;
        }
        for (int i = 0; i < n - 1; i++) {
            V[n - 1][i] = V[i][i];
            V[i][i] = 1.0;
            double h = d[i + 1];
            if (h != 0.0) {
                for (int k = 0; k <= i; k++) d[k] = V[k][i + 1] / h;
                for (int j = 0; j <= i; j++) {
                    double g = 0.0;
                    for (int k = 0; k <= i; k++) g += V[k][i + 1] * V[k][j];
                    for (int k = 0; k <= i; k++) V[k][j] -= g * d[k];
                }
            }
            for (int k = 0; k <= i; k++) V[k][i + 1] = 0.0;
        }
        for (int j = 0; j < n; j++) {
            d[j] = V[n - 1][j];
            V[n - 1][j] = 0.0;
        }
        V[n - 1][n - 1] = 1.0;
        e[0] = 0.0;
    }

    private static void tql2(int n, double[][] V, double[] d, double[] e, boolean vec) {
        for (int i = 1; i < n; i++) e[i - 1] = e[i];
        e[n - 1] = 0.0;
        double f = 0.0, tst1 = 0.0;
        double eps = Math.pow(2.0, -52.0);
        for (int l = 0; l < n; l++) {
            tst1 = Math.max(tst1, Math.abs(d[l]) + Math.abs(e[l]));
            int m = l;
            while (m < n) {
                if (Math.abs(e[m]) <= eps * tst1) break;
                m++;
            }
            if (m == n) m = n - 1;
            if (m > l) {
                int iter = 0;
                do {
                    if (++iter > 300) throw new ArithmeticException("eigenvalues did not converge");
                    double g = d[l];
                    double p = (d[l + 1] - g) / (2.0 * e[l]);
                    double r = hypot(p, 1.0);
                    if (p < 0) r = -r;
                    d[l] = e[l] / (p + r);
                    d[l + 1] = e[l] * (p + r);
                    double dl1 = d[l + 1];
                    double h = g - d[l];
                    for (int i = l + 2; i < n; i++) d[i] -= h;
                    f = f + h;
                    p = d[m];
                    double c = 1.0, c2 = c, c3 = c;
                    double el1 = e[l + 1];
                    double s = 0.0, s2 = 0.0;
                    for (int i = m - 1; i >= l; i--) {
                        c3 = c2;
                        c2 = c;
                        s2 = s;
                        g = c * e[i];
                        h = c * p;
                        r = hypot(p, e[i]);
                        e[i + 1] = s * r;
                        s = e[i] / r;
                        c = p / r;
                        p = c * d[i] - s * g;
                        d[i + 1] = h + s * (c * g + s * d[i]);
                        if (vec) {
                            for (int k = 0; k < n; k++) {
                                h = V[k][i + 1];
                                V[k][i + 1] = s * V[k][i] + c * h;
                                V[k][i] = c * V[k][i] - s * h;
                            }
                        }
                    }
                    p = -s * s2 * c3 * el1 * e[l] / dl1;
                    e[l] = s * p;
                    d[l] = c * p;
                } while (Math.abs(e[l]) > eps * tst1);
            }
            d[l] = d[l] + f;
            e[l] = 0.0;
        }
    }

    private static double hypot(double a, double b) {
        double x = Math.abs(a), y = Math.abs(b);
        if (x < y) {
            double t = x;
            x = y;
            y = t;
        }
        if (x == 0) return 0;
        double r = y / x;
        return x * Math.sqrt(1 + r * r);
    }

    // ------------------------------------------------------------------ principal coordinates

    enum Correction {
        NONE("None"), LINGOES("Lingoes"), CAILLIEZ("Cailliez"), SQRT("Square root of distances");
        final String label;
        Correction(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    /** Principal coordinates as returned by ape::pcoa and paco's coordpcoa. */
    static final class Pcoa {
        double[][] vectors;      // n x k, the coordinates used downstream
        double sumValuesSq;      // sum of squared eigenvalues, as ParaFit uses for tracemax
        boolean negative;        // the uncorrected matrix had negative eigenvalues
        boolean corrected;       // a correction was applied
        double constant = Double.NaN;
        String note = "";
    }

    static Pcoa pcoa(double[][] D0, Correction corr) {
        int n = D0.length;
        double[][] D = new double[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) D[i][j] = corr == Correction.SQRT ? Math.sqrt(Math.max(0, D0[i][j])) : D0[i][j];
        double[][] delta1 = new double[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) delta1[i][j] = -0.5 * D[i][j] * D[i][j];
        centre(delta1);
        Eigen eg = symmetric(delta1, true);
        double[] eig = zapsmall(eg.values);
        double min = Double.POSITIVE_INFINITY;
        for (double v : eig) min = Math.min(min, v);
        for (int i = 0; i < n; i++) if (Math.abs(eig[i]) < EPS) eig[i] = 0;
        Pcoa out = new Pcoa();
        if (min > -EPS || corr == Correction.NONE || corr == Correction.SQRT) {
            out.negative = min <= -EPS;
            out.vectors = scaled(eg.vectors, eig);
            double ss = 0;
            for (double v : eig) if (v > EPS) ss += v * v;
            out.sumValuesSq = ss;
            out.note = out.negative ? "negative eigenvalues were left uncorrected" : "no negative eigenvalues";
            return out;
        }
        out.negative = true;
        out.corrected = true;
        double[][] Dc = new double[n][n];
        if (corr == Correction.LINGOES) {
            double c1 = -min;
            out.constant = c1;
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) Dc[i][j] = i == j ? 0 : -0.5 * (D[i][j] * D[i][j] + 2 * c1);
        } else {
            double c2 = cailliez(D);
            out.constant = c2;
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) Dc[i][j] = i == j ? 0 : -0.5 * (D[i][j] + c2) * (D[i][j] + c2);
        }
        centre(Dc);
        Eigen ec = symmetric(Dc, true);
        double[] ev = zapsmall(ec.values);
        for (int i = 0; i < n; i++) if (ev[i] < EPS && ev[i] > -EPS) ev[i] = 0;
        out.vectors = scaled(ec.vectors, ev);
        double ss = 0;
        for (double v : ev) ss += v * v;
        out.sumValuesSq = ss;
        out.note = (corr == Correction.LINGOES ? "Lingoes" : "Cailliez") + " correction applied (constant " + fmt(out.constant) + ")";
        return out;
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.4g", v);
    }

    private static double[][] scaled(double[][] vec, double[] eig) {
        int n = eig.length, k = 0;
        for (double v : eig) if (v > EPS) k++;
        double[][] out = new double[n][Math.max(k, 0)];
        for (int c = 0, j = 0; c < n; c++) {
            if (eig[c] <= EPS) continue;
            double s = Math.sqrt(eig[c]);
            for (int r = 0; r < n; r++) out[r][j] = vec[r][c] * s;
            j++;
        }
        return out;
    }

    /** Gower double centring in place. */
    static void centre(double[][] m) {
        int n = m.length;
        if (n == 0) return;
        double[] rm = new double[n], cm = new double[n];
        double all = 0;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                rm[i] += m[i][j];
                cm[j] += m[i][j];
                all += m[i][j];
            }
        for (int i = 0; i < n; i++) {
            rm[i] /= n;
            cm[i] /= n;
        }
        all /= (double) n * n;
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) m[i][j] = m[i][j] - rm[i] - cm[j] + all;
    }

    /** R's zapsmall(x) with digits = 7. */
    static double[] zapsmall(double[] x) {
        double mx = 0;
        for (double v : x) if (!Double.isNaN(v)) mx = Math.max(mx, Math.abs(v));
        int digits = mx > 0 ? Math.max(0, 7 - (int) Math.ceil(Math.log10(mx))) : 7;
        double[] out = new double[x.length];
        for (int i = 0; i < x.length; i++)
            out[i] = new java.math.BigDecimal(x[i]).setScale(digits, java.math.RoundingMode.HALF_EVEN).doubleValue();
        return out;
    }

    /**
     * The Cailliez additive constant: the smallest c for which D + c (off the diagonal) is
     * Euclidean. Euclidean embedding is monotone in c, so bisection on the sign of the smallest
     * Gower eigenvalue finds the same constant as the eigenvalue formula of Cailliez (1983).
     */
    static double cailliez(double[][] D) {
        double mx = 0;
        for (double[] r : D) for (double v : r) mx = Math.max(mx, v);
        double lo = 0, hi = Math.max(mx, 1e-12);
        double fhi = minEig(D, hi);
        int guard = 0;
        while (fhi < 0 && guard++ < 60) {
            lo = hi;
            hi *= 2;
            fhi = minEig(D, hi);
        }
        double flo = minEig(D, lo);
        // Illinois (modified regula falsi) on the smallest eigenvalue, kept bracketed; ends on the Euclidean side
        int side = 0;
        for (int it = 0; it < 100 && hi - lo > 1e-10 * Math.max(1e-6, hi); it++) {
            double c = flo == fhi ? 0.5 * (lo + hi) : (lo * fhi - hi * flo) / (fhi - flo);
            if (!(c > lo && c < hi)) c = 0.5 * (lo + hi);
            double fc = minEig(D, c);
            if (fc >= 0) {
                hi = c;
                fhi = fc;
                if (side == 1) flo /= 2;
                side = 1;
            } else {
                lo = c;
                flo = fc;
                if (side == -1) fhi /= 2;
                side = -1;
            }
        }
        return hi;
    }

    /** Smallest eigenvalue (relative to the matrix scale, negative below tolerance) of the centred matrix for D + c, the ones direction lifted. */
    static int evaluations;

    private static double minEig(double[][] D, double c) {
        evaluations++;
        int n = D.length;
        double[][] g = new double[n][n];
        double scale = 0;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                g[i][j] = i == j ? 0 : -0.5 * (D[i][j] + c) * (D[i][j] + c);
                scale = Math.max(scale, Math.abs(g[i][j]));
            }
        centre(g);
        double lift = Math.max(scale, 1e-300) / n;
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) g[i][j] += lift;
        double[] ev = symmetric(g, false).values;
        double tol = 1e-12 * Math.max(scale, 1e-300) * n;
        double m = ev[ev.length - 1];
        return m >= -tol ? Math.max(m, 0) : m;
    }

    // ------------------------------------------------------------------ Procrustes

    static final class Procrustes {
        double ss;              // residual sum of squares (PACo m2)
        double[] residuals;     // per-row residual distance, as paco's residuals_paco
    }

    /** Only the residual sum of squares of {@link #procrustes}, from the singular values alone (for permutations). */
    static double procrustesSS(double[][] X0, double[][] Y0, boolean symmetric) {
        int n = X0.length, k = 0;
        for (double[] r : X0) k = Math.max(k, r.length);
        for (double[] r : Y0) k = Math.max(k, r.length);
        k = Math.max(k, 1);
        double[][] X = new double[n][k], Y = new double[n][k];
        for (int i = 0; i < n; i++) {
            System.arraycopy(X0[i], 0, X[i], 0, X0[i].length);
            System.arraycopy(Y0[i], 0, Y[i], 0, Y0[i].length);
        }
        centreColumns(X);
        centreColumns(Y);
        if (symmetric) {
            scaleTo1(X);
            scaleTo1(Y);
        }
        double[][] M = new double[k][k];
        for (int i = 0; i < n; i++)
            for (int a = 0; a < k; a++) {
                double x = X[i][a];
                if (x == 0) continue;
                double[] row = M[a], y = Y[i];
                for (int b = 0; b < k; b++) row[b] += x * y[b];
            }
        double[][] MtM = new double[k][k];
        for (int r = 0; r < k; r++) {
            double[] mr = M[r];
            for (int a = 0; a < k; a++) {
                double x = mr[a];
                if (x == 0) continue;
                double[] row = MtM[a];
                for (int b = a; b < k; b++) row[b] += x * mr[b];
            }
        }
        for (int a = 0; a < k; a++) for (int b = 0; b < a; b++) MtM[a][b] = MtM[b][a];
        double sumD = 0;
        for (double v : symmetric(MtM, false).values) if (v > 0) sumD += Math.sqrt(v);
        double trX = ctrace(X), trY = ctrace(Y);
        double c = trY > 0 ? sumD / trY : 0;
        return trX + c * c * trY - 2 * c * sumD;
    }

    /** vegan::procrustes(X, Y, scale = TRUE, symmetric) on row-matched configurations. */
    static Procrustes procrustes(double[][] X0, double[][] Y0, boolean symmetric) {
        int n = X0.length;
        int k = 0;
        for (double[] r : X0) k = Math.max(k, r.length);
        for (double[] r : Y0) k = Math.max(k, r.length);
        k = Math.max(k, 1);
        double[][] X = new double[n][k], Y = new double[n][k];
        for (int i = 0; i < n; i++) {
            System.arraycopy(X0[i], 0, X[i], 0, X0[i].length);
            System.arraycopy(Y0[i], 0, Y[i], 0, Y0[i].length);
        }
        centreColumns(X);
        centreColumns(Y);
        if (symmetric) {
            scaleTo1(X);
            scaleTo1(Y);
        }
        double[][] M = new double[k][k]; // X'Y
        for (int i = 0; i < n; i++)
            for (int a = 0; a < k; a++) {
                double x = X[i][a];
                if (x == 0) continue;
                for (int b = 0; b < k; b++) M[a][b] += x * Y[i][b];
            }
        // SVD of M through the eigenvectors V of M'M; U = M V / s, completed to an orthonormal basis.
        double[][] MtM = new double[k][k];
        for (int a = 0; a < k; a++)
            for (int b = a; b < k; b++) {
                double s = 0;
                for (int r = 0; r < k; r++) s += M[r][a] * M[r][b];
                MtM[a][b] = s;
                MtM[b][a] = s;
            }
        Eigen eg = symmetric(MtM, true);
        double[][] V = eg.vectors;
        double[][] U = new double[k][k];
        double[] sv = new double[k];
        double top = 0;
        for (int j = 0; j < k; j++) {
            double s = 0;
            for (int r = 0; r < k; r++) {
                double u = 0;
                for (int c = 0; c < k; c++) u += M[r][c] * V[c][j];
                U[r][j] = u;
                s += u * u;
            }
            sv[j] = Math.sqrt(s);
            top = Math.max(top, sv[j]);
        }
        boolean[] ok = new boolean[k];
        for (int j = 0; j < k; j++) {
            if (sv[j] > 1e-12 * Math.max(top, 1e-300)) {
                for (int r = 0; r < k; r++) U[r][j] /= sv[j];
                ok[j] = true;
            }
        }
        complete(U, ok);
        double sumD = 0;
        for (int j = 0; j < k; j++) if (ok[j]) sumD += sv[j];
        double trX = ctrace(X), trY = ctrace(Y);
        double c = trY > 0 ? sumD / trY : 0;
        // A = V U'
        double[][] A = new double[k][k];
        for (int a = 0; a < k; a++)
            for (int b = 0; b < k; b++) {
                double s = 0;
                for (int j = 0; j < k; j++) s += V[a][j] * U[b][j];
                A[a][b] = s;
            }
        Procrustes out = new Procrustes();
        out.ss = trX + c * c * trY - 2 * c * sumD;
        out.residuals = new double[n];
        for (int i = 0; i < n; i++) {
            double r2 = 0;
            for (int b = 0; b < k; b++) {
                double yr = 0;
                for (int a = 0; a < k; a++) yr += Y[i][a] * A[a][b];
                double dlt = X[i][b] - c * yr;
                r2 += dlt * dlt;
            }
            out.residuals[i] = Math.sqrt(r2);
        }
        return out;
    }

    private static void complete(double[][] U, boolean[] ok) {
        int k = U.length;
        int e = 0;
        for (int j = 0; j < k; j++) {
            if (ok[j]) continue;
            while (e < k) {
                double[] v = new double[k];
                v[e++] = 1;
                for (int i = 0; i < k; i++) {
                    if (!ok[i]) continue;
                    double d = 0;
                    for (int r = 0; r < k; r++) d += U[r][i] * v[r];
                    for (int r = 0; r < k; r++) v[r] -= d * U[r][i];
                }
                double nrm = 0;
                for (double x : v) nrm += x * x;
                nrm = Math.sqrt(nrm);
                if (nrm > 1e-8) {
                    for (int r = 0; r < k; r++) U[r][j] = v[r] / nrm;
                    ok[j] = true;
                    break;
                }
            }
        }
    }

    private static void centreColumns(double[][] m) {
        if (m.length == 0) return;
        int k = m[0].length;
        for (int c = 0; c < k; c++) {
            double s = 0;
            for (double[] r : m) s += r[c];
            s /= m.length;
            for (double[] r : m) r[c] -= s;
        }
    }

    private static void scaleTo1(double[][] m) {
        double t = Math.sqrt(ctrace(m));
        if (t == 0) return;
        for (double[] r : m) for (int c = 0; c < r.length; c++) r[c] /= t;
    }

    private static double ctrace(double[][] m) {
        double s = 0;
        for (double[] r : m) for (double v : r) s += v * v;
        return s;
    }
}
