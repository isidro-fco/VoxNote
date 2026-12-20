package dev.voxnote.quality;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Word error rate: (substitutions + deletions + insertions) / reference words. */
public final class Wer {

  /** The counts behind a WER value. */
  public record Result(int substitutions, int deletions, int insertions, int referenceWords) {
    public int errors() {
      return substitutions + deletions + insertions;
    }

    public double rate() {
      return referenceWords == 0 ? (errors() == 0 ? 0 : 1) : (double) errors() / referenceWords;
    }

    /** Adds two results, for a WER over several fixtures. */
    public Result plus(Result o) {
      return new Result(
          substitutions + o.substitutions,
          deletions + o.deletions,
          insertions + o.insertions,
          referenceWords + o.referenceWords);
    }
  }

  private Wer() {}

  /** Lowercase, no punctuation, single spaces; accents are kept. */
  public static List<String> words(String text) {
    String t = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.of("es", "MX"));
    t = t.replaceAll("[^\\p{L}\\p{N}\\s]", " ").strip();
    return t.isEmpty() ? List.of() : Arrays.asList(t.split("\\s+"));
  }

  public static Result compute(String reference, String hypothesis) {
    List<String> ref = words(reference);
    List<String> hyp = words(hypothesis);
    int n = ref.size();
    int m = hyp.size();
    // cost[i][j]: edits to turn ref[0..i) into hyp[0..j); op tracks the last step for counting.
    int[][] cost = new int[n + 1][m + 1];
    char[][] op = new char[n + 1][m + 1];
    for (int i = 1; i <= n; i++) {
      cost[i][0] = i;
      op[i][0] = 'D';
    }
    for (int j = 1; j <= m; j++) {
      cost[0][j] = j;
      op[0][j] = 'I';
    }
    for (int i = 1; i <= n; i++) {
      for (int j = 1; j <= m; j++) {
        boolean same = ref.get(i - 1).equals(hyp.get(j - 1));
        int diag = cost[i - 1][j - 1] + (same ? 0 : 1);
        int del = cost[i - 1][j] + 1;
        int ins = cost[i][j - 1] + 1;
        if (diag <= del && diag <= ins) {
          cost[i][j] = diag;
          op[i][j] = same ? 'M' : 'S';
        } else if (del <= ins) {
          cost[i][j] = del;
          op[i][j] = 'D';
        } else {
          cost[i][j] = ins;
          op[i][j] = 'I';
        }
      }
    }
    int s = 0;
    int d = 0;
    int in = 0;
    for (int i = n, j = m; i > 0 || j > 0; ) {
      switch (op[i][j]) {
        case 'M' -> {
          i--;
          j--;
        }
        case 'S' -> {
          s++;
          i--;
          j--;
        }
        case 'D' -> {
          d++;
          i--;
        }
        default -> {
          in++;
          j--;
        }
      }
    }
    return new Result(s, d, in, n);
  }
}
