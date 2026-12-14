package fi.helsinki.tangletree;
import java.nio.file.*; import java.util.*;
/** Untangles every tree pair listed in a file; prints, per pair, the tip orders found and the time taken. */
public class Bench { public static void main(String[] a) throws Exception {
  StringBuilder out = new StringBuilder();
  for (String line : Files.readAllLines(Path.of(a[0]))) {
    String[] f = line.split("\t"); if (f.length < 3) continue;
    for (String mode : new String[]{"MINIMISE", "REFERENCE"}) {
      Settings s = new Settings();
      s.trees[0].path = f[1]; s.trees[1].path = f[2];
      s.trees[0].collapse = false; s.trees[1].collapse = false;
      s.untangle = Settings.UntangleMethod.valueOf(mode);
      s.referenceTree = 0; s.ladderizeReference = false; s.tipOrderFile = "";
      Session ses = new Session(s); ses.loadAll();
      long t = System.nanoTime(); ses.rebuild(true); double sec = (System.nanoTime() - t) / 1e9;
      List<String> oa = new ArrayList<>(), ob = new ArrayList<>();
      for (Node l : ses.work[0].leaves()) oa.add(l.label);
      for (Node l : ses.work[1].leaves()) ob.add(l.label);
      out.append(f[0]).append('\t').append(mode).append('\t').append(String.format(Locale.ROOT, "%.4f", sec)).append('\t')
         .append(String.join(",", oa)).append('\t').append(String.join(",", ob)).append('\n');
    }
  }
  Files.writeString(Path.of(a[1]), out);
}}
