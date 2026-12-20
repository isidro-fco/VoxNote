package dev.voxnote.view.layout;

import javafx.scene.Node;
import javafx.scene.layout.VBox;

/**
 * A column of a {@link BsRow}. Its children are stacked vertically.
 *
 * <p>Spans go from 1 to 12 and are set per breakpoint ({@code xs}, {@code sm}, {@code md}, {@code
 * lg}, {@code xl}, {@code xxl}); each value also applies to larger breakpoints until overridden, as
 * in Bootstrap. A column with no span at the current breakpoint behaves like {@code .col}: it
 * shares the free space of its line with the other auto columns.
 *
 * <pre>{@code
 * <BsCol xs="12" lg="8" offsetLg="0" hideBelow="sm"> ... </BsCol>
 * }</pre>
 */
public class BsCol extends VBox {

  private final ResponsiveValue span = new ResponsiveValue(1, BsRow.COLUMNS);
  private final ResponsiveValue offset = new ResponsiveValue(0, BsRow.COLUMNS - 1);
  private final ResponsiveValue order = new ResponsiveValue(-99, 99);

  public BsCol() {
    getStyleClass().add("bs-col");
    setFillWidth(true);
  }

  public BsCol(Node... children) {
    this();
    getChildren().addAll(children);
  }

  /** Convenience factory: {@code BsCol.of(12).md(6).lg(4)}. */
  public static BsCol of(int xs) {
    BsCol col = new BsCol();
    col.setXs(xs);
    return col;
  }

  // ---- resolution ----

  /** Span in effect at {@code bp}, or null when the column is automatic at that breakpoint. */
  public Integer spanAt(Breakpoint bp) {
    return span.resolve(bp);
  }

  public int offsetAt(Breakpoint bp) {
    return offset.resolve(bp, 0);
  }

  public int orderAt(Breakpoint bp) {
    return order.resolve(bp, 0);
  }

  // ---- fluent setters (Java code) ----

  public BsCol sm(int value) {
    setSm(value);
    return this;
  }

  public BsCol md(int value) {
    setMd(value);
    return this;
  }

  public BsCol lg(int value) {
    setLg(value);
    return this;
  }

  public BsCol xl(int value) {
    setXl(value);
    return this;
  }

  public BsCol xxl(int value) {
    setXxl(value);
    return this;
  }

  public BsCol content(Node... children) {
    getChildren().addAll(children);
    return this;
  }

  // ---- bean properties (FXML) ----

  public Integer getXs() {
    return span.get(Breakpoint.XS);
  }

  public void setXs(Integer value) {
    setSpan(Breakpoint.XS, value);
  }

  public Integer getSm() {
    return span.get(Breakpoint.SM);
  }

  public void setSm(Integer value) {
    setSpan(Breakpoint.SM, value);
  }

  public Integer getMd() {
    return span.get(Breakpoint.MD);
  }

  public void setMd(Integer value) {
    setSpan(Breakpoint.MD, value);
  }

  public Integer getLg() {
    return span.get(Breakpoint.LG);
  }

  public void setLg(Integer value) {
    setSpan(Breakpoint.LG, value);
  }

  public Integer getXl() {
    return span.get(Breakpoint.XL);
  }

  public void setXl(Integer value) {
    setSpan(Breakpoint.XL, value);
  }

  public Integer getXxl() {
    return span.get(Breakpoint.XXL);
  }

  public void setXxl(Integer value) {
    setSpan(Breakpoint.XXL, value);
  }

  public Integer getOffset() {
    return offset.get(Breakpoint.XS);
  }

  public void setOffset(Integer value) {
    setOffset(Breakpoint.XS, value);
  }

  public Integer getOffsetSm() {
    return offset.get(Breakpoint.SM);
  }

  public void setOffsetSm(Integer value) {
    setOffset(Breakpoint.SM, value);
  }

  public Integer getOffsetMd() {
    return offset.get(Breakpoint.MD);
  }

  public void setOffsetMd(Integer value) {
    setOffset(Breakpoint.MD, value);
  }

  public Integer getOffsetLg() {
    return offset.get(Breakpoint.LG);
  }

  public void setOffsetLg(Integer value) {
    setOffset(Breakpoint.LG, value);
  }

  public Integer getOffsetXl() {
    return offset.get(Breakpoint.XL);
  }

  public void setOffsetXl(Integer value) {
    setOffset(Breakpoint.XL, value);
  }

  public Integer getOffsetXxl() {
    return offset.get(Breakpoint.XXL);
  }

  public void setOffsetXxl(Integer value) {
    setOffset(Breakpoint.XXL, value);
  }

  public Integer getOrder() {
    return order.get(Breakpoint.XS);
  }

  public void setOrder(Integer value) {
    setOrder(Breakpoint.XS, value);
  }

  public Integer getOrderMd() {
    return order.get(Breakpoint.MD);
  }

  public void setOrderMd(Integer value) {
    setOrder(Breakpoint.MD, value);
  }

  public Integer getOrderLg() {
    return order.get(Breakpoint.LG);
  }

  public void setOrderLg(Integer value) {
    setOrder(Breakpoint.LG, value);
  }

  public Breakpoint getHideBelow() {
    return BsVisibility.getHideBelow(this);
  }

  public void setHideBelow(Breakpoint bp) {
    BsVisibility.setHideBelow(this, bp);
  }

  public Breakpoint getHideAbove() {
    return BsVisibility.getHideAbove(this);
  }

  public void setHideAbove(Breakpoint bp) {
    BsVisibility.setHideAbove(this, bp);
  }

  // ---- generic setters ----

  public void setSpan(Breakpoint bp, Integer value) {
    span.set(bp, value);
    relayoutRow();
  }

  public void setOffset(Breakpoint bp, Integer value) {
    offset.set(bp, value);
    relayoutRow();
  }

  public void setOrder(Breakpoint bp, Integer value) {
    order.set(bp, value);
    relayoutRow();
  }

  private void relayoutRow() {
    if (getParent() != null) {
      getParent().requestLayout();
    }
  }
}
