/** VoxNote desktop application (MVC). See ROADMAP §5. */
module dev.voxnote.app {
  requires javafx.controls;
  requires javafx.fxml;
  requires javafx.media;
  requires org.kordamp.bootstrapfx.core;
  requires com.fasterxml.jackson.databind;
  requires java.net.http;
  requires java.sql;
  requires java.desktop; // javax.sound.sampled (MicCapture) and java.awt.Color (PDFBox)
  requires org.apache.pdfbox;
  requires org.xerial.sqlitejdbc;
  requires org.slf4j;

  exports dev.voxnote;
  // Custom layout nodes and controls are instantiated by FXMLLoader.
  exports dev.voxnote.view.layout;
  exports dev.voxnote.view.control;

  opens dev.voxnote.controller to
      javafx.fxml;
}
