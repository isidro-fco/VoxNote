package dev.voxnote.view.control;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.css.PseudoClass;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * A precision level on the Configuración screen: name, model, size and license, its install status
 * and up to two actions. The controller fills it from the models state.
 */
public final class TierCard extends VBox {

  private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");
  private static final PseudoClass FAILED = PseudoClass.getPseudoClass("failed");

  private final Label title = new Label();
  private final Label badge = new Label("En uso");
  private final Label recommended = new Label("Recomendada");
  private final Label description = new Label();
  private final Label details = new Label();
  private final Label status = new Label();
  private final ProgressBar progress = new ProgressBar(0);
  private final Button primary = new Button();
  private final Button secondary = new Button();
  private final BooleanProperty selected = new SimpleBooleanProperty(this, "selected", false);

  public TierCard() {
    getStyleClass().addAll("panel", "tier-card");
    title.getStyleClass().add("card-title");
    badge.getStyleClass().addAll("badge", "tier-badge");
    recommended.getStyleClass().addAll("badge", "tier-recommended");
    description.getStyleClass().add("card-text");
    details.getStyleClass().add("tier-details");
    status.getStyleClass().add("tier-status");
    description.setWrapText(true);
    details.setWrapText(true);
    status.setWrapText(true);
    progress.getStyleClass().add("progress-bar-primary");
    progress.setMaxWidth(Double.MAX_VALUE);
    primary.getStyleClass().addAll("btn", "btn-primary", "btn-sm");
    secondary.getStyleClass().addAll("btn", "btn-default", "btn-sm");

    Region spacer = new Region();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox header = new HBox(8, title, spacer, badge);
    header.getStyleClass().add("tier-header");
    title.setMinWidth(Region.USE_PREF_SIZE);
    badge.setMinWidth(Region.USE_PREF_SIZE);
    recommended.setMinWidth(Region.USE_PREF_SIZE);
    Region grow = new Region();
    VBox.setVgrow(grow, Priority.ALWAYS);
    HBox actions = new HBox(8, primary, secondary);
    actions.getStyleClass().add("tier-actions");
    getChildren()
        .addAll(header, recommended, description, details, grow, status, progress, actions);

    setBadge(false);
    setRecommended(false);
    setProgress(-1);
    setSecondary(null);
    selected.addListener((obs, was, is) -> {
      pseudoClassStateChanged(SELECTED, is);
      setBadge(is);
    });
  }

  public void setTitle(String text) {
    title.setText(text);
    primary.setAccessibleHelp(text);
  }

  public void setDescription(String text) {
    description.setText(text);
  }

  public void setDetails(String text) {
    details.setText(text);
  }

  public void setRecommended(boolean value) {
    show(recommended, value);
  }

  public BooleanProperty selectedProperty() {
    return selected;
  }

  public void setSelected(boolean value) {
    selected.set(value);
  }

  /** Status line; {@code failed} paints it as an error. */
  public void setStatus(String text, boolean failed) {
    status.setText(text);
    pseudoClassStateChanged(FAILED, failed);
  }

  /** 0..1 shows the bar; negative hides it. */
  public void setProgress(double value) {
    show(progress, value >= 0);
    progress.setProgress(Math.max(0, value));
  }

  /** The main action; null text hides it. */
  public void setPrimary(String text, boolean enabled) {
    setButton(primary, text);
    primary.setDisable(!enabled);
  }

  /** The second action; null text hides it. */
  public void setSecondary(String text) {
    setButton(secondary, text);
  }

  public void setOnPrimary(EventHandler<ActionEvent> handler) {
    primary.setOnAction(handler);
  }

  public void setOnSecondary(EventHandler<ActionEvent> handler) {
    secondary.setOnAction(handler);
  }

  public Button primaryButton() {
    return primary;
  }

  public Button secondaryButton() {
    return secondary;
  }

  public String statusText() {
    return status.getText();
  }

  private void setBadge(boolean value) {
    show(badge, value);
  }

  private static void setButton(Button b, String text) {
    show(b, text != null);
    if (text != null) {
      b.setText(text);
    }
  }

  private static void show(javafx.scene.Node node, boolean visible) {
    node.setVisible(visible);
    node.setManaged(visible);
  }
}
