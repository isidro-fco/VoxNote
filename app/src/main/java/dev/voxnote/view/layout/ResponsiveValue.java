package dev.voxnote.view.layout;

import java.util.Arrays;

/**
 * An integer that can be set per breakpoint and inherits upwards, like Bootstrap's {@code col-md-6}
 * applying to md, lg, xl and xxl until a larger breakpoint overrides it.
 */
final class ResponsiveValue {

  private final Integer[] values = new Integer[Breakpoint.values().length];
  private final int min;
  private final int max;

  ResponsiveValue(int min, int max) {
    this.min = min;
    this.max = max;
  }

  Integer get(Breakpoint bp) {
    return values[bp.ordinal()];
  }

  void set(Breakpoint bp, Integer value) {
    if (value != null && (value < min || value > max)) {
      throw new IllegalArgumentException(
          bp.name().toLowerCase(java.util.Locale.ROOT)
              + " must be between "
              + min
              + " and "
              + max
              + ", was "
              + value);
    }
    values[bp.ordinal()] = value;
  }

  /** The value in effect at {@code bp}: the closest one set at {@code bp} or below, or null. */
  Integer resolve(Breakpoint bp) {
    for (int i = bp.ordinal(); i >= 0; i--) {
      if (values[i] != null) {
        return values[i];
      }
    }
    return null;
  }

  int resolve(Breakpoint bp, int fallback) {
    Integer value = resolve(bp);
    return value == null ? fallback : value;
  }

  @Override
  public String toString() {
    return Arrays.toString(values);
  }
}
