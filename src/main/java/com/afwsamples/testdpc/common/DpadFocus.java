package com.afwsamples.testdpc.common;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;

/** Consistent high-contrast focus outline for D-pad navigation on non-touch devices. */
public final class DpadFocus {
  private static final int FOCUS_COLOR = Color.rgb(80, 170, 255);

  private DpadFocus() {}

  public static void apply(final View view) {
    if (view == null) return;
    final Drawable original = view.getBackground();
    final Drawable base = original != null ? original.mutate()
        : new GradientDrawable();
    final GradientDrawable outline = new GradientDrawable();
    outline.setColor(Color.TRANSPARENT);
    outline.setCornerRadius(8f);
    outline.setStroke(3, FOCUS_COLOR);
    final LayerDrawable focused = new LayerDrawable(new Drawable[] {base, outline});
    focused.setLayerInset(1, 1, 1, 1, 1);
    view.setFocusable(true);
    view.setFocusableInTouchMode(true);
    view.setOnFocusChangeListener((v, hasFocus) -> {
      if (hasFocus) {
        v.setBackground(focused);
      } else {
        v.setBackground(base);
      }
    });
  }
}
